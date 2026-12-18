@file:SuppressLint("RestrictedApi")
@file:Suppress("SpellCheckingInspection")

package com.vtop.widget

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import com.vtop.models.OutingModel
import com.vtop.utils.AppShortcuts
import com.vtop.utils.OutpassCacheManager
import com.vtop.utils.Vault
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class OutingTrackerWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = OutingTrackerWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == "com.vtop.widget.OUTING_SMART_TICK" ||
            intent.action == Intent.ACTION_TIME_CHANGED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED ||
            intent.action == Intent.ACTION_BOOT_COMPLETED
        ) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    OutingTrackerWidget().updateAll(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}

private data class OutingWindowMillis(
    val leaveMillis: Long,
    val returnMillis: Long
)

private fun parseOutingDateOnlyMillis(dateStr: String?): Long? {
    if (dateStr.isNullOrBlank()) return null
    val cleanDate = dateStr.trim().substringBefore(" ")
    return try {
        val inFmt = if (cleanDate.contains("-") && cleanDate.split("-")[0].length == 4) "yyyy-MM-dd" else "dd-MMM-yyyy"
        SimpleDateFormat(inFmt, Locale.ENGLISH).parse(cleanDate)?.time
    } catch (_: Exception) {
        null
    }
}

private fun parseOutingWindow(outing: OutingModel): OutingWindowMillis? {
    return try {
        val isWeekend = outing.type.equals("WEEKEND", ignoreCase = true)
        val cleanOutD = outing.fromDate.trim().substringBefore(" ")
        val cleanInD = (if (isWeekend) outing.fromDate else outing.toDate).trim().substringBefore(" ")
        val dateFmt = if (cleanOutD.contains("-") && cleanOutD.split("-")[0].length == 4) "yyyy-MM-dd" else "dd-MMM-yyyy"
        val sdf = SimpleDateFormat("$dateFmt hh:mm a", Locale.ENGLISH)

        val leaveStr: String
        val returnStr: String
        if (isWeekend) {
            val parts = outing.fromTime.split("-")
            val t1 = parts.getOrNull(0)?.trim() ?: return null
            val t2 = parts.getOrNull(1)?.trim() ?: return null
            leaveStr = "$cleanOutD $t1"
            returnStr = "$cleanOutD $t2"
        } else {
            leaveStr = "$cleanOutD ${outing.fromTime.replace("-", "").trim()}"
            returnStr = "$cleanInD ${outing.toTime.replace("-", "").trim()}"
        }

        val leaveMs = sdf.parse(leaveStr)?.time ?: return null
        val returnMs = sdf.parse(returnStr)?.time ?: return null
        OutingWindowMillis(leaveMillis = leaveMs, returnMillis = returnMs)
    } catch (_: Exception) {
        val startDay = parseOutingDateOnlyMillis(outing.fromDate) ?: return null
        val endDayRaw = parseOutingDateOnlyMillis(
            if (outing.type.equals("WEEKEND", ignoreCase = true)) outing.fromDate else outing.toDate
        ) ?: startDay
        val endOfDay = Calendar.getInstance().apply {
            timeInMillis = endDayRaw
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
        }.timeInMillis
        OutingWindowMillis(leaveMillis = startDay, returnMillis = endOfDay)
    }
}

private fun formatShortOutingDate(dateStr: String?): String {
    if (dateStr.isNullOrBlank()) return "--"
    val cleanDate = dateStr.trim().substringBefore(" ")
    return try {
        val isDashed = cleanDate.contains("-") && cleanDate.split("-")[0].length == 4
        val inFmt = if (isDashed) "yyyy-MM-dd" else "dd-MMM-yyyy"
        val d = SimpleDateFormat(inFmt, Locale.ENGLISH).parse(cleanDate)
        if (d != null) SimpleDateFormat("dd MMM", Locale.ENGLISH).format(d) else cleanDate
    } catch (_: Exception) {
        cleanDate
    }
}

private fun String.toWidgetTitleCase(): String {
    return lowercase(Locale.ENGLISH).split(" ").joinToString(" ") { w ->
        w.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.ENGLISH) else it.toString() }
    }
}

class OutingTrackerWidget : GlanceAppWidget() {

    override val sizeMode = SizeMode.Exact

    private fun scheduleSmartAlarm(context: Context, nextTimeMillis: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, OutingTrackerWidgetReceiver::class.java).apply {
            action = "com.vtop.widget.OUTING_SMART_TICK"
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            101,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        try {
            alarmManager.setWindow(AlarmManager.RTC, nextTimeMillis, 60_000L, pendingIntent)
        } catch (_: Exception) {
            alarmManager.set(AlarmManager.RTC, nextTimeMillis, pendingIntent)
        }
    }

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        try {
            val outings = Vault.getOutings(context) ?: emptyList()
            val now = System.currentTimeMillis()
            val eventTimes = mutableListOf<Long>()

            val midnightCal = Calendar.getInstance().apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
            }
            eventTimes.add(midnightCal.timeInMillis)

            val approvedWithWindows = outings
                .filter { OutpassCacheManager.isStrictlyApproved(it.status) }
                .mapNotNull { outing ->
                    val win = parseOutingWindow(outing) ?: return@mapNotNull null
                    Pair(outing, win)
                }

            val activeOrUpcomingApproved = approvedWithWindows
                .filter { it.second.returnMillis > now }
                .minByOrNull { it.second.leaveMillis }

            val latestPending = outings
                .filter { outing ->
                    val s = outing.status.uppercase(Locale.ENGLISH)
                    !OutpassCacheManager.isStrictlyApproved(outing.status) &&
                            !s.contains("REJECT") &&
                            !s.contains("CANCEL") &&
                            !s.contains("DECLINE")
                }
                .maxByOrNull { parseOutingDateOnlyMillis(it.fromDate) ?: 0L }

            val lastCompletedApproved = approvedWithWindows
                .filter { it.second.returnMillis <= now }
                .maxByOrNull { it.second.returnMillis }
                ?.first
                ?: outings
                    .filter { OutpassCacheManager.isStrictlyApproved(it.status) }
                    .maxByOrNull { parseOutingDateOnlyMillis(it.fromDate) ?: 0L }

            activeOrUpcomingApproved?.second?.let { win ->
                if (win.leaveMillis > now) eventTimes.add(win.leaveMillis)
                if (win.returnMillis > now) eventTimes.add(win.returnMillis)
            }

            val nextAlarm = eventTimes.filter { it > now }.minOrNull() ?: midnightCal.timeInMillis
            scheduleSmartAlarm(context, nextAlarm)

            provideContent {
                val displayedOuting = activeOrUpcomingApproved?.first
                    ?: latestPending
                    ?: lastCompletedApproved
                val targetAction = if (activeOrUpcomingApproved != null) {
                    AppShortcuts.ACTION_OUTPASS
                } else {
                    AppShortcuts.ACTION_OUTINGS
                }
                val launchIntent = Intent().apply {
                    component = ComponentName(context.packageName, "com.vtop.ui.MainActivity")
                    action = targetAction
                    putExtra("OUTING_TYPE", displayedOuting?.type?.uppercase(Locale.ENGLISH) ?: "GENERAL")
                    displayedOuting?.id?.let { putExtra("OUTING_ID", it) }
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }

                val submitRequestIntent = Intent().apply {
                    component = ComponentName(context.packageName, "com.vtop.ui.MainActivity")
                    action = AppShortcuts.ACTION_OUTINGS
                    putExtra("OPEN_OUTING_FAB", true)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }

                val widgetBg = ColorProvider(day = Color(0xFFF4F4F5), night = Color(0xFF141414))
                val borderColor = ColorProvider(day = Color(0xFF000000), night = Color(0xFF131414))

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
                            .padding(14.dp)
                    ) {
                        when {
                            activeOrUpcomingApproved != null -> {
                                val (outing, win) = activeOrUpcomingApproved
                                val isCached = OutpassCacheManager.isPassCached(context, outing.id)
                                ApprovedOutingWidgetContent(
                                    outing = outing,
                                    window = win,
                                    now = now,
                                    isCached = isCached
                                )
                            }
                            latestPending != null -> {
                                PendingOutingWidgetContent(outing = latestPending)
                            }
                            else -> {
                                LastApprovedWithSubmitContent(
                                    lastApproved = lastCompletedApproved,
                                    submitIntent = submitRequestIntent
                                )
                            }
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
                        text = "Widget error: ${e.message ?: e.javaClass.simpleName}",
                        style = TextStyle(
                            color = ColorProvider(day = Color.Red, night = Color.Red),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }
        }
    }

    @Composable
    private fun ApprovedOutingWidgetContent(
        outing: OutingModel,
        window: OutingWindowMillis,
        now: Long,
        isCached: Boolean
    ) {
        val textPrimary = ColorProvider(day = Color(0xFF18181B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF71717A), night = Color(0xFFA1A1AA))
        val greenAccent = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))
        val pillBg = ColorProvider(day = Color(0xFFDCFCE7), night = Color(0xFF052E16))

        val isOngoing = now >= window.leaveMillis && now < window.returnMillis
        val isWeekend = outing.type.equals("WEEKEND", ignoreCase = true)

        val dateRange = if (isWeekend || outing.fromDate.trim() == outing.toDate.trim()) {
            formatShortOutingDate(outing.fromDate)
        } else {
            "${formatShortOutingDate(outing.fromDate)} – ${formatShortOutingDate(outing.toDate)}"
        }

        val timeFmt = SimpleDateFormat("EEE h:mm a", Locale.ENGLISH)
        val countdownText = if (isOngoing) {
            "Returns ${timeFmt.format(window.returnMillis)}"
        } else {
            "Starts ${timeFmt.format(window.leaveMillis)}"
        }

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = if (isOngoing) "Active Outpass" else "Approved Outpass",
                    style = TextStyle(color = greenAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = countdownText,
                    style = TextStyle(color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Column(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = outing.place.ifBlank { "Outing" },
                    style = TextStyle(color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = "${outing.type.toWidgetTitleCase()} · $dateRange",
                    style = TextStyle(color = textSecondary, fontSize = 12.sp),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .background(pillBg)
                    .cornerRadius(6.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (isCached) "Tap to Open Pass" else "Pass Available",
                    style = TextStyle(color = greenAccent, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun PendingOutingWidgetContent(outing: OutingModel) {
        val textPrimary = ColorProvider(day = Color(0xFF18181B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF71717A), night = Color(0xFFA1A1AA))
        val warnText = ColorProvider(day = Color(0xFFD97706), night = Color(0xFFFBBF24))
        val warnBg = ColorProvider(day = Color(0xFFFEF3C7), night = Color(0xFF451A03))

        val statusUpper = outing.status.uppercase(Locale.ENGLISH)
        val isWeekend = outing.type.equals("WEEKEND", ignoreCase = true)

        val stageLabel = when {
            isWeekend -> "Warden Approval"
            !statusUpper.contains("MENTOR") && (statusUpper.contains("WARDEN") || statusUpper.contains("FORWARD")) ->
                "Warden Approval"
            else -> "Mentor Approval"
        }

        val stepProgress = when {
            isWeekend -> "Step 2 / 3"
            stageLabel == "Warden Approval" -> "Step 3 / 4"
            else -> "Step 2 / 4"
        }

        val dateRange = if (isWeekend || outing.fromDate.trim() == outing.toDate.trim()) {
            formatShortOutingDate(outing.fromDate)
        } else {
            "${formatShortOutingDate(outing.fromDate)} – ${formatShortOutingDate(outing.toDate)}"
        }

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = "Pending · $stepProgress",
                    style = TextStyle(color = warnText, fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = stageLabel,
                    style = TextStyle(color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Column(modifier = GlanceModifier.fillMaxWidth()) {
                Text(
                    text = outing.place.ifBlank { "Outing Request" },
                    style = TextStyle(color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
                Text(
                    text = "${outing.type.toWidgetTitleCase()} · $dateRange",
                    style = TextStyle(color = textSecondary, fontSize = 12.sp),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .background(warnBg)
                    .cornerRadius(6.dp)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = outing.status.toWidgetTitleCase(),
                    style = TextStyle(color = warnText, fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun LastApprovedWithSubmitContent(
        lastApproved: OutingModel?,
        submitIntent: Intent
    ) {
        val textPrimary = ColorProvider(day = Color(0xFF18181B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF71717A), night = Color(0xFFA1A1AA))
        val ctaBg = ColorProvider(day = Color(0xFF2563EB), night = Color(0xFF3B82F6))
        val ctaText = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFFFFFFFF))

        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (lastApproved != null) {
                val isWeekend = lastApproved.type.equals("WEEKEND", ignoreCase = true)
                val dateRange = if (isWeekend || lastApproved.fromDate.trim() == lastApproved.toDate.trim()) {
                    formatShortOutingDate(lastApproved.fromDate)
                } else {
                    "${formatShortOutingDate(lastApproved.fromDate)} – ${formatShortOutingDate(lastApproved.toDate)}"
                }

                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Last Approved",
                            style = TextStyle(
                                color = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80)),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight()
                        )
                        Text(
                            text = dateRange,
                            style = TextStyle(color = textSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium),
                            maxLines = 1
                        )
                    }
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = lastApproved.place.ifBlank { "Outing" },
                        style = TextStyle(color = textPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Text(
                        text = "${lastApproved.type.toWidgetTitleCase()} · Completed",
                        style = TextStyle(color = textSecondary, fontSize = 11.sp),
                        maxLines = 1
                    )
                }
            } else {
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    Text(
                        text = "Outings",
                        style = TextStyle(color = textSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = "No Active Requests",
                        style = TextStyle(color = textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1
                    )
                }
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(ctaBg)
                    .cornerRadius(12.dp)
                    .clickable(actionStartActivity(submitIntent))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "+ Submit a request",
                    style = TextStyle(
                        color = ctaText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1
                )
            }
        }
    }
}