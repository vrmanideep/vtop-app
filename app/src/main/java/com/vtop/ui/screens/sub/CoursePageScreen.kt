@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.text.format.DateUtils
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.AccountTree
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.composables.icons.lucide.ArrowDownToLine
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lucide
import com.vtop.logic.CoursePageParser
import com.vtop.models.*
import com.vtop.network.VtopClient
import com.vtop.ui.components.InlineSemesterPicker
import com.vtop.utils.CourseFileManager
import com.vtop.utils.DownloadedFileRecord
import com.vtop.utils.NotificationHelper
import com.vtop.utils.SavedCourseFileItem
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private enum class CoursePageStep { COURSES, SECTIONS, DETAIL }

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun CoursePageScreen(
    vtopClient: VtopClient?,
    timetable: TimetableModel?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var step by remember { mutableStateOf(CoursePageStep.COURSES) }
    var isLoading by remember { mutableStateOf(false) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    // Local semester state (never touches global Vault semester)
    var semesters by remember { mutableStateOf<List<SemesterOption>>(emptyList()) }
    var selectedSem by remember {
        val saved = Vault.getSelectedSemester(context)
        mutableStateOf(SemesterOption(saved[0] ?: "", saved[1] ?: "Select Semester"))
    }

    var groupedCourses by remember { mutableStateOf<List<GroupedCourseOption>>(emptyList()) }
    var courseFilter by remember { mutableStateOf("All") }
    var sections by remember { mutableStateOf<List<CourseSection>>(emptyList()) }
    var activeTargetClassId by remember { mutableStateOf("") }
    var activeDetailErpId by remember { mutableStateOf("") }
    var courseDetail by remember { mutableStateOf<CourseDetailData?>(null) }
    var lectureFilter by remember { mutableStateOf("All") }

    // Direct lookup inputs
    var directClassId by remember { mutableStateOf("") }
    var directClassId2 by remember { mutableStateOf("") }
    var directFacultyId by remember { mutableStateOf("") }

    // Track downloaded state & active downloads
    var downloadingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var refreshDownloadTick by remember { mutableIntStateOf(0) }
    var sectionSearchQuery by remember { mutableStateOf("") }
    var slotFilter by remember { mutableStateOf("All Slots") }
    var downloadedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    val isDevOptionsEnabled = remember { CourseFileManager.isDevOptionsEnabled(context) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showSavedFilesSheet by remember { mutableStateOf(false) }
    var saveToDiskEnabled by remember { mutableStateOf(CourseFileManager.isSaveToDiskEnabled(context)) }

    LaunchedEffect(courseDetail, refreshDownloadTick) {
        val detail = courseDetail ?: return@LaunchedEffect
        val allKeys = buildList {
            detail.syllabusPath?.let { add(it) }
            detail.allMaterialsPath?.let { add(it) }
            add("course_plan_${detail.classId}")
            detail.generalMaterials.forEach { add(it.relativePath.ifBlank { it.label }) }
            detail.lectures.forEach { lec ->
                lec.materials.filter { !it.isWebLink }.forEach { add(it.relativePath.ifBlank { it.label }) }
            }
        }
        downloadedKeys = withContext(Dispatchers.IO) {
            CourseFileManager.getDownloadedKeys(context, allKeys)
        }
    }

    val userClassIds = remember(timetable) {
        timetable?.scheduleMap?.values?.flatten()?.mapNotNull { it.classId?.trim() }?.toSet() ?: emptySet()
    }

    fun loadCoursesForSem(semId: String, fromPtr: Boolean = false) {
        if (vtopClient == null || semId.isBlank()) return
        scope.launch {
            if (fromPtr) isRefreshing = true else isLoading = true
            errorMsg = null
            val html = withContext(Dispatchers.IO) { vtopClient.fetchCoursesForCoursePageRawHtml(semId) }
            if (html != null) {
                groupedCourses = CoursePageParser.parseCourseOptions(html)
            } else {
                errorMsg = "Session expired or failed to load courses."
                if (fromPtr) Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
            }
            isLoading = false
            isRefreshing = false
        }
    }

    fun loadSections(semId: String, classId: String, fromPtr: Boolean = false) {
        if (vtopClient == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }
        focusManager.clearFocus()
        scope.launch {
            if (fromPtr) isRefreshing = true else isLoading = true
            errorMsg = null
            activeTargetClassId = classId.trim()
            val html = withContext(Dispatchers.IO) { vtopClient.fetchSlotSectionsRawHtml(semId, classId.trim()) }
            val parsed = html?.let { CoursePageParser.parseSlotSections(it) } ?: emptyList()
            if (parsed.isNotEmpty()) {
                sections = parsed
                slotFilter = "All Slots"
                sectionSearchQuery = ""
                step = CoursePageStep.SECTIONS
            } else {
                Toast.makeText(context, "No faculty/sections found for $classId", Toast.LENGTH_SHORT).show()
            }
            isLoading = false
            isRefreshing = false
        }
    }

    fun loadDetail(semId: String, erpId: String, classId: String, fromPtr: Boolean = false) {
        if (vtopClient == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }
        focusManager.clearFocus()
        scope.launch {
            if (fromPtr) isRefreshing = true else isLoading = true
            errorMsg = null
            val cleanErpId = erpId.trim()
            val cleanClassId = classId.trim()
            val html = withContext(Dispatchers.IO) { vtopClient.fetchCourseDetailRawHtml(semId, cleanErpId, cleanClassId) }
            val parsed = html?.let { CoursePageParser.parseCourseDetail(it) }
            if (parsed != null) {
                activeDetailErpId = cleanErpId
                courseDetail = parsed
                lectureFilter = "All"
                refreshDownloadTick++
                step = CoursePageStep.DETAIL
            } else {
                Toast.makeText(context, "Failed to load course details.", Toast.LENGTH_SHORT).show()
            }
            isLoading = false
            isRefreshing = false
        }
    }

    fun refreshCurrentView() {
        if (isLoading || isRefreshing) return
        if (vtopClient == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }
        when (step) {
            CoursePageStep.COURSES -> {
                if (semesters.isEmpty()) {
                    scope.launch {
                        isRefreshing = true
                        val semHtml = withContext(Dispatchers.IO) { vtopClient.fetchCoursePageSemestersRawHtml() }
                        if (semHtml != null) {
                            semesters = CoursePageParser.parseSemesters(semHtml)
                            val match = semesters.find { it.id == selectedSem.id } ?: semesters.firstOrNull()
                            if (match != null) {
                                selectedSem = match
                                loadCoursesForSem(match.id, fromPtr = true)
                                return@launch
                            }
                        }
                        if (selectedSem.id.isNotBlank()) {
                            loadCoursesForSem(selectedSem.id, fromPtr = true)
                        } else {
                            isRefreshing = false
                            Toast.makeText(context, "Could not load semesters.", Toast.LENGTH_SHORT).show()
                        }
                    }
                } else {
                    loadCoursesForSem(selectedSem.id, fromPtr = true)
                }
            }
            CoursePageStep.SECTIONS -> {
                if (activeTargetClassId.isNotBlank()) {
                    val semId = CoursePageParser.extractSemIdFromClassId(activeTargetClassId) ?: selectedSem.id
                    loadSections(semId, activeTargetClassId, fromPtr = true)
                }
            }
            CoursePageStep.DETAIL -> {
                val detail = courseDetail ?: return
                val resolvedErpId = activeDetailErpId.ifBlank {
                    detail.facultyName.substringBefore(" - ").trim()
                }
                if (resolvedErpId.isNotBlank()) {
                    loadDetail(detail.semSubId, resolvedErpId, detail.classId, fromPtr = true)
                }
            }
        }
    }

    val pullRefreshState = rememberPullRefreshState(
        refreshing = isRefreshing,
        onRefresh = { refreshCurrentView() }
    )

    fun handleMaterialClick(
        detail: CourseDetailData,
        item: CourseMaterialItem,
        slNo: String = "",
        date: String = "",
        topic: String = "",
        isGeneral: Boolean = false,
        isLecture: Boolean = false,
        isSyllabus: Boolean = false
    ) {
        if (item.isWebLink) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, item.relativePath.toUri()))
            } catch (_: Exception) {
                Toast.makeText(context, "Unable to open link", Toast.LENGTH_SHORT).show()
            }
            return
        }
        val key = item.relativePath.ifBlank { item.label }
        val existingRecord = CourseFileManager.getDownloadRecord(context, key)
        if (existingRecord != null) {
            val existingUri = CourseFileManager.findExistingUri(context, existingRecord)
            if (existingUri != null) {
                CourseFileManager.openFile(context, existingUri, existingRecord.fileName)
                return
            }
        }
        if (vtopClient == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }
        if (downloadingKeys.contains(key)) return

        val fallbackExt = when {
            item.isZip -> "zip"
            item.isCoursePlan -> "xlsx"
            else -> "pdf"
        }

        scope.launch {
            val notifId = key.hashCode()
            downloadingKeys = downloadingKeys + key
            NotificationHelper.showDownloadProgressNotification(
                context = context,
                notificationId = notifId,
                fileName = "${detail.courseCode} · ${item.label}",
                progress = -1
            )

            val tempFile = File(context.cacheDir, "tmp_${System.currentTimeMillis()}")
            val result = withContext(Dispatchers.IO) {
                vtopClient.downloadCourseMaterial(item.relativePath, item.isCoursePlan, detail.semSubId, detail.classId, tempFile)
            }

            NotificationHelper.dismissNotification(context, notifId)

            if (result.success) {
                val ext = CourseFileManager.extractExtension(result.serverFileName, item.fileNameHint, fallbackExt)
                val code = CourseFileManager.sanitizePart(detail.courseCode, 20)
                val snoPadded = slNo.toIntOrNull()?.let { "%02d".format(it) } ?: slNo.padStart(2, '0')
                val customDate = CourseFileManager.sanitizePart(date, 20)
                val safeTopic = CourseFileManager.sanitizePart(topic.ifBlank { item.label }, 40)

                val baseName = when {
                    item.isZip -> {
                        val safeSlot = CourseFileManager.sanitizePart(detail.slot, 20)
                        val facOnly = detail.facultyName.split(" - ").getOrNull(1) ?: detail.facultyName
                        val safeFac = CourseFileManager.sanitizePart(facOnly, 30)
                        "${code}_all_${safeSlot}_${safeFac}"
                    }
                    isLecture -> {
                        listOf("${code}_L${snoPadded}", customDate, safeTopic)
                            .filter { it.isNotBlank() }
                            .joinToString("_")
                    }
                    isGeneral -> {
                        val pathDate = item.relativePath.substringAfterLast('/', "").takeIf { it.contains("-") } ?: ""
                        val gmDate = CourseFileManager.sanitizePart(date.ifBlank { pathDate }, 20)
                        listOf("${code}_GM${snoPadded}", gmDate, safeTopic)
                            .filter { it.isNotBlank() }
                            .joinToString("_")
                    }
                    item.isCoursePlan -> {
                        val safeSlot = CourseFileManager.sanitizePart(detail.slot, 20)
                        val facOnly = detail.facultyName.split(" - ").getOrNull(1) ?: detail.facultyName
                        val safeFac = CourseFileManager.sanitizePart(facOnly, 30)
                        "${code}_${safeSlot}_${safeFac}_CoursePlan"
                    }
                    else -> "${code}_${CourseFileManager.sanitizePart(item.label, 30)}"
                }
                val finalName = "$baseName.$ext"

                val subPath = CourseFileManager.buildCourseSubPath(
                    courseCode = detail.courseCode,
                    courseTitle = detail.courseTitle,
                    courseType = detail.courseType,
                    isSyllabus = isSyllabus
                )
                val uri = withContext(Dispatchers.IO) {
                    CourseFileManager.persistDownloadedFile(context, tempFile, finalName, subPath, result.mimeType)
                }
                if (uri != null) {
                    CourseFileManager.recordDownloadedFile(
                        context,
                        DownloadedFileRecord(
                            key = key,
                            courseCode = detail.courseCode,
                            courseTitle = detail.courseTitle,
                            courseType = detail.courseType,
                            semSubId = detail.semSubId,
                            classId = detail.classId,
                            relativePath = item.relativePath,
                            fileName = finalName,
                            subPath = subPath,
                            isSyllabus = isSyllabus,
                            isCoursePlan = item.isCoursePlan
                        )
                    )
                    refreshDownloadTick++

                    if (CourseFileManager.isAppInForeground()) {
                        if (CourseFileManager.isAutoOpenEnabled(context)) {
                            CourseFileManager.openFile(context, uri, finalName)
                        } else {
                            Toast.makeText(context, "Downloaded $finalName", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        val resolvedMime = result.mimeType?.substringBefore(";")?.takeIf { it.isNotBlank() }
                            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                            ?: "application/octet-stream"

                        NotificationHelper.showDownloadNotificationFromUri(
                            context = context,
                            uri = uri,
                            fileName = finalName,
                            mimeType = resolvedMime,
                            title = "${detail.courseCode} · ${item.label}",
                            description = finalName
                        )
                    }
                }
            } else {
                tempFile.delete()
                Toast.makeText(context, result.error ?: "Download failed", Toast.LENGTH_SHORT).show()
            }
            downloadingKeys = downloadingKeys - key
        }
    }

    LaunchedEffect(Unit) {
        if (vtopClient == null) {
            errorMsg = "Session expired. Pull down to sync first."
            return@LaunchedEffect
        }
        isLoading = true
        val semHtml = withContext(Dispatchers.IO) { vtopClient.fetchCoursePageSemestersRawHtml() }
        if (semHtml != null) {
            semesters = CoursePageParser.parseSemesters(semHtml)
            val match = semesters.find { it.id == selectedSem.id } ?: semesters.firstOrNull()
            if (match != null) {
                selectedSem = match
                loadCoursesForSem(match.id)
            } else if (selectedSem.id.isNotBlank()) {
                loadCoursesForSem(selectedSem.id)
            } else {
                errorMsg = "Could not load semesters. Session may have expired."
                isLoading = false
            }
        } else {
            errorMsg = "Session expired. Pull down to sync first."
            isLoading = false
        }
    }

    BackHandler {
        when (step) {
            CoursePageStep.DETAIL -> step = if (sections.isNotEmpty()) CoursePageStep.SECTIONS else CoursePageStep.COURSES
            CoursePageStep.SECTIONS -> step = CoursePageStep.COURSES
            CoursePageStep.COURSES -> onBack()
        }
    }

    val isRunningAutoDownload by com.vtop.sync.CourseAutoDownloadEngine.isRunning.collectAsState()
    val runProgressText by com.vtop.sync.CourseAutoDownloadEngine.progressText.collectAsState()

    if (showSettingsSheet) {
        CoursePageSettingsSheet(
            vtopClient = vtopClient,
            timetable = timetable,
            semesters = semesters,
            currentSem = selectedSem,
            isDevOptionsEnabled = isDevOptionsEnabled,
            isRunningAutoDownload = isRunningAutoDownload,
            runProgressText = runProgressText,
            onRunNow = {
                if (vtopClient == null) {
                    Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
                } else {
                    com.vtop.sync.CourseAutoDownloadEngine.startManualRun(context, vtopClient)
                }
            },
            onCancelRun = {
                com.vtop.sync.CourseAutoDownloadEngine.cancel()
            },
            onSettingsChanged = { updated ->
                com.vtop.sync.CourseAutoDownloadScheduler.syncSchedules(context, updated)
            },
            onDismiss = {
                showSettingsSheet = false
                saveToDiskEnabled = CourseFileManager.isSaveToDiskEnabled(context)
                refreshDownloadTick++
            }
        )
        return
    }

    if (showSavedFilesSheet) {
        SavedFilesSheet(
            initialCourseFilter = if (step == CoursePageStep.DETAIL) courseDetail?.courseCode else null,
            onDismiss = {
                showSavedFilesSheet = false
                refreshDownloadTick++
            }
        )
    }

    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { focusManager.clearFocus() })
            }
    ) {
        // Top Header (matches Stitch TopAppBar)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    focusManager.clearFocus()
                    when (step) {
                        CoursePageStep.DETAIL -> step = if (sections.isNotEmpty()) CoursePageStep.SECTIONS else CoursePageStep.COURSES
                        CoursePageStep.SECTIONS -> step = CoursePageStep.COURSES
                        CoursePageStep.COURSES -> onBack()
                    }
                }
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = when (step) {
                    CoursePageStep.COURSES -> "Course Page"
                    CoursePageStep.SECTIONS -> "Sections & Faculty"
                    CoursePageStep.DETAIL -> "Course Detail"
                },
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                focusManager.clearFocus()
                showSavedFilesSheet = true
            }) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = "Saved Files",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = {
                focusManager.clearFocus()
                showSettingsSheet = true
            }) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Course Page Settings",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pullRefresh(pullRefreshState)
        ) {
            when {
                isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                errorMsg != null && step == CoursePageStep.COURSES && groupedCourses.isEmpty() && semesters.isEmpty() -> {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(errorMsg!!, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                    }
                }

                // ==================== STEP 1: COURSES LIST ====================
                step == CoursePageStep.COURSES -> {
                    val filterOptions = listOf("All", "Theory", "Lab", "Project")
                    val visibleCourses = remember(groupedCourses, courseFilter) {
                        if (courseFilter == "All") groupedCourses
                        else groupedCourses.filter { group ->
                            group.types.any {
                                formatCourseTypeLabel(it.courseType).equals(courseFilter, ignoreCase = true)
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Pinned Inline Semester Picker
                        item(key = "sem_picker") {
                            InlineSemesterPicker(
                                selectedSemId = selectedSem.id,
                                selectedSemName = selectedSem.name,
                                availableSemesters = semesters,
                                isLoading = isLoading || isRefreshing,
                                onSemesterSelected = { sem ->
                                    focusManager.clearFocus()
                                    selectedSem = sem
                                    loadCoursesForSem(sem.id)
                                },
                                onRefreshClick = { loadCoursesForSem(selectedSem.id, fromPtr = true) }
                            )
                        }

                        // Count + Filter Chips
                        if (groupedCourses.isNotEmpty()) {
                            item(key = "course_filters") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "${visibleCourses.size} ${if (visibleCourses.size == 1) "Course" else "Courses"}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        items(filterOptions) { option ->
                                            val isSelected = courseFilter == option
                                            Surface(
                                                onClick = { courseFilter = option },
                                                shape = CircleShape,
                                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                                else cardSurfaceColor(isDark),
                                                border = if (isSelected) null
                                                else BorderStroke(1.dp, hairlineBorderColor(isDark))
                                            ) {
                                                Text(
                                                    text = option,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Empty courses fallback with Retry
                        if (visibleCourses.isEmpty()) {
                            item(key = "empty_courses") {
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (groupedCourses.isEmpty()) errorMsg ?: "No courses loaded for this semester."
                                            else "No $courseFilter courses in this semester.",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (groupedCourses.isEmpty()) {
                                            TextButton(onClick = { loadCoursesForSem(selectedSem.id) }) {
                                                Text("Retry", fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Grouped Course Cards (16dp radius, clean monospace course code, pill chips)
                        items(visibleCourses, key = { it.courseCode }) { group ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = group.courseCode.uppercase(Locale.ENGLISH),
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.SemiBold,
                                            letterSpacing = 0.8.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = group.courseTitle,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            lineHeight = 22.sp
                                        )
                                    }
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        group.types.forEach { opt ->
                                            Surface(
                                                onClick = { loadSections(selectedSem.id, opt.classId) },
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = formatCourseTypeLabel(opt.courseType),
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 12.sp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isDevOptionsEnabled) {
                            // --- OR: Direct Class ID Lookup ---
                            item(key = "direct_class_lookup") {
                                OrDivider()
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            "Lookup Faculty by Class ID",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        OutlinedTextField(
                                            value = directClassId,
                                            onValueChange = { directClassId = it },
                                            label = { Text("Class ID (e.g. AP2026272000416)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        Button(
                                            onClick = {
                                                val semId = CoursePageParser.extractSemIdFromClassId(directClassId)
                                                if (semId == null) {
                                                    Toast.makeText(context, "Invalid Class ID", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    loadSections(semId, directClassId)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) { Text("Fetch Faculty List", fontWeight = FontWeight.Bold) }
                                    }
                                }
                            }

                            // --- OR: Direct Class ID + Faculty ID Lookup ---
                            item(key = "direct_detail_lookup") {
                                OrDivider()
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                    shape = RoundedCornerShape(16.dp),
                                    border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            "Direct Course Page Lookup",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        OutlinedTextField(
                                            value = directClassId2,
                                            onValueChange = { directClassId2 = it },
                                            label = { Text("Class ID") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        OutlinedTextField(
                                            value = directFacultyId,
                                            onValueChange = { directFacultyId = it },
                                            label = { Text("Faculty ID / ERP ID (e.g. 70640)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        )
                                        Button(
                                            onClick = {
                                                val semId = CoursePageParser.extractSemIdFromClassId(directClassId2)
                                                if (semId == null || directFacultyId.isBlank()) {
                                                    Toast.makeText(context, "Enter valid Class ID and Faculty ID", Toast.LENGTH_SHORT).show()
                                                } else {
                                                    sections = emptyList()
                                                    loadDetail(semId, directFacultyId, directClassId2)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp)
                                        ) { Text("Open Course Page", fontWeight = FontWeight.Bold) }
                                    }
                                }
                                Spacer(Modifier.height(32.dp))
                            }
                        }

                        item(key = "courses_bottom_spacer") { Spacer(Modifier.height(24.dp)) }
                    }
                }

                // ==================== STEP 2: SECTIONS & FACULTY PICKER ====================
                step == CoursePageStep.SECTIONS -> {
                    val userSlot = remember(sections, userClassIds, activeTargetClassId) {
                        sections.firstOrNull { it.classId == activeTargetClassId || userClassIds.contains(it.classId) }?.slot
                    }
                    val totalSlots = remember(sections) { sections.map { it.slot }.distinct().size }
                    val courseTitleHeader = remember(sections) {
                        sections.firstOrNull()?.courseCode.orEmpty()
                    }

                    val filteredSections = remember(sections, sectionSearchQuery, slotFilter, userSlot) {
                        val q = sectionSearchQuery.trim()
                        sections.filter { sec ->
                            val matchesSearch = q.isEmpty() ||
                                    sec.facultyName.contains(q, ignoreCase = true) ||
                                    sec.slot.contains(q, ignoreCase = true) ||
                                    sec.erpId.contains(q, ignoreCase = true)
                            val matchesSlotFilter = when (slotFilter) {
                                "Enrolled" -> sec.slot == userSlot || sec.classId == activeTargetClassId || userClassIds.contains(sec.classId)
                                else -> true
                            }
                            matchesSearch && matchesSlotFilter
                        }
                    }
                    val groupedBySlot = remember(filteredSections) { filteredSections.groupBy { it.slot } }
                    val expandedSlots = remember(userSlot) {
                        mutableStateMapOf<String, Boolean>().apply { if (userSlot != null) put(userSlot, true) }
                    }
                    val isSearching = sectionSearchQuery.isNotBlank() || slotFilter == "Enrolled"

                    val sectionsListState = rememberLazyListState()
                    LaunchedEffect(userSlot, groupedBySlot) {
                        if (userSlot != null && sectionSearchQuery.isBlank() && slotFilter == "All Slots") {
                            val targetIndex = groupedBySlot.keys.indexOf(userSlot)
                            if (targetIndex >= 0) {
                                sectionsListState.animateScrollToItem(targetIndex)
                            }
                        }
                    }

                    LazyColumn(
                        state = sectionsListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Course Context Header
                        item(key = "sections_context") {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (courseTitleHeader.isNotBlank()) {
                                        Text(
                                            text = courseTitleHeader,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    val firstCourseType = sections.firstOrNull()?.courseType
                                    if (!firstCourseType.isNullOrBlank()) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                            border = BorderStroke(1.dp, hairlineBorderColor(isDark))
                                        ) {
                                            Text(
                                                text = formatCourseTypeLabel(firstCourseType),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "$totalSlots ${if (totalSlots == 1) "Slot" else "Slots"} · ${sections.size} Faculty",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        // Pinned Search + Filter Pills
                        item(key = "sections_search") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedTextField(
                                    value = sectionSearchQuery,
                                    onValueChange = { sectionSearchQuery = it },
                                    placeholder = { Text("Search faculty name or slot", fontSize = 14.sp) },
                                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                                    trailingIcon = {
                                        if (sectionSearchQuery.isNotBlank()) {
                                            IconButton(onClick = { sectionSearchQuery = "" }) {
                                                Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedContainerColor = cardSurfaceColor(isDark),
                                        unfocusedContainerColor = cardSurfaceColor(isDark),
                                        unfocusedBorderColor = hairlineBorderColor(isDark)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("All Slots", "Enrolled").forEach { option ->
                                        val isSelected = slotFilter == option
                                        Surface(
                                            onClick = { slotFilter = option },
                                            shape = CircleShape,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            else cardSurfaceColor(isDark),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                                else hairlineBorderColor(isDark)
                                            )
                                        ) {
                                            Text(
                                                text = option,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (isSelected) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (groupedBySlot.isEmpty()) {
                            item(key = "sections_empty") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Text(
                                        text = "No matching faculty or slots found.",
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            groupedBySlot.forEach { (slot, slotSections) ->
                                val isEnrolledSlot = slot == userSlot
                                val isExpanded = isSearching || expandedSlots[slot] == true
                                item(key = "slot_$slot") {
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isEnrolledSlot) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                            else hairlineBorderColor(isDark)
                                        ),
                                        modifier = Modifier.fillMaxWidth().animateContentSize()
                                    ) {
                                        Column {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        focusManager.clearFocus()
                                                        expandedSlots[slot] = !isExpanded
                                                    }
                                                    .padding(16.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Text(
                                                        text = slot,
                                                        fontSize = 16.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Surface(
                                                        shape = CircleShape,
                                                        color = if (isEnrolledSlot) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                                                    ) {
                                                        Text(
                                                            text = "(${slotSections.size})",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = if (isEnrolledSlot) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                                Icon(
                                                    imageVector = Icons.Default.ExpandMore,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.rotate(if (isExpanded) 180f else 0f)
                                                )
                                            }

                                            if (isExpanded) {
                                                HorizontalDivider(color = hairlineBorderColor(isDark))
                                                slotSections.forEachIndexed { idx, sec ->
                                                    val isUserFaculty = sec.classId == activeTargetClassId || userClassIds.contains(sec.classId)
                                                    val semId = CoursePageParser.extractSemIdFromClassId(sec.classId) ?: selectedSem.id
                                                    val initials = remember(sec.facultyName) { facultyInitials(sec.facultyName) }

                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .background(
                                                                if (isUserFaculty) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                                                                else Color.Transparent
                                                            )
                                                            .clickable { loadDetail(semId, sec.erpId, sec.classId) }
                                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                                    ) {
                                                        // Initials Avatar
                                                        Box(
                                                            modifier = Modifier
                                                                .size(36.dp)
                                                                .background(
                                                                    if (isUserFaculty) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                                                                    CircleShape
                                                                ),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Text(
                                                                text = initials,
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.SemiBold,
                                                                color = if (isUserFaculty) MaterialTheme.colorScheme.primary
                                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                                            )
                                                        }

                                                        Column(
                                                            modifier = Modifier.weight(1f),
                                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = sec.facultyName,
                                                                    fontSize = 15.sp,
                                                                    fontWeight = if (isUserFaculty) FontWeight.SemiBold else FontWeight.Medium,
                                                                    color = if (isUserFaculty) MaterialTheme.colorScheme.primary
                                                                    else MaterialTheme.colorScheme.onSurface,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis,
                                                                    modifier = Modifier.weight(1f, fill = false)
                                                                )
                                                            }
                                                            if (isDevOptionsEnabled) {
                                                                Text(
                                                                    text = "${sec.erpId} · ${sec.classId}",
                                                                    fontSize = 12.sp,
                                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                        }

                                                        Icon(
                                                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                            contentDescription = null,
                                                            tint = if (isUserFaculty) MaterialTheme.colorScheme.primary
                                                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                    if (idx < slotSections.lastIndex) {
                                                        HorizontalDivider(color = hairlineBorderColor(isDark))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "sections_bottom_spacer") { Spacer(Modifier.height(24.dp)) }
                    }
                }

                // ==================== STEP 3: COURSE DETAIL & LECTURES ====================
                step == CoursePageStep.DETAIL -> {
                    val detail = courseDetail
                    if (detail != null) {
                        val allLectures = remember(detail) {
                            detail.lectures.filter { it.materials.isNotEmpty() || it.topic.isNotBlank() }
                        }
                        val savedLecturesCount = remember(allLectures, downloadedKeys) {
                            allLectures.count { lec ->
                                lec.materials.any { !it.isWebLink && downloadedKeys.contains(it.relativePath.ifBlank { it.label }) }
                            }
                        }
                        val filteredLectures = remember(allLectures, lectureFilter, downloadedKeys) {
                            when (lectureFilter) {
                                "Saved" -> allLectures.filter { lec ->
                                    lec.materials.any { !it.isWebLink && downloadedKeys.contains(it.relativePath.ifBlank { it.label }) }
                                }
                                "With Files" -> allLectures.filter { it.materials.isNotEmpty() }
                                else -> allLectures
                            }
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            // Hero Metadata Card (with subtle primary gradient)
                            item(key = "meta_card") {
                                val heroGradient = Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.16f else 0.12f),
                                        cardSurfaceColor(isDark)
                                    )
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(heroGradient)
                                ) {
                                    Surface(
                                        color = Color.Transparent,
                                        shape = RoundedCornerShape(16.dp),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(20.dp),
                                            verticalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                                                ) {
                                                    Text(
                                                        text = "${detail.courseType} · ${detail.slot}",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                                    )
                                                }
                                                Text(
                                                    text = detail.courseTitle,
                                                    fontSize = 24.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    lineHeight = 30.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(28.dp)
                                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.2f), CircleShape),
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Text(
                                                            text = facultyInitials(detail.facultyName),
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.primary
                                                        )
                                                    }
                                                    Text(
                                                        text = detail.facultyName,
                                                        fontSize = 14.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Action Pills
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    detail.syllabusPath?.let { path ->
                                                        MaterialActionChip(
                                                            item = CourseMaterialItem("Syllabus", path, "Syllabus.pdf"),
                                                            downloadingKeys = downloadingKeys,
                                                            downloadedKeys = downloadedKeys,
                                                            isPrimary = false,
                                                            onClick = { handleMaterialClick(detail, it, isSyllabus = true) }
                                                        )
                                                    }
                                                    MaterialActionChip(
                                                        item = CourseMaterialItem("Course Plan", "course_plan_${detail.classId}", "CoursePlan.xlsx", isCoursePlan = true),
                                                        downloadingKeys = downloadingKeys,
                                                        downloadedKeys = downloadedKeys,
                                                        isPrimary = false,
                                                        onClick = { handleMaterialClick(detail, it) }
                                                    )
                                                }
                                                detail.allMaterialsPath?.let { path ->
                                                    MaterialActionChip(
                                                        item = CourseMaterialItem("Download All", path, "${detail.courseCode}_AllMaterials.zip", isZip = true),
                                                        downloadingKeys = downloadingKeys,
                                                        downloadedKeys = downloadedKeys,
                                                        isPrimary = true,
                                                        onClick = { handleMaterialClick(detail, it) }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // General Materials Section
                            if (detail.generalMaterials.isNotEmpty()) {
                                item(key = "gen_header") {
                                    Text(
                                        text = "GENERAL MATERIALS",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.8.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                                itemsIndexed(detail.generalMaterials, key = { index, mat -> "gen_${index}_${mat.label}" }) { index, mat ->
                                    MaterialRowCard(
                                        item = mat,
                                        isDark = isDark,
                                        downloadingKeys = downloadingKeys,
                                        downloadedKeys = downloadedKeys,
                                        onClick = {
                                            handleMaterialClick(
                                                detail = detail,
                                                item = mat,
                                                slNo = (index + 1).toString(),
                                                topic = mat.label,
                                                isGeneral = true
                                            )
                                        }
                                    )
                                }
                            }

                            // Lectures Section
                            if (allLectures.isEmpty()) {
                                item(key = "lec_empty") {
                                    val vtopLinkText = buildAnnotatedString {
                                        append("The faculty did not update the course page. If you think this is a bug, you can verify with ")
                                        pushStringAnnotation(tag = "URL", annotation = "https://vtop.vitap.ac.in")
                                        withStyle(
                                            SpanStyle(
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Bold,
                                                textDecoration = TextDecoration.Underline
                                            )
                                        ) {
                                            append("VTOP")
                                        }
                                        pop()
                                        append(".")
                                    }
                                    Card(
                                        colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        @Suppress("DEPRECATION")
                                        ClickableText(
                                            text = vtopLinkText,
                                            style = TextStyle(
                                                fontSize = 13.sp,
                                                fontStyle = FontStyle.Italic,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                lineHeight = 19.sp
                                            ),
                                            modifier = Modifier.padding(16.dp),
                                            onClick = { offset ->
                                                vtopLinkText.getStringAnnotations(tag = "URL", start = offset, end = offset)
                                                    .firstOrNull()?.let { annotation ->
                                                        try {
                                                            context.startActivity(Intent(Intent.ACTION_VIEW, annotation.item.toUri()))
                                                        } catch (_: Exception) {
                                                            Toast.makeText(context, "Unable to open VTOP", Toast.LENGTH_SHORT).show()
                                                        }
                                                    }
                                            }
                                        )
                                    }
                                }
                            } else {
                                item(key = "lec_header") {
                                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 4.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "LECTURES",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                letterSpacing = 0.8.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Text(
                                                text = "${allLectures.size} Lectures · $savedLecturesCount Saved",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            listOf("All", "Saved", "With Files").forEach { option ->
                                                val isSelected = lectureFilter == option
                                                Surface(
                                                    onClick = { lectureFilter = option },
                                                    shape = CircleShape,
                                                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                                    else cardSurfaceColor(isDark),
                                                    border = BorderStroke(
                                                        1.dp,
                                                        if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                                        else hairlineBorderColor(isDark)
                                                    )
                                                ) {
                                                    Text(
                                                        text = option,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = if (isSelected) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (filteredLectures.isEmpty()) {
                                    item(key = "lec_filter_empty") {
                                        Text(
                                            text = "No lectures match \"$lectureFilter\".",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(vertical = 24.dp, horizontal = 4.dp)
                                        )
                                    }
                                } else {
                                    itemsIndexed(filteredLectures, key = { index, lec -> "lec_${index}_${lec.slNo}" }) { _, lec ->
                                        Card(
                                            colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column {
                                                Column(
                                                    modifier = Modifier.padding(16.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "#${lec.slNo} · ${lec.date} (${lec.day})",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    if (lec.topic.isNotBlank()) {
                                                        Text(
                                                            text = lec.topic,
                                                            fontSize = 15.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurface
                                                        )
                                                    } else {
                                                        Text(
                                                            text = "No topic description provided",
                                                            fontSize = 13.sp,
                                                            fontStyle = FontStyle.Italic,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                                        )
                                                    }
                                                }
                                                if (lec.materials.isNotEmpty()) {
                                                    HorizontalDivider(color = hairlineBorderColor(isDark))
                                                    lec.materials.forEachIndexed { idx, mat ->
                                                        val matKey = mat.relativePath.ifBlank { mat.label }
                                                        val isDownloading = downloadingKeys.contains(matKey)
                                                        val isDownloaded = !mat.isWebLink && downloadedKeys.contains(matKey)

                                                        Row(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .clickable {
                                                                    handleMaterialClick(
                                                                        detail = detail,
                                                                        item = mat,
                                                                        slNo = lec.slNo,
                                                                        date = lec.date,
                                                                        topic = lec.topic,
                                                                        isLecture = true
                                                                    )
                                                                }
                                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Icon(
                                                                imageVector = if (mat.isWebLink) Lucide.ExternalLink else Icons.Default.Description,
                                                                contentDescription = null,
                                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier.size(19.dp)
                                                            )
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = mat.label,
                                                                    fontSize = 14.sp,
                                                                    fontWeight = FontWeight.Medium,
                                                                    color = MaterialTheme.colorScheme.onSurface,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                                if (mat.isWebLink) {
                                                                    Text(
                                                                        text = mat.relativePath,
                                                                        fontSize = 12.sp,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                } else if (mat.fileNameHint.isNotBlank() && mat.fileNameHint != mat.label) {
                                                                    Text(
                                                                        text = mat.fileNameHint,
                                                                        fontSize = 11.sp,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                }
                                                            }
                                                            when {
                                                                mat.isWebLink -> Icon(
                                                                    Lucide.ExternalLink,
                                                                    contentDescription = "Open web link",
                                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier.size(18.dp)
                                                                )
                                                                isDownloading -> CircularProgressIndicator(
                                                                    modifier = Modifier.size(18.dp),
                                                                    strokeWidth = 2.dp,
                                                                    color = MaterialTheme.colorScheme.primary
                                                                )
                                                                isDownloaded -> Icon(
                                                                    Icons.Default.CheckCircle,
                                                                    contentDescription = "Downloaded",
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                                else -> Icon(
                                                                    Lucide.ArrowDownToLine,
                                                                    contentDescription = "Download",
                                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                    modifier = Modifier.size(19.dp)
                                                                )
                                                            }
                                                        }
                                                        if (idx < lec.materials.lastIndex) {
                                                            HorizontalDivider(color = hairlineBorderColor(isDark))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            item(key = "bottom_spacer") { Spacer(Modifier.height(32.dp)) }
                        }
                    }
                }
            }

            PullRefreshIndicator(
                refreshing = isRefreshing,
                state = pullRefreshState,
                modifier = Modifier.align(Alignment.TopCenter),
                backgroundColor = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun OrDivider() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
        Text("  OR  ", fontSize = 11.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider(modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    }
}

@Composable
private fun MaterialActionChip(
    item: CourseMaterialItem,
    downloadingKeys: Set<String>,
    downloadedKeys: Set<String>,
    isPrimary: Boolean = false,
    onClick: (CourseMaterialItem) -> Unit
) {
    val key = item.relativePath.ifBlank { item.label }
    val isDownloading = downloadingKeys.contains(key)
    val isDownloaded = downloadedKeys.contains(key)

    val containerColor = if (isPrimary) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
    val contentColor = if (isPrimary) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.onSurface
    val iconTint = if (isPrimary) MaterialTheme.colorScheme.onPrimary
    else MaterialTheme.colorScheme.primary

    Surface(
        onClick = { onClick(item) },
        shape = RoundedCornerShape(8.dp),
        color = containerColor,
        border = if (isPrimary) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (isPrimary) 12.dp else 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            when {
                isDownloading -> CircularProgressIndicator(
                    modifier = Modifier.size(13.dp),
                    strokeWidth = 2.dp,
                    color = iconTint
                )
                isDownloaded -> Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = "Downloaded",
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
                else -> Icon(
                    Lucide.ArrowDownToLine,
                    contentDescription = "Download",
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = item.label,
                fontSize = 12.sp,
                fontWeight = if (isPrimary) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun MaterialRowCard(
    item: CourseMaterialItem,
    isDark: Boolean,
    downloadingKeys: Set<String>,
    downloadedKeys: Set<String>,
    onClick: () -> Unit
) {
    val key = item.relativePath.ifBlank { item.label }
    val isDownloading = downloadingKeys.contains(key)
    val isDownloaded = downloadedKeys.contains(key)

    Card(
        colors = CardDefaults.cardColors(containerColor = cardSurfaceColor(isDark)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.fileNameHint.isNotBlank() && item.fileNameHint != item.label) {
                    Text(
                        text = item.fileNameHint,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when {
                isDownloading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                isDownloaded -> Icon(
                    Icons.Default.CheckCircle,
                    contentDescription = "Open",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                else -> Icon(
                    Lucide.ArrowDownToLine,
                    contentDescription = "Download",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun formatCourseTypeLabel(rawType: String): String = when (rawType.trim().uppercase()) {
    "ETH", "TH" -> "Theory"
    "ELA", "LO" -> "Lab"
    else -> rawType.ifBlank { "Open" }
}

private fun facultyInitials(name: String): String {
    val clean = name.substringAfter(" - ", name)
        .replace(Regex("(?i)\\b(dr|prof|mr|mrs|ms)\\.?\\s*"), "")
        .trim()
    val parts = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.size >= 2 -> "${parts.first().first()}${parts.last().first()}".uppercase(Locale.ENGLISH)
        parts.size == 1 -> parts.first().take(2).uppercase(Locale.ENGLISH)
        else -> "FA"
    }
}

@Composable
private fun cardSurfaceColor(isDark: Boolean): Color =
    if (isDark) Color(0xFF1B1B1D) else MaterialTheme.colorScheme.surface

@Composable
private fun hairlineBorderColor(isDark: Boolean): Color =
    if (isDark) Color.White.copy(alpha = 0.08f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)

private enum class SavedFileSortOption(val label: String) {
    NAME_ASC("Name (A–Z)"),
    NAME_DESC("Name (Z–A)"),
    LATEST("Latest first"),
    OLDEST("Oldest first"),
    SIZE_DESC("Largest first"),
    SIZE_ASC("Smallest first")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SavedFilesSheet(
    initialCourseFilter: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var files by remember { mutableStateOf<List<SavedCourseFileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf(initialCourseFilter.orEmpty()) }
    var sortOption by remember { mutableStateOf(SavedFileSortOption.LATEST) }
    var showSortMenu by remember { mutableStateOf(false) }
    var isDirectoryView by remember { mutableStateOf(false) }
    var currentDirPath by remember { mutableStateOf("") }
    var refreshTick by remember { mutableIntStateOf(0) }
    var hasAllFilesAccess by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                    Environment.isExternalStorageManager()
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasAllFilesAccess = Build.VERSION.SDK_INT < Build.VERSION_CODES.R ||
                        Environment.isExternalStorageManager()
                refreshTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(refreshTick) {
        isLoading = true
        files = withContext(Dispatchers.IO) {
            CourseFileManager.getAllSavedCourseFiles(context)
        }
        isLoading = false
    }

    val sortedAndFilteredFiles = remember(files, searchQuery, sortOption) {
        val q = searchQuery.trim()
        val filtered = if (q.isEmpty()) {
            files
        } else {
            files.filter {
                it.fileName.contains(q, ignoreCase = true) ||
                        it.courseCode.contains(q, ignoreCase = true) ||
                        it.subPath.contains(q, ignoreCase = true)
            }
        }
        when (sortOption) {
            SavedFileSortOption.NAME_ASC -> filtered.sortedBy { it.fileName.lowercase() }
            SavedFileSortOption.NAME_DESC -> filtered.sortedByDescending { it.fileName.lowercase() }
            SavedFileSortOption.LATEST -> filtered.sortedByDescending { it.lastModified }
            SavedFileSortOption.OLDEST -> filtered.sortedBy { it.lastModified }
            SavedFileSortOption.SIZE_DESC -> filtered.sortedByDescending { it.sizeBytes }
            SavedFileSortOption.SIZE_ASC -> filtered.sortedBy { it.sizeBytes }
        }
    }

    val directoryEntries = remember(sortedAndFilteredFiles, isDirectoryView, currentDirPath, searchQuery) {
        if (!isDirectoryView || searchQuery.isNotBlank()) {
            emptyList<String>() to sortedAndFilteredFiles
        } else {
            val prefix = if (currentDirPath.isEmpty()) "" else "$currentDirPath/"
            val childFolders = sortedSetOf<String>(String.CASE_INSENSITIVE_ORDER)
            val directFiles = mutableListOf<SavedCourseFileItem>()

            for (item in sortedAndFilteredFiles) {
                val path = item.subPath.trim('/')
                if (path == currentDirPath) {
                    directFiles.add(item)
                } else if (prefix.isEmpty() && path.isNotEmpty()) {
                    childFolders.add(path.substringBefore('/'))
                } else if (prefix.isNotEmpty() && path.startsWith(prefix)) {
                    val remainder = path.removePrefix(prefix)
                    if (remainder.isNotEmpty()) {
                        childFolders.add(remainder.substringBefore('/'))
                    }
                }
            }
            val orderedFolders = if (sortOption == SavedFileSortOption.NAME_DESC) {
                childFolders.toList().asReversed()
            } else {
                childFolders.toList()
            }
            orderedFolders to directFiles
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        containerColor = if (isDark) Color(0xFF1B1B1D) else MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .padding(horizontal = 20.dp)
        ) {
            // Header row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Saved Files",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val totalSize = remember(files) {
                        CourseFileManager.formatFileSize(files.sumOf { it.sizeBytes })
                    }
                    Text(
                        text = "${files.size} ${if (files.size == 1) "file" else "files"} · $totalSize",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = {
                            isDirectoryView = !isDirectoryView
                            currentDirPath = ""
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        border = BorderStroke(1.dp, hairlineBorderColor(isDark))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (isDirectoryView) Icons.Default.ViewAgenda else Icons.Default.AccountTree,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isDirectoryView) "List" else "Folders",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        onClick = { CourseFileManager.openDownloadsFolder(context) },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "System",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (!hasAllFilesAccess && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                OutlinedButton(
                    onClick = {
                        try {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                "package:${context.packageName}".toUri()
                            )
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Grant All Files Access to view external files", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
            }

            // Search bar + compact Sort dropdown pill side-by-side
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search files...", fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = if (isDark) Color(0xFF201F21) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        unfocusedContainerColor = if (isDark) Color(0xFF201F21) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        unfocusedBorderColor = hairlineBorderColor(isDark)
                    ),
                    modifier = Modifier.weight(1f)
                )

                Box {
                    Surface(
                        onClick = { showSortMenu = true },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isDark) Color(0xFF201F21) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, hairlineBorderColor(isDark))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "Sort files",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = when (sortOption) {
                                    SavedFileSortOption.NAME_ASC -> "A–Z"
                                    SavedFileSortOption.NAME_DESC -> "Z–A"
                                    SavedFileSortOption.LATEST -> "New"
                                    SavedFileSortOption.OLDEST -> "Old"
                                    SavedFileSortOption.SIZE_DESC -> "Size↓"
                                    SavedFileSortOption.SIZE_ASC -> "Size↑"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        SavedFileSortOption.entries.forEach { option ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = option.label,
                                        fontSize = 13.sp,
                                        fontWeight = if (sortOption == option) FontWeight.Bold else FontWeight.Normal,
                                        color = if (sortOption == option) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                    )
                                },
                                onClick = {
                                    sortOption = option
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }

            // Directory breadcrumb / back bar when browsing folders
            if (isDirectoryView && searchQuery.isBlank()) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isDark) Color(0xFF201F21).copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (currentDirPath.isNotEmpty()) {
                        IconButton(
                            onClick = { currentDirPath = currentDirPath.substringBeforeLast('/', "") },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Parent folder",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else {
                        Icon(
                            Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = if (currentDirPath.isEmpty()) "vtop_course_files /" else "vtop_course_files / $currentDirPath",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            val (subFolders, visibleFiles) = directoryEntries

            when {
                isLoading -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                subFolders.isEmpty() && visibleFiles.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                Icons.Default.Folder,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(44.dp)
                            )
                            Text(
                                text = if (files.isEmpty()) "No saved course files yet" else "No matching files",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Subfolders
                        items(subFolders, key = { "dir_$it" }) { folderName ->
                            val folderFullPath = if (currentDirPath.isEmpty()) folderName else "$currentDirPath/$folderName"
                            val itemCount = remember(sortedAndFilteredFiles, folderFullPath) {
                                sortedAndFilteredFiles.count {
                                    val p = it.subPath.trim('/')
                                    p == folderFullPath || p.startsWith("$folderFullPath/")
                                }
                            }
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDark) Color(0xFF201F21) else MaterialTheme.colorScheme.surface
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { currentDirPath = folderFullPath }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = folderName,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$itemCount ${if (itemCount == 1) "file" else "files"}",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        // Files
                        items(visibleFiles, key = { it.id }) { item ->
                            val isCodeOrNotebook = item.fileName.endsWith(".ipynb", true) ||
                                    item.fileName.endsWith(".py", true) ||
                                    item.fileName.endsWith(".zip", true)
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isDark) Color(0xFF201F21) else MaterialTheme.colorScheme.surface
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, hairlineBorderColor(isDark)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        CourseFileManager.openFile(context, item.uri, item.fileName)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), RoundedCornerShape(8.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isCodeOrNotebook) Icons.Default.Terminal else Icons.Default.Description,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        val headerBadge = buildList {
                                            if (item.courseCode.isNotBlank()) add(item.courseCode)
                                            if (item.courseType.isNotBlank()) add(formatCourseTypeLabel(item.courseType))
                                            if (item.subPath.isNotBlank() && item.courseCode.isBlank()) add(item.subPath)
                                        }.joinToString(" · ").ifBlank {
                                            if (item.isFromDisk) "vtop_course_files" else "App Cache"
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                text = headerBadge,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                            )
                                        }
                                        Text(
                                            text = item.fileName,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val metaLine = buildList {
                                            if (item.sizeBytes > 0L) add(CourseFileManager.formatFileSize(item.sizeBytes))
                                            if (!isDirectoryView && item.subPath.isNotBlank()) add(item.subPath)
                                            if (item.lastModified > 0L) {
                                                add(
                                                    DateUtils.getRelativeTimeSpanString(
                                                        item.lastModified,
                                                        System.currentTimeMillis(),
                                                        DateUtils.MINUTE_IN_MILLIS
                                                    ).toString()
                                                )
                                            }
                                        }.joinToString(" · ")

                                        if (metaLine.isNotEmpty()) {
                                            Text(
                                                text = metaLine,
                                                fontSize = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            CourseFileManager.deleteSavedCourseFile(context, item)
                                            refreshTick++
                                        },
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete file",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}