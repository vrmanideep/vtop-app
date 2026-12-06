package com.vtop.logic

import org.jsoup.Jsoup

data class BiometricLogEntry(
    val slNo: String,
    val punchDate: String,
    val punchTime: String,
    val venue: String
)

data class BiometricLogResult(
    val entries: List<BiometricLogEntry>,
    val infoMessage: String? = null
)

object BiometricLogParser {
    fun parse(html: String?): BiometricLogResult {
        if (html.isNullOrBlank()) return BiometricLogResult(emptyList(), "Empty response from VTOP")
        val doc = Jsoup.parse(html)

        val info = doc.select("#infomsg")
            .map { it.text().trim() }
            .firstOrNull { it.isNotEmpty() }

        val entries = mutableListOf<BiometricLogEntry>()
        val rows = doc.select("table tr")
        for (i in 1 until rows.size) {
            val tds = rows[i].select("td")
            if (tds.size >= 4) {
                val slNo = tds[0].text().trim()
                val date = tds[1].text().trim()
                val time = tds[2].text().trim()
                val venue = tds[3].text().trim()
                if (date.isNotEmpty() || time.isNotEmpty()) {
                    entries.add(BiometricLogEntry(slNo, date, time, venue))
                }
            }
        }
        return BiometricLogResult(entries = entries, infoMessage = info)
    }
}