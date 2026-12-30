package com.vtop.core

import androidx.compose.runtime.mutableStateOf
import com.vtop.network.*
import com.vtop.utils.UpdateInfo
import kotlinx.coroutines.CompletableDeferred

object AppState {
    var isAppInForeground = false
    var pendingOtpDeferred: CompletableDeferred<String?>? = null
    var currentOtpResolver = mutableStateOf<VtopClient.OtpResolver?>(null)
    var currentTurnstileRequest = mutableStateOf<TurnstileSolver.TurnstileRequest?>(null)
    var appError = mutableStateOf<String?>(null)
    var syncStatus = mutableStateOf("IDLE")

    var availableUpdate = mutableStateOf<UpdateInfo?>(null)
    var autoStartUpdateDownload = mutableStateOf(false)
    var lastPromptedUpdateVersion: String? = null

    fun showError(message: String) { appError.value = message }
}