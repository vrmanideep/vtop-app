@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.vtop.core.FacultyStorage
import com.vtop.models.FacultyEntity
import com.vtop.logic.FacultyDetails
import com.vtop.logic.FacultyMemoryCache
import com.vtop.logic.FacultyScraper
import com.vtop.network.VtopClient
import com.vtop.utils.AnalyticsManager
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun premiumSurfaceColor(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color(0xFF141414) else Color(0xFFFFFFFF)

@Composable
fun premiumBorderColor(): Color = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.08f)

fun getShortDept(dept: String?): String {
    if (dept.isNullOrBlank()) return ""
    val d = dept.lowercase().replace("&", "and").replace(Regex("\\s+"), " ")
    return when {
        d.contains("computer science") || d.contains("scope") -> "SCOPE"
        d.contains("electronics") || d.contains("sense") -> "SENSE"
        d.contains("mechanical") || d.contains("smec") -> "SMEC"
        d.contains("advanced science") || d.contains("sas") -> "SAS"
        d.contains("social science") || d.contains("humanities") || d.contains("vish") -> "VISH"
        d.contains("law") || d.contains("vsl") -> "VSL"
        d.contains("business") || d.contains("vsb") -> "VSB"
        d.contains("bio science") || d.contains("technology") || d.contains("sbst") -> "SBST"
        else -> dept.trim()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterialApi::class)
@Composable
fun FacultyScreen(
    vtopClient: VtopClient,
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isDevOptionsEnabled = remember { com.vtop.utils.CourseFileManager.isDevOptionsEnabled(context) }
    var facultyList by remember { mutableStateOf(emptyList<FacultyEntity>()) }
    var refreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun refreshFacultyList() {
        if (refreshing) return
        scope.launch {
            refreshing = true
            errorMessage = null
            FacultyMemoryCache.cache.clear()
            try {
                val freshData = FacultyScraper.download(vtopClient)
                FacultyStorage.saveFaculty(context, freshData)
                facultyList = FacultyStorage.loadFaculty(context)
                com.vtop.core.AllRepo.rebuild(context)
            } catch (_: Exception) {
                errorMessage = "Network error: Unable to fetch data."
            } finally {
                refreshing = false
            }
        }
    }

    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Faculty_Screen")
        facultyList = FacultyStorage.loadFaculty(context)
    }

    BackHandler { onBack() }

    val pullRefreshState = rememberPullRefreshState(
        refreshing = refreshing,
        onRefresh = { refreshFacultyList() }
    )

    var searchQuery by remember { mutableStateOf("") }
    var expandedId by remember { mutableStateOf<Int?>(null) }
    var expandedFacultyImage by remember { mutableStateOf<FacultyEntity?>(null) }
    var selectedSchool by remember { mutableStateOf("All") }

    val schools = remember(facultyList) {
        listOf("All") + facultyList.mapNotNull {
            val dept = getShortDept(it.department)
            if (dept.isNotBlank() && !dept.startsWith("Department of", ignoreCase = true)) dept else null
        }.distinct().sorted()
    }

    val filteredList = remember(searchQuery, selectedSchool, facultyList) {
        facultyList.filter { faculty ->
            val matchesSearch = if (searchQuery.isBlank()) true else {
                faculty.name.contains(searchQuery, true) ||
                        faculty.department?.contains(searchQuery, true) == true ||
                        faculty.office?.contains(searchQuery, true) == true ||
                        faculty.email?.contains(searchQuery, true) == true ||
                        faculty.id.toString().contains(searchQuery)
            }
            val matchesSchool = if (selectedSchool == "All") true else getShortDept(faculty.department) == selectedSchool
            matchesSearch && matchesSchool
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Faculty") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                actions = {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.padding(end = 16.dp).size(24.dp), strokeWidth = 2.dp)
                    } else {
                        IconButton(onClick = { refreshFacultyList() }) {
                            Icon(Icons.Default.Refresh, "Refresh")
                        }
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            OutlinedTextField(
                value = searchQuery, onValueChange = { searchQuery = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search faculty") },
                leadingIcon = { Icon(Icons.Default.Search, null) },
                shape = RoundedCornerShape(12.dp), singleLine = true
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
            ) {
                items(schools) { school ->
                    val isSelected = selectedSchool == school
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .border(1.dp, if (isSelected) Color.Transparent else MaterialTheme.colorScheme.outline.copy(alpha = 0.2f), RoundedCornerShape(20.dp))
                            .clickable { selectedSchool = school }
                            .padding(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        Text(school, color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pullRefresh(pullRefreshState)
            ) {
                if (facultyList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Icon(Icons.Outlined.CloudOff, null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                            Spacer(Modifier.height(16.dp))
                            Text(text = errorMessage ?: "No faculty data found.\nPull down or tap refresh to download offline cache.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                            if (errorMessage != null) {
                                Spacer(Modifier.height(16.dp))
                                Button(onClick = { refreshFacultyList() }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)) {
                                    Text("Retry")
                                }
                            }
                        }
                    }
                } else if (filteredList.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("No matches found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxSize()) {
                        items(filteredList, key = { it.id }) { faculty ->
                            FacultyCard(
                                faculty = faculty,
                                vtopClient = vtopClient,
                                isExpanded = expandedId == faculty.id,
                                showEmpId = isDevOptionsEnabled,
                                onClick = { expandedId = if (expandedId == faculty.id) null else faculty.id },
                                onImageClick = { expandedFacultyImage = it },
                                onSearchCabin = { cabin ->
                                    searchQuery = cabin
                                    selectedSchool = "All"
                                }
                            )
                        }
                    }
                }

                PullRefreshIndicator(
                    refreshing = refreshing,
                    state = pullRefreshState,
                    modifier = Modifier.align(Alignment.TopCenter),
                    backgroundColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.primary
                )
            }
        }
    }

    if (expandedFacultyImage != null) {
        val faculty = expandedFacultyImage!!
        var offsetY by remember { mutableFloatStateOf(0f) }
        var isDismissing by remember { mutableStateOf(false) }
        val animatedOffsetY by animateFloatAsState(targetValue = if (isDismissing) 1500f else offsetY, animationSpec = spring(stiffness = Spring.StiffnessLow), label = "swipe")

        LaunchedEffect(animatedOffsetY) { if (isDismissing && animatedOffsetY > 800f) expandedFacultyImage = null }

        Dialog(onDismissRequest = { isDismissing = true }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = (0.7f - (abs(offsetY) / 1000f)).coerceIn(0f, 0.7f))).clickable { isDismissing = true }, contentAlignment = Alignment.Center) {
                Card(
                    shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth(0.75f).aspectRatio(1f).offset { IntOffset(0, animatedOffsetY.roundToInt()) }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(onDragEnd = { if (offsetY > 200f || offsetY < -200f) isDismissing = true else offsetY = 0f }, onDragCancel = { offsetY = 0f }) { change, dragAmount -> change.consume(); offsetY += dragAmount }
                        }.clickable(enabled = false) {}
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (faculty.image.isNullOrBlank()) {
                            Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f), modifier = Modifier.fillMaxSize().padding(32.dp))
                        } else {
                            AsyncImage(model = faculty.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                        Column(modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().background(Color.Black.copy(alpha = 0.5f)).padding(16.dp)) {
                            Text(faculty.name, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val shortDept = getShortDept(faculty.department)
                            if (shortDept.isNotBlank()) Text(shortDept, color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FacultyCard(
    faculty: FacultyEntity,
    vtopClient: VtopClient,
    isExpanded: Boolean,
    showEmpId: Boolean = false,
    onClick: () -> Unit,
    onImageClick: (FacultyEntity) -> Unit,
    onSearchCabin: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var details by remember { mutableStateOf<FacultyDetails?>(null) }
    var isLoadingDetails by remember { mutableStateOf(false) }
    var fetchFailed by remember { mutableStateOf(false) }

    LaunchedEffect(isExpanded) {
        if (isExpanded && details?.openHours.isNullOrEmpty()) {
            fetchFailed = false
            isLoadingDetails = true

            val fetchedDetails = FacultyScraper.fetchDetails(vtopClient, faculty.id)

            if (fetchedDetails == null) {
                fetchFailed = true
            } else {
                details = FacultyDetails(
                    email = faculty.email ?: fetchedDetails.email,
                    office = faculty.office ?: fetchedDetails.office,
                    research = faculty.research ?: fetchedDetails.research,
                    openHours = fetchedDetails.openHours
                )
            }
            isLoadingDetails = false
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() }.animateContentSize(),
        colors = CardDefaults.cardColors(containerColor = premiumSurfaceColor()),
        border = BorderStroke(1.dp, premiumBorderColor())
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable { onImageClick(faculty) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    if (!faculty.image.isNullOrBlank()) AsyncImage(model = faculty.image, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(faculty.name, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.onSurface)
                    val designation = faculty.designation ?: ""
                    if (designation.isNotBlank()) Text(designation, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp))
                    val shortSchool = getShortDept(faculty.department)
                    if (shortSchool.isNotBlank() || showEmpId) {
                        Row(
                            modifier = Modifier.padding(top = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (shortSchool.isNotBlank()) {
                                Box(modifier = Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                                    Text(shortSchool, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (showEmpId) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Emp ID", faculty.id.toString()))
                                            Toast.makeText(context, "Copied: ${faculty.id}", Toast.LENGTH_SHORT).show()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text("ID: ${faculty.id}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            if (isExpanded) {
                Spacer(Modifier.height(16.dp))
                if (isLoadingDetails) {
                    Box(modifier = Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else if (fetchFailed) {
                    Text(
                        text = "Sync failed, refresh to sync.",
                        color = MaterialTheme.colorScheme.error,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                    )
                } else {
                    val rawOffice = details?.office ?: "N/A"
                    val formattedOffice = rawOffice.replace(";", "-")
                    val hasValidOffice = rawOffice != "N/A" && rawOffice.isNotBlank()
                    val safeEmail = details?.email ?: "N/A"
                    val hasValidEmail = safeEmail != "N/A" && safeEmail.contains("@")

                    // Cabin / Office row (tap to filter faculty sharing this cabin/block)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.LocationOn, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = formattedOffice,
                                fontSize = 14.sp,
                                color = if (hasValidOffice) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasValidOffice) {
                            IconButton(onClick = {
                                val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Cabin", formattedOffice)
                                clipboardManager.setPrimaryClip(clip)
                                Toast.makeText(context, "Copied: $formattedOffice", Toast.LENGTH_SHORT).show()
                            }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))

                    // Email row (tap to launch mailto:)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = hasValidEmail) {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$safeEmail".toUri()))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                    }
                                }
                                .padding(vertical = 4.dp)
                        ) {
                            Icon(Icons.Outlined.Email, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = safeEmail,
                                fontSize = 14.sp,
                                color = if (hasValidEmail) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (hasValidEmail) {
                            IconButton(onClick = {
                                val clipboardManager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Email", safeEmail)
                                clipboardManager.setPrimaryClip(clip)
                                Toast.makeText(context, "Copied: $safeEmail", Toast.LENGTH_SHORT).show()
                            }, modifier = Modifier.size(24.dp)) {
                                Icon(Icons.Outlined.ContentCopy, null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }

                    // One-tap Quick-Action Chip
                    if (hasValidEmail) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_SENDTO, "mailto:$safeEmail".toUri()))
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No email app found", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                label = { Text("Email", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                leadingIcon = { Icon(Icons.Outlined.Email, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                    }

                    if (details?.openHours?.isNotEmpty() == true) {
                        Spacer(Modifier.height(16.dp))
                        Text("Open Hours:", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                        Column(modifier = Modifier.fillMaxWidth().border(1.dp, premiumBorderColor(), RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp))) {
                            Row(modifier = Modifier.fillMaxWidth().background(premiumBorderColor()).padding(12.dp)) {
                                Text("Weekday", modifier = Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                Text("Hours", modifier = Modifier.weight(1f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                            details!!.openHours.forEachIndexed { index, oh ->
                                Row(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                    Text(oh.day, modifier = Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    Text(oh.time, modifier = Modifier.weight(1f), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                }
                                if (index < details!!.openHours.size - 1) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}