package com.vtop.config

import android.content.Context
import androidx.compose.runtime.Composable
import com.vtop.network.VtopClient

interface PrivilegedCapabilities {
    val isPrivileged: Boolean

    fun onProfileHexEntered(context: Context, hexCode: String): Boolean = false
    fun onAcademicCalendarExamsCardTapped(context: Context) {}

    @Composable
    fun MoreScreenExtraEntries(
        onOpenAdminTimetables: () -> Unit,
        onOpenProctorDetails: () -> Unit,
        onOpenAdminMarks: () -> Unit = {},
        onOpenAdminGrades: () -> Unit = {},
        onOpenAdminGradeHistory: () -> Unit = {},
        onOpenAdminSyllabus: () -> Unit = {},
        onOpenAdminCurriculum: () -> Unit = {}
    )

    @Composable
    fun AdminTimetablesScreenHost(vtopClient: VtopClient?, onBack: () -> Unit)

    @Composable
    fun ProctorDetailsScreenHost(vtopClient: VtopClient?, onBack: () -> Unit)

    @Composable
    fun AdminMarksScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        onBack()
    }

    @Composable
    fun AdminGradesScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        onBack()
    }

    @Composable
    fun AdminGradeHistoryScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        onBack()
    }

    @Composable
    fun AdminCourseSyllabusScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        onBack()
    }

    @Composable
    fun AdminCurriculumScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        onBack()
    }

    fun init(context: Context) {}

    fun onProfileHeroCardTapped(context: Context) {}
}