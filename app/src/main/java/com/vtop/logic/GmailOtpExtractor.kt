package com.vtop.logic

import android.accounts.Account
import android.content.Context
import android.util.Base64
import android.util.Log
import com.google.android.gms.auth.GoogleAuthUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.regex.Pattern

object GmailOtpExtractor {
    private const val TAG = "GMAIL_EXTRACTOR"
    private const val SENDER = "noreply.sdc@vitap.ac.in"
    private const val MIN_OTP_LEN = 2
    private const val MAX_OTP_LEN = 30

    private val CONTEXTUAL_OTP_PATTERN = Pattern.compile(
        "(?is)(?:your\\s+one[- ]time\\s+password|\\botp(?:\\s+code)?\\b|one[- ]time\\s+password|verification\\s+code|security\\s+code)" +
                "[^A-Za-z0-9!@#$%^&*()_+\\-=\\[\\]{};:'\"\\\\|,.<>/?~`]{0,40}" +
                "([A-Za-z0-9!@#$%^&*()_+\\-=\\[\\]{};:'\"\\\\|,.<>/?~`]{$MIN_OTP_LEN,$MAX_OTP_LEN})"
    )

    suspend fun getLatestVtopOtp(
        context: Context,
        emailAddress: String,
        otpRequestedTime: Long,
        expectedLength: Int? = null
    ): String? = withContext(Dispatchers.IO) {
        if (expectedLength != null && expectedLength !in MIN_OTP_LEN..MAX_OTP_LEN) {
            Log.e(TAG, "Unsupported OTP length: $expectedLength")
            return@withContext null
        }

        try {
            val account = Account(emailAddress, "com.google")
            val scope = "oauth2:https://www.googleapis.com/auth/gmail.readonly"
            val accessToken = GoogleAuthUtil.getToken(context, account, scope)

            val afterSeconds = ((otpRequestedTime - 10_000L).coerceAtLeast(0L)) / 1000L
            val query = "from:$SENDER after:$afterSeconds"
            val searchUrl = URL(
                "https://gmail.googleapis.com/gmail/v1/users/me/messages?q=" +
                        URLEncoder.encode(query, "UTF-8") + "&maxResults=10"
            )

            for (attempt in 1..10) {
                Log.d(TAG, "Gmail OTP search attempt $attempt; range=$MIN_OTP_LEN..$MAX_OTP_LEN")
                val searchJson = getJson(searchUrl, accessToken)
                val messages = searchJson?.optJSONArray("messages")

                if (messages != null && messages.length() > 0) {
                    val candidates = mutableListOf<Pair<Long, String>>()

                    for (i in 0 until messages.length()) {
                        val id = messages.optJSONObject(i)?.optString("id").orEmpty()
                        if (id.isBlank()) continue

                        val messageUrl = URL(
                            "https://gmail.googleapis.com/gmail/v1/users/me/messages/" +
                                    URLEncoder.encode(id, "UTF-8") + "?format=full"
                        )
                        val message = getJson(messageUrl, accessToken) ?: continue
                        val internalDate = message.optString("internalDate", "0").toLongOrNull() ?: 0L
                        if (internalDate < otpRequestedTime - 10_000L) continue

                        val payload = message.optJSONObject("payload") ?: continue
                        val textParts = mutableListOf<String>()
                        collectTextParts(payload, textParts)
                        if (textParts.isEmpty()) {
                            Log.w(TAG, "Fresh matching email has no readable text parts")
                            continue
                        }

                        val combinedRaw = textParts.joinToString("\n")
                        val otp = extractOtpFromHtmlOrText(combinedRaw)
                        if (otp != null) candidates += internalDate to otp
                    }

                    val newest = candidates.maxByOrNull { it.first }
                    if (newest != null) {
                        Log.i(TAG, "Extracted VTOP OTP: ${newest.second}")
                        return@withContext newest.second
                    }
                    Log.d(TAG, "Found recent matching emails, but none contained a labelled OTP in range $MIN_OTP_LEN..$MAX_OTP_LEN")
                } else {
                    Log.d(TAG, "No recent matching VTOP OTP email found yet")
                }

                if (attempt < 10) delay(2_000L)
            }

            Log.w(TAG, "No fresh labelled VTOP OTP found after 20 seconds")
            null
        } catch (e: Exception) {
            Log.e(TAG, "Gmail OTP extraction failed", e)
            null
        }
    }

    private fun getJson(url: URL, accessToken: String): JSONObject? {
        val connection = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
        }

        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                Log.e(TAG, "Gmail API returned HTTP $code")
                null
            } else {
                JSONObject(response)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun collectTextParts(part: JSONObject, output: MutableList<String>) {
        val mimeType = part.optString("mimeType", "").lowercase()
        val body = part.optJSONObject("body")
        val encoded = body?.optString("data").orEmpty()

        if (encoded.isNotBlank() && (mimeType == "text/plain" || mimeType == "text/html")) {
            try {
                val decoded = Base64.decode(encoded, Base64.URL_SAFE or Base64.NO_WRAP)
                output += String(decoded, Charsets.UTF_8)
            } catch (_: IllegalArgumentException) {
                Log.w(TAG, "Could not decode a Gmail text part")
            }
        }

        val parts = part.optJSONArray("parts") ?: return
        for (i in 0 until parts.length()) {
            parts.optJSONObject(i)?.let { collectTextParts(it, output) }
        }
    }

    private fun extractOtpFromHtmlOrText(rawContent: String): String? {
        val doc = Jsoup.parse(rawContent)

        // Primary path for VTOP's OTP card: monospace span inside the dashed OTP box
        val otpSpanText = doc.selectFirst("div[style*=dashed] span, span[style*=monospace]")
            ?.text()
            ?.trim()
            .orEmpty()
        if (otpSpanText.length in MIN_OTP_LEN..MAX_OTP_LEN && !otpSpanText.any { it.isWhitespace() }) {
            return otpSpanText
        }

        val plainText = doc.text()
        val matcher = CONTEXTUAL_OTP_PATTERN.matcher(plainText)
        if (matcher.find()) {
            val candidate = matcher.group(1)?.trim()
            if (!candidate.isNullOrBlank() && candidate.length in MIN_OTP_LEN..MAX_OTP_LEN) {
                return candidate
            }
        }
        return null
    }
}