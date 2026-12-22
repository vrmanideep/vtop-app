package com.vtop.ui.screens.main

import android.annotation.SuppressLint
import android.widget.Toast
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
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.composables.icons.lucide.*
import com.vtop.core.ExamsRepository
import com.vtop.core.SessionManager
import com.vtop.logic.ExamScheduleParser
import com.vtop.models.ExamScheduleModel
import com.vtop.models.SemesterOption
import com.vtop.ui.components.InlineSemesterPicker
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.*
import kotlin.time.Duration.Companion.minutes

private fun getSafeStartTime(exam: ExamScheduleModel): String {
    val eTime = exam.examTime.trim()
    if (eTime.isNotBlank() && eTime != "-") return eTime.split("-")[0].trim()
    val rTime = exam.reportingTime.trim()
    if (rTime.isNotBlank() && rTime != "-") return rTime.split("-")[0].trim()
    return "TBC"
}

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("NewApi")
@Composable
fun Exams(exams: List<ExamScheduleModel>) {
    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Exams_Screen")
    }

    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val globalSem = remember { Vault.getSelectedSemester(context) }
    val globalSemId = globalSem[0] ?: ""
    val globalSemName = globalSem[1] ?: ""
    val availableSemesters = remember { Vault.getSemesterOptions(context) }

    var activeSemId by remember { mutableStateOf(globalSemId) }
    var activeSemName by remember { mutableStateOf(globalSemName) }
    var isLoadingSem by remember { mutableStateOf(false) }
    var semCacheVersion by remember { mutableIntStateOf(0) }

    val displayedExams = remember(exams, activeSemId, semCacheVersion) {
        if (activeSemId == globalSemId) exams
        else Vault.getExamScheduleForSem(context, activeSemId)
    }

    fun fetchExamsForSem(semId: String, forceRefresh: Boolean) {
        if (semId == globalSemId && !forceRefresh) return
        val cached = Vault.getExamScheduleForSem(context, semId)
        if (!forceRefresh && cached.isNotEmpty()) {
            semCacheVersion++
            return
        }

        val client = SessionManager.getSyncClient()
        if (client == null) {
            Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
            return
        }

        isLoadingSem = true
        coroutineScope.launch(Dispatchers.IO) {
            try {
                val html = client.fetchExamScheduleRawHtml(semId, null)
                val parsed = if (!html.isNullOrBlank()) ExamScheduleParser.parse(html) else emptyList()
                if (semId == globalSemId) {
                    ExamsRepository.update(context, parsed)
                } else {
                    Vault.saveExamScheduleForSem(context, semId, parsed)
                }
                withContext(Dispatchers.Main) {
                    semCacheVersion++
                    isLoadingSem = false
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    isLoadingSem = false
                    Toast.makeText(context, e.message ?: "Failed to load exams", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    var selectedExam by remember { mutableStateOf<ExamScheduleModel?>(null) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    if (displayedExams.isEmpty()) {
        val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(screenHeight)
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 96.dp, bottom = 92.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            InlineSemesterPicker(
                selectedSemId = activeSemId,
                selectedSemName = activeSemName,
                availableSemesters = availableSemesters,
                isLoading = isLoadingSem,
                onSemesterSelected = { opt ->
                    activeSemId = opt.id
                    activeSemName = opt.name
                    fetchExamsForSem(opt.id, forceRefresh = false)
                },
                onRefreshClick = { fetchExamsForSem(activeSemId, forceRefresh = true) },
                modifier = Modifier.padding(horizontal = 20.dp)
            )

            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                if (isLoadingSem) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            Lucide.CalendarDays,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier.size(64.dp)
                        )
                        Spacer(Modifier.height(16.dp))
                        Text(
                            "No Exams data available",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Pull down or tap refresh to load",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        return
    }

    ExamListScreen(
        exams = displayedExams,
        selectedSemId = activeSemId,
        selectedSemName = activeSemName,
        availableSemesters = availableSemesters,
        isLoadingSem = isLoadingSem,
        onSemesterSelected = { opt ->
            activeSemId = opt.id
            activeSemName = opt.name
            fetchExamsForSem(opt.id, forceRefresh = false)
        },
        onRefreshSem = { fetchExamsForSem(activeSemId, forceRefresh = true) },
        onExamClick = { selectedExam = it }
    )

    if (selectedExam != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedExam = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            ExamBottomSheetContent(exam = selectedExam!!)
        }
    }
}

@Composable
private fun ExamListScreen(
    exams: List<ExamScheduleModel>,
    selectedSemId: String,
    selectedSemName: String,
    availableSemesters: List<SemesterOption>,
    isLoadingSem: Boolean,
    onSemesterSelected: (SemesterOption) -> Unit,
    onRefreshSem: () -> Unit,
    onExamClick: (ExamScheduleModel) -> Unit
) {
    val sdfFull = remember { SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.ENGLISH) }
    var currentTime by remember { mutableStateOf(Date()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            currentTime = Date()
            while (true) {
                delay(1.minutes)
                currentTime = Date()
            }
        }
    }

    val nextExam = remember(exams, currentTime) {
        exams.filter { it.examDate.isNotBlank() && it.examDate != "-" }
            .mapNotNull { exam ->
                try {
                    val safeTime = getSafeStartTime(exam)
                    val parseableTime = if (safeTime == "TBC") "11:59 PM" else safeTime
                    val date = sdfFull.parse("${exam.examDate} $parseableTime")

                    if (date != null && date.after(currentTime)) Pair(exam, date) else null
                } catch (_: Exception) {
                    null
                }
            }.minByOrNull { it.second }?.first
    }

    val clashingExams = remember(exams) {
        exams.asSequence()
            .filter {
                it.examDate.isNotBlank() &&
                        it.examDate != "-" &&
                        getSafeStartTime(it) != "12:00 AM" &&
                        getSafeStartTime(it) != "TBC"
            }
            .groupBy { "${it.examDate} ${getSafeStartTime(it)}" }
            .filter { it.value.size > 1 }
            .flatMap { it.value }
            .toSet()
    }

    val coreFilters = listOf("All")
    val dynamicFilters = remember(exams) { (coreFilters + exams.map { it.examType }).distinct() }
    var selectedFilter by remember { mutableStateOf("All") }

    val filteredExams = remember(exams, selectedFilter) {
        if (selectedFilter == "All") exams
        else exams.filter { it.examType.replace("-", " ").contains(selectedFilter.replace("-", " "), true) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(top = 96.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            InlineSemesterPicker(
                selectedSemId = selectedSemId,
                selectedSemName = selectedSemName,
                availableSemesters = availableSemesters,
                isLoading = isLoadingSem,
                onSemesterSelected = onSemesterSelected,
                onRefreshClick = onRefreshSem,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(dynamicFilters) { filter ->
                    val isSelected = selectedFilter == filter
                    FilterChip(
                        selected = isSelected,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = filter,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = Color.Transparent,
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = isSelected,
                            borderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            selectedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                        )
                    )
                }
            }
        }

        if (filteredExams.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 60.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Lucide.CalendarDays,
                        null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(64.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "No exams found",
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        } else {
            if (selectedFilter == "All") {
                if (nextExam != null) {
                    item {
                        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                            NextUpCard(
                                exam = nextExam,
                                currentTime = currentTime,
                                onClick = { onExamClick(nextExam) }
                            )
                        }
                    }
                }

                val groupedExams = filteredExams.groupBy { it.examType.ifBlank { "Other" } }
                groupedExams.forEach { (examType, examsInGroup) ->
                    item(key = "sep_$examType") {
                        ExamTypeSeparator(
                            examType = examType,
                            modifier = Modifier.padding(horizontal = 20.dp)
                        )
                    }
                    items(examsInGroup) { exam ->
                        val urgencyColor = remember(exam, currentTime) {
                            computeUrgencyColor(exam, currentTime, sdfFull)
                        }

                        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                            StandardExamCard(
                                exam = exam,
                                urgencyColor = urgencyColor,
                                isClashing = clashingExams.contains(exam),
                                onClick = { onExamClick(exam) }
                            )
                        }
                    }
                }
            } else {
                items(filteredExams) { exam ->
                    val urgencyColor = remember(exam, currentTime) {
                        computeUrgencyColor(exam, currentTime, sdfFull)
                    }

                    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                        StandardExamCard(
                            exam = exam,
                            urgencyColor = urgencyColor,
                            isClashing = clashingExams.contains(exam),
                            onClick = { onExamClick(exam) }
                        )
                    }
                }
            }
        }
    }
}

private fun computeUrgencyColor(
    exam: ExamScheduleModel,
    currentTime: Date,
    sdfFull: SimpleDateFormat
): Color {
    val hasValidDate = exam.examDate.isNotBlank() && exam.examDate != "-"
    if (!hasValidDate) return Color.Transparent

    val targetDate = try {
        val safeTime = getSafeStartTime(exam)
        val parseableTime = if (safeTime == "TBC") "11:59 PM" else safeTime
        sdfFull.parse("${exam.examDate} $parseableTime")
    } catch (_: Exception) {
        null
    }

    if (targetDate == null || targetDate.before(currentTime)) return Color.Transparent

    val diffDays = ((targetDate.time - currentTime.time) / (1000 * 60 * 60 * 24)).toInt()
    return when {
        diffDays <= 3 -> Color(0xFFF59E0B) // Amber
        diffDays <= 7 -> Color(0xFF60A5FA) // Blue
        else -> Color.Transparent
    }
}

@Composable
private fun ExamTypeSeparator(examType: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = examType.uppercase(Locale.ENGLISH),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = 1.5.sp
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
        )
    }
}

@Composable
private fun NextUpCard(exam: ExamScheduleModel, currentTime: Date, onClick: () -> Unit) {
    val sdfFull = remember { SimpleDateFormat("dd-MMM-yyyy hh:mm a", Locale.ENGLISH) }
    val targetDate = remember(exam) {
        try {
            sdfFull.parse("${exam.examDate} ${getSafeStartTime(exam)}")
        } catch (_: Exception) {
            Date()
        }
    } ?: Date()
    val diffMs = maxOf(0L, targetDate.time - currentTime.time)
    val days = diffMs / (1000 * 60 * 60 * 24)
    val hours = (diffMs % (1000 * 60 * 60 * 24)) / (1000 * 60 * 60)
    val mins = (diffMs % (1000 * 60 * 60)) / (1000 * 60)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
            .background(
                Brush.linearGradient(
                    colors = listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), Color.Transparent)
                )
            )
            .border(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "NEXT UP • ${exam.examType} • ${exam.courseCode}".uppercase(Locale.ENGLISH),
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.sp
                )
                Text(
                    text = exam.courseTitle,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // 3 equal countdown boxes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NextUpCountdownBox(
                    value = days.toString().padStart(2, '0'),
                    label = "DAYS",
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                NextUpCountdownBox(
                    value = hours.toString().padStart(2, '0'),
                    label = "HRS",
                    valueColor = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                NextUpCountdownBox(
                    value = mins.toString().padStart(2, '0'),
                    label = "MINS",
                    valueColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f))

            NextUpExamDetailsGrid(exam)
        }
    }
}

@Composable
private fun NextUpCountdownBox(
    value: String,
    label: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f), RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            color = valueColor,
            fontSize = 16.sp,
            fontWeight = FontWeight.Black,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun NextUpExamDetailsGrid(exam: ExamScheduleModel) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            NextUpDetailBlock(label = "DATE", value = exam.examDate, modifier = Modifier.weight(1f))
            NextUpDetailBlock(
                label = "TIME",
                value = exam.examTime.ifBlank { getSafeStartTime(exam) },
                modifier = Modifier.weight(1f)
            )
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            NextUpDetailBlock(label = "VENUE", value = exam.venue, modifier = Modifier.weight(1f))
            NextUpDetailBlock(
                label = "SEAT",
                value = "${exam.seatLocation} (${exam.seatNumber})",
                valueColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun NextUpDetailBlock(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun StandardExamCard(
    exam: ExamScheduleModel,
    urgencyColor: Color,
    isClashing: Boolean,
    onClick: () -> Unit
) {
    val barColor = if (isClashing) Color(0xFF60A5FA) else urgencyColor

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(4.dp)
                    .background(barColor)
            )
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${exam.examType} • ${exam.courseCode}".uppercase(Locale.ENGLISH),
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = exam.courseTitle,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Black,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (isClashing) {
                        Row(
                            modifier = Modifier
                                .border(1.dp, Color(0xFF60A5FA).copy(alpha = 0.85f), CircleShape)
                                .background(Color(0xFF60A5FA).copy(alpha = 0.14f), CircleShape)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Lucide.TriangleAlert,
                                contentDescription = null,
                                tint = Color(0xFF60A5FA),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "CLASH",
                                color = Color(0xFF60A5FA),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    } else {
                        Icon(
                            Lucide.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))

                ExamDetailsGrid(exam)
            }
        }
    }
}

@Composable
private fun ExamDetailsGrid(exam: ExamScheduleModel) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(modifier = Modifier.fillMaxWidth()) {
            DetailBlock(label = "DATE", value = exam.examDate, modifier = Modifier.weight(1f))
            DetailBlock(label = "TIME", value = getSafeStartTime(exam), modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            DetailBlock(label = "VENUE", value = exam.venue, modifier = Modifier.weight(1f))
            DetailBlock(
                label = "SEAT",
                value = "${exam.seatLocation} (${exam.seatNumber})",
                valueColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DetailBlock(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = valueColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
        )
    }
}

@Composable
private fun ExamBottomSheetContent(exam: ExamScheduleModel) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = exam.examType,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = exam.courseTitle,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 22.sp,
            fontWeight = FontWeight.Black
        )

        HorizontalDivider(
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f),
            modifier = Modifier.padding(vertical = 8.dp)
        )

        val details = listOf(
            "Course Code" to exam.courseCode,
            "Course Type" to exam.courseType,
            "Class ID" to exam.classId,
            "Reporting Time" to exam.reportingTime,
            "Exam Date" to exam.examDate,
            "Exam Time" to exam.examTime,
            "Venue" to exam.venue
        )

        details.forEach { (label, value) ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                Text(
                    value,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        Card(
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Seat Location",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Seat No: ${exam.seatNumber}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                }
                Text(
                    text = exam.seatLocation,
                    color = Color(0xFF4ADE80),
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Black
                )
            }
        }
    }
}