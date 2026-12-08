---
description: DevOps workflow for configuring and running automated nightly pre-release builds via GitHub Actions.
---

# Nightly Release DevOps Workflow

## 1. Release Track Architecture
- **Stable Track (`vX.Y.Z`)**: Triggered manually when cutting a milestone release; updates `ChangelogScreen.kt` and publishes a non-prerelease GitHub Release.
- **Nightly Track (`nightly`)**: Triggered automatically on a daily cron schedule (`0 18 * * *` UTC / `23:30 IST`) or via `workflow_dispatch` when `main` has new commits since the last nightly build.

## 2. Gradle Version Injection (`app/build.gradle.kts`)
Support optional CI property overrides without dirtying tracked Gradle files:
- `versionCode`: Default to static integer in `defaultConfig`, or override in CI via `-PnightlyVersionCode=<unix_minutes_or_run_number>` so Android always treats newer nightlies as valid upgrades.
- `versionName`: Default to `"X.Y.Z"`, or append `-nightly.YYYYMMDD` when `-PversionSuffix=-nightly.YYYYMMDD` is passed by CI.
- Build target: Assemble `:app:assemblePublicRelease` so only the `public` flavor APK is published to GitHub Releases.

## 3. GitHub Actions Secrets & Signing
Configure these repository secrets in GitHub (`Settings -> Secrets and variables -> Actions`):
- `KEYSTORE_BASE64`: Base64-encoded release `.jks` / `.keystore` file (`base64 -w 0 release.jks`).
- `KEYSTORE_PASSWORD`: Keystore password.
- `KEY_ALIAS`: Signing key alias.
- `KEY_PASSWORD`: Signing key password.
- `GOOGLE_SERVICES_JSON`: Base64-encoded `app/google-services.json` (if gitignored).

## 4. Pipeline Execution Steps (`.github/workflows/nightly.yml`)
1. **Checkout & Guard**: Checkout `main` (`fetch-depth: 0`). Compare `HEAD` SHA against the commit SHA recorded in the existing `nightly` release; exit early if no new commits landed.
2. **Decode Secrets**: Write `keystore.jks` (and `app/google-services.json` if needed) from secrets to temporary paths.
3. **Build & Sign APK**: Run `./gradlew assemblePublicRelease -PversionSuffix="-nightly.$(date -u +\%Y\%m\%d)" -PnightlyVersionCode=${{ github.run_number }}`.
4. **Generate Filtered Notes**: Collect commit subjects since the last stable `v*` tag (`git log <last_tag>..HEAD --pretty=format:"- %s"`), filtering out `privileged` commits.
5. **Publish Rolling Pre-Release**: Upload `app/build/outputs/apk/public/release/app-public-release.apk` (renamed to `vtop-nightly-YYYYMMDD.apk`) to a rolling `nightly` GitHub Pre-Release (`prerelease: true`, `make_latest: false`).
6. **Cleanup**: Remove decoded keystore files in an `if: always()` step.