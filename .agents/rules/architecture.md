# Architecture & Flavor Rules

## Tech Stack & Layers
- **UI (`com.vtop.ui.*`)**: Kotlin + Jetpack Compose (Material 3). Keep UI composables reactive to repository state (`StateFlow` / Compose state) and avoid blocking the main thread.
- **Networking (`com.vtop.network.VtopClient.java`)**: Java OkHttp client managing cookies, CSRF tokens (`_csrf`), `authorizedID`, and WAF session recovery.
- **Parsing (`com.vtop.logic.*`)**: Jsoup HTML parsers (`MarksParser`, `GradeViewParser`, `AttendanceParser`, `TimetableParser`, `OutingParser`, `AcademicCalendarParser`). Always guard against missing table cells (`tds.size`) and strip VTOP formatting artifacts (e.g., `#` policy markers).
- **Persistence (`com.vtop.utils.Vault`, `com.vtop.core.SharedVaultBridge`)**: Cache parsed models and raw payloads in `SharedPreferences` keyed by `regNo` and `semId` or date.

## Product Flavors (`public` vs. `privileged`)
- The project defines `public` and `privileged` build variants alongside `main`.
- **Strict Isolation**: Never import or reference `com.vtop.privileged.*` classes inside `app/src/main/` or `app/src/public/`.
- **Zero Leakage**: Never mention `privileged` features, endpoints, or internal flags in user-facing UI strings, `ChangelogScreen.kt`, or public GitHub release notes.

## Network & Concurrency Safety
- Minimize sequential VTOP POST requests; serve cached data from `Vault` / `SharedPreferences` immediately and refresh in the background where appropriate.
- Cancel superseded coroutines (`Job?.cancel()`) when the user rapidly switches dates, semesters, or tabs so stale responses never overwrite newer UI state.
- Ensure `client.authorizedId` is populated from `Vault.getRegNo(context)` before issuing authenticated VTOP requests.