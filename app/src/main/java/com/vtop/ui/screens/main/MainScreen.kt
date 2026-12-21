@file:Suppress("SpellCheckingInspection", "UNUSED_VARIABLE")

package com.vtop.ui.screens.main

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.vtop.utils.AvatarManager
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.pullrefresh.PullRefreshIndicator
import androidx.compose.material.pullrefresh.pullRefresh
import androidx.compose.material.pullrefresh.rememberPullRefreshState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.glance.appwidget.updateAll
import androidx.navigation.NavController
import com.composables.icons.lucide.ArrowDownToLine
import com.composables.icons.lucide.ArrowUpRight
import com.composables.icons.lucide.CalendarDays
import com.composables.icons.lucide.ChartNoAxesColumnIncreasing
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Globe
import com.composables.icons.lucide.House
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.User
import com.composables.icons.lucide.LayoutGrid
import com.vtop.core.*
import com.vtop.logic.*
import com.vtop.models.*
import com.vtop.services.TTExport
import com.vtop.sync.SyncManager
import com.vtop.ui.components.OtpForm
import com.vtop.ui.screens.portal.VtopPortalScreen
import com.vtop.ui.theme.*
import com.vtop.utils.AppShortcuts
import com.vtop.utils.OutpassCacheManager
import com.vtop.utils.Vault
import com.vtop.widget.NextClassWidget
import com.vtop.ui.viewmodels.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalMaterialApi::class)
@SuppressLint("NewApi")
@Composable
fun MainScreen(
    navController: NavController,
    viewModel: MainViewModel = viewModel(),
    initialShortcutAction: String? = null,
    initialOutingType: String? = null,
    onShortcutConsumed: () -> Unit = {},
    onSyncClick: (String, Boolean) -> Unit,
    onLogoutClick: Runnable,
    outingHandler: OutingActionHandler,
    onOpenAdminTimetables: () -> Unit = { navController.navigate("admin_timetables") },
    onOpenProctorDetails: () -> Unit = { navController.navigate("proctor_details") },
    onOpenAdminMarks: () -> Unit = { navController.navigate("admin_marks") },
    onOpenAdminGrades: () -> Unit = { navController.navigate("admin_grades") },
    onOpenAdminGradeHistory: () -> Unit = { navController.navigate("admin_grade_history") },
    onOpenBiometricLog: () -> Unit = { navController.navigate("biometric_log") },
    onOpenAdminSyllabus: () -> Unit = { navController.navigate("admin_syllabus") },
    onOpenAdminCurriculum: () -> Unit = { navController.navigate("admin_curriculum") }
) {
    HomepagePermissionHandler()

    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()

    val timetable by viewModel.timetable.collectAsState()
    val attendanceData by viewModel.attendance.collectAsState()
    val examsData by viewModel.exams.collectAsState()
    val marksData by viewModel.marks.collectAsState()
    val historySummary by viewModel.historySummary.collectAsState()
    val historyItems by viewModel.historyItems.collectAsState()
    val outingsData by viewModel.outings.collectAsState()
    val profileStateValue by viewModel.profile.collectAsState()

    val syncStatus by viewModel.syncStatus
    val errorMsg by viewModel.appError

    val sharedPrefs = remember { context.getSharedPreferences("VTOP_PREFS", Context.MODE_PRIVATE) }
    var showHolidaysOnHome by remember { mutableStateOf(sharedPrefs.getBoolean("SHOW_HOLIDAYS_ON_HOME", true)) }
    var showCalculator by remember { mutableStateOf(false) }
    var selectedGradeDetailCourse by remember { mutableStateOf<GradeHistoryItem?>(null) }
    var shortcutOutpassFile by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(Unit) {
        if (sharedPrefs.contains("CUSTOM_ACCENT")) ThemeManager.customAccent.value = Color(sharedPrefs.getInt("CUSTOM_ACCENT", 0))
        if (sharedPrefs.contains("USE_DYNAMIC_COLOR")) ThemeManager.useDynamicColor.value = sharedPrefs.getBoolean("USE_DYNAMIC_COLOR", true)
        sharedPrefs.getString("APP_THEME", null)?.let { try { ThemeManager.themeMode.value = AppThemeMode.valueOf(it) } catch (_: Exception) {} }
    }

    val navItems = remember(uiState.showOutings) {
        val list = mutableListOf("HOME", "ATTENDANCE", "EXAMS", "MARKS")
        if (uiState.showOutings) list.add("OUTINGS")
        list.add("MORE")
        list.add("PROFILE")
        list
    }

    LaunchedEffect(initialShortcutAction) {
        val action = initialShortcutAction ?: return@LaunchedEffect
        when (action) {
            AppShortcuts.ACTION_TIMETABLE -> {
                onShortcutConsumed()
                shortcutOutpassFile = null
                showCalculator = false
                selectedGradeDetailCourse = null
                viewModel.updatePortalVisibility(false)
                viewModel.updateTab("HOME")
            }
            AppShortcuts.ACTION_SIMULATOR -> {
                onShortcutConsumed()
                shortcutOutpassFile = null
                showCalculator = false
                selectedGradeDetailCourse = null
                viewModel.updatePortalVisibility(false)
                navController.navigate("simulator")
            }
            AppShortcuts.ACTION_OUTINGS -> {
                onShortcutConsumed()
                shortcutOutpassFile = null
                showCalculator = false
                selectedGradeDetailCourse = null
                viewModel.updatePortalVisibility(false)
                viewModel.updateTab("OUTINGS")
            }
            AppShortcuts.ACTION_OUTPASS -> {
                onShortcutConsumed()
                val cachedOutings = outingsData.ifEmpty { Vault.getOutings(context) }
                val latestApproved = cachedOutings
                    .filter { OutpassCacheManager.isStrictlyApproved(it.status) }
                    .sortedByDescending { it.fromDate }
                    .firstOrNull { OutpassCacheManager.isPassCached(context, it.id) }

                val cachedFile = latestApproved?.let { OutpassCacheManager.getCachedPass(context, it.id) }
                    ?: File(context.filesDir, "outpasses")
                        .takeIf { it.exists() }
                        ?.listFiles { f -> f.isFile && f.extension.equals("pdf", ignoreCase = true) }
                        ?.maxByOrNull { it.lastModified() }

                if (cachedFile != null && cachedFile.exists()) {
                    shortcutOutpassFile = cachedFile
                } else {
                    viewModel.updateTab("OUTINGS")
                    Toast.makeText(context, "No cached approved outpass found.", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    var reminders by remember { mutableStateOf(ReminderManager.loadReminders(context)) }
    LaunchedEffect(uiState.currentTab) {
        if (uiState.currentTab == "PROFILE") reminders = ReminderManager.loadReminders(context)
    }

    val coroutineScope = rememberCoroutineScope()
    val handleSyncAndUpdateWidget = { screen: String, forceNewSession: Boolean ->
        onSyncClick(screen, forceNewSession)
        coroutineScope.launch { try { NextClassWidget().updateAll(context) } catch (_: Exception) {} }
        Unit
    }

    BackHandler(enabled = shortcutOutpassFile == null && !showCalculator && selectedGradeDetailCourse == null && (uiState.showPortal || (uiState.currentTab != "HOME" && !uiState.isProfileSubPage))) {
        if (uiState.showPortal) viewModel.updatePortalVisibility(false) else viewModel.updateTab("HOME")
    }

    val windowInfo = LocalWindowInfo.current
    val screenWidthPx = windowInfo.containerSize.width.toFloat()
    val screenHeightPx = windowInfo.containerSize.height.toFloat()

    val isRefreshing by remember { derivedStateOf { syncStatus != "IDLE" } }
    val pullRefreshState = rememberPullRefreshState(
        refreshing = isRefreshing,
        onRefresh = {
            if (isRefreshing) {
                Toast.makeText(context, "Sync already in progress ($syncStatus)", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "Starting sync...", Toast.LENGTH_SHORT).show()
                handleSyncAndUpdateWidget(uiState.currentTab, false)
            }
        }
    )

    LaunchedEffect(errorMsg) {
        if (errorMsg != null) {
            Toast.makeText(context, errorMsg, Toast.LENGTH_LONG).show()
            delay(5.seconds)
            AppState.appError.value = null
        }
    }

    Box(modifier = Modifier.fillMaxSize().systemBarsPadding().background(MaterialTheme.colorScheme.background)) {
        Box(modifier = Modifier.fillMaxSize().pullRefresh(pullRefreshState)) {
            val tabPadding = when (uiState.currentTab) {
                "HOME", "EXAMS", "MARKS", "OUTINGS", "MORE", "PROFILE", "ATTENDANCE" -> PaddingValues(0.dp)
                else -> PaddingValues(top = 80.dp, bottom = if (uiState.navStyle == "STATIC") 96.dp else 20.dp)
            }

            Box(modifier = Modifier.fillMaxSize().padding(tabPadding)) {
                when (uiState.currentTab) {
                    "HOME" -> {
                        timetable?.let {
                            Timetable(
                                timetable = it,
                                attendanceData = attendanceData,
                                examsData = examsData,
                                vtopClient = SessionManager.getSyncClient(),
                                showHolidays = showHolidaysOnHome
                            )
                        }
                    }
                    "ATTENDANCE" -> { Attendance(attendanceData = attendanceData, onLaunchSimulator = { navController.navigate("simulator") }) }
                    "EXAMS" -> { Exams(examsData) }
                    "MARKS" -> {
                        Marks(
                            marksData = marksData,
                            historySummary = historySummary,
                            historyData = historyItems,
                            timetable = timetable,
                            onOpenCalculator = { showCalculator = true },
                            onSelectCourse = { selectedGradeDetailCourse = it }
                        )
                    }
                    "OUTINGS" -> {
                        VtopOutingsTab(
                            outingsData = outingsData,
                            handler = outingHandler,
                            initialOutingType = initialOutingType
                        )
                    }
                    "MORE" -> {
                        MoreScreen(
                            onOpenFaculty = {
                                if (SessionManager.getSyncClient() != null) {
                                    navController.navigate("faculty")
                                } else {
                                    Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onOpenCoursePage = { navController.navigate("course_page") },
                            onOpenGradeView = { navController.navigate("grade_view") },
                            onOpenAdminTimetables = onOpenAdminTimetables,
                            onOpenProctorDetails = onOpenProctorDetails,
                            onOpenAdminMarks = onOpenAdminMarks,
                            onOpenAdminGrades = onOpenAdminGrades,
                            onOpenAdminGradeHistory = onOpenAdminGradeHistory,
                            onOpenSemesterTimetable = { navController.navigate("semester_timetable") },
                            onOpenBiometricLog = onOpenBiometricLog,
                            onOpenAdminSyllabus = onOpenAdminSyllabus,
                            onOpenAdminCurriculum = onOpenAdminCurriculum
                        )
                    }
                    "PROFILE" -> {
                        val profileMap = profileStateValue?.takeIf { it.isNotEmpty() } ?: Vault.getProfile(context)
                        val vtopClient = SessionManager.getSyncClient()

                        timetable?.let { currentTimetable ->
                            Profile(
                                onBack = { viewModel.updateTab("HOME") },
                                timetable = currentTimetable,
                                examsData = examsData,
                                onOpenPortal = { viewModel.updatePortalVisibility(true) },
                                currentTheme = ThemeManager.themeMode.value,
                                onThemeChange = { ThemeManager.themeMode.value = it },
                                useDynamicColor = ThemeManager.useDynamicColor.value,
                                onDynamicColorChange = { ThemeManager.useDynamicColor.value = it },
                                customAccent = ThemeManager.customAccent.value,
                                onAccentChange = { ThemeManager.customAccent.value = it },
                                currentNavStyle = uiState.navStyle,
                                onNavStyleChange = { viewModel.setNavStyle(it) },
                                mergeLabs = uiState.mergeLabs,
                                onMergeLabsChange = { viewModel.setMergeLabs(it) },
                                mergeMarks = uiState.mergeMarks,
                                onMergeMarksChange = { viewModel.setMergeMarks(it) },
                                showOutings = uiState.showOutings,
                                onShowOutingsChange = { viewModel.setShowOutings(it) },
                                showHolidaysOnHome = showHolidaysOnHome,
                                onShowHolidaysOnHomeChange = { showHolidaysOnHome = it },
                                onLogout = { onLogoutClick.run() },
                                profileData = profileMap,
                                selectedSemester = Vault.getSelectedSemester(context)[1] ?: "",
                                availableSemesters = Vault.getSemesterOptions(context),
                                onSemesterChange = { sem ->
                                    Vault.saveSelectedSemester(context, sem.id, sem.name)
                                    handleSyncAndUpdateWidget(uiState.currentTab, true)
                                },
                                onProfilePageChanged = { viewModel.updateProfileSubPage(it) },
                                currentRegNo = Vault.getCredentials(context)[0] ?: "",
                                currentPass = Vault.getCredentials(context)[1] ?: "",
                                onCredentialsSave = { _, _ -> },
                                reminders = reminders,
                                onDeleteReminder = { id ->
                                    val updated = reminders.filter { it.id != id }
                                    ReminderManager.saveReminders(context, updated)
                                    reminders = updated
                                    Toast.makeText(context, "Reminder deleted", Toast.LENGTH_SHORT).show()
                                },
                                lastSyncTime = Vault.getLastSyncTimestamp(context).toString(),
                                onSyncClick = { handleSyncAndUpdateWidget(uiState.currentTab, it) },
                                onStopSyncClick = {
                                    SyncManager.cancelActiveSync(context)
                                    Toast.makeText(context, "Stopping active sync...", Toast.LENGTH_SHORT).show()
                                },
                                isSyncRunning = isRefreshing,
                                onForceAttendanceSync = {
                                    if (syncStatus != "IDLE") {
                                        Toast.makeText(context, "A global sync is currently running.", Toast.LENGTH_SHORT).show()
                                        return@Profile
                                    }
                                    if (vtopClient == null) {
                                        Toast.makeText(context, "Session expired. Sync first.", Toast.LENGTH_SHORT).show()
                                        return@Profile
                                    }
                                    val semId = Vault.getSelectedSemester(context)[0] ?: ""
                                    val rawReg = Vault.getRegNo(context)
                                    val authorizedId = if (rawReg.isNotBlank() && rawReg != "-") rawReg else (Vault.getCredentials(context)[0] ?: "")

                                    viewModel.updateForceAttSync(true)
                                    coroutineScope.launch(Dispatchers.IO) {
                                        try {
                                            AttendanceSyncEngine.sync(context, vtopClient, semId, authorizedId, AttendanceSyncMode.FORCE_FULL, "ATT_FORCE")
                                            Vault.saveModuleSyncTimestamp(context, "ATTENDANCE")
                                            withContext(Dispatchers.Main) { Toast.makeText(context, "Attendance synced", Toast.LENGTH_SHORT).show() }
                                        } finally {
                                            withContext(Dispatchers.Main) { viewModel.updateForceAttSync(false) }
                                        }
                                    }
                                },
                                isForceAttendanceSyncing = uiState.isForceAttendanceSyncing,
                                onForceTimetableSync = {
                                    if (syncStatus != "IDLE") return@Profile
                                    if (vtopClient == null) return@Profile
                                    val semId = Vault.getSelectedSemester(context)[0] ?: ""

                                    viewModel.updateForceTTSync(true)
                                    coroutineScope.launch(Dispatchers.IO) {
                                        try {
                                            val html = vtopClient.fetchTimetableRawHtml(semId, null)
                                            if (!html.isNullOrBlank()) {
                                                TimetableRepository.update(context, TimetableParser.parse(html))
                                                Vault.saveModuleSyncTimestamp(context, "HOME")
                                                withContext(Dispatchers.Main) { Toast.makeText(context, "Timetable synced successfully", Toast.LENGTH_SHORT).show() }
                                            }
                                        } finally {
                                            withContext(Dispatchers.Main) { viewModel.updateForceTTSync(false) }
                                        }
                                    }
                                },
                                isForceTimetableSyncing = uiState.isForceTimetableSyncing,
                                vtopClient = vtopClient,
                                appError = errorMsg
                            )
                        }
                    }
                }
            }
            PullRefreshIndicator(refreshing = isRefreshing, state = pullRefreshState, modifier = Modifier.align(Alignment.TopCenter).padding(top = 80.dp), backgroundColor = MaterialTheme.colorScheme.surface, contentColor = MaterialTheme.colorScheme.primary)
        }
        Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(10f)) {
            GlobalTopBar(
                currentScreen = uiState.currentTab,
                onProfileClick = { viewModel.updateTab("PROFILE") },
                isProfileSubPage = uiState.isProfileSubPage,
                onOpenPortal = { viewModel.updatePortalVisibility(true) },
                onExportTimetable = {
                    val vtopClient = SessionManager.getSyncClient()
                    if (vtopClient == null) {
                        Toast.makeText(context, "Session expired. Please sync first.", Toast.LENGTH_SHORT).show()
                        return@GlobalTopBar
                    }

                    Toast.makeText(context, "Generating Timetable Image...", Toast.LENGTH_SHORT).show()

                    coroutineScope.launch(Dispatchers.Main) {
                        val result = TTExport.exportCurrentSemesterTimetable(context, vtopClient)

                        if (result.isSuccess) {
                            Toast.makeText(context, "Saved to Downloads folder!", Toast.LENGTH_SHORT).show()

                            val imageUri = result.getOrNull()
                            if (imageUri != null) {
                                try {
                                    val intent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(imageUri, "image/png")
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "No app found to open images.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        } else {
                            val error = result.exceptionOrNull()?.message ?: "Unknown error"
                            Toast.makeText(context, "Export failed: $error", Toast.LENGTH_LONG).show()
                        }
                    }
                }
            )
        }

        if (!uiState.currentTab.equals("PROFILE", ignoreCase = true)) {
            Box(modifier = Modifier.align(Alignment.TopCenter).fillMaxWidth().zIndex(10f)) {
                GlobalTopBar(
                    currentScreen = uiState.currentTab,
                    onProfileClick = { viewModel.updateTab("PROFILE") },
                    isProfileSubPage = uiState.isProfileSubPage,
                    onOpenPortal = { viewModel.updatePortalVisibility(true) },
                    onExportTimetable = {
                        val vtopClient = SessionManager.getSyncClient()
                        if (vtopClient == null) {
                            Toast.makeText(context, "Session expired. Please sync first.", Toast.LENGTH_SHORT).show()
                            return@GlobalTopBar
                        }

                        Toast.makeText(context, "Generating Timetable Image...", Toast.LENGTH_SHORT).show()

                        coroutineScope.launch(Dispatchers.Main) {
                            val result = TTExport.exportCurrentSemesterTimetable(context, vtopClient)

                            if (result.isSuccess) {
                                Toast.makeText(context, "Saved to Downloads folder!", Toast.LENGTH_SHORT).show()

                                val imageUri = result.getOrNull()
                                if (imageUri != null) {
                                    try {
                                        val intent = Intent(Intent.ACTION_VIEW).apply {
                                            setDataAndType(imageUri, "image/png")
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        Toast.makeText(context, "No app found to open images.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } else {
                                val error = result.exceptionOrNull()?.message ?: "Unknown error"
                                Toast.makeText(context, "Export failed: $error", Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                )
            }
        }

        if (uiState.navStyle == "STATIC" && uiState.currentTab != "PROFILE") {
            Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().zIndex(10f)) {
                BottomNavigation(uiState.currentTab, navItems) { viewModel.updateTab(it) }
            }
        }

        if (uiState.navStyle != "STATIC" && uiState.currentTab != "PROFILE") {
            Box(
                modifier = Modifier
                    .offset { IntOffset(uiState.dockOffset.x.roundToInt(), uiState.dockOffset.y.roundToInt()) }
                    .align(Alignment.BottomCenter).padding(bottom = 24.dp).zIndex(10f)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val newX = (uiState.dockOffset.x + dragAmount.x).coerceIn(-(screenWidthPx / 2f) + 30.dp.toPx(), (screenWidthPx / 2f) - 30.dp.toPx())
                            val newY = (uiState.dockOffset.y + dragAmount.y).coerceIn(-(screenHeightPx * 0.72f), 20.dp.toPx())
                            viewModel.updateDockOffset(Offset(newX, newY))
                        }
                    }
            ) { FloatingDockContainer(uiState.currentTab, navItems, uiState.dockOffset.x, uiState.dockOffset.y, screenWidthPx, screenHeightPx, handleSyncAndUpdateWidget) { viewModel.updateTab(it) } }
        }

        if (uiState.navStyle != "STATIC" && uiState.currentTab != "PROFILE") {
            Box(
                modifier = Modifier
                    .offset { IntOffset(uiState.dockOffset.x.roundToInt(), uiState.dockOffset.y.roundToInt()) }
                    .align(Alignment.BottomCenter).padding(bottom = 24.dp).zIndex(10f)
                    .pointerInput(Unit) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val newX = (uiState.dockOffset.x + dragAmount.x).coerceIn(-(screenWidthPx / 2f) + 30.dp.toPx(), (screenWidthPx / 2f) - 30.dp.toPx())
                            val newY = (uiState.dockOffset.y + dragAmount.y).coerceIn(-(screenHeightPx * 0.72f), 20.dp.toPx())
                            viewModel.updateDockOffset(Offset(newX, newY))
                        }
                    }
            ) { FloatingDockContainer(uiState.currentTab, navItems, uiState.dockOffset.x, uiState.dockOffset.y, screenWidthPx, screenHeightPx, handleSyncAndUpdateWidget) { viewModel.updateTab(it) } }
        }

        val otpResolver = viewModel.currentOtpResolver.value
        if (otpResolver != null) {
            var showCancelConfirm by remember { mutableStateOf(false) }
            if (showCancelConfirm) {
                AlertDialog(
                    onDismissRequest = { showCancelConfirm = false },
                    title = { Text("Cancel Sync?", fontWeight = FontWeight.Bold) },
                    text = { Text("Do you want to cancel the synchronization process?") },
                    confirmButton = {
                        TextButton(onClick = {
                            showCancelConfirm = false
                            otpResolver.cancel()
                            AppState.currentOtpResolver.value = null
                            SyncManager.cancelActiveSync(context)
                            navController.popBackStack()
                        }) { Text("Yes") }
                    },
                    dismissButton = { TextButton(onClick = { showCancelConfirm = false }) { Text("No") } },
                    containerColor = MaterialTheme.colorScheme.surface
                )
            }
            Box(modifier = Modifier.fillMaxSize().zIndex(100f)) {
                OtpForm(
                    otpLength = otpResolver.expectedLength,
                    onVerify = { otp -> otpResolver.submit(otp); AppState.currentOtpResolver.value = null },
                    onCancel = { showCancelConfirm = true }
                )
            }
        }

        AnimatedVisibility(
            visible = uiState.showPortal,
            enter = fadeIn(tween(150)) + slideInVertically(tween(300)) { it / 8 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(300)) { it / 8 },
            modifier = Modifier.fillMaxSize().zIndex(50f)
        ) {
            val portalClient = SessionManager.getPortalClient()
            if (portalClient != null) {
                VtopPortalScreen(vtopClient = portalClient, onBack = { viewModel.updatePortalVisibility(false) })
            } else {
                LaunchedEffect(Unit) {
                    val (newClient, _) = SessionManager.createClient(context, SessionType.PORTAL)
                    SessionManager.setPortalClient(newClient)
                }
                Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                    Text("Preparing VTOP Session...", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        AnimatedVisibility(
            visible = showCalculator,
            enter = fadeIn(tween(150)) + slideInVertically(tween(300)) { it / 8 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(300)) { it / 8 },
            modifier = Modifier.fillMaxSize().zIndex(50f)
        ) {
            CGPACalculatorSubView(
                historySummary = historySummary,
                historyData = historyItems,
                marksData = marksData,
                timetable = timetable,
                onBack = { showCalculator = false }
            )
        }
        AnimatedVisibility(
            visible = selectedGradeDetailCourse != null,
            enter = fadeIn(tween(150)) + slideInVertically(tween(300)) { it / 8 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(300)) { it / 8 },
            modifier = Modifier.fillMaxSize().zIndex(50f)
        ) {
            selectedGradeDetailCourse?.let { courseItem ->
                GradeDetailSubView(
                    course = courseItem,
                    historyData = historyItems,
                    onBack = { selectedGradeDetailCourse = null }
                )
            }
        }

        shortcutOutpassFile?.let { pdfFile ->
            InAppPdfViewer(pdfFile = pdfFile) {
                shortcutOutpassFile = null
            }
        }
    }
}

private fun formatRelativeSyncTime(timestampMillis: Long): String {
    if (timestampMillis <= 0L) return "Never synced"
    val diffMinutes = (System.currentTimeMillis() - timestampMillis) / 60000L
    return when {
        diffMinutes <= 1L -> "Synced just now"
        diffMinutes < 60L -> "Synced $diffMinutes mins ago"
        diffMinutes < 1440L -> "Synced ${diffMinutes / 60L} hrs ago"
        else -> "Synced ${diffMinutes / 1440L} days ago"
    }
}

@Composable
fun GlobalTopBar(
    currentScreen: String,
    onProfileClick: () -> Unit,
    onExportTimetable: () -> Unit = {},
    onOpenPortal: () -> Unit = {},
    isProfileSubPage: Boolean
) {
    if (isProfileSubPage || currentScreen.equals("PROFILE", ignoreCase = true)) return
    val context = LocalContext.current
    val syncStatus by AppState.syncStatus
    var subtitleText by remember { mutableStateOf("Loading...") }
    var staleHint by remember { mutableStateOf<String?>(null) }

    val normalizedModuleKey = remember(currentScreen) {
        when (currentScreen.uppercase(Locale.ROOT)) {
            "HOME", "ATTENDANCE", "EXAMS", "MARKS", "OUTINGS" -> currentScreen.uppercase(Locale.ROOT)
            else -> null
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(syncStatus, normalizedModuleKey, lifecycleOwner) {
        if (syncStatus != "IDLE") {
            subtitleText = syncStatus
            staleHint = null
        } else {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) {
                    val globalSyncMillis = Vault.getLastSyncTimestamp(context)
                    val moduleSyncMillis = normalizedModuleKey?.let { Vault.getModuleSyncTimestamp(context, it) } ?: 0L
                    val effectiveMillis = if (moduleSyncMillis > 0L) moduleSyncMillis else globalSyncMillis

                    subtitleText = formatRelativeSyncTime(effectiveMillis)
                    staleHint = if (
                        normalizedModuleKey != null &&
                        globalSyncMillis > 0L &&
                        moduleSyncMillis > 0L &&
                        (globalSyncMillis - moduleSyncMillis) > 120_000L
                    ) {
                        "Stale"
                    } else {
                        null
                    }
                    delay(60.seconds)
                }
            }
        }
    }

    val displayTitle = remember(currentScreen) {
        when (currentScreen.uppercase(Locale.ROOT)) {
            "HOME" -> "Timetable"; "ATTENDANCE" -> "Attendance"; "EXAMS" -> "Exam Schedule"
            "MARKS" -> "Marks & Grades"; "OUTINGS" -> "Outings"; "MORE" -> "More"; "PROFILE" -> "Settings"
            else -> currentScreen
        }
    }

    val pulseAlpha by animateFloatAsState(targetValue = if (syncStatus != "IDLE") 0.55f else 1f, animationSpec = tween(700), label = "syncPulse")

    Surface(modifier = Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text(text = displayTitle, color = MaterialTheme.colorScheme.onBackground, fontSize = 28.sp, fontWeight = FontWeight.Black)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = subtitleText,
                        color = if (staleHint != null) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = pulseAlpha),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    staleHint?.let { badge ->
                        Surface(
                            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
                            shape = RoundedCornerShape(6.dp)
                        ) {
                            Text(
                                text = badge,
                                color = Color(0xFFF59E0B),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
            }
            if (currentScreen != "PROFILE") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (currentScreen.uppercase(Locale.ROOT) == "HOME") {
                        IconButton(
                            onClick = onExportTimetable,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Lucide.ArrowDownToLine,
                                contentDescription = "Export Timetable",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = onOpenPortal,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Lucide.Globe,
                            contentDescription = "Open VTOP",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    val avatarVer by AvatarManager.avatarVersion
                    val topBarBitmap = remember(avatarVer) {
                        AvatarManager.loadActiveBitmap(context)
                    }

                    if (topBarBitmap != null) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onProfileClick() },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = topBarBitmap.asImageBitmap(),
                                contentDescription = "Profile",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape)
                            )
                        }
                    } else {
                        IconButton(
                            onClick = onProfileClick,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Lucide.User,
                                contentDescription = "Profile",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BottomNavigation(currentTab: String, availableTabs: List<String>, onSelect: (String) -> Unit) {
    val allTabs = listOf(
        Triple("HOME", "Home", Lucide.House),
        Triple("ATTENDANCE", "Attendance", Lucide.CircleCheck),
        Triple("EXAMS", "Exams", Lucide.CalendarDays),
        Triple("MARKS", "Marks", Lucide.ChartNoAxesColumnIncreasing),
        Triple("OUTINGS", "Outings", Lucide.ArrowUpRight),
        Triple("MORE", "More", Lucide.LayoutGrid)
    )

    val visibleTabs = allTabs.filter { availableTabs.contains(it.first) }
    val isCompact = visibleTabs.size >= 6

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isCompact) 12.dp else 16.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(24.dp)),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            visibleTabs.forEach { (screenId, label, icon) ->
                val isSelected = currentTab.equals(screenId, true)
                val tint by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    label = "navTint"
                )
                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.15f else 1f,
                    label = "navScale"
                )

                Column(
                    modifier = Modifier
                        .weight(if (isCompact && isSelected) 1.35f else 1f)
                        .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onSelect(screenId) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = tint,
                        modifier = Modifier
                            .size(if (isCompact) 22.dp else 24.dp)
                            .graphicsLayer(scaleX = scale, scaleY = scale)
                    )
                    if (!isCompact || isSelected) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = label,
                            color = tint,
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.Black else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FloatingDockContainer(currentScreen: String, items: List<String>, offsetX: Float, offsetY: Float, screenWidthPx: Float, screenHeightPx: Float, onSyncClick: (String, Boolean) -> Unit, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val position = remember(offsetX, offsetY) {
        when {
            offsetX < -(screenWidthPx * 0.35f) -> DockPosition.LEFT; offsetX > (screenWidthPx * 0.35f) -> DockPosition.RIGHT
            offsetY < -(screenHeightPx * 0.7f) -> DockPosition.TOP; else -> DockPosition.BOTTOM
        }
    }
    val transformOrigin = when (position) {
        DockPosition.LEFT -> TransformOrigin(0f, 0.5f); DockPosition.RIGHT -> TransformOrigin(1f, 0.5f)
        DockPosition.TOP -> TransformOrigin(0.5f, 0f); else -> TransformOrigin(0.5f, 1f)
    }

    Layout(
        content = {
            val rotation = when (position) { DockPosition.LEFT -> -90f; DockPosition.RIGHT -> 90f; else -> 0f }
            val isVertical = position == DockPosition.LEFT || position == DockPosition.RIGHT

            Box(modifier = Modifier.size(width = if (isVertical) 44.dp else 160.dp, height = if (isVertical) 160.dp else 44.dp), contentAlignment = Alignment.Center) {
                Card(modifier = Modifier.requiredSize(width = 160.dp, height = 44.dp).graphicsLayer { rotationZ = rotation }.clickable { expanded = !expanded }, shape = RoundedCornerShape(22.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)), border = BorderStroke(1.dp, AppColors.glassBorder)) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Text(text = currentScreen.uppercase(Locale.getDefault()), color = MaterialTheme.colorScheme.onBackground, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 1.sp, maxLines = 1)
                        Icon(imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp).padding(start = 4.dp))
                    }
                }
            }

            Box {
                AnimatedVisibility(visible = expanded, enter = fadeIn() + scaleIn(transformOrigin = transformOrigin, animationSpec = tween(200)), exit = fadeOut() + scaleOut(transformOrigin = transformOrigin, animationSpec = tween(150))) {
                    Card(modifier = Modifier.width(200.dp), shape = RoundedCornerShape(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)), border = BorderStroke(1.dp, AppColors.glassBorder)) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            items.filter { it != "PROFILE" }.forEach { item ->
                                val isSelected = currentScreen.equals(item, ignoreCase = true)
                                Text(text = item, modifier = Modifier.fillMaxWidth().clickable { onSelect(item); expanded = false }.padding(14.dp), color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground, fontSize = 13.sp, fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium)
                                if (items.last() != item) HorizontalDivider(color = AppColors.glassBorder.copy(alpha = 0.2f))
                            }
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = { onSyncClick(currentScreen, false); expanded = false }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = AppColors.glassBg)) {
                                Icon(Icons.Default.Refresh, contentDescription = "Profile", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(8.dp))
                                Text("Sync", color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val handlePlaceable = measurables[0].measure(constraints)
        val menuPlaceable = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        layout(handlePlaceable.width, handlePlaceable.height) {
            handlePlaceable.place(0, 0)
            val spacing = 12.dp.roundToPx()
            when (position) {
                DockPosition.TOP -> menuPlaceable.place(x = (handlePlaceable.width - menuPlaceable.width) / 2, y = handlePlaceable.height + spacing)
                DockPosition.BOTTOM -> menuPlaceable.place(x = (handlePlaceable.width - menuPlaceable.width) / 2, y = -menuPlaceable.height - spacing)
                DockPosition.LEFT -> menuPlaceable.place(x = handlePlaceable.width + spacing, y = (handlePlaceable.height - menuPlaceable.height) / 2)
                DockPosition.RIGHT -> menuPlaceable.place(x = -menuPlaceable.width - spacing, y = (handlePlaceable.height - menuPlaceable.height) / 2)
            }
        }
    }
}

@Composable
fun HomepagePermissionHandler() {
    val context = LocalContext.current
    var currentStep by remember { mutableIntStateOf(0) }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { currentStep = 1 }
    val alarmLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { currentStep = 2 }

    LaunchedEffect(currentStep) {
        when (currentStep) {
            0 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val status = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    if (status != PackageManager.PERMISSION_GRANTED) { notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } else { currentStep = 1 }
                } else { currentStep = 1 }
            }
            1 -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
                    if (!alarmManager.canScheduleExactAlarms()) {
                        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply { data = "package:${context.packageName}".toUri() }
                        alarmLauncher.launch(intent)
                    } else { currentStep = 2 }
                } else { currentStep = 2 }
            }
        }
    }
}