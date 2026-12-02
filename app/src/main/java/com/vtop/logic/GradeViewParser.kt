@file:Suppress("SpellCheckingInspection")

package com.vtop.logic

import android.content.Context
import android.util.Log
import com.vtop.utils.Vault
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.util.Locale

data class SemGradeViewItem(
    val courseCode: String,
    val courseTitle: String,
    val courseType: String,
    val credits: Double,
    val gradingType: String,
    val grandTotal: String,
    val grade: String,
    val detailCourseId: String,
    val isExcludedFromGpa: Boolean = false
)

object GradeViewParser {
    private const val TAG = "GRADE_VIEW_PARSER"
    private val DETAIL_ID_REGEX = Regex("""getGradeViewDetails\s*\(\s*['"]([^'"]+)['"]\s*\)""")

    fun parse(html: String, context: Context? = null): List<SemGradeViewItem> {
        val items = mutableListOf<SemGradeViewItem>()
        try {
            val creditLookup = buildCreditLookup(context)
            val doc = Jsoup.parse(html)
            val rows = doc.select("table.table-hover tr")

            for (row in rows) {
                val tds = row.select("> td")
                // Main course rows have 8 <td> cells and start with numeric Sl.No.
                if (tds.size >= 8 && tds[0].text().trim().toIntOrNull() != null) {
                    val code = tds[1].text().trim()
                    val title = tds[2].text().trim()
                    val type = tds[3].text().trim()
                    val gradingType = tds[4].text().trim()
                    val grandTotal = tds[5].text().trim()
                    val grade = tds[6].text().trim()
                    val onclick = tds[7].selectFirst("button")?.attr("onclick").orEmpty()
                    val detailId = DETAIL_ID_REGEX.find(onclick)?.groupValues?.getOrNull(1)?.trim().orEmpty()

                    val rowClass = row.attr("class").lowercase(Locale.ENGLISH)
                    val rowStyle = row.attr("style").lowercase(Locale.ENGLISH)
                    val isExcluded = rowClass.contains("lightgreen") || rowStyle.contains("#c0d8c0")

                    if (code.isNotEmpty() && grade.isNotEmpty()) {
                        val resolvedCredits = creditLookup[code.uppercase(Locale.ENGLISH)] ?: 0.0
                        items.add(
                            SemGradeViewItem(
                                courseCode = code,
                                courseTitle = title,
                                courseType = type,
                                credits = resolvedCredits,
                                gradingType = gradingType,
                                grandTotal = grandTotal,
                                grade = grade,
                                detailCourseId = detailId,
                                isExcludedFromGpa = isExcluded
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse Grade View HTML", e)
        }
        return items
    }

    private fun buildCreditLookup(context: Context?): Map<String, Double> {
        if (context == null) return emptyMap()
        val map = mutableMapOf<String, Double>()

        // 1. From Grade History
        Vault.getHistory(context).orEmpty().forEach { item ->
            val cr = item.credits.toDoubleOrNull()
            if (cr != null && cr > 0.0) {
                map[item.courseCode.trim().uppercase(Locale.ENGLISH)] = cr
            }
        }

        // 2. From CourseAttemptStore
        CourseAttemptStore.getAll(context).forEach { (code, attempts) ->
            val cr = attempts.firstNotNullOfOrNull { it.credits.toDoubleOrNull()?.takeIf { c -> c > 0.0 } }
            if (cr != null) {
                map.putIfAbsent(code.trim().uppercase(Locale.ENGLISH), cr)
            }
        }

        // 3. From Current Timetable (in case grades are viewed before history updates)
        Vault.getTimetable(context)?.registeredCourses?.groupBy {
            it.courseCode.trim().uppercase(Locale.ENGLISH)
        }?.forEach { (code, comps) ->
            val totalCr = comps.sumOf { it.credits }
            if (totalCr > 0.0) {
                map.putIfAbsent(code, totalCr)
            }
        }

        return map
    }

    fun getGradePoints(grade: String): Int {
        return when (grade.trim().uppercase(Locale.ENGLISH)) {
            "S" -> 10
            "A" -> 9
            "B" -> 8
            "C" -> 7
            "D" -> 6
            "E" -> 5
            "F", "N" -> 0
            else -> -1
        }
    }

    fun calculateSgpa(items: List<SemGradeViewItem>): Triple<Double, Double, Double> {
        var totalPoints = 0.0
        var countedCredits = 0.0
        var totalCredits = 0.0

        items.forEach { item ->
            if (!item.isExcludedFromGpa) {
                totalCredits += item.credits
                val pts = getGradePoints(item.grade)
                if (pts >= 0 && item.credits > 0.0) {
                    totalPoints += pts * item.credits
                    countedCredits += item.credits
                }
            }
        }

        val sgpa = if (countedCredits > 0.0) totalPoints / countedCredits else 0.0
        return Triple(sgpa, countedCredits, totalCredits)
    }

    fun toJson(items: List<SemGradeViewItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(JSONObject().apply {
                put("courseCode", item.courseCode)
                put("courseTitle", item.courseTitle)
                put("courseType", item.courseType)
                put("credits", item.credits)
                put("gradingType", item.gradingType)
                put("grandTotal", item.grandTotal)
                put("grade", item.grade)
                put("detailCourseId", item.detailCourseId)
                put("isExcludedFromGpa", item.isExcludedFromGpa)
            })
        }
        return arr.toString()
    }

    fun fromJson(raw: String, context: Context? = null): List<SemGradeViewItem> {
        return try {
            val creditLookup = buildCreditLookup(context)
            val arr = JSONArray(raw)
            val list = mutableListOf<SemGradeViewItem>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val code = obj.optString("courseCode")
                val cachedCr = obj.optDouble("credits", 0.0)
                val resolvedCr = if (cachedCr > 0.0) cachedCr else (creditLookup[code.uppercase(Locale.ENGLISH)] ?: 0.0)
                list.add(
                    SemGradeViewItem(
                        courseCode = code,
                        courseTitle = obj.optString("courseTitle"),
                        courseType = obj.optString("courseType"),
                        credits = resolvedCr,
                        gradingType = obj.optString("gradingType"),
                        grandTotal = obj.optString("grandTotal"),
                        grade = obj.optString("grade"),
                        detailCourseId = obj.optString("detailCourseId"),
                        isExcludedFromGpa = obj.optBoolean("isExcludedFromGpa", false)
                    )
                )
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }
}