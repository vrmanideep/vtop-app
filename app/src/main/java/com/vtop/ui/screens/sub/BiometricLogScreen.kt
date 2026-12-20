@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Fingerprint
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.vtop.core.SessionManager
import com.vtop.core.SessionType
import com.vtop.logic.BiometricLogEntry
import com.vtop.logic.BiometricLogParser
import com.vtop.logic.BiometricLogResult
import com.vtop.network.VtopClient
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun localToUtcMidnightMillis(localMillis: Long): Long {
    val localCal = Calendar.getInstance().apply { timeInMillis = localMillis }
    return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        set(
            localCal.get(Calendar.YEAR),
            localCal.get(Calendar.MONTH),
            localCal.get(Calendar.DAY_OF_MONTH),
            0, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun formatPunchTime12Hr(raw: String): String {
    val parts = raw.trim().split(":")
    if (parts.size < 2) return raw
    val hour24 = parts[0].trim().toIntOrNull() ?: return raw
    val min = parts[1].trim().toIntOrNull() ?: return raw
    if (hour24 !in 0..23 || min !in 0..59) return raw
    val period = if (hour24 < 12) "AM" else "PM"
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return String.format(Locale.ENGLISH, "%02d:%02d %s", hour12, min, period)
}

private fun utcMidnightToLocalNoonMillis(utcMillis: Long): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = utcMillis }
    return Calendar.getInstance().apply {
        set(
            utcCal.get(Calendar.YEAR),
            utcCal.get(Calendar.MONTH),
            utcCal.get(Calendar.DAY_OF_MONTH),
            12, 0, 0
        )
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private object BiometricDiskCache {
    private const val PREF_NAME = "VTOP_BIOMETRIC_CACHE"

    fun get(context: Context, regNo: String, dateKey: String): BiometricLogResult? {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString("${regNo}_$dateKey", null) ?: return null
        return try {
            val root = JSONObject(raw)
            val info = root.optString("info").takeIf { it.isNotBlank() }
            val arr = root.optJSONArray("entries") ?: JSONArray()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        BiometricLogEntry(
                            slNo = o.optString("slNo"),
                            punchDate = o.optString("punchDate"),
                            punchTime = o.optString("punchTime"),
                            venue = o.optString("venue")
                        )
                    )
                }
            }
            BiometricLogResult(entries = list, infoMessage = info)
        } catch (_: Exception) {
            null
        }
    }

    fun put(context: Context, regNo: String, dateKey: String, result: BiometricLogResult) {
        try {
            val arr = JSONArray()
            result.entries.forEach { e ->
                arr.put(
                    JSONObject().apply {
                        put("slNo", e.slNo)
                        put("punchDate", e.punchDate)
                        put("punchTime", e.punchTime)
                        put("venue", e.venue)
                    }
                )
            }
            val root = JSONObject().apply {
                put("info", result.infoMessage ?: "")
                put("entries", arr)
            }
            context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString("${regNo}_$dateKey", root.toString())
                .apply()
        } catch (_: Exception) {
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun BiometricLogScreen(
    vtopClient: VtopClient?,
    onBack: () -> Unit
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val apiDateFmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH) }
    val displayDateFmt = remember { SimpleDateFormat("dd MMM yyyy (EEE)", Locale.ENGLISH) }
    val todayKey = remember { apiDateFmt.format(Date()) }
    val activeRegNo = remember {
        Vault.getRegNo(context).takeIf { it.isNotBlank() && it != "-" }
            ?: (Vault.getCredentials(context)[0] ?: "DEFAULT")
    }

    var selectedMillis by remember {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        mutableLongStateOf(cal.timeInMillis)
    }

    val selectedDateKey = remember(selectedMillis) { apiDateFmt.format(Date(selectedMillis)) }

    var showDatePicker by remember { mutableStateOf(false) }
    var activeFetchJob by remember { mutableStateOf<Job?>(null) }
    var prefetchJob by remember { mutableStateOf<Job?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var isPtrRefreshing by remember { mutableStateOf(false) }
    var menuActivated by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val dateCache = remember { mutableStateMapOf<String, BiometricLogResult>() }

    // Reactive lookup: renders immediately whenever dateCache updates (from fetch OR background prefetch)
    val currentResult = dateCache[selectedDateKey]
    val entries = currentResult?.entries.orEmpty()
    val rawInfo = currentResult?.infoMessage?.trim().orEmpty()
    val infoMessage = when {
        rawInfo.isBlank() -> errorMessage
        rawInfo.contains("no record", ignoreCase = true) -> "No biometric punches recorded"
        else -> rawInfo
    }

    suspend fun resolveReadyClient(): VtopClient? {
        val existing = vtopClient ?: SessionManager.getSyncClient()
        if (existing != null) {
            if (existing.csrfToken.isNullOrBlank()) {
                runCatching { existing.autoLogin(context, null) }
            }
            return existing
        }
        val creds = Vault.getCredentials(context)
        val user = creds[0]
        val pass = creds[1]
        if (user.isNullOrBlank() || pass.isNullOrBlank()) return null

        val (created, _) = SessionManager.createClient(context, SessionType.SYNC)
        val loggedIn = runCatching { created.autoLogin(context, null) }.getOrDefault(false)
        return if (loggedIn) {
            SessionManager.setSyncClient(created)
            created
        } else {
            null
        }
    }

    suspend fun fetchSingleDateFromNetwork(
        client: VtopClient,
        dateKey: String,
        needMenu: Boolean
    ): BiometricLogResult? {
        client.authorizedId = activeRegNo
        var html = client.fetchBiometricLogRawHtml(dateKey, needMenu)
        if (html == null && !needMenu) {
            html = client.fetchBiometricLogRawHtml(dateKey, true)
        }
        if (html == null) {
            val relogged = runCatching { client.autoLogin(context, null) }.getOrDefault(false)
            if (relogged) {
                html = client.fetchBiometricLogRawHtml(dateKey, true)
            }
        }
        if (html == null) return null
        val parsed = BiometricLogParser.parse(html)
        BiometricDiskCache.put(context, activeRegNo, dateKey, parsed)
        return parsed
    }

    fun prefetchRecentPastDays(client: VtopClient) {
        if (prefetchJob?.isActive == true) return
        prefetchJob = scope.launch(Dispatchers.IO) {
            for (daysAgo in 1..2) {
                if (!isActive) break
                val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }
                val key = apiDateFmt.format(cal.time)
                val diskHit = BiometricDiskCache.get(context, activeRegNo, key)
                if (diskHit != null) {
                    withContext(Dispatchers.Main) { dateCache[key] = diskHit }
                    continue
                }
                if (dateCache.containsKey(key)) continue
                val res = fetchSingleDateFromNetwork(client, key, needMenu = false)
                if (res != null) {
                    withContext(Dispatchers.Main) { dateCache[key] = res }
                }
            }
        }
    }

    fun fetchForDate(millis: Long, forceRefresh: Boolean = false, fromPtr: Boolean = false) {
        val targetKey = apiDateFmt.format(Date(millis))
        val isToday = targetKey == todayKey
        errorMessage = null

        val cached = dateCache[targetKey] ?: BiometricDiskCache.get(context, activeRegNo, targetKey)?.also {
            dateCache[targetKey] = it
        }

        if (cached != null && !isToday && !forceRefresh) {
            isLoading = false
            isPtrRefreshing = false
            return
        }

        // Cancel any previous in-flight date request so the newly selected date runs immediately
        activeFetchJob?.cancel()
        isLoading = true
        if (fromPtr) isPtrRefreshing = true

        activeFetchJob = scope.launch(Dispatchers.IO) {
            val client = resolveReadyClient()
            if (!isActive) return@launch
            if (client == null) {
                withContext(Dispatchers.Main) {
                    isLoading = false
                    isPtrRefreshing = false
                    if (cached == null) {
                        errorMessage = "Unable to establish VTOP session. Sync once from Home and retry."
                    }
                }
                return@launch
            }

            val needMenu = !menuActivated
            val parsed = fetchSingleDateFromNetwork(client, targetKey, needMenu)
            if (!isActive) return@launch

            withContext(Dispatchers.Main) {
                isLoading = false
                isPtrRefreshing = false
                if (parsed == null) {
                    menuActivated = false
                    if (cached == null) {
                        errorMessage = "Session expired or unable to fetch biometric logs."
                    }
                } else {
                    menuActivated = true
                    dateCache[targetKey] = parsed
                    if (isToday) {
                        prefetchRecentPastDays(client)
                    }
                }
            }
        }
    }

    LaunchedEffect(selectedDateKey) {
        fetchForDate(selectedMillis, forceRefresh = false)
    }

    val pullRefreshState = rememberPullRefreshState(
        refreshing = isPtrRefreshing,
        onRefresh = {
            fetchForDate(selectedMillis, forceRefresh = true, fromPtr = true)
        }
    )

    if (showDatePicker) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = localToUtcMidnightMillis(selectedMillis)
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    val pickedUtc = pickerState.selectedDateMillis
                    showDatePicker = false
                    if (pickedUtc != null) {
                        val newLocalMillis = utcMidnightToLocalNoonMillis(pickedUtc)
                        val newKey = apiDateFmt.format(Date(newLocalMillis))
                        selectedMillis = newLocalMillis
                        if (newKey == selectedDateKey) {
                            fetchForDate(newLocalMillis, forceRefresh = true)
                        }
                    }
                }) { Text("OK", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                TopAppBar(
                    title = { Text("Biometric Log", fontSize = 22.sp, fontWeight = FontWeight.SemiBold) },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { fetchForDate(selectedMillis, forceRefresh = true) }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
                )

                // Pinned Pill Date Selector
                Surface(
                    onClick = { showDatePicker = true },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 16.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Lucide.CalendarDays,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = displayDateFmt.format(Date(selectedMillis)),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Text(
                            text = "Change",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .pullRefresh(pullRefreshState)
        ) {
            if (isLoading && entries.isEmpty() && !isPtrRefreshing) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "Fetching biometric logs...",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Please wait while VTOP fetches the data",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else if (entries.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                        modifier = Modifier.size(64.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Lucide.Fingerprint,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = infoMessage ?: "No biometric punches recorded",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)
                ) {
                    items(
                        count = entries.size,
                        key = { idx -> "${entries[idx].slNo}_${entries[idx].punchTime}_${entries[idx].venue}_$idx" }
                    ) { idx ->
                        val entry = entries[idx]
                        val isLast = idx == entries.lastIndex
                        val isIn = entry.venue.contains("-IN", ignoreCase = true)
                        val isOut = entry.venue.contains("-OUT", ignoreCase = true)

                        val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
                        val (dotColor, containerColor, contentColor) = when {
                            isIn -> if (isDark) {
                                Triple(Color(0xFF4ADE80), Color(0xFF132A1C), Color(0xFF86EFAC))
                            } else {
                                Triple(Color(0xFF16A34A), Color(0xFFDCFCE7), Color(0xFF166534))
                            }
                            isOut -> if (isDark) {
                                Triple(Color(0xFFFBBF24), Color(0xFF2A2010), Color(0xFFFDE68A))
                            } else {
                                Triple(Color(0xFFD97706), Color(0xFFFEF3C7), Color(0xFF92400E))
                            }
                            else -> Triple(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Timeline node + vertical connector
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.width(20.dp).fillMaxHeight()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 4.dp)
                                        .size(18.dp)
                                        .background(containerColor, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(dotColor, CircleShape)
                                    )
                                }
                                if (!isLast) {
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .weight(1f)
                                            .padding(top = 8.dp)
                                            .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                                    )
                                }
                            }

                            // Punch content + bottom divider
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(bottom = if (isLast) 8.dp else 20.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = if (isLast) 0.dp else 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1f).padding(end = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = entry.venue,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Lucide.Clock,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = formatPunchTime12Hr(entry.punchTime),
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Surface(
                                        color = containerColor,
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = when {
                                                isIn -> "IN"
                                                isOut -> "OUT"
                                                else -> "#${entry.slNo}"
                                            },
                                            color = contentColor,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                if (!isLast) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f))
                                }
                            }
                        }
                    }
                }
            }

            PullRefreshIndicator(
                refreshing = isPtrRefreshing,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}