@file:Suppress(
    "SpellCheckingInspection",
    "UNUSED_VARIABLE",
    "UNUSED_PARAMETER",
    "UseKtx",
    "RedundantSamConstructor",
    "RemoveRedundantQualifierName",
    "CanBeVal"
)

package com.vtop.ui.screens.sub

import android.annotation.SuppressLint
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vtop.logic.ExamAttendanceProjector
import com.vtop.models.*
import com.vtop.sync.SyncManager
import com.vtop.ui.screens.main.premiumBorderColor
import com.vtop.ui.screens.main.premiumSurfaceColor
import com.vtop.ui.theme.VtopGreen
import com.vtop.ui.theme.VtopPrimaryBlue
import com.vtop.ui.theme.VtopYellow
import com.vtop.utils.AnalyticsManager
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

// --- UI Data Models ---

data class BunkOccurrence(
    val date: LocalDate,
    val courseCode: String,
    val courseType: String,
    val slot: String,
    val weight: Int,
    val isDefaultBunk: Boolean = true,
    val isPosted: Boolean = false
) {
    val key: String
        get() = "$date|$courseCode|$courseType|$slot"
}

data class AuditLogEntry(
    val dateStr: String,
    val dayOfWeek: String,
    val reason: String,
    val deltaClasses: Int,
    val isBunk: Boolean,
    val occurrences: List<BunkOccurrence>,
    val isPosted: Boolean = false,
    val isNotPostedRow: Boolean = false
)

data class ExamMilestoneProjection(
    val label: String,
    val projectedAttended: Int,
    val projectedTotal: Int,
    val projectedPct: Float
)

data class ExamMilestoneTarget(
    val name: String,
    val startDate: LocalDate,
    val cutoffDate: LocalDate
)

data class CourseTypeBunkUiModel(
    val displayType: String,
    val slotSummary: String,
    val currentAttended: Int,
    val currentTotal: Int,
    val currentPct: Float,
    val remainingClasses: Int,
    val plannedBunks: Int,
    val selectedOccurrences: List<BunkOccurrence>,
    val projectedAttended: Int,
    val projectedTotal: Int,
    val projectedPct: Float,
    val pendingExamProjections: List<ExamMilestoneProjection>,
    val additionalSafeBunks: Int,
    val requiredToAttend: Int,
    val auditStartDateStr: String,
    val auditStartAttended: Int,
    val auditStartTotal: Int,
    val auditLog: List<AuditLogEntry>,
    val noData: Boolean = false
)

data class CourseBunkUiModel(
    val courseCode: String,
    val courseName: String?,
    val theory: CourseTypeBunkUiModel?,
    val lab: CourseTypeBunkUiModel?
)

data class CalendarContext(
    val semesterName: String = "Unknown Semester",
    val startDate: LocalDate = LocalDate.now().minusMonths(4),
    val endDate: LocalDate = LocalDate.now().plusMonths(5),
    val trueEndDate: LocalDate = LocalDate.now().plusMonths(5),
    val weekOffs: Set<DayOfWeek> = setOf(DayOfWeek.SUNDAY),
    val holidays: Map<LocalDate, String> = emptyMap(),
    val isResolvedFromCalendar: Boolean = false
)

// --- Helper Functions ---

private val SHORT_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MMM-yy", Locale.ENGLISH)
private val DAY_MONTH_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd MMM", Locale.ENGLISH)
private val DAY_SHORT_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE", Locale.ENGLISH)
private val FULL_DATE_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH)

private fun parseAttendanceDate(
    dateStr: String?,
    referenceDate: LocalDate
): LocalDate? {
    if (dateStr.isNullOrBlank()) return null

    return try {
        val value = dateStr.trim()
        val datePart = value.substringAfter(",").trim()
        val parts = datePart.split("-")
        if (parts.size != 2) return null

        val day = parts[0].toInt()
        val month = parts[1].toInt()
        LocalDate.of(referenceDate.year, month, day)
    } catch (_: Exception) {
        null
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MultiSelectDatePickerDialog(
    initialSelectedDates: Set<LocalDate>,
    onDismissRequest: () -> Unit,
    onDatesSelected: (Set<LocalDate>) -> Unit
) {
    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    var localSelectedDates by remember { mutableStateOf(initialSelectedDates) }

    DatePickerDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = { onDatesSelected(localSelectedDates) }) {
                Text("Done", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 12.dp)) {
                Text(
                    text = "Select Dates",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (localSelectedDates.isEmpty()) "No dates selected"
                    else "${localSelectedDates.size} days selected",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = currentMonth.format(DateTimeFormatter.ofPattern("MMMM yyyy")),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 12.dp)
                )
                Row {
                    IconButton(onClick = { currentMonth = currentMonth.minusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous Month")
                    }
                    IconButton(onClick = { currentMonth = currentMonth.plusMonths(1) }) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next Month")
                    }
                }
            }

            val daysOfWeek = listOf("S", "M", "T", "W", "T", "F", "S")
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                daysOfWeek.forEach { dow ->
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        Text(
                            text = dow,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            val firstDayOfMonth = currentMonth.atDay(1)
            val startOffset = (firstDayOfMonth.dayOfWeek.value % 7)
            val daysInMonth = currentMonth.lengthOfMonth()
            val totalCells = startOffset + daysInMonth
            val rows = ceil(totalCells / 7f).toInt()
            val today = remember { LocalDate.now() }

            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                for (row in 0 until rows) {
                    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                        for (col in 0 until 7) {
                            val cellIndex = row * 7 + col
                            val day = cellIndex - startOffset + 1

                            if (day in 1..daysInMonth) {
                                val date = currentMonth.atDay(day)
                                val isSelected = localSelectedDates.contains(date)
                                val isToday = date == today

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .padding(4.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            localSelectedDates = if (isSelected) localSelectedDates - date else localSelectedDates + date
                                        }
                                        .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                        .border(
                                            width = if (isToday && !isSelected) 1.dp else 0.dp,
                                            color = if (isToday && !isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            shape = CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = day.toString(),
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                                        else if (isToday) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

fun isInstructionalDay(date: LocalDate, ctx: CalendarContext): Boolean {
    if (date.isBefore(ctx.startDate) || date.isAfter(ctx.endDate)) return false
    if (ctx.weekOffs.contains(date.dayOfWeek)) return false
    if (ctx.holidays.containsKey(date)) return false
    return true
}

private fun isSameTypeGroup(a: String?, b: String?): Boolean {
    if (a == b) return true
    val aLab = a?.contains("L") == true || a?.contains("P") == true
    val bLab = b?.contains("L") == true || b?.contains("P") == true
    return aLab == bLab
}

private fun isLabType(type: String?): Boolean {
    val t = type?.uppercase(Locale.ENGLISH) ?: return false
    return t.contains("L") || t.contains("P") || t.contains("PRACTICAL") || t.contains("ELA")
}

private fun getSlotWeight(slotStr: String?): Int {
    if (slotStr.isNullOrBlank() || slotStr == "-" || slotStr.equals("N/A", ignoreCase = true)) return 0
    return slotStr.split("+").size
}

private fun parseDayOfWeekKey(rawKey: String): DayOfWeek? {
    return when (rawKey.trim().uppercase(Locale.ENGLISH).take(3)) {
        "MON" -> DayOfWeek.MONDAY
        "TUE" -> DayOfWeek.TUESDAY
        "WED" -> DayOfWeek.WEDNESDAY
        "THU" -> DayOfWeek.THURSDAY
        "FRI" -> DayOfWeek.FRIDAY
        "SAT" -> DayOfWeek.SATURDAY
        "SUN" -> DayOfWeek.SUNDAY
        else -> null
    }
}

private fun examSortPriority(name: String): Int {
    val u = name.uppercase(Locale.ENGLISH)
    return when {
        u.contains("CAT") && (u.contains("1") || (u.contains("-I") && !u.contains("II"))) -> 1
        u.contains("CAT") && (u.contains("2") || u.contains("II")) -> 2
        u.contains("FAT") -> 3
        else -> 4
    }
}

@SuppressLint("NewApi")
fun getCalendarContext(context: Context, selectedSemester: String): CalendarContext {
    val fallbackStart = LocalDate.now().minusMonths(4)
    val fallbackEnd = LocalDate.now().plusMonths(5)
    val (semId) = com.vtop.utils.Vault.getSelectedSemester(context)
    val liveEvents = com.vtop.utils.Vault.getAcademicCalendar(context, semId ?: "")

    if (liveEvents.isEmpty()) {
        return CalendarContext(
            semesterName = selectedSemester,
            startDate = fallbackStart,
            endDate = fallbackEnd,
            trueEndDate = fallbackEnd,
            isResolvedFromCalendar = false
        )
    }

    val parseFormats = listOf(
        java.text.SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH),
        java.text.SimpleDateFormat("dd-MMMM-yyyy", Locale.ENGLISH)
    )

    fun parseEventDateSafely(dateStr: String?): java.util.Date? {
        if (dateStr == null) return null
        for (f in parseFormats) {
            try {
                val d = f.parse(dateStr)
                if (d != null) return d
            } catch (_: Exception) {}
        }
        return null
    }

    var startDate = LocalDate.MAX
    var endDate = LocalDate.MIN
    val holidays = mutableMapOf<LocalDate, String>()

    for (event in liveEvents) {
        try {
            val dateObj = parseEventDateSafely(event.date) ?: continue
            val localDate = Instant.ofEpochMilli(dateObj.time).atZone(ZoneId.systemDefault()).toLocalDate()
            val title = event.particulars.lowercase(Locale.ENGLISH)

            if (title.contains("commencement")) {
                if (localDate.isBefore(startDate)) startDate = localDate
            }
            if (title.contains("last instructional day") || title.contains("last working day") || title.contains("last day")) {
                if (localDate.isAfter(endDate)) endDate = localDate
            }

            val isHoliday = title.contains("holiday") ||
                    title.contains("no instructional") ||
                    title.contains("non instructional") ||
                    title.contains("exam") ||
                    title.contains("assessment") ||
                    (title.contains("fat") && !title.contains("lab fat")) ||
                    (title.contains("cat") && !title.contains("vacation"))

            if (isHoliday) {
                holidays[localDate] = event.particulars
            }
        } catch (_: Exception) {}
    }

    var resolved = true
    if (startDate == LocalDate.MAX) {
        startDate = liveEvents.firstOrNull()?.date?.let { parseEventDateSafely(it) }?.let {
            Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate()
        } ?: run {
            resolved = false
            fallbackStart
        }
    }

    if (endDate == LocalDate.MIN) {
        endDate = liveEvents.lastOrNull()?.date?.let { parseEventDateSafely(it) }?.let {
            Instant.ofEpochMilli(it.time).atZone(ZoneId.systemDefault()).toLocalDate()
        } ?: run {
            resolved = false
            fallbackEnd
        }
    }

    if (endDate.isBefore(startDate)) {
        endDate = startDate.plusMonths(5)
    }

    return CalendarContext(
        semesterName = selectedSemester,
        startDate = startDate,
        endDate = endDate,
        trueEndDate = endDate,
        weekOffs = setOf(DayOfWeek.SUNDAY),
        holidays = holidays,
        isResolvedFromCalendar = resolved
    )
}

@Composable
private fun HowThisWorksAccordion(
    expanded: Boolean,
    onToggle: () -> Unit,
    description: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = premiumSurfaceColor()),
        border = BorderStroke(1.dp, premiumBorderColor())
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle() }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "How this works",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(180)),
                exit = shrinkVertically(animationSpec = tween(150))
            ) {
                Column {
                    HorizontalDivider(color = premiumBorderColor())
                    Text(
                        text = description,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    )
                }
            }
        }
    }
}

// --- Main Composable ---

@SuppressLint("NewApi")
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun BunkSimulatorTab(
    timetable: TimetableModel,
    attendanceData: List<AttendanceModel>,
    selectedSemester: String,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) { AnalyticsManager.logScreenView("Bunk_Simulator_Screen") }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val prefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }

    val isSyncing by SyncManager.isSyncing.collectAsState()
    val pullRefreshState = rememberPullRefreshState(
        refreshing = isSyncing,
        onRefresh = { SyncManager.performSync(context, priorityTab = "ATTENDANCE") }
    )

    val (semesterId) = remember(selectedSemester) { com.vtop.utils.Vault.getSelectedSemester(context) }
    val academicCalendar = remember(selectedSemester) { com.vtop.utils.Vault.getAcademicCalendar(context, semesterId ?: "") }
    val calCtx = remember(selectedSemester) { getCalendarContext(context, selectedSemester) }
    val today = remember { LocalDate.now() }

    val scheduleByDay = remember(timetable) {
        val map = mutableMapOf<DayOfWeek, List<CourseSession>>()
        timetable.scheduleMap.forEach { (key, sessions) ->
            parseDayOfWeekKey(key)?.let { dow -> map[dow] = sessions }
        }
        map
    }

    val courseNameByCode = remember(timetable) {
        val map = mutableMapOf<String, String>()
        timetable.scheduleMap.values.forEach { sessions ->
            sessions.forEach { s ->
                val code = s.courseCode?.trim()
                val name = s.courseName?.trim()
                if (!code.isNullOrEmpty() && !name.isNullOrEmpty() && !map.containsKey(code)) {
                    map[code] = name
                }
            }
        }
        map
    }

    val slotsByCourseComponent = remember(timetable) {
        val map = mutableMapOf<Pair<String, Boolean>, LinkedHashSet<String>>()
        timetable.scheduleMap.values.forEach { sessions ->
            sessions.forEach { s ->
                val code = s.courseCode?.trim().orEmpty()
                val rawSlot = s.slot?.trim().orEmpty()
                if (code.isNotEmpty() && rawSlot.isNotEmpty() && rawSlot != "-" && !rawSlot.equals("N/A", ignoreCase = true)) {
                    val isLab = isLabType(s.courseType)
                    val set = map.getOrPut(code to isLab) { LinkedHashSet() }
                    rawSlot.split("+").forEach { token ->
                        val clean = token.trim()
                        if (clean.isNotEmpty()) set.add(clean)
                    }
                }
            }
        }
        map.mapValues { (_, set) -> set.joinToString("+") }
    }

    // --- Persistent State & Exam Lookups ---
    var customTargetDate by remember {
        val savedEpoch = prefs.getLong("BUNK_CUSTOM_DATE", -1L)
        val initialDate = if (savedEpoch != -1L) Instant.ofEpochMilli(savedEpoch).atZone(ZoneId.of("UTC")).toLocalDate() else null
        mutableStateOf(initialDate)
    }
    var targetAttendanceInput by rememberSaveable {
        mutableStateOf(prefs.getInt("BUNK_TARGET_PCT", 75).toString())
    }
    var isTargetFieldFocused by remember { mutableStateOf(false) }

    fun commitTargetAttendanceInput() {
        val parsed = targetAttendanceInput.toIntOrNull()?.coerceIn(1, 100) ?: 75
        targetAttendanceInput = parsed.toString()
        prefs.edit().putInt("BUNK_TARGET_PCT", parsed).apply()
    }

    val targetThresholdPct = (targetAttendanceInput.toIntOrNull() ?: 75).coerceIn(1, 100)
    val targetFraction = targetThresholdPct / 100.0

    var showTargetDatePicker by remember { mutableStateOf(false) }
    var mainHowItWorksExpanded by rememberSaveable { mutableStateOf(false) }
    var detailsHowItWorksExpanded by rememberSaveable { mutableStateOf(false) }

    val allExams = remember(academicCalendar) { ExamAttendanceProjector.getAllExams(academicCalendar) }

    // Pending exams ordered nearest -> farthest (CAT-1, CAT-2, FAT), guaranteeing FAT is present
    val pendingExams = remember(allExams, calCtx.trueEndDate, today) {
        val upcoming = allExams
            .filter { !it.startDate.isBefore(today) }
            .map { ExamMilestoneTarget(it.name, it.startDate, it.cutoffDate) }
            .sortedWith(compareBy({ it.startDate }, { examSortPriority(it.name) }))
            .toMutableList()

        val hasFat = upcoming.any { it.name.contains("FAT", ignoreCase = true) }
        if (!hasFat && !calCtx.trueEndDate.isBefore(today) && calCtx.trueEndDate.year in 2000..2100) {
            upcoming.add(
                ExamMilestoneTarget(
                    name = "FAT",
                    startDate = calCtx.trueEndDate.plusDays(1),
                    cutoffDate = calCtx.trueEndDate
                )
            )
        }
        upcoming.sortedWith(compareBy({ it.startDate }, { examSortPriority(it.name) }))
    }

    val nearestExam = pendingExams.firstOrNull()
    val calculationEndDate = customTargetDate ?: nearestExam?.cutoffDate ?: calCtx.trueEndDate

    var selectedDates by remember { mutableStateOf(emptySet<LocalDate>()) }
    var attendanceOverrides by remember { mutableStateOf(emptySet<String>()) }
    var postedOverrides by remember { mutableStateOf(emptyMap<String, Boolean>()) }
    var showBunkDatePicker by remember { mutableStateOf(false) }

    var viewingCourseCode by rememberSaveable { mutableStateOf<String?>(null) }
    var viewingDisplayType by rememberSaveable { mutableStateOf<String?>(null) }
    var showPostedClassesInDetails by rememberSaveable { mutableStateOf(false) }

    // --- Single-Pass CPU & Battery-Efficient Calculation Pipeline ---
    val groupedCourses = remember(
        selectedDates,
        attendanceOverrides,
        postedOverrides,
        scheduleByDay,
        courseNameByCode,
        slotsByCourseComponent,
        timetable.courseStartDates,
        attendanceData,
        calculationEndDate,
        customTargetDate,
        pendingExams,
        calCtx,
        targetFraction,
        targetThresholdPct
    ) {
        val courseMap = linkedMapOf<String, MutableList<AttendanceModel>>()
        attendanceData.forEach { att ->
            val code = att.courseCode?.trim()?.takeIf { it.isNotEmpty() } ?: return@forEach
            courseMap.getOrPut(code) { mutableListOf() }.add(att)
        }

        val rawMilestones = buildList {
            if (pendingExams.isNotEmpty()) {
                pendingExams.forEach { exam ->
                    val bounded = if (exam.cutoffDate.year in 2000..2100) exam.cutoffDate else today.plusMonths(5)
                    add(exam.name to bounded)
                }
            } else {
                val eos = if (calCtx.trueEndDate.year in 2000..2100) calCtx.trueEndDate else today.plusMonths(5)
                add("FAT" to eos)
            }
            if (customTargetDate != null) {
                val customBounded = if (customTargetDate!!.year in 2000..2100) customTargetDate!! else today.plusMonths(5)
                add("Custom (${customTargetDate!!.format(SHORT_DATE_FMT)})" to customBounded)
            }
        }

        courseMap.mapNotNull { (code, attList) ->
            var theoryModel: CourseTypeBunkUiModel? = null
            var labModel: CourseTypeBunkUiModel? = null
            val courseName = courseNameByCode[code]

            attList.forEach { att ->
                val isLab = isLabType(att.courseType)
                val displayType = if (isLab) "Lab" else "Theory"
                val slotSummary = slotsByCourseComponent[code to isLab].orEmpty()
                val noData = att.history.isNullOrEmpty()

                val historyByDate = att.history
                    .orEmpty()
                    .mapNotNull { h -> parseAttendanceDate(h.date, today)?.let { d -> d to h } }
                    .groupBy({ it.first }, { it.second })
                val postedDates = historyByDate.keys

                val specificStartDateStr = timetable.courseStartDates.entries.firstOrNull { (key, _) ->
                    if (key.startsWith("$code|")) {
                        val typePart = key.substringAfter("|").uppercase(Locale.ENGLISH)
                        val isMapKeyLab = typePart.contains("LAB") || typePart.contains("PRACTICAL") || typePart.contains("ELA") || typePart == "LO" || typePart == "L" || typePart == "P"
                        isLab == isMapKeyLab
                    } else false
                }?.value

                val rawStartDate = specificStartDateStr?.let {
                    try {
                        val parsed = LocalDate.parse(it, FULL_DATE_FMT)
                        if (parsed.isAfter(calCtx.startDate.minusMonths(1)) && parsed.isBefore(calCtx.trueEndDate.plusMonths(1))) parsed else calCtx.startDate
                    } catch (_: Exception) { calCtx.startDate }
                } ?: calCtx.startDate

                val projectionStartDate = if (rawStartDate.year !in 2000..2100) today.minusMonths(4) else rawStartDate
                val safeEndDate = if (calculationEndDate.year !in 2000..2100) today.plusMonths(5) else calculationEndDate

                var loopMaxDate = safeEndDate
                for ((_, mDate) in rawMilestones) {
                    if (mDate.isAfter(loopMaxDate)) loopMaxDate = mDate
                }

                val attended = att.attendedClasses?.toIntOrNull() ?: 0
                val total = att.totalClasses?.toIntOrNull() ?: 0
                val currentPct = if (total > 0) attended.toFloat() / total * 100f else 0f

                var runningSimulatedAttended = attended
                var runningAddedTotal = 0

                var targetRemaining = 0
                var targetSimulatedAttended = attended
                var plannedBunks = 0
                var futureBunks = 0

                val milestoneSnapshots = arrayOfNulls<ExamMilestoneProjection>(rawMilestones.size)

                val selectedOccurrences = mutableListOf<BunkOccurrence>()
                val auditLog = mutableListOf<AuditLogEntry>()
                val auditStartStr = "Current Standings"

                var curr = projectionStartDate
                var guardSteps = 0
                while (!curr.isAfter(loopMaxDate) && guardSteps < 400) {
                    guardSteps++
                    val withinTargetWindow = !curr.isAfter(safeEndDate)
                    val isPosted = postedDates.contains(curr)

                    if (isInstructionalDay(curr, calCtx) || isPosted) {
                        val matchingClasses = scheduleByDay[curr.dayOfWeek].orEmpty().filter {
                            it.courseCode == code && isSameTypeGroup(it.courseType, att.courseType)
                        }

                        val weight = matchingClasses.sumOf { getSlotWeight(it.slot) }

                        if (weight > 0) {
                            val isPast = !curr.isAfter(today)
                            val dStr = curr.format(DAY_MONTH_FMT)
                            val dayStr = curr.format(DAY_SHORT_FMT)

                            if (isPosted) {
                                val historyMatches = historyByDate[curr].orEmpty()

                                val bunkOccs = mutableListOf<BunkOccurrence>()
                                val attendOccs = mutableListOf<BunkOccurrence>()
                                val odOccs = mutableListOf<BunkOccurrence>()

                                matchingClasses.forEach { session ->
                                    val sessionWeight = getSlotWeight(session.slot)
                                    if (sessionWeight > 0) {
                                        val occurrence = BunkOccurrence(
                                            date = curr,
                                            courseCode = code,
                                            courseType = att.courseType ?: "",
                                            slot = session.slot ?: "",
                                            weight = sessionWeight,
                                            isDefaultBunk = false,
                                            isPosted = true
                                        )

                                        val overriddenStatus = postedOverrides[occurrence.key]
                                        val isActuallyPresent = historyMatches.any {
                                            it.slot?.contains(session.slot ?: "") == true &&
                                                    (it.status?.contains("Present", true) == true || it.status?.contains("Attended", true) == true)
                                        }
                                        val isActuallyOD = historyMatches.any {
                                            it.slot?.contains(session.slot ?: "") == true &&
                                                    it.status?.contains("On Duty", true) == true
                                        }

                                        val wasAttended = isActuallyPresent || isActuallyOD
                                        val finalIsPresent = overriddenStatus ?: wasAttended

                                        if (wasAttended && !finalIsPresent) {
                                            runningSimulatedAttended -= sessionWeight
                                        } else if (!wasAttended && finalIsPresent) {
                                            runningSimulatedAttended += sessionWeight
                                        }

                                        if (finalIsPresent) {
                                            if (isActuallyOD && overriddenStatus == null) odOccs.add(occurrence)
                                            else attendOccs.add(occurrence)
                                        } else {
                                            bunkOccs.add(occurrence)
                                        }

                                        if (overriddenStatus != null) {
                                            selectedOccurrences += occurrence
                                            if (!finalIsPresent && withinTargetWindow) {
                                                plannedBunks += sessionWeight
                                            }
                                        }
                                    }
                                }

                                if (attendOccs.isNotEmpty()) {
                                    auditLog.add(AuditLogEntry(dStr, dayStr, "Present", attendOccs.sumOf { it.weight }, false, attendOccs, isPosted = true))
                                }
                                if (odOccs.isNotEmpty()) {
                                    auditLog.add(AuditLogEntry(dStr, dayStr, "On Duty", odOccs.sumOf { it.weight }, false, odOccs, isPosted = true))
                                }
                                if (bunkOccs.isNotEmpty()) {
                                    auditLog.add(AuditLogEntry(dStr, dayStr, "Absent", bunkOccs.sumOf { it.weight }, true, bunkOccs, isPosted = true))
                                }
                                if (attendOccs.isEmpty() && odOccs.isEmpty() && bunkOccs.isEmpty()) {
                                    auditLog.add(AuditLogEntry(dStr, dayStr, "Posted", weight, false, emptyList(), isPosted = true))
                                }
                            } else {
                                runningAddedTotal += weight
                                val isSelected = selectedDates.contains(curr)

                                val bunkOccs = mutableListOf<BunkOccurrence>()
                                val attendOccs = mutableListOf<BunkOccurrence>()

                                matchingClasses.forEach { session ->
                                    val sessionWeight = getSlotWeight(session.slot)
                                    if (sessionWeight > 0) {
                                        val occurrence = BunkOccurrence(
                                            date = curr,
                                            courseCode = code,
                                            courseType = att.courseType ?: "",
                                            slot = session.slot ?: "",
                                            weight = sessionWeight,
                                            isDefaultBunk = isSelected,
                                            isPosted = false
                                        )
                                        val isBunking = if (isSelected) occurrence.key !in attendanceOverrides else occurrence.key in attendanceOverrides

                                        if (isSelected || isPast || isBunking) {
                                            selectedOccurrences += occurrence
                                        }

                                        if (isBunking) {
                                            bunkOccs.add(occurrence)
                                            if (withinTargetWindow) {
                                                plannedBunks += sessionWeight
                                                futureBunks += sessionWeight
                                            }
                                        } else {
                                            runningSimulatedAttended += sessionWeight
                                            attendOccs.add(occurrence)
                                        }
                                    }
                                }

                                if (bunkOccs.isNotEmpty()) {
                                    auditLog.add(
                                        AuditLogEntry(
                                            dateStr = dStr,
                                            dayOfWeek = dayStr,
                                            reason = if (isPast) "Not posted (Bunked)" else "Planned Bunk",
                                            deltaClasses = bunkOccs.sumOf { it.weight },
                                            isBunk = true,
                                            occurrences = bunkOccs,
                                            isPosted = false,
                                            isNotPostedRow = isPast
                                        )
                                    )
                                }
                                if (attendOccs.isNotEmpty()) {
                                    auditLog.add(
                                        AuditLogEntry(
                                            dateStr = dStr,
                                            dayOfWeek = dayStr,
                                            reason = if (isPast) "Not posted (Attended)" else "Future class",
                                            deltaClasses = attendOccs.sumOf { it.weight },
                                            isBunk = false,
                                            occurrences = attendOccs,
                                            isPosted = false,
                                            isNotPostedRow = isPast
                                        )
                                    )
                                }
                            }
                        }
                    }

                    if (curr == safeEndDate) {
                        targetRemaining = runningAddedTotal
                        targetSimulatedAttended = runningSimulatedAttended
                    }

                    for (idx in rawMilestones.indices) {
                        if (curr == rawMilestones[idx].second) {
                            val mAtt = runningSimulatedAttended
                            val mTot = total + runningAddedTotal
                            val mPct = if (mTot > 0) mAtt.toFloat() / mTot * 100f else 0f
                            milestoneSnapshots[idx] = ExamMilestoneProjection(
                                label = rawMilestones[idx].first,
                                projectedAttended = mAtt,
                                projectedTotal = mTot,
                                projectedPct = mPct
                            )
                        }
                    }

                    curr = curr.plusDays(1)
                }

                val resolvedMilestones = rawMilestones.mapIndexed { idx, (label, _) ->
                    milestoneSnapshots[idx] ?: ExamMilestoneProjection(
                        label = label,
                        projectedAttended = attended,
                        projectedTotal = total,
                        projectedPct = currentPct
                    )
                }

                val projectedAttended = targetSimulatedAttended
                val projectedTotal = total + targetRemaining
                val projectedPct = if (projectedTotal > 0) projectedAttended.toFloat() / projectedTotal * 100f else 0f

                val rawSafe = floor(projectedAttended - targetFraction * projectedTotal).toInt()
                val remainingUnselected = (targetRemaining - futureBunks).coerceAtLeast(0)
                val additionalSafeBunks = rawSafe.coerceIn(0, remainingUnselected)

                val requiredToAttend = if (targetFraction < 1.0 && projectedPct < targetThresholdPct && projectedTotal > 0) {
                    ceil((targetFraction * projectedTotal - projectedAttended) / (1.0 - targetFraction)).toInt().coerceAtLeast(1)
                } else {
                    0
                }

                val model = CourseTypeBunkUiModel(
                    displayType = displayType,
                    slotSummary = slotSummary,
                    currentAttended = attended,
                    currentTotal = total,
                    currentPct = currentPct,
                    remainingClasses = targetRemaining,
                    plannedBunks = plannedBunks,
                    selectedOccurrences = selectedOccurrences,
                    projectedAttended = projectedAttended,
                    projectedTotal = projectedTotal,
                    projectedPct = projectedPct,
                    pendingExamProjections = resolvedMilestones,
                    additionalSafeBunks = additionalSafeBunks,
                    requiredToAttend = requiredToAttend,
                    auditStartDateStr = auditStartStr,
                    auditStartAttended = attended,
                    auditStartTotal = total,
                    auditLog = auditLog,
                    noData = noData
                )

                if (isLab) labModel = model else theoryModel = model
            }

            if (theoryModel == null && labModel == null) return@mapNotNull null
            CourseBunkUiModel(code, courseName, theoryModel, labModel)
        }.sortedBy { it.courseCode }
    }

    val activeDetailsCourse = remember(viewingCourseCode, groupedCourses) {
        viewingCourseCode?.let { code -> groupedCourses.firstOrNull { it.courseCode == code } }
    }
    val activeDetailsComponent = remember(activeDetailsCourse, viewingDisplayType) {
        if (activeDetailsCourse == null) null
        else if (viewingDisplayType == "Lab") activeDetailsCourse.lab else activeDetailsCourse.theory
    }

    // --- FULL-SCREEN SUB-VIEW: VIEW CALCULATION (Whole Semester + All Exam Projections) ---
    if (activeDetailsCourse != null && activeDetailsComponent != null) {
        BackHandler {
            viewingCourseCode = null
            viewingDisplayType = null
        }

        val isProjectedDanger = activeDetailsComponent.projectedPct < targetThresholdPct && activeDetailsComponent.projectedTotal > 0
        val progressFraction = (activeDetailsComponent.projectedPct / 100f).coerceIn(0f, 1f)
        val thresholdMarkerFraction = (targetThresholdPct / 100f).coerceIn(0.05f, 0.95f)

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
                IconButton(onClick = {
                    viewingCourseCode = null
                    viewingDisplayType = null
                }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    val headerCourseTitle = activeDetailsCourse.courseName?.takeIf { it.isNotBlank() } ?: activeDetailsCourse.courseCode
                    Text(
                        text = buildAnnotatedString {
                            if (activeDetailsComponent.slotSummary.isNotBlank()) {
                                withStyle(
                                    style = SpanStyle(
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Black
                                    )
                                ) {
                                    append(activeDetailsComponent.slotSummary)
                                }
                                append(" - ")
                            }
                            append(headerCourseTitle)
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${activeDetailsCourse.courseCode} · ${activeDetailsComponent.displayType}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = premiumBorderColor())

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pullRefresh(pullRefreshState)
            ) {
                val visibleLog = if (showPostedClassesInDetails) {
                    activeDetailsComponent.auditLog
                } else {
                    activeDetailsComponent.auditLog.filter { !it.isPosted }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(key = "details_how_it_works") {
                        HowThisWorksAccordion(
                            expanded = detailsHowItWorksExpanded,
                            onToggle = { detailsHowItWorksExpanded = !detailsHowItWorksExpanded },
                            description = "We start from your posted attendance (${activeDetailsComponent.auditStartAttended} / ${activeDetailsComponent.auditStartTotal}) and simulate every class across the semester. Toggle - Bunk or + Add on future classes to preview your projected percentages across all exams and your ${targetThresholdPct}% margin in real time."
                        )
                    }

                    // Hero Projection Card: Current Standings + All Exam Projections + Attendance Margin Bar
                    item(key = "details_hero_card") {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = premiumSurfaceColor()),
                            border = BorderStroke(1.dp, premiumBorderColor())
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                // Current Standings Banner Row
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                        .border(1.dp, premiumBorderColor(), RoundedCornerShape(12.dp))
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Current Standings",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "${activeDetailsComponent.currentAttended} / ${activeDetailsComponent.currentTotal}",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${activeDetailsComponent.currentPct.roundToInt()}%",
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                // All Exam Projections (CAT-1, CAT-2, FAT, + Custom if set)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    activeDetailsComponent.pendingExamProjections.forEach { milestone ->
                                        val isMilestoneDanger = milestone.projectedPct < targetThresholdPct && milestone.projectedTotal > 0
                                        val milestoneColor = when {
                                            activeDetailsComponent.noData && milestone.projectedTotal == 0 -> VtopYellow
                                            isMilestoneDanger -> MaterialTheme.colorScheme.error
                                            else -> VtopGreen
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = milestone.label,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Text(
                                                    text = "${milestone.projectedAttended} / ${milestone.projectedTotal}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = "${milestone.projectedPct.roundToInt()}%",
                                                    fontSize = 18.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = milestoneColor
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = premiumBorderColor())

                                // Visual Threshold Progress Bar (No BoxWithConstraints)
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Attendance Margin",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${targetThresholdPct}% Min.",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(14.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(8.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                                        ) {
                                            if (progressFraction > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth(progressFraction)
                                                        .fillMaxHeight()
                                                        .clip(CircleShape)
                                                        .background(
                                                            if (isProjectedDanger) MaterialTheme.colorScheme.error
                                                            else VtopGreen
                                                        )
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Spacer(modifier = Modifier.weight(thresholdMarkerFraction))
                                            Box(
                                                modifier = Modifier
                                                    .width(2.dp)
                                                    .height(14.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.onSurface)
                                            )
                                            Spacer(modifier = Modifier.weight((1f - thresholdMarkerFraction).coerceAtLeast(0.01f)))
                                        }
                                    }
                                }

                                val statusSummary = when {
                                    activeDetailsComponent.projectedTotal == 0 -> "No scheduled classes before target date"
                                    isProjectedDanger -> {
                                        val count = activeDetailsComponent.requiredToAttend
                                        "Below ${targetThresholdPct}% · Must attend $count more class${if (count == 1) "" else "es"}"
                                    }
                                    activeDetailsComponent.additionalSafeBunks > 0 -> {
                                        val count = activeDetailsComponent.additionalSafeBunks
                                        "Free to bunk $count more class${if (count == 1) "" else "es"}"
                                    }
                                    else -> "On the ${targetThresholdPct}% boundary"
                                }
                                Text(
                                    text = statusSummary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isProjectedDanger) MaterialTheme.colorScheme.error else VtopGreen
                                )
                            }
                        }
                    }

                    item(key = "details_breakdown_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Class Breakdown",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = if (showPostedClassesInDetails) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        premiumSurfaceColor()
                                    },
                                    contentColor = if (showPostedClassesInDetails) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    border = BorderStroke(1.dp, premiumBorderColor()),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable { showPostedClassesInDetails = !showPostedClassesInDetails }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (showPostedClassesInDetails) "Hide Posted" else "View Posted",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }

                            if (showPostedClassesInDetails) {
                                Text(
                                    text = "Tap a posted class pill to override its attendance status.",
                                    fontSize = 11.sp,
                                    fontStyle = FontStyle.Italic,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (visibleLog.isEmpty()) {
                        item(key = "details_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 32.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "No classes found for this semester.",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = visibleLog,
                            key = { idx, entry -> "${entry.dateStr}_${entry.reason}_${entry.isPosted}_$idx" }
                        )
                        { _, entry ->
                            val isInteractive = entry.occurrences.isNotEmpty()
                            val impactStr = if (entry.isBunk) "0" else "+${entry.deltaClasses}"
                            val isOD = entry.reason == "On Duty"
                            val isNotPosted = entry.isNotPostedRow

                            val cardBg = when {
                                isNotPosted -> VtopYellow.copy(alpha = 0.14f)
                                isOD -> VtopPrimaryBlue.copy(alpha = 0.14f)
                                entry.isBunk -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                                else -> premiumSurfaceColor()
                            }
                            val cardBorder = when {
                                isNotPosted -> VtopYellow.copy(alpha = 0.35f)
                                isOD -> VtopPrimaryBlue.copy(alpha = 0.35f)
                                entry.isBunk -> MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                                else -> premiumBorderColor()
                            }
                            val statusAccent = when {
                                isNotPosted -> VtopYellow
                                isOD -> VtopPrimaryBlue
                                entry.isBunk -> MaterialTheme.colorScheme.error
                                else -> VtopGreen
                            }
                            val subtitleText = when {
                                isOD -> "Approved OD credit"
                                isNotPosted && entry.isBunk -> "Not posted · Simulated absence"
                                isNotPosted -> "Not posted · Counted as attended"
                                entry.isPosted && entry.isBunk -> "Recorded absence"
                                entry.isPosted -> "Recorded attendance"
                                entry.isBunk -> "Simulated absence"
                                else -> "Counted as attended"
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = cardBg),
                                border = BorderStroke(1.dp, cardBorder)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    // Date & Day (No background box)
                                    Column(
                                        modifier = Modifier.width(46.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Text(
                                            text = entry.dateStr,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isNotPosted || isOD) statusAccent else MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = entry.dayOfWeek,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (entry.isBunk) Icons.Default.Close else Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = statusAccent,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = entry.reason,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            text = subtitleText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    if (isInteractive) {
                                        val isAttending = !entry.isBunk
                                        val pillBg = when {
                                            entry.isPosted -> statusAccent.copy(alpha = 0.2f)
                                            isNotPosted -> VtopYellow.copy(alpha = 0.2f)
                                            isAttending -> MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        }
                                        val pillFg = when {
                                            entry.isPosted -> statusAccent
                                            isNotPosted -> VtopYellow
                                            isAttending -> MaterialTheme.colorScheme.error
                                            else -> MaterialTheme.colorScheme.primary
                                        }

                                        Surface(
                                            color = pillBg,
                                            contentColor = pillFg,
                                            shape = CircleShape,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable {
                                                    val newAttendState = entry.isBunk
                                                    entry.occurrences.forEach { occ ->
                                                        if (entry.isPosted) {
                                                            postedOverrides = postedOverrides + (occ.key to newAttendState)
                                                        } else {
                                                            val wantsToBunk = !newAttendState
                                                            val needsOverride = occ.isDefaultBunk != wantsToBunk
                                                            attendanceOverrides = if (needsOverride) {
                                                                attendanceOverrides + occ.key
                                                            } else {
                                                                attendanceOverrides - occ.key
                                                            }
                                                        }
                                                    }
                                                }
                                        ) {
                                            Text(
                                                text = if (entry.isPosted) impactStr else if (isAttending) "- Bunk" else "+ Add",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = "-",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item { Spacer(Modifier.height(24.dp)) }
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
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = {
                    focusManager.clearFocus()
                })
            }
    ) {
        // Top App Bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(40.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = "Bunk Simulator",
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 26.sp,
                fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pullRefresh(pullRefreshState)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Collapsible 'How this works' Card (Default Collapsed)
                item(key = "main_how_it_works") {
                    HowThisWorksAccordion(
                        expanded = mainHowItWorksExpanded,
                        onToggle = { mainHowItWorksExpanded = !mainHowItWorksExpanded },
                        description = "Select days to skip or adjust individual courses to preview how bunking affects your ${targetThresholdPct}% attendance requirement across upcoming exams."
                    )
                }

                // 2. Top Exam Banner
                item(key = "exam_target_banner") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        ),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                if (nearestExam != null) {
                                    Text(
                                        text = "${nearestExam.name} starts on ${nearestExam.startDate.format(SHORT_DATE_FMT)}.",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "Attendance calculated until ${calculationEndDate.format(SHORT_DATE_FMT)}.",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Tap the calendar icon to set a custom target date.",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (customTargetDate != null) {
                                    IconButton(
                                        onClick = {
                                            customTargetDate = null
                                            prefs.edit().remove("BUNK_CUSTOM_DATE").apply()
                                        },
                                        modifier = Modifier
                                            .size(34.dp)
                                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Reset date",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = { showTargetDatePicker = true },
                                    modifier = Modifier
                                        .size(36.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                            CircleShape
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DateRange,
                                        contentDescription = "Pick target date",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Boxless Custom Attendance Target Row (Tap outside confirms value)
                item(key = "custom_attendance_target") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Custom Attendance target",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        Column(horizontalAlignment = Alignment.End) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                BasicTextField(
                                    value = targetAttendanceInput,
                                    onValueChange = { raw ->
                                        targetAttendanceInput = raw.filter { it.isDigit() }.take(3)
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.primary,
                                        textAlign = TextAlign.End
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Number,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            commitTargetAttendanceInput()
                                            focusManager.clearFocus()
                                        }
                                    ),
                                    modifier = Modifier
                                        .widthIn(min = 32.dp, max = 48.dp)
                                        .onFocusChanged { state ->
                                            if (isTargetFieldFocused && !state.isFocused) {
                                                commitTargetAttendanceInput()
                                            }
                                            isTargetFieldFocused = state.isFocused
                                        }
                                )
                                Spacer(Modifier.width(2.dp))
                                Text(
                                    text = "%",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .width(46.dp)
                                    .height(1.5.dp)
                                    .background(
                                        if (isTargetFieldFocused) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.outlineVariant
                                    )
                            )
                        }
                    }
                }

                // 4. Calendar Notices & Quick Bunk Section
                item(key = "quick_bunk_section") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (calCtx.isResolvedFromCalendar) {
                            if (today.isBefore(calCtx.startDate)) {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Info, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "Classes begin on ${calCtx.startDate.format(DateTimeFormatter.ofPattern("dd MMM yyyy"))}.",
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            } else if (today.isAfter(calCtx.trueEndDate)) {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                                    ),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = "${calCtx.semesterName} is completely finished.",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Text(
                            text = "Quick Bunk",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        val quickDates = listOf(
                            "Today" to today,
                            "Tomorrow" to today.plusDays(1),
                            today.plusDays(2).dayOfWeek.name.lowercase(Locale.ENGLISH).replaceFirstChar { it.uppercase() } to today.plusDays(2)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            quickDates.forEach { (label, date) ->
                                val isSelected = selectedDates.contains(date)

                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (isSelected) {
                                            selectedDates = selectedDates - date
                                            attendanceOverrides = attendanceOverrides.filterNot { key ->
                                                key.startsWith("$date|")
                                            }.toSet()
                                        } else {
                                            selectedDates = selectedDates + date
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        containerColor = premiumSurfaceColor(),
                                        labelColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSelected,
                                        borderColor = premiumBorderColor()
                                    ),
                                    shape = CircleShape
                                )
                            }

                            FilterChip(
                                selected = false,
                                onClick = { showBunkDatePicker = true },
                                label = {
                                    Text(
                                        text = "+ Pick Date",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.DateRange,
                                        contentDescription = "Calendar",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    containerColor = premiumSurfaceColor()
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = false,
                                    borderColor = premiumBorderColor()
                                ),
                                shape = CircleShape
                            )
                        }

                        if (selectedDates.isNotEmpty() || postedOverrides.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                selectedDates.sorted().forEach { date ->
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                                            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), CircleShape)
                                            .clickable {
                                                selectedDates = selectedDates - date
                                                attendanceOverrides = attendanceOverrides.filterNot { key ->
                                                    key.startsWith("$date|")
                                                }.toSet()
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = date.format(DAY_MONTH_FMT),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove",
                                            modifier = Modifier.size(14.dp),
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }

                                if (postedOverrides.isNotEmpty()) {
                                    val count = postedOverrides.size
                                    Row(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(VtopYellow.copy(alpha = 0.16f))
                                            .border(1.dp, VtopYellow.copy(alpha = 0.35f), CircleShape)
                                            .clickable { postedOverrides = emptyMap() }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$count posted override${if (count == 1) "" else "s"}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = VtopYellow
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Clear posted overrides",
                                            modifier = Modifier.size(14.dp),
                                            tint = VtopYellow
                                        )
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        selectedDates = emptySet()
                                        attendanceOverrides = emptySet()
                                        postedOverrides = emptyMap()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = "Clear all",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }

                // 5. Per-Course Cards
                itemsIndexed(
                    items = groupedCourses,
                    key = { idx, course -> "${course.courseCode}_$idx" }
                ) { _, course ->
                    CourseBunkCard(
                        course = course,
                        targetThresholdPct = targetThresholdPct,
                        attendanceOverrides = attendanceOverrides,
                        postedOverrides = postedOverrides,
                        onAttendanceOverrideChange = { occurrence, wantsToAttend ->
                            val wantsToBunk = !wantsToAttend
                            val needsOverride = occurrence.isDefaultBunk != wantsToBunk

                            attendanceOverrides = if (needsOverride) {
                                attendanceOverrides + occurrence.key
                            } else {
                                attendanceOverrides - occurrence.key
                            }
                        },
                        onPostedOverrideChange = { occurrence, newAttendState ->
                            postedOverrides = postedOverrides + (occurrence.key to newAttendState)
                        },
                        onViewCalculation = { displayType ->
                            showPostedClassesInDetails = false
                            detailsHowItWorksExpanded = false
                            viewingCourseCode = course.courseCode
                            viewingDisplayType = displayType
                        }
                    )
                }

                item { Spacer(Modifier.height(100.dp)) }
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

    if (showBunkDatePicker) {
        MultiSelectDatePickerDialog(
            initialSelectedDates = selectedDates,
            onDismissRequest = { showBunkDatePicker = false },
            onDatesSelected = { newDates ->
                val validDateStrings = newDates.map { it.toString() }.toSet()
                attendanceOverrides = attendanceOverrides.filter { key ->
                    key.substringBefore("|") in validDateStrings
                }.toSet()
                selectedDates = newDates
                showBunkDatePicker = false
            }
        )
    }

    if (showTargetDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = customTargetDate?.atStartOfDay(ZoneId.of("UTC"))?.toInstant()?.toEpochMilli()
                ?: today.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        )

        DatePickerDialog(
            onDismissRequest = { showTargetDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        val newDate = Instant.ofEpochMilli(millis).atZone(ZoneId.of("UTC")).toLocalDate()
                        customTargetDate = newDate
                        prefs.edit()
                            .putLong("BUNK_CUSTOM_DATE", millis)
                            .apply()
                    }
                    showTargetDatePicker = false
                }) {
                    Text("OK", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTargetDatePicker = false }) {
                    Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }
}

// --- Course Card Composable ---

@Composable
fun CourseBunkCard(
    course: CourseBunkUiModel,
    targetThresholdPct: Int,
    attendanceOverrides: Set<String>,
    postedOverrides: Map<String, Boolean>,
    onAttendanceOverrideChange: (BunkOccurrence, Boolean) -> Unit,
    onPostedOverrideChange: (BunkOccurrence, Boolean) -> Unit,
    onViewCalculation: (String) -> Unit
) {
    var selectedTab by rememberSaveable { mutableStateOf(if (course.theory != null) "Theory" else "Lab") }

    val activeComponent = if (selectedTab == "Theory") course.theory else course.lab
    if (activeComponent == null) return

    val isDanger = activeComponent.projectedPct < targetThresholdPct && activeComponent.projectedTotal > 0

    val targetMetricColor = when {
        activeComponent.noData && activeComponent.projectedTotal == 0 -> VtopYellow
        isDanger -> MaterialTheme.colorScheme.error
        else -> VtopGreen
    }

    val cardContainerColor = if (isDanger) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
    } else {
        premiumSurfaceColor()
    }

    val cardBorderStroke = if (isDanger) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, premiumBorderColor())
    }

    var bunksExpanded by rememberSaveable { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardContainerColor),
        border = cardBorderStroke
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header: slot - courseTitle (with slot highlighted in app primary color) + courseCode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val titleText = course.courseName?.takeIf { it.isNotBlank() } ?: course.courseCode
                    Text(
                        text = buildAnnotatedString {
                            if (activeComponent.slotSummary.isNotBlank()) {
                                withStyle(
                                    style = SpanStyle(
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.Black
                                    )
                                ) {
                                    append(activeComponent.slotSummary)
                                }
                                append(" - ")
                            }
                            append(titleText)
                        },
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = course.courseCode,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (activeComponent.noData) {
                    Box(
                        modifier = Modifier
                            .background(VtopYellow.copy(alpha = 0.16f), CircleShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "No data",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = VtopYellow
                        )
                    }
                }
            }

            // Full-width Pill Segmented Toggle (Theory | Lab)
            if (course.theory != null && course.lab != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("Theory", "Lab").forEach { tab ->
                        val isTabSelected = selectedTab == tab
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(CircleShape)
                                .background(
                                    if (isTabSelected) MaterialTheme.colorScheme.primary else Color.Transparent
                                )
                                .clickable { selectedTab = tab }
                                .padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = tab,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isTabSelected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
            }

            if (activeComponent.noData) {
                Text(
                    text = "Attendance history unavailable — projecting from 0/0.",
                    color = VtopYellow,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            // Vertical Metrics List: Current + Pending Exams ordered nearest -> farthest (CAT-1, CAT-2, FAT, + Custom)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Current",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "${activeComponent.currentAttended} / ${activeComponent.currentTotal}",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${activeComponent.currentPct.roundToInt()}%",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                activeComponent.pendingExamProjections.forEach { milestone ->
                    val isMilestoneDanger = milestone.projectedPct < targetThresholdPct && milestone.projectedTotal > 0
                    val milestoneColor = when {
                        activeComponent.noData && milestone.projectedTotal == 0 -> VtopYellow
                        isMilestoneDanger -> MaterialTheme.colorScheme.error
                        else -> VtopGreen
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = milestone.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "${milestone.projectedAttended} / ${milestone.projectedTotal}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${milestone.projectedPct.roundToInt()}%",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = milestoneColor
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = premiumBorderColor())

            // Vertically stacked footer: Bunking x classes -> Margin status -> View Calculation
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val statusMessage = if (isDanger) {
                    val count = activeComponent.requiredToAttend
                    "Must attend next $count class${if (count == 1) "" else "es"}"
                } else {
                    val count = activeComponent.additionalSafeBunks
                    if (activeComponent.selectedOccurrences.isNotEmpty()) {
                        "Free to bunk $count more class${if (count == 1) "" else "es"}"
                    } else {
                        "Free to bunk $count class${if (count == 1) "" else "es"}"
                    }
                }

                if (activeComponent.selectedOccurrences.isNotEmpty()) {
                    val classStr = if (activeComponent.plannedBunks == 1) "class" else "classes"

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { bunksExpanded = !bunksExpanded }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(style = SpanStyle(color = MaterialTheme.colorScheme.primary)) {
                                    append("Bunking ${activeComponent.plannedBunks}")
                                }
                                append(" $classStr")
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = if (bunksExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (bunksExpanded) {
                        activeComponent.selectedOccurrences.forEach { occurrence ->
                            val isBunking = if (occurrence.isPosted) {
                                !(postedOverrides[occurrence.key] ?: true)
                            } else {
                                val hasOverride = occurrence.key in attendanceOverrides
                                if (occurrence.isDefaultBunk) !hasOverride else hasOverride
                            }
                            val isAttending = !isBunking
                            val isUnpostedOcc = !occurrence.isPosted && !occurrence.isDefaultBunk

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    val dFormatter = DateTimeFormatter.ofPattern("dd MMM · EEEE", Locale.ENGLISH)
                                    Text(
                                        text = occurrence.date.format(dFormatter),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isUnpostedOcc) VtopYellow else MaterialTheme.colorScheme.onSurface
                                    )
                                    val slotStr = if (occurrence.weight == 1) {
                                        occurrence.slot
                                    } else {
                                        "${occurrence.slot} · ${occurrence.weight} classes"
                                    }
                                    val statusTag = when {
                                        occurrence.isPosted -> " (Posted override)"
                                        isUnpostedOcc -> " (Not posted)"
                                        else -> ""
                                    }
                                    Text(
                                        text = "$slotStr$statusTag",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = if (isUnpostedOcc) VtopYellow else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Surface(
                                    color = if (isAttending) {
                                        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    },
                                    contentColor = if (isAttending) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable {
                                            if (occurrence.isPosted) {
                                                onPostedOverrideChange(occurrence, isBunking)
                                            } else {
                                                onAttendanceOverrideChange(occurrence, isBunking)
                                            }
                                        }
                                ) {
                                    Text(
                                        text = if (isAttending) "Bunk" else "Attend",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    text = statusMessage,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = targetMetricColor
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "View Calculation",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onViewCalculation(activeComponent.displayType) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}