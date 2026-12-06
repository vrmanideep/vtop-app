package com.vtop.logic

import android.util.Log
import com.vtop.models.OutingModel
import org.jsoup.Jsoup

object OutingParser {

    private val leaveIdRegex = Regex("[A-Z]\\d{6,15}")

    fun parseGeneral(html: String): List<OutingModel> =
        parseLeaveTableOrSelection(html, targetType = "GENERAL", panelId = "panel-out")

    fun parseVacation(html: String): List<OutingModel> =
        parseLeaveTableOrSelection(html, targetType = "VACATION", panelId = "panel-vac")

    private fun parseLeaveTableOrSelection(
        html: String,
        targetType: String,
        panelId: String
    ): List<OutingModel> {
        val records = mutableListOf<OutingModel>()
        if (html.isBlank()) return records
        try {
            val doc = Jsoup.parse(html)

            val table = doc.selectFirst("table#BookingRequests")
            if (table != null) {
                val rows = table.select("tbody > tr")
                for (i in rows.indices) {
                    val cells = rows[i].select("td")
                    if (cells.size >= 11) {
                        val place = cells[2].text().trim()
                        val purpose = cells[3].text().trim()
                        val fromDate = cells[4].text().trim().split(" ").firstOrNull().orEmpty()
                        val fromTime = cells[5].text().trim()
                        val toDate = cells[6].text().trim().split(" ").firstOrNull().orEmpty()
                        val toTime = cells[7].text().trim().takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
                        val status = cells[9].text().trim()

                        val rowHtml = rows[i].outerHtml()
                        var leaveId = leaveIdRegex.find(rowHtml)?.value.orEmpty()

                        val downloadLink = cells[10].selectFirst("a[data-url]")
                        val dataUrl = downloadLink?.attr("data-url").orEmpty()
                        if (leaveId.isEmpty() && dataUrl.isNotEmpty()) {
                            leaveId = dataUrl.substringAfterLast("/").trim()
                        }

                        val canDownload = dataUrl.isNotEmpty() ||
                                (leaveId.isNotEmpty() && status.contains("Accepted", ignoreCase = true))

                        if (leaveId.isEmpty()) {
                            leaveId = "${targetType}_${System.currentTimeMillis()}_$i"
                        }

                        records.add(
                            OutingModel(
                                id = leaveId,
                                type = targetType,
                                place = place,
                                purpose = purpose,
                                fromDate = fromDate,
                                fromTime = fromTime,
                                toDate = toDate,
                                toTime = toTime,
                                status = status,
                                canDownload = canDownload
                            )
                        )
                    }
                }
                return records
            }

            val panel = doc.selectFirst("#$panelId") ?: return records
            val cards = panel.select(".ls-req")
            cards.forEachIndexed { idx, card ->
                val infoDiv = card.selectFirst("div") ?: return@forEachIndexed
                val place = infoDiv.selectFirst("b")?.text()?.trim().orEmpty()
                val smalls = infoDiv.select("small")
                val purpose = smalls.firstOrNull { !it.hasClass("ls-when") }?.text()?.trim().orEmpty()
                val whenSpans = infoDiv.select("small.ls-when span")

                val fromRaw = whenSpans.getOrNull(0)?.text()?.trim().orEmpty()
                val toRaw = whenSpans.getOrNull(1)?.text()?.trim().orEmpty()

                val fromDate = fromRaw.substringBefore(",").trim()
                val fromTime = fromRaw.substringAfter(",", "").trim()
                val toDate = toRaw.substringBefore(",").trim()
                val toTime = toRaw.substringAfter(",", "").trim()
                    .takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()

                val status = card.selectFirst(".ls-pill")?.text()?.trim().orEmpty()
                val leaveId = leaveIdRegex.find(card.outerHtml())?.value
                    ?: "${targetType}_SEL_${idx}_${fromDate}_${place.hashCode()}"
                val canDownload = status.contains("Accepted", ignoreCase = true)

                records.add(
                    OutingModel(
                        id = leaveId,
                        type = targetType,
                        place = place,
                        purpose = purpose,
                        fromDate = fromDate,
                        fromTime = fromTime,
                        toDate = toDate,
                        toTime = toTime,
                        status = status,
                        canDownload = canDownload
                    )
                )
            }
        } catch (e: Exception) {
            Log.e("OUTING_PARSER", "Failed parsing $targetType outings", e)
        }
        return records
    }

    fun parseWeekend(html: String): List<OutingModel> {
        val records = mutableListOf<OutingModel>()
        try {
            val doc = Jsoup.parse(html)
            val table = doc.selectFirst("table#BookingRequests") ?: return records
            val rows = table.select("tbody > tr")

            rows.forEachIndexed { index, row ->
                val cells = row.select("td")
                if (cells.size < 11) return@forEachIndexed

                val isWeekendFormat = cells.size >= 14
                val dateIndex = if (isWeekendFormat) 9 else 7
                val bookingIdIndex = if (isWeekendFormat) 10 else -1
                val statusIndex = if (isWeekendFormat) 12 else 9
                val downloadIndex = if (isWeekendFormat) 13 else 10

                fun text(idx: Int): String =
                    if (idx in 0 until cells.size) cells[idx].text().trim() else ""

                val place = text(4)
                val purpose = text(5)
                val timeStr = text(6)
                val dateStr = text(dateIndex).split(" ").firstOrNull().orEmpty()
                var status = text(statusIndex)

                var bookingId = ""
                val rowHtml = row.outerHtml()
                val downloadLink = cells[downloadIndex].selectFirst("a[data-leave-url]")

                val idMatch = leaveIdRegex.find(rowHtml)
                if (idMatch != null) {
                    bookingId = idMatch.value
                } else if (isWeekendFormat) {
                    val bookingIdText = text(bookingIdIndex)
                    if (bookingIdText.isNotBlank()) bookingId = bookingIdText
                }

                if (bookingId.isBlank() && downloadLink != null) {
                    bookingId = downloadLink.attr("data-leave-url").split("/").lastOrNull().orEmpty()
                }

                val canDownload = bookingId.isNotBlank() && status.equals("Outing Request Accepted", ignoreCase = true)
                if (status.contains("Accepted", ignoreCase = true)) {
                    status = "Approved"
                }

                val leaveId = bookingId.ifBlank { "WKND_${System.currentTimeMillis()}_$index" }
                val fromTime = timeStr.substringBefore("-").trim()
                val toTime = timeStr.substringAfter("-").trim()

                records.add(
                    OutingModel(
                        id = leaveId,
                        type = "WEEKEND",
                        place = place,
                        purpose = purpose,
                        fromDate = dateStr,
                        fromTime = fromTime,
                        toDate = dateStr,
                        toTime = toTime,
                        status = status,
                        canDownload = canDownload
                    )
                )
            }
        } catch (e: Exception) {
            Log.e("WKND_OUTING_PARSE", "Failed to parse weekend outings", e)
        }
        return records
    }

    fun parsePrefilledFormData(html: String?): Map<String, String>? {
        if (html.isNullOrEmpty()) return null
        try {
            val doc = Jsoup.parse(html)
            val jsonBom = doc.select("input#jsonBom").attr("value")
            if (jsonBom.isNotEmpty() && !jsonBom.equals("null", ignoreCase = true)) {
                return mapOf("error" to jsonBom)
            }

            val lockedBanner = doc.selectFirst(".locked-banner, .ls-blocked-card")
            if (lockedBanner != null && doc.selectFirst("form#outingForm") == null) {
                return mapOf("error" to lockedBanner.text().trim())
            }

            val appNo = doc.select("input#applicationNo").attr("value")
            if (appNo.isNullOrEmpty()) return null

            val maxAllowed = doc.select("input#maxAllowed").attr("value").takeIf { it.isNotBlank() } ?: "21"

            return mapOf(
                "name" to doc.select("input#name").attr("value"),
                "regNo" to doc.select("input#regNo").attr("value"),
                "appNo" to appNo,
                "gender" to doc.select("input#gender").attr("value"),
                "block" to doc.select("input#hostelBlock").attr("value"),
                "room" to doc.select("input#roomNo").attr("value"),
                "maxAllowed" to maxAllowed
            )
        } catch (_: Exception) {
            return null
        }
    }

    fun parseVacationFormData(html: String?): Map<String, String>? = parsePrefilledFormData(html)

    fun parseWeekendFormData(html: String?): Map<String, String>? {
        if (html.isNullOrEmpty()) return null
        try {
            val doc = Jsoup.parse(html)
            val jsonBom = doc.select("input#jsonBom").attr("value")
            if (jsonBom.isNotEmpty() && !jsonBom.equals("null", ignoreCase = true)) {
                return mapOf("error" to jsonBom)
            }

            val appNo = doc.select("input#applicationNo").attr("value")
            if (appNo.isNullOrEmpty()) return null

            return mapOf(
                "name" to doc.select("input#name").attr("value"),
                "regNo" to doc.select("input#regNo").attr("value"),
                "appNo" to appNo,
                "gender" to doc.select("input#gender").attr("value"),
                "block" to doc.select("input#hostelBlock").attr("value"),
                "room" to doc.select("input#roomNo").attr("value"),
                "parentContact" to doc.select("input#parentContactNumber").attr("value")
            )
        } catch (_: Exception) {
            return null
        }
    }
}