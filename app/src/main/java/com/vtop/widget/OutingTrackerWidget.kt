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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as GlanceColorProvider
import com.vtop.R
import com.vtop.core.SharedVaultBridge
import com.vtop.models.OutingModel
import com.vtop.ui.theme.VtopPrimaryBlue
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
            val outings = Vault.getOutings(context)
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
                .filter { now >= it.second.leaveMillis && now < it.second.returnMillis }
                .minByOrNull { it.second.returnMillis }
                ?: approvedWithWindows
                    .filter { it.second.leaveMillis > now }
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
                val isWide = LocalSize.current.width >= 240.dp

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

                val widgetBg = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF141414))
                val borderColor = ColorProvider(day = Color(0xFFE5E7EB), night = Color(0xFF000000))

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
                            .padding(
                                horizontal = if (isWide) 18.dp else 13.dp,
                                vertical = if (isWide) 15.dp else 13.dp
                            )
                    ) {
                        when {
                            activeOrUpcomingApproved != null -> {
                                val (outing, win) = activeOrUpcomingApproved
                                val isCached = OutpassCacheManager.isPassCached(context, outing.id)
                                ApprovedOutingWidgetContent(
                                    outing = outing,
                                    window = win,
                                    now = now,
                                    isCached = isCached,
                                    isWide = isWide
                                )
                            }
                            latestPending != null -> {
                                PendingOutingWidgetContent(
                                    outing = latestPending,
                                    isWide = isWide
                                )
                            }
                            else -> {
                                LastApprovedWithSubmitContent(
                                    context = context,
                                    lastApproved = lastCompletedApproved,
                                    submitIntent = submitRequestIntent,
                                    isWide = isWide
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
    private fun StatusDot(color: GlanceColorProvider, isWide: Boolean) {
        Box(
            modifier = GlanceModifier
                .size(if (isWide) 7.dp else 6.dp)
                .background(color)
                .cornerRadius(99.dp)
        ) {}
    }

    @Composable
    private fun WidgetIcon(resId: Int, tint: GlanceColorProvider, sizeDp: Int) {
        Image(
            provider = ImageProvider(resId),
            contentDescription = null,
            colorFilter = ColorFilter.tint(tint),
            modifier = GlanceModifier.size(sizeDp.dp)
        )
    }

    @Composable
    private fun MetaPill(text: String, isWide: Boolean, leadingIconRes: Int? = null) {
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
                    .padding(
                        horizontal = if (isWide) 11.dp else 8.dp,
                        vertical = if (isWide) 6.dp else 4.dp
                    ),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIconRes != null) {
                    WidgetIcon(leadingIconRes, pillIcon, sizeDp = if (isWide) 12 else 10)
                    Spacer(modifier = GlanceModifier.width(if (isWide) 5.dp else 4.dp))
                }
                Text(
                    text = text,
                    style = TextStyle(
                        color = pillText,
                        fontSize = if (isWide) 11.sp else 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }
        }
    }

    @Composable
    private fun ApprovedOutingWidgetContent(
        outing: OutingModel,
        window: OutingWindowMillis,
        now: Long,
        isCached: Boolean,
        isWide: Boolean
    ) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val greenAccent = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))
        val greenText = ColorProvider(day = Color(0xFF15803D), night = Color(0xFF4ADE80))
        val pillBg = ColorProvider(day = Color(0xFFDCFCE7), night = Color(0xFF052E16))
        val pillBorder = ColorProvider(day = Color(0xFFBBF7D0), night = Color(0xFF14532D))

        val isOngoing = now >= window.leaveMillis && now < window.returnMillis
        val isWeekend = outing.type.equals("WEEKEND", ignoreCase = true)

        val dateRange = if (isWeekend || outing.fromDate.trim() == outing.toDate.trim()) {
            formatShortOutingDate(outing.fromDate)
        } else {
            "${formatShortOutingDate(outing.fromDate)} – ${formatShortOutingDate(outing.toDate)}"
        }

        val timeFmt = SimpleDateFormat("h:mm a · dd MMM", Locale.ENGLISH)
        val timingLabel = if (isOngoing) {
            "Back by ${timeFmt.format(window.returnMillis)}"
        } else {
            "Leaves ${timeFmt.format(window.leaveMillis)}"
        }

        val passBadge: @Composable () -> Unit = {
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
                        .padding(
                            horizontal = if (isWide) 11.dp else 8.dp,
                            vertical = if (isWide) 6.dp else 4.dp
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WidgetIcon(R.drawable.ic_widget_ticket, greenText, sizeDp = if (isWide) 12 else 10)
                    Spacer(modifier = GlanceModifier.width(if (isWide) 5.dp else 4.dp))
                    Text(
                        text = if (isCached) "Tap to open pass" else "Pass available",
                        style = TextStyle(
                            color = greenText,
                            fontSize = if (isWide) 11.sp else 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
        }

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(greenAccent, isWide)
                Spacer(modifier = GlanceModifier.width(if (isWide) 6.dp else 5.dp))
                Text(
                    text = if (isOngoing) "OUTPASS ACTIVE" else "OUTPASS READY",
                    style = TextStyle(
                        color = greenAccent,
                        fontSize = if (isWide) 11.sp else 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = outing.place.ifBlank { "Outing" },
                style = TextStyle(
                    color = textPrimary,
                    fontSize = if (isWide) 21.sp else 19.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(if (isWide) 3.dp else 1.dp))
            Text(
                text = "${outing.type.toWidgetTitleCase()} · $dateRange",
                style = TextStyle(color = textSecondary, fontSize = if (isWide) 12.sp else 11.sp),
                maxLines = 1
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            if (isWide) {
                Row(
                    modifier = GlanceModifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    MetaPill(timingLabel, isWide = true, leadingIconRes = R.drawable.ic_widget_map_pin)
                    Spacer(modifier = GlanceModifier.defaultWeight())
                    passBadge()
                }
            } else {
                Column(horizontalAlignment = Alignment.Start) {
                    MetaPill(timingLabel, isWide = false, leadingIconRes = R.drawable.ic_widget_map_pin)
                    Spacer(modifier = GlanceModifier.height(5.dp))
                    passBadge()
                }
            }
        }
    }

    @Composable
    private fun PendingOutingWidgetContent(outing: OutingModel, isWide: Boolean) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val warnAccent = ColorProvider(day = Color(0xFFD97706), night = Color(0xFFFBBF24))
        val warnText = ColorProvider(day = Color(0xFFB45309), night = Color(0xFFFBBF24))
        val warnBg = ColorProvider(day = Color(0xFFFEF3C7), night = Color(0xFF451A03))
        val warnBorder = ColorProvider(day = Color(0xFFFDE68A), night = Color(0xFF78350F))

        val statusUpper = outing.status.uppercase(Locale.ENGLISH)
        val isWeekend = outing.type.equals("WEEKEND", ignoreCase = true)

        val stageLabel = when {
            isWeekend -> "Warden Approval"
            !statusUpper.contains("MENTOR") && (statusUpper.contains("WARDEN") || statusUpper.contains("FORWARD")) ->
                "Warden Approval"
            else -> "Mentor Approval"
        }

        val stepProgress = when {
            isWeekend -> "STEP 2/3"
            stageLabel == "Warden Approval" -> "STEP 3/4"
            else -> "STEP 2/4"
        }

        val dateRange = if (isWeekend || outing.fromDate.trim() == outing.toDate.trim()) {
            formatShortOutingDate(outing.fromDate)
        } else {
            "${formatShortOutingDate(outing.fromDate)} – ${formatShortOutingDate(outing.toDate)}"
        }

        val subtitle = if (isWide) {
            "${outing.place.ifBlank { "Outing Request" }} · ${outing.type.toWidgetTitleCase()} · $dateRange"
        } else {
            "${outing.place.ifBlank { "Outing Request" }} · $dateRange"
        }

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WidgetIcon(R.drawable.ic_widget_clock, warnAccent, sizeDp = if (isWide) 13 else 11)
                Spacer(modifier = GlanceModifier.width(if (isWide) 6.dp else 5.dp))
                Text(
                    text = "PENDING · $stepProgress",
                    style = TextStyle(
                        color = warnAccent,
                        fontSize = if (isWide) 11.sp else 9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Text(
                text = stageLabel,
                style = TextStyle(
                    color = textPrimary,
                    fontSize = if (isWide) 20.sp else 16.sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
            Spacer(modifier = GlanceModifier.height(if (isWide) 3.dp else 2.dp))
            Text(
                text = subtitle,
                style = TextStyle(color = textSecondary, fontSize = if (isWide) 12.sp else 11.sp),
                maxLines = 1
            )

            Spacer(modifier = GlanceModifier.defaultWeight())

            Box(
                modifier = GlanceModifier
                    .background(warnBorder)
                    .cornerRadius(99.dp)
                    .padding(1.dp)
            ) {
                Box(
                    modifier = GlanceModifier
                        .background(warnBg)
                        .cornerRadius(99.dp)
                        .padding(
                            horizontal = if (isWide) 12.dp else 9.dp,
                            vertical = if (isWide) 6.dp else 5.dp
                        )
                ) {
                    Text(
                        text = outing.status.toWidgetTitleCase(),
                        style = TextStyle(
                            color = warnText,
                            fontSize = if (isWide) 11.sp else 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    private fun LastApprovedWithSubmitContent(
        context: Context,
        lastApproved: OutingModel?,
        submitIntent: Intent,
        isWide: Boolean
    ) {
        val textPrimary = ColorProvider(day = Color(0xFF09090B), night = Color(0xFFFFFFFF))
        val textSecondary = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val neutralLabel = ColorProvider(day = Color(0xFF52525B), night = Color(0xFFA1A1AA))
        val greenDot = ColorProvider(day = Color(0xFF16A34A), night = Color(0xFF4ADE80))
        val neutralDot = ColorProvider(day = Color(0xFF71717A), night = Color(0xFF71717A))

        val useDynamicColor = SharedVaultBridge.getBoolean(
            context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", true
        )
        val customAccentInt = SharedVaultBridge.getInt(
            context, "VTOP_PREFS", "CUSTOM_ACCENT", VtopPrimaryBlue.toArgb()
        )

        val (ctaLight, ctaDark) = if (useDynamicColor && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            androidx.compose.material3.dynamicLightColorScheme(context).primary to
                    androidx.compose.material3.dynamicDarkColorScheme(context).primary
        } else {
            Color(customAccentInt) to Color(customAccentInt)
        }

        val ctaBg = ColorProvider(day = ctaLight, night = ctaDark)
        val ctaText = ColorProvider(
            day = if (ctaLight.luminance() > 0.5f) Color.Black else Color.White,
            night = if (ctaDark.luminance() > 0.5f) Color.Black else Color.White
        )

        Column(modifier = GlanceModifier.fillMaxSize()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(if (lastApproved != null) greenDot else neutralDot, isWide)
                Spacer(modifier = GlanceModifier.width(if (isWide) 6.dp else 5.dp))
                Text(
                    text = if (lastApproved != null) "LAST OUTING" else "OUTINGS",
                    style = TextStyle(
                        color = neutralLabel,
                        fontSize = if (isWide) 11.sp else 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            if (lastApproved != null) {
                val isWeekend = lastApproved.type.equals("WEEKEND", ignoreCase = true)
                val dateRange = if (isWeekend || lastApproved.fromDate.trim() == lastApproved.toDate.trim()) {
                    formatShortOutingDate(lastApproved.fromDate)
                } else {
                    "${formatShortOutingDate(lastApproved.fromDate)} – ${formatShortOutingDate(lastApproved.toDate)}"
                }

                Text(
                    text = lastApproved.place.ifBlank { "Outing" },
                    style = TextStyle(
                        color = textPrimary,
                        fontSize = if (isWide) 20.sp else 17.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(if (isWide) 3.dp else 2.dp))
                Text(
                    text = "${lastApproved.type.toWidgetTitleCase()} · $dateRange · Completed",
                    style = TextStyle(color = textSecondary, fontSize = if (isWide) 12.sp else 11.sp),
                    maxLines = 1
                )
            } else {
                Text(
                    text = "No active requests",
                    style = TextStyle(
                        color = textPrimary,
                        fontSize = if (isWide) 20.sp else 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    maxLines = 1
                )
                Spacer(modifier = GlanceModifier.height(if (isWide) 3.dp else 2.dp))
                Text(
                    text = "Ready when you are",
                    style = TextStyle(color = textSecondary, fontSize = if (isWide) 12.sp else 11.sp),
                    maxLines = 1
                )
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            Row(
                modifier = GlanceModifier
                    .fillMaxWidth()
                    .background(ctaBg)
                    .cornerRadius(99.dp)
                    .clickable(actionStartActivity(submitIntent))
                    .padding(horizontal = 12.dp, vertical = if (isWide) 9.dp else 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetIcon(R.drawable.ic_widget_plus, ctaText, sizeDp = if (isWide) 13 else 11)
                Spacer(modifier = GlanceModifier.width(5.dp))
                Text(
                    text = "Submit a request",
                    style = TextStyle(
                        color = ctaText,
                        fontSize = if (isWide) 12.sp else 11.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    ),
                    maxLines = 1
                )
            }
        }
    }
}