package com.vtop.services

import android.content.Context
import android.net.Uri
import android.util.Log
import com.vtop.network.VtopClient
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import java.util.Locale

object TTExport {

    suspend fun exportCurrentSemesterTimetable(context: Context, client: VtopClient): Result<Uri> {
        val currentSem = Vault.getSelectedSemester(context)
        val semId = currentSem[0]?.takeIf { it.isNotBlank() }
            ?: Vault.getSemesterOptions(context).firstOrNull { it.name == currentSem[1] }?.id
            ?: return Result.failure(IllegalStateException("Semester ID unavailable"))

        return exportSemesterTimetable(context, client, semId)
    }

    suspend fun exportSemesterTimetable(
        context: Context,
        client: VtopClient,
        semesterSubId: String
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            require(semesterSubId.isNotBlank()) { "Semester ID unavailable" }

            Vault.getRegNo(context).takeIf { it.isNotBlank() && it != "-" }?.let { client.authorizedId = it }
            Log.d("TT_EXPORT", "Exporting sem=$semesterSubId auth=${client.authorizedId}")

            val fragment = client.fetchTimetableRawHtml(semesterSubId, null)
                ?: error("Failed fetching timetable")

            Log.d("TT_EXPORT", "Fragment length=${fragment.length}, sending HTML to Gotenberg")
            val fileName = "timetable_${semesterSubId.trim()}_${System.currentTimeMillis()}.png"
            H2P.htmlToPng(context, buildExportHtml(fragment), fileName)
        } catch (e: Exception) {
            Log.e("TT_EXPORT", "Export failed", e)
            Result.failure(e)
        }
    }

    suspend fun exportAdminTimetableHtml(
        context: Context,
        rawFragment: String,
        regNo: String = "",
        semId: String = ""
    ): Result<Uri> = withContext(Dispatchers.IO) {
        try {
            require(rawFragment.isNotBlank()) { "Timetable HTML unavailable" }
            val safeReg = regNo.trim().uppercase(Locale.ENGLISH).ifBlank { "student" }
            val safeSem = semId.trim().ifBlank { "sem" }
            val fileName = "timetable_${safeReg}_${safeSem}_${System.currentTimeMillis()}.png"
            H2P.htmlToPng(context, buildExportHtml(rawFragment), fileName)
        } catch (e: Exception) {
            Log.e("TT_EXPORT", "Admin export failed", e)
            Result.failure(e)
        }
    }

    private fun buildExportHtml(fragment: String): String {
        val document = Jsoup.parse(fragment).apply {
            select("script, nav, .navbar, .sidebar, .footer").remove()
        }
        val contentHtml = (
                document.getElementById("studentDetailsList")
                    ?: document.getElementById("getStudentDetails")
                    ?: document.body()
                ).outerHtml()

        return """
        <!DOCTYPE html>
        <html>
        <head>
            <meta charset="utf-8"/>
            <meta name="viewport" content="width=1920, initial-scale=1.0"/>
            <style>
                * { box-sizing: border-box; }
                html, body {
                    margin: 0; padding: 10px;
                    background: white !important;
                    width: 1920px !important; min-width: 1920px !important;
                    overflow: hidden !important;
                    font-family: Arial, sans-serif;
                }
                body { display: inline-block; }
                body, #studentDetailsList, #getStudentDetails { height: auto !important; }
                #studentDetailsList, #getStudentDetails { width: 100% !important; overflow: visible !important; }
                .table-responsive { width: 100% !important; overflow: visible !important; }
                table {
                    width: 100% !important;
                    border-collapse: collapse !important;
                    background: white !important;
                    margin-bottom: 12px !important;
                }
                td, th {
                    border: 1px solid #3c8dbc !important;
                    text-align: center !important;
                    vertical-align: middle !important;
                    color: black !important;
                    word-break: break-word !important;
                }
                th {
                    background: #3c8dbc !important;
                    color: white !important;
                    font-weight: bold !important;
                }
                select { display: none !important; }
                table:not(#timeTableStyle) {
                    table-layout: auto !important;
                    width: 100% !important;
                    margin-bottom: 8px !important;
                }
                table:not(#timeTableStyle) td, table:not(#timeTableStyle) th {
                    font-size: 11px !important;
                    padding: 3px !important;
                    line-height: 1.1 !important;
                    white-space: normal !important;
                }
                #timeTableStyle {
                    width: 100% !important;
                    table-layout: fixed !important;
                    border: 2px solid #3c8dbc !important;
                }
                #timeTableStyle td, #timeTableStyle th {
                    width: 4.3% !important;
                    font-size: 11px !important;
                    padding: 3px !important;
                    line-height: 1.25 !important;
                    overflow-wrap: break-word !important;
                }
                p { margin: 0 !important; }
                ul { margin-top: 4px !important; margin-bottom: 10px !important; }
                li { font-size: 12px !important; }
            </style>
        </head>
        <body>
            $contentHtml
        </body>
        </html>
        """.trimIndent()
    }
}