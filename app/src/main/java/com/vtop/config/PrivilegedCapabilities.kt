package com.vtop.config

import androidx.compose.runtime.Composable
import com.vtop.network.VtopClient

interface PrivilegedCapabilities {
    val isPrivileged: Boolean

    @Composable
    fun MoreScreenExtraEntries(
        onOpenAdminTimetables: () -> Unit,
        onOpenProctorDetails: () -> Unit = {}
    )

    @Composable
    fun AdminTimetablesScreenHost(vtopClient: VtopClient?, onBack: () -> Unit)

    @Composable
    fun ProctorDetailsScreenHost(vtopClient: VtopClient?, onBack: () -> Unit)
}