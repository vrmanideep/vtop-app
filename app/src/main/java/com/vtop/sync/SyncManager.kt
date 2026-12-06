@file:Suppress("SpellCheckingInspection", "UNUSED_VARIABLE", "UNUSED_PARAMETER")

package com.vtop.sync

import android.content.Context
import android.util.Log
import androidx.glance.appwidget.updateAll
import com.vtop.widget.NextClassWidget
import com.vtop.core.*
import com.vtop.network.VtopClient
import com.vtop.network.VtopException
import com.vtop.network.FacultyScraper
import com.vtop.utils.*
import com.vtop.logic.*
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.performance.TelemetryTracer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

object SyncManager {
    private val syncScope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing = _isSyncing.asStateFlow()

    private const val MAX_RETRY = 3
    private const val TAG = "SYNC_MANAGER"
    @Volatile private var activeSyncJob: kotlinx.coroutines.Job? = null

    fun cancelActiveSync() {
        Log.i(TAG, "User explicitly requested sync cancellation.")
        activeSyncJob?.cancel()
        _isSyncing.value = false
        EventBus.tryEmit(AppEvent.SyncStatusChanged("IDLE"))
    }

    // Removed the redundant 'suspend' modifier here. Since it launches a coroutine natively, the function itself does not suspend.
    fun performSync(context: Context, priorityTab: String? = null, forceNewSession: Boolean = false, targetSemId: String? = null, skipLogin: Boolean = false) {
        if (_isSyncing.value) {
            Log.w(TAG, "performSync ignored: already syncing")
            return
        }

        activeSyncJob = syncScope.launch {
            try {
                _isSyncing.value = true
                EventBus.tryEmit(AppEvent.SyncStatusChanged("Initializing..."))

                val existingClient = SessionManager.getSyncClient()
                val client: VtopClient
                val username: String

                // FIX: Ignore the existing client if we are forcing a new session,
                // so we can fetch the freshly updated password from the Vault!
                if (existingClient != null && !forceNewSession) {
                    client = existingClient
                    username = client.username ?: ""
                } else {
                    val (newClient, credentials) = SessionManager.createClient(context, SessionType.SYNC)
                    SessionManager.setSyncClient(newClient)
                    client = newClient
                    username = credentials.first ?: ""
                }

                if (forceNewSession) {
                    client.reinitializeSession(context)
                }

                var loginSuccess = skipLogin
                var attempts = 0

                if (!loginSuccess) {
                    EventBus.tryEmit(AppEvent.SyncStatusChanged("Logging in..."))
                    TelemetryTracer.trace("Login", TelemetryModule.AUTH) {

                        while (attempts < MAX_RETRY && !loginSuccess) {
                            try {
                                // Capture BEFORE sending the login request.
                                // The OTP email can arrive before the callback is executed.
                                val loginAttemptStartedAt = System.currentTimeMillis()

                                loginSuccess = client.autoLogin(
                                    context,
                                    object : VtopClient.LoginListener {

                                        override fun onStatusUpdate(message: String) {}

                                        override fun onOtpRequired(resolver: VtopClient.OtpResolver) {
                                            // Use the timestamp captured before the login request.
                                            val otpRequestedTime = loginAttemptStartedAt

                                            syncScope.launch(Dispatchers.IO) {
                                                try {
                                                    val savedEmail = Vault.getGoogleEmail(context)

                                                    if (savedEmail.isNotBlank()) {
                                                        EventBus.tryEmit(
                                                            AppEvent.SyncStatusChanged("Fetching OTP from Gmail...")
                                                        )

                                                        val extractedOtp =
                                                            GmailOtpExtractor.getLatestVtopOtp(
                                                                context = context,
                                                                emailAddress = savedEmail,
                                                                otpRequestedTime = otpRequestedTime,
                                                                expectedLength = resolver.expectedLength
                                                            )

                                                        if (!extractedOtp.isNullOrBlank()) {
                                                            EventBus.tryEmit(
                                                                AppEvent.SyncStatusChanged("Verifying OTP...")
                                                            )

                                                            resolver.submit(extractedOtp)
                                                            return@launch
                                                        }
                                                    }

                                                    EventBus.tryEmit(
                                                        AppEvent.SyncStatusChanged("Awaiting manual OTP...")
                                                    )
                                                    EventBus.tryEmit(AppEvent.AuthOtpRequested(resolver))

                                                } catch (e: Exception) {
                                                    Log.e(TAG, "Automatic Gmail OTP retrieval failed", e)

                                                    EventBus.tryEmit(
                                                        AppEvent.SyncStatusChanged("Awaiting manual OTP...")
                                                    )
                                                    EventBus.tryEmit(AppEvent.AuthOtpRequested(resolver))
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
                                loginSuccess = false
                            }

                            if (!loginSuccess) {
                                attempts++

                                if (attempts < MAX_RETRY) {
                                    EventBus.tryEmit(
                                        AppEvent.ToastMessage("Login failed. Retrying...")
                                    )
                                    client.reinitializeSession(context)
                                    delay(2.seconds)
                                }
                            }
                        }
                    }
                }

                if (!loginSuccess) {
                    SessionManager.invalidateSync()
                    throw Exception("Failed to login after $MAX_RETRY attempts.")
                }
                // Automatically cleanup notifications that are fired previously after a successful login
                try {
                    NotificationHelper.dismissNotification(context, 999) // Invalid Credentials
                    NotificationHelper.dismissNotification(context, 998) // Account Locked
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to dismiss error notifications", e)
                }

                var authorizedId = Vault.getRegNo(context)
                val validRegNoRegex = Regex("""\b\d{2}[a-zA-Z]{3}\d{4}\b""")

                TelemetryTracer.trace("Registration Number Discovery", TelemetryModule.AUTH) {
                    if (authorizedId.isBlank() || authorizedId == "-" || !validRegNoRegex.matches(authorizedId)) {
                        EventBus.tryEmit(AppEvent.SyncStatusChanged("Establishing Session..."))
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
                val semId = targetSemId ?: semInfo[0] ?: ""
                val showOutings = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "SHOW_OUTINGS", true)

                // Removed the redundant 'suspend' modifier from this internal function
                fun updateStatus(msg: String) {
                    EventBus.tryEmit(AppEvent.SyncStatusChanged(msg))
                }

                val priority = priorityTab?.uppercase()

                TelemetryTracer.trace("Priority Fetch", TelemetryModule.SYNC) {
                    when (priority) {
                        "HOME" -> {
                            updateStatus("Syncing Timetable...")
                            syncTimetable(context, client, semId)
                            val tt = Vault.getTimetable(context)
                            if (tt != null) {
                                updateStatus("Caching Faculty Details...")
                                FacultyScraper.syncRegisteredFacultyDetails(context, client, tt)
                            }
                        }
                        "ATTENDANCE" -> {
                            updateStatus("Syncing Attendance...")
                            AttendanceSyncEngine.sync(context, client, semId, authorizedId, AttendanceSyncMode.OPTIMIZED, "ATT_OPT")
                        }
                        "EXAMS" -> { updateStatus("Syncing Exams..."); syncExams(context, client, semId) }
                        "MARKS" -> { updateStatus("Syncing Marks & Grades..."); syncMarks(context, client, semId) }
                        "OUTINGS" -> { if (showOutings) { updateStatus("Syncing Outings..."); syncOutings(context, client, authorizedId) } }
                        "PROFILE" -> {
                            updateStatus("Syncing Profile...")
                            val profileHtml = client.fetchProfileRawHtml(null)
                            ProfileRepository.update(context, ProfileParser.parse(profileHtml))
                        }
                        "CALENDAR" -> { syncCalendar(context, client, semId) } // Silent
                    }
                }

                TelemetryTracer.trace("Background Sync", TelemetryModule.SYNC) {
                    if (priority != "HOME") { updateStatus("Syncing Timetable..."); syncTimetable(context, client, semId) }
                    if (priority != "ATTENDANCE") {
                        updateStatus("Syncing Attendance...")
                        AttendanceSyncEngine.sync(context, client, semId, authorizedId, AttendanceSyncMode.OPTIMIZED, "ATT_OPT")
                    }
                    if (priority != "EXAMS") { updateStatus("Syncing Exams..."); syncExams(context, client, semId) }
                    if (priority != "MARKS") { updateStatus("Syncing Marks & Grades..."); syncMarks(context, client, semId) }
                    if (priority != "OUTINGS" && showOutings) { updateStatus("Syncing Outings..."); syncOutings(context, client, authorizedId) }
                    if (priority != "PROFILE") {
                        updateStatus("Syncing Profile...")
                        val profileHtml = client.fetchProfileRawHtml(null)
                        ProfileRepository.update(context, ProfileParser.parse(profileHtml))
                    }

                    if (priority != "CALENDAR") {
                        val existingCalendar = Vault.getAcademicCalendar(context, semId)
                        if (existingCalendar.isEmpty()) {
                            syncCalendar(context, client, semId) // Silent
                        }
                    }

                    TelemetryTracer.trace("Faculty", TelemetryModule.SYNC) {
                        try {
                            val downloadedFaculty = FacultyScraper.download(client)
                            if (downloadedFaculty.isNotEmpty()) {
                                FacultyStorage.saveFaculty(context, downloadedFaculty)
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "Faculty sync failed", e)
                        }
                    }
                }
                Vault.saveLastSyncTime(context)
                EventBus.tryEmit(AppEvent.SyncCompleted)
                EventBus.tryEmit(AppEvent.ToastMessage("Sync Complete!"))

            } catch (e: Exception) {
                SessionManager.invalidateSync()
                EventBus.tryEmit(AppEvent.SyncError(e))
                EventBus.tryEmit(AppEvent.ToastMessage("Sync Error: ${e.message}", isLong = true))
            } finally {
                _isSyncing.value = false
                EventBus.tryEmit(AppEvent.SyncStatusChanged("IDLE"))
            }
        }
    }
    private fun syncTimetable(context: Context, client: VtopClient, semId: String) {
        TelemetryTracer.trace("Timetable", TelemetryModule.SYNC) {
            val html = client.fetchTimetableRawHtml(semId, null)
            val data = TimetableParser.parse(html)
            TimetableRepository.update(context, data)
        }
    }

    private fun syncExams(context: Context, client: VtopClient, semId: String) {
        TelemetryTracer.trace("Exam Schedule", TelemetryModule.SYNC) {
            val html = client.fetchExamScheduleRawHtml(semId, null)
            val data = ExamScheduleParser.parse(html)
            ExamsRepository.update(context, data)
            if (SharedVaultBridge.shouldRunBackgroundTasks(context)) {
                ExamSeatScheduler.buildExamQueue(context, data)
            }
        }
    }

    private fun syncMarks(context: Context, client: VtopClient, semId: String) {
        TelemetryTracer.trace("Marks & Grades", TelemetryModule.SYNC) {
            val marksHtml = client.fetchMarksRawHtml(semId, null)
            val gradesHtml = client.fetchGradesRawHtml(semId, null)
            val historyHtml = client.fetchHistoryRawHtml(null)
            val fetchedSemesters = client.fetchSemesters()

            val mappedOptions = fetchedSemesters.map { map ->
                com.vtop.models.SemesterOption(id = map["id"] ?: "", name = map["name"] ?: "")
            }
            Vault.saveSemesterOptions(context, mappedOptions)
            val marksData = MarksParser.parseMarks(marksHtml)
            val gradesData = MarksParser.parseGrades(gradesHtml)
            val historyPair = MarksParser.parseHistory(historyHtml, context)

            MarksRepository.update(context, marksData)
            GradesRepository.updateGrades(context, gradesData)
            GradesRepository.updateHistory(context, historyPair.first, historyPair.second)
        }
    }

    private fun syncOutings(context: Context, client: VtopClient, authorizedId: String) {
        TelemetryTracer.trace("Outings", TelemetryModule.SYNC) {
            val oldOutings = Vault.getOutings(context) ?: emptyList()
            val genHtml = client.fetchGeneralOutingRawHtml(authorizedId, null)
            val weekHtml = client.fetchWeekendOutingRawHtml(authorizedId, null)
            val vacHtml = client.fetchVacationOutingRawHtml(authorizedId, null)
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

    private suspend fun syncCalendar(context: Context, client: VtopClient, semId: String) {
        TelemetryTracer.trace("Calendar", TelemetryModule.SYNC) {
            val semestersHtml = client.fetchCalendarSemestersRawHtml()
            val fetchedSems = AcademicCalendarParser.parseSemesters(semestersHtml)
            if (fetchedSems.isNotEmpty()) {
                Vault.saveCalendarSemesterOptions(context, fetchedSems)
            }

            val monthsHtml = client.fetchCalendarMonthsRawHtml(semId, "ALL")
            val availableDates = AcademicCalendarParser.parseMonths(monthsHtml)

            if (availableDates.isNotEmpty()) {
                val allEvents = mutableListOf<com.vtop.models.AcademicCalendarEvent>()
                availableDates.forEachIndexed { _, dateStr ->
                    val html = client.fetchCalendarRawHtml(semId, dateStr, "ALL")
                    if (!html.isNullOrBlank()) {
                        val monthlyEvents = CalendarParser.parseCalendarHtml(html)
                        allEvents.addAll(monthlyEvents)
                    }
                    delay(250.milliseconds) // WAF breather
                }
                if (allEvents.isNotEmpty()) {
                    CalendarRepository.update(context, semId, allEvents)
                }
            }
        }
    }
}