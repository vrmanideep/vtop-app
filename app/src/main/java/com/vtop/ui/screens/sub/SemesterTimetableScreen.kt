@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.Context
import android.content.Intent
import com.composables.icons.lucide.ArrowDownToLine
import com.vtop.services.TTExport
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Clock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.MapPin
import com.vtop.core.SessionManager
import com.vtop.logic.TimetableParser
import com.vtop.models.CourseSession
import com.vtop.models.SemesterOption
import com.vtop.models.TimetableModel
import com.vtop.network.VtopClient
import com.vtop.ui.screens.main.DetailRow
import com.vtop.ui.screens.main.ExpandableFacultyRow
import com.vtop.ui.screens.main.ProcessedCourse
import com.vtop.ui.screens.main.getPremiumBorderColor
import com.vtop.ui.screens.main.getPremiumSurfaceColor
import com.vtop.ui.screens.main.processAndMergeCourses
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun formatCourseTypeLabel(rawType: String): String {
    return when (rawType.trim().uppercase(Locale.ENGLISH)) {
        "TH" -> "Theory"
        "ETH" -> "Embedded Theory"
        "LO" -> "Lab"
        "ELA" -> "Embedded Lab"
        "PJT" -> "Project"
        "EPJ" -> "Embedded Project"
        else -> rawType.trim()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SemesterTimetableScreen(
    vtopClient: VtopClient?,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Semester_Timetable_Screen")
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val sharedPrefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }
    val mergeLabs = remember { sharedPrefs.getBoolean("MERGE_LABS", true) }

    val globalSem = remember { Vault.getSelectedSemester(context) }
    val globalSemId = globalSem[0] ?: ""
    val globalSemName = globalSem[1] ?: ""
    val availableSemesters = remember { Vault.getSemesterOptions(context) }

    val defaultSem = remember(globalSemId, globalSemName, availableSemesters) {
        val latestSem = availableSemesters.firstOrNull()
        if (latestSem != null && latestSem.id == globalSemId && availableSemesters.size > 1) {
            availableSemesters[1]
        } else {
            availableSemesters.find { it.id == globalSemId } ?: SemesterOption(globalSemId, globalSemName)
        }
    }

    var activeSemId by remember { mutableStateOf(defaultSem.id) }
    var activeSemName by remember { mutableStateOf(defaultSem.name) }
    var isLoadingSem by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var semCacheVersion by remember { mutableIntStateOf(0) }
    var showSemesterSheet by remember { mutableStateOf(false) }
    var selectedSectionTab by remember { mutableIntStateOf(0) } // 0 = Schedule, 1 = Courses
    var selectedDay by remember { mutableStateOf("Monday") }
    var selectedCourseDetail by remember { mutableStateOf<ProcessedCourse?>(null) }

    val timetable = remember(activeSemId, semCacheVersion) {
        if (activeSemId == globalSemId) {
            Vault.getTimetableForSem(context, activeSemId) ?: Vault.getTimetable(context)
        } else {
            Vault.getTimetableForSem(context, activeSemId)
        }
    }

    fun fetchTimetableForSem(semId: String, forceRefresh: Boolean) {
        val cached = if (semId == globalSemId) {
            Vault.getTimetableForSem(context, semId) ?: Vault.getTimetable(context)
        } else {
            Vault.getTimetableForSem(context, semId)
        }
        if (!forceRefresh && cached != null && cached.registeredCourses.isNotEmpty()) {
            semCacheVersion++
            return
        }

        val client = vtopClient ?: SessionManager.getSyncClient()
        if (client == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }

        val regNo = Vault.getRegNo(context)
        if (regNo.isNotBlank() && regNo != "-") {
            client.authorizedId = regNo
        }

        isLoadingSem = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val html = client.fetchTimetableRawHtml(semId, null)
                val parsed = if (!html.isNullOrBlank()) TimetableParser.parse(html) else null
                if (parsed != null) {
                    Vault.saveTimetableForSem(context, semId, parsed)
                }
                withContext(Dispatchers.Main) {
                    semCacheVersion++
                    isLoadingSem = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoadingSem = false
                    Toast.makeText(context, e.message ?: "Failed to load timetable", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(activeSemId) {
        if (activeSemId.isNotBlank()) {
            fetchTimetableForSem(activeSemId, forceRefresh = false)
        }
    }

    // Only keep non-empty days
    val nonEmptyDays = remember(timetable, mergeLabs) {
        val orderedDays = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        orderedDays.filter { day ->
            processAndMergeCourses(timetable?.scheduleMap?.get(day).orEmpty(), mergeLabs).isNotEmpty()
        }
    }

    LaunchedEffect(nonEmptyDays) {
        if (nonEmptyDays.isNotEmpty() && nonEmptyDays.none { it.equals(selectedDay, ignoreCase = true) }) {
            selectedDay = nonEmptyDays.first()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text("Semester Timetables", fontSize = 20.sp, fontWeight = FontWeight.Black)
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val client = vtopClient ?: SessionManager.getSyncClient()
                            if (client == null) {
                                Toast.makeText(context, "Session expired. Please sync first.", Toast.LENGTH_SHORT).show()
                                return@IconButton
                            }
                            if (activeSemId.isBlank()) {
                                Toast.makeText(context, "Select a semester first.", Toast.LENGTH_SHORT).show()
                                return@IconButton
                            }

                            isExporting = true
                            Toast.makeText(context, "Generating Timetable Image...", Toast.LENGTH_SHORT).show()

                            coroutineScope.launch(Dispatchers.Main) {
                                val result = TTExport.exportSemesterTimetable(
                                    context = context,
                                    client = client,
                                    semesterSubId = activeSemId
                                )
                                isExporting = false

                                if (result.isSuccess) {
                                    Toast.makeText(context, "Saved to Downloads folder!", Toast.LENGTH_SHORT).show()
                                    val imageUri = result.getOrNull()
                                    if (imageUri != null) {
                                        try {
                                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(imageUri, "image/png")
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "No app found to open images.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } else {
                                    val error = result.exceptionOrNull()?.message ?: "Unknown error"
                                    Toast.makeText(context, "Export failed: $error", Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        enabled = !isLoadingSem && !isExporting && activeSemId.isNotBlank()
                    ) {
                        if (isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Lucide.ArrowDownToLine,
                                contentDescription = "Export Timetable"
                            )
                        }
                    }

                    IconButton(
                        onClick = { fetchTimetableForSem(activeSemId, forceRefresh = true) },
                        enabled = !isLoadingSem
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Timetable")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (availableSemesters.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 8.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                        .clickable { showSemesterSheet = true }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Lucide.CalendarDays,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = activeSemName.ifBlank { activeSemId },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Icon(
                        imageVector = Lucide.ChevronDown,
                        contentDescription = "Select Semester",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            if (isLoadingSem && timetable == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            } else if (timetable == null || (timetable.registeredCourses.isEmpty() && nonEmptyDays.isEmpty())) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Lucide.CalendarDays,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            text = "No Timetable Available",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Select another semester or tap refresh",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                TabRow(
                    selectedTabIndex = selectedSectionTab,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    containerColor = Color.Transparent,
                    divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) },
                    indicator = { tabPositions ->
                        if (selectedSectionTab < tabPositions.size) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(tabPositions[selectedSectionTab]),
                                color = MaterialTheme.colorScheme.primary,
                                height = 3.dp
                            )
                        }
                    }
                ) {
                    Tab(
                        selected = selectedSectionTab == 0,
                        onClick = { selectedSectionTab = 0 },
                        text = { Text("Schedule", fontSize = 14.sp, fontWeight = if (selectedSectionTab == 0) FontWeight.Bold else FontWeight.Medium) },
                        selectedContentColor = MaterialTheme.colorScheme.onSurface,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Tab(
                        selected = selectedSectionTab == 1,
                        onClick = { selectedSectionTab = 1 },
                        text = {
                            val uniqueCount = timetable.registeredCourses.map { it.courseCode.trim() }.distinct().size
                            Text("Courses ($uniqueCount)", fontSize = 14.sp, fontWeight = if (selectedSectionTab == 1) FontWeight.Bold else FontWeight.Medium)
                        },
                        selectedContentColor = MaterialTheme.colorScheme.onSurface,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (selectedSectionTab == 0) {
                    if (nonEmptyDays.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No scheduled class slots",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        LazyRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(nonEmptyDays) { day ->
                                val isSelected = selectedDay.equals(day, ignoreCase = true)
                                val count = processAndMergeCourses(
                                    timetable.scheduleMap[day].orEmpty(),
                                    mergeLabs
                                ).size
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedDay = day },
                                    label = {
                                        Text(
                                            text = "${day.take(3).uppercase(Locale.ENGLISH)} ($count)",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        containerColor = MaterialTheme.colorScheme.surface,
                                        labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = isSelected,
                                        borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                                        selectedBorderColor = MaterialTheme.colorScheme.primary
                                    )
                                )
                            }
                        }

                        val dayCourses = remember(timetable, selectedDay, mergeLabs) {
                            processAndMergeCourses(timetable.scheduleMap[selectedDay].orEmpty(), mergeLabs)
                        }

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(dayCourses) { course ->
                                SemesterClassCard(
                                    course = course,
                                    onClick = { selectedCourseDetail = course }
                                )
                            }
                        }
                    }
                } else {
                    val groupedCourses = remember(timetable) {
                        timetable.registeredCourses.groupBy { it.courseCode.trim() }.values.toList()
                    }
                    val totalCredits = remember(timetable) {
                        timetable.registeredCourses.sumOf { it.credits }
                    }
                    val sessionsByCode = remember(timetable) {
                        timetable.scheduleMap.values.flatten().groupBy { it.courseCode?.trim().orEmpty() }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(18.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(18.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "REGISTERED COURSES",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                            letterSpacing = 1.sp
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${groupedCourses.size} Courses",
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "TOTAL CREDITS",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                            letterSpacing = 1.sp
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        val crFmt = if (totalCredits % 1.0 == 0.0) totalCredits.toInt().toString() else String.format(Locale.US, "%.1f", totalCredits)
                                        Text(
                                            text = crFmt,
                                            fontSize = 24.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        items(groupedCourses, key = { it.first().courseCode }) { comps ->
                            val code = comps.first().courseCode.trim()
                            RegisteredCourseCard(
                                components = comps,
                                sessions = sessionsByCode[code].orEmpty()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSemesterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val semIdRegex = remember { Regex("(\\d{4})(\\d{2})") }
        fun extractYear(id: String): String {
            val m = semIdRegex.find(id)
            return if (m != null) "${m.groupValues[1]}-${m.groupValues[2]}" else "Other"
        }

        val groupedSemesters = remember(availableSemesters) {
            availableSemesters.groupBy { extractYear(it.id) }.toSortedMap(compareByDescending { it })
        }
        val yearTabs = groupedSemesters.keys.toList()
        var selectedYearTab by remember(activeSemId, yearTabs) {
            mutableStateOf(extractYear(activeSemId).takeIf { yearTabs.contains(it) } ?: yearTabs.firstOrNull() ?: "")
        }

        ModalBottomSheet(
            onDismissRequest = { showSemesterSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.65f)) {
                Text(
                    text = "Select Semester",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 14.dp)
                )

                if (yearTabs.size > 1) {
                    ScrollableTabRow(
                        selectedTabIndex = yearTabs.indexOf(selectedYearTab).coerceAtLeast(0),
                        containerColor = Color.Transparent,
                        edgePadding = 24.dp,
                        divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)) },
                        indicator = { tabPositions ->
                            val idx = yearTabs.indexOf(selectedYearTab).coerceAtLeast(0)
                            if (idx < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    modifier = Modifier.tabIndicatorOffset(tabPositions[idx]),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    ) {
                        yearTabs.forEach { year ->
                            Tab(
                                selected = year == selectedYearTab,
                                onClick = { selectedYearTab = year },
                                text = {
                                    Text(
                                        text = year,
                                        fontWeight = if (year == selectedYearTab) FontWeight.Bold else FontWeight.Medium,
                                        color = if (year == selectedYearTab) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                        }
                    }
                }

                val semestersInYear = groupedSemesters[selectedYearTab] ?: availableSemesters
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(semestersInYear) { option: SemesterOption ->
                        val isSelected = option.id == activeSemId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    activeSemId = option.id
                                    activeSemName = option.name
                                    showSemesterSheet = false
                                }
                                .padding(horizontal = 24.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = option.name,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 15.sp,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedCourseDetail?.let { course ->
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedCourseDetail = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 36.dp)
            ) {
                Text(
                    text = "${course.courseCode} · ${formatCourseTypeLabel(course.courseType)}",
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = course.courseName.ifBlank { course.courseCode },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(20.dp))
                DetailRow(label = "TIME", value = course.mergedTimeSlot)
                DetailRow(label = "SLOT", value = course.mergedSlot)
                DetailRow(label = "VENUE", value = course.venue)
                ExpandableFacultyRow(facultyName = course.faculty, vtopClient = vtopClient)
                DetailRow(label = "CLASS ID", value = course.classId)
            }
        }
    }
}

@Composable
private fun SemesterClassCard(
    course: ProcessedCourse,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = getPremiumSurfaceColor()),
        border = BorderStroke(1.dp, getPremiumBorderColor())
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = course.courseCode,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "· ${formatCourseTypeLabel(course.courseType)}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = course.mergedSlot,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(Modifier.height(6.dp))

            Text(
                text = course.courseName.ifBlank { course.courseCode },
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Lucide.Clock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = course.mergedTimeSlot,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Lucide.MapPin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = course.venue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

private fun sortVtopSlots(slots: Iterable<String>): List<String> {
    val slotRegex = Regex("""^([A-Z]+)(\d+)$""", RegexOption.IGNORE_CASE)
    return slots.distinct().sortedWith(
        compareBy<String>(
            { slot ->
                val prefix = slotRegex.find(slot.trim())?.groupValues?.get(1)?.uppercase(Locale.ENGLISH) ?: slot.trim()
                if (prefix.startsWith("T") && prefix.length > 1) prefix.drop(1) else prefix
            },
            { slot ->
                val prefix = slotRegex.find(slot.trim())?.groupValues?.get(1)?.uppercase(Locale.ENGLISH) ?: ""
                if (prefix.startsWith("T") && prefix.length > 1) 1 else 0
            },
            { slot ->
                slotRegex.find(slot.trim())?.groupValues?.get(2)?.toIntOrNull() ?: Int.MAX_VALUE
            },
            { it.trim() }
        )
    )
}

@Composable
private fun RegisteredCourseCard(
    components: List<TimetableModel.RegisteredCourse>,
    sessions: List<CourseSession>
) {
    val first = components.first()
    val hasMultipleComponents = components.size > 1
    var expanded by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "comp_arrow")

    val totalCredits = components.sumOf { it.credits }
    val crStr = if (totalCredits % 1.0 == 0.0) totalCredits.toInt().toString() else String.format(Locale.US, "%.1f", totalCredits)

    fun buildComponentMeta(comp: TimetableModel.RegisteredCourse): String {
        val matchingSessions = sessions.filter {
            it.courseType.equals(comp.courseType, ignoreCase = true)
        }
        val slotText = sortVtopSlots(
            matchingSessions.mapNotNull { it.slot?.trim()?.takeIf { s -> s.isNotEmpty() } }
        ).joinToString("+")
        val venueText = matchingSessions
            .mapNotNull { it.venue?.trim()?.takeIf { v -> v.isNotEmpty() && v != "N/A" } }
            .distinct()
            .joinToString(", ")
        val facultyText = matchingSessions
            .mapNotNull { it.faculty?.trim()?.takeIf { f -> f.isNotEmpty() && f != "N/A" } }
            .firstOrNull()

        return buildList {
            if (slotText.isNotEmpty()) add(slotText)
            if (venueText.isNotEmpty()) add(venueText)
            if (!facultyText.isNullOrEmpty()) add(facultyText)
        }.joinToString(" · ")
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(
                if (hasMultipleComponents) {
                    Modifier.clickable { expanded = !expanded }
                } else {
                    Modifier
                }
            )
            .animateContentSize(animationSpec = tween(250, easing = FastOutSlowInEasing)),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Lucide.BookOpen,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    Spacer(Modifier.width(12.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = first.courseCode,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Black
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = first.courseName.ifBlank { first.courseCode },
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(2.dp))
                        if (hasMultipleComponents) {
                            Text(
                                text = "${components.size} Components",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        } else {
                            val singleMeta = buildComponentMeta(first)
                            val typeLabel = formatCourseTypeLabel(first.courseType)
                            Text(
                                text = if (singleMeta.isNotEmpty()) "$typeLabel · $singleMeta" else typeLabel,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "$crStr Cr",
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }

                    if (hasMultipleComponents) {
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = if (expanded) "Collapse" else "Expand",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(rotation)
                        )
                    }
                }
            }

            if (hasMultipleComponents && expanded) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f))
                Spacer(Modifier.height(10.dp))

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    components.forEach { comp ->
                        val meta = buildComponentMeta(comp)
                        val compCrStr = if (comp.credits % 1.0 == 0.0) comp.credits.toInt().toString() else String.format(Locale.US, "%.1f", comp.credits)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = formatCourseTypeLabel(comp.courseType),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (meta.isNotEmpty()) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = meta,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            Text(
                                text = "$compCrStr Cr",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}