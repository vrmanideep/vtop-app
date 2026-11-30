package com.vtop.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vtop.utils.NotificationHelper

class UpdateActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_DISMISS_UPDATE) {
            NotificationHelper.dismissNotification(context, NotificationHelper.UPDATE_NOTIF_ID)
        }
    }

    companion object {
        const val ACTION_DISMISS_UPDATE = "com.vtop.ACTION_DISMISS_UPDATE"
    }
}