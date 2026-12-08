# Jetpack Compose UI Patterns

## Theming & Colors
- Always consume `MaterialTheme.colorScheme` (`background`, `surface`, `surfaceVariant`, `primary`, `primaryContainer`, `onSurface`, `onSurfaceVariant`, `outline`) so screens adapt automatically to Light, Dark, and Android 12+ Dynamic Monet themes.
- Never wrap screens or sheets in hardcoded dark/AMOLED `MaterialTheme` overrides.

## Pickers, Filters & Sheets
- **Selection Lists**: Use `ModalBottomSheet` instead of `AlertDialog` for multi-option pickers (semesters, sessions, filters).
- **Semester Pickers**: Group semesters by academic year (`YYYY-YY` extracted from `sem.id`) using a `ScrollableTabRow` and checkmark indicator, matching `InlineSemesterPicker` and `Profile.kt`.
- **Filter Controls**: Avoid long horizontal `LazyRow` walls of mixed filter chips; use a compact filter bar that opens a structured `ModalBottomSheet` (with an explicit Reset action).
- **Collapsible Sections**: Prefer explicit arrow/chevron toggle buttons (`Icons.Default.KeyboardArrowDown` with animated rotation) over `NestedScrollConnection` swipe-to-hide headers so scrolling lists never unexpectedly collapse controls.

## Full-Screen Sub-Views
- Detailed drill-downs (calculators, grade breakdowns, live WebView tables) must be rendered as full-screen sub-views rather than height-constrained bottom sheets.
- Every full-screen sub-view must handle `BackHandler`, apply `statusBarsPadding()` and `navigationBarsPadding()`, and provide a top bar with a back button (`Icons.AutoMirrored.Filled.ArrowBack`).

## Lists, Charts & Pagers
- Always use collision-safe composite keys in `LazyColumn` / `LazyRow` (`itemsIndexed` with `"${index}_${id}_${timestamp}"`) to prevent `IllegalArgumentException` crashes when cached payloads contain duplicate IDs.
- Make multi-point charts horizontally scrollable (`Modifier.horizontalScroll(rememberScrollState())`) with compact labels when item count exceeds 5 so labels never overlap.
- Use `HorizontalPager` synced with `TabRow` (`tabIndicatorOffset`) for multi-tab sub-views (`In Progress` / `Past Semesters`, `Marks` / `History`).