package com.vtop.logic

import android.content.Context
import android.util.Log
import com.vtop.core.AttendanceRepository
import com.vtop.models.AttendanceModel
import com.vtop.network.VtopClient
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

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

    private fun resolveStartDateKey(course: AttendanceModel): String? {
        val code = course.courseCode?.trim()?.uppercase(Locale.ENGLISH).orEmpty()
        if (code.isEmpty()) return null
        val t = course.courseType?.trim()?.uppercase(Locale.ENGLISH).orEmpty()
        val isLab = t.contains("LAB") || t.contains("LO") || t.contains("ELA") ||
                t.contains("PRJ") || t.contains("PJT") || t.contains("EPJ") ||
                t == "L" || t == "P" || t.contains("PRACTICAL")
        val compKey = if (isLab) "LAB" else "THEORY"
        return "$code|$compKey"
    }

    suspend fun sync(
        context: Context,
        client: VtopClient,
        semId: String,
        authorizedId: String,
        mode: AttendanceSyncMode = AttendanceSyncMode.OPTIMIZED,
        logTag: String = "ATT_OPT"
    ): AttendanceSyncResult {

        val cleanSemId = semId.trim()
        val globalSemId = Vault.getSelectedSemester(context)[0]?.trim().orEmpty()
        val isGlobalSem = cleanSemId == globalSemId
        val isForceFull = mode == AttendanceSyncMode.FORCE_FULL

        val html = client.fetchAttendanceRawHtml(cleanSemId, null) ?: ""
        val parsedSummary = AttendanceParser.parseSummary(html)
        val cachedAttendance = if (isGlobalSem) {
            Vault.getAttendance(context).orEmpty()
        } else {
            Vault.getAttendanceForSem(context, cleanSemId).orEmpty()
        }

        // Load latest known timetable start dates for this semester
        val storedStartDates = Vault.getAttendanceStartDatesForSem(context, cleanSemId).toMutableMap()
        val timetable = Vault.getTimetableForSem(context, cleanSemId)
            ?: if (isGlobalSem) Vault.getTimetable(context) else null
        timetable?.courseStartDates?.forEach { (k, v) ->
            if (!v.isNullOrBlank()) {
                storedStartDates[k.trim().uppercase(Locale.ENGLISH)] = v.trim()
            }
        }
        if (storedStartDates.isNotEmpty()) {
            Vault.saveAttendanceStartDatesForSem(context, cleanSemId, storedStartDates)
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
        // On FORCE_FULL, bypass existing cache completely so stale classId/date/history is never reused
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

            val startDateKey = resolveStartDateKey(course)
            val newStartDate = startDateKey?.let { storedStartDates[it] }.orEmpty()
            val oldStartDate = old?.let { prev ->
                resolveStartDateKey(prev)?.let { storedStartDates[it] }
            }.orEmpty()
            val startDateChanged = old != null &&
                    newStartDate.isNotEmpty() &&
                    oldStartDate != newStartDate

            val newClassId = course.classId?.trim().orEmpty()
            val oldClassId = old?.classId?.trim().orEmpty()
            val classChanged = old != null &&
                    newClassId.isNotEmpty() &&
                    oldClassId != newClassId

            val summaryChanged = old == null ||
                    classChanged ||
                    startDateChanged ||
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

                    if (old != null && !classChanged && !startDateChanged) {
                        course.history = ArrayList(old.history.orEmpty())
                        if (newClassId.isEmpty() && oldClassId.isNotEmpty()) {
                            course.classId = old.classId
                        }
                    }
                    continue
                }

                val detailHtml = client.fetchAttendanceDetailRawHtml(
                    cleanSemId, cId, cType, authorizedId, null
                )

                val detailParsed = if (!detailHtml.isNullOrBlank()) {
                    AttendanceParser.parseDetailAndUpdate(detailHtml, course)
                } else {
                    false
                }

                if (detailParsed) {
                    if (course.classId.isNullOrBlank() && newClassId.isNotEmpty()) {
                        course.classId = newClassId
                    }
                    fetched++
                    Log.d(
                        logTag,
                        "FETCH ${course.courseCode} $cType classChanged=$classChanged ($oldClassId->$newClassId) dateChanged=$startDateChanged ($oldStartDate->$newStartDate) changed=$summaryChanged missing=$historyMissing force=$isForceFull"
                    )
                } else {
                    syncSuccessful = false
                    if (old != null && !classChanged && !startDateChanged) {
                        course.history = ArrayList(old.history.orEmpty())
                        if (newClassId.isEmpty() && oldClassId.isNotEmpty()) {
                            course.classId = old.classId
                        }
                    }
                    Log.w(logTag, "DETAIL REJECTED ${course.courseCode} $cType (classChanged=$classChanged, dateChanged=$startDateChanged)")
                }
            } else {
                course.history = ArrayList(old!!.history.orEmpty())
                if (newClassId.isEmpty() && oldClassId.isNotEmpty()) {
                    course.classId = old.classId
                }
                reused++
                Log.d(logTag, "CACHE ${course.courseCode} ${course.courseType} classId=$newClassId startDate=$newStartDate")
            }
        }

        if (isGlobalSem) {
            withContext(Dispatchers.Main) {
                AttendanceRepository.update(context, summary)
            }
        } else {
            Vault.saveAttendanceForSem(context, cleanSemId, summary)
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