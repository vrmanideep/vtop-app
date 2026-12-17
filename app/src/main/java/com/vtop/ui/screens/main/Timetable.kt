@file:Suppress("SpellCheckingInspection", "UNUSED_VARIABLE", "UNUSED_PARAMETER", "UseKtx", "RedundantSamConstructor")

package com.vtop.ui.screens.main

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.Base64
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import com.vtop.core.CourseReminder
import com.vtop.core.FacultyStorage
import com.vtop.core.ReminderManager
import com.vtop.core.SessionManager
import com.vtop.models.AttendanceModel
import com.vtop.models.CourseSession
import com.vtop.models.ExamScheduleModel
import com.vtop.models.FacultyEntity
import com.vtop.models.TimetableModel
import com.vtop.network.FacultyScraper
import com.vtop.network.VtopClient
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

val ColorDanger = Color(0xFFC91818)

@Composable
fun getPremiumSurfaceColor(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF141414) else Color(0xFFFFFFFF)

@Composable
fun getPremiumBorderColor(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.08f)

private fun String?.clean(): String {
    if (this.isNullOrBlank() || this.trim() == "-" || this.trim().equals("TBD", ignoreCase = true) || this.trim().equals("N/A", ignoreCase = true) || this.trim().equals("null", ignoreCase = true)) {
        return " "
    }
    return this.trim()
}

private fun formatReminderDate(dateStr: String): String {
    return try {
        val inFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
        val outFormat = SimpleDateFormat("dd-MMM-yy", Locale.ENGLISH)
        val d = inFormat.parse(dateStr)
        if (d != null) outFormat.format(d) else dateStr
    } catch (_: Exception) { dateStr }
}

private fun copyTextWithToast(context: Context, label: String, value: String) {
    val cleanVal = value.trim()
    if (cleanVal.isEmpty() || cleanVal == "-" || cleanVal.equals("Not Provided", ignoreCase = true)) return
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, cleanVal))
    Toast.makeText(context, "Copied: $cleanVal", Toast.LENGTH_SHORT).show()
}

private fun decodeDataUriBitmap(imageStr: String?): ImageBitmap? {
    if (imageStr.isNullOrBlank()) return null
    val rawBase64 = if (imageStr.startsWith("data:image", ignoreCase = true)) {
        imageStr.substringAfter("base64,", "")
    } else if (!imageStr.startsWith("http", ignoreCase = true) && imageStr.length > 100) {
        imageStr
    } else {
        return null
    }
    if (rawBase64.isBlank()) return null
    return try {
        val bytes = Base64.decode(rawBase64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}

private fun formatRelativeCacheAge(timestampMs: Long): String {
    if (timestampMs <= 0L) return "Cached offline"
    val diff = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
    val mins = diff / (1000L * 60)
    val hrs = mins / 60
    val days = hrs / 24
    return when {
        mins < 1 -> "Updated just now"
        mins < 60 -> "Updated ${mins}m ago"
        hrs < 24 -> "Updated ${hrs}h ago"
        else -> "Updated ${days}d ago"
    }
}

enum class TimeStatus { PAST, ONGOING, NEXT, FUTURE }

@SuppressLint("SimpleDateFormat")
fun getCourseTimeStatus(timeSlot: String?, isToday: Boolean, isNextInLine: Boolean): TimeStatus {
    if (!isToday) return TimeStatus.FUTURE
    if (timeSlot.isNullOrEmpty()) return TimeStatus.FUTURE

    try {
        val parts = timeSlot.split("-").map { it.trim() }
        if (parts.size < 2) return TimeStatus.FUTURE
        val sdf = if (parts[0].contains(Regex("[a-zA-Z]"))) sdfTime12Global.get()!! else sdfTime24Global.get()!!
        val nowCal = Calendar.getInstance()
        val currentMins = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
        val startCal = Calendar.getInstance().apply { time = sdf.parse(parts[0])!! }
        val startMins = startCal.get(Calendar.HOUR_OF_DAY) * 60 + startCal.get(Calendar.MINUTE)
        val endCal = Calendar.getInstance().apply { time = sdf.parse(parts[1])!! }
        val endMins = endCal.get(Calendar.HOUR_OF_DAY) * 60 + endCal.get(Calendar.MINUTE)

        return when {
            currentMins > endMins -> TimeStatus.PAST
            currentMins in startMins..endMins -> TimeStatus.ONGOING
            isNextInLine -> TimeStatus.NEXT
            else -> TimeStatus.FUTURE
        }
    } catch (_: Exception) { return TimeStatus.FUTURE }
}

private fun isSameTypeGroup(a: String?, b: String?): Boolean {
    if (a == b) return true
    val aLab = a?.contains("L") == true || a?.contains("P") == true
    val bLab = b?.contains("L") == true || b?.contains("P") == true
    return aLab == bLab
}

data class ProcessedCourse(
    val originalSession: CourseSession,
    val mergedTimeSlot: String,
    val mergedSlot: String
) {
    val courseCode: String get() = originalSession.courseCode ?: ""
    val courseName: String get() = originalSession.courseName ?: ""
    val courseType: String get() = originalSession.courseType ?: ""
    val classId: String get() = originalSession.classId ?: ""
    val venue: String get() = originalSession.venue ?: ""
    val faculty: String get() = originalSession.faculty ?: ""
}

private fun parseTimeMillis(value: String?): Long {
    if (value.isNullOrBlank()) return Long.MAX_VALUE
    return try {
        val cleaned = value.trim()
        if (cleaned.contains(Regex("[a-zA-Z]"))) {
            time12Parser.parse(cleaned)?.time ?: Long.MAX_VALUE
        } else {
            time24Parser.parse(cleaned)?.time ?: Long.MAX_VALUE
        }
    } catch (_: Exception) {
        Long.MAX_VALUE
    }
}

private val time24Parser = SimpleDateFormat("HH:mm", Locale.ENGLISH)
private val time12Parser = SimpleDateFormat("hh:mm a", Locale.ENGLISH)
private val sdfDateKeyGlobal = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
private val sdfDayShortGlobal = ThreadLocal.withInitial { SimpleDateFormat("EEE", Locale.ENGLISH) }
private val sdfDayFullGlobal = ThreadLocal.withInitial { SimpleDateFormat("EEEE", Locale.ENGLISH) }
private val sdfTime12Global = ThreadLocal.withInitial { SimpleDateFormat("hh:mm a", Locale.ENGLISH) }
private val sdfTime24Global = ThreadLocal.withInitial { SimpleDateFormat("HH:mm", Locale.ENGLISH) }

private fun parseSlotStartMillis(slot: String?): Long {
    if (slot.isNullOrBlank()) return Long.MAX_VALUE
    return try {
        val start = slot.split("-").firstOrNull()?.trim() ?: return Long.MAX_VALUE
        val parser = if (start.contains(Regex("[a-zA-Z]"))) time12Parser else time24Parser
        parser.parse(start)?.time ?: Long.MAX_VALUE
    } catch (_: Exception) { Long.MAX_VALUE }
}

fun processAndMergeCourses(courses: List<CourseSession>, mergeLabs: Boolean): List<ProcessedCourse> {
    if (courses.isEmpty()) return emptyList()

    val sorted = courses.sortedBy { parseSlotStartMillis(it.timeSlot) }
    if (!mergeLabs) {
        return sorted.map { ProcessedCourse(originalSession = it, mergedTimeSlot = it.timeSlot ?: "", mergedSlot = it.slot ?: "") }
    }

    val merged = mutableListOf<ProcessedCourse>()
    val activeGroup: MutableList<CourseSession> = mutableListOf()

    fun flushGroup() {
        if (activeGroup.isEmpty()) return
        val first = activeGroup.first()
        val last = activeGroup.last()
        val start = first.timeSlot?.split("-")?.firstOrNull()?.trim() ?: ""
        val end = last.timeSlot?.split("-")?.lastOrNull()?.trim() ?: ""
        val mergedSlot = activeGroup.joinToString("+") { it.slot ?: "" }
        val mergedTime = if (start.isNotBlank() && end.isNotBlank()) "$start - $end" else first.timeSlot ?: ""
        merged.add(ProcessedCourse(originalSession = first, mergedTimeSlot = mergedTime, mergedSlot = mergedSlot))
        activeGroup.clear()
    }

    sorted.forEach { session ->
        if (activeGroup.isEmpty()) {
            activeGroup.add(session)
            return@forEach
        }
        val previous = activeGroup.last()
        val sameCourse = previous.courseCode == session.courseCode
        val sameType = isSameTypeGroup(previous.courseType, session.courseType)
        val prevType = previous.courseType?.uppercase() ?: ""
        val currentType = session.courseType?.uppercase() ?: ""
        val mergeable = isSameTypeGroup(prevType, currentType)

        val shouldMerge = sameCourse && sameType && mergeable
        if (shouldMerge) {
            activeGroup.add(session)
        } else {
            flushGroup()
            activeGroup.add(session)
        }
    }
    flushGroup()
    return merged
}

private sealed interface TimelineEntry {
    val key: String

    data class SingleDay(
        val index: Int,
        val dateCal: Calendar
    ) : TimelineEntry {
        override val key: String = "day_${dateCal.get(Calendar.YEAR)}_${dateCal.get(Calendar.DAY_OF_YEAR)}"
    }

    data class HolidaySpan(
        val startIndex: Int,
        val endIndex: Int,
        val startCal: Calendar,
        val endCal: Calendar,
        val holidayName: String,
        val containsToday: Boolean
    ) : TimelineEntry {
        override val key: String = "hol_${startCal.get(Calendar.YEAR)}_${startCal.get(Calendar.DAY_OF_YEAR)}_${holidayName}"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SimpleDateFormat")
@Composable
fun Timetable(
    timetable: TimetableModel,
    attendanceData: List<AttendanceModel>,
    examsData: List<ExamScheduleModel> = emptyList(),
    holidays: Map<String, String> = emptyMap(),
    vtopClient: VtopClient? = null,
    showHolidays: Boolean = true
) {
    LaunchedEffect(Unit) { AnalyticsManager.logScreenView("Timetable_Screen") }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var allReminders by remember { mutableStateOf(ReminderManager.loadReminders(context)) }
    val sdfDateKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
    val sdfDayFull = remember { SimpleDateFormat("EEEE", Locale.ENGLISH) }
    val sdfDayShort = remember { SimpleDateFormat("EEE", Locale.ENGLISH) }
    val todayDateStr = sdfDateKey.format(Calendar.getInstance().time)
    val timelineDates = remember { (-14..30).map { offset -> Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, offset) } } }

    val todayIndex = remember(timelineDates) {
        timelineDates.indexOfFirst {
            val now = Calendar.getInstance()
            it.get(Calendar.YEAR) == now.get(Calendar.YEAR) && it.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
        }.coerceAtLeast(0)
    }

    // --- DYNAMIC HOLIDAY LOGIC ---
    val selectedSemId = remember { Vault.getSelectedSemester(context)[0] }
    val academicEvents = remember(selectedSemId) { Vault.getAcademicCalendar(context, selectedSemId) }
    val commencementDateStr = remember(academicEvents, timetable) {
        val sdfParse = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
        val sdfKey = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)

        val firstInstructional = academicEvents
            .filter {
                val p = it.particulars ?: ""
                p.contains("First Instructional Day", ignoreCase = true) ||
                        p.contains("Commencement", ignoreCase = true)
            }
            .mapNotNull { runCatching { sdfParse.parse(it.date) }.getOrNull() }
            .minOrNull()

        val earliestInstructional = firstInstructional ?: academicEvents
            .filter {
                val p = it.particulars ?: ""
                p.contains("Instructional Day", ignoreCase = true) &&
                        !p.contains("No Instructional", ignoreCase = true) &&
                        !p.contains("Non Instructional", ignoreCase = true)
            }
            .mapNotNull { runCatching { sdfParse.parse(it.date) }.getOrNull() }
            .minOrNull()

        val earliestDate = earliestInstructional ?: timetable.courseStartDates.values
            .mapNotNull { runCatching { sdfParse.parse(it) }.getOrNull() }
            .minOrNull()

        earliestDate?.let { sdfKey.format(it) }
    }
    val commencementDisplayDate = remember(commencementDateStr) {
        commencementDateStr?.let { str ->
            try {
                val d = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).parse(str)
                if (d != null) SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(d) else str
            } catch (_: Exception) { str }
        }
    }
    val normalizedHolidays = remember(academicEvents) {
        val holidayMap = mutableMapOf<String, String>()
        val sdfParse = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
        val sdfKey = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)

        academicEvents.forEach { event ->
            val title = event.particulars ?: ""

            val isHoliday = title.contains("Holiday", true) ||
                    title.contains("No instructional", true) ||
                    title.contains("Non instructional", true) ||
                    title.contains("VITOPIA", true)

            if (isHoliday) {
                try {
                    val date = sdfParse.parse(event.date)
                    if (date != null) {
                        val cal = Calendar.getInstance().apply { time = date }
                        val isSunday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY
                        val isMonday = cal.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY

                        val isGenericSunday = isSunday && (
                                title.equals("Holiday", ignoreCase = true) ||
                                        title.equals("Holiday (Holiday)", ignoreCase = true) ||
                                        title.contains("Sunday", ignoreCase = true) ||
                                        title.equals("No Instructional Day (Non Instructional Day)", ignoreCase = true) ||
                                        title.equals("No Instructional Day (No Instructional Day)", ignoreCase = true)
                                )

                        val isGenericMonday = isMonday && (
                                title.equals("Holiday", ignoreCase = true) ||
                                        title.equals("Holiday (Holiday)", ignoreCase = true) ||
                                        title.equals("No Instructional Day (Non Instructional Day)", ignoreCase = true) ||
                                        title.equals("No Instructional Day (No Instructional Day)", ignoreCase = true)
                                )

                        if (!isGenericSunday && !isGenericMonday) {
                            var cleanTitle = title.replace(" - General (Semester)", "")
                                .replace(" - Combined", "")
                                .replace(" (Holiday)", "", ignoreCase = true)
                                .replace("(No Instructional day)", "", ignoreCase = true)
                                .replace("\n", " ")
                                .replace(Regex("\\s+"), " ")
                                .trim()

                            if (cleanTitle.contains("VITOPIA", ignoreCase = true)) cleanTitle = "VITOPIA"

                            holidayMap[sdfKey.format(date)] = cleanTitle
                        }
                    }
                } catch (_: Exception) {}
            }
        }
        holidayMap
    }

    var expandedDateStr by remember { mutableStateOf(todayDateStr) }
    var selectedCourse by remember { mutableStateOf<ProcessedCourse?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var currentTimeStr by remember { mutableStateOf(SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())) }

    val sortedExams = remember(examsData) {
        val formats = listOf("dd-MMM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "MMM dd, yyyy")
        val standardSdf = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
        examsData.mapNotNull { exam ->
            val dateStr = exam.examDate
            if (dateStr.isNullOrBlank() || dateStr == "-") return@mapNotNull null
            var d: Date? = null
            for (f in formats) {
                try {
                    val sdf = SimpleDateFormat(f, Locale.ENGLISH).apply { isLenient = false }
                    d = sdf.parse(dateStr.trim())
                    if (d != null) break
                } catch (_: Exception) {}
            }
            if (d != null) Pair(standardSdf.format(d), exam) else null
        }.sortedBy { it.first }
    }

    val prepDayByDate = remember(timelineDates, sortedExams, sdfDateKey) {
        val map = mutableMapOf<String, ExamScheduleModel>()
        timelineDates.forEach { dateCal ->
            val dateStr = sdfDateKey.format(dateCal.time)
            val nextExInfo = sortedExams.firstOrNull { it.first > dateStr } ?: return@forEach
            val nextExDate = sdfDateKey.parse(nextExInfo.first) ?: return@forEach
            val currentCalDate = sdfDateKey.parse(dateStr) ?: return@forEach
            val daysUntil = ((nextExDate.time - currentCalDate.time) / (1000 * 60 * 60 * 24)).toInt()
            if (daysUntil == 1) {
                map[dateStr] = nextExInfo.second
            } else if (daysUntil > 1) {
                val prevExInfo = sortedExams.lastOrNull { it.first < dateStr }
                val prevExDate = prevExInfo?.let { sdfDateKey.parse(it.first) }
                if (prevExDate != null) {
                    val daysSince = ((currentCalDate.time - prevExDate.time) / (1000 * 60 * 60 * 24)).toInt()
                    if ((daysUntil + daysSince) <= 6) {
                        map[dateStr] = nextExInfo.second
                    }
                }
            }
        }
        map
    }

    val timelineEntries = remember(
        timelineDates,
        sortedExams,
        normalizedHolidays,
        showHolidays,
        commencementDateStr,
        prepDayByDate
    ) {
        val entries = mutableListOf<TimelineEntry>()
        var i = 0
        while (i < timelineDates.size) {
            val dateCal = timelineDates[i]
            val dateStr = sdfDateKey.format(dateCal.time)
            val hasExam = sortedExams.any { it.first == dateStr }
            val isBeforeCommencement = commencementDateStr != null && dateStr < commencementDateStr
            val isPrepDay = prepDayByDate.containsKey(dateStr)
            val holidayName = normalizedHolidays[dateStr]
            val isHolidayVisible = showHolidays && holidayName != null && !hasExam && !(!isBeforeCommencement && isPrepDay)

            if (isHolidayVisible) {
                val startIdx = i
                var endIdx = i
                var containsToday = (dateStr == todayDateStr)

                while (endIdx + 1 < timelineDates.size) {
                    val nextCal = timelineDates[endIdx + 1]
                    val nextDateStr = sdfDateKey.format(nextCal.time)
                    val nextHasExam = sortedExams.any { it.first == nextDateStr }
                    val nextBeforeComm = commencementDateStr != null && nextDateStr < commencementDateStr
                    val nextIsPrep = prepDayByDate.containsKey(nextDateStr)
                    val nextHoliday = normalizedHolidays[nextDateStr]
                    val nextIsSameHoliday = showHolidays &&
                            nextHoliday == holidayName &&
                            !nextHasExam &&
                            !(!nextBeforeComm && nextIsPrep)

                    if (nextIsSameHoliday) {
                        endIdx++
                        if (nextDateStr == todayDateStr) containsToday = true
                    } else {
                        break
                    }
                }

                if (endIdx > startIdx) {
                    entries.add(
                        TimelineEntry.HolidaySpan(
                            startIndex = startIdx,
                            endIndex = endIdx,
                            startCal = timelineDates[startIdx],
                            endCal = timelineDates[endIdx],
                            holidayName = holidayName!!,
                            containsToday = containsToday
                        )
                    )
                } else {
                    entries.add(TimelineEntry.SingleDay(index = startIdx, dateCal = dateCal))
                }
                i = endIdx + 1
            } else {
                entries.add(TimelineEntry.SingleDay(index = i, dateCal = dateCal))
                i++
            }
        }
        entries
    }

    val todayEntryIndex = remember(timelineEntries, todayIndex) {
        timelineEntries.indexOfFirst { entry ->
            when (entry) {
                is TimelineEntry.SingleDay -> entry.index == todayIndex
                is TimelineEntry.HolidaySpan -> todayIndex in entry.startIndex..entry.endIndex
            }
        }.coerceAtLeast(0)
    }

    val density = LocalDensity.current

    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = todayEntryIndex
    )

    var pinnedBottomPx by remember { mutableStateOf<Int?>(null) }
    var initialPositionAdjusted by remember { mutableStateOf(false) }

    val dynamicTopPadding = with(density) {
        ((pinnedBottomPx ?: 0) + 12.dp.roundToPx()).toDp()
    }

    LaunchedEffect(todayEntryIndex, pinnedBottomPx) {
        if (
            todayEntryIndex >= 0 &&
            pinnedBottomPx != null &&
            !initialPositionAdjusted
        ) {
            listState.scrollToItem(todayEntryIndex)
            initialPositionAdjusted = true
        }
    }

    val showJumpToToday by remember { derivedStateOf { abs(listState.firstVisibleItemIndex - todayEntryIndex) > 3 } }

    val lifecycleOwner = LocalLifecycleOwner.current
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            currentTimeStr = timeFormat.format(Date())
            while (true) {
                delay(60.seconds)
                currentTimeStr = timeFormat.format(Date())
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = dynamicTopPadding,
                bottom = 120.dp
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(
                items = timelineEntries,
                key = { it.key }
            ) { entry ->
                when (entry) {
                    is TimelineEntry.HolidaySpan -> {
                        val daysOffset = when {
                            todayIndex in entry.startIndex..entry.endIndex -> 0
                            todayIndex < entry.startIndex -> entry.startIndex - todayIndex
                            else -> todayIndex - entry.endIndex
                        }
                        val rowAlpha = when (daysOffset) {
                            0 -> 1f
                            1, 2 -> 0.85f
                            in 3..5 -> 0.6f
                            in 6..14 -> 0.35f
                            else -> 0.15f
                        }
                        HolidaySpanRow(
                            startCal = entry.startCal,
                            endCal = entry.endCal,
                            dayCount = (entry.endIndex - entry.startIndex) + 1,
                            holidayName = entry.holidayName,
                            containsToday = entry.containsToday,
                            alpha = rowAlpha
                        )
                    }
                    is TimelineEntry.SingleDay -> {
                        val index = entry.index
                        val dateCal = entry.dateCal
                        val dateStr = sdfDateKey.format(dateCal.time)
                        val dayName = sdfDayFull.format(dateCal.time)
                        val dayShort = sdfDayShort.format(dateCal.time)
                        val isToday = dateStr == todayDateStr
                        val isWeekend = dayName == "Saturday" || dayName == "Sunday"

                        val examsToday = sortedExams.filter { it.first == dateStr }.map { it.second }
                        val holidayToday = normalizedHolidays[dateStr]

                        val isHolidayVisible = showHolidays && holidayToday != null

                        val isBeforeCommencement = commencementDateStr != null && dateStr < commencementDateStr
                        val rawCourses = if (examsToday.isNotEmpty() || isHolidayVisible || isBeforeCommencement) {
                            emptyList()
                        } else {
                            timetable.scheduleMap.entries.firstOrNull { it.key.trim().equals(dayName, ignoreCase = true) }?.value ?: emptyList()
                        }
                        val isExpanded = expandedDateStr == dateStr
                        val daysOffset = abs(index - todayIndex)
                        val rowAlpha = when (daysOffset) { 0 -> 1f; 1, 2 -> 0.85f; in 3..5 -> 0.6f; in 6..14 -> 0.35f; else -> 0.15f }

                        val nextExamForPrep = prepDayByDate[dateStr]
                        val isPrepDay = nextExamForPrep != null

                        if (examsToday.isNotEmpty()) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                examsToday.forEachIndexed { eIndex, exam ->
                                    val expandKey = "${dateStr}_$eIndex"
                                    val isExamExpanded = expandedDateStr == expandKey

                                    ExamRow(
                                        timetable = timetable,
                                        dateCal = dateCal,
                                        exam = exam,
                                        isToday = isToday,
                                        isExpanded = isExamExpanded,
                                        alpha = rowAlpha,
                                        vtopClient = vtopClient,
                                        onExpandToggle = { expandedDateStr = if (isExamExpanded) "" else expandKey }
                                    )
                                }
                            }
                        } else if (!isBeforeCommencement && isPrepDay && nextExamForPrep != null) {
                            NextExamGapRow(dateCal, nextExamForPrep, isToday, rowAlpha)
                        } else if (isHolidayVisible) {
                            HolidayRow(dateCal, holidayToday!!, isToday, rowAlpha)
                        } else if (rawCourses.isEmpty() && isWeekend && !isExpanded) {
                            WeekendSeparator(dayShort, dateCal.get(Calendar.DAY_OF_MONTH), rowAlpha)
                        } else {
                            TimetableRow(
                                dateCal = dateCal,
                                rawCourses = rawCourses,
                                allReminders = allReminders,
                                isToday = isToday,
                                isExpanded = isExpanded,
                                alpha = rowAlpha,
                                currentTimeStr = currentTimeStr,
                                commencementMessage = if (isBeforeCommencement && commencementDisplayDate != null) {
                                    "Classes begin on $commencementDisplayDate"
                                } else null,
                                onExpandToggle = { expandedDateStr = if (isExpanded) "" else dateStr },
                                onCourseClick = { selectedCourse = it }
                            )
                        }
                    }
                }
            }
        }

        // --- PINNED TILE OVERLAY ---
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .onGloballyPositioned { coordinates ->
                    pinnedBottomPx = coordinates.size.height
                }
                .padding(top = 80.dp)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 16.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            NextClassCard(
                timetable = timetable,
                allReminders = allReminders,
                sortedExams = sortedExams,
                normalizedHolidays = normalizedHolidays,
                currentTimeStr = currentTimeStr,
                showHolidays = showHolidays,
                commencementDateStr = commencementDateStr
            )
        }

        AnimatedVisibility(
            visible = showJumpToToday, enter = fadeIn() + slideInVertically { it }, exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 100.dp)
        ) {
            Button(
                onClick = { coroutineScope.launch { listState.animateScrollToItem(todayEntryIndex) } },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onSurface),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(20.dp), elevation = ButtonDefaults.buttonElevation(8.dp)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("$currentTimeStr • Today", color = MaterialTheme.colorScheme.surface, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    if (selectedCourse != null) {
        val bottomSheetBg = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF111111) else Color(0xFFFFFFFF)
        ModalBottomSheet(onDismissRequest = { selectedCourse = null }, sheetState = sheetState, containerColor = bottomSheetBg) {
            CourseDetailsSheet(
                course = selectedCourse!!,
                attendanceData = attendanceData,
                allReminders = allReminders,
                vtopClient = vtopClient,
                onRemindersUpdated = { allReminders = it }
            )
        }
    }
}

@Composable
fun NextExamGapRow(dateCal: Calendar, nextExam: ExamScheduleModel, isToday: Boolean, alpha: Float) {
    val themePrimary = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier.fillMaxWidth(0.94f).alpha(alpha).clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(themePrimary.copy(0.1f), Color.Transparent)))
            .border(1.5.dp, themePrimary.copy(0.2f), RoundedCornerShape(14.dp))
    ) {
        Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 16.dp)) {
                Text(if (isToday) "TODAY" else dateCal.get(Calendar.DAY_OF_MONTH).toString(), fontSize = 14.sp, fontWeight = FontWeight.Black, color = themePrimary)
                Text(sdfDayShortGlobal.get()!!.format(dateCal.time), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(modifier = Modifier.width(1.dp).height(30.dp).background(themePrimary.copy(0.3f)))
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text("PREPARATION DAY", fontSize = 10.sp, fontWeight = FontWeight.Black, color = themePrimary, letterSpacing = 1.sp)
                Spacer(Modifier.height(4.dp))
                Text("Next: ${nextExam.courseTitle.clean()}", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(2.dp))
                Text("${nextExam.courseCode.clean()} · ${nextExam.examDate.clean()}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun NextClassCard(
    timetable: TimetableModel,
    allReminders: List<CourseReminder>,
    sortedExams: List<Pair<String, ExamScheduleModel>>,
    normalizedHolidays: Map<String, String>,
    currentTimeStr: String,
    showHolidays: Boolean = true,
    commencementDateStr: String? = null
) {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }
    val themePrimary = MaterialTheme.colorScheme.primary
    val themeOnSurface = MaterialTheme.colorScheme.onSurface
    val themeOnSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val sdfDateKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }

    val nextEvent: Pair<Any, Pair<String, Color>>? = remember(timetable, sortedExams, normalizedHolidays, currentTimeStr, showHolidays, commencementDateStr) {
        val mergeLabs = sharedPrefs.getBoolean("MERGE_LABS", true)
        val cal = Calendar.getInstance()
        val todayStrKey = sdfDateKey.format(cal.time)

        val examToday = sortedExams.find { it.first == todayStrKey }?.second
        if (examToday != null) return@remember Pair(examToday, "EXAM TODAY" to themePrimary)

        val nextExToday = sortedExams.firstOrNull { it.first > todayStrKey }
        if (nextExToday != null) {
            val nextExDate = sdfDateKey.parse(nextExToday.first)
            val todayDate = sdfDateKey.parse(todayStrKey)
            if (nextExDate != null && todayDate != null) {
                val daysUntil = ((nextExDate.time - todayDate.time) / (1000 * 60 * 60 * 24)).toInt()
                var isPrepToday = daysUntil == 1
                if (!isPrepToday && daysUntil > 1) {
                    val prevExToday = sortedExams.lastOrNull { it.first < todayStrKey }
                    val prevExDate = prevExToday?.let { sdfDateKey.parse(it.first) }
                    if (prevExDate != null) {
                        val daysSince = ((todayDate.time - prevExDate.time) / (1000 * 60 * 60 * 24)).toInt()
                        if ((daysUntil + daysSince) <= 6) isPrepToday = true
                    }
                }
                if (isPrepToday) {
                    return@remember Pair(nextExToday.second, "TODAY: PREPARATION" to themePrimary)
                }
            }
        }

        val holidayToday = normalizedHolidays[todayStrKey]
        if (showHolidays && holidayToday != null) {
            return@remember Pair(holidayToday, "HOLIDAY TODAY" to Color(0xFF10B981))
        }

        if (commencementDateStr != null && todayStrKey < commencementDateStr) {
            val displayDate = try {
                val d = sdfDateKey.parse(commencementDateStr)
                if (d != null) SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(d) else commencementDateStr
            } catch (_: Exception) { commencementDateStr }
            return@remember Pair("Classes begin on $displayDate", "NO CLASSES YET" to themeOnSurfaceVariant)
        }

        val todayStr = sdfDayFullGlobal.get()!!.format(cal.time)
        val todayCourses = processAndMergeCourses(timetable.scheduleMap.entries.firstOrNull { it.key.trim().equals(todayStr, ignoreCase = true) }?.value ?: emptyList(), mergeLabs)
        val nextToday = todayCourses.firstOrNull { getCourseTimeStatus(timeSlot = it.mergedTimeSlot, isToday = true, isNextInLine = true) in listOf(TimeStatus.NEXT, TimeStatus.ONGOING) }
        if (nextToday != null) {
            val status = getCourseTimeStatus(timeSlot = nextToday.mergedTimeSlot, isToday = true, isNextInLine = true)
            val title = if (status == TimeStatus.ONGOING) "NOW" else "NEXT UP"
            return@remember Pair(nextToday, title to themePrimary)
        }

        val searchCal = Calendar.getInstance()
        for (i in 1..7) {
            searchCal.add(Calendar.DAY_OF_YEAR, 1)
            val searchStrKey = sdfDateKey.format(searchCal.time)

            val examFuture = sortedExams.find { it.first == searchStrKey }?.second
            if (examFuture != null) {
                val title = if (i == 1) "TOMORROW: EXAM" else "UPCOMING EXAM"
                return@remember Pair(examFuture, title to themePrimary)
            }

            val nextExInfo = sortedExams.firstOrNull { it.first > searchStrKey }
            if (nextExInfo != null) {
                val nextExDate = sdfDateKey.parse(nextExInfo.first)
                val searchDate = sdfDateKey.parse(searchStrKey)
                if (nextExDate != null && searchDate != null) {
                    val daysUntil = ((nextExDate.time - searchDate.time) / (1000*60*60*24)).toInt()
                    var isPrep = false
                    if (daysUntil == 1) {
                        isPrep = true
                    } else {
                        val prevExInfo = sortedExams.lastOrNull { it.first < searchStrKey }
                        if (prevExInfo != null) {
                            val prevExDate = sdfDateKey.parse(prevExInfo.first)
                            if (prevExDate != null) {
                                val daysSince = ((searchDate.time - prevExDate.time) / (1000*60*60*24)).toInt()
                                if ((daysUntil + daysSince) <= 6) isPrep = true
                            }
                        }
                    }
                    if (isPrep) {
                        if (i == 1) return@remember Pair(nextExInfo.second, "TOMORROW: PREPARATION" to themePrimary.copy(alpha = 0.8f))
                        continue
                    }
                }
            }

            if (showHolidays && normalizedHolidays.containsKey(searchStrKey)) continue

            val futureDayStr = sdfDayFullGlobal.get()!!.format(searchCal.time)
            val futureCourses = processAndMergeCourses(timetable.scheduleMap.entries.firstOrNull { it.key.trim().equals(futureDayStr, ignoreCase = true) }?.value ?: emptyList(), mergeLabs)
            if (futureCourses.isNotEmpty()) return@remember Pair(futureCourses.first(), (if (i == 1) "TOMORROW" else futureDayStr.uppercase()) to themeOnSurfaceVariant)
        }
        null
    }

    if (nextEvent != null) {
        val (event, header) = nextEvent
        val (headerText, headerColor) = header
        Card(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = getPremiumSurfaceColor()), border = BorderStroke(1.dp, if(headerText.contains("EXAM") || headerText.contains("PREP")) themePrimary.copy(0.3f) else getPremiumBorderColor())
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(headerText, fontSize = 9.sp, color = headerColor, letterSpacing = 1.5.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(4.dp))
                    if (event is ExamScheduleModel) {
                        if (headerText.contains("PREP")) {
                            val examTypeStr = event.examType.clean().takeIf { it.isNotBlank() } ?: "EXAM"
                            Text(
                                text = "Prepare for ${event.courseTitle.clean()}- $examTypeStr",
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                color = themeOnSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Exam due on ${event.examDate.clean()}",
                                fontSize = 12.sp,
                                color = themeOnSurfaceVariant
                            )
                        }
                        else {
                            Text(event.courseCode.clean(), fontSize = 22.sp, fontWeight = FontWeight.Black, color = themeOnSurface)
                            Text("${event.examType.clean()} · ${event.reportingTime.clean()}", fontSize = 12.sp, color = themeOnSurfaceVariant)
                        }
                    } else if (event is ProcessedCourse) {
                        Text(event.courseCode.clean(), fontSize = 22.sp, fontWeight = FontWeight.Black, color = themeOnSurface)
                        Text(event.mergedTimeSlot.clean(), fontSize = 12.sp, color = themeOnSurfaceVariant)
                    } else if (event is String) {
                        if (headerText == "NO CLASSES YET") {
                            Text("No Classes", fontSize = 22.sp, fontWeight = FontWeight.Black, color = themeOnSurface)
                            Text(event, fontSize = 12.sp, color = themeOnSurfaceVariant)
                        } else {
                            Text("🌴 HOLIDAY", fontSize = 22.sp, fontWeight = FontWeight.Black, color = themeOnSurface)
                            Text(event, fontSize = 12.sp, color = themeOnSurfaceVariant)
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (event is ExamScheduleModel && !headerText.contains("PREP")) {
                        val v = event.venue.clean()
                        val sl = event.seatLocation.clean()
                        val sn = event.seatNumber.clean()

                        if (v != " ") Text(v, fontSize = 14.sp, fontWeight = FontWeight.Black, color = themeOnSurface)
                        val seatStr = if (sl == " " && sn == " ") " " else "$sl ($sn)"
                        if (seatStr != " ") Text(seatStr, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = themePrimary, modifier = Modifier.padding(top = 2.dp))
                    } else if (event is ProcessedCourse) {
                        val activeReminder = allReminders.find { it.classId == event.classId }
                        Text(event.mergedSlot.clean(), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = themeOnSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)

                        Text(event.venue.clean(), fontSize = 12.sp, color = themeOnSurfaceVariant)

                        if (activeReminder != null) {
                            Text(activeReminder.type.uppercase(), fontSize = 10.sp, fontWeight = FontWeight.Black, color = ColorDanger, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }
    } else {
        Card(
            modifier = Modifier.fillMaxWidth(0.94f),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = getPremiumSurfaceColor()),
            border = BorderStroke(1.dp, getPremiumBorderColor())
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("NO UPCOMING EVENTS", fontSize = 9.sp, color = themeOnSurfaceVariant, letterSpacing = 1.5.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(4.dp))
                    Text("Schedule Clear", fontSize = 22.sp, fontWeight = FontWeight.Black, color = themeOnSurface)
                    Text("Enjoy your free time or relax.", fontSize = 12.sp, color = themeOnSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun HolidayRow(dateCal: Calendar, holidayName: String, isToday: Boolean, alpha: Float) {
    val emeraldGreen = Color(0xFF10B981)

    Box(
        modifier = Modifier.fillMaxWidth(0.94f).alpha(alpha).clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(emeraldGreen.copy(0.15f), Color.Transparent)))
            .border(1.5.dp, emeraldGreen.copy(0.3f), RoundedCornerShape(14.dp))
    ) {
        Row(modifier = Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(end = 16.dp)) {
                Text(if (isToday) "TODAY" else dateCal.get(Calendar.DAY_OF_MONTH).toString(), fontSize = 14.sp, fontWeight = FontWeight.Black, color = emeraldGreen)
                Text(sdfDayShortGlobal.get()!!.format(dateCal.time), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Box(modifier = Modifier.width(1.dp).height(30.dp).background(emeraldGreen.copy(0.3f)))
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text("🌴 HOLIDAY", fontSize = 10.sp, fontWeight = FontWeight.Black, color = emeraldGreen, letterSpacing = 1.sp)
                Spacer(Modifier.height(2.dp))
                Text(holidayName, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@Composable
fun HolidaySpanRow(
    startCal: Calendar,
    endCal: Calendar,
    dayCount: Int,
    holidayName: String,
    containsToday: Boolean,
    alpha: Float
) {
    val sdfShortDate = remember { SimpleDateFormat("dd MMM", Locale.ENGLISH) }
    val emeraldGreen = Color(0xFF10B981)
    val rangeLabel = "${sdfShortDate.format(startCal.time)} – ${sdfShortDate.format(endCal.time)} · $dayCount days"

    Box(
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .alpha(alpha)
            .clip(RoundedCornerShape(14.dp))
            .background(Brush.horizontalGradient(listOf(emeraldGreen.copy(0.15f), Color.Transparent)))
            .border(1.5.dp, emeraldGreen.copy(0.3f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(16.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(end = 16.dp)
            ) {
                Text(
                    text = if (containsToday) "NOW" else "${dayCount}D",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    color = emeraldGreen
                )
                Text(
                    text = "SPAN",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(modifier = Modifier.width(1.dp).height(34.dp).background(emeraldGreen.copy(0.3f)))
            Column(modifier = Modifier.padding(start = 16.dp)) {
                Text(
                    text = "🌴 HOLIDAY · $rangeLabel",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Black,
                    color = emeraldGreen,
                    letterSpacing = 0.8.sp
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = holidayName,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun ExamRow(
    timetable: TimetableModel,
    dateCal: Calendar,
    exam: ExamScheduleModel,
    isToday: Boolean,
    isExpanded: Boolean,
    alpha: Float,
    vtopClient: VtopClient? = null,
    onExpandToggle: () -> Unit
) {
    val themePrimary = MaterialTheme.colorScheme.primary

    val facultyName = remember(exam.courseCode, timetable) {
        val examBaseCode = exam.courseCode?.substringBefore("-")?.trim() ?: ""
        timetable.scheduleMap.values.flatten()
            .find {
                val ttBaseCode = it.courseCode?.substringBefore("-")?.trim() ?: ""
                ttBaseCode == examBaseCode || it.courseCode?.contains(examBaseCode) == true || examBaseCode.contains(it.courseCode ?: "###")
            }?.faculty?.clean()?.takeIf { it.isNotBlank() } ?: "N/A"
    }

    Box(
        modifier = Modifier.fillMaxWidth(0.94f).alpha(alpha).clip(RoundedCornerShape(14.dp))
            .animateContentSize(animationSpec = tween(300))
            .background(Brush.verticalGradient(listOf(themePrimary.copy(0.15f), Color.Transparent)))
            .border(1.5.dp, themePrimary.copy(0.4f), RoundedCornerShape(14.dp))
            .clickable { onExpandToggle() }
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isToday) "TODAY" else dateCal.get(Calendar.DAY_OF_MONTH).toString(), fontSize = 14.sp, fontWeight = FontWeight.Black, color = themePrimary)
                    Spacer(Modifier.width(8.dp))
                    Text(sdfDayShortGlobal.get()!!.format(dateCal.time), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val eType = exam.examType.clean()
                Text(if (eType == " ") "EXAM" else eType, fontSize = 10.sp, fontWeight = FontWeight.Black, color = themePrimary, modifier = Modifier.background(themePrimary.copy(0.1f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
            }
            Spacer(Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(exam.courseCode.clean(), fontSize = 18.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                    Text(exam.courseTitle.clean(), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }

                if (!isExpanded) {
                    val v = exam.venue.clean()
                    val sl = exam.seatLocation.clean()
                    val sn = exam.seatNumber.clean()

                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(start = 8.dp)) {
                        if (v != " ") Text(text = v, fontSize = 12.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.End)
                        val seatStr = if (sl == " " && sn == " ") " " else "$sl ($sn)"
                        if (seatStr != " ") Text(text = seatStr, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = themePrimary, textAlign = TextAlign.End, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }

            if (isExpanded) {
                Spacer(Modifier.height(12.dp)); HorizontalDivider(color = themePrimary.copy(0.2f)); Spacer(Modifier.height(12.dp))
                val eTime = (exam.examTime ?: exam.reportingTime).clean()
                DetailRow("Exam time", eTime)
                DetailRow("Venue", exam.venue.clean())
                DetailRow("Seat location", exam.seatLocation.clean())
                DetailRow("Seat number", exam.seatNumber.clean())
                DetailRow("Class ID", exam.classId.clean())
                val displayFaculty = if (facultyName != "N/A") facultyName else "Unknown Faculty"
                ExpandableFacultyRow(facultyName = displayFaculty, vtopClient = vtopClient)
            }
        }
    }
}

@Composable
fun TimetableRow(
    dateCal: Calendar, rawCourses: List<CourseSession>, allReminders: List<CourseReminder>,
    isToday: Boolean, isExpanded: Boolean, alpha: Float, currentTimeStr: String,
    commencementMessage: String? = null,
    onExpandToggle: () -> Unit, onCourseClick: (ProcessedCourse) -> Unit
){
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }
    val themePrimary = MaterialTheme.colorScheme.primary
    val mergeLabs = remember { sharedPrefs.getBoolean("MERGE_LABS", true) }
    val mergedCourses = remember(rawCourses, mergeLabs) { processAndMergeCourses(rawCourses, mergeLabs) }

    val courseStatuses = remember(mergedCourses, isToday, if (isToday) currentTimeStr else "") {
        var foundNextIndex = -1
        mergedCourses.mapIndexed { index, course ->
            val isNextInLine = foundNextIndex == -1
            val status = getCourseTimeStatus(timeSlot = course.mergedTimeSlot, isToday = isToday, isNextInLine = isNextInLine)
            if (status == TimeStatus.NEXT || status == TimeStatus.ONGOING) foundNextIndex = index
            status
        }
    }
    val targetIndex = remember(courseStatuses) {
        courseStatuses.indexOfFirst { it == TimeStatus.ONGOING }.takeIf { it >= 0 }
            ?: courseStatuses.indexOfFirst { it == TimeStatus.NEXT }.takeIf { it >= 0 }
            ?: -1
    }

    val classListState = rememberLazyListState()

    LaunchedEffect(isToday, isExpanded, targetIndex, mergedCourses.size) {
        if (isToday && isExpanded && targetIndex >= 0) {
            classListState.scrollToItem(targetIndex)

            var retries = 0
            while (classListState.layoutInfo.visibleItemsInfo.none { it.index == targetIndex } && retries < 5) {
                delay(10)
                retries++
            }

            val item = classListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
            if (item != null) {
                val viewportCenter = (classListState.layoutInfo.viewportStartOffset + classListState.layoutInfo.viewportEndOffset) / 2
                val itemCenter = item.offset + item.size / 2
                val adjustment = itemCenter - viewportCenter

                if (adjustment != 0) {
                    classListState.scrollBy(adjustment.toFloat())
                }
            }
        }
    }

    Box(
        modifier = Modifier.fillMaxWidth(0.94f).alpha(alpha).clip(RoundedCornerShape(14.dp))
            .animateContentSize(animationSpec = tween(300))
            .background(if (isExpanded) Brush.verticalGradient(listOf(if (isToday) getPremiumSurfaceColor() else Color.Transparent, Color.Transparent)) else SolidColor(if (isToday) getPremiumSurfaceColor() else Color.Transparent))
            .border(1.dp, if (isToday || isExpanded) getPremiumBorderColor() else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable { onExpandToggle() }
    ) {
        if (isExpanded) {
            Column(modifier = Modifier.padding(vertical = 12.dp)) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(dateCal.get(Calendar.DAY_OF_MONTH).toString(), fontSize = 24.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp))
                        Text(sdfDayShortGlobal.get()!!.format(dateCal.time), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("${mergedCourses.size} Classes", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
                }
                Spacer(Modifier.height(12.dp))
                if (mergedCourses.isEmpty()) {
                    Text(
                        text = commencementMessage ?: "No Classes",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp, horizontal = 12.dp)
                    )
                } else {
                    LazyRow(
                        state = classListState,
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
                    ) {
                        itemsIndexed(mergedCourses) { index, course ->
                            val reminder = allReminders.find { it.classId == course.classId }
                            ClassTile(course = course, status = courseStatuses[index], reminderType = reminder?.type) { onCourseClick(course) }
                        }
                    }
                }
            }
        }
        else {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (isToday) "Today" else sdfDayShortGlobal.get()!!.format(dateCal.time),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            dateCal.get(Calendar.DAY_OF_MONTH).toString(),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                    Text(
                        text = if (mergedCourses.isEmpty()) (commencementMessage
                            ?: "No Classes") else "${mergedCourses.size} Classes",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                    )
                }
                if (mergedCourses.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                        courseStatuses.forEach { status ->
                            val barColor = when (status) { TimeStatus.PAST -> MaterialTheme.colorScheme.onSurfaceVariant; TimeStatus.ONGOING, TimeStatus.NEXT -> themePrimary; TimeStatus.FUTURE -> MaterialTheme.colorScheme.outline.copy(alpha = 0.2f) }
                            Box(modifier = Modifier.padding(horizontal = 3.dp).width(20.dp).height(if (status == TimeStatus.ONGOING) 5.dp else 3.dp).background(brush = Brush.horizontalGradient(listOf(barColor.copy(alpha = 0.6f), barColor)), shape = CircleShape))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClassTile(course: ProcessedCourse, status: TimeStatus, reminderType: String?, onClick: () -> Unit) {
    val themePrimary = MaterialTheme.colorScheme.primary

    Card(
        modifier = Modifier.widthIn(min = 90.dp).wrapContentWidth().heightIn(min = 110.dp).clickable { onClick() },
        shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = getPremiumSurfaceColor()),
        border = when (status) { TimeStatus.ONGOING -> BorderStroke(1.5.dp, themePrimary); TimeStatus.NEXT -> BorderStroke(1.dp, themePrimary.copy(alpha = 0.5f)); else -> BorderStroke(1.dp, getPremiumBorderColor()) }
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.padding(12.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween) {
                Text(course.courseCode.clean(), fontSize = 11.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurface, maxLines = 1)

                val pillColor = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF0A0A0A) else Color(0xFFF5F5F5)
                Box(modifier = Modifier.padding(top = 4.dp).background(pillColor, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp)) {
                    Text(course.mergedTimeSlot.split("-").firstOrNull()?.trim() ?: "", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.weight(1f).heightIn(min = 8.dp))

                Text(course.venue.clean(), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(modifier = Modifier.height(2.dp))

                Text(course.mergedSlot.clean(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailsSheet(
    course: ProcessedCourse,
    attendanceData: List<AttendanceModel>,
    allReminders: List<CourseReminder>,
    vtopClient: VtopClient? = null,
    onRemindersUpdated: (List<CourseReminder>) -> Unit
) {
    val context = LocalContext.current
    val themePrimary = MaterialTheme.colorScheme.primary

    val activeReminders = allReminders.filter { it.classId == course.classId }
    var editingReminderId by remember(course.classId) { mutableStateOf<String?>(null) }
    var isEditingReminder by remember(course.classId) { mutableStateOf(false) }

    val attendance = attendanceData.find {
        it.classId == course.classId && !it.classId.isNullOrBlank()
    } ?: attendanceData.find {
        it.courseCode == course.courseCode && isSameTypeGroup(it.courseType, course.courseType)
    } ?: attendanceData.find { it.courseCode == course.courseCode }

    val attendanceStr = attendance?.attendancePercentage?.replace("%", "") ?: "N/A"
    val attenValue = attendanceStr.toFloatOrNull() ?: 0f
    val attenColor = if (attendanceStr == "N/A") MaterialTheme.colorScheme.onSurfaceVariant else if (attenValue >= 75f) Color(0xFF4ADE80) else ColorDanger
    var isViewingAttendance by remember(course.classId) { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(300))
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp)
            .verticalScroll(rememberScrollState())
    ) {
        if (isViewingAttendance && attendance != null) {
            val cType = course.courseType
            val categoryLabel = when {
                cType.contains("TH", ignoreCase = true) || cType.contains("ETH", ignoreCase = true) -> "Theory"
                cType.contains("LO", ignoreCase = true) || cType.contains("ELA", ignoreCase = true) -> "Lab"
                cType.contains("PJT", ignoreCase = true) || cType.contains("EPT", ignoreCase = true) -> "Project"
                else -> cType.ifEmpty { "Theory" }
            }

            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { isViewingAttendance = false }, modifier = Modifier.offset(x = (-12).dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    Text(text = "${course.courseCode.clean()} · $categoryLabel", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                Text(text = course.courseName.clean().ifBlank { "N/A" }, color = MaterialTheme.colorScheme.onSurface, fontSize = 18.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, modifier = Modifier.padding(vertical = 4.dp))
                Spacer(Modifier.height(16.dp))

                AttendanceDetailCore(course = attendance, onSimulateClick = {})
            }
        } else if (isEditingReminder) {
            val reminderToEdit = activeReminders.find { it.id == editingReminderId }

            Text(if (editingReminderId == null) "New Reminder" else "Edit Reminder", fontSize = 20.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(16.dp))

            val isLab = course.courseType.contains("L") || course.courseType.contains("P")
            val predefinedTypes = remember(isLab) { mutableListOf("Quiz", "Assignment").apply { if (isLab) addAll(listOf("Viva", "Record")); add("Others") } }

            var selectedType by remember(course.classId, editingReminderId) { mutableStateOf(when { reminderToEdit == null -> "Quiz"; predefinedTypes.contains(reminderToEdit.type) -> reminderToEdit.type; else -> "Others" }) }
            var customType by remember(course.classId, editingReminderId) { mutableStateOf(if (selectedType == "Others") reminderToEdit?.type ?: "" else "") }
            val sdf = remember { SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH) }
            var selectedDate by remember(course.classId, editingReminderId) { mutableStateOf(reminderToEdit?.date ?: sdf.format(Date())) }
            var showDatePicker by remember { mutableStateOf(false) }
            var syllabus by remember(course.classId, editingReminderId) { mutableStateOf(reminderToEdit?.syllabus ?: "") }

            Text("Type", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                predefinedTypes.forEach { type ->
                    val isSelected = selectedType == type
                    Box(modifier = Modifier.background(if (isSelected) themePrimary else getPremiumSurfaceColor(), RoundedCornerShape(8.dp)).clickable { selectedType = type }.padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text(type, color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            if (selectedType == "Others") {
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = customType,
                    onValueChange = { customType = it },
                    label = { Text("Custom Type", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = themePrimary, unfocusedBorderColor = MaterialTheme.colorScheme.outline, focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text("Date", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))

            Card(
                modifier = Modifier.fillMaxWidth().clickable { showDatePicker = true },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = getPremiumSurfaceColor()),
                border = BorderStroke(1.dp, getPremiumBorderColor())
            ) {
                Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.DateRange, null, tint = themePrimary)
                    Spacer(Modifier.width(12.dp))
                    Text(formatReminderDate(selectedDate), color = MaterialTheme.colorScheme.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
            if (showDatePicker) {
                val datePickerState = rememberDatePickerState(initialSelectedDateMillis = sdf.parse(selectedDate)?.time?.plus(TimeZone.getDefault().rawOffset))
                DatePickerDialog(
                    onDismissRequest = { showDatePicker = false },
                    confirmButton = { TextButton(onClick = { datePickerState.selectedDateMillis?.let { millis -> val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }; selectedDate = sdf.format(cal.time) }; showDatePicker = false }) { Text("OK", color = themePrimary) } },
                    dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                ) { DatePicker(state = datePickerState) }
            }
            Spacer(Modifier.height(16.dp))
            Text("Syllabus", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = syllabus,
                onValueChange = { syllabus = it },
                modifier = Modifier.fillMaxWidth().height(100.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = themePrimary, unfocusedBorderColor = MaterialTheme.colorScheme.outline, focusedTextColor = MaterialTheme.colorScheme.onSurface, unfocusedTextColor = MaterialTheme.colorScheme.onSurface),
                placeholder = { Text("Modules, topics, or notes...", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                shape = RoundedCornerShape(12.dp)
            )
            Spacer(Modifier.height(24.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { isEditingReminder = false }, modifier = Modifier.weight(1f).height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = getPremiumSurfaceColor()), shape = RoundedCornerShape(12.dp)) {
                    Text("CANCEL", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Black)
                }
                Button(
                    onClick = {
                        val finalType = if (selectedType == "Others") customType.ifBlank { "Task" } else selectedType
                        val newReminder = CourseReminder(
                            id = editingReminderId ?: UUID.randomUUID().toString(),
                            courseCode = course.courseCode,
                            classId = course.classId,
                            type = finalType,
                            date = selectedDate,
                            syllabus = syllabus
                        )
                        val updatedList = allReminders.toMutableList()
                        if (editingReminderId != null) updatedList.removeAll { it.id == editingReminderId }
                        updatedList.add(newReminder)
                        ReminderManager.saveReminders(context, updatedList)
                        onRemindersUpdated(updatedList)
                        isEditingReminder = false
                    },
                    modifier = Modifier.weight(1f).height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = themePrimary), shape = RoundedCornerShape(12.dp)
                ) { Text("SAVE", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Black) }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = course.courseCode.clean(),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    color = themePrimary,
                    modifier = Modifier.clickable { copyTextWithToast(context, "Course Code", course.courseCode) }
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("$attendanceStr%", fontSize = 16.sp, fontWeight = FontWeight.Black, color = attenColor)
                    if (attendance != null) {
                        Box(modifier = Modifier.background(getPremiumSurfaceColor(), RoundedCornerShape(6.dp)).clickable { isViewingAttendance = true }.padding(horizontal = 10.dp, vertical = 4.dp)) {
                            Text("VIEW", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp, fontWeight = FontWeight.Black)
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = course.courseName.clean(),
                fontSize = 24.sp,
                fontWeight = FontWeight.Black,
                color = MaterialTheme.colorScheme.onSurface,
                lineHeight = 28.sp,
                modifier = Modifier.clickable { copyTextWithToast(context, "Course Name", course.courseName) }
            )
            Spacer(Modifier.height(24.dp))
            DetailRow(label = "TIME", value = course.mergedTimeSlot.clean())
            DetailRow(label = "SLOT", value = course.mergedSlot.clean())
            DetailRow(label = "VENUE", value = course.venue.clean())

            ExpandableFacultyRow(facultyName = course.faculty.clean(), vtopClient = vtopClient)

            DetailRow(label = "CLASS ID", value = course.classId.clean())
            Spacer(Modifier.height(24.dp))

            activeReminders.forEach { reminder ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    colors = CardDefaults.cardColors(containerColor = getPremiumSurfaceColor()),
                    border = BorderStroke(1.dp, getPremiumBorderColor()),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    val summary = buildString {
                                        append("${reminder.courseCode} · ${reminder.type} (Due: ${formatReminderDate(reminder.date)})")
                                        if (reminder.syllabus.isNotBlank()) append(" — ${reminder.syllabus}")
                                    }
                                    copyTextWithToast(context, "Reminder", summary)
                                }
                        ) {
                            Text(reminder.type, color = MaterialTheme.colorScheme.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text("Due: ${formatReminderDate(reminder.date)}", color = themePrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            if (reminder.syllabus.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(reminder.syllabus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Row {
                            IconButton(onClick = { editingReminderId = reminder.id; isEditingReminder = true }) {
                                Icon(Icons.Outlined.Edit, "Edit", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = {
                                val updatedList = allReminders.toMutableList().apply { removeAll { it.id == reminder.id } }
                                ReminderManager.saveReminders(context, updatedList)
                                onRemindersUpdated(updatedList)
                            }) {
                                Icon(Icons.Default.DeleteOutline, "Delete", tint = ColorDanger)
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = { editingReminderId = null; isEditingReminder = true },
                modifier = Modifier.height(36.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
                border = BorderStroke(1.dp, getPremiumBorderColor())
            ) {
                Text("+ Add Reminder", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    val context = LocalContext.current
    val isCopyable = value.isNotBlank() && value != "-"
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = isCopyable) { copyTextWithToast(context, label, value) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        Row(
            modifier = Modifier.weight(1f).padding(start = 16.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = value, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, textAlign = TextAlign.End)
            if (isCopyable) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = "Copy $label",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpandableFacultyRow(facultyName: String, vtopClient: VtopClient? = null) {
    var isExpanded by remember { mutableStateOf(false) }
    var showFacultyBottomSheet by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var matchedFaculty by remember { mutableStateOf<FacultyEntity?>(null) }
    var failReason by remember { mutableStateOf<String?>(null) }
    var isLoaded by remember { mutableStateOf(false) }

    LaunchedEffect(isExpanded) {
        if (isExpanded && !isLoaded) {
            try {
                val facultyList = FacultyStorage.loadFaculty(context)
                if (facultyList.isEmpty()) {
                    failReason = "Cache empty. Sync Faculty first."
                } else {
                    val bestMatch = FacultyScraper.matchFaculty(facultyName, facultyList)
                    if (bestMatch != null) {
                        matchedFaculty = bestMatch
                    } else {
                        failReason = "Professor not found in directory."
                    }
                }
            } catch (e: Exception) {
                failReason = "Error loading profile."
            } finally {
                isLoaded = true
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { isExpanded = !isExpanded }.padding(vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(text = "FACULTY", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(start = 16.dp), horizontalArrangement = Arrangement.End) {
                Text(
                    text = facultyName,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.End,
                    maxLines = if (isExpanded) 2 else 1,
                    overflow = TextOverflow.Ellipsis
                )
                Icon(imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp).size(18.dp))
            }
        }
        if (isExpanded) {
            Spacer(modifier = Modifier.height(12.dp))

            if (!isLoaded) {
                Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                }
            } else if (failReason != null) {
                Text(text = failReason!!, fontSize = 14.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            } else if (matchedFaculty != null) {
                val faculty = matchedFaculty!!
                val rawOffice = faculty.office?.takeIf { it.isNotBlank() } ?: "Not Provided"
                val formattedOffice = rawOffice.replace(";", "-")
                val hasValidCabin = formattedOffice != "Not Provided" && formattedOffice != "Not found"

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "Cabin", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formattedOffice,
                            fontSize = 14.sp,
                            color = if (hasValidCabin) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.End,
                            modifier = Modifier.clickable(enabled = hasValidCabin) {
                                copyTextWithToast(context, "Cabin", formattedOffice)
                            }
                        )
                        if (hasValidCabin) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy, contentDescription = "Copy Cabin", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp).clickable {
                                    copyTextWithToast(context, "Cabin", formattedOffice)
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                val rawEmail = faculty.email?.takeIf { it.isNotBlank() } ?: "Not Provided"

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(text = "Email", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = rawEmail, fontSize = 14.sp, color = if (rawEmail.contains("@")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium, textAlign = TextAlign.End,
                            modifier = Modifier.clickable(enabled = rawEmail.contains("@")) {
                                try { context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$rawEmail".toUri())) } catch (_: Exception) {}
                            }
                        )
                        if (rawEmail.contains("@")) {
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy, contentDescription = "Copy Email", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp).clickable {
                                    copyTextWithToast(context, "Email", rawEmail)
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showFacultyBottomSheet = true },
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "View Faculty Profile & Open Hours",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = "Open Faculty Details",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
        }
    }

    if (showFacultyBottomSheet && matchedFaculty != null) {
        val facultySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val sheetBg = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF141414) else Color(0xFFFFFFFF)
        ModalBottomSheet(
            onDismissRequest = { showFacultyBottomSheet = false },
            sheetState = facultySheetState,
            containerColor = sheetBg
        ) {
            FacultyDetailsBottomSheetContent(
                faculty = matchedFaculty!!,
                vtopClient = vtopClient,
                onFacultyUpdated = { updated -> matchedFaculty = updated }
            )
        }
    }
}

@Composable
private fun FacultyDetailsBottomSheetContent(
    faculty: FacultyEntity,
    vtopClient: VtopClient?,
    onFacultyUpdated: (FacultyEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRefreshing by remember { mutableStateOf(false) }
    var isImageEnlarged by remember { mutableStateOf(false) }

    val decodedBitmap = remember(faculty.image) { decodeDataUriBitmap(faculty.image) }
    val formattedOffice = faculty.office?.replace(";", "-")?.trim().orEmpty()
    val hasOffice = formattedOffice.isNotBlank() && formattedOffice != "-"
    val email = faculty.email?.trim().orEmpty()
    val hasEmail = email.contains("@")
    val mobile = faculty.mobileNumber?.trim().orEmpty()
    val hasMobile = mobile.any { it.isDigit() }
    val intercom = faculty.intercom?.trim().orEmpty()
    val hasIntercom = intercom.any { it.isDigit() }
    val schoolName = faculty.school?.trim().orEmpty()
    val designation = faculty.designation?.trim().orEmpty()
    val openHours = faculty.openHours.orEmpty()

    fun refreshFromVtop() {
        val client = vtopClient ?: SessionManager.getSyncClient()
        if (client == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isRefreshing) return
        isRefreshing = true
        scope.launch {
            try {
                val details = FacultyScraper.fetchDetails(client, faculty.id, forceRefresh = true)
                if (details != null) {
                    val ts = System.currentTimeMillis()
                    val updated = faculty.copy(
                        designation = details.designation?.takeIf { it.isNotBlank() } ?: faculty.designation,
                        department = details.department?.takeIf { it.isNotBlank() } ?: faculty.department,
                        school = details.school?.takeIf { it.isNotBlank() } ?: faculty.school,
                        email = details.email?.takeIf { it.isNotBlank() } ?: faculty.email,
                        office = details.office?.takeIf { it.isNotBlank() } ?: faculty.office,
                        research = details.research?.takeIf { it.isNotBlank() } ?: faculty.research,
                        image = details.image?.takeIf { it.isNotBlank() } ?: faculty.image,
                        openHours = details.openHours.takeIf { it.isNotEmpty() } ?: faculty.openHours,
                        mobileNumber = details.mobileNumber?.takeIf { it.isNotBlank() } ?: faculty.mobileNumber,
                        intercom = details.intercom?.takeIf { it.isNotBlank() } ?: faculty.intercom,
                        cachedAt = ts
                    )
                    val list = FacultyStorage.loadFaculty(context)
                    if (list.isNotEmpty()) {
                        FacultyStorage.saveFaculty(context, list.map { if (it.id == updated.id) updated else it })
                    }
                    context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
                        .edit()
                        .putLong("FACULTY_DETAIL_TS_${updated.id}", ts)
                        .apply()
                    onFacultyUpdated(updated)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Faculty details updated", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Unable to fetch details from VTOP", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(context, e.message ?: "Refresh failed", Toast.LENGTH_SHORT).show()
                }
            } finally {
                isRefreshing = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 32.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero Card: Circular PFP (tap to enlarge like WhatsApp) + Name + Designation + School + Cabin Pill
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .border(1.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                            .clickable(enabled = decodedBitmap != null || !faculty.image.isNullOrBlank()) {
                                isImageEnlarged = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (decodedBitmap != null) {
                            Image(
                                bitmap = decodedBitmap,
                                contentDescription = faculty.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (!faculty.image.isNullOrBlank()) {
                            AsyncImage(
                                model = faculty.image,
                                contentDescription = faculty.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Person,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = faculty.name,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.clickable { copyTextWithToast(context, "Faculty Name", faculty.name) }
                        )
                        if (designation.isNotBlank()) {
                            Text(
                                text = designation,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable { copyTextWithToast(context, "Designation", designation) }
                            )
                        }
                        if (schoolName.isNotBlank()) {
                            Text(
                                text = schoolName,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                modifier = Modifier.clickable { copyTextWithToast(context, "School", schoolName) }
                            )
                        }
                    }
                }

                if (hasOffice) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { copyTextWithToast(context, "Cabin", formattedOffice) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.LocationOn,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Cabin $formattedOffice",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = "Copy Cabin",
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }

        // Email Row (mailto: + Copy)
        if (hasEmail) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        try {
                            context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$email".toUri()))
                        } catch (_: Exception) {
                            copyTextWithToast(context, "Email", email)
                        }
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Email,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = email,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Email",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { copyTextWithToast(context, "Email", email) }) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy Email",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Mobile / Intercom Row (tel: + Copy)
        if (hasMobile || hasIntercom) {
            val dialTarget = if (hasMobile) mobile else intercom
            val subLabel = if (hasMobile) "Mobile" else "Intercom"
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        try {
                            val cleanTel = dialTarget.filter { it.isDigit() || it == '+' }
                            context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$cleanTel".toUri()))
                        } catch (_: Exception) {
                            copyTextWithToast(context, subLabel, dialTarget)
                        }
                    }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Call,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = dialTarget,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subLabel,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { copyTextWithToast(context, subLabel, dialTarget) }) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "Copy $subLabel",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        // Open Hours Section
        if (openHours.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Open hours",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                openHours.forEach { oh ->
                    val dayFormatted = oh.day.lowercase(Locale.ENGLISH).replaceFirstChar { it.uppercase() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { copyTextWithToast(context, dayFormatted, "$dayFormatted: ${oh.time}") }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = dayFormatted,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = oh.time,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

        // Footer: Cache Age + Refresh Action
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = formatRelativeCacheAge(faculty.cachedAt),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.width(14.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = !isRefreshing) { refreshFromVtop() }
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (isRefreshing) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Faculty Details",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "Refresh",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }

    // WhatsApp-style Tap-to-Enlarge PFP Overlay (tapping empty backdrop returns to normal)
    if (isImageEnlarged) {
        val scaleAnim by animateFloatAsState(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
            label = "pfpZoom"
        )
        Dialog(
            onDismissRequest = { isImageEnlarged = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.82f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { isImageEnlarged = false },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.78f)
                        .aspectRatio(1f)
                        .scale(scaleAnim)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .border(2.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { /* Consume tap on photo itself so only outside taps dismiss */ },
                    contentAlignment = Alignment.Center
                ) {
                    if (decodedBitmap != null) {
                        Image(
                            bitmap = decodedBitmap,
                            contentDescription = faculty.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else if (!faculty.image.isNullOrBlank()) {
                        AsyncImage(
                            model = faculty.image,
                            contentDescription = faculty.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun WeekendSeparator(day: String, date: Int, alpha: Float) {
    Row(modifier = Modifier.fillMaxWidth().alpha(alpha).padding(vertical = 8.dp, horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.weight(1f).height(1.dp).background(getPremiumBorderColor()))
        Text("$day $date".uppercase(), fontSize = 8.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
        Box(modifier = Modifier.weight(1f).height(1.dp).background(getPremiumBorderColor()))
    }
}