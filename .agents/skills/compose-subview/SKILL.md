---
name: compose-subview
description: Blueprint for creating full-screen Jetpack Compose sub-views, pull-to-refresh containers, and ModalBottomSheet pickers in com.vtop.
---

# Jetpack Compose Sub-View & Sheet Skill

## 1. Full-Screen Sub-View Scaffold
- Always intercept system back navigation with `BackHandler { onBack() }`.
- Apply `Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()` on the root container.
- Use a top header bar with `Icons.AutoMirrored.Filled.ArrowBack`, screen title (`20.sp`, `FontWeight.Black`), optional subtitle (`12.sp`, `onSurfaceVariant`), and a `HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.12f))`.

## 2. Pull-to-Refresh & Scrollable Content
- Wrap `LazyColumn` content in a `Box(modifier = Modifier.weight(1f).fillMaxWidth().pullRefresh(pullRefreshState))` with `PullRefreshIndicator` aligned to `Alignment.TopCenter` using `surface` background and `primary` content color.
- Always pass composite keys to `itemsIndexed` (`key = { idx, item -> "${idx}_${item.id}_${item.timestamp}" }`) so duplicate records in cached JSON/JSONL files never throw `IllegalArgumentException`.

## 3. Bottom Sheets & Tabbed Sub-Views
- Use `ModalBottomSheet(containerColor = MaterialTheme.colorScheme.surface)` for multi-item pickers and structured filter menus instead of `AlertDialog`.
- When grouping options by academic year (`YYYY-YY` from `sem.id`), sort year tabs descending and use `ScrollableTabRow` with `TabRowDefaults.SecondaryIndicator`.
- For dual-view screens, pair `TabRow` with `HorizontalPager(state = pagerState, verticalAlignment = Alignment.Top)` and animate page transitions via `coroutineScope.launch { pagerState.animateScrollToPage(index) }`.