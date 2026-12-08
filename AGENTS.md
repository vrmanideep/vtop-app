# Repository Agent Instructions

This repository is the Android client for VIT-AP VTOP (`com.vtop`).

## Directory Map
- **Core Rules** (always enforced):
  - `.agents/rules/architecture.md` — Tech stack, `main` vs. `privileged` flavor boundaries, session/caching rules.
  - `.agents/rules/ui-patterns.md` — Material 3 dynamic theming, bottom sheets, sub-views, and Compose list safety.
  - `.agents/rules/git-and-release.md` — Commit conventions, user-facing `ChangelogScreen.kt` filtering, and nightly vs. stable release rules.
- **Domain Skills** (load when working in these areas):
  - `.agents/skills/vtop-scraper/SKILL.md` — `VtopClient.java` OkHttp/WAF/CSRF scraping and Jsoup HTML parsing.
  - `.agents/skills/compose-subview/SKILL.md` — Full-screen sub-views, pull-to-refresh, and state-safe Compose screens.
- **DevOps & Release Workflows**:
  - `.agents/workflows/nightly-release.md` — Automated nightly pre-release builds, version tagging, and GitHub Actions CI/CD.
  - `.agents/workflows/release-changelog.md` — Generating `ReleaseLog` entries in `ChangelogScreen.kt` from `git log`.

## Execution Style
- Deliver complete, drop-in code blocks or full files with exact paths—never leave placeholder comments (`// TODO`) or fill-in blanks or ellipses(`...`).
- Never leak `privileged` flavor classes, endpoints, or features into `main` source files, changelogs, or public release notes.