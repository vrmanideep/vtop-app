package com.vtop.core

import android.content.Context
import com.vtop.logic.FacultyScraper
import com.vtop.models.AttendanceModel
import com.vtop.models.CourseSession
import com.vtop.models.FacultyEntity
import com.vtop.models.TimetableModel
import com.vtop.ui.screens.main.ProcessedCourse
import com.vtop.ui.screens.main.processAndMergeCourses
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.Locale

data class CourseComponentKey(
    val normalizedCode: String,
    val isLab: Boolean
)

data class ResolvedCourse(
    val key: CourseComponentKey,
    val courseCode: String,
    val courseName: String,
    val courseType: String,
    val classId: String,
    val slotSummary: String,
    val venue: String,
    val facultyName: String,
    val facultyEntity: FacultyEntity?,
    val attendance: AttendanceModel?,
    val attended: Int,
    val total: Int,
    val percentage: Float
)

data class AllRepoSnapshot(
    val byClassId: Map<String, ResolvedCourse> = emptyMap(),
    val byComponentKey: Map<CourseComponentKey, ResolvedCourse> = emptyMap(),
    val byNormalizedCode: Map<String, List<ResolvedCourse>> = emptyMap(),
    val slotSummaryByComponent: Map<Pair<String, Boolean>, String> = emptyMap(),
    val courseNameByCode: Map<String, String> = emptyMap(),
    val mergedScheduleByDay: Map<String, List<ProcessedCourse>> = emptyMap(),
    val updatedAt: Long = 0L
)

object AllRepo {
    private val nonAlnumRegex = Regex("[^A-Z0-9]")

    private val _snapshot = MutableStateFlow(AllRepoSnapshot())
    val snapshot: StateFlow<AllRepoSnapshot> = _snapshot.asStateFlow()

    // --- Shared normalization & matching rules (single source of truth) ---

    fun normalizeCode(code: String?): String =
        code.orEmpty().replace(nonAlnumRegex, "").uppercase(Locale.ENGLISH)

    fun isLabType(type: String?): Boolean {
        val t = type?.uppercase(Locale.ENGLISH).orEmpty()
        return t.contains("LAB") ||
                t.contains("LO") ||
                t.contains("ELA") ||
                t.contains("PRACTICAL") ||
                t == "L" ||
                t == "P" ||
                t.contains("L") ||
                t.contains("P")
    }

    fun isSameComponentGroup(a: String?, b: String?): Boolean {
        if (a.equals(b, ignoreCase = true)) return true
        return isLabType(a) == isLabType(b)
    }

    fun keyFor(courseCode: String?, courseType: String?): CourseComponentKey =
        CourseComponentKey(
            normalizedCode = normalizeCode(courseCode),
            isLab = isLabType(courseType)
        )

    // --- Lookup helpers ---

    fun findAttendance(
        classId: String?,
        courseCode: String?,
        courseType: String?
    ): AttendanceModel? {
        val snap = _snapshot.value
        val cleanClassId = classId?.trim().orEmpty()
        if (cleanClassId.isNotEmpty() && cleanClassId != "N/A") {
            snap.byClassId[cleanClassId]?.attendance?.let { return it }
        }
        val key = keyFor(courseCode, courseType)
        snap.byComponentKey[key]?.attendance?.let { return it }
        return snap.byNormalizedCode[key.normalizedCode]?.firstOrNull()?.attendance
    }

    fun findCourse(
        classId: String?,
        courseCode: String?,
        courseType: String?
    ): ResolvedCourse? {
        val snap = _snapshot.value
        val cleanClassId = classId?.trim().orEmpty()
        if (cleanClassId.isNotEmpty() && cleanClassId != "N/A") {
            snap.byClassId[cleanClassId]?.let { return it }
        }
        val key = keyFor(courseCode, courseType)
        snap.byComponentKey[key]?.let { return it }
        return snap.byNormalizedCode[key.normalizedCode]?.firstOrNull()
    }

    // --- Build / Rebuild ---

    suspend fun rebuild(context: Context, mergeLabs: Boolean? = null) {
        val appContext = context.applicationContext
        val effectiveMergeLabs = mergeLabs ?: appContext
            .getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE)
            .getBoolean("MERGE_LABS", true)

        val timetable = TimetableRepository.timetable.value
        val attendance = AttendanceRepository.attendance.value
        val facultyList = withContext(Dispatchers.IO) {
            runCatching { FacultyStorage.loadFaculty(appContext) }.getOrDefault(emptyList())
        }

        val built = withContext(Dispatchers.Default) {
            buildSnapshot(timetable, attendance, facultyList, effectiveMergeLabs)
        }
        _snapshot.value = built
    }

    fun buildSnapshot(
        timetable: TimetableModel?,
        attendanceList: List<AttendanceModel>,
        facultyList: List<FacultyEntity>,
        mergeLabs: Boolean
    ): AllRepoSnapshot {
        val byClassId = LinkedHashMap<String, ResolvedCourse>()
        val byComponentKey = LinkedHashMap<CourseComponentKey, ResolvedCourse>()
        val byNormalizedCode = LinkedHashMap<String, MutableList<ResolvedCourse>>()
        val slotSets = LinkedHashMap<Pair<String, Boolean>, LinkedHashSet<String>>()
        val courseNameByCode = LinkedHashMap<String, String>()
        val mergedScheduleByDay = LinkedHashMap<String, List<ProcessedCourse>>()

        // Index attendance once for O(1) lookup while building courses
        val attByClassId = HashMap<String, AttendanceModel>()
        val attByKey = HashMap<CourseComponentKey, AttendanceModel>()
        val attByCode = HashMap<String, AttendanceModel>()
        for (att in attendanceList) {
            val cId = att.classId?.trim().orEmpty()
            if (cId.isNotEmpty() && cId != "N/A") {
                attByClassId.putIfAbsent(cId, att)
            }
            val key = keyFor(att.courseCode, att.courseType)
            if (key.normalizedCode.isNotEmpty()) {
                attByKey.putIfAbsent(key, att)
                attByCode.putIfAbsent(key.normalizedCode, att)
            }
        }

        // Process Timetable sessions
        val sessions = mutableListOf<CourseSession>()
        timetable?.scheduleMap?.forEach { (day, daySessions) ->
            mergedScheduleByDay[day] = processAndMergeCourses(daySessions, mergeLabs)
            sessions.addAll(daySessions)
        }

        for (s in sessions) {
            val code = s.courseCode?.trim().orEmpty()
            val name = s.courseName?.trim().orEmpty()
            val rawSlot = s.slot?.trim().orEmpty()
            val isLab = isLabType(s.courseType)

            if (code.isNotEmpty() && name.isNotEmpty()) {
                courseNameByCode.putIfAbsent(code, name)
            }
            if (code.isNotEmpty() && rawSlot.isNotEmpty() && rawSlot != "-" && !rawSlot.equals("N/A", true)) {
                val set = slotSets.getOrPut(code to isLab) { LinkedHashSet() }
                rawSlot.split("+").forEach { token ->
                    val clean = token.trim()
                    if (clean.isNotEmpty()) set.add(clean)
                }
            }
        }

        val slotSummaryByComponent = LinkedHashMap<Pair<String, Boolean>, String>()
        timetable?.registeredCourses?.forEach { rc ->
            val code = rc.courseCode?.trim().orEmpty()
            val slot = rc.slot?.trim().orEmpty()
            if (code.isNotEmpty() && slot.isNotEmpty() && slot != "-" && !slot.equals("N/A", true)) {
                slotSummaryByComponent.putIfAbsent(code to isLabType(rc.courseType), slot)
            }
        }

        fun resolveCounts(att: AttendanceModel?): Triple<Int, Int, Float> {
            if (att == null) return Triple(0, 0, 0f)
            val attended = att.attendedClasses?.trim()?.toIntOrNull() ?: 0
            val total = att.totalClasses?.trim()?.toIntOrNull() ?: 0
            val rawPct = att.attendancePercentage?.replace("%", "")?.trim()?.toFloatOrNull()
            val pct = when {
                total > 0 -> (attended.toFloat() / total.toFloat()) * 100f
                rawPct != null -> rawPct
                else -> 0f
            }
            return Triple(attended, total, pct)
        }

        for (s in sessions) {
            val code = s.courseCode?.trim().orEmpty()
            if (code.isEmpty()) continue
            val isLab = isLabType(s.courseType)
            val key = keyFor(code, s.courseType)
            val cleanClassId = s.classId?.trim().orEmpty()

            val matchedAtt = (if (cleanClassId.isNotEmpty() && cleanClassId != "N/A") attByClassId[cleanClassId] else null)
                ?: attByKey[key]
                ?: attByCode[key.normalizedCode]

            val (attended, total, pct) = resolveCounts(matchedAtt)
            val facultyName = s.faculty?.trim().orEmpty()
            val matchedFaculty = if (facultyName.isNotEmpty() && facultyList.isNotEmpty()) {
                FacultyScraper.matchFaculty(facultyName, facultyList)
            } else null

            val resolved = ResolvedCourse(
                key = key,
                courseCode = code,
                courseName = s.courseName?.trim().orEmpty(),
                courseType = s.courseType?.trim().orEmpty(),
                classId = cleanClassId,
                slotSummary = slotSummaryByComponent[code to isLab].orEmpty(),
                venue = s.venue?.trim().orEmpty(),
                facultyName = facultyName,
                facultyEntity = matchedFaculty,
                attendance = matchedAtt,
                attended = attended,
                total = total,
                percentage = pct
            )

            if (cleanClassId.isNotEmpty() && cleanClassId != "N/A") {
                byClassId.putIfAbsent(cleanClassId, resolved)
            }
            byComponentKey.putIfAbsent(key, resolved)
            val list = byNormalizedCode.getOrPut(key.normalizedCode) { mutableListOf() }
            if (list.none { it.key == key && it.classId == cleanClassId }) {
                list.add(resolved)
            }
        }

        // Also include any Attendance rows that weren't in the timetable
        for (att in attendanceList) {
            val code = att.courseCode?.trim().orEmpty()
            if (code.isEmpty() || code == "N/A") continue
            val key = keyFor(code, att.courseType)
            if (byComponentKey.containsKey(key)) continue

            val (attended, total, pct) = resolveCounts(att)
            val cleanClassId = att.classId?.trim().orEmpty()
            val resolved = ResolvedCourse(
                key = key,
                courseCode = code,
                courseName = att.courseName?.trim().orEmpty(),
                courseType = att.courseType?.trim().orEmpty(),
                classId = cleanClassId,
                slotSummary = att.courseSlot?.trim().orEmpty(),
                venue = "",
                facultyName = "",
                facultyEntity = null,
                attendance = att,
                attended = attended,
                total = total,
                percentage = pct
            )
            if (cleanClassId.isNotEmpty() && cleanClassId != "N/A") {
                byClassId.putIfAbsent(cleanClassId, resolved)
            }
            byComponentKey[key] = resolved
            byNormalizedCode.getOrPut(key.normalizedCode) { mutableListOf() }.add(resolved)
        }

        return AllRepoSnapshot(
            byClassId = byClassId,
            byComponentKey = byComponentKey,
            byNormalizedCode = byNormalizedCode,
            slotSummaryByComponent = slotSummaryByComponent,
            courseNameByCode = courseNameByCode,
            mergedScheduleByDay = mergedScheduleByDay,
            updatedAt = System.currentTimeMillis()
        )
    }

    fun courseTypePriority(type: String?): Int {
        val t = type?.uppercase(Locale.ENGLISH).orEmpty()
        return when {
            t.contains("TH") || t.contains("ETH") || t.contains("THEORY") -> 0
            t.contains("LO") || t.contains("ELA") || t.contains("LAB") -> 1
            t.contains("PJT") || t.contains("EPJ") || t.contains("PROJECT") -> 2
            else -> 3
        }
    }
}