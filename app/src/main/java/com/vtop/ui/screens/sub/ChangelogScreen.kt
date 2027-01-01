@file:Suppress("SpellCheckingInspection")

package com.vtop.ui.screens.sub

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class ReleaseLog(
    val version: String,
    val tag: String,
    val date: String,
    val features: List<String> = emptyList(),
    val fixes: List<String> = emptyList()
) {
    val url: String get() = "https://github.com/vrmanideep/vtop-app/releases/tag/$tag"
}

private enum class ChangelogFilter(val label: String) {
    ALL("All"),
    FEATURES("Features"),
    FIXES("Fixes")
}

val releaseHistory = listOf(
    ReleaseLog(
        version = "Version 1.3.2",
        tag = "v1.3.2",
        date = "31 Dec 2026",
        features = listOf(
            "Redesigned the login, OTP verification, semester selection, and onboarding flow with pure AMOLED dark and light Material 3 styling, wider layout margins, and a new VTOP monogram badge.",
            "Embedded Cloudflare Turnstile verification directly inside the login screen above the Continue button, and replaced the global overlay permission prompt with a themed native dialog for in-app re-verification.",
            "Added onboarding controls to choose between the Floating Pill and Classic navigation bar, switch theme modes (System/Light/Dark), and pick Dynamic Color, accent presets, or a custom HSV/Hex accent color.",
            "Cleaned up the semester picker to show clean semester names with a Profile-tab hint, and paired Forgot password? with an Open VTOP link that opens in Chrome Custom Tabs."
        ),
        fixes = listOf(
            "Added automatic re-login with a fresh CSRF token and single retry in VtopClient when a request hits an expired session, 404, or Cloudflare challenge, and fail-fast handling when a Turnstile token is empty.",
            "Removed the SYSTEM_ALERT_WINDOW overlay permission and prompt; background syncs that hit Turnstile now post a tap-to-verify notification that opens the app and resumes syncing in the foreground.",
            "Cleared incomplete credentials and reset back to the login screen if semester selection is abandoned or fails, preventing launches into the main app with no data.",
            "Fixed base64 avatar decoding by stripping data URI prefixes and whitespace before decoding."
        )
    ),
    ReleaseLog(
        version = "Version 1.3.1",
        tag = "v1.3.1",
        date = "30 Dec 2026",
        features = listOf(
            "VTOP login now solves Cloudflare Turnstile automatically, and the in-app portal routes traffic through a local OkHttp reverse proxy so sessions stay valid more reliably.",
            "Redesigned Next Class and Outing Tracker home screen widgets for AMOLED dark and light modes, complete with vector icons, dynamic accent buttons, responsive 2×2 / 4×4 layouts, and sharper previews.",
            "Major UI overhaul for Profile, Full Profile (with hostel details, avatar cropping/sync, and zoomable photos), Course Page & Saved Files, and Biometric Log (now a clean vertical timeline with 12-hour times).",
            "Consistent pure AMOLED cards across Attendance, Exams, Marks (with gradient progress bars), Outings (inline View Outpass + Download/Share actions), and Academic Calendar semantic event colors.",
            "Redesigned Grade Detail View with clearer course metadata, final grade badge hierarchy, and weighted score breakdown.",
            "Converted OTP and Manage Credentials into modal bottom sheets, moved More and Preferences into Profile subpages, added gzip-decoded previews with HTML download in Telemetry, and gated internal IDs behind Developer Options."
        ),
        fixes = listOf(
            "Faster cold start: removed the blocking splash delay, moved startup init off the main thread, and stopped auto-syncing every time the app launches.",
            "Tapping an outpass from the widget now opens the exact outpass PDF by ID—or jumps to Outings and auto-downloads it if not cached yet.",
            "Fixed repeated vibration pulses when swiping left to cancel a pending outing request.",
            "Hardened session checks so expired logins trigger auto-login cleanly, lowered OkHttp connect timeout to 12s for faster cellular failure handling, and fixed the weekend outing form-data key typo.",
            "Cut redundant sync calls in Outings and Academic Calendar, kept the semester picker visible while loading, and fixed shortcut navigation so open PDF viewers/overlays dismiss properly.",
            "Centralized course matching in AllRepo to preserve exact registered slots, fixed the FlowRow crash in Course Detail, and ensured MERGE_MARKS defaults to false."
        )
    ),
    ReleaseLog(
        version = "Version 1.3.0",
        tag = "v1.3.0",
        date = "17 Dec 2026",
        features = listOf(
            "VTOP Portal now has one-tap buttons for Light/Dark theme, Mobile/Desktop view and Refresh. Long-press Refresh to start a fresh session.",
            "The portal reuses your active login, so you see fewer captcha and OTP prompts when opening it or switching views.",
            "Outings now work with VTOP's redesigned General, Vacation and Hostel Leave pages.",
            "Back-to-back holidays and vacation days now show as a single card on Home, with the date range and number of days.",
            "The Outings button is now simply labelled \"New\".",
            "Faculty Directory is cleaner: Cabin Lookup is gone and the filters show only schools."
        ),
        fixes = listOf(
            "Better battery life: background timers now pause when you're not using the screen, and the looping clash badge animation is gone.",
            "The PDF viewer uses less memory.",
            "Smoother scrolling in Attendance, Exams, Marks and Timetable.",
            "Auto-sync settings now consistently default to 12 hours.",
            "Faculty photos now show up more reliably, including in Timetable.",
            "Tapping a widget now returns you to the open app instead of restarting it.",
            "Fixed the Mobile/Desktop view messages showing the wrong way round."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.9",
        tag = "v1.2.9",
        date = "16 Dec 2026",
        features = listOf(
            "Redesigned the Bunk Simulator with a Material 3 dark theme, sentence-case typography, custom attendance target input, vertical projections across all pending exams (CAT-1, CAT-2, FAT, and custom dates), and a single-pass simulation engine.",
            "Added registered-course faculty detail caching via VTOP with a 7-day TTL and a full Faculty Profile bottom sheet featuring a circular photo, WhatsApp-style tap-to-enlarge viewer, one-tap email/call actions, open hours, and tap-to-copy fields.",
            "Added a two-level Credits Distribution tracker inside Marks & Grades History with sub-basket breakdowns, curriculum mappings, basket filter chips, multi-mode sorting, and an ungraded credits projection toggle.",
            "Added an OutingTrackerWidget home screen widget with approval stage tracking and direct outpass shortcuts, and enhanced NextClassWidget with live attendance percentages, safe-to-skip badges, and widget picker previews.",
            "Added a Saved Files viewer in Course Page with directory tree browsing, search, multi-mode sorting, and system Downloads folder access.",
            "Added JSON backup export and restore in Profile for theme, accent color, navigation, sync toggles, calendar templates, and course reminders.",
            "Added ZIP archive export with manifest metadata, external log archive import, and bulk session deletion in the Telemetry viewer.",
            "Added stale-data indicators in the top bar, a stop-sync control in Profile, and isolated per-module sync error handling with pre-flight network checks."
        ),
        fixes = listOf(
            "Triggered automatic initial session sync on cold app launch when saved credentials are present.",
            "Fixed dynamic launcher shortcut intent routing across cold and warm launches and added a direct Outpass shortcut.",
            "Preserved VtopException subclass names in R8 release builds and enriched telemetry error metadata for transient login failures."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.8",
        tag = "v1.2.8",
        date = "13 Dec 2026",
        features = listOf(
            "Added Academic Calendar synchronization with semester selection, monthly schedule parsing, and offline semester caching.",
            "Added \"Not Posted\" rows and a filter chip in Attendance Full History by cross-referencing timetable slots and academic calendar schedules without affecting attendance percentages or skip budgets.",
            "Upgraded the Telemetry viewer with live auto-tailing for active sessions, paired request/response inspection with copy actions, individual session deletion, newest-first sorting, and detailed HTTP exception/cause logging.",
            "Enhanced Admin Timetables with a live VTOP WebView preview, direct PNG export, periodic auto-refresh automation with live logs, a year-grouped semester picker, and a collapsible header.",
            "Moved Release Notes directly into the Profile System section and cut sync latency with a 7-day cache gate and parallel API pagination for faculty data."
        ),
        fixes = listOf(
            "Routed all manual, background, initial, exam, and outing syncs through VtopSyncWorker with serialized execution, synchronized auto-login, silent recovery from transient 404 login redirects, and cleaner marks syncing.",
            "Preserved Telemetry model serialization under R8 release minification, flushed initial session events immediately, and guarded the Telemetry viewer against legacy minified session logs.",
            "Fixed false Gmail OTP triggers and login origin headers."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.7",
        tag = "v1.2.7",
        date = "08 Dec 2026",
        features = listOf(
            "Added a View Full Profile sub-view displaying complete personal, address, educational, family, parent, and proctor details with photo avatars, ID masking, and tap-to-copy fields.",
            "Redesigned the CGPA Calculator with swipeable In Progress and Past Semesters sub-tabs, automatic detection of ungraded semesters, sequential semester-by-semester CGPA progression, per-attempt CGPA inclusion toggles, compact grade dropdowns, and a scrollable GPA trend chart.",
            "Redesigned the Telemetry viewer to match the app's dynamic Material 3 theme with an HTTP Network Inspector, latency waterfall bars, a session picker bottom sheet, structured level/module filters, and an arrow-toggled overview header.",
            "Replaced the Profile semester picker dialog with a year-grouped bottom sheet."
        ),
        fixes = listOf(
            "Updated Timetable parsing to support VTOP's updated course table column layout.",
            "Added persistent caching and background prefetching for Biometric Log records, normalized single-tap DatePicker selection, auto-restored sessions when needed, cancelled stale date fetches on rapid date changes, and fixed pull-to-refresh handling."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.6",
        tag = "v1.2.6",
        date = "06 Dec 2026",
        features = listOf(
            "Added a Biometric Log viewer for checking daily hostel and campus biometric punch records by date.",
            "Split VtopOutingsTab into General, Vacation, and Weekend tabs with a 3-option FAB menu, added full Vacation request submission and deletion support, and linked overlapping date conflicts directly to the existing outing card.",
            "Added automatic 2–30 character (including symbol) OTP extraction from VTOP Gmail messages and updated OtpForm to a paste-friendly text field with 2–30 character validation."
        ),
        fixes = listOf(
            "Activated StudentLeaveSelection before fetching or submitting General and Vacation forms, surfaced VTOP SweetAlert success and error messages on outing submission and cancellation, persisted the last sync timestamp on foreground sync completion, and removed duplicate exam seating notifications."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.5",
        tag = "v1.2.5",
        date = "4 Dec 2026",
        features = listOf(
            "Added a reusable inline semester picker with per-semester caching and on-demand loading across Attendance, Exams, Marks, Course Page, Grade View, and Semester Timetables.",
            "Added a Semester Timetables view under More with schedule and registered-course tabs plus PNG timetable export for any selected semester.",
            "Added a Grade View screen under More displaying semester SGPA, course grade badges, and detailed grade breakdowns with class bell curves.",
            "Added pull-to-refresh support across Course Page, Course Page Settings, Grade View, Faculty, and Semester Timetables scoped to the active semester."
        ),
        fixes = listOf(
            "Fixed attendance cache invalidation when class IDs or timetable attendance start dates change during add/drop, and bypassed stale cache entries on full attendance syncs.",
            "Prevented resource leaks, filename collisions, and missing root elements during timetable and HTML exports.",
            "Wired the retry action on empty faculty states and kept semester-scoped views on the currently selected semester during refreshes."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.4",
        tag = "v1.2.4",
        date = "30 Nov 2026",
        features = listOf(
            "Added offline-first hostel outpass caching that persists approved PDFs in internal storage, auto-caches upcoming approved passes during foreground and background syncs, and automatically prunes expired passes.",
            "Enhanced Outing Approved notifications with direct View Pass and Share actions via FileProvider, and unified outing status-change notifications across both foreground and background syncs.",
            "Added a full-screen UpdateSubView for in-app updates along with automated background update notifications.",
            "Added a bell curve toggle, inline controls, and area-under-curve display to the Grade Detail view.",
            "Displayed the semester commencement date on pre-commencement days across the Home timetable, Next Class card, and Next Class home screen widget."
        ),
        fixes = listOf(
            "Enforced strict warden-approval guardrails before calling any VTOP pass download endpoint so pending or mentor-forwarded requests are never fetched prematurely.",
            "Prevented duplicate outing notifications when intermediate approval states are skipped between syncs.",
            "Enforced the Tuesday 12:00 AM to Friday 11:59 PM eligibility window before opening the Weekend Outing form, updated Weekend outings to a 3-step approval journey, and applied VTOP's 20-character and date-range limits.",
            "Fixed Academic Calendar title matching so holidays containing 'cat' (such as Winter Vacation) are not mislabeled as CAT - I exams.",
            "Cleaned up General and Weekend outing card headers and raised the New Request FAB clearance above the bottom navigation bar."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.3",
        tag = "v1.2.3",
        date = "29 Nov 2026",
        features = listOf(
            "Added a complete in-app Course Page browser under the new More hub to view semester courses, faculty/slot sections, lecture schedules, and download materials with persistent disk or auto-expiring cache storage.",
            "Implemented a background Course Auto-Download Engine with interval and daily scheduled WorkManager tasks, Wi-Fi-only constraints, multi-faculty naming suffixes, and full-screen deleted/forgotten file managers.",
            "Built a full-screen Grade Detail View featuring a Gaussian class distribution bell curve, estimated percentile, class mean/SD stats, grade cutoffs, and component mark breakdowns.",
            "Introduced semester-wise academic transcript tracking across multiple course attempts and replaced the external CGPA link with an in-app CGPA & SGPA Predictor with interactive charts and Grade_History.pdf export.",
            "Converted the Bunk Simulator calculation dialog into a full-screen sub-view, initiated projections from exact course start dates, and enabled interactive overrides for historically posted classes.",
            "Added a custom HSV/Hex accent color picker in Appearance settings and a toggle to show or hide holidays on the Home timetable.",
            "Added native pull-to-refresh support across Grade Detail, CGPA Calculator, and Bunk Simulator sub-views, along with themed exam-type section separators."
        ),
        fixes = listOf(
            "Required active network connectivity for scheduled exam seat sync workers and removed duplicate seat allotment notifications.",
            "Fixed Bunk Simulator math to evaluate Present, On Duty, and Absent deltas independently without double-counting past absences, and allowed projections from 0/0 when attendance history is unavailable.",
            "Resolved Academic Calendar date parsing for uppercase month names and properly isolated standard exam periods from instructional Lab FAT days.",
            "Cleared same-day exam urgency indicators once the exam start time has passed and removed shadow glow artifacts on flat exam cards.",
            "Prevented R8/ProGuard deserialization crashes in Grade Detail caching by replacing Gson with null-safe JSONObject parsing.",
            "Displayed preparation-day status on the Home screen during exam gaps and adapted the Classic bottom navigation bar for 6 tabs."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.2",
        tag = "v1.2.2",
        date = "06 Oct 2026",
        features = listOf(
            "Added an interactive detailed calculation table dialog in the Bunk Simulator, allowing direct day-by-day class toggling (+ Add / - Bunk).",
            "Introduced actionable push notifications with deep links to open VTOP directly when an account is locked or credentials expire.",
            "Implemented an in-app credentials update dialog to seamlessly recover from foreground sync errors without forcing a complete logout."
        ),
        fixes = listOf(
            "Resolved infinite background retry loops and account lockouts by sanitizing VTOP error responses and gracefully halting failed syncs.",
            "Prevented notification spam on fresh logins by suppressing background alerts when the local data cache is empty.",
            "Calculated true course mark totals dynamically by summing individual scraped weightage components.",
            "Fixed holiday detection in the Bunk Simulator to correctly treat Lab FAT and CAT vacation periods as instructional days.",
            "Ensured manual syncs instantly apply new credentials by forcing a fresh client session.",
            "Automated the dismissal of lingering authentication error notifications upon a successful login."
        )
    ),
    ReleaseLog(
        version = "Version 1.2.1",
        tag = "v1.2.1",
        date = "18 Sep 2026",
        features = listOf(
            "Added custom date support for Bunk Simulator to calculate attendance until a selected exam or custom date",
            "Bunk Simulator now remembers your selected target preference across app sessions"
        )
    ),
    ReleaseLog(
        version = "Version 1.2.0",
        tag = "v1.2.0",
        date = "04 Sep 2026",
        features = listOf(
            "Implemented process death recovery, reactive cookie sync, and a native PDF viewer for the VTOP portal.",
            "Added swipe-to-dismiss functionality for in-app download notifications.",
            "Overhauled the academic calendar list layout to a unified OLED card aesthetic.",
            "Overhauled the outings request wizard and locked the true AMOLED black theme.",
            "Added dynamic card shadows, native filter chips, and pulsing clash alerts to the exams screen.",
            "Added a collapsing monochromatic status banner and horizontal swipe for course types in attendance.",
            "Revamped the portal download tracker with real-time byte metrics and system tray synchronization."
        ),
        fixes = listOf(
            "Resolved outpass download failures and optimized file handling using secure cache routing.",
            "Overhauled WebView stability, implemented OOM crash recovery, and fixed AJAX session timeouts.",
            "Refined faculty directory UI, forced caching resets, and upgraded the hybrid matching logic.",
            "Optimized timetable class tile centering and scroll targeting to eliminate visible UI jumps.",
            "Applied lab weightage to the attendance bunk predictor and fixed percentage parsing errors.",
            "Cleaned up holiday text formatting in the Next Class widget.",
            "Resolved various lint warnings, redundant null checks, and legacy math functions across the app."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.16",
        tag = "v1.1.16",
        date = "26 Aug 2026",
        features = listOf(
            "Added automatic smart renaming and MIME-type correction for files downloaded from the VTOP portal.",
            "Added native background calendar syncing with automatic exam seat updates and 30-minute system alarms.",
            "Added \"Open Hours\" to the faculty directory, along with stealth searching by Employee ID.",
            "Added a 1-tap export button to save the timetable to the gallery as a PNG image.",
            "Added instantaneous background sync immediately after login using active session cookies.",
            "Added an 18-second background polling loop for automated Gmail OTP extraction.",
            "Transitioned to a 100% local, serverless architecture by removing Firebase dependencies."
        ),
        fixes = listOf(
            "Fixed false-positive faculty matches in the Timetable using a strict word-based intersection algorithm.",
            "Fixed VTOP firewall IP bans by introducing back-off delays during automatic login retries.",
            "Fixed SharedPreferences bloat and disk I/O degradation with aggressive cookie garbage collection.",
            "Fixed the Next Class widget to correctly display multiple exams scheduled on the same day.",
            "Fixed exam ID collisions, phantom clashes, and TBC parsing errors in the seat scheduler.",
            "Fixed OkHttpClient race conditions and added background notification fallbacks for blocked background workers.",
            "Aligned the timetable attendance sheet UI with the main page and restored full history visibility.",
            "Shifted timetable faculty details to load instantly from an offline disk cache."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.15",
        tag = "v1.1.15",
        date = "14 Aug 2026",
        features = listOf(
            "Added onboarding flow with improved authentication and security lock support.",
            "Added independent portal sessions with isolated authentication and a portal parallel session setting.",
            "Added multi-session VTOP support with isolated cookie storage for sync and portal sessions.",
            "Added Bunk Simulator support for unposted gap days.",
            "Added shared optimized and force-full attendance synchronization.",
            "Added a modern Academic History screen and redesigned Profile screen with a settings dashboard and sheets."
        ),
        fixes = listOf(
            "Fixed login error handling for invalid username/password and invalid captcha responses.",
            "Fixed profile state caching issues that could prevent profile data from being displayed.",
            "Fixed timetable padding and improved timetable layout behavior.",
            "Improved empty-state refresh behavior for Marks and Exams.",
            "Prevented attendance data loss when VTOP returns a failed or invalid response.",
            "Stabilized synchronization pipelines and improved VTOP session isolation.",
            "Improved Portal sub-screen and UI component stability."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.14",
        tag = "v1.1.14",
        date = "25 Jul 2026",
        features = listOf(
            "Added Bunk Simulator with exam-aware attendance projections.",
            "Added multi-day bunk simulation with per-class Attend/Bunk controls.",
            "Added optimized attendance syncing with cached attendance reuse and periodic verification.",
            "Added automatic faculty data fetching when faculty information is unavailable locally."
        ),
        fixes = listOf(
            "Removed stale pending outing requests incorrectly preventing new outing requests.",
            "Improved Outing cards with clearer leave date and time information."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.13",
        tag = "v1.1.13",
        date = "20 Jul 2026",
        fixes = listOf(
            "Fixed Weekend outings not appearing in the app."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.12",
        tag = "v1.1.12",
        date = "18 Jul 2026",
        features = listOf(
            "Added persistent display mode preferences for the VTOP Portal."
        ),
        fixes = listOf(
            "Fixed app crashing on fresh install due to absence of faculty.json",
            "Fixed app crashing on Weekend Outing tab",
            "Fixed VTOP Portal desktop mode not being restored correctly after reopening.",
            "Improved WebView desktop and mobile mode initialization."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.11",
        tag = "v1.1.11",
        date = "16 Jul 2026",
        features = listOf(
            "Improved Faculty Directory with searchable VIT-AP faculty information.",
            "Improved VTOP Portal shortcut within the Profile section.",
            "Migrated Academic Calendar and Faculty data to the new storage architecture."
        ),
        fixes = listOf(
            "Fixed Profile navigation and Android back behavior across nested pages.",
            "Removed duplicate top bars from Profile child screens.",
            "Fixed Portal launch stability and navigation issues.",
            "Improved timetable export reliability and rendering.",
            "Resolved multiple legacy storage references after the architecture migration.",
            "General bug fixes, performance improvements and UI polish."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.10",
        tag = "v1.1.10",
        date = "01 Jul 2026",
        features = listOf(
            "New Telemetry System for structured application diagnostics and session-based logging.",
            "Integrated Telemetry Viewer with filtering, session browsing, and log inspection.",
            "Redesigned Profile navigation with native in-page transitions and Android back support."
        ),
        fixes = listOf(
            "Improved Profile subpage navigation consistency.",
            "Reduced navigation latency by replacing nested NavHost usage within the Profile section.",
            "Fixed LeaveId parse errors in general outings",
            "General UI polish and stability improvements."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.9",
        tag = "v1.1.9",
        date = "19 Jun 2026",
        features = listOf(
            "Implemented new structured JSON OTA update engine.",
            "Native Compose update dialogs.",
            "Removed external Markdown rendering dependency for OTA dialogs."
        ),
        fixes = listOf(
            "Fixed Academic Calendar bug where Lab FATs were merging into Instructional Days.",
            "Fixed back-stack navigation issues across the app."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.8",
        tag = "v1.1.8",
        date = "18 Jun 2026",
        features = listOf(
            "Academic Calendar Overhaul: Complete rewrite of the calendar system with native Modal Bottom Sheet UI for navigating historical data.",
            "Gmail OTP Auto-Resolve: Automated OTP verification using linked student Gmail.",
            "Smart Session Recovery: Added auto-healing logic; the app will now attempt to silently re-authenticate if a session expires during a sync.",
            "Pull-to-Refresh: Added pull-to-refresh functionality and manual sync buttons for Calendar and Timetable modules.",
            "Progress Tracking: Added visual progress bars for batch sync operations.",
            "Widget Optimizations: Improved reliability for home screen widgets."
        ),
        fixes = listOf(
            "Fixed persistent Shared Preferences errors.",
            "Fixed calculation logic errors in Bunk Simulator.",
            "Resolved network timeout issues (SocketTimeoutException) during Timetable to PNG exports.",
            "Fixed UI positioning for Dropdown menus in Profile settings."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.7",
        tag = "v1.1.7",
        date = "26 May 2026",
        fixes = listOf(
            "Deleted auto download of Outpass upon approval."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.6",
        tag = "v1.1.6",
        date = "25 May 2026",
        features = listOf(
            "Directly download timetable via Download button in Home tab."
        ),
        fixes = listOf(
            "Timetable opening on random dates instead of automatically focusing on today.",
            "Weekend outings not appearing after sync due to VTOP weekend outing structure changes.",
            "Merged timetable slots (e.g., TCC+TCC1, TAA+TAA1) getting truncated in UI.",
            "Incorrect timetable merge handling for consecutive theory/lab sessions.",
            "Attendance screen using outdated scaffold spacing, causing squeezed layouts.",
            "Holiday data not loading correctly from academic calendar assets.",
            "Semester dialog failing to display/select semesters properly.",
            "Timetable cards visually misaligned and left-biased.",
            "Weekend Outing parser failing.",
            "Multiple overlay/glass spacing inconsistencies across screens.",
            "Duplicate scroll behaviors interfering with auto-scroll-to-today.",
            "Various Compose state propagation and recomposition issues."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.5",
        tag = "v1.1.5",
        date = "12 May 2026",
        features = listOf(
            "Customizable background Auto-Sync intervals (None, 1 hr, 2 hrs, 4 hrs, 8 hrs) accessible via the Profile tab.",
            "Swipe-to-cancel for pending outpasses featuring mechanical vibration feedback and a safety confirmation dialog.",
            "Automatic outpass PDF background downloads and push notifications upon Warden/Mentor approval.",
            "Faculty cabin and email details natively integrated inside Timetable Exam Cards.",
            "Dynamic approval journey labels for tracking outpass statuses.",
            "Modern Material 3 Date and Time pickers for leave requests.",
            "In-app browser (Chrome Custom Tabs) for the CGPA Calculator.",
            "Course distribution tags displayed in Grade History cards."
        ),
        fixes = listOf(
            "Grade History parser mistakenly displaying student profile info as a course.",
            "Timetable wiping out regular classes too early; now correctly shows \"Preparation Day\".",
            "Outpass downloading failed.",
            "Outpass auto-download triggering repeatedly instead of exactly once upon approval.",
            "UI text overflow in grade history circles."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.4",
        tag = "v1.1.4",
        date = "09 May 2026",
        features = listOf(
            "Faculty page"
        ),
        fixes = listOf(
            "Login using custom username apart from register number."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.3",
        tag = "v1.1.3",
        date = "08 May 2026",
        features = listOf(
            "OTP bypass via Gmail API and OAuth sign-in.",
            "Notification service for exams, login errors."
        ),
        fixes = listOf(
            "Login issues.",
            "OTP handling.",
            "Widget sync issues."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.2",
        tag = "v1.1.2",
        date = "04 May 2026",
        features = listOf(
            "Migrated from GitHub API to Firebase for OTA updates."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.1",
        tag = "v1.1.1",
        date = "30 Apr 2026",
        fixes = listOf(
            "Dark Mode's background color is now completely AMOLED black."
        )
    ),
    ReleaseLog(
        version = "Version 1.1.0",
        tag = "v1.1.0",
        date = "30 Apr 2026",
        features = listOf(
            "Academic Calendar View"
        ),
        fixes = listOf(
            "Date Parsing error in Exams that caused the app to crash.",
            "Widget syncing issue.",
            "VTOP Webview failing on OTP requirement."
        )
    ),
    ReleaseLog(
        version = "Version 1.0.0",
        tag = "v1.0.0",
        date = "27 Apr 2026",
        features = listOf(
            "Initial Release"
        )
    )
)

@Composable
fun ChangelogScreen(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ChangelogFilter.ALL) }
    val normalizedQuery = searchQuery.trim().lowercase()

    val filteredReleases = remember(normalizedQuery, activeFilter) {
        releaseHistory.mapIndexed { index, release ->
            val previousTag = releaseHistory.getOrNull(index + 1)?.tag
            Triple(index == 0, release, previousTag)
        }.filter { (_, release, _) ->
            val hasVisibleCategory = when (activeFilter) {
                ChangelogFilter.ALL -> release.features.isNotEmpty() || release.fixes.isNotEmpty()
                ChangelogFilter.FEATURES -> release.features.isNotEmpty()
                ChangelogFilter.FIXES -> release.fixes.isNotEmpty()
            }
            if (!hasVisibleCategory) return@filter false
            if (normalizedQuery.isEmpty()) return@filter true

            val headerMatches = release.version.lowercase().contains(normalizedQuery) ||
                    release.tag.lowercase().contains(normalizedQuery) ||
                    release.date.lowercase().contains(normalizedQuery)
            val featureMatches = activeFilter != ChangelogFilter.FIXES &&
                    release.features.any { it.lowercase().contains(normalizedQuery) }
            val fixMatches = activeFilter != ChangelogFilter.FEATURES &&
                    release.fixes.any { it.lowercase().contains(normalizedQuery) }

            headerMatches || featureMatches || fixMatches
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .systemBarsPadding()
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Go back",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = "Release Notes",
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Search Bar
            item(key = "search_bar") {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search versions, features, or fixes...",
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                ),
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Filter Chips
            item(key = "filter_chips") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ChangelogFilter.entries.forEach { filter ->
                        val isSelected = activeFilter == filter
                        Surface(
                            onClick = { activeFilter = filter },
                            shape = CircleShape,
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        ) {
                            Text(
                                text = filter.label,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (filteredReleases.isEmpty()) {
                item(key = "empty_state") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Text(
                                text = "No matching release notes",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Try a different search term or filter category.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                itemsIndexed(
                    items = filteredReleases,
                    key = { _, item -> item.second.tag }
                ) { idx, (isLatest, release, previousTag) ->
                    val isLast = idx == filteredReleases.lastIndex
                    ReleaseTimelineRow(
                        release = release,
                        isLatest = isLatest,
                        isLast = isLast,
                        activeFilter = activeFilter,
                        searchQuery = normalizedQuery,
                        onCompareClick = previousTag?.let { prev ->
                            {
                                uriHandler.openUri("https://github.com/vrmanideep/vtop-app/releases/tag/${release.tag}")
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseTimelineRow(
    release: ReleaseLog,
    isLatest: Boolean,
    isLast: Boolean,
    activeFilter: ChangelogFilter,
    searchQuery: String,
    onCompareClick: (() -> Unit)?
) {
    val defaultExpanded = isLatest
    var featuresExpanded by remember(release.tag) { mutableStateOf(defaultExpanded) }
    var fixesExpanded by remember(release.tag) { mutableStateOf(defaultExpanded) }

    val headerMatches = searchQuery.isNotEmpty() && (
            release.version.lowercase().contains(searchQuery) ||
                    release.tag.lowercase().contains(searchQuery) ||
                    release.date.lowercase().contains(searchQuery)
            )
    val featuresMatch = searchQuery.isNotEmpty() &&
            release.features.any { it.lowercase().contains(searchQuery) }
    val fixesMatch = searchQuery.isNotEmpty() &&
            release.fixes.any { it.lowercase().contains(searchQuery) }

    val showFeatures = activeFilter != ChangelogFilter.FIXES && release.features.isNotEmpty()
    val showFixes = activeFilter != ChangelogFilter.FEATURES && release.fixes.isNotEmpty()

    val isFeaturesOpen = if (searchQuery.isNotEmpty()) headerMatches || featuresMatch else featuresExpanded
    val isFixesOpen = if (searchQuery.isNotEmpty()) headerMatches || fixesMatch else fixesExpanded

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Left Timeline Rail
        Box(
            modifier = Modifier
                .width(12.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .padding(top = 24.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                )
            }
            Box(
                modifier = Modifier
                    .padding(top = 20.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        if (isLatest) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
                    )
            )
        }

        // Release Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isLatest) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.surface
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = release.version,
                            fontSize = 18.sp,
                            lineHeight = 24.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.2).sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (isLatest) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = "Latest",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))
                            ) {
                                Text(
                                    text = release.tag,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = release.date,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f))

                // Features Section
                if (showFeatures) {
                    ReleaseSection(
                        title = "Features",
                        icon = Icons.Default.AutoAwesome,
                        iconTint = MaterialTheme.colorScheme.primary,
                        bulletColor = MaterialTheme.colorScheme.primary,
                        items = release.features,
                        expanded = isFeaturesOpen,
                        onToggle = { featuresExpanded = !featuresExpanded }
                    )
                }

                if (showFeatures && showFixes) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                }

                // Fixes Section
                if (showFixes) {
                    ReleaseSection(
                        title = "Fixes",
                        icon = Icons.Default.Build,
                        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                        bulletColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        items = release.fixes,
                        expanded = isFixesOpen,
                        onToggle = { fixesExpanded = !fixesExpanded }
                    )
                }

                // Compact Compare Link
                if (onCompareClick != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "View on Github ↗",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onCompareClick() }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseSection(
    title: String,
    icon: ImageVector,
    iconTint: androidx.compose.ui.graphics.Color,
    bulletColor: androidx.compose.ui.graphics.Color,
    items: List<String>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { onToggle() }
                .padding(vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.2.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        text = items.size.toString(),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                    )
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items.forEach { text ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 8.dp)
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(bulletColor)
                        )
                        Text(
                            text = text,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}