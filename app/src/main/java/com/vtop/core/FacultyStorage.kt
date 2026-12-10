package com.vtop.core

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.vtop.models.FacultyEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object FacultyStorage {

    private const val FILE_NAME = "faculty.json"
    private val gson = Gson()
    @Volatile private var memoryCache: List<FacultyEntity>? = null

    private fun facultyFile(context: Context): File {
        return File(context.filesDir, FILE_NAME)
    }

    suspend fun loadFaculty(context: Context): List<FacultyEntity> = withContext(Dispatchers.IO) {
        memoryCache?.let { if (it.isNotEmpty()) return@withContext it }
        try {
            val json = if (SharedVaultBridge.useRemoteVault(context)) {
                runCatching {
                    SharedVaultBridge.call(context, "READ_FACULTY_JSON")?.getString("json")
                }.getOrNull().orEmpty().ifBlank {
                    val localFile = facultyFile(context)
                    if (localFile.exists()) localFile.readText(Charsets.UTF_8) else ""
                }
            } else {
                val file = facultyFile(context)
                if (!file.exists()) return@withContext emptyList()
                file.readText(Charsets.UTF_8)
            }
            if (json.isBlank()) return@withContext emptyList()
            val parsed: List<FacultyEntity> = gson.fromJson(
                json,
                object : TypeToken<List<FacultyEntity>>() {}.type
            ) ?: emptyList()
            if (parsed.isNotEmpty()) memoryCache = parsed
            parsed
        } catch (e: Exception) {
            e.printStackTrace()
            emptyList()
        }
    }

    suspend fun saveFaculty(context: Context, faculty: List<FacultyEntity>) = withContext(Dispatchers.IO) {
        memoryCache = faculty
        val json = gson.toJson(faculty)
        if (SharedVaultBridge.useRemoteVault(context)) {
            val remoteOk = runCatching {
                val args = android.os.Bundle().apply { putString("json", json) }
                SharedVaultBridge.call(context, "WRITE_FACULTY_JSON", null, args) != null
            }.getOrDefault(false)
            if (!remoteOk) {
                facultyFile(context).writeText(json, Charsets.UTF_8)
            }
        } else {
            facultyFile(context).writeText(json, Charsets.UTF_8)
        }
    }

    suspend fun clearFaculty(context: Context) = withContext(Dispatchers.IO) {
        memoryCache = null
        if (SharedVaultBridge.useRemoteVault(context)) {
            runCatching { SharedVaultBridge.call(context, "CLEAR_FACULTY_JSON") }
        }
        facultyFile(context).delete()
    }

    suspend fun hasFaculty(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (memoryCache?.isNotEmpty() == true) return@withContext true
        if (SharedVaultBridge.useRemoteVault(context)) {
            val remoteExists = runCatching {
                SharedVaultBridge.call(context, "READ_FACULTY_JSON")?.getBoolean("exists", false)
            }.getOrNull() ?: false
            remoteExists || facultyFile(context).exists()
        } else {
            facultyFile(context).exists()
        }
    }
}