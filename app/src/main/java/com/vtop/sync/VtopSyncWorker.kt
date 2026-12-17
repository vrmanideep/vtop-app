@file:Suppress("SpellCheckingInspection")

package com.vtop.sync

import android.content.Context
import android.os.SystemClock
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vtop.core.SharedVaultBridge
import com.vtop.telemetry.Telemetry
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.model.TelemetryStatus
import com.vtop.utils.NotificationHelper
import com.vtop.utils.UpdateManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class VtopSyncWorker(
    private val context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams) {

    private val tag = "VTOP_WORKER"

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val triggerTag = inputData.getString(SyncManager.KEY_TRIGGER_TAG)
            ?.takeIf { it.isNotBlank() }
            ?: when {
                tags.contains(SyncManager.TAG_MANUAL) -> SyncManager.TAG_MANUAL
                tags.contains(SyncManager.TAG_INIT) -> SyncManager.TAG_INIT
                tags.contains(SyncManager.TAG_OUTING) -> SyncManager.TAG_OUTING
                tags.contains(SyncManager.TAG_EXAM) -> SyncManager.TAG_EXAM
                else -> SyncManager.TAG_BG
            }

        val isBackgroundTag = triggerTag == SyncManager.TAG_BG || triggerTag == SyncManager.TAG_EXAM

        if (isBackgroundTag && !SharedVaultBridge.shouldRunBackgroundTasks(context)) {
            WorkManager.getInstance(context).cancelUniqueWork(SyncManager.PERIODIC_SYNC_WORK_NAME)
            return@withContext Result.success()
        }

        val workerStart = SystemClock.elapsedRealtime()
        Telemetry.log(
            level = TelemetryStatus.INFO,
            tag = tag,
            message = "Worker started ($triggerTag)",
            module = TelemetryModule.WORK,
            metadata = mapOf(
                "worker" to javaClass.simpleName,
                "triggerTag" to triggerTag,
                "runAttemptCount" to runAttemptCount
            )
        )

        val creds = Vault.getCredentials(context)
        val username = creds.getOrNull(0).orEmpty()
        val password = creds.getOrNull(1).orEmpty()
        if (username.isBlank() || password.isBlank()) {
            Telemetry.log(TelemetryStatus.FAILURE, tag, "Credentials missing", TelemetryModule.WORK)
            return@withContext Result.failure()
        }

        val priorityTab = inputData.getString(SyncManager.KEY_PRIORITY_TAB)?.takeIf { it.isNotBlank() }
        val forceNewSession = inputData.getBoolean(SyncManager.KEY_FORCE_NEW_SESSION, false)
        val targetSemId = inputData.getString(SyncManager.KEY_TARGET_SEM_ID)?.takeIf { it.isNotBlank() }
        val skipLogin = inputData.getBoolean(SyncManager.KEY_SKIP_LOGIN, false)
        val isExamSync = inputData.getBoolean(SyncManager.KEY_IS_EXAM_SYNC, false) || triggerTag == SyncManager.TAG_EXAM

        val success = SyncManager.executeSync(
            context = context,
            triggerTag = triggerTag,
            priorityTab = priorityTab,
            forceNewSession = forceNewSession,
            targetSemId = targetSemId,
            skipLogin = skipLogin,
            isExamSync = isExamSync
        )

        if (isBackgroundTag && success) {
            try {
                val prefs = context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
                val lastUpdateCheck = prefs.getLong("LAST_BG_UPDATE_CHECK_MS", 0L)
                val updateCheckTtlMs = 24L * 60 * 60 * 1000
                if (System.currentTimeMillis() - lastUpdateCheck >= updateCheckTtlMs) {
                    val updateInfo = UpdateManager.checkForUpdates()
                    prefs.edit().putLong("LAST_BG_UPDATE_CHECK_MS", System.currentTimeMillis()).apply()
                    if (updateInfo.isUpdateAvailable) {
                        NotificationHelper.showUpdateAvailableNotification(context, updateInfo)
                    }
                }
            } catch (e: Exception) {
                Log.e(tag, "Background Update Check Failed", e)
            }
        }

        val duration = SystemClock.elapsedRealtime() - workerStart
        return@withContext if (success) {
            Telemetry.log(
                TelemetryStatus.SUCCESS,
                tag,
                "Worker completed ($triggerTag)",
                TelemetryModule.WORK,
                mapOf("worker" to javaClass.simpleName, "triggerTag" to triggerTag, "durationMs" to duration)
            )
            Result.success()
        } else {
            Telemetry.log(
                TelemetryStatus.WARNING,
                tag,
                "Worker finished without sync ($triggerTag)",
                TelemetryModule.WORK,
                mapOf("worker" to javaClass.simpleName, "triggerTag" to triggerTag, "durationMs" to duration)
            )
            if (isBackgroundTag && runAttemptCount < 1) Result.retry() else Result.failure()
        }
    }
}