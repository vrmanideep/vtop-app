package com.vtop.ui.screens.main

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Award
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.Fingerprint
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Users
import com.vtop.config.CapabilitiesProvider

@Composable
fun MoreScreen(
    onOpenFaculty: () -> Unit,
    onOpenCoursePage: () -> Unit,
    onOpenGradeView: () -> Unit,
    onOpenSemesterTimetable: () -> Unit,
    onOpenBiometricLog: () -> Unit,
    onOpenAdminTimetables: () -> Unit = {},
    onOpenProctorDetails: () -> Unit = {},
    onOpenAdminMarks: () -> Unit = {},
    onOpenAdminGrades: () -> Unit = {},
    onOpenAdminGradeHistory: () -> Unit = {},
    onOpenAdminSyllabus: () -> Unit = {},
    onOpenAdminCurriculum: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 96.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        MoreFeatureCard(
            title = "Faculty Directory",
            subtitle = "Search cabins, emails & departments",
            icon = Lucide.Users,
            onClick = onOpenFaculty
        )
        MoreFeatureCard(
            title = "Course Page",
            subtitle = "Syllabus, lecture topics & reference materials",
            icon = Lucide.BookOpen,
            onClick = onOpenCoursePage
        )
        MoreFeatureCard(
            title = "Grade View",
            subtitle = "Semester-wise grades, SGPA & grade ranges",
            icon = Lucide.Award,
            onClick = onOpenGradeView
        )
        MoreFeatureCard(
            title = "Semester Timetables",
            subtitle = "View schedules & registered courses by semester",
            icon = Lucide.CalendarDays,
            onClick = onOpenSemesterTimetable
        )
        MoreFeatureCard(
            title = "Biometric Log",
            subtitle = "View daily hostel & campus biometric punches",
            icon = Lucide.Fingerprint,
            onClick = onOpenBiometricLog
        )
        CapabilitiesProvider.MoreScreenExtraEntries(
            onOpenAdminTimetables = onOpenAdminTimetables,
            onOpenProctorDetails = onOpenProctorDetails,
            onOpenAdminMarks = onOpenAdminMarks,
            onOpenAdminGrades = onOpenAdminGrades,
            onOpenAdminGradeHistory = onOpenAdminGradeHistory,
            onOpenAdminSyllabus = onOpenAdminSyllabus,
            onOpenAdminCurriculum = onOpenAdminCurriculum
        )
    }
}

@Composable
fun MoreFeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.1f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowForwardIos,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}