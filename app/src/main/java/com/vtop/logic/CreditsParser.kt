package com.vtop.logic

import android.util.Log
import org.jsoup.Jsoup
import java.util.Locale

data class CreditSubBasketItem(
    val name: String,
    val minCredits: Double,
    val earnedCredits: Double,
    val remainingCredits: Double
)

data class CreditBasketItem(
    val code: String,
    val category: String,
    val totalCredits: Double,
    val earnedCredits: Double,
    val subBaskets: List<CreditSubBasketItem> = emptyList()
)

data class CurriculumCourseMapping(
    val courseCode: String,
    val categoryCode: String,
    val subBasketName: String,
    val credits: Double
)

object CreditsParser {
    private const val TAG = "CREDITS_PARSER"
    private val regOptionRegex = Regex("""getRegOptionBasketDetails\s*\(\s*['"]([A-Za-z0-9]+)['"]\s*\)""")

    private fun inferCategoryCode(categoryName: String): String {
        val norm = categoryName.trim().uppercase(Locale.ENGLISH)
        return when {
            norm.startsWith("UC") || norm.contains("UNIVERSITY CORE") -> "UC"
            norm.startsWith("PC") || norm.contains("PROGRAMME CORE") || norm.contains("PROGRAM CORE") -> "PC"
            norm.startsWith("PE") || norm.contains("PROGRAMME ELECTIVE") || norm.contains("PROGRAM ELECTIVE") -> "PE"
            norm.startsWith("UE") || norm.contains("UNIVERSITY ELECTIVE") -> "UE"
            norm.startsWith("FC") || norm.contains("FOUNDATION CORE") -> "FC"
            norm.startsWith("NC") || norm.contains("NON CREDIT") || norm.contains("NON-CREDIT") -> "NC"
            else -> Regex("""\(([A-Z]{2,4})\)""").find(norm)?.groupValues?.getOrNull(1) ?: ""
        }
    }

    fun parseCategories(html: String): List<CreditBasketItem> {
        val list = mutableListOf<CreditBasketItem>()
        if (html.isBlank()) return list

        try {
            val doc = Jsoup.parse(html)
            val table = doc.selectFirst("table.table.table-hover.table-bordered")
                ?: doc.selectFirst("table.table-bordered")
                ?: return emptyList()

            for (row in table.select("> tbody > tr, > tr")) {
                val cols = row.select("> td")
                if (cols.size >= 4 && cols[0].text().trim().replace(".", "").toIntOrNull() != null) {
                    val catName = cols[1].text().trim()
                    if (catName.isEmpty() || catName.equals("Total Credits", ignoreCase = true)) {
                        continue
                    }

                    val totalStr = cols[2].text().trim()
                    val rawEarned = cols[3].text().trim()
                    val earnedStr = if (rawEarned == "-" || rawEarned.isEmpty()) "0" else rawEarned

                    val total = totalStr.toDoubleOrNull() ?: 0.0
                    val earned = earnedStr.toDoubleOrNull() ?: 0.0

                    val onclick = if (cols.size >= 5) {
                        cols[4].selectFirst("button")?.attr("onclick").orEmpty()
                    } else {
                        ""
                    }
                    val extractedCode = regOptionRegex.find(onclick)?.groupValues?.getOrNull(1)
                        ?.trim()?.uppercase(Locale.ENGLISH).orEmpty()
                    val code = extractedCode.ifEmpty { inferCategoryCode(catName) }

                    list.add(
                        CreditBasketItem(
                            code = code,
                            category = catName,
                            totalCredits = total,
                            earnedCredits = earned
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing credits distribution categories", e)
        }
        return list
    }

    fun parseSubBaskets(html: String): List<CreditSubBasketItem> {
        val list = mutableListOf<CreditSubBasketItem>()
        if (html.isBlank()) return list

        try {
            val doc = Jsoup.parse(html)
            val subTable = doc.select("td[colspan] table.table").firstOrNull { tbl ->
                tbl.text().contains("Basket Name", ignoreCase = true)
            } ?: return emptyList()

            for (row in subTable.select("tbody > tr, tr")) {
                val cols = row.select("> td")
                if (cols.size >= 4) {
                    val name = cols[0].text().trim()
                    if (name.isEmpty()) continue
                    val minCr = cols[1].text().trim().replace("-", "0").toDoubleOrNull() ?: 0.0
                    val earnedCr = cols[2].text().trim().replace("-", "0").toDoubleOrNull() ?: 0.0
                    val remCr = cols[3].text().trim().replace("-", "0").toDoubleOrNull() ?: 0.0

                    list.add(
                        CreditSubBasketItem(
                            name = name,
                            minCredits = minCr,
                            earnedCredits = earnedCr,
                            remainingCredits = remCr
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing sub-baskets", e)
        }
        return list
    }

    fun parseCurriculumCourseMap(html: String): Map<String, CurriculumCourseMapping> {
        val map = mutableMapOf<String, CurriculumCourseMapping>()
        if (html.isBlank()) return map

        try {
            val doc = Jsoup.parse(html)
            val tabIdToCategoryCode = mutableMapOf<String, String>()
            for (link in doc.select("ul.nav-tabs a[href^=#]")) {
                val hrefId = link.attr("href").removePrefix("#").trim()
                val label = link.text().trim()
                val code = inferCategoryCode(label)
                if (hrefId.isNotEmpty() && code.isNotEmpty()) {
                    tabIdToCategoryCode[hrefId] = code
                }
            }

            for (pane in doc.select("div.tab-pane")) {
                val paneId = pane.id().trim()
                val catCode = tabIdToCategoryCode[paneId] ?: continue

                for (row in pane.select("tbody > tr")) {
                    val cols = row.select("> td")
                    if (cols.size >= 6 && cols[0].text().trim().toIntOrNull() != null) {
                        val subBasket = cols[1].text().trim()
                        val courseCode = cols[2].text().trim().uppercase(Locale.ENGLISH)
                        val credits = cols[5].text().trim().toDoubleOrNull() ?: 0.0
                        if (courseCode.isNotEmpty() && subBasket.isNotEmpty()) {
                            map[courseCode] = CurriculumCourseMapping(
                                courseCode = courseCode,
                                categoryCode = catCode,
                                subBasketName = subBasket,
                                credits = credits
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error parsing curriculum course map", e)
        }
        return map
    }
}