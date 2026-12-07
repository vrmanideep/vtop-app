@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.composables.icons.lucide.Activity
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Filter
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Lucide
import com.vtop.telemetry.model.TelemetryEvent
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.viewer.TelemetryFilter
import com.vtop.telemetry.viewer.TelemetrySessionInfo
import com.vtop.telemetry.viewer.TelemetryViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val StatusInfoColor = Color(0xFF3B82F6)
private val StatusWarnColor = Color(0xFFF59E0B)
private val StatusErrorColor = Color(0xFFF87171)
private val StatusSuccessColor = Color(0xFF4ADE80)
private val StatusDebugColor = Color(0xFF94A3B8)

private enum class QuickSeverityFilter(val label: String) {
    ALL("All Levels"),
    ERRORS("Errors"),
    WARNINGS("Warnings"),
    SLOW("Slow >2s")
}

private data class PairedHttpCall(
    val uid: String,
    val method: String,
    val path: String,
    val fullUrl: String,
    val statusCode: Int?,
    val durationMs: Long?,
    val startTimestamp: Long,
    val endTimestamp: Long,
    val isError: Boolean,
    val requestEvent: TelemetryEvent?,
    val responseEvent: TelemetryEvent
)

private fun extractDurationMs(event: TelemetryEvent): Long? {
    val metaVal = event.metadata["durationMs"]
    when (metaVal) {
        is Number -> return metaVal.toLong()
        is String -> metaVal.toLongOrNull()?.let { return it }
    }
    val msgMatch = Regex("""\((\d+)ms\)""").find(event.message)
    return msgMatch?.groupValues?.getOrNull(1)?.toLongOrNull()
}

private fun extractStatusCode(event: TelemetryEvent): Int? {
    val metaVal = event.metadata["status"]
    when (metaVal) {
        is Number -> return metaVal.toInt()
        is String -> metaVal.toIntOrNull()?.let { return it }
    }
    val msgMatch = Regex("""<--\s*(\d{3})\b""").find(event.message)
    return msgMatch?.groupValues?.getOrNull(1)?.toIntOrNull()
}

private fun extractEndpointPath(urlOrMsg: String): String {
    return try {
        val uri = URI(urlOrMsg)
        uri.path?.takeIf { it.isNotBlank() } ?: urlOrMsg
    } catch (_: Exception) {
        urlOrMsg
    }
}

private fun buildPairedHttpCalls(events: List<TelemetryEvent>): List<PairedHttpCall> {
    val pendingByKey = ArrayDeque<Pair<String, TelemetryEvent>>()
    val calls = mutableListOf<PairedHttpCall>()

    events.forEachIndexed { idx, ev ->
        val isHttpTag = ev.tag.equals("HTTP", ignoreCase = true) ||
                ev.message.startsWith("-->") ||
                ev.message.startsWith("<--")
        if (!isHttpTag) return@forEachIndexed

        val rawUrl = ev.metadata["url"]?.toString().orEmpty()
        val method = ev.metadata["method"]?.toString().orEmpty().ifBlank {
            Regex("""(?:-->|<--\s*\d{3}|<--\s*ERR)\s+([A-Z]+)""").find(ev.message)?.groupValues?.getOrNull(1) ?: "REQ"
        }
        val path = if (rawUrl.isNotBlank()) {
            extractEndpointPath(rawUrl)
        } else {
            Regex("""(/vtop/\S+)""").find(ev.message)?.groupValues?.getOrNull(1) ?: ev.message
        }
        val key = "$method|$path"

        if (ev.message.startsWith("-->")) {
            pendingByKey.addLast(key to ev)
        } else if (ev.message.startsWith("<--")) {
            val matchedEntry = pendingByKey.firstOrNull { it.first == key }
            if (matchedEntry != null) {
                pendingByKey.remove(matchedEntry)
            }
            val reqEv = matchedEntry?.second
            val status = extractStatusCode(ev)
            val duration = extractDurationMs(ev) ?: reqEv?.let { (ev.timestamp - it.timestamp).coerceAtLeast(0L) }
            val isErr = ev.level.name.equals("ERROR", true) || (status != null && status >= 400) || ev.message.contains("ERR")

            calls.add(
                PairedHttpCall(
                    uid = "res_${idx}_${ev.id}_${ev.timestamp}",
                    method = method,
                    path = path,
                    fullUrl = rawUrl.ifBlank { path },
                    statusCode = status,
                    durationMs = duration,
                    startTimestamp = reqEv?.timestamp ?: ev.timestamp,
                    endTimestamp = ev.timestamp,
                    isError = isErr,
                    requestEvent = reqEv,
                    responseEvent = ev
                )
            )
        }
    }

    pendingByKey.forEachIndexed { idx, (_, reqEv) ->
        val rawUrl = reqEv.metadata["url"]?.toString().orEmpty()
        val method = reqEv.metadata["method"]?.toString().orEmpty().ifBlank { "REQ" }
        val path = if (rawUrl.isNotBlank()) extractEndpointPath(rawUrl) else reqEv.message
        calls.add(
            PairedHttpCall(
                uid = "req_${idx}_${reqEv.id}_${reqEv.timestamp}",
                method = method,
                path = path,
                fullUrl = rawUrl.ifBlank { path },
                statusCode = null,
                durationMs = null,
                startTimestamp = reqEv.timestamp,
                endTimestamp = reqEv.timestamp,
                isError = false,
                requestEvent = reqEv,
                responseEvent = reqEv
            )
        )
    }

    return calls.sortedBy { it.startTimestamp }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelemetryScreen(
    vm: TelemetryViewModel = viewModel(),
    onBack: () -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val eventsListState = rememberLazyListState()
    val httpListState = rememberLazyListState()

    val sessions by vm.sessions.collectAsState()
    val selectedSession by vm.selectedSession.collectAsState()
    val statistics by vm.statistics.collectAsState()
    val events by vm.filteredEvents.collectAsState()

    var showSessionSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var selectedEvent by remember { mutableStateOf<TelemetryEvent?>(null) }
    var activeModule by remember { mutableStateOf<TelemetryModule?>(null) }
    var activeSeverityFilter by remember { mutableStateOf(QuickSeverityFilter.ALL) }
    var selectedViewTab by remember { mutableIntStateOf(0) } // 0 = All Events, 1 = HTTP Inspector

    // Arrow-controlled minimize/maximize for search + summary metrics
    var isOverviewExpanded by remember { mutableStateOf(true) }
    val overviewArrowRotation by animateFloatAsState(
        targetValue = if (isOverviewExpanded) 180f else 0f,
        label = "overviewArrow"
    )

    // Reset scroll safely when switching sessions
    LaunchedEffect(selectedSession?.sessionId) {
        runCatching { eventsListState.scrollToItem(0) }
        runCatching { httpListState.scrollToItem(0) }
    }

    val displayedEvents = remember(events, activeSeverityFilter) {
        when (activeSeverityFilter) {
            QuickSeverityFilter.ALL -> events
            QuickSeverityFilter.ERRORS -> events.filter {
                it.level.name.equals("ERROR", true) || it.level.name.equals("FATAL", true)
            }
            QuickSeverityFilter.WARNINGS -> events.filter {
                it.level.name.startsWith("WARN", true)
            }
            QuickSeverityFilter.SLOW -> events.filter {
                (extractDurationMs(it) ?: 0L) >= 2000L
            }
        }
    }

    val pairedHttpCalls = remember(displayedEvents) {
        buildPairedHttpCalls(displayedEvents)
    }

    val activeFilterCount = (if (activeModule != null) 1 else 0) +
            (if (activeSeverityFilter != QuickSeverityFilter.ALL) 1 else 0)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Telemetry",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            selectedSession?.let { session ->
                                try {
                                    val logFile = File(context.filesDir, "telemetry/${session.sessionId}.jsonl")
                                    if (logFile.exists()) {
                                        val uri = FileProvider.getUriForFile(
                                            context,
                                            "${context.packageName}.provider",
                                            logFile
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "*/*"
                                            putExtra(Intent.EXTRA_STREAM, uri)
                                            putExtra(Intent.EXTRA_SUBJECT, "Telemetry: ${session.sessionId}.jsonl")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(Intent.createChooser(shareIntent, "Share Telemetry File"))
                                    } else {
                                        Toast.makeText(context, "Log file not found.", Toast.LENGTH_SHORT).show()
                                    }
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to share log file.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = selectedSession != null
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share Session")
                    }

                    IconButton(onClick = { vm.refreshSessions() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Sessions")
                    }

                    IconButton(
                        onClick = { vm.deleteSelectedSession() },
                        enabled = selectedSession != null
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Delete Session",
                            tint = if (selectedSession != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Session Selector Pill + Arrow Minimize/Maximize Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = sessions.isNotEmpty()) { showSessionSheet = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Lucide.Activity,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedSession?.sessionId ?: "No Captured Sessions",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        selectedSession?.let { s ->
                            Text(
                                text = "${s.eventCount} events · ${s.readableSize} · ${formatTimestampOnly(s.lastModified)}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Lucide.ChevronDown,
                        contentDescription = "Switch Session",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }

                if (statistics != null) {
                    Spacer(Modifier.width(4.dp))
                    IconButton(
                        onClick = { isOverviewExpanded = !isOverviewExpanded },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isOverviewExpanded) "Minimize Overview" else "Maximize Overview",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.rotate(overviewArrowRotation)
                        )
                    }
                }
            }

            if (statistics == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Lucide.Activity,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "No Telemetry Session Selected",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Enable Developer Debug Logs in Settings to record",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                        )
                    }
                }
                return@Column
            }

            val stats = statistics!!

            // Arrow-togglable Search + Summary Metrics Card
            AnimatedVisibility(
                visible = isOverviewExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = search,
                        onValueChange = {
                            search = it
                            vm.setSearchQuery(it)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search events, tags, endpoints...", fontSize = 13.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        trailingIcon = {
                            if (search.isNotEmpty()) {
                                IconButton(onClick = {
                                    search = ""
                                    vm.setSearchQuery("")
                                }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                        )
                    )

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TelemetryStatPill("EVENTS", stats.totalEvents.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                                TelemetryStatPill("SUCCESS", stats.successCount.toString(), StatusSuccessColor, Modifier.weight(1f))
                                TelemetryStatPill("WARNINGS", stats.warningCount.toString(), StatusWarnColor, Modifier.weight(1f))
                                TelemetryStatPill("ERRORS", stats.errorCount.toString(), StatusErrorColor, Modifier.weight(1f))
                                TelemetryStatPill("DURATION", formatDuration(stats.durationMillis), MaterialTheme.colorScheme.primary, Modifier.weight(1.15f))
                            }

                            if (stats.moduleCounts.isNotEmpty()) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    stats.moduleCounts.entries.forEachIndexed { index, entry ->
                                        val palette = listOf(
                                            MaterialTheme.colorScheme.primary,
                                            StatusSuccessColor,
                                            StatusWarnColor,
                                            Color(0xFFA855F7),
                                            Color(0xFF2DD4BF)
                                        )
                                        val barColor = palette[index % palette.size]
                                        val fraction = (entry.value.toFloat() / stats.totalEvents.coerceAtLeast(1)).coerceIn(0.05f, 1f)

                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = entry.key.name,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.width(84.dp)
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(8.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxHeight()
                                                        .fillMaxWidth(fraction)
                                                        .clip(CircleShape)
                                                        .background(barColor)
                                                )
                                            }
                                            Text(
                                                text = "${entry.value} evts",
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                textAlign = TextAlign.End,
                                                modifier = Modifier.width(64.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // View Mode Tabs: All Events vs. HTTP Network Inspector
            TabRow(
                selectedTabIndex = selectedViewTab,
                containerColor = Color.Transparent,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) },
                indicator = { tabPositions ->
                    if (selectedViewTab < tabPositions.size) {
                        TabRowDefaults.SecondaryIndicator(
                            modifier = Modifier.tabIndicatorOffset(tabPositions[selectedViewTab]),
                            color = MaterialTheme.colorScheme.primary,
                            height = 3.dp
                        )
                    }
                }
            ) {
                Tab(
                    selected = selectedViewTab == 0,
                    onClick = { selectedViewTab = 0 },
                    text = {
                        Text(
                            text = "All Events (${displayedEvents.size})",
                            fontSize = 13.sp,
                            fontWeight = if (selectedViewTab == 0) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Tab(
                    selected = selectedViewTab == 1,
                    onClick = { selectedViewTab = 1 },
                    text = {
                        Text(
                            text = "HTTP Inspector (${pairedHttpCalls.size})",
                            fontSize = 13.sp,
                            fontWeight = if (selectedViewTab == 1) FontWeight.Bold else FontWeight.Medium
                        )
                    },
                    selectedContentColor = MaterialTheme.colorScheme.onSurface,
                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Clean Compact Filter Bar (opens structured Filter Bottom Sheet + Jump to Error)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = { showFilterSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    color = if (activeFilterCount > 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        1.dp,
                        if (activeFilterCount > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Lucide.Filter,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            val summary = buildList {
                                if (activeSeverityFilter != QuickSeverityFilter.ALL) add(activeSeverityFilter.label)
                                activeModule?.let { add(it.name) }
                            }.joinToString(" · ").ifBlank { "Filter by level or module" }

                            Text(
                                text = summary,
                                fontSize = 12.sp,
                                fontWeight = if (activeFilterCount > 0) FontWeight.Bold else FontWeight.Medium,
                                color = if (activeFilterCount > 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (activeFilterCount > 0) {
                            Text(
                                text = "Reset",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable {
                                        activeSeverityFilter = QuickSeverityFilter.ALL
                                        activeModule = null
                                        vm.setFilter(TelemetryFilter.NONE)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                if (stats.errorCount > 0) {
                    Surface(
                        onClick = {
                            selectedViewTab = 0
                            activeSeverityFilter = QuickSeverityFilter.ALL
                            val errIdx = displayedEvents.indexOfFirst {
                                it.level.name.equals("ERROR", true) || it.level.name.equals("FATAL", true)
                            }
                            if (errIdx >= 0) {
                                coroutineScope.launch { eventsListState.animateScrollToItem(errIdx) }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = StatusErrorColor.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusErrorColor.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "Jump Error (${stats.errorCount})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = StatusErrorColor,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }

            // Content Stream: All Events OR Paired HTTP Waterfall
            if (selectedViewTab == 0) {
                LazyColumn(
                    state = eventsListState,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(
                        items = displayedEvents,
                        key = { idx, event -> "${idx}_${event.id}_${event.timestamp}" }
                    ) { _, event ->
                        TelemetryEventCard(event = event) {
                            selectedEvent = event
                        }
                    }
                }
            } else {
                val sessionStartMs = remember(pairedHttpCalls) {
                    pairedHttpCalls.minOfOrNull { it.startTimestamp } ?: 0L
                }
                val sessionSpanMs = remember(pairedHttpCalls, sessionStartMs) {
                    val maxEnd = pairedHttpCalls.maxOfOrNull { it.endTimestamp } ?: sessionStartMs
                    (maxEnd - sessionStartMs).coerceAtLeast(1L)
                }

                if (pairedHttpCalls.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No HTTP calls match current filters",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        state = httpListState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(
                            items = pairedHttpCalls,
                            key = { idx, call -> "${idx}_${call.uid}" }
                        ) { _, call ->
                            HttpInspectorCallCard(
                                call = call,
                                sessionStartMs = sessionStartMs,
                                sessionSpanMs = sessionSpanMs,
                                onClick = { selectedEvent = call.responseEvent }
                            )
                        }
                    }
                }
            }
        }
    }

    // Structured Filter Bottom Sheet
    if (showFilterSheet && statistics != null) {
        val stats = statistics!!
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Filter Telemetry",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = {
                            activeSeverityFilter = QuickSeverityFilter.ALL
                            activeModule = null
                            vm.setFilter(TelemetryFilter.NONE)
                            showFilterSheet = false
                        }
                    ) {
                        Text("Reset All", fontWeight = FontWeight.Bold)
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "SEVERITY / LATENCY",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuickSeverityFilter.entries.forEach { sev ->
                            val isSelected = activeSeverityFilter == sev
                            Surface(
                                onClick = { activeSeverityFilter = sev },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = sev.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp)
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "MODULE",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val moduleOptions: List<Pair<TelemetryModule?, String>> =
                        listOf(null to "All Modules (${stats.totalEvents})") +
                                stats.moduleCounts.entries.map { it.key to "${it.key.name} (${it.value})" }

                    moduleOptions.forEach { (mod, label) ->
                        val isSelected = activeModule == mod
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    activeModule = mod
                                    vm.setFilter(if (mod == null) TelemetryFilter.NONE else TelemetryFilter(module = mod))
                                    showFilterSheet = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                fontSize = 14.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Session Picker Bottom Sheet
    if (showSessionSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showSessionSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.6f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Telemetry Sessions",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${sessions.size} total",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(
                        items = sessions,
                        key = { idx, session -> "${idx}_${session.sessionId}" }
                    ) { _, session ->
                        SessionSheetRow(
                            session = session,
                            isSelected = selectedSession?.sessionId == session.sessionId,
                            onSelect = {
                                showSessionSheet = false
                                vm.openSession(session)
                            },
                            onDelete = { vm.deleteSession(session) }
                        )
                    }
                }
            }
        }
    }

    // Event Detail Bottom Sheet
    selectedEvent?.let { event ->
        EventDetailSheet(event = event, onDismiss = { selectedEvent = null })
    }
}

@Composable
private fun TelemetryStatPill(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Black,
            color = valueColor
        )
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            letterSpacing = 0.5.sp
        )
    }
}

@Composable
private fun SessionSheetRow(
    session: TelemetrySessionInfo,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onSelect)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.sessionId,
                fontSize = 14.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${session.eventCount} events · ${session.readableSize} · ${formatTimestampOnly(session.lastModified)}",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }

        IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Default.DeleteOutline,
                contentDescription = "Delete session",
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun HttpInspectorCallCard(
    call: PairedHttpCall,
    sessionStartMs: Long,
    sessionSpanMs: Long,
    onClick: () -> Unit
) {
    val latencyColor = when {
        call.isError -> StatusErrorColor
        (call.durationMs ?: 0L) >= 2000L -> StatusErrorColor
        (call.durationMs ?: 0L) >= 500L -> StatusWarnColor
        else -> StatusSuccessColor
    }
    val statusBadgeColor = when {
        call.isError -> StatusErrorColor
        call.statusCode != null && call.statusCode in 200..299 -> StatusSuccessColor
        call.statusCode != null && call.statusCode in 300..399 -> StatusWarnColor
        else -> StatusInfoColor
    }

    val offsetFraction = ((call.startTimestamp - sessionStartMs).toFloat() / sessionSpanMs.toFloat()).coerceIn(0f, 0.95f)
    val widthFraction = (((call.durationMs ?: 20L).toFloat()) / sessionSpanMs.toFloat()).coerceIn(0.03f, 1f - offsetFraction)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (call.isError) StatusErrorColor.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = call.method,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Surface(
                    color = statusBadgeColor.copy(alpha = 0.15f),
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = call.statusCode?.toString() ?: if (call.isError) "ERR" else "PENDING",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Black,
                        color = statusBadgeColor,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Spacer(Modifier.weight(1f))

                call.durationMs?.let { dur ->
                    Surface(
                        color = latencyColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = formatDuration(dur),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                            color = latencyColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    text = "+${formatDuration(call.startTimestamp - sessionStartMs)}",
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Lucide.Globe,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = call.path,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                val barOffset = maxWidth * offsetFraction
                val barWidth = maxWidth * widthFraction
                Box(
                    modifier = Modifier
                        .offset(x = barOffset)
                        .width(barWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(latencyColor)
                )
            }
        }
    }
}

@Composable
private fun TelemetryEventCard(event: TelemetryEvent, onClick: () -> Unit) {
    val levelColor = getLevelColor(event.level.name)
    val durationMs = remember(event) { extractDurationMs(event) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp)
                ) {
                    Surface(
                        color = levelColor.copy(alpha = 0.15f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = event.level.name.take(4),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                            color = levelColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = event.module.name,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (event.tag.isNotBlank()) {
                        Text(
                            text = event.tag,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (durationMs != null && durationMs >= 1000L) {
                        Surface(
                            color = StatusWarnColor.copy(alpha = 0.15f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = formatDuration(durationMs),
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Black,
                                color = StatusWarnColor,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                Text(
                    text = formatTimestampOnly(event.timestamp),
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = event.message,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EventDetailSheet(event: TelemetryEvent, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var expandJson by remember { mutableStateOf(false) }
    val levelColor = getLevelColor(event.level.name)
    val prettyJson = remember(event) {
        com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(event)
    }
    val endpointUrl = remember(event) {
        event.metadata["url"]?.toString()?.takeIf { it.isNotBlank() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = levelColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = event.level.name,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = levelColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = event.module.name,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatTimestampFull(event.timestamp),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = event.message,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { copyToClipboard(context, "Event JSON", prettyJson) },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy JSON", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    if (endpointUrl != null) {
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "Endpoint URL", endpointUrl) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(Lucide.Globe, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy URL", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
            }

            item {
                Text(
                    text = "CONTEXT METRICS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp)
                )

                DetailRowThemed("Tag", event.tag)
                DetailRowThemed("Thread", event.thread)
                DetailRowThemed("PID", event.pid.toString())

                event.metadata.forEach { (key, value) ->
                    DetailRowThemed(key, value?.toString() ?: "null")
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expandJson = !expandJson }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (expandJson) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Raw Payload",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (expandJson) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    ) {
                        Text(
                            text = prettyJson,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailRowThemed(key: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = key,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.38f)
        )
        Text(
            text = value,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.62f)
        )
    }
}

private fun getLevelColor(level: String): Color = when (level.uppercase(Locale.ENGLISH)) {
    "INFO" -> StatusInfoColor
    "WARN", "WARNING" -> StatusWarnColor
    "ERROR", "FATAL" -> StatusErrorColor
    "SUCCESS", "SUCC" -> StatusSuccessColor
    else -> StatusDebugColor
}

private fun formatTimestampOnly(millis: Long): String {
    return SimpleDateFormat("HH:mm:ss.SSS", Locale.getDefault()).format(Date(millis))
}

private fun formatTimestampFull(millis: Long): String {
    return SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault()).format(Date(millis))
}

private fun formatDuration(millis: Long): String {
    if (millis < 1000) return "${millis}ms"
    val seconds = millis / 1000
    if (seconds < 60) return "${seconds}.${millis % 1000}s"
    val minutes = seconds / 60
    return "${minutes}m ${seconds % 60}s"
}