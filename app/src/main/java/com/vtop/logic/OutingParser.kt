package com.vtop.logic

import android.util.Log
import com.vtop.models.OutingModel
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import java.text.SimpleDateFormat
import java.util.Locale

object OutingParser {

    private val leaveIdRegex = Regex("[A-Z]\\d{6,15}")
    private val deleteArgRegex = Regex("""deleteStudentBookingInfo\s*\(\s*['"]([A-Za-z0-9]+)['"]""")
    private val nonAlnumHeaderRegex = Regex("[^a-z0-9.]+")

    fun parseGeneral(html: String): List<OutingModel> =
        parseLeaveTableOrSelection(html, targetType = "GENERAL", panelId = "panel-out")

    fun parseVacation(html: String): List<OutingModel> =
        parseLeaveTableOrSelection(html, targetType = "VACATION", panelId = "panel-vac")

    private fun normalizeHeader(raw: String): String {
        return raw.trim()
            .lowercase(Locale.ENGLISH)
            .replace(Regex("\\s+"), " ")
            .trimEnd(':', '.', ' ')
            .replace(nonAlnumHeaderRegex, " ")
            .trim()
    }

    private fun cleanTime(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true) || trimmed == "-") {
            ""
        } else {
            trimmed
        }
    }

    private fun normalizeDate(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true) || trimmed == "-") return ""

        // Strip trailing time from ISO timestamps like "2026-05-16 00:00:00.0"
        val dateToken = trimmed.split(Regex("\\s+")).firstOrNull().orEmpty()
        if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(dateToken)) {
            return dateToken
        }

        // Parse "16 May 2026" or "16-May-2026" -> "2026-05-16"
        val normalizedInput = trimmed.replace("-", " ").replace(Regex("\\s+"), " ")
        return try {
            val parsed = SimpleDateFormat("d MMM yyyy", Locale.ENGLISH).parse(normalizedInput)
            if (parsed != null) {
                SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(parsed)
            } else {
                dateToken
            }
        } catch (_: Exception) {
            dateToken
        }
    }

    private fun dateAndTime(
        cellMap: Map<String, String>,
        dateHeader: String,
        timeHeader: String,
        combinedHeader: String
    ): Pair<String, String> {
        val date = cellMap[dateHeader].orEmpty()
        val time = cellMap[timeHeader].orEmpty()
        if (date.isNotEmpty() || time.isNotEmpty()) {
            return normalizeDate(date) to cleanTime(time)
        }

        val combined = cellMap[combinedHeader].orEmpty()
        if (combined.isEmpty()) return "" to ""

        if (combined.contains(",")) {
            val rawDate = combined.substringBefore(",").trim()
            val rawTime = combined.substringAfter(",", "").trim()
            return normalizeDate(rawDate) to cleanTime(rawTime)
        }

        val words = combined.split(Regex("\\s+"))
        if (words.size >= 4) {
            val dmy = "${words[0]} ${words[1]} ${words[2]}"
            val iso = normalizeDate(dmy)
            if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(iso)) {
                return iso to cleanTime(words.drop(3).joinToString(" "))
            }
        }
        return normalizeDate(combined) to ""
    }

    private fun extractPassAndCancelIds(row: Element): Pair<String, String> {
        var passId = ""
        var cancelId = ""

        for (el in row.select("a, button")) {
            val onclick = el.attr("onclick")
            val isDelete = onclick.contains("deleteStudentBookingInfo")

            if (el.tagName().equals("a", ignoreCase = true) && !isDelete) {
                if (passId.isEmpty()) {
                    val url = el.attr("data-url").ifBlank { el.attr("data-leave-url") }
                    if (url.isNotBlank()) {
                        passId = url.substringBefore("?").substringAfterLast("/").trim()
                    }
                }
            } else if (isDelete && cancelId.isEmpty()) {
                val raw = el.attr("data-bookingid").ifBlank {
                    el.attr("data-bookingId")
                }.ifBlank {
                    deleteArgRegex.find(onclick)?.groupValues?.getOrNull(1).orEmpty()
                }.trim()

                if (raw.isNotEmpty() && raw.all { it.isLetterOrDigit() }) {
                    cancelId = raw
                }
            }
        }
        return passId to cancelId
    }

    private fun extractNotice(doc: org.jsoup.nodes.Document, bookingTable: Element?): String {
        val jsonBom = doc.selectFirst("input#jsonBom")?.attr("value")?.trim().orEmpty()
        if (jsonBom.isNotEmpty() && !jsonBom.equals("null", ignoreCase = true)) {
            return jsonBom
        }

        for (span in doc.select("span[style]")) {
            if (bookingTable != null && span.parents().contains(bookingTable)) continue
            val style = span.attr("style").replace(" ", "").lowercase(Locale.ENGLISH)
            if (style.contains("color:red")) {
                val text = span.text().trim()
                if (text.isNotEmpty()) return text
            }
        }

        val lockedBanner = doc.selectFirst("div.locked-banner, div.lv-locked")
        if (lockedBanner != null) {
            val parts = lockedBanner.select("h2, h3, p")
                .map { it.text().trim() }
                .filter { it.isNotEmpty() }
            return if (parts.isNotEmpty()) parts.joinToString(" ") else lockedBanner.text().trim()
        }
        return ""
    }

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
                val headers = table.select("thead th, tr th")
                    .map { normalizeHeader(it.text()) }
                    .takeIf { it.isNotEmpty() }
                    ?: return records

                val rows = table.select("tbody > tr").ifEmpty { table.select("tr") }
                rows.forEachIndexed { i, row ->
                    val cells = row.select("td")
                    if (cells.isEmpty() || cells.size < headers.size) return@forEachIndexed

                    val cellMap = headers.zip(cells.map { it.text().replace(Regex("\\s+"), " ").trim() }).toMap()
                    val place = cellMap["place of visit"].orEmpty()
                    val purpose = cellMap["purpose of visit"].orEmpty()
                    val (fromDate, fromTime) = dateAndTime(cellMap, "from date", "from time", "from")
                    val (toDate, toTime) = dateAndTime(cellMap, "to date", "to time", "to")
                    val status = cellMap["status"].orEmpty()

                    val (passId, cancelId) = extractPassAndCancelIds(row)
                    var leaveId = passId.ifBlank { cancelId }
                        .ifBlank { leaveIdRegex.find(row.outerHtml())?.value.orEmpty() }

                    val canDownload = passId.isNotEmpty() ||
                            (leaveId.isNotEmpty() &&
                                    (status.contains("Accepted", ignoreCase = true) ||
                                            status.contains("Approved", ignoreCase = true)))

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
                return records
            }

            // Fallback: Hostel Leave Outings selection page (#panel-out / #panel-vac)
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

                val fromDate = normalizeDate(fromRaw.substringBefore(",").trim())
                val fromTime = cleanTime(fromRaw.substringAfter(",", ""))
                val toDate = normalizeDate(toRaw.substringBefore(",").trim())
                val toTime = cleanTime(toRaw.substringAfter(",", ""))

                val status = card.selectFirst(".ls-pill")?.text()?.trim().orEmpty()
                val leaveId = leaveIdRegex.find(card.outerHtml())?.value
                    ?: "${targetType}_SEL_${idx}_${fromDate}_${place.hashCode()}"
                val canDownload = status.contains("Accepted", ignoreCase = true) ||
                        status.contains("Approved", ignoreCase = true)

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
            val headers = table.select("thead th, tr th")
                .map { normalizeHeader(it.text()) }
                .takeIf { it.isNotEmpty() }
                ?: return records

            val rows = table.select("tbody > tr").ifEmpty { table.select("tr") }
            rows.forEachIndexed { index, row ->
                val cells = row.select("td")
                if (cells.isEmpty() || cells.size < headers.size) return@forEachIndexed

                val cellMap = headers.zip(cells.map { it.text().replace(Regex("\\s+"), " ").trim() }).toMap()
                val place = cellMap["place of visit"].orEmpty()
                val purpose = cellMap["purpose of visit"].orEmpty()
                val timeStr = cellMap["time"].orEmpty()
                val dateStr = normalizeDate(cellMap["date"].orEmpty())
                var status = cellMap["status"].orEmpty()

                val (passId, cancelId) = extractPassAndCancelIds(row)
                val bookingId = passId.ifBlank { cancelId }
                    .ifBlank { leaveIdRegex.find(row.outerHtml())?.value.orEmpty() }

                val canDownload = bookingId.isNotBlank() &&
                        (status.contains("Accepted", ignoreCase = true) ||
                                status.contains("Approved", ignoreCase = true))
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
            val form = doc.selectFirst("form#outingForm")
            val notice = extractNotice(doc, doc.selectFirst("table#BookingRequests"))
            if (notice.isNotEmpty() && form == null) {
                return mapOf("error" to notice)
            }
            if (notice.isNotEmpty() && doc.select("input#applicationNo").attr("value").isBlank()) {
                return mapOf("error" to notice)
            }

            val appNo = doc.select("input#applicationNo").attr("value")
            if (appNo.isNullOrEmpty()) return null

            val maxAllowed = doc.select("input#maxAllowed").attr("value")
                .takeIf { it.isNotBlank() && it.toIntOrNull()?.let { d -> d > 0 } == true }
                ?: "21"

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
            val notice = extractNotice(doc, doc.selectFirst("table#BookingRequests"))
            val appNo = doc.select("input#applicationNo").attr("value")
            if (notice.isNotEmpty() && appNo.isBlank()) {
                return mapOf("error" to notice)
            }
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