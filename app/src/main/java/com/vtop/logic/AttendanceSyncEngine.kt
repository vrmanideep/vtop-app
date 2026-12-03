package com.vtop.logic

import android.content.Context
import android.util.Log
import com.vtop.network.VtopClient
import com.vtop.core.AttendanceRepository
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class AttendanceSyncMode {
    OPTIMIZED,
    FORCE_FULL
}

data class AttendanceSyncResult(
    val total: Int,
    val detailFetched: Int,
    val cacheReused: Int,
    val successful: Boolean
)

object AttendanceSyncEngine {

    suspend fun sync(
        context: Context,
        client: VtopClient,
        semId: String,
        authorizedId: String,
        mode: AttendanceSyncMode = AttendanceSyncMode.OPTIMIZED,
        logTag: String = "ATT_OPT"
    ): AttendanceSyncResult {

        val globalSemId = Vault.getSelectedSemester(context)[0]?.trim().orEmpty()
        val isGlobalSem = semId.trim() == globalSemId
        val isForceFull = mode == AttendanceSyncMode.FORCE_FULL

        val html = client.fetchAttendanceRawHtml(semId, null) ?: ""
        val parsedSummary = AttendanceParser.parseSummary(html)
        val cachedAttendance = if (isGlobalSem) {
            Vault.getAttendance(context).orEmpty()
        } else {
            Vault.getAttendanceForSem(context, semId).orEmpty()
        }

        if (parsedSummary.isEmpty()) {
            if (!isForceFull && cachedAttendance.isNotEmpty()) {
                Log.w(logTag, "SUMMARY EMPTY - preserving ${cachedAttendance.size} cached courses")
                if (isGlobalSem) {
                    withContext(Dispatchers.Main) {
                        AttendanceRepository.update(context, cachedAttendance)
                    }
                }
            } else {
                Log.w(logTag, "SUMMARY EMPTY - no cache preserved (force=$isForceFull)")
            }
            return AttendanceSyncResult(0, 0, 0, false)
        }

        val summary = parsedSummary
        // On FORCE_FULL, bypass existing cache completely so stale classId/history is never reused
        val cachedMap = if (isForceFull) {
            emptyMap()
        } else {
            cachedAttendance.associateBy { "${it.courseId}|${it.courseType}" }
        }

        var syncSuccessful = true
        var fetched = 0
        var reused = 0

        for (course in summary) {
            val key = "${course.courseId}|${course.courseType}"
            val old = cachedMap[key]

            val newClassId = course.classId?.trim().orEmpty()
            val oldClassId = old?.classId?.trim().orEmpty()
            val classChanged = old != null &&
                    newClassId.isNotEmpty() &&
                    oldClassId != newClassId

            val summaryChanged = old == null ||
                    classChanged ||
                    old.attendedClasses != course.attendedClasses ||
                    old.totalClasses != course.totalClasses ||
                    old.attendancePercentage != course.attendancePercentage

            val cachedTotal = old?.totalClasses?.toIntOrNull() ?: 0
            val historyMissing = old == null || (cachedTotal > 0 && old.history.isNullOrEmpty())

            val shouldFetchDetail = isForceFull || summaryChanged || historyMissing

            if (shouldFetchDetail) {
                val cId = course.courseId
                val cType = course.courseType

                if (cId.isNullOrBlank() || cType.isNullOrBlank()) {
                    syncSuccessful = false
                    Log.w(logTag, "DETAIL INVALID ${course.courseCode} $cType - courseId/type missing")

                    if (old != null && !classChanged) {
                        course.history = ArrayList(old.history.orEmpty())
                        if (newClassId.isEmpty() && oldClassId.isNotEmpty()) {
                            course.classId = old.classId
                        }
                    }
                    continue
                }

                val detailHtml = client.fetchAttendanceDetailRawHtml(
                    semId, cId, cType, authorizedId, null
                )

                val detailParsed = if (!detailHtml.isNullOrBlank()) {
                    AttendanceParser.parseDetailAndUpdate(detailHtml, course)
                } else {
                    false
                }

                if (detailParsed) {
                    // Preserve summary classId if detail parser didn't set a non-empty one
                    if (course.classId.isNullOrBlank() && newClassId.isNotEmpty()) {
                        course.classId = newClassId
                    }
                    fetched++
                    Log.d(
                        logTag,
                        "FETCH ${course.courseCode} $cType classChanged=$classChanged ($oldClassId->$newClassId) changed=$summaryChanged missing=$historyMissing force=$isForceFull"
                    )
                } else {
                    syncSuccessful = false
                    if (old != null && !classChanged) {
                        course.history = ArrayList(old.history.orEmpty())
                        if (newClassId.isEmpty() && oldClassId.isNotEmpty()) {
                            course.classId = old.classId
                        }
                    }
                    Log.w(logTag, "DETAIL REJECTED ${course.courseCode} $cType (classChanged=$classChanged)")
                }
            } else {
                course.history = ArrayList(old!!.history.orEmpty())
                if (newClassId.isEmpty() && oldClassId.isNotEmpty()) {
                    course.classId = old.classId
                }
                reused++
                Log.d(logTag, "CACHE ${course.courseCode} ${course.courseType} classId=$newClassId")
            }
        }

        if (isGlobalSem) {
            withContext(Dispatchers.Main) {
                AttendanceRepository.update(context, summary)
            }
        } else {
            Vault.saveAttendanceForSem(context, semId, summary)
        }

        Log.i(
            logTag,
            "Attendance sync complete: total=${summary.size}, detailFetched=$fetched, cacheReused=$reused, mode=$mode, successful=$syncSuccessful"
        )

        return AttendanceSyncResult(
            total = summary.size,
            detailFetched = fetched,
            cacheReused = reused,
            successful = syncSuccessful
        )
    }
}