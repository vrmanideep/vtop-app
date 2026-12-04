package com.vtop.core

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import com.vtop.BuildConfig
import com.vtop.utils.Vault
import java.io.File
import java.io.FileNotFoundException

class VaultContentProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        if (BuildConfig.IS_PRIVILEGED) {
            ctx.packageManager.setComponentEnabledSetting(
                ComponentName(ctx, VaultContentProvider::class.java),
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            return false
        }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        if (BuildConfig.IS_PRIVILEGED) return null

        val result = Bundle()
        when (method) {
            "GET_STRING" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val def = extras.getString("def")
                result.putString("value", ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getString(key, def))
            }
            "PUT_STRING" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val value = extras.getString("value")
                ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putString(key, value).apply()
            }
            "GET_BOOLEAN" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val def = extras.getBoolean("def", false)
                result.putBoolean("value", ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getBoolean(key, def))
            }
            "PUT_BOOLEAN" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val value = extras.getBoolean("value", false)
                ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putBoolean(key, value).apply()
            }
            "GET_INT" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val def = extras.getInt("def", 0)
                result.putInt("value", ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getInt(key, def))
            }
            "PUT_INT" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val value = extras.getInt("value", 0)
                ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putInt(key, value).apply()
            }
            "GET_LONG" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val def = extras.getLong("def", 0L)
                result.putLong("value", ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getLong(key, def))
            }
            "PUT_LONG" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val value = extras.getLong("value", 0L)
                ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putLong(key, value).apply()
            }
            "GET_STRING_SET" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val set = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).getStringSet(key, emptySet())
                result.putStringArrayList("value", ArrayList(set ?: emptySet()))
            }
            "PUT_STRING_SET" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                val list = extras.getStringArrayList("value") ?: arrayListOf()
                ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().putStringSet(key, list.toSet()).apply()
            }
            "GET_ALL_STRINGS" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val all = ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).all
                val out = Bundle()
                all.forEach { (k, v) -> if (v is String) out.putString(k, v) }
                result.putBundle("map", out)
            }
            "REMOVE_KEY" -> {
                val prefsName = extras?.getString("prefs") ?: return null
                val key = extras.getString("key") ?: return null
                ctx.getSharedPreferences(prefsName, Context.MODE_PRIVATE).edit().remove(key).apply()
            }
            "GET_CREDENTIALS" -> {
                val creds = Vault.getCredentials(ctx)
                result.putString("regNo", creds[0])
                result.putString("password", creds[1])
            }
            "SAVE_CREDENTIALS" -> {
                val regNo = extras?.getString("regNo") ?: ""
                val password = extras?.getString("password") ?: ""
                Vault.saveCredentials(ctx, regNo, password)
            }
            "READ_FACULTY_JSON" -> {
                val f = File(ctx.filesDir, "faculty.json")
                result.putString("json", if (f.exists()) f.readText(Charsets.UTF_8) else "")
                result.putBoolean("exists", f.exists())
            }
            "WRITE_FACULTY_JSON" -> {
                val json = extras?.getString("json") ?: "[]"
                File(ctx.filesDir, "faculty.json").writeText(json, Charsets.UTF_8)
            }
            "CLEAR_FACULTY_JSON" -> {
                File(ctx.filesDir, "faculty.json").delete()
            }
            "CLEAR_ALL" -> {
                Vault.clearAll(ctx)
            }
        }
        return result
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: throw FileNotFoundException("No context")
        if (BuildConfig.IS_PRIVILEGED) throw FileNotFoundException("Not host")
        val segments = uri.pathSegments
        if (segments.size == 2 && segments[0] == "outpasses") {
            val safeName = File(segments[1]).name
            val file = File(File(ctx.filesDir, "outpasses"), safeName)
            if (file.exists()) {
                return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            }
        }
        throw FileNotFoundException("File not found: $uri")
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, sa: Array<out String>?, so: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}