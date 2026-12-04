package com.vtop.core

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import com.vtop.BuildConfig

object SharedVaultBridge {
    const val AUTHORITY = "com.vtop.vault.provider"
    val PROVIDER_URI: Uri = Uri.parse("content://$AUTHORITY")
    private const val PUBLIC_PACKAGE = "com.vtop"

    @JvmStatic
    fun isPublicAppInstalled(context: Context): Boolean {
        return try {
            val pm = context.packageManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(PUBLIC_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(PUBLIC_PACKAGE, 0)
            }
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** True when com.vtop.priv is running alongside com.vtop and should read/write com.vtop's database. */
    @JvmStatic
    fun useRemoteVault(context: Context): Boolean {
        return BuildConfig.IS_PRIVILEGED && isPublicAppInstalled(context)
    }

    /** True for the single app instance allowed to run background workers, alarms, and notifications. */
    @JvmStatic
    fun shouldRunBackgroundTasks(context: Context): Boolean {
        if (!BuildConfig.IS_PRIVILEGED) return true
        return !isPublicAppInstalled(context)
    }

    @JvmStatic
    fun call(context: Context, method: String, arg: String? = null, extras: Bundle? = null): Bundle? {
        return try {
            context.contentResolver.call(PROVIDER_URI, method, arg, extras)
        } catch (_: Exception) {
            null
        }
    }

    @JvmStatic
    fun getString(context: Context, prefsName: String, key: String, defValue: String?): String? {
        if (!useRemoteVault(context)) {
            return context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getString(key, defValue)
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putString("def", defValue)
        }
        val res = call(context, "GET_STRING", null, args)
        return if (res != null && res.containsKey("value")) res.getString("value") else defValue
    }

    @JvmStatic
    fun putString(context: Context, prefsName: String, key: String, value: String?) {
        if (!useRemoteVault(context)) {
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putString(key, value).apply()
            return
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putString("value", value)
        }
        call(context, "PUT_STRING", null, args)
    }

    @JvmStatic
    fun getBoolean(context: Context, prefsName: String, key: String, defValue: Boolean): Boolean {
        if (!useRemoteVault(context)) {
            return context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getBoolean(key, defValue)
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putBoolean("def", defValue)
        }
        val res = call(context, "GET_BOOLEAN", null, args)
        return res?.getBoolean("value", defValue) ?: defValue
    }

    @JvmStatic
    fun putBoolean(context: Context, prefsName: String, key: String, value: Boolean) {
        if (!useRemoteVault(context)) {
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putBoolean(key, value).apply()
            return
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putBoolean("value", value)
        }
        call(context, "PUT_BOOLEAN", null, args)
    }

    @JvmStatic
    fun getInt(context: Context, prefsName: String, key: String, defValue: Int): Int {
        if (!useRemoteVault(context)) {
            return context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getInt(key, defValue)
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putInt("def", defValue)
        }
        val res = call(context, "GET_INT", null, args)
        return res?.getInt("value", defValue) ?: defValue
    }

    @JvmStatic
    fun putInt(context: Context, prefsName: String, key: String, value: Int) {
        if (!useRemoteVault(context)) {
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putInt(key, value).apply()
            return
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putInt("value", value)
        }
        call(context, "PUT_INT", null, args)
    }

    @JvmStatic
    fun getLong(context: Context, prefsName: String, key: String, defValue: Long): Long {
        if (!useRemoteVault(context)) {
            return context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getLong(key, defValue)
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putLong("def", defValue)
        }
        val res = call(context, "GET_LONG", null, args)
        return res?.getLong("value", defValue) ?: defValue
    }

    @JvmStatic
    fun putLong(context: Context, prefsName: String, key: String, value: Long) {
        if (!useRemoteVault(context)) {
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putLong(key, value).apply()
            return
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putLong("value", value)
        }
        call(context, "PUT_LONG", null, args)
    }

    @JvmStatic
    fun getStringSet(context: Context, prefsName: String, key: String): Set<String> {
        if (!useRemoteVault(context)) {
            return context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                .getStringSet(key, emptySet())?.toSet() ?: emptySet()
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
        }
        val res = call(context, "GET_STRING_SET", null, args)
        return res?.getStringArrayList("value")?.toSet() ?: emptySet()
    }

    @JvmStatic
    fun putStringSet(context: Context, prefsName: String, key: String, value: Set<String>) {
        if (!useRemoteVault(context)) {
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
                .edit().putStringSet(key, value).apply()
            return
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
            putStringArrayList("value", ArrayList(value))
        }
        call(context, "PUT_STRING_SET", null, args)
    }

    @JvmStatic
    fun getAllStrings(context: Context, prefsName: String): Map<String, String> {
        if (!useRemoteVault(context)) {
            val out = mutableMapOf<String, String>()
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).all.forEach { (k, v) ->
                if (v is String) out[k] = v
            }
            return out
        }
        val args = Bundle().apply { putString("prefs", prefsName) }
        val res = call(context, "GET_ALL_STRINGS", null, args)?.getBundle("map") ?: return emptyMap()
        val out = mutableMapOf<String, String>()
        for (k in res.keySet()) {
            res.getString(k)?.let { out[k] = it }
        }
        return out
    }

    @JvmStatic
    fun removeKey(context: Context, prefsName: String, key: String) {
        if (!useRemoteVault(context)) {
            context.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().remove(key).apply()
            return
        }
        val args = Bundle().apply {
            putString("prefs", prefsName)
            putString("key", key)
        }
        call(context, "REMOVE_KEY", null, args)
    }
}