package com.vtop.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

object AvatarManager {
    private const val PREFS_NAME = "VTOP_PREFS"
    private const val KEY_USE_CUSTOM = "USE_CUSTOM_AVATAR"
    private const val KEY_VTOP_SHA256 = "VTOP_AVATAR_SHA256"

    private const val FILE_CUSTOM = "custom_avatar.jpg"
    private const val FILE_VTOP = "vtop_avatar.jpg"
    private const val KEY_HIDE_AVATAR = "HIDE_AVATAR"

    fun isAvatarHidden(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_AVATAR, false)

    fun setAvatarHidden(context: Context, hidden: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HIDE_AVATAR, hidden)
            .apply()
        avatarVersion.intValue++
    }

    // Bump this whenever an avatar file changes so TopBar & Profile recompose immediately
    val avatarVersion = mutableIntStateOf(0)

    fun isUsingCustomAvatar(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_USE_CUSTOM, false)

    fun setUsingCustomAvatar(context: Context, useCustom: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_USE_CUSTOM, useCustom)
            .putBoolean(KEY_HIDE_AVATAR, false)
            .apply()
        avatarVersion.intValue++
    }

    fun getActiveAvatarFile(context: Context): File? {
        if (isAvatarHidden(context)) return null
        val custom = File(context.filesDir, FILE_CUSTOM)
        val vtop = File(context.filesDir, FILE_VTOP)
        return when {
            isUsingCustomAvatar(context) && custom.exists() && custom.length() > 0L -> custom
            vtop.exists() && vtop.length() > 0L -> vtop
            else -> null
        }
    }

    fun loadActiveBitmap(context: Context): Bitmap? {
        val file = getActiveAvatarFile(context) ?: return null
        return try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: Exception) {
            null
        }
    }

    fun saveCustomAvatarFromUri(context: Context, uri: Uri): Boolean {
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val maxDim = 512
            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDim * 2 || bounds.outHeight / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            } ?: return false

            val size = minOf(decoded.width, decoded.height)
            val x = (decoded.width - size) / 2
            val y = (decoded.height - size) / 2
            val cropped = Bitmap.createBitmap(decoded, x, y, size, size)
            val scaled = if (size > maxDim) Bitmap.createScaledBitmap(cropped, maxDim, maxDim, true) else cropped

            val target = File(context.filesDir, FILE_CUSTOM)
            FileOutputStream(target).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (cropped != decoded && !cropped.isRecycled) cropped.recycle()
            if (scaled != cropped && scaled != decoded && !scaled.isRecycled) scaled.recycle()
            if (!decoded.isRecycled) decoded.recycle()

            setUsingCustomAvatar(context, true)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun saveVtopAvatarIfChanged(context: Context, bytes: ByteArray): Boolean {
        // Guard against HTML login/error pages returned with 200 OK
        val isJpeg = bytes.size > 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()
        val isPng = bytes.size > 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte()
        if (!isJpeg && !isPng) return false

        val newHash = MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedHash = prefs.getString(KEY_VTOP_SHA256, null)
        if (newHash == savedHash && File(context.filesDir, FILE_VTOP).exists()) {
            return false
        }

        File(context.filesDir, FILE_VTOP).writeBytes(bytes)
        prefs.edit().putString(KEY_VTOP_SHA256, newHash).apply()
        if (!isUsingCustomAvatar(context)) {
            avatarVersion.intValue++
        }
        return true
    }

    fun saveCustomAvatarBitmap(context: Context, bitmap: Bitmap): Boolean {
        return try {
            val scaled = if (bitmap.width > 512 || bitmap.height > 512) {
                Bitmap.createScaledBitmap(bitmap, 512, 512, true)
            } else {
                bitmap
            }
            val target = File(context.filesDir, FILE_CUSTOM)
            FileOutputStream(target).use { out ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            if (scaled != bitmap && !scaled.isRecycled) scaled.recycle()
            setUsingCustomAvatar(context, true)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun clear(context: Context) {
        File(context.filesDir, FILE_CUSTOM).delete()
        File(context.filesDir, FILE_VTOP).delete()
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_USE_CUSTOM)
            .remove(KEY_VTOP_SHA256)
            .remove(KEY_HIDE_AVATAR)
            .apply()
        avatarVersion.intValue++
    }
}