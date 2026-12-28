package com.vtop.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.ChevronDown
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.RefreshCw
import com.vtop.models.SemesterOption

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InlineSemesterPicker(
    selectedSemId: String,
    selectedSemName: String,
    availableSemesters: List<SemesterOption>,
    isLoading: Boolean,
    onSemesterSelected: (SemesterOption) -> Unit,
    onRefreshClick: () -> Unit,
    modifier: Modifier = Modifier,
    showRefreshButton: Boolean = true
) {
    var showSheet by remember { mutableStateOf(false) }
    val hasSemesters = availableSemesters.isNotEmpty()

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .clickable(enabled = hasSemesters && !isLoading) { showSheet = true }
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                        text = selectedSemName.ifBlank { selectedSemId.ifBlank { "Current Semester" } },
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

            if (showRefreshButton) {
                Spacer(Modifier.width(10.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)),
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !isLoading) { onRefreshClick() }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else {
                            Icon(
                                imageVector = Lucide.RefreshCw,
                                contentDescription = "Reload Semester",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        if (isLoading) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp)),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
            )
        }
    }

    if (showSheet && hasSemesters) {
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
        var selectedYearTab by remember(selectedSemId, yearTabs) {
            mutableStateOf(extractYear(selectedSemId).takeIf { yearTabs.contains(it) } ?: yearTabs.firstOrNull() ?: "")
        }

        ModalBottomSheet(
            onDismissRequest = { showSheet = false },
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

                val semsInYear = groupedSemesters[selectedYearTab] ?: availableSemesters
                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(semsInYear) { option ->
                        val isSelected = option.id == selectedSemId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSemesterSelected(option)
                                    showSheet = false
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
                                    imageVector = Lucide.Check,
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
}