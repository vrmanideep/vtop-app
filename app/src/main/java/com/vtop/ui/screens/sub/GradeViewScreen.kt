@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.composables.icons.lucide.Award
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.Calculator
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import com.vtop.core.SessionManager
import com.vtop.logic.GradeViewParser
import com.vtop.logic.SemGradeViewItem
import com.vtop.models.GradeHistoryItem
import com.vtop.models.SemesterOption
import com.vtop.network.VtopClient
import com.vtop.ui.screens.main.GradeDetailSubView
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private fun gradeBadgeColor(grade: String): Color {
    return when (grade.trim().uppercase(Locale.ENGLISH)) {
        "S" -> Color(0xFFA855F7) // Purple
        "A" -> Color(0xFF4ADE80) // Green
        "B" -> Color(0xFF60A5FA) // Blue
        "C" -> Color(0xFF2DD4BF) // Teal
        "D" -> Color(0xFFFBBF24) // Amber
        "E" -> Color(0xFFF97316) // Orange
        "F", "N" -> Color(0xFFF87171) // Red
        else -> Color.Gray
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GradeViewScreen(
    vtopClient: VtopClient?,
    onBack: () -> Unit
) {
    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Grade_View_Screen")
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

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
    var semCacheVersion by remember { mutableIntStateOf(0) }
    var showSemesterSheet by remember { mutableStateOf(false) }
    var selectedDetailItem by remember { mutableStateOf<SemGradeViewItem?>(null) }

    val gradeItems = remember(activeSemId, semCacheVersion) {
        GradeViewParser.fromJson(Vault.getGradeViewRawForSem(context, activeSemId), context)
    }

    fun fetchGradesForSem(semId: String, forceRefresh: Boolean) {
        val cached = GradeViewParser.fromJson(Vault.getGradeViewRawForSem(context, semId), context)
        if (!forceRefresh && cached.isNotEmpty()) {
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
                val html = client.fetchGradesRawHtml(semId, null)
                val parsed = if (!html.isNullOrBlank()) GradeViewParser.parse(html, context) else emptyList()
                Vault.saveGradeViewRawForSem(context, semId, GradeViewParser.toJson(parsed))
                withContext(Dispatchers.Main) {
                    semCacheVersion++
                    isLoadingSem = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoadingSem = false
                    Toast.makeText(context, e.message ?: "Failed to load grades", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(activeSemId) {
        if (activeSemId.isNotBlank()) {
            fetchGradesForSem(activeSemId, forceRefresh = false)
        }
    }

    val sgpaStats = remember(gradeItems) {
        GradeViewParser.calculateSgpa(gradeItems)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text("Grade View", fontSize = 20.sp, fontWeight = FontWeight.Black)
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack, modifier = Modifier.padding(start = 4.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { fetchGradesForSem(activeSemId, forceRefresh = true) },
                            enabled = !isLoadingSem
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Grades")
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

                if (isLoadingSem && gradeItems.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else if (gradeItems.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = Lucide.Award,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(64.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                text = "No Grades Published",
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
                    val (sgpa, countedCr, totalCr) = sgpaStats

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = "SEMESTER GPA (SGPA)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                            letterSpacing = 1.sp
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = if (countedCr > 0.0) String.format(Locale.US, "%.2f", sgpa) else "-",
                                            fontSize = 36.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "SUMMARY",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                                            letterSpacing = 1.sp
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        val crText = if (totalCr > 0.0) {
                                            val crFmt = if (totalCr % 1.0 == 0.0) totalCr.toInt().toString() else String.format(Locale.US, "%.1f", totalCr)
                                            "$crFmt Credits · "
                                        } else ""
                                        Text(
                                            text = "$crText${gradeItems.size} Courses",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                }
                            }
                        }

                        items(gradeItems, key = { "${it.courseCode}_${it.courseType}" }) { item ->
                            val gColor = gradeBadgeColor(item.grade)
                            val isLabOrProject = item.courseType.contains("Lab", true) || item.courseType.contains("Project", true)
                            val crPrefix = if (item.credits > 0.0) {
                                val crStr = if (item.credits % 1.0 == 0.0) item.credits.toInt().toString() else String.format(Locale.US, "%.1f", item.credits)
                                " • $crStr Credits"
                            } else ""
                            val totalTag = if (item.grandTotal.isNotBlank() && item.grandTotal != "-") " • ${item.grandTotal}/100" else ""

                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable(enabled = item.detailCourseId.isNotBlank()) {
                                        selectedDetailItem = item
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.08f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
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
                                                imageVector = if (isLabOrProject) Lucide.Calculator else Lucide.BookOpen,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Spacer(Modifier.width(12.dp))

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.courseTitle.ifBlank { item.courseCode },
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = "${item.courseCode}$crPrefix$totalTag (${item.gradingType})",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(gColor.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                                .border(1.5.dp, gColor.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                                                .size(42.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = item.grade,
                                                color = gColor,
                                                fontSize = 18.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        if (item.detailCourseId.isNotBlank()) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                contentDescription = "View Grade Details",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                                modifier = Modifier.size(20.dp)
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

        // Reuse the full Bell Curve + Range of Grades + Assessment Breakdown SubView
        AnimatedVisibility(
            visible = selectedDetailItem != null,
            enter = fadeIn(tween(150)) + slideInVertically(tween(300)) { it / 8 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(300)) { it / 8 },
            modifier = Modifier.fillMaxSize().zIndex(50f)
        ) {
            selectedDetailItem?.let { detail ->
                val crStr = if (detail.credits > 0.0) {
                    if (detail.credits % 1.0 == 0.0) detail.credits.toInt().toString() else String.format(Locale.US, "%.1f", detail.credits)
                } else "-"

                GradeDetailSubView(
                    course = GradeHistoryItem(
                        courseCode = detail.courseCode,
                        courseTitle = detail.courseTitle,
                        courseType = detail.courseType,
                        credits = crStr,
                        grade = detail.grade,
                        examMonth = activeSemName,
                        courseDistribution = ""
                    ),
                    historyData = emptyList(),
                    onBack = { selectedDetailItem = null },
                    directSemId = activeSemId,
                    directSemName = activeSemName,
                    directCourseId = detail.detailCourseId
                )
            }
        }
    }
}