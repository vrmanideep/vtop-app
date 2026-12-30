package com.vtop.core

import com.vtop.network.VtopClient
import android.content.Context
import android.util.Log
import com.vtop.utils.Vault
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SessionType {
    SYNC,
    PORTAL
}

object SessionManager {

    private val _state = MutableStateFlow<SessionState>(SessionState.LoggedOut)
    val state: StateFlow<SessionState> = _state.asStateFlow()
    private const val TAG = "SESSION"

    private var syncClient: VtopClient? = null
    private var portalClient: VtopClient? = null

    fun getSyncClient(): VtopClient? = syncClient

    fun getSyncClient(context: Context): VtopClient? {
        syncClient?.let { return it }

        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
        val hasSavedCsrf = !prefs.getString("CSRF_TOKEN_SYNC", "").isNullOrBlank()
        val hasSavedCookies = appContext
            .getSharedPreferences("VTOP_COOKIES_SYNC", Context.MODE_PRIVATE)
            .all
            .isNotEmpty()
        if (!hasSavedCsrf && !hasSavedCookies) return null

        val creds = Vault.getCredentials(appContext)
        val username = creds[0]?.trim().orEmpty()
        if (username.isEmpty()) return null

        val (restored, _) = createClient(appContext, SessionType.SYNC)
        val regNo = Vault.getRegNo(appContext).takeIf { it.isNotBlank() && it != "-" }
        if (regNo != null) {
            restored.setAuthorizedId(regNo)
        }
        syncClient = restored
        _state.value = SessionState.LoggedIn
        Log.i(TAG, "Restored Sync Session from persisted state")
        return restored
    }

    fun setSyncClient(client: VtopClient?) {
        syncClient = client
        if (client == null) {
            Log.i(TAG, "Invalidated Sync Session")
            _state.value = SessionState.LoggedOut
        } else {
            Log.i(TAG, "Created Sync Session")
            _state.value = SessionState.LoggedIn
        }
    }

    fun invalidateSync() {
        setSyncClient(null)
    }

    fun getPortalClient(): VtopClient? = portalClient

    fun setPortalClient(client: VtopClient?) {
        portalClient = client
        if (client == null) {
            Log.i(TAG, "Invalidated Portal Session")
        } else {
            Log.i(TAG, "Created Portal Session")
        }
    }

    fun invalidatePortal() {
        setPortalClient(null)
    }

    fun updateState(state: SessionState) {
        _state.value = state
    }

    fun isLoggedIn(): Boolean = syncClient != null

    fun isLoggedIn(context: Context): Boolean = getSyncClient(context) != null

    fun invalidate() {
        Log.w(TAG, "Session invalidated.")
        invalidateSync()
        invalidatePortal()
    }

    fun logout() {
        Log.i(TAG, "Logging out.")
        invalidateSync()
        invalidatePortal()
    }

    suspend fun login(
        context: Context,
        forceNewSession: Boolean = false,
        loginBlock: suspend (VtopClient) -> Boolean
    ): Session {

        val (client, credentials) = createClient(context)

        val username = credentials.first ?: ""
        val password = credentials.second ?: ""

        Log.i(TAG, "Beginning login flow.")

        if (forceNewSession) {
            Log.i(TAG, "Force refresh requested. Reinitializing session.")
            client.reinitializeSession(context)
        }

        updateState(SessionState.LoggingIn)

        val success = loginBlock(client)

        if (!success) {
            updateState(SessionState.Failed("Authentication failed"))
            throw IllegalStateException("Login failed.")
        }

        updateState(SessionState.LoggedIn)

        Log.i(TAG, "Login successful.")

        return Session(
            client = client,
            username = username,
            authorizedId = "",
            semesterId = ""
        )
    }

    fun extractAuthorizedIdFromContent(html: String?): String? {
        if (html.isNullOrBlank()) return null

        val regNoPattern = Regex("""\b\d{2}[a-zA-Z]{3}\d{4}\b""")
        val match = regNoPattern.find(html)
        if (match != null) return match.value.uppercase()

        val jsPattern = Regex("""(?:let|var)\s+id\s*=\s*['"]([^'"]+)['"]""")
        val jsMatch = jsPattern.find(html)
        if (jsMatch != null) return jsMatch.groupValues[1].uppercase()

        return null
    }

    fun createClient(
        context: Context
    ): Pair<VtopClient, Pair<String?, String?>> {
        return createClient(context, SessionType.SYNC)
    }

    fun createClient(
        context: Context,
        type: SessionType
    ): Pair<VtopClient, Pair<String?, String?>> {

        Log.d(TAG, "Loading credentials from Vault...")

        val creds = Vault.getCredentials(context)

        val username = creds[0]
        val password = creds[1]

        Log.d(TAG, "Creating VtopClient for user: $username with namespace: ${type.name}")

        val client = VtopClient(
            context,
            username,
            password,
            type.name
        )

        Log.d(TAG, "Client created successfully.")

        return client to (username to password)
    }

    suspend fun ensureSyncClient(
        context: Context,
        forceLogin: Boolean = false,
        listener: VtopClient.LoginListener? = null
    ): Result<VtopClient> {
        val appContext = context.applicationContext

        if (!forceLogin) {
            getSyncClient(appContext)?.let { return Result.success(it) }
        }

        val creds = Vault.getCredentials(appContext)
        val username = creds[0]?.trim().orEmpty()
        val password = creds[1]?.trim().orEmpty()
        if (username.isEmpty() || password.isEmpty()) {
            return Result.failure(IllegalStateException("Missing saved credentials. Please log in first."))
        }

        return runCatching {
            val (client, _) = createClient(appContext, SessionType.SYNC)
            if (forceLogin) {
                client.reinitializeSession(appContext)
            }
            val ok = client.autoLogin(appContext, listener)
            if (!ok) {
                throw IllegalStateException("Sync failed. Please try again.")
            }
            val regNo = Vault.getRegNo(appContext).takeIf { it.isNotBlank() && it != "-" }
            if (regNo != null) {
                client.setAuthorizedId(regNo)
            }
            setSyncClient(client)
            client
        }
    }

    suspend fun <T> withSyncClientRetry(
        context: Context,
        isSessionInvalid: (T?) -> Boolean = { it == null },
        block: suspend (VtopClient) -> T
    ): Result<T> {
        val firstClient = ensureSyncClient(context, forceLogin = false)
            .getOrElse { return Result.failure(it) }

        val firstResult = block(firstClient)
        if (!isSessionInvalid(firstResult)) {
            return Result.success(firstResult)
        }

        val refreshedClient = ensureSyncClient(context, forceLogin = true)
            .getOrElse { return Result.failure(it) }

        return Result.success(block(refreshedClient))
    }
}