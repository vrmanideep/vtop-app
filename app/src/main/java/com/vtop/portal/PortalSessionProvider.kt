package com.vtop.portal

import android.content.Context
import android.util.Log
import com.vtop.core.SessionManager
import com.vtop.core.SessionType
import com.vtop.logic.GmailOtpExtractor
import com.vtop.network.VtopClient
import com.vtop.utils.Vault
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

object PortalSessionProvider {
    private const val TAG = "PORTAL_SESSION"
    private const val VTOP_CONTENT = "https://vtop.vitap.ac.in/vtop/content"

    private fun getOrCreatePortalClient(context: Context): VtopClient {
        SessionManager.getPortalClient()?.let { return it }
        Log.i(TAG, "Creating Portal session")
        val (client, _) = SessionManager.createClient(context, SessionType.PORTAL)
        return client
    }

    /** Verifies stored cookies actually grant access to /vtop/content before handing off to WebView. */
    private fun isSessionAlive(client: VtopClient): Boolean {
        val cookies = client.client.cookieJar.loadForRequest(VTOP_CONTENT.toHttpUrl())
        if (cookies.isEmpty()) return false
        return try {
            val req = Request.Builder().url(VTOP_CONTENT).get().build()
            client.client.newCall(req).execute().use { resp ->
                val finalPath = resp.request.url.encodedPath
                if (finalPath.startsWith("/vtop/login") || finalPath.startsWith("/vtop/open/page")) {
                    Log.i(TAG, "Stored session redirected to $finalPath — expired.")
                    return false
                }
                val body = resp.body?.string().orEmpty()
                val alive = resp.isSuccessful &&
                        body.contains("data-url") &&
                        !body.contains("/vtop/prelogin/setup")
                Log.i(TAG, "Session health check: alive=$alive (HTTP ${resp.code}, path=$finalPath)")
                alive
            }
        } catch (e: Exception) {
            Log.w(TAG, "Session health check failed: ${e.message}")
            false
        }
    }

    suspend fun getOrCreateSession(
        context: Context,
        isParallel: Boolean,
        fallbackClient: VtopClient,
        onStatusUpdate: suspend (String) -> Unit,
        onOtpRequested: suspend (VtopClient.OtpResolver) -> Unit,
        forceLogin: Boolean = false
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

            if (!forceLogin && isSessionAlive(authenticatingClient)) {
                Log.i(TAG, "Using verified live session (skipped autoLogin).")
                loginSuccess = true
            } else {
                onStatusUpdate("Session expired, signing in...")
                authenticatingClient.reinitializeSession(context)
            }

            while (attempts < maxRetries && !loginSuccess) {
                Log.i(TAG, "Login attempt ${attempts + 1}/$maxRetries")

                try {
                    loginSuccess = authenticatingClient.autoLogin(
                        context,
                        object : VtopClient.LoginListener {
                            override fun onStatusUpdate(message: String) {
                                runBlocking { onStatusUpdate(message) }
                            }

                            override fun onOtpRequired(resolver: VtopClient.OtpResolver) {
                                CoroutineScope(Dispatchers.IO).launch {
                                    val otpRequestedTime = System.currentTimeMillis()
                                    val savedEmail = Vault.getGoogleEmail(context)

                                    if (savedEmail.isNotBlank()) {
                                        onStatusUpdate("Fetching OTP from Gmail...")
                                        var extractedOtp: String? = null

                                        for (i in 1..6) {
                                            delay(3000)
                                            extractedOtp = GmailOtpExtractor.getLatestVtopOtp(
                                                context, savedEmail, otpRequestedTime
                                            )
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
                return@withContext Result.failure(
                    Exception("Failed to bypass Captcha after 3 attempts or OTP cancelled. Please retry.")
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Portal login exception", e)
            return@withContext Result.failure(e)
        }
    }
}