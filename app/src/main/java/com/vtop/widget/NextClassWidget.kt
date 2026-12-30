@file:SuppressLint("RestrictedApi")
@file:Suppress("SpellCheckingInspection")

package com.vtop.widget

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.color.ColorProvider
import androidx.glance.layout.*
import androidx.glance.text.*
import androidx.glance.unit.ColorProvider as GlanceColorProvider
import com.vtop.R
import com.vtop.core.CourseReminder
import com.vtop.core.ReminderManager
import com.vtop.core.SemesterRepository
import com.vtop.models.AttendanceModel
import com.vtop.models.ExamScheduleModel
import com.vtop.sync.CalendarSync
import com.vtop.ui.screens.main.ProcessedCourse
import com.vtop.ui.screens.main.processAndMergeCourses
import com.vtop.utils.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

class NextClassWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextClassWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.vtop.widget.SMART_TICK" ||
            intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
            intent.action == Intent.ACTION_BOOT_COMPLETED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    NextClassWidget().updateAll(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

private fun Any?.toSafeString(): String = this?.toString() ?: ""

private data class WidgetAttendanceBadge(
    val percentageText: String,
    val statusText: String,
    val isSafe: Boolean,
    val isBorderline: Boolean
)

private fun isSameComponentGroup(a: String?, b: String?): Boolean =
    com.vtop.core.AllRepo.isSameComponentGroup(a, b)

private fun resolveAttendanceBadge(
    course: ProcessedCourse,
    attendanceList: List<AttendanceModel>
): WidgetAttendanceBadge? {
    if (attendanceList.isEmpty()) return null

    val normClassId = course.classId.trim()
    val normCode = course.courseCode.trim()

    val matched = attendanceList.firstOrNull {
        normClassId.isNotEmpty() && normClassId != "N/A" && it.classId.trim().equals(normClassId, ignoreCase = true)
    } ?: attendanceList.firstOrNull {
        it.courseCode.trim().equals(normCode, ignoreCase = true) && isSameComponentGroup(it.courseType, course.courseType)
    } ?: attendanceList.firstOrNull {
        it.courseCode.trim().equals(normCode, ignoreCase = true)
    } ?: return null

    val scrapedPctText = matched.attendancePercentage.trim()
    val rawPct = scrapedPctText.replace("%", "").trim().toDoubleOrNull() ?: return null
    val pctFormatted = if (scrapedPctText.contains("%")) scrapedPctText else "${scrapedPctText}%"

    val attended = matched.attendedClasses.trim().toDoubleOrNull()
    val total = matched.totalClasses.trim().toDoubleOrNull()

    if (attended != null && total != null && total > 0.0) {
        return if (rawPct >= 75.0) {
            val safeSkips = floor((attended / 0.75) - total).toInt().coerceAtLeast(0)
            WidgetAttendanceBadge(
                percentageText = pctFormatted,
                statusText = if (safeSkips > 0) "Skip $safeSkips" else "Skip 0",
                isSafe = true,
                isBorderline = safeSkips == 0
            )
        } else {
            val needed = ceil((3.0 * total) - (4.0 * attended)).toInt().coerceAtLeast(1)
            WidgetAttendanceBadge(
                percentageText = pctFormatted,
                statusText = "Attend $needed",
                isSafe = false,
                isBorderline = false
            )
        }
    }

    return WidgetAttendanceBadge(
        percentageText = pctFormatted,
        statusText = if (rawPct >= 75.0) "Safe" else "Low",
        isSafe = rawPct >= 75.0,
        isBorderline = rawPct in 75.0..77.0
    )
}

private fun formatCountdownSuffix(targetMs: Long, nowMs: Long): String {
    val diffMins = ((targetMs - nowMs) / 60_000L).toInt()
    if (diffMins <= 0) return ""
    return if (diffMins < 60) {
        " · in ${diffMins}m"
    } else {
        val hrs = diffMins / 60
        val rem = diffMins % 60
        if (rem == 0) " · in ${hrs}h" else " · in ${hrs}h ${rem}m"
    }
}

class NextClassWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    private fun isDateMatching(dateStr: String?, targetCal: Calendar): Boolean {
        if (dateStr.isNullOrBlank()) return false
        val formats = listOf("dd-MMM-yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy", "MMM dd, yyyy")
        for (format in formats) {
            try {
                val d = SimpleDateFormat(format, Locale.ENGLISH).parse(dateStr.trim())
                if (d != null) {
                    val c = Calendar.getInstance().apply { time = d }
                    return c.get(Calendar.YEAR) == targetCal.get(Calendar.YEAR) &&
                            c.get(Calendar.DAY_OF_YEAR) == targetCal.get(Calendar.DAY_OF_YEAR)
                }
            } catch (_: Exception) {}
        }
        return false
    }

    private fun parseTimeRangeToMillis(timeStr: String, isExam: Boolean = false): Pair<Long, Long>? {
        if (timeStr.isBlank() || timeStr == "-") return null
        val parts = timeStr.split("-")
        val startStr = parts[0].trim()
        val endStr = parts.getOrNull(1)?.trim()?.ifEmpty { startStr } ?: startStr

        return try {
            val is12HourStart = startStr.contains(Regex("[a-zA-Z]"))
            val sdfStart = SimpleDateFormat(if (is12HourStart) "hh:mm a" else "HH:mm", Locale.ENGLISH)
            val startCal = Calendar.getInstance().apply { time = sdfStart.parse(startStr)!! }
            val startMs = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, startCal.get(Calendar.HOUR_OF_DAY))
                set(Calendar.MINUTE, startCal.get(Calendar.MINUTE))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val is12HourEnd = endStr.contains(Regex("[a-zA-Z]"))
            val sdfEnd = SimpleDateFormat(if (is12HourEnd) "hh:mm a" else "HH:mm", Locale.ENGLISH)
            val endCal = Calendar.getInstance().apply { time = sdfEnd.parse(endStr)!! }
            if (!timeStr.contains("-") && isExam) endCal.add(Calendar.HOUR_OF_DAY, 2)

            val endMs = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, endCal.get(Calendar.HOUR_OF_DAY))
                set(Calendar.MINUTE, endCal.get(Calendar.MINUTE))
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            Pair(startMs, endMs)
        } catch (_: Exception) { null }
    }

    private fun scheduleSmartAlarm(context: Context, nextTimeMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        val intent = Intent(context, NextClassWidgetReceiver::class.java).apply {
            action = "com.vtop.widget.SMART_TICK"
        }
        val pendingIntent = android.app.PendingIntent.getBroadcast(
            context, 0, intent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.setWindow(
                android.app.AlarmManager.RTC,
                nextTimeMillis,
                60_000L,
                pendingIntent
            )
        } catch (_: Exception) {
            alarmManager.set(android.app.AlarmManager.RTC, nextTimeMillis, pendingIntent)
        }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        try {
            val timetable = Vault.getTimetable(context)
            val attendanceList = Vault.getAttendance(context)
            val exams: List<ExamScheduleModel> = Vault.getExamSchedule(context)
            val reminders = ReminderManager.loadReminders(context)

            val now = System.currentTimeMillis()
            val cal = Calendar.getInstance()
            val eventTimes = mutableListOf<Long>()

            val midnightCal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
            }
            eventTimes.add(midnightCal.timeInMillis)

            val bunkCache = CalendarSync.parseAcademicTimeline(context)
            val selectedSemInfo = Vault.getSelectedSemester(context)
            val semId = selectedSemInfo[0]
            val semName = selectedSemInfo[1].takeIf { it.isNotBlank() } ?: "Current Semester"

            val calendarEvents = Vault.getAcademicCalendar(context, semId)
            val holidaysMap = calendarEvents.associate { it.date to it.particulars }

            val todayHoliday = run {
                val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(cal.time)
                holidaysMap[dateStr] ?: run {
                    val match = bunkCache.blockedDates.entries.find {
                        it.key.get(Calendar.DAY_OF_YEAR) == cal.get(Calendar.DAY_OF_YEAR) &&
                                it.key.get(Calendar.YEAR) == cal.get(Calendar.YEAR)
                    }
                    match?.value
                }
            }

            var semesterEnded = SemesterRepository.isSemesterCompleted.value
            if (!semesterEnded && bunkCache.lastInstructionalDay.isNotEmpty() && exams.isEmpty()) {
                try {
                    val endMs = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).parse(bunkCache.lastInstructionalDay)?.time ?: 0L
                    if (cal.timeInMillis > endMs + 86400000L) semesterEnded = true
                } catch (_: Exception) {}
            }

            val preCommencementDate: String? = run {
                val sdfParse = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
                val sdfKey = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)

                val firstInstructional = calendarEvents
                    .filter {
                        val p = it.particulars
                        p.contains("First Instructional Day", ignoreCase = true) ||
                                p.contains("Commencement", ignoreCase = true)
                    }
                    .mapNotNull { runCatching { sdfParse.parse(it.date.trim()) }.getOrNull() }
                    .minOrNull()

                val earliestInstructional = firstInstructional ?: calendarEvents
                    .filter {
                        val p = it.particulars
                        p.contains("Instructional Day", ignoreCase = true) &&
                                !p.contains("No Instructional", ignoreCase = true) &&
                                !p.contains("Non Instructional", ignoreCase = true)
                    }
                    .mapNotNull { runCatching { sdfParse.parse(it.date.trim()) }.getOrNull() }
                    .minOrNull()

                val earliestDate = earliestInstructional ?: timetable?.courseStartDates?.values
                    ?.mapNotNull { runCatching { sdfParse.parse(it.trim()) }.getOrNull() }
                    ?.minOrNull()

                val commencementDateStr = earliestDate?.let { sdfKey.format(it) }
                val todayStrKey = sdfKey.format(cal.time)

                if (commencementDateStr != null && todayStrKey < commencementDateStr) {
                    SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(earliestDate)
                } else null
            }

            val sharedPrefs = context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
            val mergeLabs = sharedPrefs.getBoolean("MERGE_LABS", true)

            var finalExam: ExamScheduleModel? = null
            var secondExam: ExamScheduleModel? = null
            var finalCourse: ProcessedCourse? = null

            val todayExams = exams.filter { isDateMatching(it.examDate, cal) }
            val validExams = mutableListOf<Pair<ExamScheduleModel, Pair<Long, Long>>>()
            for (exam in todayExams) {
                val timeStr = exam.examTime.toSafeString().trim().ifEmpty { exam.reportingTime.toSafeString().trim() }
                val parsed = parseTimeRangeToMillis(timeStr, isExam = true)
                if (parsed != null) {
                    validExams.add(Pair(exam, parsed))
                    eventTimes.add(parsed.first)
                    eventTimes.add(parsed.second)

                    val examStr = exam.toString().uppercase()
                    val releaseCal = Calendar.getInstance().apply { timeInMillis = parsed.first }
                    if (examStr.contains("CAT2")) {
                        releaseCal.set(Calendar.HOUR_OF_DAY, 12)
                        releaseCal.set(Calendar.MINUTE, 1)
                    } else {
                        releaseCal.set(Calendar.HOUR_OF_DAY, 7)
                        releaseCal.set(Calendar.MINUTE, 1)
                    }
                    releaseCal.set(Calendar.SECOND, 0)
                    releaseCal.set(Calendar.MILLISECOND, 0)

                    eventTimes.add(releaseCal.timeInMillis)
                }
            }

            var candidateExamIndex = -1
            for (i in validExams.indices) {
                if (validExams[i].second.second > now) {
                    candidateExamIndex = i
                    break
                }
            }

            if (candidateExamIndex != -1) {
                finalExam = validExams[candidateExamIndex].first
                if (candidateExamIndex + 1 < validExams.size) {
                    secondExam = validExams[candidateExamIndex + 1].first
                }
            }

            if (preCommencementDate == null && todayExams.isEmpty() && todayHoliday == null) {
                val todayStr = SimpleDateFormat("EEEE", Locale.getDefault()).format(cal.time)
                val todayCourses = processAndMergeCourses(timetable?.scheduleMap?.get(todayStr) ?: emptyList(), mergeLabs)

                val validCourses = mutableListOf<Pair<ProcessedCourse, Pair<Long, Long>>>()
                for (course in todayCourses) {
                    val parsed = parseTimeRangeToMillis(course.mergedTimeSlot)
                    if (parsed != null) {
                        validCourses.add(Pair(course, parsed))
                        eventTimes.add(parsed.first)
                        eventTimes.add(parsed.second)
                        eventTimes.add(parsed.first - (35 * 60 * 1000L))
                    }
                }

                var candidateIndex = -1
                for (i in validCourses.indices) {
                    if (validCourses[i].second.second > now) {
                        candidateIndex = i
                        break
                    }
                }

                if (candidateIndex != -1) {
                    finalCourse = validCourses[candidateIndex].first
                    if (candidateIndex + 1 < validCourses.size) {
                        val nextCoursePair = validCourses[candidateIndex + 1]
                        val nextStartMs = nextCoursePair.second.first
                        if (nextStartMs - now in 0..(35 * 60 * 1000L)) {
                            finalCourse = nextCoursePair.first
                        }
                    }
                }
            }

            val nextAlarm = eventTimes.filter { it > now }.minOrNull() ?: midnightCal.timeInMillis
            scheduleSmartAlarm(context, nextAlarm)

            val displayExam = finalExam
            val displayCourse = finalCourse
            val todayFormattedDate = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(cal.time)
            val totalCourses = timetable?.scheduleMap?.values
                ?.flatten()
                ?.map { it.courseCode }
                ?.distinct()
                ?.size ?: 0

            provideContent {
                val launchIntent = Intent().apply {
                    component = ComponentName(context.packageName, "com.vtop.ui.MainActivity")
                    action = "com.vtop.action.TIMETABLE"
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }

                val widgetBg = ColorProvider(day = Color(0xFFF4F4F5), night = Color(0xFF141414))
                val borderColor = ColorProvider(day = Color(0xFF000000), night = Color(0xFF000000))

                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(borderColor)
                        .cornerRadius(24.dp)
                        .padding(2.dp)
                ) {
                    Box(
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .background(widgetBg)
                            .cornerRadius(22.dp)
                            .clickable(actionStartActivity(launchIntent))
                            .padding(18.dp)
                    ) {
                        when {
                            semesterEnded -> CompletedWidgetContent(semName)
                            preCommencementDate != null -> PreCommencementWidgetContent(
                                semName = semName,
                                commencementDate = preCommencementDate,
                                courseCount = totalCourses
                            )
                            displayExam != null -> ExamWidgetContent(context, displayExam, secondExam)
                            displayCourse != null -> {
                                val activeReminder = reminders.find { it.classId == displayCourse.classId }
                                val attendanceBadge = resolveAttendanceBadge(displayCourse, attendanceList)
                                ClassWidgetContent(context, displayCourse, activeReminder, attendanceBadge)
                            }
                            todayHoliday != null && !todayHoliday.lowercase(Locale.getDefault()).contains("exam") ->
                                HolidayWidgetContent(todayHoliday)
                            todayExams.isNotEmpty() -> EmptyWidgetContent("No more exams today", todayFormattedDate)
                            else -> EmptyWidgetContent("No more classes today", todayFormattedDate)
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            provideContent {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .background(ColorProvider(day = Color.White, night = Color.White))
                        .padding(8.dp)
                ) {
                    Text(
                        text = "Crash: ${e.javaClass.simpleName}\nMsg: ${e.message.toSafeString()}",
                        style = TextStyle(
                            color = ColorProvider(day = Color.Red, night = Color.Red),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun StatusDot(color: GlanceColorProvider) {
        Box(
            modifier = GlanceModifier
                .size(8.dp)
                .background(color)
                .cornerRadius(99.dp)
        ) {}
    }

    @Composable
    private fun StatusIcon(resId: Int, tint: GlanceColorProvider, sizeDp: Int = 14) {
        Image(
            provider = ImageProvider(resId),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = GlanceModifier.size(sizeDp.dp)
        )
    }

    @Composable
    private fun MetaPill(text: String, leadingIconRes: Int? = null) {
        val pillBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1E1E21))
        val pillBorder = ColorProvider(day = Color(0xFFE4E4E7), night = Color(0xFF2C2C30))
        val pillText = ColorProvider(day = Color(0xFF18181B), night = Color(0xFFE4E4E7))
        val pillIcon = ColorProvider(day = Color(0xFF71717A), night = Color(0xFFA1A1AA))

        Box(
            modifier = GlanceModifier
                .background(pillBorder)
                .cornerRadius(99.dp)
                .padding(1.dp)
        ) {
            Row(
                modifier = GlanceModifier
                    .background(pillBg)
                    .cornerRadius(99.dp)
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIconRes != null) {
                    StatusIcon(leadingIconRes, pillIcon, sizeDp = 13)
                    Spacer(modifier = GlanceModifier.width(6.dp))
                }
                Text(
                    text = text,
                    style = TextStyle(color = pillText, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun HolidayWidgetContent(holidayName: String) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val accent = ColorProvider(day = Color(0xFF0284C7), night = Color(0xFF38BDF8))
        val cleanedName = Regex("\\((.*?)\\)").find(holidayName)?.groupValues?.get(1) ?: holidayName

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusIcon(R.drawable.ic_widget_calendar, accent)
                Spacer(modifier = GlanceModifier.width(7.dp))
                Text(
                    text = "HOLIDAY",
                    style = TextStyle(color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = cleanedName.trim(),
                style = TextStyle(color = textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                maxLines = 2
            )

            Spacer(modifier = GlanceModifier.defaultWeight())
        }
    }

    @Composable
    private fun PreCommencementWidgetContent(
        semName: String,
        commencementDate: String,
        courseCount: Int
    ) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val accent = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusIcon(R.drawable.ic_widget_clock, accent)
                Spacer(modifier = GlanceModifier.width(7.dp))
                Text(
                    text = "PRE-COMMENCEMENT",
                    style = TextStyle(color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = semName,
                style = TextStyle(color = textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                maxLines = 2
            )
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = "Timetable synced & ready for day one",
                style = TextStyle(color = textSecondary, fontSize = 13.sp),
                maxLines = 1
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            val pillText = if (courseCount > 0) {
                "Starts $commencementDate · $courseCount courses"
            } else {
                "Starts $commencementDate"
            }
            MetaPill(pillText)
        }
    }

    @Composable
    private fun CompletedWidgetContent(semName: String) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val accent = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusIcon(R.drawable.ic_widget_check, accent)
                Spacer(modifier = GlanceModifier.width(6.dp))
                Text(
                    text = "COMPLETED",
                    style = TextStyle(color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = "Semester Ended",
                style = TextStyle(color = textPrimary, fontSize = 24.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = "All classes & final exams wrapped",
                style = TextStyle(color = textSecondary, fontSize = 13.sp),
                maxLines = 1
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            MetaPill("$semName · Enjoy the break")
        }
    }

    @Composable
    private fun ExamWidgetContent(context: Context, exam: ExamScheduleModel, secondExam: ExamScheduleModel?) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val purpleAccent = ColorProvider(day = Color(0xFF7C3AED), night = Color(0xFFA78BFA))
        val purpleDot = ColorProvider(day = Color(0xFF7C3AED), night = Color(0xFF8B5CF6))
        val purpleBg = ColorProvider(day = Color(0xFFEDE9FE), night = Color(0xFF2E1065))
        val purpleText = ColorProvider(day = Color(0xFF5B21B6), night = Color(0xFFC4B5FD))
        val rowBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1A1A1D))

        val timeStr = exam.examTime.toSafeString().trim().ifEmpty { exam.reportingTime.toSafeString().trim() }
        val parsedTimes = parseTimeRangeToMillis(timeStr, isExam = true)
        val now = System.currentTimeMillis()
        val isOngoing = parsedTimes != null && now >= parsedTimes.first && now < parsedTimes.second

        val statusLabel = when {
            isOngoing -> "EXAM LIVE NOW"
            parsedTimes != null -> "EXAM TODAY${formatCountdownSuffix(parsedTimes.first, now)}"
            else -> "EXAM TODAY"
        }

        val cleanLoc = exam.seatLocation.toSafeString().trim()
        val cleanSeat = exam.seatNumber.toSafeString().trim()
        val seatDisplay = if (cleanLoc.isNotEmpty() && cleanSeat.isNotEmpty()) "$cleanLoc-$cleanSeat" else cleanLoc.ifEmpty { cleanSeat }
        val reportingTime = exam.reportingTime.toSafeString().trim()
        val startTimeFmt = formatDisplayTime(context, timeStr)
        val endTimeFmt = formatDisplayTime(context, timeStr, getEnd = true)

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = GlanceModifier.defaultWeight(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusDot(purpleDot)
                    Spacer(modifier = GlanceModifier.width(7.dp))
                    Text(
                        text = statusLabel,
                        style = TextStyle(color = purpleAccent, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }

                if (reportingTime.isNotEmpty() && !isOngoing) {
                    Box(
                        modifier = GlanceModifier
                            .background(purpleBg)
                            .cornerRadius(99.dp)
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "Report ${formatDisplayTime(context, reportingTime)}",
                            style = TextStyle(color = purpleText, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1
                        )
                    }
                }
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = exam.courseCode.toSafeString().uppercase(Locale.ENGLISH),
                style = TextStyle(color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = exam.courseTitle.toSafeString(),
                style = TextStyle(color = textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold),
                maxLines = 2
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            val venuePart = exam.venue.toSafeString().ifBlank { "Venue TBA" }
            val seatPart = if (seatDisplay.isNotEmpty()) " ($seatDisplay)" else ""
            MetaPill(
                text = "$venuePart$seatPart · $startTimeFmt – $endTimeFmt",
                leadingIconRes = R.drawable.ic_widget_map_pin
            )

            if (secondExam != null) {
                Spacer(modifier = GlanceModifier.height(8.dp))
                val time2 = secondExam.examTime.toSafeString().trim().ifEmpty { secondExam.reportingTime.toSafeString().trim() }
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .background(rowBg)
                        .cornerRadius(12.dp)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "NEXT  ${secondExam.courseCode.toSafeString()}",
                        style = TextStyle(color = textPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = GlanceModifier.defaultWeight()
                    )
                    Text(
                        text = "${secondExam.venue.toSafeString().ifBlank { "TBA" }} · ${formatDisplayTime(context, time2)}",
                        style = TextStyle(color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    private fun ClassWidgetContent(
        context: Context,
        course: ProcessedCourse,
        reminder: CourseReminder?,
        attendanceBadge: WidgetAttendanceBadge?
    ) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val reminderColor = ColorProvider(day = Color(0xFF3F3F46), night = Color(0xFFD4D4D8))
        val bellTint = ColorProvider(day = Color(0xFFD97706), night = Color(0xFFFBBF24))
        val liveGreen = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))
        val liveDot = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF22C55E))
        val neutralStatus = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))

        val attBg = when {
            attendanceBadge == null -> ColorProvider(day = Color.Transparent, night = Color.Transparent)
            !attendanceBadge.isSafe -> ColorProvider(day = Color(0xFFFEE2E2), night = Color(0xFF450A0A))
            attendanceBadge.isBorderline -> ColorProvider(day = Color(0xFFFEF3C7), night = Color(0xFF451A03))
            else -> ColorProvider(day = Color(0xFFDCFCE7), night = Color(0xFF052E16))
        }

        val attTextColor = when {
            attendanceBadge == null -> ColorProvider(day = Color.Transparent, night = Color.Transparent)
            !attendanceBadge.isSafe -> ColorProvider(day = Color(0xFFDC2626), night = Color(0xFFF87171))
            attendanceBadge.isBorderline -> ColorProvider(day = Color(0xFFB45309), night = Color(0xFFFBBF24))
            else -> ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))
        }

        val sdfFullDate = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
        val todayDateStr = sdfFullDate.format(Calendar.getInstance().time)
        val displayDate = if (reminder != null && reminder.date != todayDateStr) {
            try {
                val parsed = sdfFullDate.parse(reminder.date)
                if (parsed != null) SimpleDateFormat("d MMM", Locale.ENGLISH).format(parsed) else reminder.date
            } catch (_: Exception) { reminder.date }
        } else "today"

        val parsedTimes = parseTimeRangeToMillis(course.mergedTimeSlot)
        val now = System.currentTimeMillis()
        val isOngoing = parsedTimes != null && now >= parsedTimes.first && now < parsedTimes.second

        val statusLabel = when {
            isOngoing -> "LIVE NOW"
            parsedTimes != null -> "NEXT CLASS${formatCountdownSuffix(parsedTimes.first, now)}"
            else -> "NEXT CLASS"
        }

        val startFmt = formatDisplayTime(context, course.mergedTimeSlot)
        val endFmt = formatDisplayTime(context, course.mergedTimeSlot, getEnd = true)

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isOngoing) {
                    StatusDot(liveDot)
                } else {
                    StatusIcon(R.drawable.ic_widget_clock, neutralStatus)
                }
                Spacer(modifier = GlanceModifier.width(7.dp))
                Text(
                    text = statusLabel,
                    style = TextStyle(
                        color = if (isOngoing) liveGreen else neutralStatus,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = "${course.courseCode.toSafeString()} · ${course.mergedSlot.toSafeString()}",
                style = TextStyle(color = textSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(4.dp))
            Text(
                text = course.courseName.toSafeString(),
                style = TextStyle(color = textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold),
                maxLines = 2
            )

            if (reminder != null) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                val remDetail = reminder.syllabus.takeIf { it.isNotBlank() }?.let { " — $it" } ?: ""
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusIcon(R.drawable.ic_widget_bell, bellTint, sizeDp = 13)
                    Spacer(modifier = GlanceModifier.width(6.dp))
                    Text(
                        text = "${reminder.type} $displayDate$remDetail",
                        style = TextStyle(color = reminderColor, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            MetaPill(
                text = "${course.venue.toSafeString().ifBlank { "TBA" }} · $startFmt – $endFmt",
                leadingIconRes = R.drawable.ic_widget_map_pin
            )

            if (attendanceBadge != null) {
                Spacer(modifier = GlanceModifier.height(8.dp))
                Box(
                    modifier = GlanceModifier
                        .background(attBg)
                        .cornerRadius(99.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "${attendanceBadge.percentageText} · ${attendanceBadge.statusText}",
                        style = TextStyle(color = attTextColor, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    private fun EmptyWidgetContent(message: String, dateLabel: String) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val accent = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusIcon(R.drawable.ic_widget_clock, accent)
                Spacer(modifier = GlanceModifier.width(7.dp))
                Text(
                    text = "ALL CLEAR",
                    style = TextStyle(color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = message,
                style = TextStyle(color = textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold),
                maxLines = 2
            )
            Spacer(modifier = GlanceModifier.height(6.dp))
            Text(
                text = "Nothing left on today's schedule",
                style = TextStyle(color = textSecondary, fontSize = 13.sp),
                maxLines = 1
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            MetaPill(dateLabel)
        }
    }

    private fun formatDisplayTime(context: Context, timeSlot: String?, getEnd: Boolean = false): String {
        val safeTimeSlot = timeSlot.toSafeString()
        if (safeTimeSlot.isEmpty()) return ""
        val parts = safeTimeSlot.split("-")
        val targetStr = if (getEnd) (parts.getOrNull(1)?.trim()?.ifEmpty { parts[0].trim() } ?: parts[0].trim()) else parts[0].trim()

        return try {
            val inputFormat = SimpleDateFormat(if (targetStr.contains(Regex("[a-zA-Z]"))) "hh:mm a" else "HH:mm", Locale.ENGLISH)
            val date = inputFormat.parse(targetStr) ?: return targetStr
            val is24Hour = DateFormat.is24HourFormat(context)
            val cal = Calendar.getInstance().apply { time = date }

            if (is24Hour) {
                val h24 = cal.get(Calendar.HOUR_OF_DAY)
                val m = cal.get(Calendar.MINUTE)
                if (m == 0) "$h24:00" else String.format(Locale.getDefault(), "%d:%02d", h24, m)
            } else {
                val h12 = cal.get(Calendar.HOUR)
                val m = cal.get(Calendar.MINUTE)
                val amPm = if (cal.get(Calendar.AM_PM) == Calendar.AM) "AM" else "PM"
                val displayHour = if (h12 == 0) 12 else h12
                if (m == 0) "${displayHour}${amPm}" else String.format(Locale.getDefault(), "%d:%02d%s", displayHour, m, amPm)
            }
        } catch (_: Exception) { targetStr }
    }
}