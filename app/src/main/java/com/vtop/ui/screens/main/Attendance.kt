package com.vtop.ui.screens.main

import android.annotation.SuppressLint
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vtop.core.SessionManager
import com.vtop.logic.AttendanceSyncEngine
import com.vtop.logic.AttendanceSyncMode
import com.vtop.models.AcademicCalendarEvent
import com.vtop.models.AttendanceModel
import com.vtop.models.TimetableModel
import com.vtop.ui.components.InlineSemesterPicker
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

@Composable
fun premiumSurfaceColor(): Color = MaterialTheme.colorScheme.surface

@Composable
fun premiumBorderColor(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color.Transparent
    } else {
        Color.Black.copy(alpha = 0.08f)
    }

@Composable
fun AttendanceCard(item: AttendanceModel, showBunkChip: Boolean = true, onClick: () -> Unit) {
    val attended = item.attendedClasses?.toIntOrNull() ?: 0
    val total = item.totalClasses?.toIntOrNull() ?: 0
    val percentage = item.attendancePercentage?.toFloatOrNull()?.toInt() ?: 0
    val progress = (percentage / 100f).coerceIn(0f, 1f)

    val statusColor = when {
        percentage < 75 -> MaterialTheme.colorScheme.error
        percentage < 80 -> Color(0xFFF59E0B)
        else -> Color(0xFF4CAF50)
    }

    val historySize = item.history?.size ?: 0
    val sessionWeight = if (historySize > 0 && total > 0) max(1, (total.toFloat() / historySize).roundToInt()) else 1
    val bunkState = remember(attended, total, sessionWeight) { calculateBunkBudget(attended, total, sessionWeight) }

    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = premiumSurfaceColor()),
        border = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) null else BorderStroke(1.dp, premiumBorderColor()),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    if (!item.courseCode.isNullOrBlank()) {
                        Text(
                            text = item.courseCode,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    Text(
                        text = item.courseName ?: "Unknown Course",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        lineHeight = 20.sp
                    )

                    if (showBunkChip) {
                        Spacer(modifier = Modifier.height(10.dp))
                        BunkPredictorChip(bunkState)
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$percentage%",
                        color = statusColor,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$attended/$total",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "View details",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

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
                                        statusColor.copy(alpha = 0.4f),
                                        statusColor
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

// Ignores VTOP's raw lab hours and counts physical history rows
fun getRealAttendanceCounts(item: AttendanceModel): Pair<Int, Int> {
    val history = item.history
    if (!history.isNullOrEmpty()) {
        val total = history.size
        val attended = history.count { h ->
            val status = h.status?.uppercase(Locale.getDefault()) ?: ""
            status.contains("PRESENT") || status.contains("DUTY") || status.contains("ON DUTY")
        }
        return Pair(attended, total)
    }
    // Fallback ONLY if the history array failed to load entirely
    val rawAttended = item.attendedClasses?.toIntOrNull() ?: 0
    val rawTotal = item.totalClasses?.toIntOrNull() ?: 0
    return Pair(rawAttended, rawTotal)
}

sealed class BunkState {
    data class Safe(val canMiss: Int) : BunkState()
    data class AtRisk(val mustAttend: Int) : BunkState()
    object NoData : BunkState()
}

fun calculateBunkBudget(attended: Int, total: Int, weight: Int = 1, target: Float = 0.75f): BunkState {
    if (total == 0) return BunkState.NoData
    val currentPct = attended.toFloat() / total

    return if (currentPct >= target) {
        var canMissSessions = 0
        while ((attended.toFloat() / (total + (canMissSessions + 1) * weight)) >= target) {
            canMissSessions++
        }
        BunkState.Safe(canMissSessions)
    } else {
        var mustAttendSessions = 0
        while (((attended + mustAttendSessions * weight).toFloat() / (total + mustAttendSessions * weight)) < target) {
            mustAttendSessions++
        }
        BunkState.AtRisk(mustAttendSessions)
    }
}

private data class AttendanceHistoryDisplayRow(
    val dateLabel: String,
    val timeSlotLabel: String,
    val status: String,
    val isNotPosted: Boolean,
    val sortDate: LocalDate?
)

@SuppressLint("NewApi")
private fun parseAttendanceRowDate(rawDate: String?): LocalDate? {
    if (rawDate.isNullOrBlank()) return null
    val clean = rawDate.substringAfter(",").trim()
    val currentYear = LocalDate.now().year

    Regex("""(\d{1,2})-(\d{1,2})""").matchEntire(clean)?.let {
        val day = it.groupValues[1].toIntOrNull() ?: return null
        val month = it.groupValues[2].toIntOrNull() ?: return null
        return runCatching { LocalDate.of(currentYear, month, day) }.getOrNull()
    }

    val formatters = listOf(
        DateTimeFormatter.ofPattern("dd-MM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MM-yy", Locale.ENGLISH),
        DateTimeFormatter.ofPattern("dd-MMM-yyyy", Locale.ENGLISH),
        DateTimeFormatter.ISO_LOCAL_DATE
    )
    for (fmt in formatters) {
        runCatching { LocalDate.parse(clean, fmt) }.getOrNull()?.let { return it }
    }
    return null
}

@SuppressLint("NewApi")
private fun parseCalendarEventDate(rawDate: String): LocalDate? {
    val parts = rawDate.trim().uppercase(Locale.ENGLISH).split("-")
    if (parts.size != 3) return null
    val day = parts[0].toIntOrNull() ?: return null
    val year = parts[2].toIntOrNull() ?: return null
    val month = when (parts[1]) {
        "JANUARY", "JAN" -> 1
        "FEBRUARY", "FEB" -> 2
        "MARCH", "MAR" -> 3
        "APRIL", "APR" -> 4
        "MAY" -> 5
        "JUNE", "JUN" -> 6
        "JULY", "JUL" -> 7
        "AUGUST", "AUG" -> 8
        "SEPTEMBER", "SEP" -> 9
        "OCTOBER", "OCT" -> 10
        "NOVEMBER", "NOV" -> 11
        "DECEMBER", "DEC" -> 12
        else -> return null
    }
    return runCatching { LocalDate.of(year, month, day) }.getOrNull()
}

private fun isCourseLabType(type: String?): Boolean =
    com.vtop.core.AllRepo.isLabType(type)

private fun normalizeCode(code: String?): String =
    com.vtop.core.AllRepo.normalizeCode(code)

@SuppressLint("NewApi")
private fun resolveEffectiveDayOfWeek(date: LocalDate, eventsOnDate: List<AcademicCalendarEvent>): DayOfWeek? {
    if (date.dayOfWeek == DayOfWeek.SUNDAY) return null

    var isBlocked = false
    var overrideDay: DayOfWeek? = null

    for (ev in eventsOnDate) {
        val text = ev.particulars.uppercase(Locale.ENGLISH)
        when {
            text.contains("MONDAY TIMETABLE") || text.contains("MON DAY ORDER") -> overrideDay = DayOfWeek.MONDAY
            text.contains("TUESDAY TIMETABLE") || text.contains("TUE DAY ORDER") -> overrideDay = DayOfWeek.TUESDAY
            text.contains("WEDNESDAY TIMETABLE") || text.contains("WED DAY ORDER") -> overrideDay = DayOfWeek.WEDNESDAY
            text.contains("THURSDAY TIMETABLE") || text.contains("THU DAY ORDER") -> overrideDay = DayOfWeek.THURSDAY
            text.contains("FRIDAY TIMETABLE") || text.contains("FRI DAY ORDER") -> overrideDay = DayOfWeek.FRIDAY
            text.contains("SATURDAY TIMETABLE") || text.contains("SAT DAY ORDER") -> overrideDay = DayOfWeek.SATURDAY
            text.contains("HOLIDAY") ||
                    text.contains("NO INSTRUCTIONAL") ||
                    text.contains("NON INSTRUCTIONAL") ||
                    text.contains("CAT -") ||
                    text.contains("CAT-") ||
                    text.contains("FINAL ASSESSMENT") ||
                    text.contains("EXAM DAY") -> isBlocked = true
        }
    }

    if (isBlocked) return null
    return overrideDay ?: date.dayOfWeek
}

@SuppressLint("NewApi")
private fun buildAttendanceHistoryWithUnposted(
    course: AttendanceModel,
    timetable: TimetableModel?,
    calendarEvents: List<AcademicCalendarEvent>,
    includeUnposted: Boolean
): List<AttendanceHistoryDisplayRow> {
    val rawHistory = course.history.orEmpty()
    val postedRows = rawHistory.map { h ->
        AttendanceHistoryDisplayRow(
            dateLabel = h.date ?: "--",
            timeSlotLabel = "${h.time ?: "--"} / ${h.slot ?: "--"}",
            status = h.status ?: "--",
            isNotPosted = false,
            sortDate = parseAttendanceRowDate(h.date)
        )
    }

    if (!includeUnposted || timetable == null || rawHistory.isEmpty()) {
        android.util.Log.d(
            "ATT_UNPOSTED",
            "Skip ${course.courseCode}: includeUnposted=$includeUnposted, timetableNull=${timetable == null}, historySize=${rawHistory.size}"
        )
        return postedRows
    }

    val parsedDates = postedRows.mapNotNull { it.sortDate }
    val earliestPostedDate = parsedDates.minOrNull() ?: return postedRows
    val today = LocalDate.now()
    if (earliestPostedDate.isAfter(today)) return postedRows

    val cleanCode = normalizeCode(course.courseCode)
    val targetIsLab = isCourseLabType(course.courseType)
    if (cleanCode.isEmpty()) return postedRows

    val allMatchingCourses = timetable.scheduleMap.values.flatten().filter { cls ->
        val clsCode = normalizeCode(cls.courseCode)
        clsCode.isNotEmpty() && (clsCode == cleanCode || clsCode.contains(cleanCode) || cleanCode.contains(clsCode))
    }
    val hasDistinctComponents = allMatchingCourses.map { isCourseLabType(it.courseType) }.distinct().size > 1

    val calendarByDate: Map<LocalDate, List<AcademicCalendarEvent>> = calendarEvents
        .mapNotNull { ev -> parseCalendarEventDate(ev.date)?.let { d -> Pair(d, ev) } }
        .groupBy({ (d, _) -> d }, { (_, ev) -> ev })

    val postedKeys = mutableSetOf<String>()
    val postedDatesOnly = mutableSetOf<LocalDate>()
    val knownTimeBySlot = mutableMapOf<String, String>()
    for (h in rawHistory) {
        val d = parseAttendanceRowDate(h.date) ?: continue
        postedDatesOnly.add(d)
        val slotPart = h.slot?.trim()?.uppercase(Locale.ENGLISH).orEmpty()
        val timePart = h.time?.trim().orEmpty()
        if (slotPart.isNotEmpty() && slotPart != "--") {
            postedKeys.add("$d|$slotPart")
            if (timePart.isNotEmpty() && timePart != "--") {
                knownTimeBySlot.putIfAbsent(slotPart, timePart)
            }
        }
    }

    val unpostedRows = mutableListOf<AttendanceHistoryDisplayRow>()
    var cursor = earliestPostedDate

    while (!cursor.isAfter(today)) {
        val eventsOnDate = calendarByDate[cursor].orEmpty()
        val effectiveDow = resolveEffectiveDayOfWeek(cursor, eventsOnDate)

        if (effectiveDow != null) {
            val dayPrefix = effectiveDow.name.take(3).uppercase(Locale.ENGLISH)
            val dayClasses = timetable.scheduleMap.entries
                .firstOrNull { it.key.trim().uppercase(Locale.ENGLISH).startsWith(dayPrefix) }
                ?.value
                ?: timetable.scheduleMap.entries
                    .firstOrNull { it.key.trim().uppercase(Locale.ENGLISH).contains(dayPrefix) }
                    ?.value
                    .orEmpty()

            val scheduledClasses = dayClasses.filter { cls ->
                val clsCode = normalizeCode(cls.courseCode)
                val codeMatch = clsCode.isNotEmpty() &&
                        (clsCode == cleanCode || clsCode.contains(cleanCode) || cleanCode.contains(clsCode))
                if (!codeMatch) return@filter false
                if (hasDistinctComponents) isCourseLabType(cls.courseType) == targetIsLab else true
            }

            for (cls in scheduledClasses) {
                val slotUpper = cls.slot.trim().uppercase(Locale.ENGLISH)
                val isPosted = if (slotUpper.isBlank() || slotUpper == "--") {
                    postedDatesOnly.contains(cursor)
                } else {
                    postedKeys.contains("$cursor|$slotUpper") ||
                            postedKeys.any { key ->
                                if (!key.startsWith("$cursor|")) return@any false
                                val postedSlot = key.substringAfter("|")
                                postedSlot == slotUpper || postedSlot.contains(slotUpper) || slotUpper.contains(postedSlot)
                            }
                }

                if (!isPosted) {
                    val dayShort = cursor.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                    val datePart = cursor.format(DateTimeFormatter.ofPattern("dd-MM", Locale.ENGLISH))
                    val timeRange = knownTimeBySlot[slotUpper]
                        ?: knownTimeBySlot.entries.firstOrNull { slotUpper.contains(it.key) || it.key.contains(slotUpper) }?.value
                        ?: "--"
                    val slotDisplay = cls.slot.ifBlank { "--" }

                    unpostedRows.add(
                        AttendanceHistoryDisplayRow(
                            dateLabel = "$dayShort, $datePart",
                            timeSlotLabel = "$timeRange / $slotDisplay",
                            status = "Not Posted",
                            isNotPosted = true,
                            sortDate = cursor
                        )
                    )
                }
            }
        }
        cursor = cursor.plusDays(1)
    }

    android.util.Log.d(
        "ATT_UNPOSTED",
        "${course.courseCode} (${course.courseType}): range=$earliestPostedDate..$today, ttKeys=${timetable.scheduleMap.keys}, matchedSlots=${allMatchingCourses.size}, unposted=${unpostedRows.size}"
    )

    if (unpostedRows.isEmpty()) return postedRows

    val combined = postedRows + unpostedRows
    val indexed = combined.mapIndexed { idx, row -> Pair(idx, row) }
    val sorted = indexed.sortedWith(
        compareByDescending<Pair<Int, AttendanceHistoryDisplayRow>> { (_, row) -> row.sortDate ?: LocalDate.MIN }
            .thenBy { (idx, _) -> idx }
    )
    return sorted.map { (_, row) -> row }
}

@Composable
private fun BunkPredictorChip(bunkState: BunkState) {
    val (statusText, isDangerous) = when (bunkState) {
        is BunkState.Safe -> {
            if (bunkState.canMiss == 0) {
                "Cannot skip anymore" to true
            } else {
                "Can bunk ${bunkState.canMiss} more" to false
            }
        }
        is BunkState.AtRisk -> "Must attend ${bunkState.mustAttend} more" to true
        BunkState.NoData -> "" to false
    }

    if (statusText.isEmpty()) return
    val chipStatusColor = if (isDangerous) MaterialTheme.colorScheme.error else Color(0xFF4CAF50)

    Row(
        modifier = Modifier
            .background(chipStatusColor.copy(alpha = 0.1f), CircleShape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isDangerous) Icons.Default.Warning else Icons.Default.CheckCircle,
            contentDescription = null,
            tint = chipStatusColor,
            modifier = Modifier.size(12.dp)
        )
        Spacer(Modifier.width(4.dp))
        Text(text = statusText, color = chipStatusColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("NewApi")
@Composable
fun Attendance(attendanceData: List<AttendanceModel>, onLaunchSimulator: () -> Unit = {}) {
    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Attendance_Screen")
    }

    var selectedCourse by remember { mutableStateOf<AttendanceModel?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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

    val isGlobalSem = activeSemId == globalSemId
    val displayedAttendance = remember(attendanceData, activeSemId, semCacheVersion) {
        if (isGlobalSem) attendanceData
        else Vault.getAttendanceForSem(context, activeSemId)
    }

    fun fetchAttendanceForSem(semId: String, forceRefresh: Boolean) {
        if (semId == globalSemId && !forceRefresh) return
        val cached = Vault.getAttendanceForSem(context, semId)
        if (!forceRefresh && cached.isNotEmpty()) {
            semCacheVersion++
            return
        }

        val client = SessionManager.getSyncClient()
        if (client == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }

        val rawReg = Vault.getRegNo(context)
        val authorizedId = if (rawReg.isNotBlank() && rawReg != "-") rawReg else (Vault.getCredentials(context)[0] ?: "")

        isLoadingSem = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                AttendanceSyncEngine.sync(
                    context = context,
                    client = client,
                    semId = semId,
                    authorizedId = authorizedId,
                    mode = if (forceRefresh) AttendanceSyncMode.FORCE_FULL else AttendanceSyncMode.OPTIMIZED,
                    logTag = "ATT_INLINE"
                )
                withContext(Dispatchers.Main) {
                    semCacheVersion++
                    isLoadingSem = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoadingSem = false
                    Toast.makeText(context, e.message ?: "Failed to load attendance", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    if (displayedAttendance.isEmpty()) {
        val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(screenHeight)
                .padding(top = 96.dp, bottom = 92.dp)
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
                    fetchAttendanceForSem(opt.id, forceRefresh = false)
                },
                onRefreshClick = { fetchAttendanceForSem(activeSemId, forceRefresh = true) },
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingSem) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    Text("No Attendance Data Found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        return
    }

    val atRiskCount = remember(displayedAttendance) {
        displayedAttendance.count { item ->
            val (attended, total) = getRealAttendanceCounts(item)
            total > 0 && ((attended.toFloat() / total) * 100f) < 75f
        }
    }

    val groupedCourses = remember(displayedAttendance) {
        val theory = mutableListOf<AttendanceModel>()
        val lab = mutableListOf<AttendanceModel>()
        val project = mutableListOf<AttendanceModel>()
        val other = mutableListOf<AttendanceModel>()

        displayedAttendance.forEach { course ->
            val type = course.courseType?.uppercase(Locale.getDefault()) ?: ""
            when {
                type.contains("TH") || type.contains("ETH") -> theory.add(course)
                type.contains("LO") || type.contains("ELA") || type.contains("LAB") -> lab.add(course)
                type.contains("PJT") || type.contains("EPJ") -> project.add(course)
                else -> other.add(course)
            }
        }

        val map = mutableMapOf<String, List<AttendanceModel>>()
        if (theory.isNotEmpty()) map["Theory"] = theory.sortedBy { it.courseCode }
        if (lab.isNotEmpty()) map["Lab"] = lab.sortedBy { it.courseCode }
        if (project.isNotEmpty()) map["Project"] = project.sortedBy { it.courseCode }
        if (other.isNotEmpty()) map["Other"] = other.sortedBy { it.courseCode }
        map
    }

    val categories = groupedCourses.keys.toList()
    var selectedTabIndex by remember(categories) { mutableIntStateOf(0) }

    val pagerState = rememberPagerState(pageCount = { categories.size })

    LaunchedEffect(pagerState.currentPage) {
        selectedTabIndex = pagerState.currentPage
    }

    var isBannerVisible by remember { mutableStateOf(true) }

    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (available.y < -10f) {
                    isBannerVisible = false
                } else if (available.y > 15f) {
                    isBannerVisible = true
                }
                return Offset.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(nestedScrollConnection)
            .padding(top = 96.dp)
    ) {
        InlineSemesterPicker(
            selectedSemId = activeSemId,
            selectedSemName = activeSemName,
            availableSemesters = availableSemesters,
            isLoading = isLoadingSem,
            onSemesterSelected = { opt ->
                activeSemId = opt.id
                activeSemName = opt.name
                fetchAttendanceForSem(opt.id, forceRefresh = false)
            },
            onRefreshClick = { fetchAttendanceForSem(activeSemId, forceRefresh = true) },
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp)
        )

        AnimatedVisibility(
            visible = isBannerVisible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.TopCenter
            ) {
                val isSafe = atRiskCount == 0
                val statusColor = if (isSafe) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 16.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = premiumSurfaceColor()),
                    border = BorderStroke(1.dp, premiumBorderColor())
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .width(4.dp)
                                .background(statusColor)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(
                                    text = when {
                                        isSafe -> "Looking good!"
                                        atRiskCount == 1 -> "1 Course at Risk"
                                        else -> "$atRiskCount Courses at Risk"
                                    },
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Black
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = when {
                                        isSafe && isGlobalSem -> "Bunk some classes"
                                        isSafe -> "All courses above 75%"
                                        isGlobalSem -> "Please attend classes."
                                        else -> "Below 75% threshold."
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 16.sp
                                )
                            }

                            if (isGlobalSem) {
                                Surface(
                                    color = Color.Transparent,
                                    shape = RoundedCornerShape(50),
                                    border = BorderStroke(1.dp, premiumBorderColor()),
                                    modifier = Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClick = { onLaunchSimulator() }
                                    )
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Bunk Simulator",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val safeTabIndex = selectedTabIndex.coerceIn(0, (categories.size - 1).coerceAtLeast(0))
        TabRow(
            selectedTabIndex = safeTabIndex,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            containerColor = Color.Transparent,
            divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) },
            indicator = { tabPositions ->
                if (safeTabIndex < tabPositions.size) {
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[safeTabIndex]),
                        color = MaterialTheme.colorScheme.primary,
                        height = 3.dp
                    )
                }
            }
        ) {
            categories.forEachIndexed { index, title ->
                val isSelected = safeTabIndex == index
                Tab(
                    selected = isSelected,
                    onClick = {
                        selectedTabIndex = index
                        coroutineScope.launch {
                            pagerState.animateScrollToPage(index)
                        }
                    },
                    text = {
                        Text(
                            text = title,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val currentCategory = categories.getOrNull(page) ?: categories.first()
            val coursesToDisplay = groupedCourses[currentCategory] ?: emptyList()

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = 120.dp
                )
            ) {
                items(
                    items = coursesToDisplay,
                    key = { "${it.courseCode}_${it.courseType}_${it.classId}" }
                ) { course ->
                    Box(modifier = Modifier.padding(bottom = 16.dp)) {
                        AttendanceCard(
                            item = course,
                            showBunkChip = isGlobalSem,
                            onClick = { selectedCourse = course }
                        )
                    }
                }
            }
        }
    }

    if (selectedCourse != null) {
        val bottomSheetBg = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF111111) else Color(0xFFFFFFFF)
        ModalBottomSheet(
            onDismissRequest = { selectedCourse = null },
            containerColor = bottomSheetBg,
            sheetState = sheetState
        ) {
            AttendanceBottomSheetContent(
                course = selectedCourse!!,
                isGlobalSem = isGlobalSem,
                onSimulateClick = { selectedCourse = null; onLaunchSimulator() },
                onBack = { selectedCourse = null }
            )
        }
    }
}

@Composable
fun AttendanceBottomSheetContent(
    course: AttendanceModel,
    isGlobalSem: Boolean = true,
    onSimulateClick: () -> Unit,
    onBack: () -> Unit
) {
    val cType = course.courseType ?: ""
    val categoryLabel = when {
        cType.contains("TH", ignoreCase = true) || cType.contains("ETH", ignoreCase = true) -> "Theory"
        cType.contains("LO", ignoreCase = true) || cType.contains("ELA", ignoreCase = true) -> "Lab"
        cType.contains("PJT", ignoreCase = true) || cType.contains("EPT", ignoreCase = true) -> "Project"
        else -> cType.ifEmpty { "Theory" }
    }

    val scrollState = rememberScrollState()
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = screenHeight * 0.85f)
            .verticalScroll(scrollState)
            .padding(horizontal = 24.dp, vertical = 16.dp)
            .padding(bottom = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.offset(x = (-12).dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
            }
            Text(
                text = "${course.courseCode} · $categoryLabel",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Text(
            text = course.courseName ?: "N/A",
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 18.sp,
            fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(vertical = 4.dp)
        )
        Spacer(Modifier.height(16.dp))

        AttendanceDetailCore(
            course = course,
            showPredictions = isGlobalSem,
            onSimulateClick = onSimulateClick
        )
    }
}

// --- SHARED CORE EXPORTED FOR TIMETABLE ---
@Composable
fun AttendanceDetailCore(
    course: AttendanceModel,
    showPredictions: Boolean = true,
    onSimulateClick: (() -> Unit)? = null
) {
    val attended = course.attendedClasses?.toIntOrNull() ?: 0
    val total = course.totalClasses?.toIntOrNull() ?: 0
    val percentage = course.attendancePercentage?.toFloatOrNull()?.toInt() ?: 0
    val isSafe = percentage >= 75

    val statusColor = if (isSafe) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error
    val bunkState = calculateBunkBudget(attended, total)

    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.size(100.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                progress = { if (total > 0) attended.toFloat() / total else 0f },
                modifier = Modifier.fillMaxSize(),
                color = statusColor,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                strokeWidth = 8.dp,
                strokeCap = StrokeCap.Round
            )
            Text(text = "$percentage%", color = statusColor, fontSize = 24.sp, fontWeight = FontWeight.Black)
        }

        Row(modifier = Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(attended.toString(), fontSize = 18.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                Text("Attended", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(total.toString(), fontSize = 18.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                Text("Total", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (showPredictions) {
            Spacer(Modifier.height(24.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(premiumSurfaceColor(), RoundedCornerShape(12.dp))
                    .border(1.dp, premiumBorderColor(), RoundedCornerShape(12.dp))
                    .padding(16.dp)
            ) {
                when (bunkState) {
                    is BunkState.Safe -> Column {
                        Text(
                            text = "You can safely skip the next ${bunkState.canMiss} classes and stay above 75%.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    is BunkState.AtRisk -> Column {
                        Text("Recovery Path", color = MaterialTheme.colorScheme.error, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "If you attend the next ${bunkState.mustAttend} consecutive classes, you will reach 75%.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    is BunkState.NoData -> Text("Not enough data to calculate predictions.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                }
            }
        }

        if (onSimulateClick != null) {
            Spacer(Modifier.height(24.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
            Spacer(Modifier.height(16.dp))

            var showHistory by remember { mutableStateOf(!showPredictions) }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showHistory = !showHistory }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Full History", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Icon(
                        imageVector = if (showHistory) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                        contentDescription = "Toggle History",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(showHistory) {
                    Column {
                        Spacer(Modifier.height(8.dp))
                        DetailedAttendanceHistoryView(course, includeUnposted = showPredictions)
                    }
                }
            }
        }
    }
}

// ── Filterable History View ──────────────────────────────────────────────
@Composable
fun DetailedAttendanceHistoryView(
    item: AttendanceModel,
    includeUnposted: Boolean = true
) {
    if (item.history == null) return

    val context = LocalContext.current
    val semId = remember(context) { Vault.getSelectedSemester(context)[0] ?: "" }
    val timetable = remember(context, semId) {
        (if (semId.isNotBlank()) Vault.getTimetableForSem(context, semId) else null)
            ?: Vault.getTimetable(context)
    }
    val calendarEvents = remember(context, semId) {
        if (semId.isNotBlank()) Vault.getAcademicCalendar(context, semId) else emptyList()
    }

    val mergedHistory by produceState<List<AttendanceHistoryDisplayRow>>(
        initialValue = emptyList(),
        item,
        timetable,
        calendarEvents,
        includeUnposted
    ) {
        value = withContext(Dispatchers.Default) {
            buildAttendanceHistoryWithUnposted(
                course = item,
                timetable = timetable,
                calendarEvents = calendarEvents,
                includeUnposted = includeUnposted
            )
        }
    }

    val unpostedCount = remember(mergedHistory) {
        mergedHistory.count { it.isNotPosted }
    }

    var selectedFilter by remember { mutableStateOf("ALL") }

    val filteredHistory = remember(mergedHistory, selectedFilter) {
        mergedHistory.filter { row ->
            val statusUpper = row.status.uppercase(Locale.getDefault())
            when (selectedFilter) {
                "PRESENT" -> !row.isNotPosted && statusUpper.contains("PRESENT")
                "ABSENT" -> !row.isNotPosted && !statusUpper.contains("PRESENT") && !statusUpper.contains("DUTY")
                "DUTY" -> !row.isNotPosted && (statusUpper.contains("DUTY") || statusUpper.contains("ON DUTY"))
                "NOT_POSTED" -> row.isNotPosted
                else -> true
            }
        }
    }

    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AttendanceFilterChip("All", selectedFilter == "ALL") { selectedFilter = "ALL" }
            AttendanceFilterChip("Present", selectedFilter == "PRESENT") { selectedFilter = "PRESENT" }
            AttendanceFilterChip("Absent", selectedFilter == "ABSENT") { selectedFilter = "ABSENT" }
            AttendanceFilterChip("On Duty", selectedFilter == "DUTY") { selectedFilter = "DUTY" }
            if (unpostedCount > 0) {
                AttendanceFilterChip("Not Posted ($unpostedCount)", selectedFilter == "NOT_POSTED") {
                    selectedFilter = "NOT_POSTED"
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
            Text(text = "DATE", modifier = Modifier.weight(0.35f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(text = "TIME/SLOT", modifier = Modifier.weight(0.4f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(text = "STATUS", modifier = Modifier.weight(0.25f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, textAlign = TextAlign.End, fontWeight = FontWeight.Bold)
        }

        if (filteredHistory.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp), contentAlignment = Alignment.Center) {
                Text("No records found.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
        } else {
            filteredHistory.forEach { row ->
                val statusUpper = row.status.uppercase(Locale.getDefault())
                val (bgColor, textColor) = when {
                    row.isNotPosted -> Color(0xFFF59E0B).copy(alpha = 0.16f) to Color(0xFFF59E0B)
                    statusUpper.contains("PRESENT") -> Color(0xFF4CAF50).copy(alpha = 0.2f) to Color(0xFF4CAF50)
                    statusUpper.contains("DUTY") -> Color(0xFF2196F3).copy(alpha = 0.2f) to Color(0xFF2196F3)
                    else -> MaterialTheme.colorScheme.error.copy(alpha = 0.2f) to MaterialTheme.colorScheme.error
                }

                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = row.dateLabel,
                        modifier = Modifier.weight(0.35f),
                        color = if (row.isNotPosted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = row.timeSlotLabel,
                        modifier = Modifier.weight(0.4f),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp
                    )
                    Box(modifier = Modifier.weight(0.25f), contentAlignment = Alignment.CenterEnd) {
                        Box(modifier = Modifier.background(bgColor, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text(text = row.status, color = textColor, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AttendanceFilterChip(label: String, isSelected: Boolean, onClick: () -> Unit) {
    val bgColor = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent
    val contentColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    val borderColor = if (isSelected) MaterialTheme.colorScheme.primary else premiumBorderColor()

    Box(
        modifier = Modifier
            .background(bgColor, RoundedCornerShape(16.dp))
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, color = contentColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}