package com.vtop.services

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.util.concurrent.TimeUnit

object H2P {

    private val client = OkHttpClient.Builder()
        .connectTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(90, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    private const val SERVER_URL = "https://html-to-png-pqzs.onrender.com"

    suspend fun htmlToPng(
        context: Context,
        html: String,
        fileName: String = "timetable_${System.currentTimeMillis()}.png"
    ): Result<Uri> {
        return try {
            Log.d("TT_EXPORT", "Creating temporary HTML")
            val htmlFile = File(context.cacheDir, "index.html")
            htmlFile.writeText(html)

            Log.d("TT_EXPORT", "Uploading to Gotenberg")
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart(
                    "files",
                    "index.html",
                    htmlFile.asRequestBody("text/html".toMediaType())
                )
                .addFormDataPart("width", "1920")
                .addFormDataPart("height", "1080")
                .addFormDataPart("printBackground", "true")
                .build()

            val request = Request.Builder()
                .url("$SERVER_URL/forms/chromium/screenshot/html")
                .post(body)
                .build()

            val bytes = client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.e("TT_EXPORT", response.body?.string() ?: "No error body")
                    error("Server error ${response.code}")
                }
                response.body?.bytes() ?: error("PNG bytes missing")
            }

            Log.d("TT_EXPORT", "Received PNG bytes (${bytes.size})")

            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
            }

            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Downloads.EXTERNAL_CONTENT_URI
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val uri = resolver.insert(collection, values)
                ?: error("Failed creating MediaStore entry")

            resolver.openOutputStream(uri)?.use { out ->
                out.write(bytes)
            } ?: error("Failed opening MediaStore output stream")

            Log.d("TT_EXPORT", "PNG saved successfully as $fileName")
            Result.success(uri)
        } catch (e: Exception) {
            Log.e("TT_EXPORT", "Gotenberg export failed", e)
            Result.failure(e)
        }
    }
}