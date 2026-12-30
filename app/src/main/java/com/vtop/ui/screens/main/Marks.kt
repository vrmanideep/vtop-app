@file:Suppress("SpellCheckingInspection")
package com.vtop.ui.screens.main

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.composables.icons.lucide.*
import com.vtop.core.*
import com.vtop.logic.*
import com.vtop.models.*
import com.vtop.sync.*
import com.vtop.ui.components.InlineSemesterPicker
import com.vtop.utils.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val MarksPrimaryAccent = Color(0xFF0090FF)
private val MarksColorSuccess = Color(0xFF4ADE80)
private val MarksColorWarning = Color(0xFFF97316)
private val MarksColorDanger = Color(0xFFF87171)

private val MarksColorSGrade = Color(0xFFA855F7) // Purple
private val MarksColorAGrade = Color(0xFF4ADE80) // Green
private val MarksColorBGrade = Color(0xFF60A5FA) // Blue
private val MarksColorCGrade = Color(0xFF2DD4BF) // Teal
private val MarksColorDGrade = Color(0xFFFBBF24) // Amber
private val MarksColorEGrade = Color(0xFFF97316) // Orange
private val MarksColorFGrade = Color(0xFFF87171) // Red

data class UiMarkDetail(
    val title: String,
    val scoredMaxStr: String,
    val wgtMaxStr: String
)

data class UiMarkComponent(
    val name: String,
    val gainedRaw: Double,
    val totalRaw: Double,
    val details: List<UiMarkDetail>
)

data class UiMark(
    val courseCode: String,
    val courseType: String,
    val courseTitle: String,
    val gainedRaw: Double,
    val totalRaw: Double,
    val components: List<UiMarkComponent>
)

private data class PlannedCourseEntry(
    val id: String,
    val semesterId: String,
    val semesterName: String,
    val courseCode: String,
    val courseTitle: String,
    val credits: Double,
    val grade: String
)

private data class ReportCourseRow(
    val key: String,
    val effectiveIndex: Int?,
    val defaultIncludedInCgpa: Boolean,
    val item: GradeHistoryItem
)

private data class ReportSemester(
    val semester: String,
    val courses: List<ReportCourseRow>,
    val gpa: Double,
    val totalCredits: Double,
    val countedCredits: Double
)

private data class GradeRangeCutoff(
    val grade: String,
    val rawText: String,
    val minInclusive: Double?,
    val maxExclusive: Double?,
    val hasPolicyNote: Boolean
)

private enum class HistorySortOption(
    val label: String,
    val isSemesterGrouped: Boolean,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    SEMESTER_DESC("Semester (Newest First)", true, Lucide.CalendarArrowDown),
    SEMESTER_ASC("Semester (Oldest First)", true, Lucide.CalendarArrowUp),
    GRADE_DESC("Grade (High to Low)", false, Lucide.ArrowDownWideNarrow),
    GRADE_ASC("Grade (Low to High)", false, Lucide.ArrowUpNarrowWide),
    CREDITS_DESC("Credits (High to Low)", false, Lucide.ArrowDown10),
    CREDITS_ASC("Credits (Low to High)", false, Lucide.ArrowUp01),
    CODE_ASC("Course Code (A–Z)", false, Lucide.ArrowDownAZ),
    CODE_DESC("Course Code (Z–A)", false, Lucide.ArrowUpZA)
}

private fun extractSemesterCourses(
    semId: String,
    semName: String,
    timetable: TimetableModel?,
    marksData: List<CourseMark>,
    alreadyGradedCodes: Set<String>
): List<PlannedCourseEntry> {
    val regList: List<TimetableModel.RegisteredCourse> = timetable?.registeredCourses ?: emptyList()
    if (regList.isNotEmpty()) {
        return regList
            .groupBy { it.courseCode.trim().uppercase(Locale.ENGLISH) }
            .filterKeys { it.isNotEmpty() && !alreadyGradedCodes.contains(it) }
            .values
            .mapIndexed { idx, components ->
                val first = components.first()
                val code = first.courseCode.trim()
                val title = first.courseName.trim().ifBlank { code }
                val totalCredits = components.sumOf { it.credits }
                PlannedCourseEntry(
                    id = "plan_${semId}_${idx}_$code",
                    semesterId = semId,
                    semesterName = semName,
                    courseCode = code,
                    courseTitle = title,
                    credits = totalCredits.takeIf { it > 0.0 } ?: 3.0,
                    grade = "A"
                )
            }
            .sortedBy { it.courseCode }
    }

    return marksData
        .groupBy { it.courseCode.trim().uppercase(Locale.ENGLISH) }
        .filterKeys { !alreadyGradedCodes.contains(it) }
        .values
        .mapIndexed { idx, group ->
            val first = group.first()
            val hasEth = group.any { it.courseType.uppercase(Locale.ENGLISH).contains("ETH") }
            val hasElaOrEpj = group.any {
                val t = it.courseType.uppercase(Locale.ENGLISH)
                t.contains("ELA") || t.contains("EPJ")
            }
            val fallbackCredits = when {
                hasEth && hasElaOrEpj -> 4.0
                group.any { it.courseType.uppercase(Locale.ENGLISH).contains("TH") } -> 3.0
                else -> 2.0
            }
            PlannedCourseEntry(
                id = "plan_${semId}_${idx}_${first.courseCode}",
                semesterId = semId,
                semesterName = semName,
                courseCode = first.courseCode.trim(),
                courseTitle = first.courseTitle.trim().ifBlank { first.courseCode.trim() },
                credits = fallbackCredits,
                grade = "A"
            )
        }
        .sortedBy { it.courseCode }
}

private fun buildAllInProgressCourses(
    context: Context,
    activeTimetable: TimetableModel?,
    activeMarksData: List<CourseMark>,
    historyData: List<GradeHistoryItem>,
    attemptsMap: Map<String, List<CourseAttemptRecord>>
): List<PlannedCourseEntry> {
    val alreadyGradedCodes = historyData
        .map { it.courseCode.trim().uppercase(Locale.ENGLISH) }
        .filter { it.isNotEmpty() }
        .toSet()

    val selectedSem = Vault.getSelectedSemester(context)
    val activeSemId = selectedSem[0]?.trim().orEmpty()
    val activeSemName = selectedSem[1]?.trim().orEmpty().ifBlank { "Current Semester" }

    val gradedSemIds = buildSemesterOptionMap(context, historyData, attemptsMap)
        .values
        .map { it.id.trim() }
        .filter { it.isNotEmpty() }
        .toSet()

    val allSemOptions = Vault.getSemesterOptions(context)
    val candidateSemesters = mutableListOf<SemesterOption>()

    if (activeSemId.isNotEmpty() && !gradedSemIds.contains(activeSemId)) {
        candidateSemesters.add(SemesterOption(activeSemId, activeSemName))
    }

    val latestGradedSemId = gradedSemIds.maxOrNull().orEmpty()
    allSemOptions.forEach { opt ->
        val id = opt.id.trim()
        if (id.isNotEmpty() &&
            id != activeSemId &&
            !gradedSemIds.contains(id) &&
            (latestGradedSemId.isEmpty() || id > latestGradedSemId)
        ) {
            candidateSemesters.add(opt)
        }
    }

    if (candidateSemesters.isEmpty() && activeSemId.isNotEmpty()) {
        candidateSemesters.add(SemesterOption(activeSemId, activeSemName))
    }

    val combined = mutableListOf<PlannedCourseEntry>()
    val seenCodes = mutableSetOf<String>()

    candidateSemesters.forEach { sem ->
        val isPrimary = sem.id == activeSemId
        val tt = if (isPrimary) {
            activeTimetable ?: Vault.getTimetableForSem(context, sem.id)
        } else {
            Vault.getTimetableForSem(context, sem.id)
        }
        val mks = if (isPrimary) {
            activeMarksData.ifEmpty { Vault.getMarksForSem(context, sem.id) }
        } else {
            Vault.getMarksForSem(context, sem.id)
        }

        val entries = extractSemesterCourses(
            semId = sem.id,
            semName = sem.name.ifBlank { sem.id },
            timetable = tt,
            marksData = mks,
            alreadyGradedCodes = alreadyGradedCodes + seenCodes
        )
        entries.forEach { entry ->
            seenCodes.add(entry.courseCode.trim().uppercase(Locale.ENGLISH))
            combined.add(entry)
        }
    }

    return combined
}

private data class GradeDetailAssessmentRow(
    val slNo: String,
    val title: String,
    val maxMark: String,
    val weightagePercent: String,
    val status: String,
    val scoredMark: String,
    val weightageMark: String
)

private data class GradeDetailComponentTable(
    val classNumber: String,
    val courseType: String,
    val rows: List<GradeDetailAssessmentRow>,
    val totalWeightageMark: String
)

private data class ParsedGradeViewDetail(
    val semesterSubId: String,
    val semesterName: String,
    val courseId: String,
    val courseCode: String,
    val courseTitle: String,
    val courseType: String,
    val gradingType: String,
    val grandTotal: Double,
    val grandTotalText: String,
    val grade: String,
    val classStrength: Int,
    val gradingStrength: Int,
    val mean: Double,
    val sd: Double,
    val gradeCutoffs: List<GradeRangeCutoff>,
    val sPolicyNote: String?,
    val componentTables: List<GradeDetailComponentTable>
)

private fun ParsedGradeViewDetail.toJsonString(): String {
    val root = JSONObject().apply {
        put("semesterSubId", semesterSubId)
        put("semesterName", semesterName)
        put("courseId", courseId)
        put("courseCode", courseCode)
        put("courseTitle", courseTitle)
        put("courseType", courseType)
        put("gradingType", gradingType)
        put("grandTotal", grandTotal)
        put("grandTotalText", grandTotalText)
        put("grade", grade)
        put("classStrength", classStrength)
        put("gradingStrength", gradingStrength)
        put("mean", mean)
        put("sd", sd)
        put("sPolicyNote", sPolicyNote ?: JSONObject.NULL)

        val cutoffsArr = JSONArray()
        gradeCutoffs.forEach { c ->
            cutoffsArr.put(JSONObject().apply {
                put("grade", c.grade)
                put("rawText", c.rawText)
                put("minInclusive", c.minInclusive ?: JSONObject.NULL)
                put("maxExclusive", c.maxExclusive ?: JSONObject.NULL)
                put("hasPolicyNote", c.hasPolicyNote)
            })
        }
        put("gradeCutoffs", cutoffsArr)

        val tablesArr = JSONArray()
        componentTables.forEach { t ->
            val rowsArr = JSONArray()
            t.rows.forEach { r ->
                rowsArr.put(JSONObject().apply {
                    put("slNo", r.slNo)
                    put("title", r.title)
                    put("maxMark", r.maxMark)
                    put("weightagePercent", r.weightagePercent)
                    put("status", r.status)
                    put("scoredMark", r.scoredMark)
                    put("weightageMark", r.weightageMark)
                })
            }
            tablesArr.put(JSONObject().apply {
                put("classNumber", t.classNumber)
                put("courseType", t.courseType)
                put("totalWeightageMark", t.totalWeightageMark)
                put("rows", rowsArr)
            })
        }
        put("componentTables", tablesArr)
    }
    return root.toString()
}

private fun parseGradeViewDetailFromJson(raw: String): ParsedGradeViewDetail? {
    return try {
        val root = JSONObject(raw)
        val cutoffs = mutableListOf<GradeRangeCutoff>()
        val cutoffsArr = root.optJSONArray("gradeCutoffs")
        if (cutoffsArr != null) {
            for (i in 0 until cutoffsArr.length()) {
                val obj = cutoffsArr.optJSONObject(i) ?: continue
                cutoffs.add(
                    GradeRangeCutoff(
                        grade = obj.optString("grade"),
                        rawText = obj.optString("rawText"),
                        minInclusive = if (obj.isNull("minInclusive")) null else obj.optDouble("minInclusive"),
                        maxExclusive = if (obj.isNull("maxExclusive")) null else obj.optDouble("maxExclusive"),
                        hasPolicyNote = obj.optBoolean("hasPolicyNote", false)
                    )
                )
            }
        }

        val tables = mutableListOf<GradeDetailComponentTable>()
        val tablesArr = root.optJSONArray("componentTables")
        if (tablesArr != null) {
            for (i in 0 until tablesArr.length()) {
                val tObj = tablesArr.optJSONObject(i) ?: continue
                val rows = mutableListOf<GradeDetailAssessmentRow>()
                val rowsArr = tObj.optJSONArray("rows")
                if (rowsArr != null) {
                    for (j in 0 until rowsArr.length()) {
                        val rObj = rowsArr.optJSONObject(j) ?: continue
                        rows.add(
                            GradeDetailAssessmentRow(
                                slNo = rObj.optString("slNo"),
                                title = rObj.optString("title"),
                                maxMark = rObj.optString("maxMark"),
                                weightagePercent = rObj.optString("weightagePercent"),
                                status = rObj.optString("status"),
                                scoredMark = rObj.optString("scoredMark"),
                                weightageMark = rObj.optString("weightageMark")
                            )
                        )
                    }
                }
                tables.add(
                    GradeDetailComponentTable(
                        classNumber = tObj.optString("classNumber"),
                        courseType = tObj.optString("courseType"),
                        rows = rows,
                        totalWeightageMark = tObj.optString("totalWeightageMark")
                    )
                )
            }
        }

        val title = root.optString("courseTitle")
        if (title.isBlank()) return null

        ParsedGradeViewDetail(
            semesterSubId = root.optString("semesterSubId"),
            semesterName = root.optString("semesterName"),
            courseId = root.optString("courseId"),
            courseCode = root.optString("courseCode"),
            courseTitle = title,
            courseType = root.optString("courseType"),
            gradingType = root.optString("gradingType"),
            grandTotal = root.optDouble("grandTotal", 0.0),
            grandTotalText = root.optString("grandTotalText"),
            grade = root.optString("grade"),
            classStrength = root.optInt("classStrength", 0),
            gradingStrength = root.optInt("gradingStrength", 0),
            mean = root.optDouble("mean", 0.0),
            sd = root.optDouble("sd", 0.0),
            gradeCutoffs = cutoffs,
            sPolicyNote = if (root.isNull("sPolicyNote")) null else root.optString("sPolicyNote").takeIf { it.isNotBlank() },
            componentTables = tables
        )
    } catch (_: Exception) {
        null
    }
}

private fun getGradeColor(grade: String): Color {
    return when (grade.trim().uppercase(Locale.getDefault())) {
        "S" -> MarksColorSGrade
        "A" -> MarksColorAGrade
        "B" -> MarksColorBGrade
        "C" -> MarksColorCGrade
        "D" -> MarksColorDGrade
        "E" -> MarksColorEGrade
        "F", "N" -> MarksColorFGrade
        else -> Color.Gray
    }
}

private fun getMarksColor(gained: Double, total: Double): Color {
    if (total <= 0.0) return MarksPrimaryAccent
    val pct = (gained / total) * 100
    return when {
        pct > 85.0 -> MarksColorSuccess
        pct >= 50.0 -> MarksPrimaryAccent
        pct >= 25.0 -> MarksColorWarning
        else -> MarksColorDanger
    }
}

private fun formatVal(v: Double): String {
    return if (v % 1.0 == 0.0) {
        v.toInt().toString()
    } else {
        String.format(Locale.US, "%.2f", v).removeSuffix("0").removeSuffix(".")
    }
}

private fun formatNumStr(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return "0"
    val d = trimmed.toDoubleOrNull() ?: return trimmed
    return formatVal(d)
}

private fun cleanMark(value: Any?): String {
    val strVal = value?.toString()?.trim() ?: return "-"
    val d = strVal.toDoubleOrNull() ?: return strVal
    return formatVal(d)
}
private fun getCourseTypePriority(type: String): Int = AllRepo.courseTypePriority(type)
private fun getBestAttemptTotals(mark: CourseMark): Pair<Double, Double> {
    val detailsList = mark.details

    if (detailsList.isEmpty()) {
        return Pair(0.0, 0.0)
    }

    val groups = detailsList.groupBy { detail ->
        detail.title.replace("Re Evaluation ", "", ignoreCase = true).trim().uppercase()
    }

    var totalGained = 0.0
    var totalMax = 0.0

    groups.forEach { (_, detailsInGroup) ->
        val bestAttempt = detailsInGroup.maxByOrNull { it.weightageMark }
        totalGained += bestAttempt?.weightageMark ?: 0.0
        totalMax += bestAttempt?.weightagePercent ?: 0.0
    }

    return Pair(totalGained, totalMax)
}

private fun getGradePoints(grade: String): Int {
    return when (grade.trim().uppercase(Locale.getDefault())) {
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

private fun getGradeRank(grade: String): Int {
    return when (grade.trim().uppercase(Locale.getDefault())) {
        "S" -> 10
        "A" -> 9
        "B" -> 8
        "C" -> 7
        "D" -> 6
        "E" -> 5
        "P" -> 4
        "F", "N", "U" -> 1
        else -> 0
    }
}

private fun calculateSemesterGPA(courses: List<GradeHistoryItem>): Double {
    var totalPoints = 0.0
    var totalCredits = 0.0
    courses.forEach { course ->
        val pts = getGradePoints(course.grade)
        if (pts >= 0) {
            val cred = course.credits.toDoubleOrNull() ?: 0.0
            totalPoints += (pts * cred)
            totalCredits += cred
        }
    }
    return if (totalCredits > 0) totalPoints / totalCredits else 0.0
}

private fun parseExamMonth(month: String): YearMonth {
    return try {
        val cleanMonth = month.trim().split("-").let {
            if (it.size == 2) {
                it[0].lowercase().replaceFirstChar { c -> c.uppercase() } + "-" + it[1]
            } else month
        }
        val formatter = DateTimeFormatter.ofPattern("MMM-yyyy", Locale.ENGLISH)
        YearMonth.parse(cleanMonth, formatter)
    } catch (_: Exception) {
        YearMonth.of(1900, 1)
    }
}

private fun inferSemesterName(examMonth: String): String? {
    val parts = examMonth.trim().split("-")
    if (parts.size != 2) return null
    val year = parts[1].trim().toIntOrNull() ?: return null
    val mon = parts[0].trim().lowercase(Locale.ENGLISH).take(3)
    val shortNext = ((year + 1) % 100).toString().padStart(2, '0')
    val shortCurr = (year % 100).toString().padStart(2, '0')
    return when (mon) {
        "oct", "nov", "dec" -> "Fall $year-$shortNext"
        "jan", "feb" -> "Fall ${year - 1}-$shortCurr"
        "mar", "apr", "may" -> "Winter ${year - 1}-$shortCurr"
        "jun" -> "Summer 1 ${year - 1}-$shortCurr"
        "jul", "aug" -> "Summer 2 ${year - 1}-$shortCurr"
        else -> null
    }
}

private fun buildSemesterOptionMap(
    context: Context,
    historyData: List<GradeHistoryItem>,
    attemptsMap: Map<String, List<CourseAttemptRecord>> = emptyMap()
): Map<String, SemesterOption> {
    val allMonths = (historyData.map { it.examMonth.trim() } +
            attemptsMap.values.flatten().map { it.examMonth.trim() })
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedBy { parseExamMonth(it) }

    if (allMonths.isEmpty()) return emptyMap()

    val currentSemId = Vault.getSelectedSemester(context)[0]?.trim().orEmpty()
    val list2 = Vault.getSemesterOptions(context)
        .filter { it.id.trim() != currentSemId }
        .reversed()

    val paired = mutableMapOf<String, SemesterOption>()
    for (i in allMonths.indices) {
        val opt = list2.getOrNull(i)
        if (opt != null) {
            paired[allMonths[i]] = opt
        } else {
            val fallbackName = inferSemesterName(allMonths[i])
            if (fallbackName != null) {
                paired[allMonths[i]] = SemesterOption("", fallbackName)
            }
        }
    }
    return paired
}

private fun buildSemesterNameMap(
    context: Context,
    historyData: List<GradeHistoryItem>,
    attemptsMap: Map<String, List<CourseAttemptRecord>> = emptyMap()
): Map<String, String> {
    return buildSemesterOptionMap(context, historyData, attemptsMap)
        .mapValues { it.value.name.trim() }
        .filterValues { it.isNotEmpty() }
}

private fun buildTranscriptHistoryList(
    historyData: List<GradeHistoryItem>,
    attemptsMap: Map<String, List<CourseAttemptRecord>>
): List<GradeHistoryItem> {
    val result = mutableListOf<GradeHistoryItem>()
    historyData.forEach { effItem ->
        val normCode = effItem.courseCode.trim().uppercase(Locale.ENGLISH)
        val attempts = attemptsMap[normCode]
            ?.sortedBy { parseExamMonth(it.examMonth) }
            .orEmpty()

        if (attempts.size > 1) {
            attempts.forEach { att ->
                if (att.examMonth.equals(effItem.examMonth, ignoreCase = true)) {
                    result.add(effItem)
                } else {
                    result.add(
                        GradeHistoryItem(
                            courseCode = att.courseCode,
                            courseTitle = att.courseTitle.ifBlank { effItem.courseTitle },
                            courseType = att.courseType,
                            credits = att.credits,
                            grade = att.grade,
                            examMonth = att.examMonth,
                            courseDistribution = effItem.courseDistribution
                        )
                    )
                }
            }
        } else {
            result.add(effItem)
        }
    }
    return result
}

private fun parseCourseIdMapFromGradeViewHtml(html: String): Map<String, String> {
    val doc = Jsoup.parse(html)
    val result = mutableMapOf<String, String>()
    val idRegex = Regex("""getGradeViewDetails\s*\(\s*['"]([^'"]+)['"]\s*\)""")

    for (row in doc.select("tr")) {
        val tds = row.select("> td")
        if (tds.size >= 8) {
            val code = tds[1].text().trim().uppercase(Locale.ENGLISH)
            val onclick = tds[7].selectFirst("button")?.attr("onclick").orEmpty()
            val match = idRegex.find(onclick)
            if (code.isNotEmpty() && match != null) {
                result[code] = match.groupValues[1].trim()
            }
        }
    }
    return result
}

private fun parseGradeRangeCutoff(grade: String, rawCellText: String, hasHash: Boolean): GradeRangeCutoff {
    val cleaned = rawCellText.replace("#", "").replace("\\s+".toRegex(), " ").trim()
    val geMatch = Regex(""">=\s*(\d+(?:\.\d+)?)""").find(cleaned)
    val ltMatch = Regex("""<\s*(\d+(?:\.\d+)?)""").find(cleaned)
    return GradeRangeCutoff(
        grade = grade,
        rawText = cleaned,
        minInclusive = geMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull(),
        maxExclusive = ltMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull(),
        hasPolicyNote = hasHash
    )
}

private fun parseGradeViewDetailsHtml(
    html: String,
    semesterSubId: String,
    semesterName: String,
    courseId: String,
    targetCourseCode: String
): ParsedGradeViewDetail? {
    val doc = Jsoup.parse(html)
    val normalizedTarget = targetCourseCode.trim().uppercase(Locale.ENGLISH)

    var courseTitle = ""
    var courseType = ""
    var gradingType = ""
    var grandTotalText = ""
    var grade = ""

    for (row in doc.select("tr")) {
        val tds = row.select("> td")
        if (tds.size >= 7 && tds[1].text().trim().equals(normalizedTarget, ignoreCase = true)) {
            courseTitle = tds[2].text().trim()
            courseType = tds[3].text().trim()
            gradingType = tds[4].text().trim()
            grandTotalText = tds[5].text().trim()
            grade = tds[6].text().trim()
            break
        }
    }

    if (courseTitle.isEmpty()) return null

    var classStrength = 0
    var gradingStrength = 0
    var mean = 0.0
    var sd = 0.0
    val cutoffs = mutableListOf<GradeRangeCutoff>()
    var sPolicyNote: String? = null
    val componentTables = mutableListOf<GradeDetailComponentTable>()

    val nestedTables = doc.select("td[colspan] > table")
    for (tbl in nestedTables) {
        val headerText = tbl.select("tr").firstOrNull()?.text().orEmpty()
        if (headerText.contains("Class Strength", ignoreCase = true) && headerText.contains("Mean", ignoreCase = true)) {
            val rows = tbl.select("tr")
            val dataRow = rows.getOrNull(2)
            val cells = dataRow?.select("td").orEmpty()
            if (cells.size >= 11) {
                classStrength = cells[0].text().trim().toIntOrNull() ?: 0
                gradingStrength = cells[1].text().trim().toIntOrNull() ?: 0
                mean = cells[2].text().trim().toDoubleOrNull() ?: 0.0
                sd = cells[3].text().trim().toDoubleOrNull() ?: 0.0
                val gradeLabels = listOf("S", "A", "B", "C", "D", "E", "F")
                gradeLabels.forEachIndexed { idx, gLabel ->
                    val cell = cells[4 + idx]
                    val hasHash = cell.text().contains("#")
                    cutoffs.add(parseGradeRangeCutoff(gLabel, cell.text(), hasHash))
                }
            }
            val noteRow = rows.getOrNull(3)
            if (noteRow != null && noteRow.text().contains("#")) {
                sPolicyNote = noteRow.text().trim()
            }
        } else if (headerText.contains("Class Number", ignoreCase = true)) {
            val rows = tbl.select("tr")
            val topHeaders = rows.firstOrNull()?.select("th").orEmpty()
            val classNumber = topHeaders.getOrNull(0)?.text()?.substringAfter(":")?.trim().orEmpty()
            val compType = topHeaders.getOrNull(1)?.text()?.substringAfter(":")?.trim().orEmpty()

            val assessmentRows = mutableListOf<GradeDetailAssessmentRow>()
            var totalWgtMark = ""

            for (i in 2 until rows.size) {
                val r = rows[i]
                val ths = r.select("th")
                if (ths.size >= 2 && r.text().contains("Total", ignoreCase = true)) {
                    totalWgtMark = ths.last()?.text()?.trim().orEmpty()
                    continue
                }
                val tds = r.select("td")
                if (tds.size >= 7) {
                    assessmentRows.add(
                        GradeDetailAssessmentRow(
                            slNo = tds[0].text().trim(),
                            title = tds[1].text().trim(),
                            maxMark = cleanMark(tds[2].text()),
                            weightagePercent = cleanMark(tds[3].text()),
                            status = tds[4].text().trim(),
                            scoredMark = cleanMark(tds[5].text()),
                            weightageMark = cleanMark(tds[6].text())
                        )
                    )
                }
            }

            componentTables.add(
                GradeDetailComponentTable(
                    classNumber = classNumber,
                    courseType = compType,
                    rows = assessmentRows,
                    totalWeightageMark = cleanMark(totalWgtMark)
                )
            )
        }
    }

    return ParsedGradeViewDetail(
        semesterSubId = semesterSubId,
        semesterName = semesterName,
        courseId = courseId,
        courseCode = normalizedTarget,
        courseTitle = courseTitle,
        courseType = courseType,
        gradingType = gradingType,
        grandTotal = grandTotalText.toDoubleOrNull() ?: 0.0,
        grandTotalText = cleanMark(grandTotalText),
        grade = grade,
        classStrength = classStrength,
        gradingStrength = gradingStrength,
        mean = mean,
        sd = sd,
        gradeCutoffs = cutoffs,
        sPolicyNote = sPolicyNote,
        componentTables = componentTables
    )
}

private suspend fun loadGradeDetailWithCache(
    context: Context,
    course: GradeHistoryItem,
    historyData: List<GradeHistoryItem>,
    forceRefresh: Boolean,
    directSemId: String? = null,
    directSemName: String? = null,
    directCourseId: String? = null
): Result<ParsedGradeViewDetail> = withContext(Dispatchers.IO) {
    try {
        val prefs = context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
        val semId: String
        val semName: String
        val examMonth = course.examMonth
        if (!directSemId.isNullOrBlank()) {
            semId = directSemId.trim()
            semName = directSemName?.trim().orEmpty().ifBlank { examMonth }
        } else {
            val attemptsMap = CourseAttemptStore.getAll(context)
            val semOptionMap = buildSemesterOptionMap(context, historyData, attemptsMap)
            val semOption = semOptionMap[examMonth.trim()]
            semId = semOption?.id?.trim().orEmpty()
            semName = semOption?.name?.trim().orEmpty().ifBlank { examMonth }
        }

        if (semId.isEmpty()) {
            return@withContext Result.failure(Exception("Semester ID not found for $examMonth. Sync once to refresh semesters."))
        }

        val normCode = course.courseCode.trim().uppercase(Locale.ENGLISH)
        val detailCacheKey = "GRADE_VIEW_DETAIL_V2_${semId}_$normCode"

        if (!forceRefresh) {
            val cachedJson = prefs.getString(detailCacheKey, null)
            if (!cachedJson.isNullOrBlank()) {
                val cached = parseGradeViewDetailFromJson(cachedJson)
                if (cached != null) return@withContext Result.success(cached)
            }
        }

        val client = SessionManager.getSyncClient()
            ?: return@withContext Result.failure(Exception("Session expired. Pull down to sync first."))

        val regNo = Vault.getRegNo(context)
        if (regNo.isNotBlank() && regNo != "-") {
            client.authorizedId = regNo
        }

        val semMapKey = "GRADE_VIEW_SEM_IDS_$semId"
        var codeToIdMap: Map<String, String> = if (!forceRefresh) {
            prefs.getString(semMapKey, null)?.let { rawJson ->
                try {
                    val obj = JSONObject(rawJson)
                    val parsedMap = mutableMapOf<String, String>()
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        parsedMap[k] = obj.optString(k)
                    }
                    parsedMap
                } catch (_: Exception) { null }
            }.orEmpty()
        } else {
            emptyMap()
        }

        var internalCourseId: String? = directCourseId?.takeIf { it.isNotBlank() } ?: codeToIdMap[normCode]
        if (internalCourseId.isNullOrBlank()) {
            val semListHtml = client.fetchGradesRawHtml(semId, null)
                ?: return@withContext Result.failure(Exception("Unable to load semester grade list from VTOP."))
            codeToIdMap = parseCourseIdMapFromGradeViewHtml(semListHtml)
            if (codeToIdMap.isNotEmpty()) {
                prefs.edit { putString(semMapKey, JSONObject(codeToIdMap).toString()) }
            }
            internalCourseId = codeToIdMap[normCode]
        }

        if (internalCourseId.isNullOrBlank()) {
            return@withContext Result.failure(Exception("Course details unavailable for $normCode in $semName."))
        }

        val detailHtml = client.fetchGradeViewDetailsRawHtml(semId, internalCourseId)
            ?: return@withContext Result.failure(Exception("Failed to fetch grade statistics from VTOP."))

        val parsed = parseGradeViewDetailsHtml(
            html = detailHtml,
            semesterSubId = semId,
            semesterName = semName,
            courseId = internalCourseId,
            targetCourseCode = normCode
        ) ?: return@withContext Result.failure(Exception("Could not parse grade details for $normCode."))

        prefs.edit { putString(detailCacheKey, parsed.toJsonString()) }
        Result.success(parsed)
    } catch (e: Exception) {
        Result.failure(e)
    }
}

private suspend fun downloadAndSaveGradeHistoryPdf(context: Context): Result<Uri> =
    withContext(Dispatchers.IO) {
        try {
            val client = SessionManager.getSyncClient()
                ?: return@withContext Result.failure(Exception("Session expired. Sync first."))

            val regNo = Vault.getRegNo(context)
            if (regNo.isNotBlank() && regNo != "-") {
                client.authorizedId = regNo
            }

            val tempFile = File(context.cacheDir, "Grade_History.pdf")
            if (tempFile.exists()) tempFile.delete()

            val downloaded = client.downloadGradeHistoryPdf(tempFile)
            if (!downloaded || !tempFile.exists()) {
                return@withContext Result.failure(Exception("Failed to download Grade History PDF"))
            }

            val fileName = "Grade_History.pdf"
            val savedUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext Result.failure(Exception("Unable to create file in Downloads"))

                resolver.openOutputStream(uri)?.use { out ->
                    tempFile.inputStream().use { input -> input.copyTo(out) }
                } ?: return@withContext Result.failure(Exception("Unable to write PDF to Downloads"))

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                tempFile.delete()
                uri
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val outFile = File(downloadsDir, fileName)
                tempFile.copyTo(outFile, overwrite = true)
                tempFile.delete()
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            }

            Result.success(savedUri)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

@Composable
fun Marks(
    marksData: List<CourseMark>,
    historySummary: CGPASummary?,
    historyData: List<GradeHistoryItem>,
    timetable: TimetableModel? = null,
    onOpenCalculator: () -> Unit = {},
    onSelectCourse: (GradeHistoryItem) -> Unit = {}
) {
    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Marks_Screen")
    }
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var mergeMarks by remember {
        mutableStateOf(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "MERGE_MARKS", false))
    }

    DisposableEffect(lifecycleOwner, sharedPrefs) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "MERGE_MARKS") {
                mergeMarks = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "MERGE_MARKS", false)
            }
        }
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                mergeMarks = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "MERGE_MARKS", false)
            }
        }
        sharedPrefs.registerOnSharedPreferenceChangeListener(listener)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            sharedPrefs.unregisterOnSharedPreferenceChangeListener(listener)
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val pagerState = rememberPagerState(pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()

    val attemptVersion by CourseAttemptStore.version
    val attemptsMap = remember(historyData, attemptVersion) { CourseAttemptStore.getAll(context) }
    val transcriptHistory = remember(historyData, attemptsMap) {
        buildTranscriptHistoryList(historyData, attemptsMap)
    }
    val groupedHistory = remember(transcriptHistory) {
        transcriptHistory.groupBy { it.examMonth.ifEmpty { "Unknown Semester" } }
    }
    val expandedStates = remember(groupedHistory) {
        mutableStateMapOf<String, Boolean>().apply {
            groupedHistory.keys.forEach { this[it] = true }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
            when (page) {
                0 -> CurrentSemesterMarksView(marksData, mergeMarks)
                1 -> AcademicHistoryView(
                    historySummary = historySummary,
                    effectiveHistoryData = historyData,
                    transcriptHistoryData = transcriptHistory,
                    groupedHistory = groupedHistory,
                    expandedStates = expandedStates,
                    timetable = timetable,
                    marksData = marksData,
                    onCourseClick = onSelectCourse
                )
            }
        }

        TabRow(
            selectedTabIndex = pagerState.currentPage,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 80.dp),
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)) },
            indicator = { tabPositions ->
                TabRowDefaults.SecondaryIndicator(
                    modifier = Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                    color = MaterialTheme.colorScheme.primary,
                    height = 2.dp
                )
            }
        ) {
            Tab(
                selected = pagerState.currentPage == 0,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                text = {
                    Text(
                        "Marks",
                        fontSize = 15.sp,
                        fontWeight = if (pagerState.currentPage == 0) FontWeight.Bold else FontWeight.Medium
                    )
                },
                selectedContentColor = MaterialTheme.colorScheme.onSurface,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Tab(
                selected = pagerState.currentPage == 1,
                onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                text = {
                    Text(
                        "History",
                        fontSize = 15.sp,
                        fontWeight = if (pagerState.currentPage == 1) FontWeight.Bold else FontWeight.Medium
                    )
                },
                selectedContentColor = MaterialTheme.colorScheme.onSurface,
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        AnimatedVisibility(
            visible = pagerState.currentPage == 1 && historyData.isNotEmpty(),
            enter = fadeIn() + scaleIn(),
            exit = fadeOut() + scaleOut(),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 24.dp, bottom = 100.dp)
        ) {
            FloatingActionButton(
                onClick = onOpenCalculator,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = CircleShape
            ) {
                Icon(Lucide.Calculator, contentDescription = "CGPA Calculator", modifier = Modifier.size(24.dp))
            }
        }
    }
}

@Composable
fun MarksExpandableCard(mark: UiMark) {
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "arrow")
    val gainedStr = formatVal(mark.gainedRaw)
    val totalStr = formatVal(mark.totalRaw)

    val barColor = getMarksColor(mark.gainedRaw, mark.totalRaw)
    val progress = if (mark.totalRaw > 0) (mark.gainedRaw / mark.totalRaw).toFloat().coerceIn(0f, 1f) else 0f

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { expanded = !expanded }
            .animateContentSize(animationSpec = tween(250, easing = FastOutSlowInEasing)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val codeHeader = if (mark.courseType.isNotBlank()) {
                        "${mark.courseCode} • ${mark.courseType}"
                    } else {
                        mark.courseCode
                    }
                    Text(
                        text = codeHeader,
                        color = if (barColor == MarksColorDanger) MarksColorDanger else MaterialTheme.colorScheme.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = mark.courseTitle,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = gainedStr,
                        color = barColor,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                    Text(
                        text = " / $totalStr",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 2.dp),
                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                    )
                }
            }

            // Slim gradient progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            ) {
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .height(3.dp)
                            .background(
                                brush = Brush.horizontalGradient(
                                    listOf(barColor.copy(alpha = 0.4f), barColor)
                                ),
                                shape = CircleShape
                            )
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Icon(
                    Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.rotate(rotation)
                )
            }

            if (expanded) {
                val hasAnyDetails = mark.components.any { it.details.isNotEmpty() }

                if (hasAnyDetails) {
                    HorizontalDivider(
                        modifier = Modifier.padding(top = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    )

                    mark.components.forEachIndexed { index, comp ->
                        if (comp.details.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (mark.components.size > 1) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Text(
                                            comp.name,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val compColor = getMarksColor(comp.gainedRaw, comp.totalRaw)
                                        Text(
                                            "${formatVal(comp.gainedRaw)} / ${formatVal(comp.totalRaw)}",
                                            color = compColor,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Black,
                                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                        )
                                    }

                                    val compProgress = if (comp.totalRaw > 0) (comp.gainedRaw / comp.totalRaw).toFloat().coerceIn(0f, 1f) else 0f
                                    val compBarColor = getMarksColor(comp.gainedRaw, comp.totalRaw)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    ) {
                                        if (compProgress > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(compProgress)
                                                    .height(2.dp)
                                                    .background(
                                                        brush = Brush.horizontalGradient(
                                                            listOf(compBarColor.copy(alpha = 0.4f), compBarColor)
                                                        ),
                                                        shape = CircleShape
                                                    )
                                            )
                                        }
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface)
                                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("Mark Title", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                        Text("Scored / Max", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                                        Text("Wgt / Max", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.8f), textAlign = TextAlign.End)
                                    }

                                    comp.details.forEach { detail ->
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(detail.title, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                                            Text(detail.scoredMaxStr, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                                            Text(detail.wgtMaxStr, color = barColor, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(0.8f), textAlign = TextAlign.End, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                                        }
                                    }
                                }
                            }

                            if (index < mark.components.lastIndex) {
                                Spacer(Modifier.height(4.dp))
                            }
                        }
                    }
                } else {
                    Text("No assessment details uploaded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
fun EnhancedHistoryItemCard(
    course: GradeHistoryItem,
    subtitleSuffix: String? = null,
    onClick: () -> Unit = {}
) {
    val cCode = course.courseCode
    val cTitle = course.courseTitle
    val cGrade = course.grade.trim().uppercase(Locale.ENGLISH)
    val cCredits = formatNumStr(course.credits)
    val cDist = course.courseDistribution?.trim()?.uppercase(Locale.ENGLISH).orEmpty()
    val gradeColor = getGradeColor(cGrade)

    val meta = buildString {
        append("$cCode • $cCredits Credits")
        if (cDist.isNotEmpty()) append(" • $cDist")
        if (!subtitleSuffix.isNullOrBlank()) append(" • $subtitleSuffix")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = meta,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
                Text(
                    text = cTitle.ifEmpty { cCode },
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(gradeColor.copy(alpha = 0.14f), CircleShape)
                        .border(1.dp, gradeColor.copy(alpha = 0.35f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = cGrade,
                        color = gradeColor,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "View Grade Details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun normalCdf(z: Double): Double {
    val sign = if (z < 0.0) -1.0 else 1.0
    val x = kotlin.math.abs(z) / sqrt(2.0)
    val t = 1.0 / (1.0 + 0.3275911 * x)
    val erfApprox = 1.0 - (((((1.061405429 * t - 1.453152027) * t + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t) * exp(-x * x)
    return 0.5 * (1.0 + sign * erfApprox)
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun GradeDetailSubView(
    course: GradeHistoryItem,
    historyData: List<GradeHistoryItem>,
    onBack: () -> Unit,
    directSemId: String? = null,
    directSemName: String? = null,
    directCourseId: String? = null
) {
    BackHandler { onBack() }
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }
    var showBellCurve by remember {
        mutableStateOf(sharedPrefs.getBoolean("SHOW_GRADE_BELL_CURVE", true))
    }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf<ParsedGradeViewDetail?>(null) }
    var refreshTrigger by remember { mutableIntStateOf(0) }
    val pullRefreshState = rememberPullRefreshState(
        refreshing = isLoading,
        onRefresh = { if (!isLoading) refreshTrigger++ }
    )
    val attemptVersion by CourseAttemptStore.version
    val attemptsMap = remember(historyData, attemptVersion) {
        CourseAttemptStore.getAll(context)
    }
    val semesterNameMap = remember(historyData, attemptsMap) {
        buildSemesterNameMap(context, historyData, attemptsMap)
    }

    LaunchedEffect(course, directSemId, directCourseId, refreshTrigger) {
        isLoading = true
        errorMessage = null
        val res = loadGradeDetailWithCache(
            context = context,
            course = course,
            historyData = historyData,
            forceRefresh = refreshTrigger > 0,
            directSemId = directSemId,
            directSemName = directSemName,
            directCourseId = directCourseId
        )
        isLoading = false
        if (res.isSuccess) {
            detail = res.getOrNull()
        } else {
            errorMessage = res.exceptionOrNull()?.message ?: "Failed to load course grade details"
        }
    }

    val currentGrade = detail?.grade ?: course.grade
    val gradeColor = getGradeColor(currentGrade)
    val gradePoints = getGradePoints(currentGrade).coerceAtLeast(0)
    val creditsDouble = course.credits.toDoubleOrNull() ?: 0.0
    val earnedPoints = creditsDouble * gradePoints
    val courseExamMonth = course.examMonth
    val resolvedSemName = detail?.semesterName
        ?: directSemName?.takeIf { it.isNotBlank() }
        ?: semesterNameMap[courseExamMonth]
        ?: courseExamMonth

    val normCode = course.courseCode.trim().uppercase(Locale.ENGLISH)
    val courseAttempts = remember(attemptsMap, normCode) {
        attemptsMap[normCode]?.sortedByDescending { parseExamMonth(it.examMonth) }.orEmpty()
    }

    val surfaceColor = MaterialTheme.colorScheme.surface
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
    val pillBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // 1. Minimal Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(surfaceColor)
                        .border(1.dp, borderColor, CircleShape)
                        .clickable { onBack() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Text(
                    text = "Grade Details",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            IconButton(
                onClick = { refreshTrigger++ },
                enabled = !isLoading,
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh Grade Details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(color = borderColor)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pullRefresh(pullRefreshState)
        ) {
            if (isLoading && detail == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = "Fetching grade breakdown & class stats...",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (errorMessage != null && detail == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = errorMessage ?: "Unable to load grade details",
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.error,
                            textAlign = TextAlign.Center
                        )
                        Button(onClick = { refreshTrigger++ }) {
                            Text("Retry", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                val data = detail
                if (data != null) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // 2. Hero Course Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                border = BorderStroke(1.dp, borderColor)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(pillBg)
                                                    .border(1.dp, borderColor, RoundedCornerShape(8.dp))
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "${data.courseCode} · ${data.courseType}".uppercase(Locale.ENGLISH),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    letterSpacing = 0.5.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Text(
                                                text = data.courseTitle,
                                                fontSize = 21.sp,
                                                fontWeight = FontWeight.Bold,
                                                lineHeight = 26.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(RoundedCornerShape(16.dp))
                                                .background(gradeColor.copy(alpha = 0.14f))
                                                .border(1.dp, gradeColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = data.grade,
                                                fontSize = 26.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = gradeColor
                                            )
                                        }
                                    }

                                    val modeLabel = when (data.gradingType.uppercase(Locale.ENGLISH)) {
                                        "RG" -> "Relative"
                                        "AG" -> "Absolute"
                                        else -> data.gradingType.ifBlank { "Relative" }
                                    }

                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            MetaBadgePill(
                                                text = "${formatNumStr(course.credits)} Credits",
                                                icon = Lucide.GraduationCap,
                                                iconTint = MaterialTheme.colorScheme.primary
                                            )
                                            MetaBadgePill(
                                                text = modeLabel,
                                                icon = null,
                                                iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        MetaBadgePill(
                                            text = resolvedSemName,
                                            icon = Lucide.CalendarDays,
                                            iconTint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }

                        // 3. Relative Grading Bell Curve Card
                        if (data.mean > 0.0 && data.sd > 0.0) {
                            item {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                    border = BorderStroke(1.dp, borderColor)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .clickable {
                                                    val next = !showBellCurve
                                                    showBellCurve = next
                                                    sharedPrefs.edit { putBoolean("SHOW_GRADE_BELL_CURVE", next) }
                                                },
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Class Distribution",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(pillBg)
                                                    .border(1.dp, borderColor, CircleShape)
                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "Mean: ${String.format(Locale.US, "%.1f", data.mean)} · SD: ${String.format(Locale.US, "%.1f", data.sd)}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                )
                                            }
                                        }

                                        AnimatedVisibility(visible = showBellCurve) {
                                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                                GradeBellCurveChart(
                                                    mean = data.mean,
                                                    sd = data.sd,
                                                    studentScore = data.grandTotal,
                                                    studentGrade = data.grade,
                                                    cutoffs = data.gradeCutoffs
                                                )

                                                if (data.gradeCutoffs.isNotEmpty()) {
                                                    val cutoffListState = rememberLazyListState()
                                                    val earnedIndex = remember(data.gradeCutoffs, data.grade) {
                                                        data.gradeCutoffs.indexOfFirst {
                                                            it.grade.equals(data.grade, ignoreCase = true)
                                                        }
                                                    }

                                                    LaunchedEffect(earnedIndex, data.gradeCutoffs.size) {
                                                        if (earnedIndex > 0 && earnedIndex < data.gradeCutoffs.lastIndex) {
                                                            val viewportWidth = cutoffListState.layoutInfo.viewportSize.width
                                                            val itemInfo = cutoffListState.layoutInfo.visibleItemsInfo
                                                                .firstOrNull { it.index == earnedIndex }
                                                            val estItemWidth = itemInfo?.size ?: 160
                                                            val centerOffset = -((viewportWidth - estItemWidth) / 2).coerceAtLeast(0)
                                                            cutoffListState.scrollToItem(earnedIndex, centerOffset)
                                                        } else if (earnedIndex == data.gradeCutoffs.lastIndex) {
                                                            cutoffListState.scrollToItem(earnedIndex)
                                                        }
                                                    }

                                                    LazyRow(
                                                        state = cutoffListState,
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                    ) {
                                                        items(
                                                            items = data.gradeCutoffs,
                                                            key = { it.grade }
                                                        ) { cutoff ->
                                                            val cColor = getGradeColor(cutoff.grade)
                                                            val isEarned = cutoff.grade.equals(data.grade, ignoreCase = true)
                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(CircleShape)
                                                                    .background(
                                                                        if (isEarned) cColor.copy(alpha = 0.22f)
                                                                        else cColor.copy(alpha = 0.12f)
                                                                    )
                                                                    .then(
                                                                        if (isEarned) Modifier.border(1.dp, cColor.copy(alpha = 0.5f), CircleShape)
                                                                        else Modifier
                                                                    )
                                                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                                                            ) {
                                                                Text(
                                                                    text = "${cutoff.grade} ${cutoff.rawText}${if (cutoff.hasPolicyNote) " #" else ""}",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = cColor,
                                                                    maxLines = 1,
                                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                                )
                                                            }
                                                        }
                                                    }
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    StatPill(label = "Class Size", value = data.classStrength.toString())
                                                    StatPill(label = "Graded", value = data.gradingStrength.toString())
                                                    val zScore = (data.grandTotal - data.mean) / data.sd
                                                    val percentile = (normalCdf(zScore) * 100.0).coerceIn(0.1, 99.9)
                                                    StatPill(
                                                        label = "Percentile",
                                                        value = "~${String.format(Locale.US, "%.1f", percentile)}th"
                                                    )
                                                }

                                                data.sPolicyNote?.let { note ->
                                                    Text(
                                                        text = note,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 4. Score Breakdown Card
                        item {
                            val progress = (data.grandTotal / 100.0).toFloat().coerceIn(0f, 1f)
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                border = BorderStroke(1.dp, borderColor)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Score Breakdown",
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(pillBg)
                                                    .border(1.dp, borderColor, CircleShape)
                                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                                            ) {
                                                Text(
                                                    text = "${data.grandTotalText} / 100",
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                )
                                            }
                                        }

                                        // Brush progress bar matching Attendance.kt
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(3.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        ) {
                                            if (progress > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(progress)
                                                        .height(3.dp)
                                                        .background(
                                                            brush = Brush.horizontalGradient(
                                                                listOf(
                                                                    gradeColor.copy(alpha = 0.4f),
                                                                    gradeColor
                                                                )
                                                            ),
                                                            shape = CircleShape
                                                        )
                                                )
                                            }
                                        }
                                    }

                                    val hasEmbeddedTheory = data.componentTables.any {
                                        it.courseType.contains("EMBEDDED THEORY", ignoreCase = true)
                                    }
                                    val hasEmbeddedLab = data.componentTables.any {
                                        it.courseType.contains("EMBEDDED LAB", ignoreCase = true)
                                    }

                                    data.componentTables.forEachIndexed { compIdx, comp ->
                                        if (compIdx > 0) {
                                            HorizontalDivider(color = borderColor)
                                        }
                                        if (data.componentTables.size > 1) {
                                            val compWeightLabel = when {
                                                hasEmbeddedTheory && hasEmbeddedLab &&
                                                        comp.courseType.contains("EMBEDDED THEORY", ignoreCase = true) -> "75%"
                                                hasEmbeddedTheory && hasEmbeddedLab &&
                                                        comp.courseType.contains("EMBEDDED LAB", ignoreCase = true) -> "25%"
                                                else -> null
                                            }

                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = comp.courseType.ifBlank { "Component" },
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    if (compWeightLabel != null) {
                                                        Box(
                                                            modifier = Modifier
                                                                .clip(CircleShape)
                                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                                                .border(
                                                                    1.dp,
                                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                                                    CircleShape
                                                                )
                                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                                        ) {
                                                            Text(
                                                                text = compWeightLabel,
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                            )
                                                        }
                                                    }
                                                }
                                                if (comp.totalWeightageMark.isNotBlank()) {
                                                    Text(
                                                        text = "Total: ${comp.totalWeightageMark}",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                            }
                                        }

                                        Column {
                                            comp.rows.forEachIndexed { rIdx, row ->
                                                if (rIdx > 0) {
                                                    HorizontalDivider(color = borderColor.copy(alpha = 0.65f))
                                                }
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(vertical = 8.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(end = 12.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                                    ) {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Text(
                                                                text = row.title,
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = MaterialTheme.colorScheme.onSurface
                                                            )
                                                            Box(
                                                                modifier = Modifier
                                                                    .clip(CircleShape)
                                                                    .background(pillBg)
                                                                    .border(1.dp, borderColor, CircleShape)
                                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                                            ) {
                                                                Text(
                                                                    text = "${row.weightagePercent}%",
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                                )
                                                            }
                                                        }
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Text(
                                                                text = "${row.scoredMark} / ${row.maxMark}",
                                                                fontSize = 12.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                            )
                                                            if (row.status.isNotBlank() && !row.status.equals("Present", ignoreCase = true)) {
                                                                Text(
                                                                    text = row.status,
                                                                    fontSize = 11.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MaterialTheme.colorScheme.error
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = row.weightageMark,
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // 5. Course Standing Card
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = surfaceColor),
                                border = BorderStroke(1.dp, borderColor)
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Course Standing",
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (courseAttempts.size > 1) {
                                            Text(
                                                text = "Grade Improvement",
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        StandingStatBox(
                                            label = "Credits",
                                            value = formatNumStr(course.credits),
                                            modifier = Modifier.weight(1f)
                                        )
                                        StandingStatBox(
                                            label = "Points",
                                            value = formatVal(earnedPoints),
                                            modifier = Modifier.weight(1f)
                                        )
                                        StandingStatBox(
                                            label = "Grade Pt",
                                            value = "$gradePoints.0",
                                            valueColor = gradeColor,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (courseAttempts.size > 1) {
                                        HorizontalDivider(color = borderColor)
                                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            courseAttempts.forEachIndexed { idx, att ->
                                                val attColor = getGradeColor(att.grade)
                                                val attPts = getGradePoints(att.grade).coerceAtLeast(0)
                                                val attSem = semesterNameMap[att.examMonth] ?: att.examMonth
                                                val isLatest = idx == 0
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Row(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .padding(end = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .background(attColor, CircleShape)
                                                        )
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = "$attSem · Attempt ${courseAttempts.size - idx}",
                                                                fontSize = 13.sp,
                                                                fontWeight = if (isLatest) FontWeight.SemiBold else FontWeight.Medium,
                                                                color = if (isLatest) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 2,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = if (isLatest) "Current standing" else "Previous attempt",
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                    Box(
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(attColor.copy(alpha = 0.14f))
                                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                                    ) {
                                                        Text(
                                                            text = "${att.grade} · $attPts.0",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = attColor,
                                                            maxLines = 1,
                                                            softWrap = false,
                                                            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            PullRefreshIndicator(
                refreshing = isLoading,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = surfaceColor,
                contentColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun MetaBadgePill(
    text: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector?,
    iconTint: Color
) {
    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f), CircleShape)
            .padding(horizontal = 11.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(13.dp)
            )
        }
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun StandingStatBox(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f), RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun StatPill(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun GradeBellCurveChart(
    mean: Double,
    sd: Double,
    studentScore: Double,
    studentGrade: String,
    cutoffs: List<GradeRangeCutoff>
) {
    val curveStrokeColor = MaterialTheme.colorScheme.primary
    val borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
    val surfaceColor = MaterialTheme.colorScheme.surface
    val studentColor = getGradeColor(studentGrade)
    val areaUnderCurve = normalCdf((studentScore - mean) / sd).coerceIn(0.0, 1.0)

    // Center the bell curve symmetrically around `mean`
    val halfSpan = maxOf(
        3.2 * sd,
        kotlin.math.abs(studentScore - mean) + 0.6 * sd,
        10.0
    )
    val minX = mean - halfSpan
    val maxX = mean + halfSpan
    val span = (maxX - minX).coerceAtLeast(1.0)

    fun pdf(x: Double): Double {
        val z = (x - mean) / sd
        return exp(-0.5 * z * z)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
            ) {
                val padX = 12.dp.toPx()
                val padTop = 18.dp.toPx()
                val padBottom = 10.dp.toPx()
                val w = size.width - padX * 2
                val h = size.height - padTop - padBottom
                val baseY = padTop + h

                fun xToPx(xVal: Double): Float = padX + (((xVal - minX) / span).toFloat().coerceIn(0f, 1f)) * w
                fun yToPx(yNorm: Double): Float = baseY - (yNorm.toFloat().coerceIn(0f, 1f)) * h

                // Color-coded grade zones
                val orderedGrades = listOf("F", "E", "D", "C", "B", "A", "S")
                orderedGrades.forEach { g ->
                    val c = cutoffs.find { it.grade == g } ?: return@forEach
                    val segStart = (c.minInclusive ?: minX).coerceIn(minX, maxX)
                    val segEnd = (c.maxExclusive ?: maxX).coerceIn(minX, maxX)
                    if (segEnd > segStart) {
                        val steps = 28
                        val fillPath = Path().apply {
                            moveTo(xToPx(segStart), baseY)
                            for (s in 0..steps) {
                                val xv = segStart + (segEnd - segStart) * (s.toDouble() / steps)
                                lineTo(xToPx(xv), yToPx(pdf(xv)))
                            }
                            lineTo(xToPx(segEnd), baseY)
                            close()
                        }
                        val alpha = if (g.equals(studentGrade, ignoreCase = true)) 0.34f else 0.16f
                        drawPath(fillPath, color = getGradeColor(g).copy(alpha = alpha))

                        // Dashed vertical boundary line
                        if (c.minInclusive != null && c.minInclusive > minX && c.minInclusive < maxX) {
                            val bx = xToPx(c.minInclusive)
                            drawLine(
                                color = borderColor,
                                start = Offset(bx, padTop),
                                end = Offset(bx, baseY),
                                strokeWidth = 1.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                            )
                        }
                    }
                }

                // Baseline
                drawLine(
                    color = borderColor,
                    start = Offset(padX, baseY),
                    end = Offset(size.width - padX, baseY),
                    strokeWidth = 1.dp.toPx()
                )

                // Bell curve stroke
                val totalSteps = 120
                val curvePath = Path().apply {
                    for (s in 0..totalSteps) {
                        val xv = minX + span * (s.toDouble() / totalSteps)
                        val px = xToPx(xv)
                        val py = yToPx(pdf(xv))
                        if (s == 0) moveTo(px, py) else lineTo(px, py)
                    }
                }
                drawPath(
                    path = curvePath,
                    color = curveStrokeColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )

                // User score vertical pin & glowing dot
                val scorePx = xToPx(studentScore)
                val scorePy = yToPx(pdf(studentScore))
                drawLine(
                    color = studentColor,
                    start = Offset(scorePx, padTop - 4.dp.toPx()),
                    end = Offset(scorePx, baseY),
                    strokeWidth = 1.5.dp.toPx()
                )
                drawCircle(
                    color = studentColor.copy(alpha = 0.28f),
                    radius = 8.dp.toPx(),
                    center = Offset(scorePx, scorePy)
                )
                drawCircle(
                    color = studentColor,
                    radius = 4.dp.toPx(),
                    center = Offset(scorePx, scorePy)
                )
                drawCircle(
                    color = surfaceColor,
                    radius = 4.dp.toPx(),
                    center = Offset(scorePx, scorePy),
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Mean: ${String.format(Locale.US, "%.1f", mean)}",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
            Text(
                text = "Area: ${String.format(Locale.US, "%.3f", areaUnderCurve)}",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = curveStrokeColor,
                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(studentColor.copy(alpha = 0.14f))
                    .border(1.dp, studentColor.copy(alpha = 0.45f), CircleShape)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "You: ${formatVal(studentScore)} ($studentGrade)",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = studentColor,
                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                )
            }
        }
    }
}

private data class InProgressSemesterProjection(
    val semesterId: String,
    val semesterName: String,
    val courses: List<PlannedCourseEntry>,
    val sgpa: Double,
    val gradedCredits: Double,
    val cgpaBefore: Double,
    val cgpaAfter: Double
)

@OptIn(ExperimentalMaterialApi::class)
@Composable
internal fun CGPACalculatorSubView(
    historySummary: CGPASummary?,
    historyData: List<GradeHistoryItem>,
    marksData: List<CourseMark>,
    timetable: TimetableModel?,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val subTabPagerState = rememberPagerState(pageCount = { 2 })
    var resolvedTimetable by remember(timetable) { mutableStateOf(timetable) }

    val isSyncing by SyncManager.isSyncing.collectAsState()
    val pullRefreshState = rememberPullRefreshState(
        refreshing = isSyncing,
        onRefresh = { SyncManager.performSync(context, priorityTab = "MARKS") }
    )

    val attemptVersion by CourseAttemptStore.version
    val attemptsMap = remember(historyData, attemptVersion) {
        CourseAttemptStore.getAll(context)
    }
    val semesterNameMap = remember(historyData, attemptsMap) {
        buildSemesterNameMap(context, historyData, attemptsMap)
    }

    val initialInProgressCourses = remember(resolvedTimetable, marksData, historyData, attemptsMap) {
        buildAllInProgressCourses(context, resolvedTimetable, marksData, historyData, attemptsMap)
    }

    var plannedCourses by remember { mutableStateOf(initialInProgressCourses) }
    val rowGradeOverrides = remember { mutableStateMapOf<String, String>() }
    val rowCgpaIncludeOverrides = remember { mutableStateMapOf<String, Boolean>() }
    val inProgressExpandedStates = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(Unit) {
        val client = SessionManager.getSyncClient() ?: return@LaunchedEffect
        val gradedSemIds = buildSemesterOptionMap(context, historyData, attemptsMap)
            .values
            .map { it.id.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val latestGradedSemId = gradedSemIds.maxOrNull().orEmpty()
        val activeSemId = Vault.getSelectedSemester(context)[0]?.trim().orEmpty()

        val targetSemIds = buildList {
            if (activeSemId.isNotEmpty()) add(activeSemId)
            Vault.getSemesterOptions(context).forEach { opt ->
                val id = opt.id.trim()
                if (id.isNotEmpty() && id != activeSemId && !gradedSemIds.contains(id) &&
                    (latestGradedSemId.isEmpty() || id > latestGradedSemId)
                ) {
                    add(id)
                }
            }
        }

        var updatedAny = false
        withContext(Dispatchers.IO) {
            targetSemIds.forEach { semId ->
                val existing = if (semId == activeSemId) {
                    resolvedTimetable ?: Vault.getTimetableForSem(context, semId)
                } else {
                    Vault.getTimetableForSem(context, semId)
                }
                if (existing?.registeredCourses.isNullOrEmpty()) {
                    val html = client.fetchTimetableRawHtml(semId, null)
                    val parsed = if (!html.isNullOrBlank()) TimetableParser.parse(html) else null
                    if (parsed != null && !parsed.registeredCourses.isNullOrEmpty()) {
                        Vault.saveTimetableForSem(context, semId, parsed)
                        if (semId == activeSemId) {
                            TimetableRepository.update(context, parsed)
                            resolvedTimetable = parsed
                        }
                        updatedAny = true
                    }
                }
            }
        }
        if (updatedAny) {
            plannedCourses = buildAllInProgressCourses(context, resolvedTimetable, marksData, historyData, attemptsMap)
        }
    }

    val scrapedCgpa = remember(historySummary, historyData) {
        historySummary?.cgpa?.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?: calculateSemesterGPA(historyData)
    }
    val scrapedCompletedCredits = remember(historySummary, historyData) {
        historySummary?.creditsEarned?.toDoubleOrNull()?.takeIf { it > 0.0 }
            ?: historyData
                .filter { getGradePoints(it.grade) >= 0 }
                .sumOf { it.credits.toDoubleOrNull() ?: 0.0 }
    }

    var currentCgpaText by remember(scrapedCgpa) {
        mutableStateOf(String.format(Locale.US, "%.2f", scrapedCgpa))
    }
    var completedCreditsText by remember(scrapedCompletedCredits) {
        mutableStateOf(formatVal(scrapedCompletedCredits))
    }
    var isEditingBaseline by remember { mutableStateOf(false) }

    var targetCgpa by remember(scrapedCgpa) { mutableDoubleStateOf(scrapedCgpa) }
    var showTargetEditDialog by remember { mutableStateOf(false) }
    var targetInputText by remember { mutableStateOf("") }

    var editingCreditCourse by remember { mutableStateOf<PlannedCourseEntry?>(null) }
    var creditInputText by remember { mutableStateOf("") }

    var showAddCourseDialog by remember { mutableStateOf(false) }
    var newCourseTitle by remember { mutableStateOf("") }
    var newCourseCode by remember { mutableStateOf("") }
    var newCourseCredits by remember { mutableStateOf("3") }
    var newCourseGrade by remember { mutableStateOf("A") }

    val gradeOptions = listOf("S", "A", "B", "C", "D", "E", "F")
    val reportGradeOptions = listOf("S", "A", "B", "C", "D", "E", "F", "P")

    val effectiveBaselineCgpa = currentCgpaText.toDoubleOrNull()?.coerceIn(0.0, 10.0) ?: scrapedCgpa
    val effectiveCompletedCredits = completedCreditsText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: scrapedCompletedCredits

    val allReportRows = remember(
        historyData,
        attemptsMap,
        rowGradeOverrides.toMap()
    ) {
        val rows = mutableListOf<ReportCourseRow>()
        historyData.forEachIndexed { effIdx, effItem ->
            val normCode = effItem.courseCode.trim().uppercase(Locale.ENGLISH)
            val effMonth = effItem.examMonth
            val attempts = attemptsMap[normCode]
                ?.sortedBy { parseExamMonth(it.examMonth) }
                .orEmpty()

            if (attempts.size > 1) {
                val bestAttemptIdx = attempts.indices.maxByOrNull { idx ->
                    val a = attempts[idx]
                    val pts = getGradePoints(a.grade)
                    if (a.examMonth.equals(effMonth, ignoreCase = true)) {
                        pts * 100 + idx + 50
                    } else {
                        pts * 100 + idx
                    }
                } ?: attempts.lastIndex

                attempts.forEachIndexed { attIdx, att ->
                    val isPrimaryRow = att.examMonth.equals(effMonth, ignoreCase = true)
                    val rowKey = if (isPrimaryRow) {
                        "eff_${effIdx}_$normCode"
                    } else {
                        "att_${normCode}_${att.examMonth.trim()}_$attIdx"
                    }
                    val currentGrade = rowGradeOverrides[rowKey] ?: att.grade
                    rows.add(
                        ReportCourseRow(
                            key = rowKey,
                            effectiveIndex = if (isPrimaryRow) effIdx else null,
                            defaultIncludedInCgpa = attIdx == bestAttemptIdx,
                            item = GradeHistoryItem(
                                courseCode = att.courseCode,
                                courseTitle = att.courseTitle.ifBlank { effItem.courseTitle },
                                courseType = att.courseType,
                                credits = att.credits,
                                grade = currentGrade,
                                examMonth = att.examMonth,
                                courseDistribution = effItem.courseDistribution
                            )
                        )
                    )
                }
            } else {
                val rowKey = "eff_${effIdx}_$normCode"
                val currentGrade = rowGradeOverrides[rowKey] ?: effItem.grade
                rows.add(
                    ReportCourseRow(
                        key = rowKey,
                        effectiveIndex = effIdx,
                        defaultIncludedInCgpa = true,
                        item = effItem.copy(grade = currentGrade)
                    )
                )
            }
        }
        rows
    }

    val pastSemesters = remember(allReportRows) {
        allReportRows
            .groupBy { it.item.examMonth.ifBlank { "Unknown" } }
            .entries
            .sortedByDescending { parseExamMonth(it.key) }
            .map { (sem, list) ->
                val items = list.map { it.item }
                val totalCr = items.sumOf { it.credits.toDoubleOrNull() ?: 0.0 }
                val countedCr = items
                    .filter { getGradePoints(it.grade) >= 0 }
                    .sumOf { it.credits.toDoubleOrNull() ?: 0.0 }
                ReportSemester(
                    semester = sem,
                    courses = list,
                    gpa = calculateSemesterGPA(items),
                    totalCredits = totalCr,
                    countedCredits = countedCr
                )
            }
    }

    val baselineStats = remember(
        effectiveBaselineCgpa,
        effectiveCompletedCredits,
        allReportRows,
        rowCgpaIncludeOverrides.toMap(),
        historyData
    ) {
        var defaultPts = 0.0
        var defaultCr = 0.0
        var activePts = 0.0
        var activeCr = 0.0

        allReportRows.forEach { row ->
            val cr = row.item.credits.toDoubleOrNull() ?: 0.0
            val origGrade = if (row.effectiveIndex != null) {
                historyData.getOrNull(row.effectiveIndex)?.grade ?: row.item.grade
            } else {
                row.item.grade
            }
            val origPts = getGradePoints(origGrade)
            if (row.defaultIncludedInCgpa && origPts >= 0) {
                defaultPts += origPts * cr
                defaultCr += cr
            }

            val isIncluded = rowCgpaIncludeOverrides[row.key] ?: row.defaultIncludedInCgpa
            val curPts = getGradePoints(row.item.grade)
            if (isIncluded && curPts >= 0) {
                activePts += curPts * cr
                activeCr += cr
            }
        }

        val basePts = effectiveBaselineCgpa * effectiveCompletedCredits
        val pastPoints = (basePts + (activePts - defaultPts)).coerceAtLeast(0.0)
        val pastGradedCredits = (effectiveCompletedCredits + (activeCr - defaultCr)).coerceAtLeast(0.0)
        Pair(pastPoints, pastGradedCredits)
    }

    val (pastPoints, pastGradedCredits) = baselineStats
    val adjustedBaselineCgpa = if (pastGradedCredits > 0.0) pastPoints / pastGradedCredits else effectiveBaselineCgpa

    val inProgressProjections = remember(plannedCourses, pastPoints, pastGradedCredits, adjustedBaselineCgpa) {
        val grouped = plannedCourses.groupBy { it.semesterName.ifBlank { "Current Semester" } }
        val orderedEntries = grouped.entries.sortedWith(
            compareBy(
                { entry -> entry.value.firstOrNull()?.semesterId?.takeIf { it.isNotBlank() } ?: "ZZZZZZ" },
                { entry -> entry.key }
            )
        )

        var runningPoints = pastPoints
        var runningCredits = pastGradedCredits

        orderedEntries.map { (semLabel, semCourses) ->
            val semId = semCourses.firstOrNull()?.semesterId.orEmpty()
            val cgpaBefore = if (runningCredits > 0.0) runningPoints / runningCredits else adjustedBaselineCgpa

            var semPts = 0.0
            var semCr = 0.0
            semCourses.forEach { c ->
                val pts = getGradePoints(c.grade)
                if (pts >= 0 && c.credits > 0.0) {
                    semPts += pts * c.credits
                    semCr += c.credits
                }
            }

            val semSgpa = if (semCr > 0.0) semPts / semCr else 0.0
            runningPoints += semPts
            runningCredits += semCr
            val cgpaAfter = if (runningCredits > 0.0) runningPoints / runningCredits else cgpaBefore

            InProgressSemesterProjection(
                semesterId = semId,
                semesterName = semLabel,
                courses = semCourses,
                sgpa = semSgpa,
                gradedCredits = semCr,
                cgpaBefore = cgpaBefore,
                cgpaAfter = cgpaAfter
            )
        }
    }

    val plannedGradedCredits = inProgressProjections.sumOf { it.gradedCredits }
    val totalGradedCredits = pastGradedCredits + plannedGradedCredits
    val projectedCgpa = inProgressProjections.lastOrNull()?.cgpaAfter ?: adjustedBaselineCgpa
    val cgpaDelta = projectedCgpa - adjustedBaselineCgpa

    val chartSemesters = remember(pastSemesters, inProgressProjections) {
        val list = pastSemesters.asReversed().toMutableList()
        inProgressProjections.forEach { proj ->
            val totalCr = proj.courses.sumOf { it.credits }
            list.add(
                ReportSemester(
                    semester = proj.semesterName,
                    courses = emptyList(),
                    gpa = proj.sgpa,
                    totalCredits = totalCr,
                    countedCredits = proj.gradedCredits
                )
            )
        }
        list
    }

    val gradeDistribution = remember(allReportRows, rowCgpaIncludeOverrides.toMap(), plannedCourses) {
        val order = listOf("S", "A", "B", "C", "D", "E", "F", "P")
        val includedPastGrades = allReportRows
            .filter { rowCgpaIncludeOverrides[it.key] ?: it.defaultIncludedInCgpa }
            .map { it.item.grade.trim().uppercase(Locale.ENGLISH) }
        val calculatingGrades = plannedCourses.map {
            it.grade.trim().uppercase(Locale.ENGLISH)
        }
        (includedPastGrades + calculatingGrades)
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedBy { order.indexOf(it.key).takeIf { i -> i >= 0 } ?: 99 }
            .map { it.key to it.value }
    }

    val hasChartsSection = chartSemesters.isNotEmpty() || gradeDistribution.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = "CGPA Calculator",
                fontSize = 20.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    plannedCourses = buildAllInProgressCourses(context, resolvedTimetable, marksData, historyData, attemptsMap)
                    currentCgpaText = String.format(Locale.US, "%.2f", scrapedCgpa)
                    completedCreditsText = formatVal(scrapedCompletedCredits)
                    isEditingBaseline = false
                    targetCgpa = scrapedCgpa
                    rowGradeOverrides.clear()
                    rowCgpaIncludeOverrides.clear()
                }
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Reset",
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text("Reset", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pullRefresh(pullRefreshState)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        shape = RoundedCornerShape(22.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Projected CGPA",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                            alpha = 0.72f
                                        )
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = String.format(
                                                Locale.US,
                                                "%.2f",
                                                adjustedBaselineCgpa
                                            ),
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                                alpha = 0.72f
                                            )
                                        )
                                        Text(
                                            text = "→",
                                            fontSize = 18.sp,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                                alpha = 0.6f
                                            )
                                        )
                                        Text(
                                            text = String.format(Locale.US, "%.2f", projectedCgpa),
                                            fontSize = 30.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                        if (kotlin.math.abs(cgpaDelta) >= 0.005) {
                                            val isPositive = cgpaDelta > 0
                                            val deltaColor =
                                                if (isPositive) Color(0xFF10B981) else MaterialTheme.colorScheme.error
                                            Text(
                                                text = String.format(
                                                    Locale.US,
                                                    "%+.2f",
                                                    cgpaDelta
                                                ),
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = deltaColor
                                            )
                                        }
                                    }
                                }

                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Total Credits",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(
                                            alpha = 0.72f
                                        )
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = formatVal(totalGradedCredits),
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }

                            if (inProgressProjections.size > 1) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.45f))
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Semester-by-Semester CGPA Path",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    inProgressProjections.forEach { step ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = step.semesterName,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = "SGPA ${
                                                    String.format(
                                                        Locale.US,
                                                        "%.2f",
                                                        step.sgpa
                                                    )
                                                }  ·  CGPA ${
                                                    String.format(
                                                        Locale.US,
                                                        "%.2f",
                                                        step.cgpaBefore
                                                    )
                                                } → ${
                                                    String.format(
                                                        Locale.US,
                                                        "%.2f",
                                                        step.cgpaAfter
                                                    )
                                                }",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Current CGPA: ${
                                        String.format(
                                            Locale.US,
                                            "%.2f",
                                            adjustedBaselineCgpa
                                        )
                                    } over ${formatVal(pastGradedCredits)} credits",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (isEditingBaseline) "Done" else "Edit",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { isEditingBaseline = !isEditingBaseline }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }

                            Text(
                                text = "Toggled attempts (CGPA ✓) are counted toward CGPA; untoggled attempts still apply to semester SGPA.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f)
                            )

                            if (isEditingBaseline) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = currentCgpaText,
                                        onValueChange = { raw ->
                                            if (raw.length <= 5 && raw.all { it.isDigit() || it == '.' }) {
                                                currentCgpaText = raw
                                            }
                                        },
                                        label = { Text("Current CGPA", fontSize = 12.sp) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = completedCreditsText,
                                        onValueChange = { raw ->
                                            if (raw.length <= 6 && raw.all { it.isDigit() || it == '.' }) {
                                                completedCreditsText = raw
                                            }
                                        },
                                        label = { Text("Completed credits", fontSize = 12.sp) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Target CGPA",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )

                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            targetInputText = String.format(Locale.US, "%.2f", targetCgpa)
                                            showTargetEditDialog = true
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = String.format(Locale.US, "%.2f", targetCgpa),
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Icon(
                                        imageVector = Icons.Default.Edit,
                                        contentDescription = "Edit Target CGPA",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }

                            if (plannedGradedCredits > 0.0) {
                                val requiredSgpa = ((targetCgpa * (pastGradedCredits + plannedGradedCredits)) - pastPoints) / plannedGradedCredits
                                val clampedDisplay = if (requiredSgpa <= 0.0) 0.0 else requiredSgpa
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "Needs a ",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = String.format(Locale.US, "%.2f", clampedDisplay),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Black,
                                        color = if (requiredSgpa > 10.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = " GPA across in-progress credits",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                if (hasChartsSection) {
                    item {
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)
                        )
                        Text(
                            text = "Analytics",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    if (chartSemesters.isNotEmpty()) {
                        item {
                            ReportChartCard(title = "GPA Trend by Semester") {
                                GpaTrendChart(semesters = chartSemesters)
                            }
                        }
                    }

                    if (gradeDistribution.isNotEmpty()) {
                        item {
                            ReportChartCard(title = "Grade Distribution") {
                                GradeDistributionDonutChart(distribution = gradeDistribution)
                            }
                        }
                    }
                }

                item {
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f)
                    )
                    val inProgressTabTitle = if (inProgressProjections.size > 1) {
                        "In Progress (${inProgressProjections.size})"
                    } else {
                        "In Progress"
                    }
                    TabRow(
                        selectedTabIndex = subTabPagerState.currentPage,
                        containerColor = Color.Transparent,
                        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) },
                        indicator = { tabPositions ->
                            if (subTabPagerState.currentPage < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[subTabPagerState.currentPage]),
                                    color = MaterialTheme.colorScheme.primary,
                                    height = 3.dp
                                )
                            }
                        }
                    ) {
                        Tab(
                            selected = subTabPagerState.currentPage == 0,
                            onClick = { coroutineScope.launch { subTabPagerState.animateScrollToPage(0) } },
                            text = {
                                Text(
                                    text = inProgressTabTitle,
                                    fontSize = 14.sp,
                                    fontWeight = if (subTabPagerState.currentPage == 0) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            selectedContentColor = MaterialTheme.colorScheme.onSurface,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Tab(
                            selected = subTabPagerState.currentPage == 1,
                            onClick = { coroutineScope.launch { subTabPagerState.animateScrollToPage(1) } },
                            text = {
                                Text(
                                    text = "Past Semesters (${pastSemesters.size})",
                                    fontSize = 14.sp,
                                    fontWeight = if (subTabPagerState.currentPage == 1) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            selectedContentColor = MaterialTheme.colorScheme.onSurface,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(12.dp))

                    HorizontalPager(
                        state = subTabPagerState,
                        verticalAlignment = Alignment.Top,
                        modifier = Modifier.fillMaxWidth()
                    ) { page ->
                        if (page == 0) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                inProgressProjections.forEach { proj ->
                                    val semLabel = proj.semesterName
                                    val semCourses = proj.courses
                                    val isExpanded = inProgressExpandedStates[semLabel] ?: true
                                    val arrowRot by animateFloatAsState(
                                        targetValue = if (isExpanded) 180f else 0f,
                                        label = "ipArrow_$semLabel"
                                    )

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { inProgressExpandedStates[semLabel] = !isExpanded },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                        ),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                                Text(
                                                    text = semLabel,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                Spacer(Modifier.height(2.dp))
                                                Text(
                                                    text = "${semCourses.size} courses · ${formatVal(proj.gradedCredits)} cr · CGPA ${String.format(Locale.US, "%.2f", proj.cgpaBefore)} → ${String.format(Locale.US, "%.2f", proj.cgpaAfter)}",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = if (proj.gradedCredits > 0.0) String.format(Locale.US, "SGPA %.2f", proj.sgpa) else "SGPA -",
                                                    color = MaterialTheme.colorScheme.primary,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowDown,
                                                    contentDescription = if (isExpanded) "Minimize semester" else "Expand semester",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.rotate(arrowRot)
                                                )
                                            }
                                        }
                                    }

                                    if (isExpanded) {
                                        semCourses.forEach { course ->
                                            var gradeMenuExpanded by remember { mutableStateOf(false) }
                                            val gColor = getGradeColor(course.grade)

                                            Card(
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(16.dp),
                                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = course.courseTitle,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                        Spacer(Modifier.height(6.dp))
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                        ) {
                                                            Text(
                                                                text = course.courseCode.ifBlank { "Custom" },
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.Medium,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )

                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(8.dp))
                                                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                                            ) {
                                                                Text(
                                                                    text = "−",
                                                                    fontSize = 14.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                    modifier = Modifier
                                                                        .clip(CircleShape)
                                                                        .clickable {
                                                                            val updatedCr = (course.credits - 0.5).coerceAtLeast(0.5)
                                                                            plannedCourses = plannedCourses.map {
                                                                                if (it.id == course.id) it.copy(credits = updatedCr) else it
                                                                            }
                                                                        }
                                                                        .padding(horizontal = 4.dp)
                                                                )
                                                                Row(
                                                                    modifier = Modifier
                                                                        .clickable {
                                                                            editingCreditCourse = course
                                                                            creditInputText = formatVal(course.credits)
                                                                        }
                                                                        .padding(horizontal = 4.dp),
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                                ) {
                                                                    Text(
                                                                        text = "${formatVal(course.credits)} cr",
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = MaterialTheme.colorScheme.onSurface
                                                                    )
                                                                    Icon(
                                                                        imageVector = Icons.Default.Edit,
                                                                        contentDescription = "Edit credits",
                                                                        tint = MaterialTheme.colorScheme.primary,
                                                                        modifier = Modifier.size(11.dp)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = "+",
                                                                    fontSize = 14.sp,
                                                                    fontWeight = FontWeight.Bold,
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                    modifier = Modifier
                                                                        .clip(CircleShape)
                                                                        .clickable {
                                                                            val updatedCr = (course.credits + 0.5).coerceAtMost(20.0)
                                                                            plannedCourses = plannedCourses.map {
                                                                                if (it.id == course.id) it.copy(credits = updatedCr) else it
                                                                            }
                                                                        }
                                                                        .padding(horizontal = 4.dp)
                                                                )
                                                            }
                                                        }
                                                    }

                                                    Box {
                                                        Row(
                                                            modifier = Modifier
                                                                .clip(RoundedCornerShape(10.dp))
                                                                .background(gColor.copy(alpha = 0.14f))
                                                                .border(1.dp, gColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                                                .clickable { gradeMenuExpanded = true }
                                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            Text(
                                                                text = course.grade,
                                                                color = gColor,
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.Black
                                                            )
                                                            Icon(
                                                                imageVector = Icons.Default.KeyboardArrowDown,
                                                                contentDescription = "Select grade",
                                                                tint = gColor,
                                                                modifier = Modifier.size(16.dp)
                                                            )
                                                        }

                                                        DropdownMenu(
                                                            expanded = gradeMenuExpanded,
                                                            onDismissRequest = { gradeMenuExpanded = false }
                                                        ) {
                                                            gradeOptions.forEach { g ->
                                                                val gPts = getGradePoints(g)
                                                                DropdownMenuItem(
                                                                    text = {
                                                                        Text(
                                                                            text = "$g ($gPts)",
                                                                            fontWeight = if (g == course.grade) FontWeight.Bold else FontWeight.Normal,
                                                                            color = if (g == course.grade) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                                        )
                                                                    },
                                                                    onClick = {
                                                                        plannedCourses = plannedCourses.map {
                                                                            if (it.id == course.id) it.copy(grade = g) else it
                                                                        }
                                                                        gradeMenuExpanded = false
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }

                                                    IconButton(
                                                        onClick = {
                                                            plannedCourses = plannedCourses.filterNot { it.id == course.id }
                                                        },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.Close,
                                                            contentDescription = "Remove course",
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        newCourseTitle = ""
                                        newCourseCode = ""
                                        newCourseCredits = "3"
                                        newCourseGrade = "A"
                                        showAddCourseDialog = true
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add Course", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }
                        } else {
                            if (pastSemesters.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 32.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "No past semester records available",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(14.dp)
                                ) {
                                    pastSemesters.forEach { sem ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(18.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
                                        ) {
                                            Column(modifier = Modifier.fillMaxWidth()) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val mappedSem = semesterNameMap[sem.semester]
                                                    Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                                        if (mappedSem != null) {
                                                            Text(
                                                                text = mappedSem,
                                                                fontSize = 15.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                            Text(
                                                                text = "${sem.semester} · ${sem.courses.size} courses",
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        } else {
                                                            Text(
                                                                text = sem.semester,
                                                                fontSize = 15.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.primary
                                                            )
                                                            Text(
                                                                text = "${sem.courses.size} courses",
                                                                fontSize = 11.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }
                                                    }
                                                    Column(horizontalAlignment = Alignment.End) {
                                                        Text(
                                                            text = String.format(Locale.US, "%.2f", sem.gpa),
                                                            fontSize = 20.sp,
                                                            fontWeight = FontWeight.Black,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                        Text(
                                                            text = "Semester GPA",
                                                            fontSize = 10.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }

                                                sem.courses.forEachIndexed { rowIdx, reportRow ->
                                                    if (rowIdx > 0) {
                                                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
                                                    }
                                                    val course = reportRow.item
                                                    val cGrade = course.grade
                                                    val cCode = course.courseCode
                                                    val cTitle = course.courseTitle
                                                    val cCredits = formatNumStr(course.credits)
                                                    val isIncludedInCgpa = rowCgpaIncludeOverrides[reportRow.key] ?: reportRow.defaultIncludedInCgpa
                                                    var gradeMenuExpanded by remember { mutableStateOf(false) }
                                                    val pts = getGradePoints(cGrade)
                                                    val gColor = if (isIncludedInCgpa) {
                                                        getGradeColor(cGrade)
                                                    } else {
                                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                    }

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(
                                                                text = cTitle.ifBlank { cCode },
                                                                fontSize = 13.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = if (isIncludedInCgpa) {
                                                                    MaterialTheme.colorScheme.onSurface
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                                                }
                                                            )
                                                            Text(
                                                                text = "$cCode · $cCredits cr · ${if (pts < 0) "N/A" else "$pts pts"}",
                                                                fontSize = 11.sp,
                                                                color = if (isIncludedInCgpa) {
                                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                                } else {
                                                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                                }
                                                            )
                                                        }

                                                        Surface(
                                                            onClick = {
                                                                val next = !isIncludedInCgpa
                                                                if (next == reportRow.defaultIncludedInCgpa) {
                                                                    rowCgpaIncludeOverrides.remove(reportRow.key)
                                                                } else {
                                                                    rowCgpaIncludeOverrides[reportRow.key] = next
                                                                }
                                                            },
                                                            shape = RoundedCornerShape(8.dp),
                                                            color = if (isIncludedInCgpa) {
                                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                                            } else {
                                                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                                            },
                                                            border = BorderStroke(
                                                                1.dp,
                                                                if (isIncludedInCgpa) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                                                            )
                                                        ) {
                                                            Text(
                                                                text = if (isIncludedInCgpa) "CGPA ✓" else "CGPA",
                                                                fontSize = 10.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = if (isIncludedInCgpa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                                                            )
                                                        }

                                                        Box {
                                                            Row(
                                                                modifier = Modifier
                                                                    .clip(RoundedCornerShape(10.dp))
                                                                    .background(
                                                                        if (isIncludedInCgpa) gColor.copy(alpha = 0.14f)
                                                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                                                    )
                                                                    .border(
                                                                        1.dp,
                                                                        if (isIncludedInCgpa) gColor.copy(alpha = 0.35f)
                                                                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f),
                                                                        RoundedCornerShape(10.dp)
                                                                    )
                                                                    .clickable { gradeMenuExpanded = true }
                                                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                            ) {
                                                                Text(
                                                                    text = cGrade,
                                                                    color = gColor,
                                                                    fontSize = 14.sp,
                                                                    fontWeight = FontWeight.Black
                                                                )
                                                                Icon(
                                                                    imageVector = Icons.Default.KeyboardArrowDown,
                                                                    contentDescription = "Change grade",
                                                                    tint = gColor,
                                                                    modifier = Modifier.size(16.dp)
                                                                )
                                                            }

                                                            DropdownMenu(
                                                                expanded = gradeMenuExpanded,
                                                                onDismissRequest = { gradeMenuExpanded = false }
                                                            ) {
                                                                reportGradeOptions.forEach { g ->
                                                                    val gPts = getGradePoints(g)
                                                                    DropdownMenuItem(
                                                                        text = {
                                                                            Text(
                                                                                text = if (g == "P") "P (Pass)" else "$g ($gPts)",
                                                                                fontWeight = if (g == cGrade) FontWeight.Bold else FontWeight.Normal,
                                                                                color = if (g == cGrade) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                                            )
                                                                        },
                                                                        onClick = {
                                                                            rowGradeOverrides[reportRow.key] = g
                                                                            gradeMenuExpanded = false
                                                                        }
                                                                    )
                                                                }
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            PullRefreshIndicator(
                refreshing = isSyncing,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (showTargetEditDialog) {
        AlertDialog(
            onDismissRequest = { showTargetEditDialog = false },
            title = { Text("Edit Target CGPA", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = targetInputText,
                    onValueChange = { raw ->
                        if (raw.length <= 5 && raw.all { it.isDigit() || it == '.' }) {
                            targetInputText = raw
                        }
                    },
                    label = { Text("Target CGPA (0.00 - 10.00)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = targetInputText.toDoubleOrNull()
                        if (parsed != null && parsed in 0.0..10.0) {
                            targetCgpa = (parsed * 100.0).roundToInt() / 100.0
                        }
                        showTargetEditDialog = false
                    }
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTargetEditDialog = false }) {
                    Text("Cancel")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    editingCreditCourse?.let { target ->
        AlertDialog(
            onDismissRequest = { editingCreditCourse = null },
            title = { Text("Edit Credits", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${target.courseCode} · ${target.courseTitle}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = creditInputText,
                        onValueChange = { raw ->
                            if (raw.length <= 5 && raw.all { it.isDigit() || it == '.' }) {
                                creditInputText = raw
                            }
                        },
                        label = { Text("Credits (e.g. 4 or 3.5)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val parsed = creditInputText.toDoubleOrNull()
                        if (parsed != null && parsed > 0.0 && parsed <= 20.0) {
                            plannedCourses = plannedCourses.map {
                                if (it.id == target.id) it.copy(credits = parsed) else it
                            }
                        }
                        editingCreditCourse = null
                    }
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { editingCreditCourse = null }) {
                    Text("Cancel")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    if (showAddCourseDialog) {
        val defaultSemName = Vault.getSelectedSemester(context)[1]?.trim().orEmpty().ifBlank { "Custom" }
        AlertDialog(
            onDismissRequest = { showAddCourseDialog = false },
            title = { Text("Add Course", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = newCourseTitle,
                        onValueChange = { newCourseTitle = it },
                        label = { Text("Course Title") },
                        singleLine = true,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = newCourseCode,
                            onValueChange = { newCourseCode = it.uppercase(Locale.ENGLISH) },
                            label = { Text("Code (Optional)") },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = newCourseCredits,
                            onValueChange = { raw ->
                                if (raw.length <= 5 && raw.all { it.isDigit() || it == '.' }) {
                                    newCourseCredits = raw
                                }
                            },
                            label = { Text("Credits") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(0.8f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        gradeOptions.forEach { g ->
                            val isSelected = newCourseGrade == g
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceVariant
                                    )
                                    .clickable { newCourseGrade = g },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = g,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = newCourseTitle.isNotBlank() && (newCourseCredits.toDoubleOrNull() ?: 0.0) > 0.0,
                    onClick = {
                        val cr = newCourseCredits.toDoubleOrNull() ?: 3.0
                        plannedCourses = plannedCourses + PlannedCourseEntry(
                            id = "custom_${System.currentTimeMillis()}",
                            semesterId = "",
                            semesterName = defaultSemName,
                            courseCode = newCourseCode.trim(),
                            courseTitle = newCourseTitle.trim(),
                            credits = cr,
                            grade = newCourseGrade
                        )
                        showAddCourseDialog = false
                    }
                ) {
                    Text("Add", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddCourseDialog = false }) {
                    Text("Cancel")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }
}

@Composable
private fun ReportChartCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

private fun shortSemesterChartLabel(raw: String): String {
    val clean = raw.trim()
    val monthYear = Regex("""^([A-Za-z]{3})-(\d{4})$""").find(clean)
    if (monthYear != null) {
        val m = monthYear.groupValues[1].lowercase(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
        val yy = monthYear.groupValues[2].takeLast(2)
        return "$m '$yy"
    }
    val yearMatch = Regex("""(\d{4})""").find(clean)?.groupValues?.get(1)?.takeLast(2)
    val term = when {
        clean.contains("Winter", ignoreCase = true) -> "Win"
        clean.contains("Fall", ignoreCase = true) -> "Fall"
        clean.contains("Summer 2", ignoreCase = true) -> "Sum2"
        clean.contains("Summer 1", ignoreCase = true) -> "Sum1"
        clean.contains("Summer", ignoreCase = true) -> "Sum"
        else -> clean.substringBefore("-").take(5)
    }
    return if (yearMatch != null) "$term '$yearMatch" else term
}

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
private fun GpaTrendChart(semesters: List<ReportSemester>) {
    val lineColor = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    val scrollState = rememberScrollState()

    LaunchedEffect(semesters.size) {
        scrollState.scrollTo(scrollState.maxValue)
    }

    val slotWidthDp = 58.dp
    val needsScroll = semesters.size > 5

    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val chartWidth = if (needsScroll) {
            maxOf(maxWidth, slotWidthDp * semesters.size)
        } else {
            maxWidth
        }

        Column(
            modifier = Modifier
                .then(if (needsScroll) Modifier.horizontalScroll(scrollState) else Modifier)
                .width(chartWidth),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                val colW = size.width / semesters.size.coerceAtLeast(1)
                val padY = 14.dp.toPx()
                val h = size.height - padY * 2

                listOf(0f, 0.5f, 1f).forEach { frac ->
                    val y = padY + h * frac
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                }

                val pts = semesters.mapIndexed { idx, sem ->
                    val x = colW * idx + colW / 2f
                    val y = padY + h * (1f - (sem.gpa / 10.0).toFloat().coerceIn(0f, 1f))
                    Offset(x, y)
                }

                if (pts.size > 1) {
                    val path = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                    }
                    drawPath(path, color = lineColor, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))
                }

                pts.forEach { pt ->
                    drawCircle(color = lineColor, radius = 4.5.dp.toPx(), center = pt)
                }
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                semesters.forEach { sem ->
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = String.format(Locale.US, "%.2f", sem.gpa),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = shortSemesterChartLabel(sem.semester),
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GradeDistributionDonutChart(distribution: List<Pair<String, Int>>) {
    val total = distribution.sumOf { it.second }.coerceAtLeast(1)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        Canvas(modifier = Modifier.size(120.dp)) {
            val strokeW = 20.dp.toPx()
            val inset = strokeW / 2f
            val arcSize = Size(size.width - strokeW, size.height - strokeW)
            var startAngle = -90f

            distribution.forEach { (grade, count) ->
                val sweep = (count.toFloat() / total.toFloat()) * 360f
                val gap = if (distribution.size > 1) 2.5f else 0f
                drawArc(
                    color = getGradeColor(grade),
                    startAngle = startAngle,
                    sweepAngle = (sweep - gap).coerceAtLeast(1f),
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokeW)
                )
                startAngle += sweep
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            distribution.forEach { (grade, count) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .background(getGradeColor(grade), CircleShape)
                        )
                        Text(
                            text = "Grade $grade",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "$count (${(count * 100) / total}%)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun CurrentSemesterMarksView(marksData: List<CourseMark>, mergeMarks: Boolean) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val globalSem = remember { Vault.getSelectedSemester(context) }
    val globalSemId = globalSem[0] ?: ""
    val globalSemName = globalSem[1] ?: ""
    val availableSemesters = remember { Vault.getSemesterOptions(context) }

    var activeSemId by remember { mutableStateOf(globalSemId) }
    var activeSemName by remember { mutableStateOf(globalSemName) }
    var isLoadingSem by remember { mutableStateOf(false) }
    var semCacheVersion by remember { mutableIntStateOf(0) }

    val displayedMarks = remember(marksData, activeSemId, semCacheVersion) {
        if (activeSemId == globalSemId) marksData
        else Vault.getMarksForSem(context, activeSemId)
    }

    fun fetchMarksForSem(semId: String, forceRefresh: Boolean) {
        if (semId == globalSemId && !forceRefresh) return
        val cached = Vault.getMarksForSem(context, semId)
        if (!forceRefresh && cached.isNotEmpty()) {
            semCacheVersion++
            return
        }

        val client = SessionManager.getSyncClient()
        if (client == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }

        isLoadingSem = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val html = client.fetchMarksRawHtml(semId, null)
                val parsed = if (!html.isNullOrBlank()) MarksParser.parseMarks(html) else emptyList()
                if (semId == globalSemId) {
                    MarksRepository.update(context, parsed)
                } else {
                    Vault.saveMarksForSem(context, semId, parsed)
                }
                withContext(Dispatchers.Main) {
                    semCacheVersion++
                    isLoadingSem = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoadingSem = false
                    Toast.makeText(context, e.message ?: "Failed to load marks", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (displayedMarks.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 136.dp, bottom = 120.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            InlineSemesterPicker(
                selectedSemId = activeSemId,
                selectedSemName = activeSemName,
                availableSemesters = availableSemesters,
                isLoading = isLoadingSem,
                onSemesterSelected = { opt ->
                    activeSemId = opt.id
                    activeSemName = opt.name
                    fetchMarksForSem(opt.id, forceRefresh = false)
                },
                onRefreshClick = { fetchMarksForSem(activeSemId, forceRefresh = true) },
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingSem) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "No Marks data available",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Pull down or tap refresh to load",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    } else {
        val uiMarks = remember(displayedMarks, mergeMarks) {
            val list = mutableListOf<UiMark>()
            val grouped = displayedMarks.groupBy { it.courseCode.trim() }

            grouped.forEach { (code, groupMarks) ->
                val eth = groupMarks.find {
                    val t = it.courseType.uppercase(Locale.getDefault())
                    t.contains("ETH") || t.contains("THEORY")
                }
                val elaOrEpj = groupMarks.find {
                    val t = it.courseType.uppercase(Locale.getDefault())
                    t.contains("ELA") || t.contains("EPJ") || t.contains("PJT") || t.contains("LAB") || t.contains("PROJECT")
                }
                val firstComp = eth ?: groupMarks.firstOrNull()
                val secondComp = if (eth != null) {
                    elaOrEpj ?: groupMarks.firstOrNull { it != eth }
                } else {
                    groupMarks.firstOrNull { it != firstComp }
                }

                if (mergeMarks && firstComp != null && secondComp != null && groupMarks.size >= 2) {
                    val firstTotals = getBestAttemptTotals(firstComp)
                    val secondTotals = getBestAttemptTotals(secondComp)

                    val isTheoryPlusPrac = eth != null && elaOrEpj != null
                    val finalGained = if (isTheoryPlusPrac) {
                        (firstTotals.first * 0.75) + (secondTotals.first * 0.25)
                    } else {
                        firstTotals.first + secondTotals.first
                    }
                    val finalMax = if (isTheoryPlusPrac) {
                        (firstTotals.second * 0.75) + (secondTotals.second * 0.25)
                    } else {
                        firstTotals.second + secondTotals.second
                    }

                    val firstName = formatComponentLabel(firstComp.courseType)
                    val secondName = formatComponentLabel(secondComp.courseType)

                    val comp1 = UiMarkComponent(
                        name = firstName,
                        gainedRaw = firstTotals.first,
                        totalRaw = firstTotals.second,
                        details = firstComp.details.map { d -> UiMarkDetail(d.title, "${cleanMark(d.scoredMark)} / ${cleanMark(d.maxMark)}", "${cleanMark(d.weightageMark)} / ${cleanMark(d.weightagePercent)}") }
                    )

                    val comp2 = UiMarkComponent(
                        name = secondName,
                        gainedRaw = secondTotals.first,
                        totalRaw = secondTotals.second,
                        details = secondComp.details.map { d -> UiMarkDetail(d.title, "${cleanMark(d.scoredMark)} / ${cleanMark(d.maxMark)}", "${cleanMark(d.weightageMark)} / ${cleanMark(d.weightagePercent)}") }
                    )

                    list.add(
                        UiMark(
                            courseCode = code,
                            courseType = "$firstName + $secondName",
                            courseTitle = firstComp.courseTitle,
                            gainedRaw = finalGained,
                            totalRaw = finalMax,
                            components = listOf(comp1, comp2)
                        )
                    )

                    groupMarks.filter { it != firstComp && it != secondComp }.forEach { remaining ->
                        val remTotals = getBestAttemptTotals(remaining)
                        val compLabel = formatComponentLabel(remaining.courseType)
                        val comp = UiMarkComponent(
                            name = compLabel,
                            gainedRaw = remTotals.first,
                            totalRaw = remTotals.second,
                            details = remaining.details.map { d -> UiMarkDetail(d.title, "${cleanMark(d.scoredMark)} / ${cleanMark(d.maxMark)}", "${cleanMark(d.weightageMark)} / ${cleanMark(d.weightagePercent)}") }
                        )
                        list.add(
                            UiMark(
                                courseCode = code,
                                courseType = compLabel,
                                courseTitle = remaining.courseTitle,
                                gainedRaw = remTotals.first,
                                totalRaw = remTotals.second,
                                components = listOf(comp)
                            )
                        )
                    }
                } else {
                    groupMarks.forEach { mark ->
                        val totals = getBestAttemptTotals(mark)
                        val compLabel = formatComponentLabel(mark.courseType)
                        val comp = UiMarkComponent(
                            name = compLabel,
                            gainedRaw = totals.first,
                            totalRaw = totals.second,
                            details = mark.details.map { d -> UiMarkDetail(d.title, "${cleanMark(d.scoredMark)} / ${cleanMark(d.maxMark)}", "${cleanMark(d.weightageMark)} / ${cleanMark(d.weightagePercent)}") }
                        )
                        list.add(
                            UiMark(
                                courseCode = code,
                                courseType = compLabel,
                                courseTitle = mark.courseTitle,
                                gainedRaw = totals.first,
                                totalRaw = totals.second,
                                components = listOf(comp)
                            )
                        )
                    }
                }
            }
            list.sortedWith(compareBy<UiMark> { it.courseCode }.thenBy { getCourseTypePriority(it.courseType) })
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 136.dp, bottom = 120.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                InlineSemesterPicker(
                    selectedSemId = activeSemId,
                    selectedSemName = activeSemName,
                    availableSemesters = availableSemesters,
                    isLoading = isLoadingSem,
                    onSemesterSelected = { opt ->
                        activeSemId = opt.id
                        activeSemName = opt.name
                        fetchMarksForSem(opt.id, forceRefresh = false)
                    },
                    onRefreshClick = { fetchMarksForSem(activeSemId, forceRefresh = true) }
                )
            }
            items(
                items = uiMarks,
                key = { "${it.courseCode}_${it.courseType}" }
            ) { MarksExpandableCard(it) }
        }
    }
}

private fun formatComponentLabel(rawType: String): String {
    val upper = rawType.trim().uppercase(Locale.ENGLISH)
    return when {
        upper.contains("ETH") || upper.contains("THEORY") || upper == "TH" -> "Theory"
        upper.contains("ELA") || upper.contains("LAB") || upper == "LO" -> "Lab"
        upper.contains("EPJ") || upper.contains("PJT") || upper.contains("PROJECT") -> "Project"
        else -> rawType.trim()
            .lowercase(Locale.ENGLISH)
            .split(" ")
            .joinToString(" ") { word -> word.replaceFirstChar { it.uppercase(Locale.ENGLISH) } }
    }
}



@Composable
fun AcademicHistoryView(
    historySummary: CGPASummary?,
    effectiveHistoryData: List<GradeHistoryItem>,
    transcriptHistoryData: List<GradeHistoryItem>,
    groupedHistory: Map<String, List<GradeHistoryItem>>,
    expandedStates: MutableMap<String, Boolean>,
    timetable: TimetableModel? = null,
    marksData: List<CourseMark> = emptyList(),
    onCourseClick: (GradeHistoryItem) -> Unit = {}
) {
    if (transcriptHistoryData.isEmpty()) {
        return
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isDevOptionsEnabled = remember { CourseFileManager.isDevOptionsEnabled(context) }
    var isDownloadingPdf by remember { mutableStateOf(false) }

    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedFilter by rememberSaveable { mutableStateOf("All") }
    var selectedBasketFilter by rememberSaveable { mutableStateOf("All") }
    var selectedSort by rememberSaveable { mutableStateOf(HistorySortOption.SEMESTER_DESC) }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    var isCreditsDistExpanded by rememberSaveable { mutableStateOf(false) }
    var includeUngradedCredits by rememberSaveable { mutableStateOf(false) }
    val expandedCategories = remember { mutableStateMapOf<String, Boolean>() }
    var basketCacheVersion by remember { mutableIntStateOf(0) }

    val creditBaskets = remember(effectiveHistoryData, basketCacheVersion) {
        Vault.getCreditBaskets(context)
    }
    val curriculumCourseMap = remember(effectiveHistoryData, basketCacheVersion) {
        Vault.getCurriculumCourseMap(context)
    }

    val attemptVersion by CourseAttemptStore.version
    val attemptsMap = remember(effectiveHistoryData, attemptVersion) {
        CourseAttemptStore.getAll(context)
    }

    LaunchedEffect(Unit) {
        val needsBaskets = creditBaskets.isEmpty() || creditBaskets.all { it.subBaskets.isEmpty() }
        val needsCurriculum = curriculumCourseMap.isEmpty()
        if (needsBaskets || needsCurriculum) {
            val client = SessionManager.getSyncClient() ?: return@LaunchedEffect
            withContext(Dispatchers.IO) {
                runCatching {
                    val regNo = Vault.getRegNo(context)
                    if (regNo.isNotBlank() && regNo != "-") {
                        client.authorizedId = regNo
                    }
                    var updated = false
                    if (needsBaskets) {
                        val html = client.fetchCreditsDistributionRawHtml()
                        if (!html.isNullOrBlank()) {
                            val baseCategories = CreditsParser.parseCategories(html)
                            if (baseCategories.isNotEmpty()) {
                                val enriched = baseCategories.map { cat ->
                                    val subBaskets = if (cat.code.isNotEmpty()) {
                                        val detailHtml = client.fetchBasketDistributionDetailRawHtml(cat.code)
                                        if (!detailHtml.isNullOrBlank()) CreditsParser.parseSubBaskets(detailHtml) else emptyList()
                                    } else {
                                        emptyList()
                                    }
                                    cat.copy(subBaskets = subBaskets)
                                }
                                Vault.saveCreditBaskets(context, enriched)
                                updated = true
                            }
                        }
                    }
                    if (needsCurriculum) {
                        val currHtml = client.fetchStudentCurriculumRawHtml()
                        if (!currHtml.isNullOrBlank()) {
                            val parsedMap = CreditsParser.parseCurriculumCourseMap(currHtml)
                            if (parsedMap.isNotEmpty()) {
                                Vault.saveCurriculumCourseMap(context, parsedMap)
                                updated = true
                            }
                        }
                    }
                    if (updated) {
                        withContext(Dispatchers.Main) { basketCacheVersion++ }
                    }
                }
            }
        }
    }

    val ungradedCreditsByCategoryAndSubBasket = remember(timetable, marksData, effectiveHistoryData, attemptsMap, curriculumCourseMap) {
        val ungradedEntries = buildAllInProgressCourses(
            context = context,
            activeTimetable = timetable,
            activeMarksData = marksData,
            historyData = effectiveHistoryData,
            attemptsMap = attemptsMap
        )

        val historyDistByCode = effectiveHistoryData
            .mapNotNull { item ->
                val code = item.courseCode.trim().uppercase(Locale.ENGLISH)
                val dist = item.courseDistribution.orEmpty().trim().uppercase(Locale.ENGLISH)
                if (code.isNotEmpty() && dist.isNotEmpty()) code to dist else null
            }
            .toMap()

        val categoryCredits = mutableMapOf<String, Double>()
        val subBasketCredits = mutableMapOf<String, Double>()

        ungradedEntries.forEach { entry ->
            val code = entry.courseCode.trim().uppercase(Locale.ENGLISH)
            val cr = entry.credits
            if (code.isEmpty() || cr <= 0.0) return@forEach

            val currEntry = curriculumCourseMap[code]
            val catCode = currEntry?.categoryCode?.uppercase(Locale.ENGLISH)
                ?: historyDistByCode[code].orEmpty()
            val subName = currEntry?.subBasketName?.trim().orEmpty()

            if (catCode.isNotEmpty()) {
                categoryCredits[catCode] = (categoryCredits[catCode] ?: 0.0) + cr
            }
            if (subName.isNotEmpty()) {
                val key = subName.lowercase(Locale.ENGLISH)
                subBasketCredits[key] = (subBasketCredits[key] ?: 0.0) + cr
            }
        }
        Pair(categoryCredits, subBasketCredits)
    }

    val totalRequiredCredits = remember(creditBaskets) {
        val sum = creditBaskets.sumOf { it.totalCredits }
        if (sum > 0.0) formatVal(sum) else "160"
    }

    val listState = rememberLazyListState()

    val semesterNameMap = remember(effectiveHistoryData, attemptsMap) {
        buildSemesterNameMap(context, effectiveHistoryData, attemptsMap)
    }

    val originalGpas = remember(groupedHistory) {
        groupedHistory.mapValues { calculateSemesterGPA(it.value) }
    }

    val formattedMonthsMap = remember(groupedHistory) {
        groupedHistory.keys.associateWith { examMonth ->
            examMonth.split("-").let { parts ->
                if (parts.size == 2) {
                    "${parts[0].trim().lowercase().replaceFirstChar { it.uppercase() }} ${parts[1].trim()}"
                } else examMonth
            }
        }
    }

    val filterOptions = remember(formattedMonthsMap, groupedHistory) {
        val sortedMonths = groupedHistory.keys.sortedByDescending { parseExamMonth(it) }
        listOf("All") + sortedMonths.mapNotNull { formattedMonthsMap[it] }
    }

    val basketFilterOptions = remember(creditBaskets, transcriptHistoryData) {
        val codes = creditBaskets.map { it.code }.filter { it.isNotBlank() }.ifEmpty {
            transcriptHistoryData
                .map { it.courseDistribution.orEmpty().trim().uppercase(Locale.ENGLISH) }
                .filter { it.isNotEmpty() }
                .distinct()
        }
        if (codes.isEmpty()) emptyList() else listOf("All") + codes
    }

    val filteredHistory = remember(transcriptHistoryData, searchQuery, selectedFilter, selectedBasketFilter, formattedMonthsMap) {
        transcriptHistoryData.filter { item ->
            val q = searchQuery.trim().lowercase()
            val cCode = item.courseCode
            val cTitle = item.courseTitle
            val cType = item.courseType
            val cGrade = item.grade
            val cCredits = item.credits
            val cDist = item.courseDistribution.orEmpty().trim().uppercase(Locale.ENGLISH)

            val matchesSearch = q.isBlank() ||
                    cCode.lowercase().contains(q) ||
                    cTitle.lowercase().contains(q) ||
                    cType.lowercase().contains(q) ||
                    cGrade.lowercase().contains(q) ||
                    cCredits.lowercase().contains(q)

            val itemFormattedMonth = formattedMonthsMap[item.examMonth.ifEmpty { "Unknown Semester" }] ?: ""
            val matchesSem = selectedFilter == "All" || selectedFilter == itemFormattedMonth
            val matchesBasket = selectedBasketFilter == "All" || cDist == selectedBasketFilter

            matchesSearch && matchesSem && matchesBasket
        }
    }

    val sortedAndGroupedHistory = remember(filteredHistory, selectedSort) {
        if (!selectedSort.isSemesterGrouped) {
            emptyMap()
        } else {
            val sorted = when (selectedSort) {
                HistorySortOption.SEMESTER_ASC -> filteredHistory.sortedBy { parseExamMonth(it.examMonth) }
                else -> filteredHistory.sortedByDescending { parseExamMonth(it.examMonth) }
            }
            sorted.groupBy { it.examMonth.ifEmpty { "Unknown Semester" } }
        }
    }

    val flatSortedHistory = remember(filteredHistory, selectedSort) {
        if (selectedSort.isSemesterGrouped) {
            emptyList()
        } else {
            when (selectedSort) {
                HistorySortOption.GRADE_DESC -> filteredHistory.sortedWith(
                    compareByDescending<GradeHistoryItem> { getGradeRank(it.grade) }
                        .thenByDescending { parseExamMonth(it.examMonth) }
                        .thenBy { it.courseCode }
                )
                HistorySortOption.GRADE_ASC -> filteredHistory.sortedWith(
                    compareBy<GradeHistoryItem> { getGradeRank(it.grade) }
                        .thenByDescending { parseExamMonth(it.examMonth) }
                        .thenBy { it.courseCode }
                )
                HistorySortOption.CREDITS_DESC -> filteredHistory.sortedWith(
                    compareByDescending<GradeHistoryItem> { it.credits.toDoubleOrNull() ?: 0.0 }
                        .thenByDescending { getGradeRank(it.grade) }
                        .thenBy { it.courseCode }
                )
                HistorySortOption.CODE_ASC -> filteredHistory.sortedWith(
                    compareBy<GradeHistoryItem> { it.courseCode }
                        .thenByDescending { parseExamMonth(it.examMonth) }
                )
                HistorySortOption.CREDITS_ASC -> filteredHistory.sortedWith(
                    compareBy<GradeHistoryItem> { it.credits.toDoubleOrNull() ?: 0.0 }
                        .thenByDescending { getGradeRank(it.grade) }
                        .thenBy { it.courseCode }
                )
                HistorySortOption.CODE_DESC -> filteredHistory.sortedWith(
                    compareByDescending<GradeHistoryItem> { it.courseCode }
                        .thenByDescending { parseExamMonth(it.examMonth) }
                )
                else -> filteredHistory
            }
        }
    }

    val gradeCounts = remember(effectiveHistoryData) {
        val counts = mutableMapOf<String, Int>()
        effectiveHistoryData.forEach { item ->
            val grade = item.grade.trim().uppercase()
            if (grade.isNotEmpty()) {
                counts[grade] = (counts[grade] ?: 0) + 1
            }
        }
        val order = listOf("S", "A", "B", "C", "D", "E", "F", "N", "U")
        counts.entries
            .sortedBy { order.indexOf(it.key).takeIf { idx -> idx >= 0 } ?: 99 }
            .associate { it.key to it.value }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 130.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            val creditsArrowRot by animateFloatAsState(
                targetValue = if (isCreditsDistExpanded) 180f else 0f,
                label = "creditsDistArrow"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                Color.Transparent
                            )
                        )
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RoundedCornerShape(20.dp)
                    )
                    .animateContentSize(animationSpec = tween(250, easing = FastOutSlowInEasing))
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column {
                            Text(
                                text = "Overall CGPA",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = historySummary?.cgpa ?: "0.00",
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurface,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${formatNumStr(historySummary?.creditsEarned)} / $totalRequiredCredits",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                )
                            }

                            if (creditBaskets.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { isCreditsDistExpanded = !isCreditsDistExpanded }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Credits Breakdown",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Icon(
                                        imageVector = Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Toggle Credits Distribution",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .size(16.dp)
                                            .rotate(creditsArrowRot)
                                    )
                                }
                            }
                        }
                    }

                    if (isCreditsDistExpanded && creditBaskets.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                        Spacer(Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Credits Distribution",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            val hasAnyUngraded = ungradedCreditsByCategoryAndSubBasket.first.isNotEmpty()
                            if (hasAnyUngraded) {
                                Text(
                                    text = if (includeUngradedCredits) "Ungraded courses included" else "+ Ungraded",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (includeUngradedCredits) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable { includeUngradedCredits = !includeUngradedCredits }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Spacer(Modifier.height(12.dp))

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            creditBaskets.forEach { basket ->
                                val extraCatCr = if (includeUngradedCredits && basket.code.isNotEmpty()) {
                                    ungradedCreditsByCategoryAndSubBasket.first[basket.code] ?: 0.0
                                } else {
                                    0.0
                                }
                                val displayEarned = basket.earnedCredits + extraCatCr
                                val isOverfilled = basket.totalCredits > 0.0 && displayEarned > basket.totalCredits
                                val isCompleted = basket.totalCredits > 0.0 && displayEarned >= basket.totalCredits
                                val fraction = if (basket.totalCredits > 0.0) {
                                    (displayEarned / basket.totalCredits).toFloat().coerceIn(0f, 1f)
                                } else {
                                    0f
                                }
                                val barTint = if (isCompleted) MarksColorSuccess else MaterialTheme.colorScheme.primary
                                val isCatExpanded = expandedCategories[basket.code] ?: false
                                val hasSubBaskets = basket.subBaskets.isNotEmpty()
                                val subArrowRot by animateFloatAsState(
                                    targetValue = if (isCatExpanded) 180f else 0f,
                                    label = "catSubArrow_${basket.code}"
                                )

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .then(
                                            if (hasSubBaskets) {
                                                Modifier.clickable {
                                                    expandedCategories[basket.code] = !isCatExpanded
                                                }
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .padding(vertical = 2.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = basket.category,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (hasSubBaskets) {
                                                Icon(
                                                    imageVector = Icons.Default.KeyboardArrowDown,
                                                    contentDescription = "Expand sub-baskets",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .size(15.dp)
                                                        .rotate(subArrowRot)
                                                )
                                            }
                                        }

                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            if (isOverfilled) {
                                                Text(
                                                    text = "+${formatVal(displayEarned - basket.totalCredits)} extra",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MarksColorSuccess,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                )
                                            }
                                            Text(
                                                text = "${formatVal(displayEarned)} / ${formatVal(basket.totalCredits)}",
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isCompleted) MarksColorSuccess else MaterialTheme.colorScheme.onSurface,
                                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    ) {
                                        if (fraction > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(fraction)
                                                    .height(4.dp)
                                                    .background(
                                                        brush = Brush.horizontalGradient(
                                                            listOf(
                                                                barTint.copy(alpha = 0.4f),
                                                                barTint
                                                            )
                                                        ),
                                                        shape = CircleShape
                                                    )
                                            )
                                        }
                                    }

                                    if (isCatExpanded && hasSubBaskets) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, top = 6.dp, bottom = 2.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            basket.subBaskets.forEach { sub ->
                                                val extraSubCr = if (includeUngradedCredits) {
                                                    ungradedCreditsByCategoryAndSubBasket.second[sub.name.lowercase(Locale.ENGLISH)] ?: 0.0
                                                } else {
                                                    0.0
                                                }
                                                val subEarned = sub.earnedCredits + extraSubCr
                                                val subOverfilled = sub.minCredits > 0.0 && subEarned > sub.minCredits
                                                val subCompleted = sub.minCredits > 0.0 && subEarned >= sub.minCredits
                                                val subFraction = if (sub.minCredits > 0.0) {
                                                    (subEarned / sub.minCredits).toFloat().coerceIn(0f, 1f)
                                                } else {
                                                    0f
                                                }
                                                val subTint = if (subCompleted) MarksColorSuccess else MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)

                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = sub.name,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Medium,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .padding(end = 8.dp)
                                                        )
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                        ) {
                                                            if (subOverfilled) {
                                                                Text(
                                                                    text = "+${formatVal(subEarned - sub.minCredits)}",
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = MarksColorSuccess,
                                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                                )
                                                            }
                                                            Text(
                                                                text = "${formatVal(subEarned)} / ${formatVal(sub.minCredits)}",
                                                                fontSize = 11.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = if (subCompleted) MarksColorSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                            )
                                                        }
                                                    }

                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .height(3.dp)
                                                            .clip(CircleShape)
                                                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                                    ) {
                                                        if (subFraction > 0f) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth(subFraction)
                                                                    .height(3.dp)
                                                                    .background(
                                                                        brush = Brush.horizontalGradient(
                                                                            listOf(
                                                                                subTint.copy(alpha = 0.4f),
                                                                                subTint
                                                                            )
                                                                        ),
                                                                        shape = CircleShape
                                                                    )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))

                    Text(
                        text = "Grade Distribution",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))

                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(gradeCounts.entries.toList()) { (grade, count) ->
                            val gColor = getGradeColor(grade)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                                    .border(1.dp, gColor.copy(alpha = 0.35f), CircleShape)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(grade, color = gColor, fontSize = 14.sp, fontWeight = FontWeight.Black)
                                Spacer(Modifier.width(6.dp))
                                Text(count.toString(), color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold, style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"))
                            }
                        }
                    }
                }
            }
        }

        // Search Bar + Sort By + Grade_History.pdf Download Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text(text = "Search courses...", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = MaterialTheme.colorScheme.primary
                    )
                )

                // Sort Icon Button beside Search Bar
                Box {
                    val isCustomSort = selectedSort != HistorySortOption.SEMESTER_DESC
                    Surface(
                        shape = CircleShape,
                        color = if (isCustomSort) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(
                            1.dp,
                            if (isCustomSort) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .clickable { sortMenuExpanded = true }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isCustomSort) selectedSort.icon else Lucide.ArrowUpDown,
                                contentDescription = "Sort courses",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        shape = RoundedCornerShape(16.dp),
                        containerColor = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    ) {
                        HistorySortOption.entries.forEach { option ->
                            val isSelected = selectedSort == option
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = null,
                                        tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = option.label,
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    selectedSort = option
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                if (isDevOptionsEnabled) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .size(52.dp)
                            .clip(CircleShape)
                            .clickable(enabled = !isDownloadingPdf) {
                                isDownloadingPdf = true
                                Toast.makeText(context, "Downloading Grade_History.pdf...", Toast.LENGTH_SHORT).show()
                                coroutineScope.launch {
                                    val result = downloadAndSaveGradeHistoryPdf(context)
                                    isDownloadingPdf = false
                                    if (result.isSuccess) {
                                        Toast.makeText(context, "Saved Grade_History.pdf to Downloads", Toast.LENGTH_SHORT).show()
                                        result.getOrNull()?.let { pdfUri ->
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                                    setDataAndType(pdfUri, "application/pdf")
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(context, "No PDF viewer found", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    } else {
                                        val err = result.exceptionOrNull()?.message ?: "Download failed"
                                        Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isDownloadingPdf) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Icon(
                                    imageVector = Lucide.ArrowDownToLine,
                                    contentDescription = "Download Grade_History.pdf",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Dynamic Semester Filters + Basket M3 Filter Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filterOptions) { option ->
                        val isSelected = selectedFilter == option
                        FilterChip(
                            selected = isSelected,
                            onClick = { selectedFilter = option },
                            label = { Text(text = option, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                            ),
                            shape = CircleShape,
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                            )
                        )
                    }
                }

                if (basketFilterOptions.size > 1) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(basketFilterOptions) { basketCode ->
                            val isSelected = selectedBasketFilter == basketCode
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedBasketFilter = basketCode },
                                label = { Text(text = basketCode, fontSize = 13.sp, fontWeight = FontWeight.Bold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                shape = CircleShape,
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                    selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                )
                            )
                        }
                    }
                }
            }
        }

        if (filteredHistory.isEmpty()) {
            item(key = "history_empty_state") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No matching courses found",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else if (selectedSort.isSemesterGrouped) {
            sortedAndGroupedHistory.forEach { (examMonth, courses) ->
                val isExpanded = expandedStates[examMonth] ?: true
                val semGpa = originalGpas[examMonth] ?: 0.0
                val formattedMonth = formattedMonthsMap[examMonth] ?: examMonth

                item(key = "header_$examMonth") {
                    val rotation by animateFloatAsState(if (isExpanded) 180f else 0f, label = "arrow_rotation_$examMonth")

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { expandedStates[examMonth] = !isExpanded }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val mappedSem = semesterNameMap[examMonth]
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text(
                                text = mappedSem ?: formattedMonth,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold
                            )
                            if (mappedSem != null) {
                                Text(
                                    text = formattedMonth,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .background(
                                        if (isExpanded) MaterialTheme.colorScheme.primaryContainer
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                        CircleShape
                                    )
                                    .padding(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = String.format(Locale.US, "SGPA %.2f", semGpa),
                                    color = if (isExpanded) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                )
                            }

                            Spacer(Modifier.width(8.dp))

                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Expand/Collapse",
                                modifier = Modifier.rotate(rotation),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (isExpanded) {
                    items(
                        items = courses,
                        key = { "${it.courseCode}_${it.courseType}_${it.examMonth}_${it.grade}" }
                    ) { course ->
                        EnhancedHistoryItemCard(
                            course = course,
                            onClick = { onCourseClick(course) }
                        )
                    }
                }
            }
        } else {
            items(
                items = flatSortedHistory,
                key = { "flat_${it.courseCode}_${it.courseType}_${it.examMonth}_${it.grade}" }
            ) { course ->
                val examMonth = course.examMonth
                val semLabel = semesterNameMap[examMonth] ?: formattedMonthsMap[examMonth] ?: examMonth
                EnhancedHistoryItemCard(
                    course = course,
                    subtitleSuffix = semLabel.takeIf { it.isNotBlank() },
                    onClick = { onCourseClick(course) }
                )
            }
        }
    }
}

