---
description: Workflow for generating a user-facing ReleaseLog entry in ChangelogScreen.kt from git history.
---

# Release Changelog Workflow

## 1. Inspect Recent Commits
Run `git log` from the previous release tag (`vX.Y.Z`) up to `HEAD`:
```bash
git log v1.2.6..HEAD --oneline
```

## 2. Filter & Categorize Changes
- **Exclude**:
  - Any commit with scope `privileged` (e.g., `fix(privileged): ...`).
  - Internal CI/CD, `.agents/`, `.github/`, or pure refactoring commits (`ci(...)`, `chore(...)`, `refactor(...)`).
- **Group**:
  - `features`: User-visible additions (`feat(...)`, major `ui(...)` upgrades).
  - `fixes`: User-visible bug fixes, caching/performance improvements (`fix(...)`, `perf(...)`).

## 3. Update `ChangelogScreen.kt`
- Open `app/src/main/java/com/vtop/ui/screens/sub/ChangelogScreen.kt`.
- Prepend the new `ReleaseLog` entry at the top of the list using today's date (`DD MMM YYYY`) and matching `version` / `tag` to `app/build.gradle.kts`:
  ```kotlin
  ReleaseLog(
      version = "Version X.Y.Z",
      tag = "vX.Y.Z",
      date = "DD MMM YYYY",
      features = listOf(
          "Clear, user-facing description of feature."
      ),
      fixes = listOf(
          "Clear, user-facing description of fix."
      )
  ),
  ```