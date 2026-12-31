@file:Suppress("SpellCheckingInspection")

package com.vtop.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.vtop.core.AppEvent
import com.vtop.core.AppState
import com.vtop.core.AuthStateManager
import com.vtop.core.EventBus
import com.vtop.core.SessionManager
import com.vtop.core.SharedVaultBridge
import com.vtop.network.TurnstileSolver
import com.vtop.network.VtopClient
import com.vtop.sync.SyncManager
import com.vtop.ui.screens.auth.AuthLoadingScreen
import com.vtop.ui.screens.auth.AuthOtpScreen
import com.vtop.ui.screens.auth.LoginFormScreen
import com.vtop.ui.screens.auth.OnboardingScreen
import com.vtop.ui.screens.auth.SemesterSelectionScreen
import com.vtop.ui.theme.AppTheme
import com.vtop.ui.theme.AppThemeMode
import com.vtop.ui.theme.AuthState
import com.vtop.ui.theme.ThemeManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

class LoginActivity : ComponentActivity() {

    private var semesterSelectionCompleted = false

    override fun onResume() {
        super.onResume()
        AppState.isAppInForeground = true
    }

    override fun onPause() {
        super.onPause()
        AppState.isAppInForeground = false
    }

    override fun onDestroy() {
        if (!isChangingConfigurations && !semesterSelectionCompleted) {
            clearIncompleteAuthCredentials()
        }
        super.onDestroy()
    }

    private fun clearIncompleteAuthCredentials() {
        Vault.saveCredentials(this, "", "")
        AuthStateManager.cachedRegNo = ""
        AuthStateManager.cachedPassword = ""
        AuthStateManager.fetchedSemesters.value = emptyList()
        AuthStateManager.currentState.value = AuthState.FORM
        SharedVaultBridge.putBoolean(this, "VTOP_PREFS", "IS_EXPLICITLY_LOGGED_OUT", true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val isExplicitlyLoggedOut = SharedVaultBridge.getBoolean(this, "VTOP_PREFS", "IS_EXPLICITLY_LOGGED_OUT", false)
        val credentials = Vault.getCredentials(this)
        val savedReg = credentials[0]
        val savedPass = credentials[1]
        val savedSemId = Vault.getSelectedSemester(this).firstOrNull().orEmpty()

        if (!isExplicitlyLoggedOut &&
            !savedReg.isNullOrEmpty() &&
            !savedPass.isNullOrEmpty() &&
            savedSemId.isNotBlank()
        ) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        if (!savedReg.isNullOrEmpty() || !savedPass.isNullOrEmpty()) {
            clearIncompleteAuthCredentials()
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)

        val savedThemeString = SharedVaultBridge.getString(this, "VTOP_PREFS", "APP_THEME", AppThemeMode.SYSTEM.name)
            ?: AppThemeMode.SYSTEM.name
        val savedTheme = runCatching { AppThemeMode.valueOf(savedThemeString) }.getOrDefault(AppThemeMode.SYSTEM)
        ThemeManager.themeMode.value = savedTheme

        AuthStateManager.currentState.value = AuthState.FORM

        setContent {
            val themeMode by ThemeManager.themeMode
            val isDark = when (themeMode) {
                AppThemeMode.DARK -> true
                AppThemeMode.LIGHT -> false
                AppThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            var showOnboarding by remember { mutableStateOf(false) }
            var loadingStep by remember { mutableIntStateOf(0) }
            var checkingGmail by remember { mutableStateOf(false) }
            val currentState = AuthStateManager.currentState.value
            val errorMsg = AuthStateManager.loginError.value
            val otpResolver = AppState.currentOtpResolver.value

            LaunchedEffect(Unit) {
                EventBus.events.collect { event ->
                    if (event is AppEvent.TurnstileRequested) {
                        AppState.currentTurnstileRequest.value =
                            event.request as TurnstileSolver.TurnstileRequest
                    }
                }
            }

            val toggleTheme: () -> Unit = {
                val next = if (isDark) AppThemeMode.LIGHT else AppThemeMode.DARK
                ThemeManager.themeMode.value = next
                SharedVaultBridge.putString(this@LoginActivity, "VTOP_PREFS", "APP_THEME", next.name)
            }

            AppTheme(themeMode = themeMode) {
                when {
                    showOnboarding -> OnboardingScreen(
                        isDark = isDark,
                        onToggleTheme = toggleTheme,
                        onContinueToApp = {
                            startActivity(Intent(this@LoginActivity, MainActivity::class.java))
                            finish()
                        }
                    )

                    otpResolver != null -> AuthOtpScreen(
                        expectedLength = otpResolver.expectedLength,
                        checkingGmail = checkingGmail,
                        isDark = isDark,
                        onToggleTheme = toggleTheme,
                        onVerify = { otp ->
                            otpResolver.submit(otp)
                            AppState.currentOtpResolver.value = null
                        },
                        onCancel = {
                            otpResolver.cancel()
                            AppState.currentOtpResolver.value = null
                        }
                    )

                    currentState == AuthState.LOADING_SEMESTERS && AppState.currentTurnstileRequest.value == null -> AuthLoadingScreen(
                        regNo = AuthStateManager.cachedRegNo.ifBlank { savedReg.orEmpty() },
                        activeStep = loadingStep,
                        isDark = isDark,
                        onToggleTheme = toggleTheme
                    )

                    currentState == AuthState.SELECT_SEMESTER || currentState == AuthState.DOWNLOADING_DATA -> {
                        val sems = AuthStateManager.fetchedSemesters.value.ifEmpty {
                            loadSemestersFromCache(this@LoginActivity)
                        }
                        SemesterSelectionScreen(
                            regNo = AuthStateManager.cachedRegNo.ifBlank { savedReg.orEmpty() },
                            semesters = sems,
                            isDownloading = currentState == AuthState.DOWNLOADING_DATA,
                            isDark = isDark,
                            onToggleTheme = toggleTheme,
                            onOpenSemester = { semId, semName ->
                                semesterSelectionCompleted = true
                                Vault.saveSelectedSemester(this@LoginActivity, semId, semName)
                                SharedVaultBridge.putBoolean(this@LoginActivity, "VTOP_PREFS", "IS_EXPLICITLY_LOGGED_OUT", false)
                                lifecycleScope.launch(Dispatchers.IO) {
                                    SyncManager.performSync(
                                        context = this@LoginActivity,
                                        priorityTab = "HOME",
                                        forceNewSession = false,
                                        targetSemId = semId,
                                        skipLogin = true
                                    )
                                }
                                showOnboarding = true
                            },
                            onSwitchAccount = {
                                clearIncompleteAuthCredentials()
                            }
                        )
                    }

                    else -> LoginFormScreen(
                        savedReg = null,
                        savedPass = null,
                        isLoading = currentState == AuthState.LOADING_SEMESTERS,
                        errorMsg = errorMsg,
                        onToggleTheme = toggleTheme,
                        onSubmit = { regNo, pass ->
                            startLoginFlow(
                                regNo = regNo,
                                pass = pass,
                                onStepChanged = { loadingStep = it },
                                onCheckingGmailChanged = { checkingGmail = it }
                            )
                        }
                    )
                }
            }
        }
    }

    private fun startLoginFlow(
        regNo: String,
        pass: String,
        onStepChanged: (Int) -> Unit,
        onCheckingGmailChanged: (Boolean) -> Unit
    ) {
        AuthStateManager.cachedRegNo = regNo
        AuthStateManager.cachedPassword = pass
        Vault.saveCredentials(this, regNo, pass)
        SharedVaultBridge.putBoolean(this, "VTOP_PREFS", "IS_EXPLICITLY_LOGGED_OUT", false)
        AuthStateManager.loginError.value = null
        AuthStateManager.currentState.value = AuthState.LOADING_SEMESTERS
        onStepChanged(0)

        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val client = VtopClient(this@LoginActivity, regNo, pass)
                client.reinitializeSession(this@LoginActivity)

                var loginSuccess = false
                var attempts = 0
                val maxAttempts = 3

                while (!loginSuccess && attempts < maxAttempts) {
                    attempts++
                    if (attempts > 1) {
                        withContext(Dispatchers.Main) {
                            AuthStateManager.loginError.value = "Retrying login ($attempts/$maxAttempts)..."
                        }
                        delay(1.seconds)
                    }

                    loginSuccess = client.autoLogin(this@LoginActivity, object : VtopClient.LoginListener {
                        override fun onStatusUpdate(message: String) {
                            Log.d("VTOP_LOGIN", message)
                            val nextStep = if (message.contains("session", true) || message.contains("login", true)) 1 else 0
                            runOnUiThread { onStepChanged(nextStep) }
                        }

                        override fun onOtpRequired(resolver: VtopClient.OtpResolver) {
                            lifecycleScope.launch(Dispatchers.IO) {
                                val otpRequestedTime = System.currentTimeMillis()
                                val savedEmail = Vault.getGoogleEmail(this@LoginActivity)
                                if (savedEmail.isNotBlank()) {
                                    withContext(Dispatchers.Main) { onCheckingGmailChanged(true) }
                                    var extractedOtp: String? = null
                                    for (i in 1..6) {
                                        delay(3.seconds)
                                        extractedOtp = com.vtop.logic.GmailOtpExtractor.getLatestVtopOtp(
                                            context = this@LoginActivity,
                                            emailAddress = savedEmail,
                                            otpRequestedTime = otpRequestedTime,
                                            expectedLength = resolver.expectedLength
                                        )
                                        if (extractedOtp != null) break
                                    }
                                    withContext(Dispatchers.Main) { onCheckingGmailChanged(false) }
                                    if (extractedOtp != null) {
                                        resolver.submit(extractedOtp)
                                        return@launch
                                    }
                                }
                                withContext(Dispatchers.Main) {
                                    AppState.currentOtpResolver.value = resolver
                                }
                            }
                        }
                    })
                }

                if (loginSuccess) {
                    withContext(Dispatchers.Main) { onStepChanged(2) }
                    SessionManager.setSyncClient(client)
                    if (!client.authorizedId.isNullOrEmpty() && client.authorizedId != regNo) {
                        Vault.saveRegNo(this@LoginActivity, client.authorizedId)
                    }
                    val semestersList = client.fetchSemesters()
                    val firstSemName = semestersList.firstOrNull()?.get("name").orEmpty()
                    val currentIndex = getActiveSemesterIndex(this@LoginActivity, firstSemName)
                    val processed = semestersList.mapIndexed { index, map ->
                        map.toMutableMap().apply { this["isCurrent"] = (index == currentIndex).toString() }
                    }
                    withContext(Dispatchers.Main) {
                        AuthStateManager.loginError.value = null
                        AuthStateManager.fetchedSemesters.value = processed
                        AuthStateManager.currentState.value = AuthState.SELECT_SEMESTER
                    }
                } else {
                    withContext(Dispatchers.Main) {
                        clearIncompleteAuthCredentials()
                        AuthStateManager.loginError.value = "Login failed. VTOP might be unresponsive."
                        AuthStateManager.currentState.value = AuthState.FORM
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    clearIncompleteAuthCredentials()
                    AuthStateManager.loginError.value = e.message ?: "Network error"
                    AuthStateManager.currentState.value = AuthState.FORM
                }
            }
        }
    }

    private fun loadSemestersFromCache(context: Context): List <Map <String, String>> {
        val semesters = Vault.getCalendarSemesterOptions(context)
        if (semesters.isEmpty()) {
            return listOf(mapOf("id" to "DEFAULT", "name" to "Default Semester", "isCurrent" to "true"))
        }
        val selected = Vault.getSelectedSemester(context).firstOrNull()
        return semesters.map {
            mapOf("id" to it.id, "name" to it.name, "isCurrent" to (it.id == selected).toString())
        }
    }

    private fun getActiveSemesterIndex(context: Context, topSemesterName: String): Int {
        if (topSemesterName.isEmpty()) return 0
        return try {
            val jsonString = context.assets.open("academic_calendar.json").bufferedReader().use { it.readText() }
            val jsonObject = JSONObject(jsonString)
            if (!jsonObject.has("blocked_dates")) return 0
            val blocked = jsonObject.getJSONObject("blocked_dates")
            val sdf = SimpleDateFormat("dd-MM-yyyy", Locale.ENGLISH)
            val today = Calendar.getInstance()
            val currentYear = today.get(Calendar.YEAR)
            val todayDate = sdf.parse(sdf.format(today.time)) ?: return 0
            val keys = blocked.keys()
            while (keys.hasNext()) {
                val dateKey = keys.next()
                val eventName = blocked.getString(dateKey)
                val normalizedEvent = eventName.replace("Commencement of ", "", ignoreCase = true).trim()
                if (topSemesterName.contains(normalizedEvent, ignoreCase = true) || eventName.contains(topSemesterName, ignoreCase = true)) {
                    val targetDate = sdf.parse("$dateKey-$currentYear")
                    if (targetDate != null && targetDate.after(todayDate)) return 1
                }
            }
            0
        } catch (_: Exception) {
            0
        }
    }
}