@file:Suppress("SpellCheckingInspection", "UNUSED_VARIABLE", "UNUSED_PARAMETER", "UseKtx", "RedundantSamConstructor")

package com.vtop.ui.screens.main

import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.composables.icons.lucide.*
import com.vtop.models.OutingModel
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.NotificationHelper
import com.vtop.utils.OutpassCacheManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

private val OutingColorSuccess = Color(0xFF4ADE80)
private val OutingColorWarning = Color(0xFFFBBF24)
private val OutingColorDanger = Color(0xFFE53935)

private fun String.toTitleCase(): String {
    return this.lowercase(Locale.getDefault()).split(" ").joinToString(" ") { word ->
        word.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
    }
}

private fun formatDate(dateStr: String?): String {
    if (dateStr.isNullOrBlank()) return "--"
    val cleanDate = dateStr.trim().substringBefore(" ")
    return try {
        val isDashed = cleanDate.contains("-") && cleanDate.split("-")[0].length == 4
        val inFmt = if (isDashed) "yyyy-MM-dd" else "dd-MMM-yyyy"
        val date = SimpleDateFormat(inFmt, Locale.ENGLISH).parse(cleanDate)
        if (date != null) SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH).format(date) else cleanDate
    } catch (_: Exception) {
        cleanDate
    }
}

private fun parseOutingDateMillis(dateStr: String?): Long? {
    if (dateStr.isNullOrBlank()) return null
    val cleanDate = dateStr.trim().substringBefore(" ")
    return try {
        val inFmt = if (cleanDate.contains("-") && cleanDate.split("-")[0].length == 4) "yyyy-MM-dd" else "dd-MMM-yyyy"
        SimpleDateFormat(inFmt, Locale.ENGLISH).parse(cleanDate)?.time
    } catch (_: Exception) {
        null
    }
}

private fun findOverlappingOuting(
    outings: List<OutingModel>,
    reqStartMillis: Long,
    reqEndMillis: Long
): OutingModel? {
    val normReqStart = Calendar.getInstance().apply {
        timeInMillis = reqStartMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    val normReqEnd = Calendar.getInstance().apply {
        timeInMillis = reqEndMillis
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis

    return outings.firstOrNull { item ->
        val st = item.status.uppercase(Locale.ENGLISH)
        if (st.contains("REJECT") || st.contains("CANCEL") || st.contains("DECLINE")) return@firstOrNull false

        val oStart = parseOutingDateMillis(item.fromDate) ?: return@firstOrNull false
        val oEndRaw = parseOutingDateMillis(if (item.type.equals("WEEKEND", true)) item.fromDate else item.toDate) ?: oStart
        val oEnd = Calendar.getInstance().apply {
            timeInMillis = oEndRaw
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }.timeInMillis

        normReqStart <= oEnd && normReqEnd >= oStart
    }
}

private fun calculateLiveProgress(outD: String, outT: String, inD: String, inT: String, currentMillis: Long, isWeekend: Boolean): Triple<String, Float, Boolean> {
    try {
        val cleanOutD = outD.trim().substringBefore(" ")
        val cleanInD = inD.trim().substringBefore(" ")
        val dateFmtIn = if (cleanOutD.contains("-") && cleanOutD.split("-")[0].length == 4) "yyyy-MM-dd" else "dd-MMM-yyyy"
        val sdf = SimpleDateFormat("$dateFmtIn hh:mm a", Locale.ENGLISH)

        val leaveStr: String
        val returnStr: String

        if (isWeekend) {
            val parts = outT.split("-")
            val t1 = parts.getOrNull(0)?.trim() ?: return Triple("", 0f, false)
            val t2 = parts.getOrNull(1)?.trim() ?: return Triple("", 0f, false)
            leaveStr = "$cleanOutD $t1"
            returnStr = "$cleanOutD $t2"
        } else {
            leaveStr = "$cleanOutD ${outT.replace("-", "").trim()}"
            returnStr = "$cleanInD ${inT.replace("-", "").trim()}"
        }

        val leaveDate = sdf.parse(leaveStr)
        val returnDate = sdf.parse(returnStr)

        if (leaveDate != null && returnDate != null) {
            val totalMs = returnDate.time - leaveDate.time
            val elapsedMs = currentMillis - leaveDate.time

            if (totalMs <= 0) return Triple("0h duration", 0f, false)

            if (elapsedMs <= 0) {
                val startsInMs = -elapsedMs
                val startsInHours = startsInMs / (1000 * 60 * 60)
                val startsInMins = (startsInMs / (1000 * 60)) % 60
                val timeString = if (startsInHours > 0) "${startsInHours}h ${startsInMins}m" else "${startsInMins}m"
                return Triple("Starts in $timeString", 0f, false)
            }

            val pct = (elapsedMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
            val pctInt = (pct * 100).toInt()

            if (pct >= 1f) {
                return Triple("Completed", 1f, false)
            }

            val remMs = totalMs - elapsedMs
            val remH = remMs / (1000 * 60 * 60)
            val remM = (remMs / (1000 * 60)) % 60
            val text = if (remH > 24) "${remH / 24}d ${remH % 24}h remaining · $pctInt%" else "${remH}h ${remM}m remaining · $pctInt%"

            return Triple(text, pct, true)
        }
    } catch (_: Exception) {}
    return Triple("", 0f, false)
}

private fun sharePdf(context: Context, sourceFile: File, leaveId: String) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", sourceFile)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Share Outpass"))
    } catch (e: Exception) {
        Toast.makeText(context, "Sharing failed: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

private fun savePdfToDownloads(context: Context, sourceFile: File, fileName: String) {
    try {
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val contentValues = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
            if (uri != null) {
                resolver.openOutputStream(uri)?.use { outStream ->
                    sourceFile.inputStream().use { it.copyTo(outStream) }
                }

                NotificationHelper.showDownloadNotificationFromUri(
                    context = context,
                    uri = uri,
                    fileName = fileName,
                    mimeType = "application/pdf",
                    title = "Download Complete",
                    description = "Tap to open $fileName"
                )
            }
        } else {
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val destFile = File(downloadsDir, fileName)
            sourceFile.copyTo(destFile, overwrite = true)

            NotificationHelper.showDownloadNotification(
                context = context,
                file = destFile,
                title = "Download Complete",
                description = "Tap to open $fileName"
            )
        }
    } catch (e: Exception) {
        Toast.makeText(context, "Failed to save: ${e.message}", Toast.LENGTH_LONG).show()
    }
}

@Composable
fun VtopAlert(
    title: String,
    message: String,
    isSuccess: Boolean,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (isSuccess) Icons.Default.CheckCircle else Icons.Default.Warning,
                    contentDescription = null,
                    tint = if (isSuccess) OutingColorSuccess else OutingColorDanger
                )
                Spacer(Modifier.width(8.dp))
                Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
            }
        },
        text = { Text(message, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (actionLabel != null && onActionClick != null) {
                    TextButton(onClick = {
                        onDismiss()
                        onActionClick()
                    }) {
                        Text(actionLabel, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text("OK", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

@SuppressLint("UnusedMaterial3ScaffoldPaddingParameter")
@Composable
fun VtopOutingsTab(
    outingsData: List<OutingModel>,
    handler: OutingActionHandler,
    initialOutingType: String? = null
) {
    LaunchedEffect(Unit) { AnalyticsManager.logScreenView("Outings_Screen") }
    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { 3 })

    LaunchedEffect(initialOutingType) {
        val targetPage = when (initialOutingType?.trim()?.uppercase(Locale.ENGLISH)) {
            "GENERAL" -> 0
            "VACATION" -> 1
            "WEEKEND" -> 2
            else -> return@LaunchedEffect
        }
        if (pagerState.currentPage != targetPage) {
            pagerState.scrollToPage(targetPage)
        }
    }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var currentMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val hasApprovedOuting = remember(outingsData) {
        outingsData.any { OutpassCacheManager.isStrictlyApproved(it.status) }
    }

    LaunchedEffect(lifecycleOwner, hasApprovedOuting) {
        if (hasApprovedOuting) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                currentMillis = System.currentTimeMillis()
                while (true) {
                    delay(60.seconds)
                    currentMillis = System.currentTimeMillis()
                }
            }
        }
    }
    var showFabMenu by remember { mutableStateOf(false) }
    var showWizardType by remember { mutableStateOf<String?>(null) }
    var maxAllowedDays by remember { mutableIntStateOf(15) }
    var fetchingOption by remember { mutableStateOf<String?>(null) }

    var viewingPdfFile by remember { mutableStateOf<File?>(null) }
    var fetchingPdfIds by remember { mutableStateOf(setOf<String>()) }

    var highlightedOutingId by remember { mutableStateOf<String?>(null) }
    var alertTitle by remember { mutableStateOf<String?>(null) }
    var alertMessage by remember { mutableStateOf<String?>(null) }
    var alertIsSuccess by remember { mutableStateOf(false) }
    var alertActionLabel by remember { mutableStateOf<String?>(null) }
    var alertActionCallback by remember { mutableStateOf<(() -> Unit)?>(null) }

    LaunchedEffect(highlightedOutingId) {
        if (highlightedOutingId != null) {
             delay(3.seconds)
            highlightedOutingId = null
        }
    }

    val triggerAlert: (String, String, Boolean, String?, (() -> Unit)?) -> Unit =
        { title, message, isSuccess, actionLabel, onAction ->
            alertTitle = title
            alertMessage = message
            alertIsSuccess = isSuccess
            alertActionLabel = actionLabel
            alertActionCallback = onAction
        }

    fun jumpToOuting(target: OutingModel) {
        showWizardType = null
        showFabMenu = false
        val targetPage = when (target.type.trim().uppercase(Locale.ENGLISH)) {
            "GENERAL" -> 0
            "VACATION" -> 1
            else -> 2
        }
        highlightedOutingId = target.id
        coroutineScope.launch {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    fun selectRequestOption(type: String) {
        if (fetchingOption != null) return
        fetchingOption = type
        when (type) {
            "GENERAL" -> {
                handler.onFetchGeneralFormData { data ->
                    fetchingOption = null
                    showFabMenu = false
                    if (data != null && data["error"] == null) {
                        maxAllowedDays = 15
                        showWizardType = "GENERAL"
                    } else {
                        triggerAlert("Error", data?.get("error") ?: "Failed to load form from VTOP.", false, null, null)
                    }
                }
            }
            "VACATION" -> {
                handler.onFetchVacationFormData { data ->
                    fetchingOption = null
                    showFabMenu = false
                    if (data != null && data["error"] == null) {
                        maxAllowedDays = data["maxAllowed"]?.toIntOrNull() ?: 21
                        showWizardType = "VACATION"
                    } else {
                        triggerAlert("Notice", data?.get("error") ?: "Vacation portal is currently locked.", false, null, null)
                    }
                }
            }
            "WEEKEND" -> {
                handler.onFetchWeekendFormData { data ->
                    fetchingOption = null
                    showFabMenu = false
                    if (data != null && data["error"] == null) {
                        showWizardType = "WEEKEND"
                    } else {
                        triggerAlert("Notice", data?.get("error") ?: "Weekend Outing portal is closed.", false, null, null)
                    }
                }
            }
        }
    }

    if (alertTitle != null) {
        VtopAlert(
            title = alertTitle!!,
            message = alertMessage ?: "",
            isSuccess = alertIsSuccess,
            actionLabel = alertActionLabel,
            onActionClick = alertActionCallback,
            onDismiss = {
                alertTitle = null
                alertActionLabel = null
                alertActionCallback = null
            }
        )
    }

    Scaffold(
        containerColor = Color.Transparent,
        floatingActionButton = {
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.padding(bottom = 96.dp)
            ) {
                AnimatedVisibility(
                    visible = showFabMenu,
                    enter = expandVertically(expandFrom = Alignment.Bottom) + fadeIn(),
                    exit = shrinkVertically(shrinkTowards = Alignment.Bottom) + fadeOut()
                ) {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 12.dp)
                    ) {
                        FabOptionPill(
                            label = "General Outing",
                            subtitle = "1 to 15 days",
                            icon = Lucide.Briefcase,
                            isLoading = fetchingOption == "GENERAL",
                            enabled = fetchingOption == null,
                            onClick = { selectRequestOption("GENERAL") }
                        )
                        FabOptionPill(
                            label = "Vacation",
                            subtitle = "Up to 21 days",
                            icon = Lucide.Plane,
                            isLoading = fetchingOption == "VACATION",
                            enabled = fetchingOption == null,
                            onClick = { selectRequestOption("VACATION") }
                        )
                        FabOptionPill(
                            label = "Weekend Outing",
                            subtitle = "Same-day outing",
                            icon = Lucide.Compass,
                            isLoading = fetchingOption == "WEEKEND",
                            enabled = fetchingOption == null,
                            onClick = { selectRequestOption("WEEKEND") }
                        )
                    }
                }

                ExtendedFloatingActionButton(
                    onClick = { if (fetchingOption == null) showFabMenu = !showFabMenu },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = if (showFabMenu) Icons.Default.Close else Icons.Default.Add,
                        contentDescription = if (showFabMenu) "Close options" else "New request",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (showFabMenu) "Close" else "New",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    ) { _ ->
        Box(modifier = Modifier.fillMaxSize()) {

            HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                val currentType = when (page) {
                    0 -> "GENERAL"
                    1 -> "VACATION"
                    else -> "WEEKEND"
                }

                val filteredOutings = remember(outingsData, currentType) {
                    outingsData.filter {
                        it.type.trim().uppercase(Locale.getDefault()) == currentType
                    }.sortedByDescending { outing ->
                        parseOutingDateMillis(outing.fromDate) ?: 0L
                    }
                }

                val listState = rememberLazyListState()
                LaunchedEffect(highlightedOutingId, filteredOutings) {
                    val targetId = highlightedOutingId ?: return@LaunchedEffect
                    val idx = filteredOutings.indexOfFirst { it.id == targetId }
                    if (idx >= 0) {
                        listState.animateScrollToItem(idx)
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 140.dp, bottom = 160.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    if (filteredOutings.isNotEmpty()) {
                        items(
                            items = filteredOutings,
                            key = { outing -> "${outing.type}_${outing.id}_${outing.fromDate}_${outing.fromTime}" }
                        ) { outing ->
                            val isCachedOffline = remember(outing.id, fetchingPdfIds) {
                                OutpassCacheManager.isPassCached(context, outing.id)
                            }
                            ActiveOutingCard(
                                outing = outing,
                                currentMillis = currentMillis,
                                isHighlighted = highlightedOutingId == outing.id,
                                isCachedOffline = isCachedOffline,
                                isFetching = fetchingPdfIds.contains(outing.id),
                                isSharing = fetchingPdfIds.contains(outing.id + "_share"),
                                isDownloading = fetchingPdfIds.contains(outing.id + "_dl"),
                                onViewPass = {
                                    fetchingPdfIds = fetchingPdfIds + outing.id
                                    handler.onViewPass(outing.id, outing.type) { file: File? ->
                                        fetchingPdfIds = fetchingPdfIds - outing.id
                                        if (file != null) viewingPdfFile = file
                                        else Toast.makeText(context, "Failed to download outpass.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onSharePass = {
                                    fetchingPdfIds = fetchingPdfIds + (outing.id + "_share")
                                    handler.onViewPass(outing.id, outing.type) { file: File? ->
                                        fetchingPdfIds = fetchingPdfIds - (outing.id + "_share")
                                        if (file != null) sharePdf(context, file, outing.id)
                                        else Toast.makeText(context, "Failed to download pass for sharing.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDownloadPass = {
                                    fetchingPdfIds = fetchingPdfIds + (outing.id + "_dl")
                                    handler.onViewPass(outing.id, outing.type) { file: File? ->
                                        fetchingPdfIds = fetchingPdfIds - (outing.id + "_dl")
                                        if (file != null) savePdfToDownloads(context, file, "${outing.id}.pdf")
                                        else Toast.makeText(context, "Failed to download outpass.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onDelete = { handler.onDelete(outing.id, outing.type) }
                            )
                        }
                    } else {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillParentMaxHeight(0.7f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Default.CalendarMonth, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(48.dp))
                                Spacer(Modifier.height(16.dp))
                                Text("No outings yet this semester", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                Spacer(Modifier.height(8.dp))
                                Text("Tap + New below to submit a request", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f), fontSize = 12.sp)
                            }
                        }
                    }
                }
            }

            if (showFabMenu) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f))
                        .clickable { if (fetchingOption == null) showFabMenu = false }
                )
            }

            TabRow(
                selectedTabIndex = pagerState.currentPage,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 80.dp),
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) },
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[pagerState.currentPage]),
                        color = MaterialTheme.colorScheme.primary,
                        height = 3.dp
                    )
                }
            ) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text("General", fontSize = 14.sp, fontWeight = if (pagerState.currentPage == 0) FontWeight.Bold else FontWeight.Medium) },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("Vacation", fontSize = 14.sp, fontWeight = if (pagerState.currentPage == 1) FontWeight.Bold else FontWeight.Medium) },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Tab(
                    selected = pagerState.currentPage == 2,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(2) } },
                    text = { Text("Weekend", fontSize = 14.sp, fontWeight = if (pagerState.currentPage == 2) FontWeight.Bold else FontWeight.Medium) },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showWizardType != null) {
        Dialog(
            onDismissRequest = { showWizardType = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = Color.Black) {
                OutingWizardDialog(
                    type = showWizardType!!,
                    maxAllowedDays = maxAllowedDays,
                    existingOutings = outingsData,
                    onDismiss = { showWizardType = null },
                    onSubmitGeneral = { p, purp, fD, tD, fT, tT, cb -> handler.onGeneralSubmit(p, purp, fD, tD, fT, tT, cb) },
                    onSubmitWeekend = { place, purp, d, t, c, cb -> handler.onWeekendSubmit(place, purp, d, t, c, cb) },
                    onSubmitVacation = { p, purp, fD, tD, fT, tT, cb -> handler.onVacationSubmit(p, purp, fD, tD, fT, tT, cb) },
                    onAlert = triggerAlert,
                    onJumpToOuting = ::jumpToOuting
                )
            }
        }
    }
    viewingPdfFile?.let { InAppPdfViewer(it) { viewingPdfFile = null } }
}

@Composable
private fun FabOptionPill(
    label: String,
    subtitle: String,
    icon: ImageVector,
    isLoading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)),
        shadowElevation = 6.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovalJourney(statusStr: String, type: String) {
    val s = statusStr.uppercase(Locale.getDefault())
    val themePrimary = MaterialTheme.colorScheme.primary
    val isWeekend = type.equals("WEEKEND", ignoreCase = true)

    val isWardenApproved = OutpassCacheManager.isStrictlyApproved(statusStr)
    val isMentorApproved = !s.contains("MENTOR") && (s.contains("WARDEN") || s.contains("FORWARD") || isWardenApproved)
    val isRejected = s.contains("REJECT") || s.contains("CANCEL") || s.contains("DECLINE")

    val steps = if (isWeekend) {
        listOf("Submitted", "Warden Approval", "Pass Available")
    } else {
        listOf("Submitted", "Mentor Approval", "Warden Approval", "Pass Available")
    }

    val currentStep = if (isWeekend) {
        when {
            isRejected -> -1
            isWardenApproved -> 2
            else -> 1
        }
    } else {
        when {
            isRejected -> -1
            isWardenApproved -> 3
            isMentorApproved -> 2
            else -> 1
        }
    }

    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(
            text = "APPROVAL JOURNEY",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier.padding(bottom = 12.dp)
        )

        steps.forEachIndexed { index, title ->
            val isCompleted = index < currentStep
            val isCurrent = index == currentStep

            val dotColor = when {
                currentStep == -1 && index <= 1 -> OutingColorDanger
                isCompleted -> OutingColorSuccess
                isCurrent -> OutingColorWarning
                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
            }

            Row(modifier = Modifier.height(IntrinsicSize.Min)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.width(20.dp)
                ) {
                    if (isCompleted) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(OutingColorSuccess.copy(alpha = 0.15f), CircleShape)
                                .border(1.dp, OutingColorSuccess.copy(alpha = 0.4f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Lucide.Check,
                                contentDescription = null,
                                tint = OutingColorSuccess,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    } else if (isCurrent) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(dotColor.copy(alpha = 0.15f), CircleShape)
                                .border(1.dp, dotColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .background(dotColor, CircleShape)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(MaterialTheme.colorScheme.surface, CircleShape)
                                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), CircleShape)
                            )
                        }
                    }

                    if (index != steps.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .weight(1f)
                                .background(
                                    if (index < currentStep && currentStep != -1) OutingColorSuccess.copy(alpha = 0.5f)
                                    else if (isCurrent && currentStep != -1) dotColor.copy(alpha = 0.45f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                                )
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .padding(start = 12.dp, bottom = if (index == steps.lastIndex) 0.dp else 18.dp)
                        .offset(y = (-1).dp)
                ) {
                    Text(
                        text = title,
                        color = if (isCurrent) dotColor else if (index <= currentStep || currentStep == -1) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold
                    )

                    if (isCurrent) {
                        Text(
                            text = statusStr.toTitleCase(),
                            color = dotColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActiveCardContent(
    outing: OutingModel,
    currentMillis: Long,
    isHighlighted: Boolean = false,
    isCachedOffline: Boolean,
    isFetching: Boolean,
    isSharing: Boolean,
    isDownloading: Boolean,
    onViewPass: () -> Unit,
    onSharePass: () -> Unit,
    onDownloadPass: () -> Unit
) {
    val statusUpper = outing.status.uppercase(Locale.getDefault())
    val isApproved = OutpassCacheManager.isStrictlyApproved(outing.status)
    val isForwarded = statusUpper.contains("FORWARD")
    val isRejected = statusUpper.let { it.contains("REJECT") || it.contains("CANCEL") || it.contains("DECLINE") }

    val shortStatus = when {
        isApproved -> "Approved"
        isForwarded -> "Forwarded"
        isRejected -> "Rejected"
        else -> "Pending"
    }

    val isWeekend = outing.type.uppercase(Locale.getDefault()) == "WEEKEND"
    val (durationText, progressPct, isOngoing) = if (isApproved) {
        calculateLiveProgress(
            outing.fromDate, outing.fromTime, outing.toDate, outing.toTime, currentMillis, isWeekend
        )
    } else {
        Triple("", 0f, false)
    }

    // Gradient only for currently ongoing passes or cards in the approval journey
    val useGradient = isOngoing || (!isApproved && !isRejected)

    val themePrimary = MaterialTheme.colorScheme.primary
    val statusColor = when {
        isApproved -> OutingColorSuccess
        isForwarded -> themePrimary
        isRejected -> OutingColorDanger
        else -> OutingColorWarning
    }
    val statusBg = statusColor.copy(alpha = 0.15f)
    val animatedBorderColor by animateColorAsState(
        targetValue = when {
            isHighlighted -> themePrimary
            useGradient -> themePrimary.copy(alpha = 0.35f)
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
        },
        animationSpec = tween(300),
        label = "highlightBorder"
    )

    // Translucent dark tint on gradient cards, pure AMOLED black on resting cards
    val innerContainerBg = if (useGradient) {
        Color.Black.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }
    val innerBorderColor = if (useGradient) {
        themePrimary.copy(alpha = 0.2f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    }

    val cardModifier = if (useGradient) {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
            .background(
                Brush.linearGradient(
                    colors = listOf(themePrimary.copy(alpha = 0.15f), Color.Transparent)
                )
            )
            .border(if (isHighlighted) 2.dp else 1.dp, animatedBorderColor, RoundedCornerShape(16.dp))
    } else {
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(if (isHighlighted) 2.dp else 1.dp, animatedBorderColor, RoundedCornerShape(16.dp))
    }

    Box(modifier = cardModifier) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Type + Place + Purpose + Status Pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = outing.type.uppercase(Locale.getDefault()),
                        color = themePrimary,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = outing.place,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = outing.purpose,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    modifier = Modifier
                        .background(statusBg, CircleShape)
                        .border(1.dp, statusColor.copy(alpha = 0.35f), CircleShape)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = shortStatus,
                        color = statusColor,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Leave / Return date-time row
            val outT = if (isWeekend) outing.fromTime.substringBefore("-").trim() else outing.fromTime.replace("-", "").trim()
            val inT = if (isWeekend) outing.fromTime.substringAfter("-").trim() else outing.toTime.replace("-", "").trim()
            val inD = if (isWeekend) outing.fromDate else outing.toDate

            HorizontalDivider(
                color = if (useGradient) themePrimary.copy(alpha = 0.2f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "LEAVE",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = formatDate(outing.fromDate),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = outT,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Icon(
                    imageVector = Lucide.ArrowRight,
                    contentDescription = "to",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(horizontal = 12.dp)
                        .size(18.dp)
                )

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "RETURN",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    )
                    Text(
                        text = formatDate(inD),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = inT,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            if (isApproved) {
                if (isOngoing) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = durationText,
                                color = OutingColorSuccess,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = "Active Pass",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        ) {
                            if (progressPct > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressPct)
                                        .height(3.dp)
                                        .background(
                                            brush = Brush.horizontalGradient(
                                                listOf(OutingColorSuccess.copy(alpha = 0.4f), OutingColorSuccess)
                                            ),
                                            shape = CircleShape
                                        )
                                )
                            }
                        }
                    }
                } else {
                    val showDuration = durationText.isNotBlank() && durationText != "Completed"
                    if (showDuration) {
                        Text(
                            text = durationText,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 11.sp,
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                }

                HorizontalDivider(
                    color = if (useGradient) themePrimary.copy(alpha = 0.2f)
                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)
                )

                // Footer: View Outpass button + Download & Share circular buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isWorking = isFetching || isSharing || isDownloading

                    Row(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(statusBg, CircleShape)
                            .border(1.dp, statusColor.copy(alpha = 0.3f), CircleShape)
                            .clickable(enabled = !isWorking) { onViewPass() }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isFetching) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                color = statusColor,
                                strokeWidth = 1.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = Lucide.FileCheck,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = statusColor
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "View Outpass",
                            color = statusColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isCachedOffline) {
                            Spacer(Modifier.width(2.dp))
                            Icon(
                                imageVector = Lucide.ChevronRight,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp),
                                tint = statusColor
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(innerContainerBg, CircleShape)
                                .border(1.dp, innerBorderColor, CircleShape)
                                .clip(CircleShape)
                                .clickable(enabled = !isWorking) { onDownloadPass() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDownloading) CircularProgressIndicator(modifier = Modifier.size(16.dp), color = MaterialTheme.colorScheme.onSurface, strokeWidth = 2.dp)
                            else Icon(Lucide.Download, contentDescription = "Download", tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(16.dp))
                        }

                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .background(innerContainerBg, CircleShape)
                                .border(1.dp, innerBorderColor, CircleShape)
                                .clip(CircleShape)
                                .clickable(enabled = !isWorking) { onSharePass() },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSharing) CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = MaterialTheme.colorScheme.onSurface,
                                strokeWidth = 2.dp
                            )
                            else Icon(
                                Lucide.Share,
                                contentDescription = "Share",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            } else {
                ApprovalJourney(outing.status, outing.type)
                Text(
                    text = "← swipe left to cancel",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.sp,
                    fontStyle = FontStyle.Italic,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

@Composable
private fun ActiveOutingCard(
    outing: OutingModel,
    currentMillis: Long,
    isHighlighted: Boolean = false,
    isCachedOffline: Boolean,
    isFetching: Boolean,
    isSharing: Boolean,
    isDownloading: Boolean,
    onViewPass: () -> Unit,
    onSharePass: () -> Unit,
    onDownloadPass: () -> Unit,
    onDelete: () -> Unit
) {
    val isApproved = OutpassCacheManager.isStrictlyApproved(outing.status)
    val isPending = !isApproved && !outing.status.uppercase(Locale.getDefault()).let { it.contains("REJECT") || it.contains("CANCEL") || it.contains("DECLINE") }

    if (isPending) {
        val context = LocalContext.current
        val vibrator = remember {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vibratorManager.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
        }
        val offsetX = remember { Animatable(0f) }
        val coroutineScope = rememberCoroutineScope()

        var showConfirmDialog by remember { mutableStateOf(false) }
        var thresholdCrossed by remember { mutableStateOf(false) }

        if (showConfirmDialog) {
            AlertDialog(
                onDismissRequest = {
                    showConfirmDialog = false
                    coroutineScope.launch { offsetX.animateTo(0f, animationSpec = spring()) }
                },
                title = { Text("Cancel Request", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface) },
                text = { Text("Are you sure you want to cancel this outing request?", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                confirmButton = {
                    TextButton(onClick = { showConfirmDialog = false; onDelete() }) {
                        Text("Yes, Cancel", color = OutingColorDanger, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showConfirmDialog = false
                        coroutineScope.launch { offsetX.animateTo(0f, animationSpec = spring()) }
                    }) { Text("Keep", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                },
                containerColor = MaterialTheme.colorScheme.surface
            )
        }

        Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
            Box(
                modifier = Modifier.matchParentSize().background(OutingColorDanger).padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text("Cancel", color = Color.White, fontWeight = FontWeight.Bold)
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX.value.roundToInt(), 0) }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onHorizontalDrag = { _, dragAmount ->
                                val target = offsetX.value + dragAmount
                                if (target <= 0f) {
                                    coroutineScope.launch { offsetX.snapTo(target) }

                                    if (target < -200f && !thresholdCrossed) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            vibrator.vibrate(VibrationEffect.createOneShot(100, VibrationEffect.DEFAULT_AMPLITUDE))
                                        } else {
                                            @Suppress("DEPRECATION")
                                            vibrator.vibrate(100)
                                        }
                                        thresholdCrossed = true
                                    } else if (target >= -200f && thresholdCrossed) {
                                        thresholdCrossed = false
                                    }
                                }
                            },
                            onDragEnd = {
                                coroutineScope.launch {
                                    if (offsetX.value < -200f) {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                            vibrator.vibrate(VibrationEffect.createOneShot(150, VibrationEffect.DEFAULT_AMPLITUDE))
                                        } else {
                                            @Suppress("DEPRECATION")
                                            vibrator.vibrate(150)
                                        }

                                        offsetX.animateTo(-300f, animationSpec = spring())
                                        showConfirmDialog = true
                                    } else {
                                        offsetX.animateTo(0f, animationSpec = spring())
                                    }
                                    thresholdCrossed = false
                                }
                            }
                        )
                    }
            ) {
                ActiveCardContent(outing, currentMillis, isHighlighted, isCachedOffline, isFetching, isSharing, isDownloading, onViewPass, onSharePass, onDownloadPass)
            }
        }
    } else {
        ActiveCardContent(outing, currentMillis, isHighlighted, isCachedOffline, isFetching, isSharing, isDownloading, onViewPass, onSharePass, onDownloadPass)
    }
}



@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormDatePickerDialog(
    initialDateMillis: Long,
    minDateMillis: Long? = null,
    maxDateMillis: Long? = null,
    onDateSelected: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val datePickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialDateMillis,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                    timeInMillis = utcTimeMillis
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }

                if (minDateMillis != null) {
                    val minCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                        timeInMillis = minDateMillis
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (cal.timeInMillis < minCal.timeInMillis) return false
                }

                if (maxDateMillis != null) {
                    val maxCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                        timeInMillis = maxDateMillis
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (cal.timeInMillis > maxCal.timeInMillis) return false
                }

                return true
            }
        }
    )
    val themePrimary = MaterialTheme.colorScheme.primary

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                datePickerState.selectedDateMillis?.let { onDateSelected(it) }
                onDismiss()
            }) { Text("OK", color = themePrimary, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        DatePicker(
            state = datePickerState,
            colors = DatePickerDefaults.colors(
                titleContentColor = themePrimary,
                headlineContentColor = MaterialTheme.colorScheme.onSurface,
                weekdayContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                dayContentColor = MaterialTheme.colorScheme.onSurface,
                selectedDayContainerColor = themePrimary,
                selectedDayContentColor = Color.White,
                todayDateBorderColor = themePrimary,
                todayContentColor = themePrimary
            )
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormTimePickerDialog(
    initialHour: Int,
    initialMinute: Int,
    onTimeSelected: (Int, Int) -> Unit,
    onDismiss: () -> Unit
) {
    val timePickerState = rememberTimePickerState(initialHour = initialHour, initialMinute = initialMinute, is24Hour = false)
    val themePrimary = MaterialTheme.colorScheme.primary

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                onTimeSelected(timePickerState.hour, timePickerState.minute)
                onDismiss()
            }) { Text("OK", color = themePrimary, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        },
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(24.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Select Time", color = MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
            TimePicker(
                state = timePickerState,
                colors = TimePickerDefaults.colors(
                    clockDialColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    clockDialSelectedContentColor = Color.White,
                    clockDialUnselectedContentColor = MaterialTheme.colorScheme.onSurface,
                    selectorColor = themePrimary,
                    timeSelectorSelectedContainerColor = themePrimary.copy(alpha = 0.2f),
                    timeSelectorUnselectedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    timeSelectorSelectedContentColor = themePrimary,
                    timeSelectorUnselectedContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OutingWizardDialog(
    type: String,
    maxAllowedDays: Int = 15,
    existingOutings: List<OutingModel>,
    onDismiss: () -> Unit,
    onSubmitGeneral: (String, String, String, String, String, String, FetchCallback) -> Unit,
    onSubmitWeekend: (String, String, String, String, String, FetchCallback) -> Unit,
    onSubmitVacation: (String, String, String, String, String, String, FetchCallback) -> Unit,
    onAlert: (String, String, Boolean, String?, (() -> Unit)?) -> Unit,
    onJumpToOuting: (OutingModel) -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val themePrimary = MaterialTheme.colorScheme.primary
    val onThemePrimary = MaterialTheme.colorScheme.onPrimary
    var isSubmitting by remember { mutableStateOf(false) }
    var showConfirmSheet by remember { mutableStateOf(false) }

    val isWeekend = type == "WEEKEND"
    val isVacation = type == "VACATION"
    val spanDays = if (isVacation) (maxAllowedDays - 1).coerceAtLeast(0) else 15

    var generalPlace by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf("") }

    // Weekend State
    val weekendPlaceOptions = listOf("Vijayawada", "Guntur", "Tenali", "Eluru")
    var weekendSelectedPlace by remember { mutableStateOf(weekendPlaceOptions[0]) }
    var contact by remember { mutableStateOf("") }
    val weekendDates = remember {
        val list = mutableListOf<String>()
        val cal = Calendar.getInstance()
        cal.add(Calendar.HOUR_OF_DAY, 24)
        val sdf = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)

        while (list.size < 2) {
            val d = cal.get(Calendar.DAY_OF_WEEK)
            if (d == Calendar.SUNDAY || d == Calendar.MONDAY) {
                list.add(sdf.format(cal.time))
            }
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        list
    }
    var weekendSelectedDate by remember { mutableStateOf(if (weekendDates.isNotEmpty()) weekendDates[0] else "") }
    val weekendTimeOptions = listOf("9:30 AM- 3:30PM", "10:30 AM- 4:30PM", "11:30 AM- 5:30PM", "12:30 PM- 6:30PM")
    var weekendSelectedTime by remember { mutableStateOf(weekendTimeOptions[0]) }

    // General & Vacation State
    val initialCal = remember(isVacation) {
        Calendar.getInstance().apply {
            if (!isVacation) add(Calendar.HOUR_OF_DAY, 24) else add(Calendar.HOUR_OF_DAY, 1)
        }
    }
    var outDateMillis by remember { mutableLongStateOf(initialCal.timeInMillis) }
    var inDateMillis by remember { mutableLongStateOf(initialCal.timeInMillis) }
    var outHour by remember { mutableIntStateOf(initialCal.get(Calendar.HOUR_OF_DAY).coerceIn(6, 22)) }
    var outMinute by remember { mutableIntStateOf(initialCal.get(Calendar.MINUTE).coerceIn(0, 59)) }

    val initialInCal = remember(isVacation) {
        Calendar.getInstance().apply {
            if (!isVacation) add(Calendar.HOUR_OF_DAY, 27) else add(Calendar.HOUR_OF_DAY, 4)
        }
    }
    var inHour by remember { mutableIntStateOf(initialInCal.get(Calendar.HOUR_OF_DAY).coerceIn(6, 20)) }
    var inMinute by remember { mutableIntStateOf(initialInCal.get(Calendar.MINUTE).coerceIn(0, 59)) }

    val displayDateFmt = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
    val submitDateFmt = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
    val timeFmt = SimpleDateFormat("hh:mm a", Locale.ENGLISH)

    val todayStartMillis = remember {
        Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    val maxOutDateMillis = remember(isVacation) {
        if (isVacation) null
        else Calendar.getInstance().apply {
            timeInMillis = todayStartMillis
            add(Calendar.DAY_OF_YEAR, 30)
        }.timeInMillis
    }

    val maxInDateMillis = remember(outDateMillis, spanDays) {
        Calendar.getInstance().apply {
            timeInMillis = outDateMillis
            add(Calendar.DAY_OF_YEAR, spanDays)
        }.timeInMillis
    }

    fun formatTimeDisplay(hour: Int, min: Int): String {
        val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, min) }
        return timeFmt.format(cal.time)
    }

    var showOutDatePicker by remember { mutableStateOf(false) }
    var showInDatePicker by remember { mutableStateOf(false) }
    var showOutTimePicker by remember { mutableStateOf(false) }
    var showInTimePicker by remember { mutableStateOf(false) }

    if (showOutDatePicker) {
        FormDatePickerDialog(
            initialDateMillis = outDateMillis,
            minDateMillis = todayStartMillis,
            maxDateMillis = maxOutDateMillis,
            onDateSelected = {
                outDateMillis = it
                val newMaxIn = Calendar.getInstance().apply {
                    timeInMillis = it
                    add(Calendar.DAY_OF_YEAR, spanDays)
                }.timeInMillis
                if (inDateMillis !in outDateMillis..newMaxIn) {
                    inDateMillis = outDateMillis
                }
                showOutDatePicker = false
            },
            onDismiss = { showOutDatePicker = false }
        )
    }
    if (showInDatePicker) {
        FormDatePickerDialog(
            initialDateMillis = inDateMillis,
            minDateMillis = outDateMillis,
            maxDateMillis = maxInDateMillis,
            onDateSelected = {
                inDateMillis = it
                showInDatePicker = false
            },
            onDismiss = { showInDatePicker = false }
        )
    }

    if (showOutTimePicker) {
        FormTimePickerDialog(initialHour = outHour, initialMinute = outMinute, onTimeSelected = { h, m ->
            if (h in 6..21 || (h == 22 && m == 0)) {
                outHour = h; outMinute = m; showOutTimePicker = false
            } else {
                Toast.makeText(context, "Out time must be between 06:00 AM and 10:00 PM", Toast.LENGTH_LONG).show()
            }
        }, onDismiss = { showOutTimePicker = false })
    }
    if (showInTimePicker) {
        FormTimePickerDialog(initialHour = inHour, initialMinute = inMinute, onTimeSelected = { h, m ->
            if (h in 6..19 || (h == 20 && m == 0)) {
                inHour = h; inMinute = m; showInTimePicker = false
            } else {
                Toast.makeText(context, "Return time must be between 06:00 AM and 08:00 PM", Toast.LENGTH_LONG).show()
            }
        }, onDismiss = { showInTimePicker = false })
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = Color.White,
        unfocusedTextColor = Color.White,
        focusedBorderColor = themePrimary,
        unfocusedBorderColor = Color(0xFF333333),
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent
    )

    Column(modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White) }
            Column(modifier = Modifier.padding(start = 8.dp)) {
                Text("New", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(type.toTitleCase(), color = themePrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(top = 16.dp).weight(1f)) {
            Text("Where are you going?", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))

            if (isWeekend) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(weekendPlaceOptions) { p ->
                        val isSelected = weekendSelectedPlace == p
                        Box(modifier = Modifier
                            .border(1.dp, if (isSelected) themePrimary else Color(0xFF333333), RoundedCornerShape(50))
                            .background(if (isSelected) themePrimary else Color.Transparent, RoundedCornerShape(50))
                            .clickable { weekendSelectedPlace = p }
                            .padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(p, color = if (isSelected) onThemePrimary else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            } else {
                OutlinedTextField(value = generalPlace, onValueChange = { if (it.length <= 20) generalPlace = it }, label = { Text("Place of Visit (max 20)", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = fieldColors, singleLine = true, shape = RoundedCornerShape(12.dp))
            }

            Spacer(Modifier.height(24.dp))
            Text("Purpose", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
            OutlinedTextField(value = purpose, onValueChange = { if (it.length <= 20) purpose = it }, placeholder = { Text("Brief reason for leave (max 20)", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = fieldColors, singleLine = true, shape = RoundedCornerShape(12.dp))

            if (isWeekend) {
                Spacer(Modifier.height(24.dp))
                Text("Contact Number", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                OutlinedTextField(value = contact, onValueChange = { if (it.length <= 10 && it.all { char -> char.isDigit() }) contact = it }, placeholder = { Text("+91", color = Color.Gray) }, modifier = Modifier.fillMaxWidth(), colors = fieldColors, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, shape = RoundedCornerShape(12.dp))

                Spacer(Modifier.height(24.dp))
                Text("When are you leaving?", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                var expandedWDate by remember { mutableStateOf(false) }
                @Suppress("DEPRECATION")
                ExposedDropdownMenuBox(expanded = expandedWDate, onExpandedChange = { expandedWDate = it }) {
                    OutlinedTextField(value = weekendSelectedDate, onValueChange = {}, readOnly = true, trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.Gray) }, modifier = Modifier.fillMaxWidth().menuAnchor(), colors = fieldColors, shape = RoundedCornerShape(12.dp))
                    ExposedDropdownMenu(expanded = expandedWDate, onDismissRequest = { expandedWDate = false }, modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                        weekendDates.forEach { option -> DropdownMenuItem(text = { Text(option, color = MaterialTheme.colorScheme.onSurface) }, onClick = { weekendSelectedDate = option; expandedWDate = false }) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                var expandedWTime by remember { mutableStateOf(false) }
                @Suppress("DEPRECATION")
                ExposedDropdownMenuBox(expanded = expandedWTime, onExpandedChange = { expandedWTime = it }) {
                    OutlinedTextField(value = weekendSelectedTime, onValueChange = {}, readOnly = true, trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.Gray) }, modifier = Modifier.fillMaxWidth().menuAnchor(), colors = fieldColors, shape = RoundedCornerShape(12.dp))
                    ExposedDropdownMenu(expanded = expandedWTime, onDismissRequest = { expandedWTime = false }, modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                        weekendTimeOptions.forEach { option -> DropdownMenuItem(text = { Text(option, color = MaterialTheme.colorScheme.onSurface) }, onClick = { weekendSelectedTime = option; expandedWTime = false }) }
                    }
                }
            } else {
                Spacer(Modifier.height(24.dp))
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Leave", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                        OutlinedCard(onClick = { showOutDatePicker = true }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent), border = BorderStroke(1.dp, Color(0xFF333333))) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Lucide.CalendarDays, null, tint = themePrimary, modifier = Modifier.size(16.dp))
                                Text(displayDateFmt.format(Date(outDateMillis)), color = Color.White, modifier = Modifier.padding(start = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedCard(onClick = { showOutTimePicker = true }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent), border = BorderStroke(1.dp, Color(0xFF333333))) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Lucide.Clock, null, tint = themePrimary, modifier = Modifier.size(16.dp))
                                Text(formatTimeDisplay(outHour, outMinute), color = Color.White, modifier = Modifier.padding(start = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Return", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 8.dp))
                        OutlinedCard(onClick = { showInDatePicker = true }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent), border = BorderStroke(1.dp, Color(0xFF333333))) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Lucide.CalendarDays, null, tint = themePrimary, modifier = Modifier.size(16.dp))
                                Text(displayDateFmt.format(Date(inDateMillis)), color = Color.White, modifier = Modifier.padding(start = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        OutlinedCard(onClick = { showInTimePicker = true }, modifier = Modifier.fillMaxWidth().height(52.dp), colors = CardDefaults.cardColors(containerColor = Color.Transparent), border = BorderStroke(1.dp, Color(0xFF333333))) {
                            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Lucide.Clock, null, tint = themePrimary, modifier = Modifier.size(16.dp))
                                Text(formatTimeDisplay(inHour, inMinute), color = Color.White, modifier = Modifier.padding(start = 12.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }
                }
            }
        }

        val canProceed = if (isWeekend) purpose.isNotBlank() && contact.length == 10 else generalPlace.isNotBlank() && purpose.isNotBlank()

        Button(
            onClick = {
                if (!isWeekend) {
                    val now = System.currentTimeMillis()
                    val outCal = Calendar.getInstance().apply {
                        timeInMillis = outDateMillis
                        set(Calendar.HOUR_OF_DAY, outHour)
                        set(Calendar.MINUTE, outMinute)
                        set(Calendar.SECOND, 0)
                    }
                    val inCal = Calendar.getInstance().apply {
                        timeInMillis = inDateMillis
                        set(Calendar.HOUR_OF_DAY, inHour)
                        set(Calendar.MINUTE, inMinute)
                        set(Calendar.SECOND, 0)
                    }

                    if (!isVacation && outCal.timeInMillis - now < 86400000) {
                        onAlert("Invalid Time", "The selected date and time must be at least 24 hours from the current time.", false, null, null)
                        return@Button
                    }
                    if (inCal.timeInMillis <= outCal.timeInMillis) {
                        onAlert("Invalid Time", "If the dates are the same, 'Return Time' should be greater than 'Leave Time'.", false, null, null)
                        return@Button
                    }
                }
                showConfirmSheet = true
            },
            enabled = canProceed,
            modifier = Modifier.fillMaxWidth().padding(24.dp).height(56.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = themePrimary,
                disabledContainerColor = Color(0xFF151515),
                contentColor = onThemePrimary,
                disabledContentColor = Color(0xFF555555)
            ),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("Review request", fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }

    if (showConfirmSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val finalPlace = if (isWeekend) weekendSelectedPlace else generalPlace
        val headerLabel = if (isVacation) "Apply for vacation request" else "Apply for ${type.lowercase(Locale.getDefault())} outing"

        ModalBottomSheet(
            onDismissRequest = { showConfirmSheet = false },
            sheetState = sheetState,
            containerColor = Color(0xFF1E1E1E)
        ) {
            Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp).padding(bottom = 32.dp)) {
                Text(headerLabel, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text("Check the details before this goes to VTOP.", color = Color.Gray, fontSize = 14.sp)

                Spacer(Modifier.height(24.dp))

                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF2D2E33)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("Place", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
                            Text(finalPlace, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
                        }
                        Spacer(Modifier.height(16.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Text("Purpose", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
                            Text(purpose, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
                        }
                        Spacer(Modifier.height(16.dp))
                        if (isWeekend) {
                            val outT = weekendSelectedTime.substringBefore("-").trim()
                            val inT = weekendSelectedTime.substringAfter("-").trim()
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text("Leaving", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
                                Text("${formatDate(weekendSelectedDate )} · $outT", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text("Returning", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
                                Text("${formatDate(weekendSelectedDate)} · $inT", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
                            }
                        } else {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text("Leaving", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
                                Text("${displayDateFmt.format(Date(outDateMillis))} · ${formatTimeDisplay(outHour, outMinute)}", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
                            }
                            Spacer(Modifier.height(16.dp))
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Text("Returning", color = Color.LightGray, fontSize = 14.sp, modifier = Modifier.weight(0.35f))
                                Text("${displayDateFmt.format(Date(inDateMillis))} · ${formatTimeDisplay(inHour, inMinute)}", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(0.65f))
                            }
                        }
                    }
                }

                Spacer(Modifier.height(24.dp))

                Button(
                    onClick = {
                        isSubmitting = true
                        val reqStart = if (isWeekend) (parseOutingDateMillis(weekendSelectedDate) ?: outDateMillis) else outDateMillis
                        val reqEnd = if (isWeekend) reqStart else inDateMillis

                        val callback = FetchCallback { data ->
                            coroutineScope.launch {
                                isSubmitting = false
                                sheetState.hide()
                                showConfirmSheet = false

                                val error = data?.get("error")
                                val success = data?.get("success")

                                if (error != null) {
                                    val isOverlap = error.contains("already applied", ignoreCase = true)
                                    val conflict = if (isOverlap) findOverlappingOuting(existingOutings, reqStart, reqEnd) else null
                                    if (conflict != null) {
                                        val rangeStr = if (conflict.type.equals("WEEKEND", true) || conflict.fromDate == conflict.toDate) {
                                            formatDate(conflict.fromDate )
                                        } else {
                                            "${formatDate(conflict.fromDate )} – ${formatDate(conflict.toDate )}"
                                        }
                                        val enrichedMsg = "$error\n\nExisting ${conflict.type.toTitleCase()} Outing:\n• ${conflict.place} (${conflict.purpose})\n• Dates: $rangeStr\n• Status: ${conflict.status.toTitleCase()}"
                                        onAlert("Request Failed", enrichedMsg, false, "View Outing") {
                                            onJumpToOuting(conflict)
                                        }
                                    } else {
                                        onAlert("Request Failed", error, false, null, null)
                                    }
                                } else if (success != null) {
                                    onAlert("Success", success, true, null, null)
                                    onDismiss()
                                } else {
                                    onAlert("Error", "An unknown error occurred while submitting.", false, null, null)
                                }
                            }
                        }

                        if (isWeekend) {
                            onSubmitWeekend(weekendSelectedPlace, purpose, weekendSelectedDate, weekendSelectedTime, contact, callback)
                        } else {
                            val subOutDate = submitDateFmt.format(Date(outDateMillis))
                            val subInDate = submitDateFmt.format(Date(inDateMillis))
                            val subOutTime = String.format(Locale.ENGLISH, "%02d:%02d", outHour, outMinute)
                            val subInTime = String.format(Locale.ENGLISH, "%02d:%02d", inHour, inMinute)
                            if (isVacation) {
                                onSubmitVacation(generalPlace, purpose, subOutDate, subInDate, subOutTime, subInTime, callback)
                            } else {
                                onSubmitGeneral(generalPlace, purpose, subOutDate, subInDate, subOutTime, subInTime, callback)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = themePrimary),
                    shape = RoundedCornerShape(28.dp)
                ) {
                    if (isSubmitting) CircularProgressIndicator(color = onThemePrimary, modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    else Text("Confirm and apply", color = onThemePrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }

                Spacer(Modifier.height(12.dp))

                TextButton(
                    onClick = { showConfirmSheet = false },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Go back and edit", color = themePrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
fun InAppPdfViewer(pdfFile: File, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val themePrimary = MaterialTheme.colorScheme.primary
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val displayMetrics = LocalContext.current.resources.displayMetrics

    LaunchedEffect(pdfFile) {
        withContext(Dispatchers.IO) {
            try {
                val fileDescriptor = ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(fileDescriptor)
                val page = pdfRenderer.openPage(0)

                val scaleFactor = (displayMetrics.widthPixels.toFloat() / page.width).coerceAtMost(2f)
                val width = (page.width * scaleFactor).roundToInt()
                val height = (page.height * scaleFactor).roundToInt()

                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                pdfRenderer.close()
                fileDescriptor.close()
                bitmap = bmp
            } catch (_: Exception) {}
        }
    }

    DisposableEffect(bitmap) {
        val current = bitmap
        onDispose {
            current?.recycle()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)) {
            Row(modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, null, tint = MaterialTheme.colorScheme.onSurface) }
                Text("Outpass Document", color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                IconButton(onClick = { savePdfToDownloads(context, pdfFile, pdfFile.name) }) {
                    Icon(Lucide.FileDown, null, tint = themePrimary)
                }
            }
            Box(modifier = Modifier
                .weight(1f)
                .fillMaxWidth(), contentAlignment = Alignment.Center) {
                bitmap?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    scale = (scale * zoom).coerceIn(1f, 5f); offset += pan
                                }
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            ),
                        contentScale = ContentScale.Fit
                    )
                } ?: CircularProgressIndicator(color = themePrimary)
            }
        }
    }
}