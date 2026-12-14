package com.vtop.telemetry.viewer

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.google.gson.Gson
import com.vtop.telemetry.model.TelemetryEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class TelemetryImportResult(
    val importedSessions: List<TelemetrySessionInfo>,
    val skippedFiles: Int
)

/**
 * Reads, exports, and imports telemetry sessions stored as JSONL / ZIP archives.
 */
class TelemetryRepository(
    private val context: Context
) {

    private val gson = Gson()

    private val telemetryDir: File
        get() = File(context.filesDir, "telemetry")

    private val importedDir: File
        get() = File(telemetryDir, "imported")

    private val exportsDir: File
        get() = File(context.cacheDir, "telemetry_exports")

    /**
     * Returns all sessions (both local and imported) ordered newest first.
     */
    fun getSessions(): List<TelemetrySessionInfo> {
        val localFiles = telemetryDir
            .takeIf { it.exists() }
            ?.listFiles()
            ?.filter { it.isFile && it.extension.equals("jsonl", ignoreCase = true) }
            .orEmpty()

        val importedFiles = importedDir
            .takeIf { it.exists() }
            ?.listFiles()
            ?.filter { it.isFile && it.extension.equals("jsonl", ignoreCase = true) }
            .orEmpty()

        return (localFiles + importedFiles)
            .map { file ->
                TelemetrySessionInfo(
                    sessionId = file.nameWithoutExtension,
                    file = file,
                    size = file.length(),
                    lastModified = file.lastModified(),
                    eventCount = countEvents(file)
                )
            }
            .sortedWith(TelemetrySessionInfo.NEWEST_FIRST)
    }

    fun isImportedSession(session: TelemetrySessionInfo): Boolean {
        val parentName = session.file.parentFile?.name.orEmpty()
        return parentName.equals("imported", ignoreCase = true)
    }

    /**
     * Reads one session.
     */
    fun loadSession(
        session: TelemetrySessionInfo
    ): List<TelemetryEvent> {
        return loadSession(session.file)
    }

    /**
     * Reads one session, safely skipping legacy R8-minified lines with null fields.
     */
    @Suppress("SENSELESS_COMPARISON")
    fun loadSession(
        file: File
    ): List<TelemetryEvent> {
        if (!file.exists()) return emptyList()

        val events = mutableListOf<TelemetryEvent>()

        file.useLines { lines ->
            lines.forEach { line ->
                if (line.isBlank()) return@forEach

                try {
                    val event = gson.fromJson(line, TelemetryEvent::class.java) ?: return@forEach

                    if (
                        event.id == null ||
                        event.sessionId == null ||
                        event.level == null ||
                        event.module == null ||
                        event.tag == null ||
                        event.message == null ||
                        event.thread == null
                    ) {
                        return@forEach
                    }

                    events += event
                } catch (_: Exception) {
                }
            }
        }

        return events.sortedBy { it.timestamp }
    }

    /**
     * Builds a ZIP bundle in cache containing the requested sessions plus manifest.json.
     */
    fun createZipArchive(sessionsToBundle: List<TelemetrySessionInfo>): File? {
        val validSessions = sessionsToBundle.filter { it.file.exists() && it.file.isFile }
        if (validSessions.isEmpty()) return null

        if (!exportsDir.exists()) {
            exportsDir.mkdirs()
        }

        // Clean up older temporary export files
        exportsDir.listFiles()?.forEach { old ->
            if (System.currentTimeMillis() - old.lastModified() > 60 * 60 * 1000L) {
                old.delete()
            }
        }

        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val baseName = if (validSessions.size == 1) {
            "telemetry_${validSessions.first().sessionId}_$ts.zip"
        } else {
            "telemetry_archive_${validSessions.size}sessions_$ts.zip"
        }
        val zipFile = File(exportsDir, baseName)
        if (zipFile.exists()) zipFile.delete()

        val manifestJson = buildManifestJson(validSessions)
        val usedEntryNames = mutableSetOf<String>()

        ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
            // 1. Write manifest.json
            val manifestBytes = manifestJson.toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestBytes)
            zos.closeEntry()

            // 2. Write each .jsonl file
            validSessions.forEach { session ->
                var entryName = "sessions/${session.file.name}"
                if (!usedEntryNames.add(entryName)) {
                    entryName = "sessions/imported_${session.file.name}"
                    usedEntryNames.add(entryName)
                }

                val entry = ZipEntry(entryName).apply {
                    time = session.lastModified
                }
                zos.putNextEntry(entry)
                BufferedInputStream(FileInputStream(session.file)).use { bis ->
                    bis.copyTo(zos, bufferSize = 8192)
                }
                zos.closeEntry()
            }
        }

        return zipFile
    }

    /**
     * Copies a generated ZIP archive into the user's public Downloads folder.
     */
    fun saveZipToDownloads(zipFile: File): Uri? {
        if (!zipFile.exists()) return null
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, zipFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return null

                resolver.openOutputStream(uri)?.use { out ->
                    zipFile.inputStream().use { input -> input.copyTo(out) }
                } ?: return null

                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                @Suppress("DEPRECATION")
                val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!downloadsDir.exists()) downloadsDir.mkdirs()
                val outFile = File(downloadsDir, zipFile.name)
                zipFile.copyTo(outFile, overwrite = true)
                FileProvider.getUriForFile(context, "${context.packageName}.provider", outFile)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Imports either a .zip archive (extracting all valid .jsonl files) or a standalone .jsonl file
     * into filesDir/telemetry/imported/.
     */
    fun importArchiveFromUri(uri: Uri): TelemetryImportResult {
        if (!importedDir.exists()) {
            importedDir.mkdirs()
        }

        val importedSessions = mutableListOf<TelemetrySessionInfo>()
        var skipped = 0

        val resolver = context.contentResolver
        val displayName = queryDisplayName(uri).orEmpty()
        val mimeType = resolver.getType(uri).orEmpty()

        val tempInput = File(context.cacheDir, "import_telemetry_${System.currentTimeMillis()}.tmp")
        try {
            resolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempInput).use { output ->
                    input.copyTo(output)
                }
            } ?: return TelemetryImportResult(emptyList(), 1)

            val isZip = displayName.endsWith(".zip", ignoreCase = true) ||
                    mimeType.contains("zip", ignoreCase = true) ||
                    hasZipMagicBytes(tempInput)

            if (isZip) {
                ZipInputStream(BufferedInputStream(FileInputStream(tempInput))).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        val entryName = entry.name
                        if (!entry.isDirectory &&
                            !entryName.contains("..") &&
                            entryName.endsWith(".jsonl", ignoreCase = true)
                        ) {
                            val rawBase = File(entryName).nameWithoutExtension
                                .replace(Regex("[^A-Za-z0-9._-]"), "_")
                                .ifBlank { "imported_session" }
                            val targetFile = resolveUniqueImportFile(rawBase)
                            FileOutputStream(targetFile).use { fos ->
                                zis.copyTo(fos, bufferSize = 8192)
                            }
                            if (entry.time > 0L) {
                                targetFile.setLastModified(entry.time)
                            }
                            val events = loadSession(targetFile)
                            if (events.isNotEmpty()) {
                                importedSessions.add(
                                    TelemetrySessionInfo(
                                        sessionId = targetFile.nameWithoutExtension,
                                        file = targetFile,
                                        size = targetFile.length(),
                                        lastModified = targetFile.lastModified(),
                                        eventCount = events.size
                                    )
                                )
                            } else {
                                targetFile.delete()
                                skipped++
                            }
                        }
                        zis.closeEntry()
                        entry = zis.nextEntry
                    }
                }
            } else {
                val rawBase = File(displayName.ifBlank { "imported_${System.currentTimeMillis()}.jsonl" })
                    .nameWithoutExtension
                    .replace(Regex("[^A-Za-z0-9._-]"), "_")
                    .ifBlank { "imported_session" }
                val targetFile = resolveUniqueImportFile(rawBase)
                tempInput.copyTo(targetFile, overwrite = true)

                val events = loadSession(targetFile)
                if (events.isNotEmpty()) {
                    importedSessions.add(
                        TelemetrySessionInfo(
                            sessionId = targetFile.nameWithoutExtension,
                            file = targetFile,
                            size = targetFile.length(),
                            lastModified = targetFile.lastModified(),
                            eventCount = events.size
                        )
                    )
                } else {
                    targetFile.delete()
                    skipped++
                }
            }
        } catch (_: Exception) {
            skipped++
        } finally {
            if (tempInput.exists()) tempInput.delete()
        }

        return TelemetryImportResult(
            importedSessions = importedSessions.sortedWith(TelemetrySessionInfo.NEWEST_FIRST),
            skippedFiles = skipped
        )
    }

    private fun resolveUniqueImportFile(baseName: String): File {
        var candidate = File(importedDir, "$baseName.jsonl")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(importedDir, "${baseName}_$counter.jsonl")
            counter++
        }
        return candidate
    }

    private fun hasZipMagicBytes(file: File): Boolean {
        if (!file.exists() || file.length() < 4) return false
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(4)
                val read = fis.read(header)
                read == 4 &&
                        header[0] == 0x50.toByte() &&
                        header[1] == 0x4B.toByte() &&
                        (header[2] == 0x03.toByte() || header[2] == 0x05.toByte()) &&
                        (header[3] == 0x04.toByte() || header[3] == 0x06.toByte())
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        } catch (_: Exception) {
            uri.lastPathSegment
        }
    }

    private fun buildManifestJson(sessions: List<TelemetrySessionInfo>): String {
        val pkgInfo = runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()

        val root = JSONObject().apply {
            put("formatVersion", 1)
            put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date()))
            put("packageName", context.packageName)
            put("appVersionName", pkgInfo?.versionName ?: "unknown")
            put("deviceManufacturer", Build.MANUFACTURER)
            put("deviceModel", Build.MODEL)
            put("androidSdk", Build.VERSION.SDK_INT)
            put("androidRelease", Build.VERSION.RELEASE)
            put("sessionCount", sessions.size)

            val sessionsArr = JSONArray()
            sessions.forEach { s ->
                val events = loadSession(s)
                val stats = TelemetryStatistics.from(events)
                sessionsArr.put(JSONObject().apply {
                    put("sessionId", s.sessionId)
                    put("fileName", s.file.name)
                    put("source", if (isImportedSession(s)) "IMPORTED" else "LOCAL")
                    put("sizeBytes", s.size)
                    put("lastModified", s.lastModified)
                    put("totalEvents", stats.totalEvents)
                    put("successCount", stats.successCount)
                    put("warningCount", stats.warningCount)
                    put("errorCount", stats.errorCount)
                    put("durationMillis", stats.durationMillis)
                })
            }
            put("sessions", sessionsArr)
        }
        return root.toString(2)
    }

    /**
     * Deletes one session.
     */
    fun deleteSession(
        session: TelemetrySessionInfo
    ): Boolean {
        return session.file.delete()
    }

    /**
     * Deletes all sessions (local + imported) and cached export ZIPs.
     * Returns the number of session files deleted.
     */
    fun clear(): Int {
        var deletedCount = 0
        telemetryDir
            .listFiles()
            ?.filter { it.isFile }
            ?.forEach { if (it.delete()) deletedCount++ }
        importedDir
            .listFiles()
            ?.filter { it.isFile }
            ?.forEach { if (it.delete()) deletedCount++ }
        exportsDir
            .listFiles()
            ?.filter { it.isFile }
            ?.forEach { it.delete() }
        return deletedCount
    }

    /**
     * Total storage used across local and imported sessions.
     */
    fun totalSize(): Long {
        val localBytes = telemetryDir
            .listFiles()
            ?.filter { it.isFile }
            ?.sumOf { it.length() }
            ?: 0L
        val importedBytes = importedDir
            .listFiles()
            ?.filter { it.isFile }
            ?.sumOf { it.length() }
            ?: 0L
        return localBytes + importedBytes
    }

    /**
     * Counts JSON lines.
     */
    private fun countEvents(
        file: File
    ): Int {
        return try {
            file.useLines { it.count() }
        } catch (_: Exception) {
            0
        }
    }

    /**
     * Latest session.
     */
    fun latestSession(): TelemetrySessionInfo? {
        return getSessions().firstOrNull()
    }

    /**
     * Statistics.
     */
    fun statistics(
        session: TelemetrySessionInfo
    ): TelemetryStatistics {
        return TelemetryStatistics.from(loadSession(session))
    }
}