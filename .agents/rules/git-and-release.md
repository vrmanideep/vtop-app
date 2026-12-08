# Git, Changelog & Release Rules

## Commit Conventions
- Commit one logical feature, screen, or bug fix per commit.
- Format commit messages using Conventional Commits with concise bullet points:
  ```text
  <type>(<scope>): <imperative summary>

  - <specific change 1>
  - <specific change 2>
  ```
- Allowed types: `feat`, `fix`, `ui`, `perf`, `refactor`, `chore`, `ci`, `docs`.
- Keep `privileged` source-set changes in isolated commits with scope `privileged` (e.g., `fix(privileged): ...`).

## In-App Changelog (`ChangelogScreen.kt`)
- File location: `app/src/main/java/com/vtop/ui/screens/sub/ChangelogScreen.kt`.
- Add new stable releases at the top of the `ReleaseLog` list using:
  ```kotlin
  ReleaseLog(
      version = "Version X.Y.Z",
      tag = "vX.Y.Z",
      date = "DD MMM YYYY",
      features = listOf("..."),
      fixes = listOf("...")
  )
  ```
- **Filtering Rule**: Exclude internal refactors, CI/repo housekeeping, and any commit scoped to `privileged`. Write entries in clear, user-facing language.

## Dual-Track Release Channels (Stable vs. Nightly)
- **Stable Releases (`vX.Y.Z`)**: Manually tagged milestones (`versionName = "X.Y.Z"`) published as standard GitHub Releases with updated `ChangelogScreen.kt` entries.
- **Nightly Builds (`nightly-YYYYMMDD`)**: Automated pre-releases built from `main` via GitHub Actions on a daily schedule (or manual dispatch) when new commits exist, using a dynamic `versionName` (`X.Y.Z-nightly.YYYYMMDD`) and rolling `nightly` pre-release tag so stable users are never disrupted.