package com.vtop.utils

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.vtop.ui.MainActivity

object AppShortcuts {
    const val ACTION_TIMETABLE = "com.vtop.action.TIMETABLE"
    const val ACTION_SIMULATOR = "com.vtop.SHORTCUT_SIMULATOR"
    const val ACTION_OUTINGS = "com.vtop.SHORTCUT_OUTINGS"
    const val ACTION_OUTPASS = "com.vtop.SHORTCUT_OUTPASS"

    fun setupDynamicShortcuts(context: Context) {
        // 1. Latest Approved Outpass Shortcut
        val outpassIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OUTPASS
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val outpassShortcut = ShortcutInfoCompat.Builder(context, "id_outpass")
            .setShortLabel("Outpass")
            .setLongLabel("Open Approved Outpass")
            .setIcon(IconCompat.createWithResource(context, android.R.drawable.ic_menu_agenda))
            .setIntent(outpassIntent)
            .build()

        // 2. Bunk Simulator Shortcut
        val simulatorIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_SIMULATOR
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val simulatorShortcut = ShortcutInfoCompat.Builder(context, "id_simulator")
            .setShortLabel("Simulator")
            .setLongLabel("Open Bunk Simulator")
            .setIcon(IconCompat.createWithResource(context, android.R.drawable.ic_menu_compass))
            .setIntent(simulatorIntent)
            .build()

        // 3. Outings Shortcut
        val outingsIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_OUTINGS
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val outingsShortcut = ShortcutInfoCompat.Builder(context, "id_outings")
            .setShortLabel("Outings")
            .setLongLabel("Apply or View Outings")
            .setIcon(IconCompat.createWithResource(context, android.R.drawable.ic_menu_send))
            .setIntent(outingsIntent)
            .build()

        ShortcutManagerCompat.setDynamicShortcuts(
            context,
            listOf(outpassShortcut, simulatorShortcut, outingsShortcut)
        )
    }
}