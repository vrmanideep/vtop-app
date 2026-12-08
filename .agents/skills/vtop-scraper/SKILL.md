---
name: vtop-scraper
description: Guidelines for adding or debugging OkHttp endpoints in VtopClient.java and Jsoup HTML parsers in com.vtop.logic.
---

# VTOP Scraping & HTML Parsing Skill

## 1. Session & Menu Activation (`VtopClient.java`)
- **Required Fields**: Always populate `authorizedID` (from `Vault.getRegNo(context)`) and the active `_csrf` token on every authenticated POST request.
- **Menu Activation**: Check whether the target endpoint requires calling `activateMenu(menuUrl)` first. Activate once per session or view entry—never re-trigger `activateMenu` on every date/semester filter change, as redundant menu calls trigger VTOP WAF throttling.
- **Session Recovery**: If `executeWafFetch` returns `null` or detects a login redirect, attempt a single transparent session restore (`SessionManager.getSyncClient()` / `autoLogin`) before surfacing an error to the UI.

## 2. Caching & Request Deduplication
- Persist fetched HTML or parsed JSON payloads in `Vault` / `SharedPreferences` keyed by `regNo` + `semId` (or `date`).
- Return cached data immediately on screen open, and fetch network updates asynchronously on `Dispatchers.IO`.
- Cancel any in-flight `Job` before launching a new request when the user rapidly changes dates or semesters.

## 3. Jsoup HTML Parsing (`com.vtop.logic.*`)
- Always validate `tds.size` before indexing table columns (`tds[i]`) to prevent `IndexOutOfBoundsException` when VTOP renders empty state rows (`"No records found"`).
- Strip VTOP-specific annotations (such as `#` policy notes on grade cutoffs or `Re Evaluation ` prefixes on assessment titles) before numeric parsing with `toDoubleOrNull()`.
- Log structured HTTP request/response metadata (`method`, `url`, `status`, `durationMs`) through `Telemetry` for debugging in `TelemetryScreen`.