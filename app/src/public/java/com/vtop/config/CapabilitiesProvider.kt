package com.vtop.config

import androidx.compose.runtime.Composable
import com.vtop.network.VtopClient

object CapabilitiesProvider : PrivilegedCapabilities {
    override val isPrivileged: Boolean = false

    @Composable
    override fun MoreScreenExtraEntries(
        onOpenAdminTimetables: () -> Unit,
        onOpenProctorDetails: () -> Unit,
        onOpenAdminMarks: () -> Unit,
        onOpenAdminGrades: () -> Unit,
        onOpenAdminGradeHistory: () -> Unit,
        onOpenAdminSyllabus: () -> Unit,
        onOpenAdminCurriculum: () -> Unit
    ) {
        // No-op in public APK
    }

    @Composable
    override fun AdminTimetablesScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        // No-op in public APK
    }

    @Composable
    override fun ProctorDetailsScreenHost(vtopClient: VtopClient?, onBack: () -> Unit) {
        // No-op in public APK
    }
}