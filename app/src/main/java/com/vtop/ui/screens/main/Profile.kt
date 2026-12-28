@file:Suppress("UseKtx", "UNUSED_PARAMETER", "SpellCheckingInspection")

package com.vtop.ui.screens.main

import android.Manifest
import android.annotation.SuppressLint
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Colorize
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.composables.icons.lucide.Link
import com.composables.icons.lucide.Link2Off
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.UserRound
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.vtop.BuildConfig
import com.vtop.core.AppState
import com.vtop.core.CourseReminder
import com.vtop.core.ReminderManager
import com.vtop.core.SharedVaultBridge
import com.vtop.models.ExamScheduleModel
import com.vtop.models.SemesterOption
import com.vtop.models.TimetableModel
import com.vtop.network.VtopClient
import com.vtop.sync.CalendarInfo
import com.vtop.sync.CalendarSync
import com.vtop.sync.VtopSyncWorker
import com.vtop.telemetry.Telemetry
import com.vtop.ui.legal.*
import com.vtop.ui.pages.ProfilePage
import com.vtop.ui.screens.profile.LegalDocumentScreen
import com.vtop.ui.screens.sub.*
import com.vtop.ui.theme.AppThemeMode
import com.vtop.ui.theme.VtopPrimaryBlue
import com.vtop.utils.AnalyticsManager
import com.vtop.utils.AvatarManager
import com.vtop.utils.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit

private enum class ProfileSubRoute {
    NONE,
    MORE,
    PREFERENCES
}

private fun formatReminderDate(dateStr: String): String {
    return try {
        val inFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
        val outFormat = SimpleDateFormat("dd-MMM-yy", Locale.ENGLISH)
        val d = inFormat.parse(dateStr)
        if (d != null) outFormat.format(d) else dateStr
    } catch (_: Exception) { dateStr }
}

private fun formatLastSync(timestamp: Long): String {
    if (timestamp <= 0L) return "Never synced"
    val diff = System.currentTimeMillis() - timestamp
    val minutes = diff / (1000 * 60)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "Synced just now"
        minutes < 60 -> "Synced $minutes mins ago"
        hours < 24 -> "Synced $hours hrs ago"
        else -> "Synced $days days ago"
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@SuppressLint("DiscouragedApi")
@Composable
fun Profile(
    onBack: () -> Unit,
    initialPage: ProfilePage = ProfilePage.MAIN,
    onProfilePageChanged: (Boolean) -> Unit = {},
    timetable: TimetableModel,
    examsData: List<ExamScheduleModel>,
    onOpenPortal: () -> Unit,
    currentTheme: AppThemeMode,
    onThemeChange: (AppThemeMode) -> Unit,
    useDynamicColor: Boolean,
    onDynamicColorChange: (Boolean) -> Unit,
    customAccent: Color,
    onAccentChange: (Color) -> Unit,
    currentNavStyle: String,
    onNavStyleChange: (String) -> Unit,
    mergeLabs: Boolean,
    onMergeLabsChange: (Boolean) -> Unit,
    mergeMarks: Boolean,
    onMergeMarksChange: (Boolean) -> Unit,
    showOutings: Boolean,
    onShowOutingsChange: (Boolean) -> Unit,
    showHolidaysOnHome: Boolean,
    onShowHolidaysOnHomeChange: (Boolean) -> Unit,
    onLogout: () -> Unit,
    profileData: Map<String, Map<String, String>>,
    selectedSemester: String,
    availableSemesters: List<SemesterOption>,
    onSemesterChange: (SemesterOption) -> Unit,
    currentRegNo: String,
    currentPass: String,
    onCredentialsSave: (String, String) -> Unit,
    reminders: List<CourseReminder>,
    onDeleteReminder: (String) -> Unit,
    lastSyncTime: String,
    onSyncClick: (Boolean) -> Unit,
    onStopSyncClick: () -> Unit = {},
    isSyncRunning: Boolean = false,
    onForceAttendanceSync: () -> Unit,
    isForceAttendanceSyncing: Boolean,
    onForceTimetableSync: () -> Unit,
    isForceTimetableSyncing: Boolean,
    vtopClient: VtopClient?,
    appError: String?
) {
    LaunchedEffect(Unit) {
        AnalyticsManager.logScreenView("Profile_Screen")
    }

    var currentPage by rememberSaveable {
        mutableStateOf(initialPage)
    }
    var subRoute by rememberSaveable {
        mutableStateOf(ProfileSubRoute.NONE)
    }
    val mainScrollState = rememberScrollState()

    LaunchedEffect(currentPage, subRoute) {
        onProfilePageChanged(currentPage != ProfilePage.MAIN || subRoute != ProfileSubRoute.NONE)
    }

    BackHandler(enabled = currentPage != ProfilePage.MAIN || subRoute != ProfileSubRoute.NONE) {
        if (currentPage == ProfilePage.MAIN && subRoute != ProfileSubRoute.NONE) {
            subRoute = ProfileSubRoute.NONE
        } else {
            currentPage = when (currentPage) {
                ProfilePage.FULL_PROFILE -> ProfilePage.MAIN
                ProfilePage.ABOUT -> ProfilePage.MAIN
                ProfilePage.CHANGELOG -> ProfilePage.MAIN
                ProfilePage.TELEMETRY -> ProfilePage.MAIN
                ProfilePage.ACADEMIC_CALENDAR -> ProfilePage.MAIN
                ProfilePage.PORTAL -> ProfilePage.MAIN
                ProfilePage.LICENSES -> ProfilePage.ABOUT
                ProfilePage.LEGAL -> ProfilePage.ABOUT
                ProfilePage.MAIN -> ProfilePage.MAIN
            }
        }
    }

    var selectedLegalDocument by rememberSaveable {
        mutableStateOf(LegalDocumentType.PRIVACY_POLICY)
    }

    val context = LocalContext.current
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var showCalendarSheet by remember { mutableStateOf(false) }
    var availableCalendars by remember { mutableStateOf<List<CalendarInfo>>(emptyList()) }
    var localReminders by remember(reminders) { mutableStateOf(reminders) }

    var autoSyncInterval by remember { mutableIntStateOf(SharedVaultBridge.getInt(context, "VTOP_PREFS", "AUTO_SYNC_INTERVAL", 12)) }
    var showGradeBellCurve by remember { mutableStateOf(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "SHOW_GRADE_BELL_CURVE", true)) }
    var keepPortalResponsiveDuringSync by remember { mutableStateOf(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "PARALLEL_PORTAL_SESSION", false)) }

    val coroutineScope = rememberCoroutineScope()
    val avatarVer by AvatarManager.avatarVersion
    val activeAvatarBitmap = remember(avatarVer) {
        AvatarManager.loadActiveBitmap(context)
    }
    val isCustomAvatar = remember(avatarVer) {
        AvatarManager.isUsingCustomAvatar(context)
    }

    var showAvatarSheet by remember { mutableStateOf(false) }
    var pendingCropUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val avatarPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            pendingCropUri = uri
        }
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            val json = Vault.exportBackupJson(context)
            if (json != null) {
                try {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(context, "Backup exported successfully", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(context, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            } else {
                Toast.makeText(context, "Failed to generate backup", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val rawJson = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                if (rawJson != null && Vault.importBackupJson(context, rawJson)) {
                    val restoredTheme = SharedVaultBridge.getString(context, "VTOP_PREFS", "APP_THEME", AppThemeMode.SYSTEM.name) ?: AppThemeMode.SYSTEM.name
                    try { onThemeChange(AppThemeMode.valueOf(restoredTheme)) } catch (_: Exception) {}

                    val restoredDynamic = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", true)
                    onDynamicColorChange(restoredDynamic)

                    val restoredAccent = SharedVaultBridge.getInt(context, "VTOP_PREFS", "CUSTOM_ACCENT", VtopPrimaryBlue.toArgb())
                    if (restoredAccent != 0) onAccentChange(Color(restoredAccent))

                    val restoredNav = SharedVaultBridge.getString(context, "VTOP_PREFS", "NAV_STYLE", "DOCK") ?: "DOCK"
                    onNavStyleChange(restoredNav)

                    onMergeLabsChange(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "MERGE_LABS", true))
                    onMergeMarksChange(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "MERGE_MARKS", false))
                    onShowOutingsChange(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "SHOW_OUTINGS", true))
                    onShowHolidaysOnHomeChange(SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "SHOW_HOLIDAYS_ON_HOME", true))

                    showGradeBellCurve = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "SHOW_GRADE_BELL_CURVE", true)
                    keepPortalResponsiveDuringSync = SharedVaultBridge.getBoolean(context, "VTOP_PREFS", "PARALLEL_PORTAL_SESSION", false)

                    val restoredInterval = SharedVaultBridge.getInt(context, "VTOP_PREFS", "AUTO_SYNC_INTERVAL", 12)
                    autoSyncInterval = restoredInterval
                    val workManager = WorkManager.getInstance(context)
                    if (restoredInterval == 0 || !SharedVaultBridge.shouldRunBackgroundTasks(context)) {
                        workManager.cancelUniqueWork("VTOP_BACKGROUND_SYNC")
                    } else {
                        val syncRequest = PeriodicWorkRequestBuilder<VtopSyncWorker>(restoredInterval.toLong(), TimeUnit.HOURS).build()
                        workManager.enqueueUniquePeriodicWork("VTOP_BACKGROUND_SYNC", ExistingPeriodicWorkPolicy.REPLACE, syncRequest)
                    }

                    localReminders = ReminderManager.loadReminders(context)
                    Toast.makeText(context, "Backup restored successfully", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Invalid backup file format", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Restore failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    val resources = LocalResources.current
    val googleSignInClient = remember(context, resources) {
        val clientIdRes = resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val clientId = if (clientIdRes != 0) resources.getString(clientIdRes) else ""
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestIdToken(clientId)
            .requestEmail()
            .build()
        GoogleSignIn.getClient(context, gso)
    }

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.WRITE_CALENDAR] == true && permissions[Manifest.permission.READ_CALENDAR] == true) {
            availableCalendars = CalendarSync.getWritableCalendars(context)
            showCalendarSheet = true
        } else {
            Toast.makeText(context, "Calendar permissions are required to export schedule", Toast.LENGTH_SHORT).show()
        }
    }

    var googleEmail by remember { mutableStateOf(Vault.getGoogleEmail(context)) }
    val googleSignInLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(com.google.android.gms.common.api.ApiException::class.java)
            val email = account?.email ?: ""

            if (email.endsWith("@vitapstudent.ac.in")) {
                val credential = GoogleAuthProvider.getCredential(account?.idToken, null)
                FirebaseAuth.getInstance().signInWithCredential(credential)
                    .addOnCompleteListener { authTask ->
                        if (authTask.isSuccessful) {
                            Vault.saveGoogleEmail(context, email)
                            googleEmail = email
                            Toast.makeText(context, "Email linked successfully!", Toast.LENGTH_SHORT).show()
                        } else {
                            googleSignInClient.signOut()
                            Toast.makeText(context, "Firebase Auth Failed", Toast.LENGTH_SHORT).show()
                        }
                    }
            } else {
                googleSignInClient.signOut()
                Toast.makeText(context, "Must use @vitapstudent.ac.in email", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            val statusCode = if (e is com.google.android.gms.common.api.ApiException) e.statusCode.toString() else "Unknown"
            Toast.makeText(context, "Sign-in failed: Code $statusCode", Toast.LENGTH_LONG).show()
        }
    }

    val basicInfo = profileData["basic"] ?: emptyMap()
    val name = basicInfo["name"]?.takeIf { it != "-" && it.isNotBlank() } ?: "Student Name"
    val regNo = basicInfo["regno"]?.takeIf { it != "-" && it.isNotBlank() } ?: "Fetching details..."
    val initial = name.firstOrNull()?.uppercase() ?: ""

    var showSemesterDialog by remember { mutableStateOf(false) }
    var showColorPickerDialog by remember { mutableStateOf(false) }
    var showCredDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    var syncDropdownExpanded by remember { mutableStateOf(false) }
    val syncOptions = mapOf(0 to "None", 1 to "1 hr", 2 to "2 hrs", 4 to "4 hrs", 8 to "8 hrs", 12 to "12 hrs")
    val liveSyncStatus by AppState.syncStatus
    val activeSync = isSyncRunning || liveSyncStatus != "IDLE"

    LaunchedEffect(appError) {
        if (appError != null && (appError.contains("Invalid username or password") || appError.contains("password has changed"))) {
            showCredDialog = true
        }
    }

    when (currentPage) {
        ProfilePage.MAIN -> {
            when (subRoute) {
                ProfileSubRoute.MORE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ProfileSubTopBar(
                            title = "More",
                            isDark = isDark,
                            onBack = { subRoute = ProfileSubRoute.NONE }
                        )

                        CardGroup(isDark) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Keep Portal Responsive During Sync",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        "Uses a separate session so the Portal remains usable while background sync is running.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = keepPortalResponsiveDuringSync,
                                    onCheckedChange = { enabled ->
                                        keepPortalResponsiveDuringSync = enabled
                                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "PARALLEL_PORTAL_SESSION", enabled)
                                    }
                                )
                            }
                            HorizontalDivider(color = profileDividerColor(isDark))

                            Row(
                                modifier = Modifier.fillMaxWidth().clickable { syncDropdownExpanded = true }.padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Background Auto Sync", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Frequency of background updates", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }

                                Box(contentAlignment = Alignment.TopEnd) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .background(profileActionBg(isDark), CircleShape)
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(text = syncOptions[autoSyncInterval] ?: "12 hrs", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Icon(imageVector = Icons.Default.KeyboardArrowDown, contentDescription = "Select", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp).padding(start = 4.dp))
                                    }

                                    DropdownMenu(
                                        expanded = syncDropdownExpanded,
                                        onDismissRequest = { syncDropdownExpanded = false },
                                        modifier = Modifier
                                            .background(profileCardColor(isDark))
                                            .border(1.dp, profileDividerColor(isDark), RoundedCornerShape(8.dp))
                                    ) {
                                        syncOptions.forEach { (hours, label) ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = label,
                                                        color = if (autoSyncInterval == hours) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontWeight = if (autoSyncInterval == hours) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                onClick = {
                                                    autoSyncInterval = hours
                                                    SharedVaultBridge.putInt(context, "VTOP_PREFS", "AUTO_SYNC_INTERVAL", hours)
                                                    syncDropdownExpanded = false

                                                    val workManager = WorkManager.getInstance(context)
                                                    if (hours == 0 || !SharedVaultBridge.shouldRunBackgroundTasks(context)) {
                                                        workManager.cancelUniqueWork("VTOP_BACKGROUND_SYNC")
                                                        Toast.makeText(context, if (hours == 0) "Auto sync disabled" else "Auto sync set to $label", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        val syncRequest = PeriodicWorkRequestBuilder<VtopSyncWorker>(hours.toLong(), TimeUnit.HOURS).build()
                                                        workManager.enqueueUniquePeriodicWork("VTOP_BACKGROUND_SYNC", ExistingPeriodicWorkPolicy.REPLACE, syncRequest)
                                                        Toast.makeText(context, "Auto sync set to $label", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Force sync attendance",
                                value = if (isForceAttendanceSyncing) {
                                    "Fetching complete attendance history..."
                                } else {
                                    "Fetch complete attendance history"
                                },
                                actionText = if (isForceAttendanceSyncing) "Syncing..." else "Sync",
                                onClick = {
                                    if (!isForceAttendanceSyncing) {
                                        android.util.Log.d("PROFILE_SYNC", "Force Sync Attendance requested by user")
                                        Toast.makeText(context, "Attendance sync started...", Toast.LENGTH_SHORT).show()
                                        onForceAttendanceSync()
                                    }
                                }
                            )
                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Export to Google Calendar",
                                value = "Add classes & exams to your calendar",
                                actionText = "Sync",
                                onClick = {
                                    calendarPermissionLauncher.launch(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR))
                                }
                            )
                        }
                    }
                }

                ProfileSubRoute.PREFERENCES -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .verticalScroll(rememberScrollState())
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ProfileSubTopBar(
                            title = "Preferences & Appearance",
                            isDark = isDark,
                            onBack = { subRoute = ProfileSubRoute.NONE }
                        )

                        CardGroup(isDark) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show Outings Tab", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Display hostel outings in navigation", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = showOutings,
                                    onCheckedChange = { newValue ->
                                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "SHOW_OUTINGS", newValue)
                                        onShowOutingsChange(newValue)
                                    }
                                )
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show Holidays on Home", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Display upcoming holidays and events in Timetable", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = showHolidaysOnHome,
                                    onCheckedChange = { newValue ->
                                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "SHOW_HOLIDAYS_ON_HOME", newValue)
                                        onShowHolidaysOnHomeChange(newValue)
                                    }
                                )
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Merge Consecutive sessions", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Combine consecutive slots of same course in Timetable", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = mergeLabs,
                                    onCheckedChange = { newValue ->
                                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "MERGE_LABS", newValue)
                                        onMergeLabsChange(newValue)
                                    }
                                )
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Merge Marks Components", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Group Theory & Lab/Project marks together", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = mergeMarks,
                                    onCheckedChange = { newValue ->
                                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "MERGE_MARKS", newValue)
                                        onMergeMarksChange(newValue)
                                    }
                                )
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show Grade Bell Curve", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Display class distribution curve in Grade Details", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = showGradeBellCurve,
                                    onCheckedChange = { newValue ->
                                        showGradeBellCurve = newValue
                                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "SHOW_GRADE_BELL_CURVE", newValue)
                                    }
                                )
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Column(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "App Theme",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(CircleShape)
                                        .background(profileActionBg(isDark))
                                        .padding(4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    listOf(
                                        Triple(AppThemeMode.SYSTEM, "System", Icons.Default.BrightnessAuto),
                                        Triple(AppThemeMode.LIGHT, "Light", Icons.Default.LightMode),
                                        Triple(AppThemeMode.DARK, "Dark", Icons.Default.DarkMode)
                                    ).forEach { (mode, label, icon) ->
                                        val isSelected = currentTheme == mode
                                        Surface(
                                            onClick = {
                                                SharedVaultBridge.putString(context, "VTOP_PREFS", "APP_THEME", mode.name)
                                                onThemeChange(mode)
                                            },
                                            shape = CircleShape,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = label,
                                                    tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(5.dp))
                                                Text(
                                                    text = label,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Accent Color", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Spacer(Modifier.height(12.dp))
                                val isCustomPickedSelected = !useDynamicColor && com.vtop.ui.theme.AccentColors.none { it == customAccent }
                                val rainbowBrush = Brush.sweepGradient(
                                    listOf(
                                        Color(0xFFE11D48),
                                        Color(0xFFF59E0B),
                                        Color(0xFF10B981),
                                        Color(0xFF327FD1),
                                        Color(0xFF8B5CF6),
                                        Color(0xFFE11D48)
                                    )
                                )

                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (useDynamicColor) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else profileActionBg(isDark),
                                                CircleShape
                                            )
                                            .border(
                                                width = if (useDynamicColor) 2.dp else 1.dp,
                                                color = if (useDynamicColor) MaterialTheme.colorScheme.primary else profileDividerColor(isDark),
                                                shape = CircleShape
                                            )
                                            .clickable {
                                                SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", true)
                                                onDynamicColorChange(true)
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = "Dynamic Color",
                                            tint = if (useDynamicColor) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }

                                    com.vtop.ui.theme.AccentColors.forEach { color ->
                                        val isSelected = !useDynamicColor && customAccent == color
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(color, CircleShape)
                                                .border(
                                                    width = if (isSelected) 3.dp else 0.dp,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                                    shape = CircleShape
                                                )
                                                .clickable {
                                                    SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", false)
                                                    SharedVaultBridge.putInt(context, "VTOP_PREFS", "CUSTOM_ACCENT", color.toArgb())
                                                    onDynamicColorChange(false)
                                                    onAccentChange(color)
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Default.Check,
                                                    contentDescription = "Selected",
                                                    tint = if (color.luminance() > 0.5f) Color.Black else Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .then(
                                                if (isCustomPickedSelected) {
                                                    Modifier
                                                        .background(customAccent, CircleShape)
                                                        .border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                                } else {
                                                    Modifier
                                                        .background(profileActionBg(isDark), CircleShape)
                                                        .border(2.dp, rainbowBrush, CircleShape)
                                                }
                                            )
                                            .clickable { showColorPickerDialog = true },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Colorize,
                                            contentDescription = "Pick Custom Color",
                                            tint = if (isCustomPickedSelected) {
                                                if (customAccent.luminance() > 0.5f) Color.Black else Color.White
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(17.dp)
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))

                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Classic Navigation Bar", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                    Spacer(Modifier.height(2.dp))
                                    Text("Use traditional full-width bottom navigation", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Switch(
                                    checked = currentNavStyle == "STATIC",
                                    onCheckedChange = { isClassic ->
                                        val newStyle = if (isClassic) "STATIC" else "DOCK"
                                        SharedVaultBridge.putString(context, "VTOP_PREFS", "NAV_STYLE", newStyle)
                                        onNavStyleChange(newStyle)
                                    }
                                )
                            }
                        }
                    }
                }

                ProfileSubRoute.NONE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(mainScrollState)
                            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        // --- TOP BAR ---
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    onClick = { onBack() },
                                    shape = CircleShape,
                                    color = profileCardColor(isDark),
                                    border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark)),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = "Profile",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Surface(
                                onClick = { currentPage = ProfilePage.ACADEMIC_CALENDAR },
                                shape = CircleShape,
                                color = profileCardColor(isDark),
                                border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CalendarMonth,
                                        contentDescription = "Open Calendar",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Calendar",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }

                        // --- PROFILE HERO CARD (elevated with clean AMOLED gradient) ---
                        var devTapCount by remember { mutableIntStateOf(0) }
                        var lastDevTapTime by remember { mutableLongStateOf(0L) }
                        val heroGradient = Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.30f else 0.22f),
                                profileCardColor(isDark)
                            )
                        )

                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = profileCardColor(isDark),
                            tonalElevation = if (isDark) 0.dp else 2.dp,
                            shadowElevation = if (isDark) 0.dp else 4.dp,
                            border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(24.dp))
                                .clickable {
                                    val now = System.currentTimeMillis()
                                    if (now - lastDevTapTime > 1500L) {
                                        devTapCount = 1
                                    } else {
                                        devTapCount++
                                    }
                                    lastDevTapTime = now
                                    if (devTapCount >= 5) {
                                        devTapCount = 0
                                        val nextState = !com.vtop.utils.CourseFileManager.isDevOptionsEnabled(context)
                                        com.vtop.utils.CourseFileManager.setDevOptionsEnabled(context, nextState)
                                        Toast.makeText(
                                            context,
                                            if (nextState) "Developer options enabled" else "Developer options disabled",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(heroGradient)
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(72.dp)
                                            .clickable { showAvatarSheet = true }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .clip(CircleShape)
                                                .background(if (isDark) Color.Black.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface)
                                                .border(1.dp, profileDividerColor(isDark), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (activeAvatarBitmap != null) {
                                                Image(
                                                    bitmap = activeAvatarBitmap.asImageBitmap(),
                                                    contentDescription = "Profile photo",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Text(
                                                    text = initial,
                                                    fontSize = 26.sp,
                                                    fontWeight = FontWeight.Black,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(24.dp)
                                                .background(MaterialTheme.colorScheme.primary, CircleShape)
                                                .border(2.dp, profileCardColor(isDark), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PhotoCamera,
                                                contentDescription = "Edit profile photo",
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }

                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = name,
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = regNo,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "VIT-AP University",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }

                                HorizontalDivider(color = profileDividerColor(isDark))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Surface(
                                        onClick = { currentPage = ProfilePage.FULL_PROFILE },
                                        shape = CircleShape,
                                        color = if (isDark) Color.Black.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surface,
                                        border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark)),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "View Full Profile",
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                            .combinedClickable(
                                                onClick = { onOpenPortal() },
                                                onLongClick = {
                                                    onSyncClick(true)
                                                    onOpenPortal()
                                                }
                                            )
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Open VTOP ↗",
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        // --- ACCOUNT ACTIONS ---
                        SectionHeader("ACCOUNT")
                        CardGroup(isDark) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = { if (!activeSync) onSyncClick(false) },
                                        onLongClick = { if (!activeSync) onSyncClick(true) }
                                    )
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (activeSync) "Sync in Progress" else "Last Synced",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = if (activeSync && liveSyncStatus != "IDLE") {
                                            liveSyncStatus
                                        } else {
                                            formatLastSync(lastSyncTime.toLongOrNull() ?: 0L)
                                        },
                                        color = if (activeSync) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (activeSync) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f))
                                            .clickable { onStopSyncClick() }
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Stop,
                                            contentDescription = "Stop Sync",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = "Stop",
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .background(profileActionBg(isDark), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Sync", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Change Semester",
                                value = "Current: $selectedSemester",
                                actionText = "Switch",
                                onClick = { showSemesterDialog = true }
                            )
                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Manage Credentials",
                                value = "Update VTOP password",
                                actionText = "Edit",
                                onClick = { showCredDialog = true }
                            )
                            HorizontalDivider(color = profileDividerColor(isDark))

                            if (googleEmail.isNotBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Linked Gmail for OTP", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(2.dp))
                                        Text(googleEmail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(onClick = {
                                        googleSignInClient.signOut().addOnCompleteListener {
                                            Vault.saveGoogleEmail(context, "")
                                            googleEmail = ""
                                            Toast.makeText(context, "Google Account Unlinked", Toast.LENGTH_SHORT).show()
                                        }
                                    }) {
                                        Icon(imageVector = Lucide.Link2Off, contentDescription = "Unlink Google", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(20.dp))
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        googleSignInLauncher.launch(googleSignInClient.signInIntent)
                                    }.padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Linked Gmail for OTP", color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(2.dp))
                                        Text("Link @vitapstudent.ac.in email", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .background(profileActionBg(isDark), CircleShape)
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text("Link", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.width(6.dp))
                                        Icon(imageVector = Lucide.Link, contentDescription = "Link Google", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }

                        // --- MORE & PREFERENCES (redirect to subpages) ---
                        CardGroup(isDark) {
                            SettingRow(
                                label = "More",
                                value = "Calendar export, Auto Sync",
                                actionText = "Open",
                                onClick = { subRoute = ProfileSubRoute.MORE }
                            )
                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Preferences & Appearance",
                                value = "Theme, Accent, Outings, Timetable",
                                actionText = "Open",
                                onClick = { subRoute = ProfileSubRoute.PREFERENCES }
                            )
                        }

                        // --- REMINDERS ---
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "UPCOMING REMINDERS",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                letterSpacing = 1.5.sp
                            )
                            if (localReminders.isNotEmpty()) {
                                Text(
                                    text = "${localReminders.size} active",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (localReminders.isEmpty()) {
                            Text(
                                "No upcoming reminders.\nCreate one by tapping on a subject in home page.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                            )
                        } else {
                            localReminders.forEach { reminder ->
                                Card(
                                    colors = CardDefaults.cardColors(containerColor = profileCardColor(isDark)),
                                    shape = RoundedCornerShape(16.dp),
                                    border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "${reminder.courseCode} · ${reminder.type}",
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Surface(
                                                    shape = CircleShape,
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (isDark) 0.85f else 1f)
                                                ) {
                                                    Text(
                                                        text = formatReminderDate(reminder.date),
                                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (reminder.syllabus.isNotBlank()) {
                                                Text(
                                                    text = reminder.syllabus,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 12.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                        IconButton(
                                            onClick = {
                                                localReminders = localReminders.filter { it.id != reminder.id }
                                                onDeleteReminder(reminder.id)
                                            },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.DeleteOutline,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // --- BACKUP & RESTORE ---
                        SectionHeader("BACKUP & RESTORE")
                        CardGroup(isDark) {
                            SettingRow(
                                label = "Export Backup (JSON)",
                                value = "Preferences, accent colors, calendar templates & reminders",
                                actionText = "Export",
                                onClick = {
                                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                    exportBackupLauncher.launch("vtop_backup_$stamp.json")
                                }
                            )
                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Restore from Backup",
                                value = "Import settings & reminders from a JSON file",
                                actionText = "Import",
                                onClick = {
                                    importBackupLauncher.launch(arrayOf("application/json", "*/*"))
                                }
                            )
                        }

                        // --- SYSTEM ---
                        SectionHeader("SYSTEM")
                        CardGroup(isDark) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { currentPage = ProfilePage.ABOUT }
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        "About the app",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Version ${BuildConfig.VERSION_NAME}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }
                            }

                            HorizontalDivider(color = profileDividerColor(isDark))
                            SettingRow(
                                label = "Release notes",
                                value = "v${BuildConfig.VERSION_NAME} · Latest changes",
                                actionText = "View",
                                onClick = { currentPage = ProfilePage.CHANGELOG }
                            )

                            HorizontalDivider(color = profileDividerColor(isDark))
                            var isTelemetryEnabled by rememberSaveable {
                                mutableStateOf(Telemetry.isEnabled())
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Developer Debug Logs",
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        "Record app behavior",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontSize = 11.sp
                                    )
                                }

                                Switch(
                                    checked = isTelemetryEnabled,
                                    onCheckedChange = {
                                        isTelemetryEnabled = it
                                        Telemetry.setEnabled(it, context)
                                        if (it) {
                                            Telemetry.log(
                                                level = com.vtop.telemetry.model.TelemetryStatus.INFO,
                                                tag = "TELEMETRY",
                                                message = "Developer Debug Logs enabled by user",
                                                module = com.vtop.telemetry.model.TelemetryModule.TELEMETRY
                                            )
                                            Telemetry.flush()
                                        }
                                    }
                                )
                            }

                            if (isTelemetryEnabled) {
                                HorizontalDivider(color = profileDividerColor(isDark))
                                SettingRow(
                                    label = "Telemetry Viewer",
                                    value = "Browse captured sessions",
                                    actionText = "View",
                                    onClick = { currentPage = ProfilePage.TELEMETRY }
                                )
                            }
                        }

                        // --- LOGOUT BUTTON ---
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            onClick = { showLogoutDialog = true },
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = if (isDark) 0.85f else 0.9f),
                            modifier = Modifier.align(Alignment.CenterHorizontally)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 32.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                                    contentDescription = "Logout",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Log Out",
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }

            // --- AVATAR ACTION SHEET ---
            if (showAvatarSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showAvatarSheet = false },
                    containerColor = profileCardColor(isDark)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 32.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Profile Photo",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Surface(
                            onClick = {
                                showAvatarSheet = false
                                avatarPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = profileActionBg(isDark),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.PhotoCamera, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Choose from Gallery", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        if (isCustomAvatar) {
                            Surface(
                                onClick = {
                                    showAvatarSheet = false
                                    AvatarManager.setUsingCustomAvatar(context, false)
                                    Toast.makeText(context, "Switched back to VTOP photo", Toast.LENGTH_SHORT).show()
                                },
                                shape = RoundedCornerShape(14.dp),
                                color = profileActionBg(isDark),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Text("Use VTOP Photo", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                        Surface(
                            onClick = {
                                showAvatarSheet = false
                                val client = vtopClient
                                if (client == null) {
                                    Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
                                    return@Surface
                                }
                                Toast.makeText(context, "Refreshing VTOP photo...", Toast.LENGTH_SHORT).show()
                                coroutineScope.launch(Dispatchers.IO) {
                                    val bytes = client.fetchProfileImageBytes(
                                        regNo.takeIf { it.isNotBlank() && it != "Fetching details..." }
                                    )
                                    val updated = bytes != null && AvatarManager.saveVtopAvatarIfChanged(context, bytes)
                                    withContext(Dispatchers.Main) {
                                        val msg = when {
                                            bytes == null -> "Could not fetch VTOP photo"
                                            updated -> "VTOP photo updated"
                                            else -> "VTOP photo is already up to date"
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = profileActionBg(isDark),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Refresh from VTOP", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        Surface(
                            onClick = {
                                showAvatarSheet = false
                                AvatarManager.setAvatarHidden(context, true)
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = profileActionBg(isDark),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                Text("No Profile Photo", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            pendingCropUri?.let { uri ->
                CircularAvatarCropDialog(
                    imageUri = uri,
                    onDismiss = { pendingCropUri = null },
                    onSave = { croppedBitmap ->
                        pendingCropUri = null
                        coroutineScope.launch(Dispatchers.IO) {
                            val saved = AvatarManager.saveCustomAvatarBitmap(context, croppedBitmap)
                            if (!croppedBitmap.isRecycled) croppedBitmap.recycle()
                            withContext(Dispatchers.Main) {
                                Toast.makeText(
                                    context,
                                    if (saved) "Profile photo updated" else "Failed to save photo",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    }
                )
            }

            // --- DIALOGS & BOTTOM SHEETS ---
            if (showCalendarSheet) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                var selectedCalendarId by remember { mutableLongStateOf(availableCalendars.firstOrNull()?.id ?: -1L) }
                var showCalendarSelectionDialog by remember { mutableStateOf(false) }

                var reminderMins by remember { mutableIntStateOf(30) }
                var reminderDropdownExpanded by remember { mutableStateOf(false) }
                val reminderOptions = mapOf(0 to "No Reminder", 10 to "10 mins before", 30 to "30 mins before", 60 to "1 hour before")

                var titleTemplate by remember {
                    mutableStateOf(
                        SharedVaultBridge.getString(context, "VTOP_PREFS", "CALENDAR_TITLE", "{courseCode} ({slot}) - {venue}")
                            ?: "{courseCode} ({slot}) - {venue}"
                    )
                }
                var descTemplate by remember {
                    mutableStateOf(
                        SharedVaultBridge.getString(context, "VTOP_PREFS", "CALENDAR_DESC", "Instructor: {faculty}\nType: {courseType}\nClass ID: {classId}")
                            ?: "Instructor: {faculty}\nType: {courseType}\nClass ID: {classId}"
                    )
                }
                var locTemplate by remember {
                    mutableStateOf(
                        SharedVaultBridge.getString(context, "VTOP_PREFS", "CALENDAR_LOC", "{venue}")
                            ?: "{venue}"
                    )
                }

                val sdf = remember { SimpleDateFormat("MMM dd, yyyy", Locale.ENGLISH) }
                var endDate by remember {
                    mutableStateOf(
                        CalendarSync.getDefaultEndDate(context).let {
                            try { sdf.format(SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).parse(it)!!) } catch (_: Exception) { it }
                        }
                    )
                }
                var showDatePicker by remember { mutableStateOf(false) }

                ModalBottomSheet(onDismissRequest = { showCalendarSheet = false }, sheetState = sheetState, containerColor = profileCardColor(isDark)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 32.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Export to Google Calendar", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            IconButton(onClick = { showCalendarSheet = false }) {
                                Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Select Calendar", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            val selectedCal = availableCalendars.find { it.id == selectedCalendarId }
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable { showCalendarSelectionDialog = true },
                                colors = CardDefaults.cardColors(containerColor = profileActionBg(isDark)),
                                shape = RoundedCornerShape(12.dp),
                                border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark))
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp).fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        Box(
                                            modifier = Modifier.size(42.dp).background(profileCardColor(isDark), CircleShape).border(1.dp, profileDividerColor(isDark), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Event, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                                        }
                                        Column {
                                            Text(selectedCal?.name ?: "Select Calendar", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                            Spacer(Modifier.height(2.dp))
                                            Text(selectedCal?.accountName ?: "Tap to choose an account", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Select", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Sync Configuration", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = reminderOptions[reminderMins] ?: "None",
                                    onValueChange = {}, readOnly = true,
                                    label = { Text("Reminder") },
                                    trailingIcon = { Icon(Icons.Default.KeyboardArrowDown, null) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Box(modifier = Modifier.matchParentSize().clickable { reminderDropdownExpanded = true })
                                DropdownMenu(expanded = reminderDropdownExpanded, onDismissRequest = { reminderDropdownExpanded = false }) {
                                    reminderOptions.forEach { (mins, label) ->
                                        DropdownMenuItem(text = { Text(label) }, onClick = { reminderMins = mins; reminderDropdownExpanded = false })
                                    }
                                }
                            }
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedTextField(
                                    value = endDate,
                                    onValueChange = {}, readOnly = true,
                                    label = { Text("End Sync Date") },
                                    trailingIcon = { Icon(Icons.Outlined.Edit, null) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Box(modifier = Modifier.matchParentSize().clickable { showDatePicker = true })
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("Event Template", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedTextField(
                                value = titleTemplate,
                                onValueChange = {
                                    titleTemplate = it
                                    SharedVaultBridge.putString(context, "VTOP_PREFS", "CALENDAR_TITLE", it)
                                },
                                label = { Text("Event Title") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), singleLine = true
                            )
                            OutlinedTextField(
                                value = descTemplate,
                                onValueChange = {
                                    descTemplate = it
                                    SharedVaultBridge.putString(context, "VTOP_PREFS", "CALENDAR_DESC", it)
                                },
                                label = { Text("Event Description") }, modifier = Modifier.fillMaxWidth().height(120.dp), shape = RoundedCornerShape(12.dp)
                            )
                            OutlinedTextField(
                                value = locTemplate,
                                onValueChange = {
                                    locTemplate = it
                                    SharedVaultBridge.putString(context, "VTOP_PREFS", "CALENDAR_LOC", it)
                                },
                                label = { Text("Location") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), singleLine = true
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = { CalendarSync.clearSyncedEvents(context, selectedCalendarId); showCalendarSheet = false },
                                modifier = Modifier.weight(1f).height(56.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)),
                                shape = CircleShape
                            ) {
                                Text("Clear Old", color = MaterialTheme.colorScheme.onErrorContainer, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                            Button(
                                onClick = {
                                    if (selectedCalendarId != -1L) {
                                        CalendarSync.syncToCalendar(context, timetable, examsData, mergeLabs, selectedCalendarId, reminderMins, endDate, titleTemplate, descTemplate, locTemplate)
                                    }
                                    showCalendarSheet = false
                                },
                                modifier = Modifier.weight(1f).height(56.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                shape = CircleShape
                            ) {
                                Text("Sync Now", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            }
                        }
                    }
                }

                if (showCalendarSelectionDialog) {
                    AlertDialog(
                        onDismissRequest = { showCalendarSelectionDialog = false },
                        title = { Text("Select Target Calendar", fontWeight = FontWeight.Bold) },
                        text = {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val groupedCalendars = availableCalendars.groupBy { it.accountName }
                                groupedCalendars.forEach { (accountName, calendars) ->
                                    item {
                                        Text(
                                            text = accountName,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Black,
                                            color = MaterialTheme.colorScheme.primary,
                                            letterSpacing = 0.5.sp,
                                            modifier = Modifier.padding(top = 16.dp, bottom = 4.dp, start = 8.dp)
                                        )
                                    }
                                    items(calendars.size) { index ->
                                        val cal = calendars[index]
                                        val isSelected = cal.id == selectedCalendarId
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                                .clickable { selectedCalendarId = cal.id; showCalendarSelectionDialog = false }
                                                .padding(vertical = 14.dp, horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = cal.name,
                                                fontSize = 16.sp,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(onClick = { showCalendarSelectionDialog = false }) {
                                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        },
                        containerColor = profileCardColor(isDark)
                    )
                }

                if (showDatePicker) {
                    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = try { sdf.parse(endDate)?.time?.plus(TimeZone.getDefault().rawOffset) } catch (_: Exception) { null })
                    DatePickerDialog(
                        onDismissRequest = { showDatePicker = false },
                        confirmButton = { TextButton(onClick = { datePickerState.selectedDateMillis?.let { millis -> val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }; endDate = sdf.format(cal.time) }; showDatePicker = false }) { Text("OK", color = MaterialTheme.colorScheme.primary) } },
                        dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    ) { DatePicker(state = datePickerState) }
                }
            }

            if (showColorPickerDialog) {
                CustomAccentColorPickerDialog(
                    initialColor = customAccent,
                    onDismiss = { showColorPickerDialog = false },
                    onColorSelected = { pickedColor ->
                        SharedVaultBridge.putBoolean(context, "VTOP_PREFS", "USE_DYNAMIC_COLOR", false)
                        SharedVaultBridge.putInt(context, "VTOP_PREFS", "CUSTOM_ACCENT", pickedColor.toArgb())
                        onDynamicColorChange(false)
                        onAccentChange(pickedColor)
                        showColorPickerDialog = false
                    }
                )
            }

            if (showSemesterDialog) {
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
                val activeSemOption = availableSemesters.find { it.name == selectedSemester }
                var selectedYearTab by remember(activeSemOption, yearTabs) {
                    mutableStateOf(
                        activeSemOption?.let { extractYear(it.id) }?.takeIf { yearTabs.contains(it) }
                            ?: yearTabs.firstOrNull()
                            ?: ""
                    )
                }

                ModalBottomSheet(
                    onDismissRequest = { showSemesterDialog = false },
                    sheetState = sheetState,
                    containerColor = profileCardColor(isDark)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.65f)
                    ) {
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
                                divider = { HorizontalDivider(color = profileDividerColor(isDark)) },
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
                            items(semestersInYear, key = { it.id.ifBlank { it.name } }) { sem ->
                                val isSelected = sem.name == selectedSemester
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            onSemesterChange(sem)
                                            showSemesterDialog = false
                                        }
                                        .padding(horizontal = 24.dp, vertical = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sem.name,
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

            if (showCredDialog) {
                val savedCreds = remember { Vault.getCredentials(context) }
                var tempReg by remember { mutableStateOf(savedCreds[0] ?: currentRegNo) }
                var tempPass by remember { mutableStateOf(savedCreds[1] ?: currentPass) }
                var passwordVisible by remember { mutableStateOf(false) }

                AlertDialog(
                    onDismissRequest = { showCredDialog = false },
                    title = { Text("Update Credentials", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = tempReg, onValueChange = { tempReg = it }, label = { Text("Username") },
                                leadingIcon = { Icon(Lucide.UserRound, null) }, singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tempPass, onValueChange = { tempPass = it }, label = { Text("VTOP Password") },
                                leadingIcon = { Icon(Icons.Outlined.Lock, null) }, visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    val image = if (passwordVisible) Icons.Default.Visibility else Icons.Default.VisibilityOff
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) { Icon(imageVector = image, contentDescription = "Toggle Password", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                                },
                                singleLine = true, modifier = Modifier.fillMaxWidth()
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                Vault.saveCredentials(context, tempReg, tempPass)
                                onCredentialsSave(tempReg, tempPass)
                                onSyncClick(true)
                                showCredDialog = false
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Save & Sync", fontWeight = FontWeight.Bold)
                        }
                    },
                    dismissButton = { TextButton(onClick = { showCredDialog = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    containerColor = profileCardColor(isDark)
                )
            }

            if (showLogoutDialog) {
                AlertDialog(
                    onDismissRequest = { showLogoutDialog = false },
                    title = { Text("Confirm Logout", fontWeight = FontWeight.Bold) },
                    text = { Text("Are you sure you want to log out? All data will be cleared.") },
                    confirmButton = {
                        TextButton(onClick = { showLogoutDialog = false; onLogout() }) { Text("Log Out", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) }
                    },
                    dismissButton = { TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant) } },
                    containerColor = profileCardColor(isDark)
                )
            }
        }
        ProfilePage.FULL_PROFILE -> {
            FullProfileScreen(
                profileData = profileData,
                onBack = { currentPage = ProfilePage.MAIN }
            )
        }
        ProfilePage.ABOUT -> {
            AboutScreen(
                onBack = { currentPage = ProfilePage.MAIN },
                onOpenLicenses = { currentPage = ProfilePage.LICENSES },
                onOpenLegal = { type ->
                    selectedLegalDocument = type
                    currentPage = ProfilePage.LEGAL
                }
            )
        }
        ProfilePage.CHANGELOG -> {
            ChangelogScreen(onBack = { currentPage = ProfilePage.MAIN })
        }
        ProfilePage.LICENSES -> {
            LicensesScreen(onBack = { currentPage = ProfilePage.ABOUT })
        }
        ProfilePage.LEGAL -> {
            LegalDocumentScreen(
                type = selectedLegalDocument,
                onBack = { currentPage = ProfilePage.ABOUT }
            )
        }
        ProfilePage.TELEMETRY -> {
            TelemetryScreen(onBack = { currentPage = ProfilePage.MAIN })
        }
        ProfilePage.ACADEMIC_CALENDAR -> {
            AcademicCalendarScreen(onBack = { currentPage = ProfilePage.MAIN })
        }
        ProfilePage.PORTAL -> {
        }
    }
}

@Composable
private fun ProfileSubTopBar(
    title: String,
    isDark: Boolean,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            onClick = onBack,
            shape = CircleShape,
            color = profileCardColor(isDark),
            border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark)),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = title,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CircularAvatarCropDialog(
    imageUri: android.net.Uri,
    onDismiss: () -> Unit,
    onSave: (android.graphics.Bitmap) -> Unit
) {
    val context = LocalContext.current
    val sourceBitmap = remember(imageUri) {
        try {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(imageUri)?.use {
                android.graphics.BitmapFactory.decodeStream(it, null, bounds)
            }
            var sample = 1
            while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1080) {
                sample *= 2
            }
            context.contentResolver.openInputStream(imageUri)?.use {
                android.graphics.BitmapFactory.decodeStream(
                    it,
                    null,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    if (sourceBitmap == null) {
        LaunchedEffect(Unit) {
            Toast.makeText(context, "Unable to load selected image", Toast.LENGTH_SHORT).show()
            onDismiss()
        }
        return
    }

    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val cropBoxPx = with(androidx.compose.ui.platform.LocalDensity.current) { 240.dp.toPx() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Crop Photo", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 4f)
                                offsetX += pan.x
                                offsetY += pan.y
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = sourceBitmap.asImageBitmap(),
                        contentDescription = "Crop preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            )
                    )
                }
                Text(
                    text = "Pinch to zoom and drag to adjust",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val outSize = 512
                    val outBmp = android.graphics.Bitmap.createBitmap(outSize, outSize, android.graphics.Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(outBmp)
                    val minSrc = minOf(sourceBitmap.width, sourceBitmap.height).toFloat()
                    val baseScale = outSize / minSrc
                    val ratio = outSize / cropBoxPx

                    val matrix = android.graphics.Matrix().apply {
                        postTranslate(-sourceBitmap.width / 2f, -sourceBitmap.height / 2f)
                        postScale(baseScale * scale, baseScale * scale)
                        postTranslate(outSize / 2f + offsetX * ratio, outSize / 2f + offsetY * ratio)
                    }
                    canvas.drawBitmap(sourceBitmap, matrix, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                    onSave(outBmp)
                }
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

@Composable
private fun profileCardColor(isDark: Boolean): Color =
    MaterialTheme.colorScheme.surface

@Composable
private fun profileActionBg(isDark: Boolean): Color =
    if (isDark) Color.Black.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)

@Composable
private fun profileBorderColor(isDark: Boolean): Color =
    if (isDark) Color.Transparent else Color.Black.copy(alpha = 0.08f)

@Composable
private fun profileDividerColor(isDark: Boolean): Color =
    MaterialTheme.colorScheme.outline.copy(alpha = if (isDark) 0.12f else 0.10f)

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        fontSize = 10.sp,
        fontWeight = FontWeight.Black,
        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        letterSpacing = 1.5.sp,
        modifier = Modifier.padding(start = 8.dp, top = 8.dp, bottom = 2.dp)
    )
}

@Composable
private fun CardGroup(isDark: Boolean, content: @Composable ColumnScope.() -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = profileCardColor(isDark)),
        shape = RoundedCornerShape(24.dp),
        border = if (isDark) null else BorderStroke(1.dp, profileBorderColor(isDark)),
        modifier = Modifier.fillMaxWidth(),
        content = content
    )
}

@Composable
private fun SettingRow(label: String, value: String, actionText: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick() } else Modifier).padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
        }
        if (actionText != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(actionText, color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Filled.ArrowForwardIos, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(10.dp).padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun CustomAccentColorPickerDialog(
    initialColor: Color,
    onDismiss: () -> Unit,
    onColorSelected: (Color) -> Unit
) {
    val initialHsv = remember(initialColor) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor.toArgb(), it) }
    }

    var hue by remember { mutableFloatStateOf(initialHsv[0]) }
    var saturation by remember { mutableFloatStateOf(initialHsv[1]) }
    var brightness by remember { mutableFloatStateOf(initialHsv[2]) }

    val selectedColor = remember(hue, saturation, brightness) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness)))
    }

    var hexInput by remember {
        mutableStateOf(String.format(Locale.US, "%06X", 0xFFFFFF and initialColor.toArgb()))
    }

    val hueColors = remember {
        listOf(
            Color(0xFFFF0000),
            Color(0xFFFFFF00),
            Color(0xFF00FF00),
            Color(0xFF00FFFF),
            Color(0xFF0000FF),
            Color(0xFFFF00FF),
            Color(0xFFFF0000)
        )
    }

    val pureHueColor = remember(hue) {
        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, 1f)))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Custom Accent Color", fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Surface(
                    color = selectedColor,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    val previewTextColor = if (selectedColor.luminance() > 0.5f) Color.Black else Color.White
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Preview Accent",
                            color = previewTextColor,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Text(
                            text = "#${String.format(Locale.US, "%06X", 0xFFFFFF and selectedColor.toArgb())}",
                            color = previewTextColor.copy(alpha = 0.85f),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    }
                }

                ColorGradientSlider(
                    label = "Hue",
                    value = hue,
                    valueRange = 0f..360f,
                    gradientColors = hueColors,
                    thumbColor = pureHueColor,
                    onValueChange = { newHue ->
                        hue = newHue
                        val c = android.graphics.Color.HSVToColor(floatArrayOf(newHue, saturation, brightness))
                        hexInput = String.format(Locale.US, "%06X", 0xFFFFFF and c)
                    }
                )

                ColorGradientSlider(
                    label = "Saturation",
                    value = saturation,
                    valueRange = 0f..1f,
                    gradientColors = listOf(
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 0f, brightness))),
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, 1f, brightness)))
                    ),
                    thumbColor = selectedColor,
                    onValueChange = { newSat ->
                        saturation = newSat
                        val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, newSat, brightness))
                        hexInput = String.format(Locale.US, "%06X", 0xFFFFFF and c)
                    }
                )

                ColorGradientSlider(
                    label = "Brightness",
                    value = brightness,
                    valueRange = 0f..1f,
                    gradientColors = listOf(
                        Color.Black,
                        Color(android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, 1f)))
                    ),
                    thumbColor = selectedColor,
                    onValueChange = { newVal ->
                        brightness = newVal
                        val c = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, newVal))
                        hexInput = String.format(Locale.US, "%06X", 0xFFFFFF and c)
                    }
                )

                OutlinedTextField(
                    value = hexInput,
                    onValueChange = { raw ->
                        val cleaned = raw.removePrefix("#").uppercase(Locale.US).filter { it in '0'..'9' || it in 'A'..'F' }.take(6)
                        hexInput = cleaned
                        if (cleaned.length == 6) {
                            try {
                                val parsedInt = android.graphics.Color.parseColor("#$cleaned")
                                val parsedHsv = FloatArray(3)
                                android.graphics.Color.colorToHSV(parsedInt, parsedHsv)
                                hue = parsedHsv[0]
                                saturation = parsedHsv[1]
                                brightness = parsedHsv[2]
                            } catch (_: Exception) {}
                        }
                    },
                    label = { Text("Hex Code", fontSize = 12.sp) },
                    prefix = { Text("#", fontWeight = FontWeight.Bold) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            val ctx = LocalContext.current
            Button(
                onClick = {
                    if (com.vtop.config.CapabilitiesProvider.onProfileHexEntered(ctx, hexInput)) {
                        onDismiss()
                    } else {
                        onColorSelected(selectedColor)
                    }
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = selectedColor,
                    contentColor = if (selectedColor.luminance() > 0.5f) Color.Black else Color.White
                )
            ) {
                Text("Apply", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        containerColor = MaterialTheme.colorScheme.surface
    )
}

@Composable
private fun ColorGradientSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    gradientColors: List<Color>,
    thumbColor: Color,
    onValueChange: (Float) -> Unit
) {
    val fraction = ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = if (valueRange.endInclusive > 1f) "${value.toInt()}°" else "${(fraction * 100).toInt()}%",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(valueRange) {
                    detectTapGestures { offset ->
                        val f = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                    }
                }
                .pointerInput(valueRange) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onValueChange(valueRange.start + f * (valueRange.endInclusive - valueRange.start))
                    }
                }
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(14.dp)
                    .clip(CircleShape)
                    .background(Brush.horizontalGradient(gradientColors))
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape)
            )
            Box(
                modifier = Modifier
                    .align(BiasAlignment(horizontalBias = (fraction * 2f) - 1f, verticalBias = 0f))
                    .size(22.dp)
                    .background(thumbColor, CircleShape)
                    .border(2.5.dp, Color.White, CircleShape)
                    .border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
            )
        }
    }
}