package com.vtop.utils

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.FileProvider
import com.vtop.receivers.OtpReceiver
import com.vtop.receivers.UpdateActionReceiver
import com.vtop.ui.MainActivity
import com.vtop.telemetry.Telemetry
import com.vtop.telemetry.model.TelemetryModule
import com.vtop.telemetry.model.TelemetryStatus
import java.io.File

object NotificationHelper {
    // --- ORIGINAL CHANNELS & IDs ---
    private const val CHANNEL_ID = "vtop_alerts_channel"
    private const val CHANNEL_NAME = "VTOP Academic Alerts"
    const val OTP_NOTIFICATION_ID = 888
    private const val CHANNEL_DOWNLOADS = "DOWNLOADS_CHANNEL"
    private const val CHANNEL_EXAMS = "EXAMS_CHANNEL"
    private const val CHANNEL_UPDATES = "UPDATES_CHANNEL"
    const val EXAM_NOTIF_ID = 1001
    const val UPDATE_NOTIF_ID = 1002
    const val TURNSTILE_NOTIF_ID = 1003

    private fun telemetry(
        event: String,
        title: String,
        id: Int
    ) {
        Telemetry.log(
            level = TelemetryStatus.INFO,
            tag = "NOTIFICATION",
            message = event,
            module = TelemetryModule.NOTIFICATION,
            metadata = mapOf(
                "title" to title,
                "notificationId" to id
            )
        )
    }

    // 1. Create All Channels (Required for Android 8.0+)
    fun createNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Original Alerts Channel
            val alertChannel = NotificationChannel(CHANNEL_ID, CHANNEL_NAME, NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Alerts for class cancellations, attendance risks, and OTPs"
            }

            // New Downloads Channel
            val downloadChannel = NotificationChannel(CHANNEL_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Notifications for downloaded files and outpasses"
            }

            // New Exams Channel
            val examChannel = NotificationChannel(CHANNEL_EXAMS, "Exam Alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Sticky notifications for exam seating"
            }

            // New App Updates Channel
            val updateChannel = NotificationChannel(CHANNEL_UPDATES, "App Updates", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Notifications when a new version of VTOP is available"
            }

            manager.createNotificationChannel(alertChannel)
            manager.createNotificationChannel(downloadChannel)
            manager.createNotificationChannel(examChannel)
            manager.createNotificationChannel(updateChannel)
        }
    }

    // 2. Fire a Standard Notification
    fun showNotification(context: Context, title: String, message: String, notificationId: Int = 1) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingIntent = PendingIntent.getActivity(
            context, 0, intent, PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        telemetry(
            "STANDARD_POSTED",
            title,
            notificationId
        )
        notificationManager.notify(notificationId, builder.build())
    }

    // 3. Fire the Interactive OTP Notification
    fun showOtpNotification(context: Context) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val remoteInput = RemoteInput.Builder("KEY_OTP_REPLY")
            .setLabel("Enter VTOP OTP")
            .build()

        val replyIntent = Intent(context, OtpReceiver::class.java)

        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            replyIntent,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_UPDATE_CURRENT
        )

        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Enter OTP",
            replyPendingIntent
        ).addRemoteInput(remoteInput).build()

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("VTOP Sync Paused")
            .setContentText("VTOP requires an OTP to continue syncing your data.")
            .setColor(0xFF4ADE80.toInt())
            .addAction(replyAction)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVibrate(longArrayOf(0, 250, 250, 250))
            .setAutoCancel(false)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        telemetry(
            "OTP_POSTED",
            "OTP",
            OTP_NOTIFICATION_ID
        )
        manager.notify(OTP_NOTIFICATION_ID, notification)
    }

    // 4. Safely dismiss a specific notification
    fun dismissNotification(context: Context, id: Int) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        Telemetry.log(
            level = TelemetryStatus.INFO,
            tag = "NOTIFICATION",
            message = "Notification dismissed",
            module = TelemetryModule.NOTIFICATION,
            metadata = mapOf(
                "notificationId" to id
            )
        )
        manager.cancel(id)
    }

    // 5. Fire Download Notification (Click to open file securely)
    fun showDownloadNotification(context: Context, file: File, title: String, description: String) {
        val uri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, context.contentResolver.getType(uri) ?: "application/pdf")
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            file.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(description)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(file.name.hashCode(), notification)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // 6. Fire Download Notification From Uri with proper MIME type support
    fun showDownloadNotificationFromUri(
        context: Context,
        uri: Uri,
        fileName: String,
        mimeType: String,
        title: String,
        description: String
    ) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            uri.hashCode(),
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(description)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            telemetry(
                "DOWNLOAD_POSTED",
                title,
                fileName.hashCode()
            )
            NotificationManagerCompat.from(context).notify(fileName.hashCode(), notification)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // 7. Fire Exam Seat Notification (Sticky until +30 mins)
    fun showExamSeatNotification(context: Context, title: String, message: String, examStartTimeMillis: Long) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val clearTimeMillis = examStartTimeMillis + (30 * 60 * 1000) // +30 mins
        val timeUntilClear = clearTimeMillis - System.currentTimeMillis()

        val builder = NotificationCompat.Builder(context, CHANNEL_EXAMS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)

        if (timeUntilClear > 0) {
            builder.setOngoing(true)
            builder.setTimeoutAfter(timeUntilClear)
        } else {
            builder.setOngoing(false)
        }

        try {
            telemetry(
                "EXAM_POSTED",
                title,
                EXAM_NOTIF_ID
            )
            NotificationManagerCompat.from(context).notify(EXAM_NOTIF_ID, builder.build())
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // 8. Fire Download Progress Notification
    fun showDownloadProgressNotification(
        context: Context,
        notificationId: Int,
        fileName: String,
        progress: Int,
        progressText: String = ""
    ) {
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOADS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading...")
            .setContentText(fileName)
            .setSubText(progressText.ifEmpty { null })
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)

        if (progress < 0) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, progress, false)
        }

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // 9. Fire Invalid Credentials Notification with Hyperlink
    fun showInvalidCredentialsNotification(context: Context) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val vtopIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://vtop.vitap.ac.in/vtop/"))
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            vtopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("VTOP Sync Failed")
            .setContentText("Your password has changed or is invalid.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Your VTOP password has changed or is invalid. Please update it in the app."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_menu_view, "Open VTOP", pendingIntent)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        telemetry("CREDENTIALS_FAILED_POSTED", "VTOP Sync Failed", 999)
        notificationManager.notify(999, builder.build())
    }

    // 10. Fire Account Locked Notification with Hyperlink
    fun showAccountLockedNotification(context: Context) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val vtopIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://vtop.vitap.ac.in/vtop/"))
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            vtopIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("VTOP Account Locked")
            .setContentText("Maximum login attempts reached.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("Maximum failed login attempts reached. Please open VTOP to unlock or reset your password."))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addAction(android.R.drawable.ic_menu_view, "Open VTOP", pendingIntent)

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        telemetry("ACCOUNT_LOCKED_POSTED", "VTOP Account Locked", 998)
        notificationManager.notify(998, builder.build())
    }

    // 11. Fire Automated Update Available Notification with Actions
    fun showUpdateAvailableNotification(context: Context, info: UpdateInfo) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("SHOW_UPDATE", true)
            putExtra("AUTO_DOWNLOAD_UPDATE", false)
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            2001,
            openIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val downloadIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("SHOW_UPDATE", true)
            putExtra("AUTO_DOWNLOAD_UPDATE", true)
        }
        val downloadPendingIntent = PendingIntent.getActivity(
            context,
            2002,
            downloadIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val releaseNotesIntent = Intent(Intent.ACTION_VIEW, Uri.parse(info.releaseUrl))
        val releaseNotesPendingIntent = PendingIntent.getActivity(
            context,
            2003,
            releaseNotesIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val laterIntent = Intent(context, UpdateActionReceiver::class.java).apply {
            action = UpdateActionReceiver.ACTION_DISMISS_UPDATE
        }
        val laterPendingIntent = PendingIntent.getBroadcast(
            context,
            2004,
            laterIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("VTOP v${info.latestVersion} Available")
            .setContentText("A new update is ready to download.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    info.releaseTitle.ifBlank { "Version ${info.latestVersion} is ready to install." }
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPendingIntent)
            .setAutoCancel(true)
            .addAction(android.R.drawable.stat_sys_download, "Download", downloadPendingIntent)
            .addAction(android.R.drawable.ic_menu_view, "Changelog", releaseNotesPendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Later", laterPendingIntent)
            .build()

        try {
            telemetry("UPDATE_POSTED", "VTOP v${info.latestVersion} Available", UPDATE_NOTIF_ID)
            NotificationManagerCompat.from(context).notify(UPDATE_NOTIF_ID, notification)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // 12. Fire Outing Approved Notification with Quick View & Share Actions
    fun showOutingApprovedNotification(
        context: Context,
        outingId: String,
        place: String,
        cachedPdf: File?,
        notificationId: Int
    ) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val openOutingsIntent = Intent(context, MainActivity::class.java).apply {
            action = "com.vtop.SHORTCUT_OUTINGS"
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openOutingsIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val message = if (cachedPdf != null) {
            "Your warden approved your outing to $place. Outpass cached offline."
        } else {
            "Your warden has approved your request to $place."
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Outing Approved!")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(contentPendingIntent)
            .setAutoCancel(true)

        if (cachedPdf != null && cachedPdf.exists()) {
            try {
                val uri = OutpassCacheManager.getFileProviderUri(context, cachedPdf)

                val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/pdf")
                    flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
                }
                val viewPendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId + 10000,
                    viewIntent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )

                val shareRawIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val shareChooser = Intent.createChooser(shareRawIntent, "Share Outpass").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val sharePendingIntent = PendingIntent.getActivity(
                    context,
                    notificationId + 20000,
                    shareChooser,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )

                builder.addAction(android.R.drawable.ic_menu_view, "View Pass", viewPendingIntent)
                builder.addAction(android.R.drawable.ic_menu_share, "Share", sharePendingIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }

        try {
            telemetry("OUTING_APPROVED_POSTED", "Outing Approved! ($outingId)", notificationId)
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }

    // 13. Fire Turnstile Verification Notification (Tap to open & sync in foreground)
    fun showTurnstileNotification(context: Context) {
        if (!com.vtop.core.SharedVaultBridge.shouldRunBackgroundTasks(context)) return
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("TRIGGER_INITIAL_SYNC", true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            TURNSTILE_NOTIF_ID,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("VTOP Verification Needed")
            .setContentText("Tap to open VTOP and complete a quick check to resume syncing.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        try {
            telemetry("TURNSTILE_POSTED", "VTOP Verification Needed", TURNSTILE_NOTIF_ID)
            NotificationManagerCompat.from(context).notify(TURNSTILE_NOTIF_ID, notification)
        } catch (e: SecurityException) {
            e.printStackTrace()
        }
    }
}
