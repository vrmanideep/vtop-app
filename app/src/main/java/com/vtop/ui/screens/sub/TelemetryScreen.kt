@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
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
import com.composables.icons.lucide.Archive
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.FileText
import com.composables.icons.lucide.Filter
import com.composables.icons.lucide.FolderUp
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.Lucide
import com.vtop.telemetry.model.TelemetryEvent
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.viewer.TelemetryFilter
import com.vtop.telemetry.viewer.TelemetrySessionInfo
import com.vtop.telemetry.viewer.TelemetryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URI
import java.net.URLDecoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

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

private data class PendingHttpRequest(
    val key: String,
    val event: TelemetryEvent
)

private data class ModuleFilterOption(
    val module: TelemetryModule?,
    val label: String
)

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
    val meta = event.metadata
    when (val metaVal = meta["durationMs"]) {
        is Number -> return metaVal.toLong()
        is String -> metaVal.toLongOrNull()?.let { return it }
    }
    val msgMatch = Regex("""\((\d+)ms\)""").find(event.message)
    return msgMatch?.groupValues?.getOrNull(1)?.toLongOrNull()
}

private fun extractStatusCode(event: TelemetryEvent): Int? {
    val meta = event.metadata
    when (val metaVal = meta["status"]) {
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

private fun formatFormEncodedBlock(raw: String): String {
    if (!raw.contains("=")) return raw
    return raw.split("&").joinToString("\n") { pair ->
        val idx = pair.indexOf('=')
        if (idx > 0) {
            val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
            val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
            "$k = $v"
        } else {
            pair
        }
    }
}

private fun buildPairedHttpCalls(events: List<TelemetryEvent>): List<PairedHttpCall> {
    val chronological = events.sortedBy { it.timestamp }
    val pendingQueue = ArrayDeque<PendingHttpRequest>()
    val calls = mutableListOf<PairedHttpCall>()

    chronological.forEachIndexed { idx, ev ->
        val evTag = ev.tag
        val evMsg = ev.message
        val evMeta = ev.metadata
        val evLevelName = ev.level.name

        val isHttpTag = evTag.equals("HTTP", ignoreCase = true) ||
                evMsg.startsWith("-->") ||
                evMsg.startsWith("<--")
        if (!isHttpTag) return@forEachIndexed

        val rawUrl = evMeta["url"]?.toString().orEmpty()
        val method = evMeta["method"]?.toString().orEmpty().ifBlank {
            Regex("""(?:-->|<--\s*\d{3}|<--\s*ERR)\s+([A-Z]+)""").find(evMsg)?.groupValues?.getOrNull(1) ?: "REQ"
        }
        val path = if (rawUrl.isNotBlank()) {
            extractEndpointPath(rawUrl)
        } else {
            Regex("""(/vtop/\S+)""").find(evMsg)?.groupValues?.getOrNull(1) ?: evMsg
        }
        val key = "$method|$path"

        val isResponseOrError = evMsg.startsWith("<--") ||
                evMeta["status"] != null ||
                evMeta["exception"] != null ||
                evLevelName.equals("ERROR", true) ||
                evLevelName.equals("FAILURE", true)

        if (!isResponseOrError) {
            pendingQueue.addLast(PendingHttpRequest(key, ev))
        } else {
            val matchedEntry = pendingQueue.firstOrNull { it.key == key }
            if (matchedEntry != null) {
                pendingQueue.remove(matchedEntry)
            }
            val reqEv = matchedEntry?.event
            val status = extractStatusCode(ev)
            val duration = extractDurationMs(ev) ?: reqEv?.let { (ev.timestamp - it.timestamp).coerceAtLeast(0L) }
            val isErr = evLevelName.equals("ERROR", true) ||
                    evLevelName.equals("FAILURE", true) ||
                    (status != null && status >= 400) ||
                    evMsg.contains("ERR") ||
                    evMeta["exception"] != null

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

    pendingQueue.forEachIndexed { idx, pending ->
        val reqEv = pending.event
        val reqMeta = reqEv.metadata
        val rawUrl = reqMeta["url"]?.toString().orEmpty()
        val method = reqMeta["method"]?.toString().orEmpty().ifBlank { "REQ" }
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

    return calls.sortedByDescending { it.startTimestamp }
}

private const val SAFE_CLIPBOARD_LIMIT = 250_000

@Suppress("UsePropertyAccessSyntax")
private fun copyToClipboard(context: Context, label: String, text: String) {
    if (text.length > SAFE_CLIPBOARD_LIMIT) {
        shareAsTextFile(context, label, text)
        return
    }
    try {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    } catch (_: Exception) {
        shareAsTextFile(context, label, text)
    }
}

private fun shareAsTextFile(context: Context, label: String, text: String) {
    try {
        val safeName = label.lowercase(Locale.ENGLISH).replace(Regex("[^a-z0-9]+"), "_").trim('_')
        val outFile = File(context.cacheDir, "${safeName}_${System.currentTimeMillis()}.txt")
        outFile.writeText(text, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            outFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, label)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        Toast.makeText(context, "Too large for clipboard — sharing as file", Toast.LENGTH_SHORT).show()
        context.startActivity(Intent.createChooser(shareIntent, "Share $label"))
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to copy or share $label.", Toast.LENGTH_SHORT).show()
    }
}

private fun shareZipFile(context: Context, zipFile: File, subject: String) {
    try {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.provider",
            zipFile
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, "Export Telemetry ZIP"))
    } catch (_: Exception) {
        Toast.makeText(context, "Unable to share ZIP archive.", Toast.LENGTH_SHORT).show()
    }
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
    val isBusy by vm.isBusy.collectAsState()

    var showSessionSheet by remember { mutableStateOf(false) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showExportMenu by remember { mutableStateOf(false) }
    var showDeleteAllDialog by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var selectedEvent by remember { mutableStateOf<TelemetryEvent?>(null) }
    var selectedPairedCall by remember { mutableStateOf<PairedHttpCall?>(null) }
    var activeModule by remember { mutableStateOf<TelemetryModule?>(null) }
    var activeSeverityFilter by remember { mutableStateOf(QuickSeverityFilter.ALL) }
    var selectedViewTab by remember { mutableIntStateOf(0) }

    val importArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importArchive(uri) { result ->
                val importedCount = result.importedSessions.size
                val skippedCount = result.skippedFiles
                if (importedCount > 0) {
                    val baseMsg = if (importedCount == 1) {
                        "Imported ${result.importedSessions.first().sessionId}"
                    } else {
                        "Imported $importedCount telemetry sessions"
                    }
                    val fullMsg = if (skippedCount > 0) "$baseMsg ($skippedCount skipped)" else baseMsg
                    Toast.makeText(context, fullMsg, Toast.LENGTH_SHORT).show()
                    showSessionSheet = false
                } else {
                    Toast.makeText(context, "No valid telemetry logs found in selected file.", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        vm.refreshSessions()
    }

    LaunchedEffect(selectedSession?.sessionId) {
        runCatching { eventsListState.scrollToItem(0) }
        runCatching { httpListState.scrollToItem(0) }

        val current = selectedSession
        val sessionId = current?.sessionId
        if (sessionId == null) {
            while (true) {
                delay(1.seconds)
                vm.refreshSessions()
            }
        } else if (!vm.isImportedSession(current)) {
            val logFile = current.file
            var lastLength = -1L
            while (true) {
                if (logFile.exists()) {
                    val currentLength = logFile.length()
                    if (currentLength != lastLength) {
                        lastLength = currentLength
                        vm.refreshSessions()
                        val latestInfo = vm.sessions.value.find { it.sessionId == sessionId } ?: current
                        vm.openSession(latestInfo)
                    }
                }
                delay(1.seconds)
            }
        }
    }

    val activeSessionHeader = remember(selectedSession, sessions) {
        selectedSession?.let { current ->
            sessions.find { it.file.absolutePath == current.file.absolutePath } ?: current
        }
    }

    val displayedEvents = remember(events, activeSeverityFilter) {
        val filtered = when (activeSeverityFilter) {
            QuickSeverityFilter.ALL -> events
            QuickSeverityFilter.ERRORS -> events.filter {
                val lvl = it.level.name
                lvl.equals("ERROR", true) || lvl.equals("FATAL", true)
            }
            QuickSeverityFilter.WARNINGS -> events.filter {
                it.level.name.startsWith("WARN", true)
            }
            QuickSeverityFilter.SLOW -> events.filter {
                (extractDurationMs(it) ?: 0L) >= 2000L
            }
        }
        filtered.mapIndexed { index, event -> index to event }
            .sortedWith(
                compareByDescending<Pair<Int, TelemetryEvent>> { it.second.timestamp }
                    .thenByDescending { it.first }
            )
            .map { it.second }
    }

    val allSessionHttpCalls = remember(events) {
        buildPairedHttpCalls(events)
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
                            importArchiveLauncher.launch(
                                arrayOf(
                                    "application/zip",
                                    "application/x-zip-compressed",
                                    "application/octet-stream",
                                    "text/plain",
                                    "*/*"
                                )
                            )
                        },
                        enabled = !isBusy
                    ) {
                        Icon(
                            imageVector = Lucide.FolderUp,
                            contentDescription = "Import Archive",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { showExportMenu = true },
                            enabled = sessions.isNotEmpty() && !isBusy
                        ) {
                            Icon(Icons.Default.Share, contentDescription = "Export / Share Telemetry")
                        }

                        DropdownMenu(
                            expanded = showExportMenu,
                            onDismissRequest = { showExportMenu = false }
                        ) {
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Lucide.Archive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Share Session ZIP",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                enabled = selectedSession != null,
                                onClick = {
                                    showExportMenu = false
                                    selectedSession?.let { session ->
                                        vm.exportSessionZip(session, saveToDownloads = false) { res ->
                                            res.onSuccess { (zipFile, _) ->
                                                shareZipFile(context, zipFile, "Telemetry ZIP: ${session.sessionId}")
                                            }.onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Export failed", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            )

                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Lucide.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Save Session ZIP to Downloads",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                },
                                enabled = selectedSession != null,
                                onClick = {
                                    showExportMenu = false
                                    selectedSession?.let { session ->
                                        vm.exportSessionZip(session, saveToDownloads = true) { res ->
                                            res.onSuccess { (zipFile, uri) ->
                                                if (uri != null) {
                                                    Toast.makeText(context, "Saved ${zipFile.name} to Downloads", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    Toast.makeText(context, "Unable to save to Downloads", Toast.LENGTH_SHORT).show()
                                                }
                                            }.onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Export failed", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Lucide.Archive,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Share All Sessions ZIP (${sessions.size})",
                                        fontSize = 13.sp
                                    )
                                },
                                enabled = sessions.isNotEmpty(),
                                onClick = {
                                    showExportMenu = false
                                    vm.exportAllSessionsZip(saveToDownloads = false) { res ->
                                        res.onSuccess { (zipFile, _) ->
                                            shareZipFile(context, zipFile, "Telemetry Full Archive (${sessions.size} sessions)")
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Archive export failed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )

                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Lucide.Download,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Save All Sessions ZIP to Downloads",
                                        fontSize = 13.sp
                                    )
                                },
                                enabled = sessions.isNotEmpty(),
                                onClick = {
                                    showExportMenu = false
                                    vm.exportAllSessionsZip(saveToDownloads = true) { res ->
                                        res.onSuccess { (zipFile, uri) ->
                                            if (uri != null) {
                                                Toast.makeText(context, "Saved ${zipFile.name} to Downloads", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Unable to save to Downloads", Toast.LENGTH_SHORT).show()
                                            }
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Archive export failed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))

                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Lucide.FileText,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                text = {
                                    Text(
                                        text = "Share Raw JSONL",
                                        fontSize = 13.sp
                                    )
                                },
                                enabled = selectedSession != null,
                                onClick = {
                                    showExportMenu = false
                                    selectedSession?.let { session ->
                                        try {
                                            val logFile = session.file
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
                                                context.startActivity(Intent.createChooser(shareIntent, "Share Raw JSONL"))
                                            } else {
                                                Toast.makeText(context, "Log file not found.", Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Unable to share log file.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            )
                        }
                    }

                    IconButton(onClick = {
                        vm.refreshSessions()
                        selectedSession?.let { vm.openSession(it) }
                    }) {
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .clickable(enabled = sessions.isNotEmpty()) { showSessionSheet = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = activeSessionHeader?.sessionId ?: "No Captured Sessions",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (activeSessionHeader != null && vm.isImportedSession(activeSessionHeader)) {
                            Surface(
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "Imported",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                    activeSessionHeader?.let { s ->
                        val liveCount = maxOf(s.eventCount, statistics?.totalEvents ?: 0)
                        Text(
                            text = "$liveCount events · ${s.readableSize} · ${formatTimestampOnly(s.lastModified)}",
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

            if (statistics == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (sessions.isNotEmpty() || isBusy) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Lucide.Activity,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(56.dp)
                            )
                            Text(
                                text = "No Telemetry Session Selected",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "Record debug logs in Settings or import a telemetry archive",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                textAlign = TextAlign.Center
                            )
                            OutlinedButton(
                                onClick = {
                                    importArchiveLauncher.launch(
                                        arrayOf(
                                            "application/zip",
                                            "application/x-zip-compressed",
                                            "application/octet-stream",
                                            "text/plain",
                                            "*/*"
                                        )
                                    )
                                },
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Icon(Lucide.FolderUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Import ZIP / JSONL Archive", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
                return@Column
            }

            val stats = statistics!!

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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TelemetryStatPill("EVENTS", stats.totalEvents.toString(), MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                    TelemetryStatPill("SUCCESS", stats.successCount.toString(), StatusSuccessColor, Modifier.weight(1f))
                    TelemetryStatPill("WARNINGS", stats.warningCount.toString(), StatusWarnColor, Modifier.weight(1f))
                    TelemetryStatPill("ERRORS", stats.errorCount.toString(), StatusErrorColor, Modifier.weight(1f))
                    TelemetryStatPill("DURATION", formatDuration(stats.durationMillis), MaterialTheme.colorScheme.primary, Modifier.weight(1.15f))
                }
            }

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
                                val lvl = it.level.name
                                lvl.equals("ERROR", true) || lvl.equals("FATAL", true)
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
                            selectedPairedCall = allSessionHttpCalls.find {
                                it.requestEvent?.id == event.id || it.responseEvent.id == event.id
                            }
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
                                onClick = {
                                    selectedPairedCall = call
                                    selectedEvent = call.responseEvent
                                }
                            )
                        }
                    }
                }
            }
        }
    }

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
                    val moduleOptions = listOf(ModuleFilterOption(null, "All Modules (${stats.totalEvents})")) +
                            stats.moduleCounts.entries.map { ModuleFilterOption(it.key, "${it.key.name} (${it.value})") }

                    moduleOptions.forEach { option ->
                        val isSelected = activeModule == option.module
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                    else Color.Transparent
                                )
                                .clickable {
                                    activeModule = option.module
                                    vm.setFilter(if (option.module == null) TelemetryFilter.NONE else TelemetryFilter(module = option.module))
                                    showFilterSheet = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = option.label,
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

    if (showSessionSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val sortedSessions = remember(sessions) {
            sessions.sortedByDescending { it.lastModified }
        }
        ModalBottomSheet(
            onDismissRequest = { showSessionSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.65f)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Telemetry Sessions",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Black,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${sortedSessions.size} sessions",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = {
                                importArchiveLauncher.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/x-zip-compressed",
                                        "application/octet-stream",
                                        "text/plain",
                                        "*/*"
                                    )
                                )
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Lucide.FolderUp, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Import", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        if (sortedSessions.isNotEmpty()) {
                            OutlinedButton(
                                onClick = {
                                    vm.exportAllSessionsZip(saveToDownloads = false) { res ->
                                        res.onSuccess { (zipFile, _) ->
                                            shareZipFile(context, zipFile, "Telemetry Full Archive (${sortedSessions.size} sessions)")
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Archive export failed", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Lucide.Archive, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("ZIP All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }

                            OutlinedButton(
                                onClick = { showDeleteAllDialog = true },
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = MaterialTheme.colorScheme.error
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Delete All", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    itemsIndexed(
                        items = sortedSessions,
                        key = { idx, session -> "${idx}_${session.file.absolutePath}" }
                    ) { _, session ->
                        SessionSheetRow(
                            session = session,
                            isImported = vm.isImportedSession(session),
                            isSelected = selectedSession?.file?.absolutePath == session.file.absolutePath,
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

    if (showDeleteAllDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteAllDialog = false },
            title = {
                Text(
                    text = "Delete All Sessions?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = "This will permanently remove all ${sessions.size} recorded and imported telemetry sessions.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteAllDialog = false
                        showSessionSheet = false
                        vm.clearAllSessions { deletedCount ->
                            Toast.makeText(
                                context,
                                "Deleted $deletedCount telemetry ${if (deletedCount == 1) "session" else "sessions"}",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Delete All", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteAllDialog = false }) {
                    Text("Cancel")
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    selectedEvent?.let { event ->
        EventDetailSheet(
            event = event,
            pairedCall = selectedPairedCall,
            onDismiss = {
                selectedEvent = null
                selectedPairedCall = null
            }
        )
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
    isImported: Boolean,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = session.sessionId,
                    fontSize = 14.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isImported) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "Imported",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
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
            val trailingFraction = (1f - offsetFraction - widthFraction).coerceAtLeast(0f)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                if (offsetFraction > 0f) {
                    Spacer(modifier = Modifier.weight(offsetFraction))
                }
                Box(
                    modifier = Modifier
                        .weight(widthFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(latencyColor)
                )
                if (trailingFraction > 0f) {
                    Spacer(modifier = Modifier.weight(trailingFraction))
                }
            }
        }
    }
}

private suspend fun saveHtmlResponseToDownloads(
    context: Context,
    endpointPath: String,
    timestampMillis: Long,
    htmlContent: String
): Result<Uri> = withContext(Dispatchers.IO) {
    try {
        val cleanSlug = endpointPath
            .removePrefix("/vtop")
            .replace(Regex("[^A-Za-z0-9._-]+"), "_")
            .trim('_')
            .ifBlank { "response" }
        val fileName = "vtop_${cleanSlug}_${timestampMillis}.html"

        val uri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/html")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val inserted = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext Result.failure(Exception("Unable to create file in Downloads"))

            resolver.openOutputStream(inserted)?.use { out ->
                out.write(htmlContent.toByteArray(Charsets.UTF_8))
            } ?: return@withContext Result.failure(Exception("Unable to write HTML to Downloads"))

            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(inserted, values, null, null)
            inserted
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!downloadsDir.exists()) downloadsDir.mkdirs()
            val outFile = File(downloadsDir, fileName)
            outFile.writeText(htmlContent, Charsets.UTF_8)
            FileProvider.getUriForFile(context, "${context.packageName}.provider", outFile)
        }

        Result.success(uri)
    } catch (e: Exception) {
        Result.failure(e)
    }
}

@Composable
private fun TelemetryEventCard(event: TelemetryEvent, onClick: () -> Unit) {
    val levelName = event.level.name
    val moduleName = event.module.name
    val tagText = event.tag
    val msgText = event.message
    val levelColor = getLevelColor(levelName)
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
                            text = levelName.take(4),
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Black,
                            color = levelColor,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = moduleName,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (tagText.isNotBlank()) {
                        Text(
                            text = tagText,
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
                text = msgText,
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
private fun EventDetailSheet(
    event: TelemetryEvent,
    pairedCall: PairedHttpCall? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var expandRequestBlock by remember { mutableStateOf(true) }
    var expandResponseBlock by remember { mutableStateOf(true) }
    var showRawJsonEnvelope by remember { mutableStateOf(false) }
    var isSavingHtml by remember { mutableStateOf(false) }
    val gson = remember { com.google.gson.GsonBuilder().setPrettyPrinting().create() }

    val levelName = event.level.name
    val moduleName = event.module.name
    val eventMeta = event.metadata

    val levelColor = getLevelColor(levelName)
    val prettyResponseJson = remember(event) { gson.toJson(event) }

    val rawRequestText = remember(event, pairedCall) {
        val reqMeta = pairedCall?.requestEvent?.metadata
        reqMeta?.get("rawRequest")?.toString()?.takeIf { it.isNotBlank() }
            ?: eventMeta["rawRequest"]?.toString()?.takeIf { it.isNotBlank() }
            ?: run {
                val raw = reqMeta?.get("requestPayload")?.toString()
                    ?: eventMeta["requestPayload"]?.toString()
                    ?: reqMeta?.get("query")?.toString()
                    ?: eventMeta["query"]?.toString()
                raw?.takeIf { it.isNotBlank() }?.let { formatFormEncodedBlock(it) }
            }
    }

    val rawResponseText = remember(event, pairedCall) {
        val resMeta = pairedCall?.responseEvent?.metadata
        eventMeta["rawResponse"]?.toString()?.takeIf { it.isNotBlank() }
            ?: resMeta?.get("rawResponse")?.toString()?.takeIf { it.isNotBlank() }
            ?: eventMeta["responseBody"]?.toString()?.takeIf { it.isNotBlank() }
            ?: resMeta?.get("responseBody")?.toString()?.takeIf { it.isNotBlank() }
    }

    val isHttpResponse = pairedCall != null ||
            event.tag.equals("HTTP", ignoreCase = true) ||
            eventMeta.containsKey("status") ||
            eventMeta.containsKey("rawResponse") ||
            eventMeta.containsKey("responseBody")

    val httpHtmlBody = remember(event, pairedCall, rawResponseText) {
        val explicitBody = eventMeta["responseBody"]?.toString()
            ?: pairedCall?.responseEvent?.metadata?.get("responseBody")?.toString()
        val body = explicitBody
            ?: rawResponseText?.substringAfter("\r\n\r\n", missingDelimiterValue = "")?.takeIf { it.isNotBlank() }
            ?: rawResponseText?.substringAfter("\n\n", missingDelimiterValue = "")
        body?.takeIf { it.isNotBlank() && !it.startsWith("[binary response body") }
    }

    val endpointUrl = remember(event, pairedCall) {
        pairedCall?.fullUrl?.takeIf { it.isNotBlank() }
            ?: eventMeta["url"]?.toString()?.takeIf { it.isNotBlank() }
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
                            text = levelName,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            color = levelColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = moduleName,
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
                    text = pairedCall?.let { "${it.method} ${it.path}" } ?: event.message,
                    fontSize = 15.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (rawRequestText != null) {
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "Raw Request", rawRequestText) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy Request", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            copyToClipboard(
                                context,
                                if (rawResponseText != null) "Raw Response" else "Event JSON",
                                rawResponseText ?: prettyResponseJson
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(13.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Copy Response", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (isHttpResponse && httpHtmlBody != null) {
                        val pathForName = pairedCall?.path ?: eventMeta["url"]?.toString() ?: event.message
                        OutlinedButton(
                            enabled = !isSavingHtml,
                            onClick = {
                                isSavingHtml = true
                                scope.launch {
                                    val res = saveHtmlResponseToDownloads(
                                        context = context,
                                        endpointPath = pathForName,
                                        timestampMillis = event.timestamp,
                                        htmlContent = httpHtmlBody
                                    )
                                    isSavingHtml = false
                                    res.onSuccess {
                                        Toast.makeText(context, "Saved HTML to Downloads", Toast.LENGTH_SHORT).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Failed to save HTML", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Lucide.Download, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(if (isSavingHtml) "Saving..." else "Download HTML", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (endpointUrl != null) {
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "Endpoint URL", endpointUrl) },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(Lucide.Globe, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(5.dp))
                            Text("Copy URL", fontSize = 11.sp, fontWeight = FontWeight.Bold)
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

                val ignoredKeys = setOf("requestPayload", "responseBody", "rawRequest", "rawResponse")

                DetailRowThemed("Tag", event.tag)
                DetailRowThemed("Thread", event.thread)
                DetailRowThemed("PID", event.pid.toString())

                pairedCall?.requestEvent?.metadata?.forEach { (key, value) ->
                    if (key !in ignoredKeys && !eventMeta.containsKey(key)) {
                        DetailRowThemed("req.$key", value?.toString() ?: "null")
                    }
                }

                eventMeta.forEach { (key, value) ->
                    if (key !in ignoredKeys) {
                        DetailRowThemed(key, value?.toString() ?: "null")
                    }
                }

                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
            }

            if (rawRequestText != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { expandRequestBlock = !expandRequestBlock }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (expandRequestBlock) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Request",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        pairedCall?.let {
                            Text(
                                text = formatTimestampOnly(it.startTimestamp),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (expandRequestBlock) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                        ) {
                            Text(
                                text = rawRequestText,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { expandResponseBlock = !expandResponseBlock }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (expandResponseBlock) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = if (rawResponseText != null) "Response" else "Event JSON",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = formatTimestampOnly(event.timestamp),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (expandResponseBlock) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
                    ) {
                        Text(
                            text = rawResponseText ?: prettyResponseJson,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            if (rawResponseText != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showRawJsonEnvelope = !showRawJsonEnvelope }
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (showRawJsonEnvelope) Icons.Default.KeyboardArrowDown else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "Raw Telemetry JSON",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (showRawJsonEnvelope) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))
                        ) {
                            Text(
                                text = prettyResponseJson,
                                fontSize = 10.sp,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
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