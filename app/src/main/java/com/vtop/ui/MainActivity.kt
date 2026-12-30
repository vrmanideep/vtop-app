@file:Suppress("SpellCheckingInspection", "DEPRECATION")

package com.vtop.ui

import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.google.firebase.FirebaseApp
import com.vtop.config.CapabilitiesProvider
import com.vtop.core.*
import com.vtop.logic.OutingParser
import com.vtop.models.TimetableModel
import com.vtop.network.VtopClient
import com.vtop.sync.*
import com.vtop.ui.screens.auth.GoogleSignInDialog
import com.vtop.ui.screens.main.*
import com.vtop.ui.screens.sub.*
import com.vtop.ui.theme.*
import com.vtop.utils.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.jsoup.Jsoup
import java.io.File
import java.util.Calendar
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

class MainActivity : FragmentActivity() {
    private lateinit var sharedPrefs: SharedPreferences
    private val isDataLoaded = mutableStateOf(false)
    private val updateTriggerFlow = MutableStateFlow(false)
    private val shortcutActionFlow = MutableStateFlow<String?>(null)
    private val shortcutOutingTypeFlow = MutableStateFlow<String?>(null)
    private val shortcutOutingIdFlow = MutableStateFlow<String?>(null)

    private fun handleNavigationIntent(intent: Intent?) {
        when (intent?.action) {
            AppShortcuts.ACTION_TIMETABLE,
            AppShortcuts.ACTION_SIMULATOR,
            AppShortcuts.ACTION_OUTINGS,
            AppShortcuts.ACTION_OUTPASS -> {
                shortcutOutingTypeFlow.value = intent.getStringExtra("OUTING_TYPE")
                shortcutOutingIdFlow.value = intent.getStringExtra("OUTING_ID")
                shortcutActionFlow.value = intent.action
            }
        }
    }

    private fun refreshAllOutingsSync(client: VtopClient, regNo: String) {
        try {
            val oldOutings = Vault.getOutings(this@MainActivity) ?: emptyList()
            val genHtml = client.fetchGeneralOutingRawHtml(regNo, null) ?: ""
            val weekHtml = client.fetchWeekendOutingRawHtml(regNo, null) ?: ""
            val vacHtml = client.fetchVacationOutingRawHtml(regNo, null) ?: ""
            val allOutings = OutingParser.parseGeneral(genHtml) +
                    OutingParser.parseWeekend(weekHtml) +
                    OutingParser.parseVacation(vacHtml)
            if (allOutings.isNotEmpty()) {
                OutpassCacheManager.autoCacheUpcomingApproved(this@MainActivity, client, regNo, allOutings)
                OutpassCacheManager.notifyStatusChanges(this@MainActivity, oldOutings, allOutings)
                OutingsRepository.update(this@MainActivity, allOutings)
            }
        } catch (_: Exception) { }
    }

    override fun onResume() {
        super.onResume()
        AppState.isAppInForeground = true
    }

    override fun onPause() {
        super.onPause()
        AppState.isAppInForeground = false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        this.intent = intent
        if (intent.getBooleanExtra("SHOW_UPDATE", false) || intent.action == "SHOW_UPDATE") {
            AppState.autoStartUpdateDownload.value = intent.getBooleanExtra("AUTO_DOWNLOAD_UPDATE", false)
            updateTriggerFlow.value = true
        }
        if (intent.getBooleanExtra("TRIGGER_INITIAL_SYNC", false)) {
            intent.putExtra("TRIGGER_INITIAL_SYNC", false)
            SyncManager.enqueueSync(
                context = this@MainActivity,
                triggerTag = SyncManager.TAG_MANUAL,
                priorityTab = "HOME",
                forceNewSession = false
            )
        }
        handleNavigationIntent(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CapabilitiesProvider.init(this)
        sharedPrefs = getSharedPreferences("VTOP_PREFS", MODE_PRIVATE)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (Build.VERSION.SDK_INT >= 29) {
            window.isNavigationBarContrastEnforced = false
        }

        FirebaseApp.initializeApp(this)

        val currentAppVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "1.0.0"
        } catch (_: Exception) { "1.0.0" }

        val savedAppVersion = SharedVaultBridge.getString(this, "VTOP_PREFS", "SAVED_APP_VERSION", "0.0.0") ?: "0.0.0"

        if (savedAppVersion != currentAppVersion) {
            SharedVaultBridge.removeKey(this, "VTOP_VAULT", "OFFLINE_SEM_OPTIONS")
            SharedVaultBridge.removeKey(this, "VTOP_VAULT", "OFFLINE_CAL_SEM_OPTIONS")
            SharedVaultBridge.getAllStrings(this, "VTOP_VAULT").keys.forEach { key ->
                if (key.startsWith("OFFLINE_ACADEMIC_CALENDAR_")) {
                    SharedVaultBridge.removeKey(this, "VTOP_VAULT", key)
                }
            }
            SharedVaultBridge.putString(this, "VTOP_PREFS", "SAVED_APP_VERSION", currentAppVersion)
            intent.putExtra("TRIGGER_INITIAL_SYNC", true)
        }

        val savedThemeString = SharedVaultBridge.getString(this, "VTOP_PREFS", "APP_THEME", AppThemeMode.SYSTEM.name) ?: AppThemeMode.SYSTEM.name
        ThemeManager.themeMode.value = try { AppThemeMode.valueOf(savedThemeString) } catch (_: IllegalArgumentException) { AppThemeMode.DARK }

        ThemeManager.useDynamicColor.value = SharedVaultBridge.getBoolean(this, "VTOP_PREFS", "USE_DYNAMIC_COLOR", true)
        val defaultAccentInt = VtopPrimaryBlue.toArgb()
        ThemeManager.customAccent.value = Color(SharedVaultBridge.getInt(this, "VTOP_PREFS", "CUSTOM_ACCENT", defaultAccentInt))

        handleNavigationIntent(intent)

        if (intent?.getBooleanExtra("SHOW_UPDATE", false) == true || intent?.action == "SHOW_UPDATE") {
            AppState.autoStartUpdateDownload.value = intent?.getBooleanExtra("AUTO_DOWNLOAD_UPDATE", false) == true
            updateTriggerFlow.value = true
        }

        lifecycleScope.launch(Dispatchers.IO) {
            NotificationHelper.createNotificationChannel(this@MainActivity)
            AppShortcuts.setupDynamicShortcuts(this@MainActivity)

            val autoSyncInterval = try {
                SharedVaultBridge.getInt(this@MainActivity, "VTOP_PREFS", "AUTO_SYNC_INTERVAL", 12)
            } catch (_: ClassCastException) {
                val legacy = SharedVaultBridge.getLong(this@MainActivity, "VTOP_PREFS", "AUTO_SYNC_INTERVAL", 12L).toInt()
                SharedVaultBridge.putInt(this@MainActivity, "VTOP_PREFS", "AUTO_SYNC_INTERVAL", legacy)
                legacy
            }

            if (SharedVaultBridge.shouldRunBackgroundTasks(this@MainActivity) && autoSyncInterval > 0) {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()

                val syncRequest = PeriodicWorkRequestBuilder<VtopSyncWorker>(
                    autoSyncInterval.toLong(), TimeUnit.HOURS
                )
                    .setConstraints(constraints)
                    .setInputData(workDataOf(SyncManager.KEY_TRIGGER_TAG to SyncManager.TAG_BG))
                    .addTag("VTOP_SYNC")
                    .addTag(SyncManager.TAG_BG)
                    .build()
                WorkManager.getInstance(this@MainActivity).enqueueUniquePeriodicWork(
                    SyncManager.PERIODIC_SYNC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    syncRequest
                )
            } else {
                WorkManager.getInstance(this@MainActivity).cancelUniqueWork(SyncManager.PERIODIC_SYNC_WORK_NAME)
            }

            cacheDir.listFiles { file -> file.extension == "pdf" }?.forEach { it.delete() }
            AppRepositories.loadAll(this@MainActivity)
            SessionManager.getSyncClient(this@MainActivity)
            withContext(Dispatchers.Main) {
                isDataLoaded.value = true
            }
        }

        setContent {
            LaunchedEffect(Unit) {
                EventBus.events.collect { event ->
                    when (event) {
                        is AppEvent.SyncStatusChanged -> AppState.syncStatus.value = event.status
                        is AppEvent.ToastMessage -> Toast.makeText(this@MainActivity, event.message, if (event.isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
                        is AppEvent.SyncError -> AppState.appError.value = event.exception.message
                        is AppEvent.AuthOtpRequested -> {
                            val resolver = event.resolver as VtopClient.OtpResolver
                            if (AppState.isAppInForeground) {
                                AppState.currentOtpResolver.value = resolver
                            } else {
                                val deferredOtp = CompletableDeferred<String?>()
                                AppState.pendingOtpDeferred = deferredOtp
                                NotificationHelper.showOtpNotification(this@MainActivity)
                                val userOtp = withTimeoutOrNull(180.seconds) { deferredOtp.await() }
                                if (userOtp != null) resolver.submit(userOtp)
                                else {
                                    resolver.cancel()
                                    AppState.pendingOtpDeferred = null
                                    NotificationHelper.dismissNotification(this@MainActivity, NotificationHelper.OTP_NOTIFICATION_ID)
                                    SyncManager.cancelActiveSync(this@MainActivity)
                                }
                            }
                        }
                        is AppEvent.TurnstileRequested -> {
                            AppState.currentTurnstileRequest.value = event.request as com.vtop.network.TurnstileSolver.TurnstileRequest
                        }
                        is AppEvent.SyncCompleted -> { }
                        is AppEvent.CalendarUpdated -> { }
                    }
                }
            }

            val themeMode = ThemeManager.themeMode.value
            val isDark = when (themeMode) {
                AppThemeMode.LIGHT -> false
                AppThemeMode.DARK -> true
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            val view = LocalView.current
            val currentWindow = this.window
            if (!view.isInEditMode) {
                LaunchedEffect(isDark) {
                    val insetsController = WindowCompat.getInsetsController(currentWindow, view)
                    insetsController.isAppearanceLightStatusBars = !isDark
                    insetsController.isAppearanceLightNavigationBars = !isDark
                }
            }

            val shortcutAction by shortcutActionFlow.collectAsState()
            val shortcutOutingType by shortcutOutingTypeFlow.collectAsState()
            val shortcutOutingId by shortcutOutingIdFlow.collectAsState()

            var showOtaGooglePrompt by remember { mutableStateOf(!Vault.hasPromptedGoogleSignIn(this@MainActivity) && Vault.getGoogleEmail(this@MainActivity).isEmpty()) }
            val triggerUpdate by updateTriggerFlow.collectAsState()

            LaunchedEffect(triggerUpdate) {
                if (triggerUpdate) {
                    try {
                        val info = UpdateManager.checkForUpdates()
                        if (info.isUpdateAvailable) {
                            AppState.availableUpdate.value = info
                        }
                    } catch (_: Exception) { }
                    updateTriggerFlow.value = false
                }
            }

            LaunchedEffect(Unit) {
                try {
                    val info = UpdateManager.checkForUpdates()
                    if (info.isUpdateAvailable) {
                        AppState.availableUpdate.value = info
                    }
                } catch (_: Exception) { }
            }

            val triggerInitialSync = remember { intent.getBooleanExtra("TRIGGER_INITIAL_SYNC", false) }

            LaunchedEffect(triggerInitialSync) {
                if (triggerInitialSync) {
                    intent.putExtra("TRIGGER_INITIAL_SYNC", false)
                    SyncManager.enqueueSync(
                        context = this@MainActivity,
                        triggerTag = SyncManager.TAG_INIT,
                        priorityTab = "PROFILE",
                        forceNewSession = false
                    )
                }
            }

            AppTheme(themeMode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val navController = rememberNavController()

                            NavHost(navController = navController, startDestination = "main") {
                                composable(
                                    route = "main",
                                    enterTransition = { EnterTransition.None },
                                    exitTransition = { ExitTransition.None },
                                    popEnterTransition = { EnterTransition.None },
                                    popExitTransition = { ExitTransition.None }
                                ) {
                                    MainScreen(
                                        navController = navController,
                                        initialShortcutAction = shortcutAction,
                                        initialOutingType = shortcutOutingType,
                                        initialOutingId = shortcutOutingId,
                                        onShortcutConsumed = {
                                            shortcutActionFlow.value = null
                                            shortcutOutingTypeFlow.value = null
                                            shortcutOutingIdFlow.value = null
                                            intent?.action = null
                                        },
                                        onSyncClick = { activeTab, forceNewSession ->
                                            SyncManager.enqueueSync(
                                                context = this@MainActivity,
                                                triggerTag = SyncManager.TAG_MANUAL,
                                                priorityTab = activeTab,
                                                forceNewSession = forceNewSession
                                            )
                                        },
                                        onLogoutClick = {
                                            SharedVaultBridge.putBoolean(
                                                this@MainActivity,
                                                "VTOP_PREFS",
                                                "IS_EXPLICITLY_LOGGED_OUT",
                                                true
                                            )
                                            Vault.clearAll(this@MainActivity)
                                            startActivity(
                                                Intent(
                                                    this@MainActivity,
                                                    LoginActivity::class.java
                                                )
                                            )
                                            finish()
                                        },
                                        outingHandler = object : OutingActionHandler {
                                            override fun onFetchGeneralFormData(callback: FetchCallback) {
                                                val regNo = Vault.getRegNo(this@MainActivity)
                                                    .takeIf { it.isNotBlank() }
                                                    ?: (Vault.getCredentials(this@MainActivity)[0]
                                                        ?: "Unknown")
                                                val client = SessionManager.getSyncClient(this@MainActivity)
                                                if (client == null) {
                                                    callback.onResult(
                                                        mapOf(
                                                            "name" to "Student",
                                                            "regNo" to regNo,
                                                            "appNo" to "N/A",
                                                            "gender" to "N/A",
                                                            "block" to "-",
                                                            "room" to "-"
                                                        )
                                                    )
                                                    return
                                                }
                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    client.authorizedId = regNo
                                                    refreshAllOutingsSync(client, regNo)
                                                    withContext(Dispatchers.Main) {
                                                        callback.onResult(
                                                            mapOf(
                                                                "name" to "Student",
                                                                "regNo" to regNo,
                                                                "appNo" to "N/A",
                                                                "gender" to "N/A",
                                                                "block" to "-",
                                                                "room" to "-"
                                                            )
                                                        )
                                                    }
                                                }
                                            }

                                            override fun onFetchWeekendFormData(callback: FetchCallback) {
                                                val regNo = Vault.getRegNo(this@MainActivity)
                                                    .takeIf { it.isNotBlank() }
                                                    ?: (Vault.getCredentials(this@MainActivity)[0]
                                                        ?: "Unknown")
                                                val dayOfWeek =
                                                    Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
                                                val isWeekendWindowOpen =
                                                    dayOfWeek in Calendar.TUESDAY..Calendar.FRIDAY

                                                val client = SessionManager.getSyncClient(this@MainActivity)
                                                if (client == null) {
                                                    if (!isWeekendWindowOpen) {
                                                        callback.onResult(mapOf("error" to "You are eligible to fill this form from Tuesday 12:00AM to Friday 11:59PM"))
                                                    } else {
                                                        callback.onResult(
                                                            mapOf(
                                                                "name" to "Student",
                                                                "regNo" to regNo,
                                                                "appNo" to "N/A",
                                                                "gender" to "N/A",
                                                                "block" to "-",
                                                                "room" to "-",
                                                                "parentContact" to "0000000000"
                                                            )
                                                        )
                                                    }
                                                    return
                                                }

                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        client.authorizedId = regNo
                                                        refreshAllOutingsSync(client, regNo)
                                                        val html = client.fetchWeekendOutingRawHtml(
                                                            regNo,
                                                            null
                                                        )
                                                        if (!html.isNullOrBlank()) {
                                                            val doc = Jsoup.parse(html)
                                                            val jsonBom =
                                                                doc.selectFirst("input#jsonBom")
                                                                    ?.attr("value")?.trim()
                                                                    .orEmpty()
                                                            val hasFormInputs =
                                                                doc.selectFirst("input#outingDate, select#outTime, input#contactNumber") != null
                                                            if (jsonBom.isNotEmpty() && !hasFormInputs) {
                                                                withContext(Dispatchers.Main) {
                                                                    callback.onResult(mapOf("error" to jsonBom))
                                                                }
                                                                return@launch
                                                            }
                                                        } else if (!isWeekendWindowOpen) {
                                                            withContext(Dispatchers.Main) {
                                                                callback.onResult(mapOf("error" to "You are eligible to fill this form from Tuesday 12:00AM to Friday 11:59PM"))
                                                            }
                                                            return@launch
                                                        }

                                                        withContext(Dispatchers.Main) {
                                                            callback.onResult(
                                                                mapOf(
                                                                    "name" to "Student",
                                                                    "regNo" to regNo,
                                                                    "appNo" to "N/A",
                                                                    "gender" to "N/A",
                                                                    "block" to "-",
                                                                    "room" to "-",
                                                                    "parentContact" to "0000000000"
                                                                )
                                                            )
                                                        }
                                                    } catch (_: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            if (!isWeekendWindowOpen) {
                                                                callback.onResult(mapOf("error" to "You are eligible to fill this form from Tuesday 12:00AM to Friday 11:59PM"))
                                                            } else {
                                                                callback.onResult(
                                                                    mapOf(
                                                                        "name" to "Student",
                                                                        "regNo" to regNo,
                                                                        "appNo" to "N/A",
                                                                        "gender" to "N/A",
                                                                        "block" to "-",
                                                                        "room" to "-",
                                                                        "parentContact" to "0000000000"
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                            }

                                            override fun onFetchVacationFormData(callback: FetchCallback) {
                                                val regNo = Vault.getRegNo(this@MainActivity)
                                                    .takeIf { it.isNotBlank() }
                                                    ?: (Vault.getCredentials(this@MainActivity)[0]
                                                        ?: "Unknown")
                                                val client = SessionManager.getSyncClient(this@MainActivity)
                                                if (client == null) {
                                                    callback.onResult(
                                                        mapOf(
                                                            "name" to "Student",
                                                            "regNo" to regNo,
                                                            "appNo" to "N/A",
                                                            "gender" to "N/A",
                                                            "block" to "-",
                                                            "room" to "-",
                                                            "maxAllowed" to "21"
                                                        )
                                                    )
                                                    return
                                                }

                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        client.authorizedId = regNo
                                                        refreshAllOutingsSync(client, regNo)
                                                        val html =
                                                            client.fetchVacationOutingRawHtml(
                                                                regNo,
                                                                null
                                                            )
                                                        val parsed =
                                                            OutingParser.parseVacationFormData(html)
                                                        withContext(Dispatchers.Main) {
                                                            if (parsed?.get("error") != null) {
                                                                callback.onResult(parsed)
                                                            } else {
                                                                callback.onResult(
                                                                    parsed ?: mapOf(
                                                                        "name" to "Student",
                                                                        "regNo" to regNo,
                                                                        "appNo" to "N/A",
                                                                        "gender" to "N/A",
                                                                        "block" to "-",
                                                                        "room" to "-",
                                                                        "maxAllowed" to "21"
                                                                    )
                                                                )
                                                            }
                                                        }
                                                    } catch (_: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            callback.onResult(
                                                                mapOf(
                                                                    "name" to "Student",
                                                                    "regNo" to regNo,
                                                                    "appNo" to "N/A",
                                                                    "gender" to "N/A",
                                                                    "block" to "-",
                                                                    "room" to "-",
                                                                    "maxAllowed" to "21"
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            override fun onViewPass(
                                                id: String,
                                                type: String,
                                                onReady: (File?) -> Unit
                                            ) {
                                                OutpassCacheManager.getCachedPass(
                                                    this@MainActivity,
                                                    id
                                                )?.let { cachedFile ->
                                                    onReady(cachedFile)
                                                    return
                                                }

                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        val outing =
                                                            Vault.getOutings(this@MainActivity)
                                                                .find { it.id == id }
                                                        if (outing != null && (!outing.canDownload || !OutpassCacheManager.isStrictlyApproved(
                                                                outing.status
                                                            ))
                                                        ) {
                                                            withContext(Dispatchers.Main) {
                                                                Toast.makeText(
                                                                    this@MainActivity,
                                                                    "Outpass is not approved yet.",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                                onReady(null)
                                                            }
                                                            return@launch
                                                        }

                                                        val regNo = Vault.getRegNo(this@MainActivity)
                                                        val targetFile = SessionManager.withSyncClientRetry(
                                                            context = this@MainActivity,
                                                            isSessionInvalid = { it == null || !it.exists() }
                                                        ) { client ->
                                                            client.authorizedId = regNo
                                                            if (outing != null) {
                                                                OutpassCacheManager.downloadAndSaveIfEligible(
                                                                    this@MainActivity,
                                                                    client,
                                                                    regNo,
                                                                    outing
                                                                )
                                                            } else {
                                                                val fallback = File(
                                                                    filesDir,
                                                                    "outpasses/$id.pdf"
                                                                ).apply { parentFile?.mkdirs() }
                                                                if (client.downloadAndCacheOutpass(
                                                                        id,
                                                                        type,
                                                                        regNo,
                                                                        fallback
                                                                    )
                                                                ) fallback else null
                                                            }
                                                        }.getOrElse {
                                                            throw Exception("Offline & pass not cached yet. Sync once with internet to cache it.")
                                                        }

                                                        if (targetFile != null && targetFile.exists()) {
                                                            withContext(Dispatchers.Main) {
                                                                onReady(
                                                                    targetFile
                                                                )
                                                            }
                                                        } else {
                                                            withContext(Dispatchers.Main) {
                                                                Toast.makeText(
                                                                    this@MainActivity,
                                                                    "Failed to fetch outpass",
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                                onReady(null)
                                                            }
                                                        }
                                                    } catch (e: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Error: ${e.message}",
                                                                Toast.LENGTH_LONG
                                                            ).show()
                                                            onReady(null)
                                                        }
                                                    }
                                                }
                                            }

                                            override fun onWeekendSubmit(
                                                place: String,
                                                purpose: String,
                                                date: String,
                                                time: String,
                                                contact: String,
                                                callback: FetchCallback
                                            ) {
                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        val regNo =
                                                            Vault.getRegNo(this@MainActivity)
                                                        val responseMsg = SessionManager.withSyncClientRetry(
                                                            context = this@MainActivity,
                                                            isSessionInvalid = { msg ->
                                                                msg == null || msg.contains("Session Expired", ignoreCase = true)
                                                            }
                                                        ) { client ->
                                                            client.authorizedId = regNo
                                                            client.submitWeekendOuting(place, purpose, date, time, contact)
                                                        }.getOrElse {
                                                            throw Exception("Session expired. Please pull down to sync again.")
                                                        }

                                                        withContext(Dispatchers.Main) {
                                                            if (responseMsg == "SUCCESS") {
                                                                callback.onResult(mapOf("success" to "Weekend Request Submitted!"))
                                                                SyncManager.enqueueSync(
                                                                    this@MainActivity,
                                                                    triggerTag = SyncManager.TAG_OUTING,
                                                                    priorityTab = "OUTINGS"
                                                                )
                                                            } else if (responseMsg.startsWith("ERROR:")) {
                                                                callback.onResult(
                                                                    mapOf(
                                                                        "error" to responseMsg.substringAfter(
                                                                            "ERROR:"
                                                                        )
                                                                    )
                                                                )
                                                            } else {
                                                                callback.onResult(mapOf("error" to "Submission Failed from VTOP"))
                                                            }
                                                        }
                                                    } catch (e: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            callback.onResult(
                                                                mapOf(
                                                                    "error" to (e.message
                                                                        ?: "Unknown Error")
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            override fun onGeneralSubmit(
                                                place: String,
                                                purpose: String,
                                                fromDate: String,
                                                toDate: String,
                                                fromTime: String,
                                                toTime: String,
                                                callback: FetchCallback
                                            ) {
                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        val regNo =
                                                            Vault.getRegNo(this@MainActivity)
                                                        val responseMsg = SessionManager.withSyncClientRetry(
                                                            context = this@MainActivity,
                                                            isSessionInvalid = { msg ->
                                                                msg == null || msg.contains("Session Expired", ignoreCase = true)
                                                            }
                                                        ) { client ->
                                                            client.authorizedId = regNo
                                                            client.submitGeneralOuting(place, purpose, fromDate, toDate, fromTime, toTime)
                                                        }.getOrElse {
                                                            throw Exception("Session expired. Please pull down to sync again.")
                                                        }

                                                        withContext(Dispatchers.Main) {
                                                            if (responseMsg == "SUCCESS") {
                                                                callback.onResult(mapOf("success" to "General Leave Submitted!"))
                                                                SyncManager.enqueueSync(
                                                                    this@MainActivity,
                                                                    triggerTag = SyncManager.TAG_OUTING,
                                                                    priorityTab = "OUTINGS"
                                                                )
                                                            } else if (responseMsg.startsWith("ERROR:")) {
                                                                callback.onResult(
                                                                    mapOf(
                                                                        "error" to responseMsg.substringAfter(
                                                                            "ERROR:"
                                                                        )
                                                                    )
                                                                )
                                                            } else {
                                                                callback.onResult(mapOf("error" to "Submission Failed from VTOP"))
                                                            }
                                                        }
                                                    } catch (e: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            callback.onResult(
                                                                mapOf(
                                                                    "error" to (e.message
                                                                        ?: "Unknown Error")
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            override fun onVacationSubmit(
                                                place: String,
                                                purpose: String,
                                                fromDate: String,
                                                toDate: String,
                                                fromTime: String,
                                                toTime: String,
                                                callback: FetchCallback
                                            ) {
                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        val regNo =
                                                            Vault.getRegNo(this@MainActivity)
                                                        val responseMsg = SessionManager.withSyncClientRetry(
                                                            context = this@MainActivity,
                                                            isSessionInvalid = { msg ->
                                                                msg == null || msg.contains("Session Expired", ignoreCase = true)
                                                            }
                                                        ) { client ->
                                                            client.authorizedId = regNo
                                                            client.submitVacationOuting(place, purpose, fromDate, toDate, fromTime, toTime)
                                                        }.getOrElse {
                                                            throw Exception("Session expired. Please pull down to sync again.")
                                                        }

                                                        withContext(Dispatchers.Main) {
                                                            if (responseMsg == "SUCCESS") {
                                                                callback.onResult(mapOf("success" to "Vacation Request Submitted!"))
                                                                SyncManager.enqueueSync(
                                                                    this@MainActivity,
                                                                    triggerTag = SyncManager.TAG_OUTING,
                                                                    priorityTab = "OUTINGS"
                                                                )
                                                            } else if (responseMsg.startsWith("ERROR:")) {
                                                                callback.onResult(
                                                                    mapOf(
                                                                        "error" to responseMsg.substringAfter(
                                                                            "ERROR:"
                                                                        )
                                                                    )
                                                                )
                                                            } else {
                                                                callback.onResult(mapOf("error" to "Submission Failed from VTOP"))
                                                            }
                                                        }
                                                    } catch (e: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            callback.onResult(
                                                                mapOf(
                                                                    "error" to (e.message
                                                                        ?: "Unknown Error")
                                                                )
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            override fun onDelete(id: String, type: String) {
                                                lifecycleScope.launch(Dispatchers.IO) {
                                                    try {
                                                        val regNo =
                                                            Vault.getRegNo(this@MainActivity)
                                                        val resultMsg = SessionManager.withSyncClientRetry(
                                                            context = this@MainActivity,
                                                            isSessionInvalid = { msg ->
                                                                msg == null || msg.contains("Session expired", ignoreCase = true)
                                                            }
                                                        ) { client ->
                                                            client.authorizedId = regNo
                                                            client.deleteOuting(id, type)
                                                        }.getOrElse {
                                                            throw Exception("Session expired. Please pull down to sync again.")
                                                        }

                                                        if (resultMsg.startsWith("SUCCESS")) {
                                                            val currentList =
                                                                OutingsRepository.outings.value.ifEmpty {
                                                                    Vault.getOutings(this@MainActivity)
                                                                }
                                                            val filtered = currentList.filterNot {
                                                                it.id == id && it.type.equals(
                                                                    type,
                                                                    ignoreCase = true
                                                                )
                                                            }
                                                            OutingsRepository.update(
                                                                this@MainActivity,
                                                                filtered
                                                            )

                                                            SessionManager.getSyncClient(this@MainActivity)?.let {
                                                                refreshAllOutingsSync(it, regNo)
                                                            }

                                                            withContext(Dispatchers.Main) {
                                                                val msg = resultMsg.substringAfter(
                                                                    ":",
                                                                    "Leave Cancelled!"
                                                                ).ifBlank { "Leave Cancelled!" }
                                                                Toast.makeText(
                                                                    this@MainActivity,
                                                                    msg,
                                                                    Toast.LENGTH_SHORT
                                                                ).show()
                                                                SyncManager.enqueueSync(
                                                                    this@MainActivity,
                                                                    triggerTag = SyncManager.TAG_OUTING,
                                                                    priorityTab = "OUTINGS"
                                                                )
                                                            }
                                                        } else {
                                                            withContext(Dispatchers.Main) {
                                                                val err = resultMsg.substringAfter(
                                                                    ":",
                                                                    "Failed to cancel request."
                                                                )
                                                                Toast.makeText(
                                                                    this@MainActivity,
                                                                    err,
                                                                    Toast.LENGTH_LONG
                                                                ).show()
                                                            }
                                                        }
                                                    } catch (e: Exception) {
                                                        withContext(Dispatchers.Main) {
                                                            Toast.makeText(
                                                                this@MainActivity,
                                                                "Error: ${e.message}",
                                                                Toast.LENGTH_SHORT
                                                            ).show()
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                                composable(
                                    route = "simulator",
                                    enterTransition = { EnterTransition.None },
                                    exitTransition = { ExitTransition.None },
                                    popEnterTransition = { EnterTransition.None },
                                    popExitTransition = { ExitTransition.None }
                                ) {
                                    val semInfo = Vault.getSelectedSemester(this@MainActivity)
                                    val currentSemName =
                                        semInfo[1] ?: semInfo[0] ?: "Unknown Semester"
                                    val timetable by TimetableRepository.timetable.collectAsState()
                                    val attendanceData by AttendanceRepository.attendance.collectAsState()

                                    BunkSimulatorTab(
                                        timetable = timetable ?: TimetableModel(),
                                        attendanceData = attendanceData,
                                        selectedSemester = currentSemName,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("faculty") {
                                    val client = SessionManager.getSyncClient(this@MainActivity)
                                    if (client != null) {
                                        FacultyScreen(
                                            vtopClient = client,
                                            onBack = { navController.popBackStack() }
                                        )
                                    } else {
                                        LaunchedEffect(Unit) { navController.popBackStack() }
                                    }
                                }
                                composable("course_page") {
                                    val timetable by TimetableRepository.timetable.collectAsState()
                                    CoursePageScreen(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        timetable = timetable,
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("grade_view") {
                                    GradeViewScreen(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("semester_timetable") {
                                    SemesterTimetableScreen(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("admin_timetables") {
                                    CapabilitiesProvider.AdminTimetablesScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("proctor_details") {
                                    CapabilitiesProvider.ProctorDetailsScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("admin_marks") {
                                    CapabilitiesProvider.AdminMarksScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("admin_grades") {
                                    CapabilitiesProvider.AdminGradesScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("admin_grade_history") {
                                    CapabilitiesProvider.AdminGradeHistoryScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("biometric_log") {
                                    BiometricLogScreen(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("admin_syllabus") {
                                    CapabilitiesProvider.AdminCourseSyllabusScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                                composable("admin_curriculum") {
                                    CapabilitiesProvider.AdminCurriculumScreenHost(
                                        vtopClient = SessionManager.getSyncClient(this@MainActivity),
                                        onBack = { navController.popBackStack() }
                                    )
                                }
                            }

                    if (showOtaGooglePrompt && isDataLoaded.value) {
                        GoogleSignInDialog(
                            onDismiss = { showOtaGooglePrompt = false },
                            onSuccess = { showOtaGooglePrompt = false }
                        )
                    }

                    val activeUpdate by AppState.availableUpdate
                    val autoStartDownload by AppState.autoStartUpdateDownload

                    AnimatedVisibility(
                        visible = activeUpdate != null,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(300)) { it / 8 },
                        exit = fadeOut(tween(150)) + slideOutVertically(tween(300)) { it / 8 },
                        modifier = Modifier.fillMaxSize().zIndex(50f)
                    ) {
                        activeUpdate?.let { info ->
                            UpdateSubView(
                                info = info,
                                autoStartDownload = autoStartDownload,
                                onDismiss = {
                                    AppState.availableUpdate.value = null
                                    AppState.autoStartUpdateDownload.value = false
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}