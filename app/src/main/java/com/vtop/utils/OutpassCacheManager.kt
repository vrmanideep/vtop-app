package com.vtop.utils

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.vtop.models.OutingModel
import com.vtop.network.VtopClient
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

object OutpassCacheManager {
    private const val DIR_NAME = "outpasses"

    private fun getOutpassDir(context: Context): File {
        return File(context.filesDir, DIR_NAME).apply {
            if (!exists()) mkdirs()
        }
    }

    fun getCachedPass(context: Context, id: String): File? {
        if (id.isBlank()) return null
        val file = File(getOutpassDir(context), "$id.pdf")
        if (file.exists() && file.length() > 10) return file
        if (com.vtop.core.SharedVaultBridge.useRemoteVault(context)) {
            try {
                val remoteUri = android.net.Uri.parse("content://${com.vtop.core.SharedVaultBridge.AUTHORITY}/outpasses/$id.pdf")
                context.contentResolver.openInputStream(remoteUri)?.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                if (file.exists() && file.length() > 10) return file
                file.delete()
            } catch (_: Exception) { }
        }
        return null
    }

    fun isPassCached(context: Context, id: String): Boolean {
        return getCachedPass(context, id) != null
    }

    fun isStrictlyApproved(status: String): Boolean {
        val statusUpper = status.uppercase(Locale.getDefault())
        return (statusUpper.contains("ISSUED") ||
                statusUpper.contains("AVAILED") ||
                statusUpper.contains("APPROVE") ||
                statusUpper.contains("ACCEPT")) &&
                !statusUpper.contains("WAITING") &&
                !statusUpper.contains("PENDING") &&
                !statusUpper.contains("FORWARD")
    }

    fun isUpcomingOrToday(outing: OutingModel): Boolean {
        val rawDate = if (outing.type.equals("WEEKEND", ignoreCase = true) || outing.toDate.isBlank()) {
            outing.fromDate
        } else {
            outing.toDate
        }
        val cleanDate = rawDate.trim().substringBefore(" ")
        if (cleanDate.isBlank()) return false

        return try {
            val sdf = if (cleanDate.contains("-") && cleanDate.split("-")[0].length == 4) {
                SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
            } else {
                SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH)
            }
            val parsed = sdf.parse(cleanDate) ?: return false
            val todayMidnight = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.time
            !parsed.before(todayMidnight)
        } catch (_: Exception) {
            false
        }
    }

    fun downloadAndSaveIfEligible(
        context: Context,
        client: VtopClient,
        regNo: String,
        outing: OutingModel
    ): File? {
        // Strict guardrail: never query the VTOP endpoint unless warden approval is confirmed
        if (!outing.canDownload || !isStrictlyApproved(outing.status)) return null

        getCachedPass(context, outing.id)?.let { return it }

        val targetFile = File(getOutpassDir(context), "${outing.id}.pdf")
        val isWeekend = outing.type.equals("WEEKEND", ignoreCase = true)
        val ok = client.downloadAndCacheOutpass(outing.id, isWeekend, regNo, targetFile)
        return if (ok && targetFile.exists() && targetFile.length() > 10) {
            targetFile
        } else {
            if (targetFile.exists()) targetFile.delete()
            null
        }
    }

    fun autoCacheUpcomingApproved(
        context: Context,
        client: VtopClient,
        regNo: String,
        outings: List<OutingModel>
    ) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val validIds = outings.filter { isUpcomingOrToday(it) }.map { it.id }.toSet()

        // Prune expired passes so old PDFs don't accumulate
        getOutpassDir(context).listFiles()?.forEach { file ->
            val id = file.nameWithoutExtension
            if (id !in validIds) {
                file.delete()
            }
        }

        // Pre-fetch only upcoming warden-approved passes not yet on disk
        outings.forEach { outing ->
            if (isUpcomingOrToday(outing) && outing.canDownload && isStrictlyApproved(outing.status)) {
                if (!isPassCached(context, outing.id)) {
                    downloadAndSaveIfEligible(context, client, regNo, outing)
                }
            }
        }
    }

    fun getFileProviderUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
    }

    fun notifyStatusChanges(
        context: Context,
        oldOutings: List<OutingModel>,
        newOutings: List<OutingModel>
    ) {
        if (oldOutings.isEmpty() || newOutings.isEmpty()) return

        newOutings.forEach { newOut ->
            val oldOut = oldOutings.find { it.id == newOut.id } ?: return@forEach
            if (oldOut.status == newOut.status || !isUpcomingOrToday(newOut)) return@forEach

            val s = newOut.status.uppercase(Locale.getDefault())
            val oldS = oldOut.status.uppercase(Locale.getDefault())
            val notifId = 501 + kotlin.math.abs(newOut.id.hashCode() % 1000)

            if (isStrictlyApproved(newOut.status) && !isStrictlyApproved(oldOut.status)) {
                val cachedFile = getCachedPass(context, newOut.id)
                NotificationHelper.showOutingApprovedNotification(
                    context = context,
                    outingId = newOut.id,
                    place = newOut.place,
                    cachedPdf = cachedFile,
                    notificationId = notifId
                )
            } else if (s.contains("FORWARD") && !oldS.contains("FORWARD")) {
                NotificationHelper.showNotification(
                    context,
                    "Outing Update",
                    "Your mentor has approved your request.",
                    notifId
                )
            } else if ((s.contains("REJECT") || s.contains("DECLINE")) && !oldS.contains("REJECT") && !oldS.contains("DECLINE")) {
                NotificationHelper.showNotification(
                    context,
                    "Outing Rejected",
                    "Your outing request was rejected.",
                    notifId
                )
            }
        }
    }
}