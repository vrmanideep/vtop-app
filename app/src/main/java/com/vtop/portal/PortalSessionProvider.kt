package com.vtop.portal

import android.content.Context
import android.util.Log
import com.vtop.core.SessionManager
import com.vtop.core.SessionType
import com.vtop.network.VtopClient
import com.vtop.logic.GmailOtpExtractor
import com.vtop.utils.Vault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object PortalSessionProvider {
    private const val TAG = "PORTAL_SESSION"

    private fun getOrCreatePortalClient(context: Context): VtopClient {
        SessionManager.getPortalClient()?.let { return it }
        Log.i(TAG, "Creating Portal session")
        val (client, _) = SessionManager.createClient(context, SessionType.PORTAL)
        return client
    }

    suspend fun getOrCreateSession(
        context: Context,
        isParallel: Boolean,
        fallbackClient: VtopClient,
        onStatusUpdate: suspend (String) -> Unit,
        onOtpRequested: suspend (VtopClient.OtpResolver) -> Unit
    ): Result<VtopClient> = withContext(Dispatchers.IO) {
        try {
            val authenticatingClient = if (isParallel) {
                Log.i(TAG, "Using Portal session")
                getOrCreatePortalClient(context)
            } else {
                Log.i(TAG, "Using Sync session")
                fallbackClient
            }

            var loginSuccess = false
            var attempts = 0
            val maxRetries = 3

            // Probe existing cookies first to skip autoLogin/captcha/OTP when session is still alive
            onStatusUpdate("Checking active session...")
            val probeHtml = try {
                authenticatingClient.fetchContentPageRawHtml()
            } catch (_: Exception) {
                null
            }
            val sessionAlive = !probeHtml.isNullOrBlank() &&
                    !probeHtml.contains("login", ignoreCase = true) &&
                    !probeHtml.contains("captcha", ignoreCase = true) &&
                    !probeHtml.contains("session expired", ignoreCase = true)

            if (sessionAlive) {
                Log.i(TAG, "Reusing active Portal session cookies (skipped autoLogin).")
                loginSuccess = true
            } else {
                Log.i(TAG, "Portal session expired or missing; falling back to autoLogin.")
                authenticatingClient.reinitializeSession(context)
            }

            while (attempts < maxRetries && !loginSuccess) {
                Log.i(TAG, "Login attempt ${attempts + 1}/$maxRetries")

                try {
                    loginSuccess = authenticatingClient.autoLogin(
                        context,
                        object : VtopClient.LoginListener {
                            override fun onStatusUpdate(message: String) {
                                // Replaced GlobalScope leak with caller-provided suspension
                                kotlinx.coroutines.runBlocking { onStatusUpdate(message) }
                            }

                            override fun onOtpRequired(resolver: VtopClient.OtpResolver) {
                                // Launch detached job strictly for polling so main auth thread remains active
                                kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
                                    val otpRequestedTime = System.currentTimeMillis()
                                    val savedEmail = Vault.getGoogleEmail(context)

                                    if (savedEmail.isNotBlank()) {
                                        onStatusUpdate("Fetching OTP from Gmail...")
                                        var extractedOtp: String? = null

                                        for (i in 1..6) {
                                            delay(3000)
                                            extractedOtp = GmailOtpExtractor.getLatestVtopOtp(context, savedEmail, otpRequestedTime)
                                            if (extractedOtp != null) break
                                        }

                                        if (extractedOtp != null) {
                                            onStatusUpdate("Verifying OTP...")
                                            resolver.submit(extractedOtp)
                                            return@launch
                                        }
                                    }
                                    onStatusUpdate("Awaiting manual OTP...")
                                    onOtpRequested(resolver)
                                }
                            }
                        }
                    )
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    Log.e(TAG, "Login attempt failed", e)
                    loginSuccess = false
                }

                if (!loginSuccess) {
                    attempts++
                    if (attempts < maxRetries) {
                        Log.i(TAG, "Retrying Portal login (${attempts + 1}/$maxRetries)")
                        authenticatingClient.reinitializeSession(context)
                    }
                }
            }

            if (loginSuccess) {
                Log.i(TAG, "Login successful")
                if (isParallel) {
                    Log.i(TAG, "Registering Portal session")
                    SessionManager.setPortalClient(authenticatingClient)
                }
                return@withContext Result.success(authenticatingClient)
            } else {
                Log.w(TAG, "Portal login failed after all retries")
                return@withContext Result.failure(Exception("Failed to bypass Captcha after 3 attempts or OTP cancelled. Please retry."))
            }

        } catch (e: Exception) {
            Log.e(TAG, "Portal login exception", e)
            return@withContext Result.failure(e)
        }
    }
}