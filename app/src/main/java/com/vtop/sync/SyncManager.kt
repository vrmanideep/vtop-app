@file:Suppress("SpellCheckingInspection", "UNUSED_VARIABLE", "UNUSED_PARAMETER")

package com.vtop.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Log
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.Constraints
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.vtop.core.*
import com.vtop.logic.*
import com.vtop.models.AcademicCalendarEvent
import com.vtop.models.ExamScheduleModel
import com.vtop.logic.FacultyScraper
import com.vtop.network.VtopClient
import com.vtop.network.VtopException
import com.vtop.telemetry.Telemetry
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.model.TelemetryStatus
import com.vtop.telemetry.performance.TelemetryTracer
import com.vtop.utils.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.coroutines.coroutineContext
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

object SyncManager {
    const val UNIFIED_SYNC_WORK_NAME = "VTOP_UNIFIED_SYNC"
    const val PERIODIC_SYNC_WORK_NAME = "VTOP_BACKGROUND_SYNC"

    const val TAG_MANUAL = "MANUAL"
    const val TAG_BG = "BG"
    const val TAG_INIT = "INIT"
    const val TAG_EXAM = "EXAM"
    const val TAG_OUTING = "OUTING"

    const val KEY_TRIGGER_TAG = "TRIGGER_TAG"
    const val KEY_PRIORITY_TAB = "PRIORITY_TAB"
    const val KEY_FORCE_NEW_SESSION = "FORCE_NEW_SESSION"
    const val KEY_TARGET_SEM_ID = "TARGET_SEM_ID"
    const val KEY_SKIP_LOGIN = "SKIP_LOGIN"
    const val KEY_IS_EXAM_SYNC = "IS_EXAM_SYNC"

    private val syncScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val executionMutex = Mutex()

    @Volatile
    private var activeSyncJob: Job? = null

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()

    private const val MAX_RETRY = 2
    private const val TAG = "SYNC_MANAGER"
    private const val FACULTY_TTL_MS = 7L * 24 * 60 * 60 * 1000
    private const val PROFILE_TTL_MS = 24L * 60 * 60 * 1000
    private const val CREDITS_TTL_MS = 24L * 60 * 60 * 1000

    fun enqueueSync(
        context: Context,
        triggerTag: String = TAG_MANUAL,
        priorityTab: String? = null,
        forceNewSession: Boolean = false,
        targetSemId: String? = null,
        skipLogin: Boolean = false,
        isExamSync: Boolean = false
    ) {
        val appContext = context.applicationContext
        val isForegroundTrigger = triggerTag == TAG_MANUAL || triggerTag == TAG_INIT || triggerTag == TAG_OUTING

        val inputData = workDataOf(
            KEY_TRIGGER_TAG to triggerTag,
            KEY_PRIORITY_TAB to (priorityTab ?: ""),
            KEY_FORCE_NEW_SESSION to forceNewSession,
            KEY_TARGET_SEM_ID to (targetSemId ?: ""),
            KEY_SKIP_LOGIN to skipLogin,
            KEY_IS_EXAM_SYNC to isExamSync
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .apply {
                if (!isForegroundTrigger) {
                    setRequiresBatteryNotLow(true)
                }
            }
            .build()

        val requestBuilder = OneTimeWorkRequestBuilder<VtopSyncWorker>()
            .setInputData(inputData)
            .setConstraints(constraints)
            .addTag("VTOP_SYNC")
            .addTag(triggerTag)

        if (isForegroundTrigger) {
            requestBuilder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }

        val policy = if (triggerTag == TAG_MANUAL) {
            ExistingWorkPolicy.REPLACE
        } else {
            ExistingWorkPolicy.KEEP
        }

        WorkManager.getInstance(appContext).enqueueUniqueWork(
            UNIFIED_SYNC_WORK_NAME,
            policy,
            requestBuilder.build()
        )
    }

    fun performSync(
        context: Context,
        priorityTab: String? = null,
        forceNewSession: Boolean = false,
        targetSemId: String? = null,
        skipLogin: Boolean = false
    ) {
        enqueueSync(
            context = context,
            triggerTag = TAG_MANUAL,
            priorityTab = priorityTab,
            forceNewSession = forceNewSession,
            targetSemId = targetSemId,
            skipLogin = skipLogin
        )
    }

    fun cancelActiveSync() {
        Log.i(TAG, "User explicitly requested sync cancellation.")
        activeSyncJob?.cancel(CancellationException("Cancelled by user"))
        activeSyncJob = null
        _isSyncing.value = false
        EventBus.tryEmit(AppEvent.SyncStatusChanged("IDLE"))
    }

    fun cancelActiveSync(context: Context) {
        cancelActiveSync()
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIFIED_SYNC_WORK_NAME)
    }

    private fun hasValidatedNetwork(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (e: Exception) {
            Log.w(TAG, "Connectivity pre-flight check failed; proceeding anyway", e)
            true
        }
    }

    private fun isSessionPageAlive(html: String?): Boolean {
        if (html.isNullOrBlank()) return false
        val lower = html.lowercase(Locale.ENGLISH)

        val looksLikeLoginPage =
            lower.contains("vtoploginform") ||
                    lower.contains("name=\"username\"") ||
                    lower.contains("name=\"uname\"") ||
                    lower.contains("name=\"captchastr\"") ||
                    lower.contains("id=\"captcha\"") ||
                    lower.contains("prelogin/setup") ||
                    lower.contains("action=\"/vtop/login\"") ||
                    lower.contains("session timed out") ||
                    lower.contains("session expired") ||
                    lower.contains("invalid session")

        if (looksLikeLoginPage) return false

        val hasDashboardMarker =
            lower.contains("authorizedid") ||
                    lower.contains("verifymenu") ||
                    lower.contains("studenttimetable") ||
                    lower.contains("logout") ||
                    !SessionManager.extractAuthorizedIdFromContent(html).isNullOrBlank()

        return hasDashboardMarker
    }

    private fun String?.clean(): String {
        if (this.isNullOrBlank() || this.trim() == "-" || this.trim().equals("TBD", ignoreCase = true) || this.trim().equals("N/A", ignoreCase = true) || this.trim().equals("null", ignoreCase = true)) {
            return " "
        }
        return this.trim()
    }

    private fun isTransientLoginReset(e: Throwable): Boolean {
        val msg = e.message.orEmpty().lowercase(Locale.ENGLISH)
        return e is VtopException.CaptchaFailed ||
                e is VtopException.SessionExpired ||
                e is VtopException.WafBlocked ||
                msg.contains("404") ||
                msg.contains("captcha") ||
                msg.contains("session") ||
                msg.contains("socket") ||
                msg.contains("timeout") ||
                msg.contains("reset")
    }

    private suspend inline fun runIsolatedModule(
        context: Context,
        moduleKey: String,
        moduleLabel: String,
        crossinline block: suspend () -> Unit
    ): Boolean {
        return try {
            block()
            Vault.saveModuleSyncTimestamp(context, moduleKey)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: VtopException.InvalidCredentials) {
            throw e
        } catch (e: VtopException.AuthenticationFailed) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Isolated module sync failed [$moduleKey]: ${e.message}", e)
            Telemetry.log(
                level = TelemetryStatus.ERROR,
                tag = TAG,
                message = "$moduleLabel sync failed: ${e.message ?: e.javaClass.simpleName}",
                module = TelemetryModule.SYNC,
                metadata = mapOf(
                    "moduleKey" to moduleKey,
                    "exception" to e.javaClass.simpleName
                )
            )
            false
        }
    }

    suspend fun executeSync(
        context: Context,
        triggerTag: String = TAG_MANUAL,
        priorityTab: String? = null,
        forceNewSession: Boolean = false,
        targetSemId: String? = null,
        skipLogin: Boolean = false,
        isExamSync: Boolean = false
    ): Boolean = executionMutex.withLock {
        val isManual = triggerTag == TAG_MANUAL
        val isUserVisible = isManual || triggerTag == TAG_INIT
        activeSyncJob = coroutineContext[Job]

        Telemetry.log(
            level = TelemetryStatus.INFO,
            tag = TAG,
            message = "Sync started ($triggerTag)",
            module = TelemetryModule.SYNC,
            metadata = mapOf(
                "triggerTag" to triggerTag,
                "priorityTab" to (priorityTab ?: "NONE"),
                "forceNewSession" to forceNewSession,
                "skipLogin" to skipLogin
            )
        )

        fun updateStatus(msg: String) {
            if (isUserVisible) {
                EventBus.tryEmit(AppEvent.SyncStatusChanged(msg))
            }
        }

        try {
            _isSyncing.value = true
            updateStatus("Checking network...")

            if (!hasValidatedNetwork(context)) {
                Telemetry.log(
                    level = TelemetryStatus.WARNING,
                    tag = TAG,
                    message = "Sync skipped: No validated internet connection",
                    module = TelemetryModule.SYNC,
                    metadata = mapOf("triggerTag" to triggerTag)
                )
                if (isManual) {
                    EventBus.tryEmit(AppEvent.ToastMessage("No internet connection."))
                }
                return false
            }

            updateStatus("Initializing...")

            val existingClient = SessionManager.getSyncClient()
            val client: VtopClient
            val username: String

            if (existingClient != null && !forceNewSession) {
                client = existingClient
                username = client.username ?: ""
            } else {
                val (newClient, credentials) = SessionManager.createClient(context, SessionType.SYNC)
                SessionManager.setSyncClient(newClient)
                client = newClient
                username = credentials.first ?: ""
            }

            if (username.isBlank()) {
                return false
            }

            if (forceNewSession) {
                client.reinitializeSession(context)
            }

            suspend fun performAutoLogin(currentClient: VtopClient): Boolean {
                var loginOk = false
                var attempts = 0
                var otpJob: Job? = null

                updateStatus("Logging in...")
                TelemetryTracer.trace("Login", TelemetryModule.AUTH) {
                    while (attempts < MAX_RETRY && !loginOk) {
                        try {
                            val loginAttemptStartedAt = System.currentTimeMillis()
                            loginOk = currentClient.autoLogin(
                                context,
                                object : VtopClient.LoginListener {
                                    override fun onStatusUpdate(message: String) {}
                                    override fun onOtpRequired(resolver: VtopClient.OtpResolver) {
                                        val otpRequestedTime = loginAttemptStartedAt
                                        otpJob?.cancel()
                                        otpJob = syncScope.launch(Dispatchers.IO) {
                                            try {
                                                val savedEmail = Vault.getGoogleEmail(context)
                                                if (savedEmail.isNotBlank()) {
                                                    updateStatus("Fetching OTP from Gmail...")
                                                    val pollAttempts = if (isManual) 2 else 6
                                                    var extractedOtp: String? = null
                                                    repeat(pollAttempts) { idx ->
                                                        if (extractedOtp.isNullOrBlank()) {
                                                            if (idx > 0) delay(3.seconds)
                                                            extractedOtp = GmailOtpExtractor.getLatestVtopOtp(
                                                                context = context,
                                                                emailAddress = savedEmail,
                                                                otpRequestedTime = otpRequestedTime,
                                                                expectedLength = resolver.expectedLength
                                                            )
                                                        }
                                                    }
                                                    if (!extractedOtp.isNullOrBlank()) {
                                                        updateStatus("Verifying OTP...")
                                                        resolver.submit(extractedOtp)
                                                        return@launch
                                                    }
                                                }

                                                if (AppState.isAppInForeground) {
                                                    updateStatus("Awaiting manual OTP...")
                                                    EventBus.tryEmit(AppEvent.AuthOtpRequested(resolver))
                                                } else {
                                                    NotificationHelper.showNotification(
                                                        context = context,
                                                        title = "VTOP Sync Paused",
                                                        message = "VTOP requires an OTP. Tap to open the app and resume syncing.",
                                                        notificationId = NotificationHelper.OTP_NOTIFICATION_ID
                                                    )
                                                    resolver.cancel()
                                                }
                                            } catch (e: Exception) {
                                                if (e is CancellationException) return@launch
                                                Log.e(TAG, "Automatic Gmail OTP retrieval failed", e)
                                                if (AppState.isAppInForeground) {
                                                    updateStatus("Awaiting manual OTP...")
                                                    EventBus.tryEmit(AppEvent.AuthOtpRequested(resolver))
                                                } else {
                                                    resolver.cancel()
                                                }
                                            }
                                        }
                                    }
                                }
                            )
                        } catch (e: VtopException.InvalidCredentials) {
                            SessionManager.invalidateSync()
                            throw e
                        } catch (e: VtopException.AuthenticationFailed) {
                            SessionManager.invalidateSync()
                            throw e
                        } catch (e: Exception) {
                            if (e is CancellationException) throw e
                            loginOk = false
                            val attemptNum = attempts + 1
                            Telemetry.log(
                                level = TelemetryStatus.WARNING,
                                tag = "AUTH",
                                message = "Login attempt $attemptNum/$MAX_RETRY failed: ${e.message ?: e.javaClass.simpleName}",
                                module = TelemetryModule.AUTH
                            )
                        } finally {
                            otpJob?.cancel()
                            otpJob = null
                        }

                        if (!loginOk) {
                            attempts++
                            if (attempts < MAX_RETRY) {
                                currentClient.reinitializeSession(context)
                                delay(800.milliseconds)
                            }
                        }
                    }
                }
                return loginOk
            }

            // Try reusing existing cookies first for both manual and background syncs
            var loginSuccess = skipLogin
            var usedCachedSession = false

            if (!loginSuccess && existingClient != null && !forceNewSession) {
                updateStatus("Checking active session...")
                val probeHtml = try {
                    client.fetchContentPageRawHtml()
                } catch (_: Exception) {
                    null
                }
                val sessionAlive = isSessionPageAlive(probeHtml)

                if (sessionAlive) {
                    loginSuccess = true
                    usedCachedSession = true
                    Log.i(TAG, "Reusing active VTOP session cookies (skipped autoLogin).")
                } else {
                    Log.i(TAG, "Cached VTOP session expired; falling back to autoLogin.")
                    client.reinitializeSession(context)
                }
            }

            if (!loginSuccess) {
                loginSuccess = performAutoLogin(client)
            }

            if (!loginSuccess) {
                SessionManager.invalidateSync()
                throw VtopException.SessionExpired("Silent login retries exhausted after $MAX_RETRY attempts.")
            }

            try {
                NotificationHelper.dismissNotification(context, 999)
                NotificationHelper.dismissNotification(context, 998)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to dismiss error notifications", e)
            }

            var authorizedId = Vault.getRegNo(context)
            val validRegNoRegex = Regex("""\b\d{2}[a-zA-Z]{3}\d{4}\b""")

            if (authorizedId.isBlank() || authorizedId == "-" || !validRegNoRegex.matches(authorizedId)) {
                TelemetryTracer.trace("Registration Number Discovery", TelemetryModule.AUTH) {
                    updateStatus("Establishing Session...")
                    val contentHtml = client.fetchContentPageRawHtml()
                    val scrapedId = SessionManager.extractAuthorizedIdFromContent(contentHtml)

                    if (!scrapedId.isNullOrBlank() && validRegNoRegex.matches(scrapedId)) {
                        authorizedId = scrapedId
                        Vault.saveRegNo(context, authorizedId)
                    } else {
                        authorizedId = username
                    }
                }
            }

            client.authorizedId = authorizedId

            val semInfo = Vault.getSelectedSemester(context)
            val semId = targetSemId?.takeIf { it.isNotBlank() } ?: semInfo[0] ?: ""
            val showOutings = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "SHOW_OUTINGS", true)
            val priority = priorityTab?.takeIf { it.isNotBlank() }?.uppercase(Locale.ENGLISH)

            val failedModules = mutableListOf<String>()

            TelemetryTracer.trace("Priority Fetch", TelemetryModule.SYNC) {
                when (priority) {
                    "HOME" -> {
                        updateStatus("Syncing Timetable...")
                        if (!runIsolatedModule(context, "HOME", "Timetable") {
                                syncTimetable(context, client, semId)
                            }) failedModules.add("Timetable")
                    }
                    "ATTENDANCE" -> {
                        updateStatus("Syncing Attendance...")
                        if (!runIsolatedModule(context, "ATTENDANCE", "Attendance") {
                                AttendanceSyncEngine.sync(context, client, semId, authorizedId, AttendanceSyncMode.OPTIMIZED, "ATT_OPT")
                            }) failedModules.add("Attendance")
                    }
                    "EXAMS" -> {
                        updateStatus("Syncing Exams...")
                        if (!runIsolatedModule(context, "EXAMS", "Exams") {
                                syncExams(context, client, semId, notifySeatChanges = isExamSync)
                            }) failedModules.add("Exams")
                    }
                    "MARKS" -> {
                        updateStatus("Syncing Marks & Grades...")
                        if (!runIsolatedModule(context, "MARKS", "Marks & Grades") {
                                syncMarks(context, client, semId, notifyNewMarks = !isManual)
                            }) failedModules.add("Marks")
                    }
                    "OUTINGS" -> {
                        if (showOutings) {
                            updateStatus("Syncing Outings...")
                            if (!runIsolatedModule(context, "OUTINGS", "Outings") {
                                    syncOutings(context, client, authorizedId)
                                }) failedModules.add("Outings")
                        }
                    }
                    "PROFILE" -> {
                        updateStatus("Syncing Profile...")
                        if (!runIsolatedModule(context, "PROFILE", "Profile") {
                                val profileHtml = client.fetchProfileRawHtml(null)
                                    ?: throw VtopException.ServerError("Profile response was empty")
                                ProfileRepository.update(context, ProfileParser.parse(profileHtml))
                            }) failedModules.add("Profile")
                    }
                    "CALENDAR" -> {
                        if (!runIsolatedModule(context, "CALENDAR", "Calendar") {
                                syncCalendar(context, client, semId, emitUpdatedEvent = !isManual)
                            }) failedModules.add("Calendar")
                    }
                }
            }

            TelemetryTracer.trace("Background Sync", TelemetryModule.SYNC) {
                if (priority != "HOME") {
                    updateStatus("Syncing Timetable...")
                    if (!runIsolatedModule(context, "HOME", "Timetable") {
                            syncTimetable(context, client, semId)
                        }) failedModules.add("Timetable")
                }
                if (priority != "ATTENDANCE") {
                    updateStatus("Syncing Attendance...")
                    if (!runIsolatedModule(context, "ATTENDANCE", "Attendance") {
                            AttendanceSyncEngine.sync(
                                context,
                                client,
                                semId,
                                authorizedId,
                                AttendanceSyncMode.OPTIMIZED,
                                if (isManual) "ATT_OPT" else "ATT_OPT_BG"
                            )
                        }) failedModules.add("Attendance")
                }
                if (priority != "EXAMS") {
                    updateStatus("Syncing Exams...")
                    if (!runIsolatedModule(context, "EXAMS", "Exams") {
                            syncExams(context, client, semId, notifySeatChanges = isExamSync)
                        }) failedModules.add("Exams")
                }
                if (priority != "MARKS") {
                    updateStatus("Syncing Marks & Grades...")
                    if (!runIsolatedModule(context, "MARKS", "Marks & Grades") {
                            syncMarks(context, client, semId, notifyNewMarks = !isManual)
                        }) failedModules.add("Marks")
                }
                if (priority != "OUTINGS" && showOutings) {
                    updateStatus("Syncing Outings...")
                    if (!runIsolatedModule(context, "OUTINGS", "Outings") {
                            syncOutings(context, client, authorizedId)
                        }) failedModules.add("Outings")
                }
                if (priority != "PROFILE") {
                    val lastProfileSync = Vault.getModuleSyncTimestamp(context, "PROFILE")
                    val isProfileFresh = !isManual &&
                            lastProfileSync > 0L &&
                            (System.currentTimeMillis() - lastProfileSync) < PROFILE_TTL_MS

                    if (!isProfileFresh) {
                        updateStatus("Syncing Profile...")
                        if (!runIsolatedModule(context, "PROFILE", "Profile") {
                                val profileHtml = client.fetchProfileRawHtml(null)
                                    ?: throw VtopException.ServerError("Profile response was empty")
                                ProfileRepository.update(context, ProfileParser.parse(profileHtml))
                            }) failedModules.add("Profile")
                    }
                }

                if (priority != "CALENDAR") {
                    val existingCalendar = Vault.getAcademicCalendar(context, semId)
                    if (existingCalendar.isEmpty()) {
                        if (!runIsolatedModule(context, "CALENDAR", "Calendar") {
                                syncCalendar(context, client, semId, emitUpdatedEvent = !isManual)
                            }) failedModules.add("Calendar")
                    }
                }

                TelemetryTracer.trace("Faculty", TelemetryModule.SYNC) {
                    try {
                        val prefs = context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
                        val lastFacultySync = prefs.getLong("LAST_FACULTY_SYNC_MS", 0L)
                        val isCacheFresh = FacultyStorage.hasFaculty(context) &&
                                (System.currentTimeMillis() - lastFacultySync) < FACULTY_TTL_MS

                        if (!isCacheFresh) {
                            val downloadedFaculty = FacultyScraper.download(client)
                            if (downloadedFaculty.isNotEmpty()) {
                                FacultyStorage.saveFaculty(context, downloadedFaculty)
                                prefs.edit().putLong("LAST_FACULTY_SYNC_MS", System.currentTimeMillis()).apply()
                            }
                        }

                        val currentTimetable = TimetableRepository.timetable.value
                            ?: Vault.getTimetableForSem(context, semId)
                            ?: Vault.getTimetable(context)
                        FacultyScraper.syncRegisteredFacultyDetails(context, client, currentTimetable)
                    } catch (e: Exception) {
                        Log.e(TAG, "Faculty sync failed", e)
                    }
                }
            }

            Vault.saveLastSyncTime(context)
            if (isManual) {
                EventBus.tryEmit(AppEvent.SyncCompleted)
                if (failedModules.isEmpty()) {
                    EventBus.tryEmit(AppEvent.ToastMessage("Sync Complete!"))
                } else {
                    EventBus.tryEmit(
                        AppEvent.ToastMessage(
                            "Synced with errors in: ${failedModules.joinToString(", ")}",
                            isLong = true
                        )
                    )
                }
            }
            return true
        } catch (e: CancellationException) {
            Telemetry.log(
                level = TelemetryStatus.WARNING,
                tag = TAG,
                message = "Sync cancelled by user ($triggerTag)",
                module = TelemetryModule.SYNC
            )
            if (isManual) {
                EventBus.tryEmit(AppEvent.ToastMessage("Sync stopped."))
            }
            throw e
        } catch (e: VtopException.InvalidCredentials) {
            Telemetry.log(
                level = TelemetryStatus.ERROR,
                tag = TAG,
                message = "Sync aborted: Invalid credentials",
                module = TelemetryModule.SYNC,
                metadata = mapOf("triggerTag" to triggerTag)
            )
            SessionManager.invalidateSync()
            if (isManual) {
                EventBus.tryEmit(AppEvent.SyncError(e))
                EventBus.tryEmit(AppEvent.ToastMessage("Invalid username or password.", isLong = true))
            } else {
                Vault.saveCredentials(context, "", "")
                SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "IS_EXPLICITLY_LOGGED_OUT", true)
                NotificationHelper.showInvalidCredentialsNotification(context)
            }
            return false
        } catch (e: VtopException.AuthenticationFailed) {
            Telemetry.log(
                level = TelemetryStatus.ERROR,
                tag = TAG,
                message = "Sync aborted: Account locked",
                module = TelemetryModule.SYNC,
                metadata = mapOf("triggerTag" to triggerTag)
            )
            SessionManager.invalidateSync()
            if (isManual) {
                EventBus.tryEmit(AppEvent.SyncError(e))
                EventBus.tryEmit(AppEvent.ToastMessage(e.message ?: "Account locked.", isLong = true))
            } else {
                NotificationHelper.showAccountLockedNotification(context)
            }
            return false
        } catch (e: Exception) {
            val transient = isTransientLoginReset(e)
            Telemetry.log(
                level = if (transient) TelemetryStatus.WARNING else TelemetryStatus.ERROR,
                tag = TAG,
                message = "Sync ended (${if (transient) "transient" else "error"}): ${e.message ?: e.javaClass.simpleName}",
                module = TelemetryModule.SYNC,
                metadata = mapOf(
                    "triggerTag" to triggerTag,
                    "exception" to e.javaClass.simpleName,
                    "transient" to transient
                )
            )
            SessionManager.invalidateSync()
            if (isManual) {
                EventBus.tryEmit(AppEvent.SyncError(e))
                val msg = if (transient) "Connection timed out or session reset. Try again." else "Sync Error: ${e.message}"
                EventBus.tryEmit(AppEvent.ToastMessage(msg, isLong = true))
            }
            return false
        } finally {
            activeSyncJob = null
            _isSyncing.value = false
            EventBus.tryEmit(AppEvent.SyncStatusChanged("IDLE"))
        }
    }

    private fun syncTimetable(context: Context, client: VtopClient, semId: String) {
        TelemetryTracer.trace("Timetable", TelemetryModule.SYNC) {
            val html = client.fetchTimetableRawHtml(semId, null)
                ?: throw VtopException.ServerError("Timetable response was empty")
            val data = TimetableParser.parse(html)
            TimetableRepository.update(context, data)
        }
    }

    private suspend fun syncExams(context: Context, client: VtopClient, semId: String, notifySeatChanges: Boolean) {
        TelemetryTracer.trace("Exam Schedule", TelemetryModule.SYNC) {
            val oldExams: List<ExamScheduleModel> = Vault.getExamSchedule(context) ?: emptyList()
            val html = client.fetchExamScheduleRawHtml(semId, null)
                ?: throw VtopException.ServerError("Exam schedule response was empty")
            val data = ExamScheduleParser.parse(html)
            if (notifySeatChanges && data.isNotEmpty() && oldExams.isNotEmpty()) {
                val sdf = SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
                val today = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, 0)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.time

                val newlySeatedExams = data.filter { newExam ->
                    val hasSeat = !newExam.seatNumber.isNullOrBlank() && !newExam.seatNumber.contains("TBD", ignoreCase = true)
                    val isUpcoming = try {
                        val d = sdf.parse(newExam.examDate)
                        d != null && !d.before(today)
                    } catch (_: Exception) {
                        true
                    }
                    val oldExam = oldExams.find { it.courseCode == newExam.courseCode && it.examType == newExam.examType }
                    hasSeat && isUpcoming && (oldExam == null || oldExam.seatNumber != newExam.seatNumber)
                }

                newlySeatedExams.forEach { exam ->
                    val dateTimeString = "${exam.examDate} ${exam.reportingTime.clean().ifBlank { "09:00 AM" }}"
                    val examStartTimeMillis = try {
                        SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.ENGLISH).parse(dateTimeString)?.time ?: System.currentTimeMillis()
                    } catch (_: Exception) {
                        System.currentTimeMillis()
                    }
                    NotificationHelper.showExamSeatNotification(
                        context = context,
                        title = "Exam Seating Allotment",
                        message = "${exam.venue} | Seat ${exam.seatLocation} (${exam.seatNumber}) | ${exam.courseCode} ${exam.examType}",
                        examStartTimeMillis = examStartTimeMillis
                    )
                    delay(1.seconds)
                }
            }
            ExamsRepository.update(context, data)
            if (SharedVaultBridge.shouldRunBackgroundTasks(context)) {
                ExamSeatScheduler.buildExamQueue(context, data)
            }
        }
    }

    private suspend fun syncMarks(context: Context, client: VtopClient, semId: String, notifyNewMarks: Boolean) {
        TelemetryTracer.trace("Marks & Grades", TelemetryModule.SYNC) {
            val oldMarks = Vault.getMarks(context) ?: emptyList()
            val marksHtml = client.fetchMarksRawHtml(semId, null)
                ?: throw VtopException.ServerError("Marks response was empty")
            val gradesHtml = client.fetchGradesRawHtml(semId, null)
                ?: throw VtopException.ServerError("Grades response was empty")
            val historyHtml = client.fetchHistoryRawHtml(null)
                ?: throw VtopException.ServerError("Grade history response was empty")

            val registeredSemMaps = client.fetchSemesters()
            if (registeredSemMaps.isNotEmpty()) {
                val mappedOptions = registeredSemMaps.map { map ->
                    com.vtop.models.SemesterOption(id = map["id"] ?: "", name = map["name"] ?: "")
                }
                Vault.saveSemesterOptions(context, mappedOptions)
            }

            runCatching {
                val prefs = context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
                val lastCreditsSync = prefs.getLong("LAST_CREDITS_SYNC_MS", 0L)
                val isCreditsFresh = Vault.getCreditBaskets(context).isNotEmpty() &&
                        (System.currentTimeMillis() - lastCreditsSync) < CREDITS_TTL_MS

                if (!isCreditsFresh) {
                    val creditsHtml = client.fetchCreditsDistributionRawHtml()
                    if (!creditsHtml.isNullOrBlank()) {
                        val baseCategories = CreditsParser.parseCategories(creditsHtml)
                        if (baseCategories.isNotEmpty()) {
                            val enriched = baseCategories.map { cat ->
                                val subBaskets = if (cat.code.isNotEmpty()) {
                                    val detailHtml = client.fetchBasketDistributionDetailRawHtml(cat.code)
                                    if (!detailHtml.isNullOrBlank()) CreditsParser.parseSubBaskets(detailHtml) else emptyList()
                                } else {
                                    emptyList()
                                }
                                cat.copy(subBaskets = subBaskets)
                            }
                            Vault.saveCreditBaskets(context, enriched)
                            prefs.edit().putLong("LAST_CREDITS_SYNC_MS", System.currentTimeMillis()).apply()
                        }
                    }
                }

                val lastCurrSync = prefs.getLong("LAST_CURRICULUM_SYNC_MS", 0L)
                val isCurrFresh = Vault.getCurriculumCourseMap(context).isNotEmpty() &&
                        (System.currentTimeMillis() - lastCurrSync) < FACULTY_TTL_MS
                if (!isCurrFresh) {
                    val currHtml = client.fetchStudentCurriculumRawHtml()
                    if (!currHtml.isNullOrBlank()) {
                        val courseMap = CreditsParser.parseCurriculumCourseMap(currHtml)
                        if (courseMap.isNotEmpty()) {
                            Vault.saveCurriculumCourseMap(context, courseMap)
                            prefs.edit().putLong("LAST_CURRICULUM_SYNC_MS", System.currentTimeMillis()).apply()
                        }
                    }
                }
            }

            val marksData = MarksParser.parseMarks(marksHtml)
            val gradesData = MarksParser.parseGrades(gradesHtml)
            val historyPair = MarksParser.parseHistory(historyHtml, context)

            if (notifyNewMarks && marksData.isNotEmpty() && oldMarks.isNotEmpty()) {
                var notificationCount = 0
                marksData.forEach { newCourse ->
                    val oldCourse = oldMarks.find { it.courseCode == newCourse.courseCode && it.courseType == newCourse.courseType }
                    newCourse.details.forEach { newMark ->
                        val oldMark = oldCourse?.details?.find { it.title == newMark.title }
                        val validScore = newMark.scoredMark.isNotBlank() && newMark.scoredMark != "-"
                        if (validScore && (oldMark == null || oldMark.scoredMark != newMark.scoredMark)) {
                            NotificationHelper.showNotification(
                                context,
                                "New Marks Uploaded",
                                "Your ${newMark.title} marks for ${newCourse.courseTitle} - ${newCourse.courseType} have been updated.",
                                301 + notificationCount
                            )
                            notificationCount++
                            delay(1.seconds)
                        }
                    }
                }
            }

            MarksRepository.update(context, marksData)
            GradesRepository.updateGrades(context, gradesData)
            GradesRepository.updateHistory(context, historyPair.first, historyPair.second)
        }
    }

    private fun syncOutings(context: Context, client: VtopClient, authorizedId: String) {
        TelemetryTracer.trace("Outings", TelemetryModule.SYNC) {
            val oldOutings = Vault.getOutings(context) ?: emptyList()
            client.fetchLeaveSelectionRawHtml(authorizedId, null)
            val genHtml = client.fetchGeneralOutingRawHtml(authorizedId, null)
            val weekHtml = client.fetchWeekendOutingRawHtml(authorizedId, null)
            val vacHtml = client.fetchVacationOutingRawHtml(authorizedId, null)
            if (genHtml == null && weekHtml == null && vacHtml == null) {
                throw VtopException.ServerError("All outing endpoints returned empty responses")
            }
            val allOutings = OutingParser.parseGeneral(genHtml ?: "") +
                    OutingParser.parseWeekend(weekHtml ?: "") +
                    OutingParser.parseVacation(vacHtml ?: "")
            if (allOutings.isNotEmpty()) {
                OutpassCacheManager.autoCacheUpcomingApproved(context, client, authorizedId, allOutings)
                OutpassCacheManager.notifyStatusChanges(context, oldOutings, allOutings)
                OutingsRepository.update(context, allOutings)
            }
        }
    }

    private suspend fun syncCalendar(context: Context, client: VtopClient, semId: String, emitUpdatedEvent: Boolean) {
        TelemetryTracer.trace("Calendar", TelemetryModule.SYNC) {
            val semestersHtml = client.fetchCalendarSemestersRawHtml()
            val fetchedSems = AcademicCalendarParser.parseSemesters(semestersHtml)
            if (fetchedSems.isNotEmpty()) {
                Vault.saveCalendarSemesterOptions(context, fetchedSems)
            }

            val monthsHtml = client.fetchCalendarMonthsRawHtml(semId, "ALL")
            val availableDates = AcademicCalendarParser.parseMonths(monthsHtml)

            if (availableDates.isNotEmpty()) {
                val allEvents = mutableListOf<AcademicCalendarEvent>()
                availableDates.forEach { dateStr ->
                    val html = client.fetchCalendarRawHtml(semId, dateStr, "ALL", false)
                    if (!html.isNullOrBlank()) {
                        val monthlyEvents = CalendarParser.parseCalendarHtml(html)
                        allEvents.addAll(monthlyEvents)
                    }
                    delay(150.milliseconds)
                }
                if (allEvents.isNotEmpty()) {
                    CalendarRepository.update(context, semId, allEvents)
                    if (emitUpdatedEvent) {
                        EventBus.emit(AppEvent.CalendarUpdated)
                    }
                }
            }
        }
    }
}