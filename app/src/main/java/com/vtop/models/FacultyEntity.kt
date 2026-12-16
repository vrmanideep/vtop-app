package com.vtop.models

data class FacultyOpenHour(val day: String, val time: String)

data class FacultyEntity(
    val id: Int,
    val name: String,
    val designation: String?,
    val email: String?,
    val office: String?,
    val department: String?,
    val subDepartment: String?,
    val research: String?,
    val image: String?,
    val openHours: List<FacultyOpenHour>? = null,
    val school: String? = null,
    val mobileNumber: String? = null,
    val intercom: String? = null,
    val cachedAt: Long = 0L
)