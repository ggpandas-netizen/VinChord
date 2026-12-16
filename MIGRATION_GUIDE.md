# VinChord Source-Folder & OTA Consolidation Guide

## Target Repository Layout
- **Repository:** `ggpandas-netizen/VinChord`
- **Target Integration Branch:** `migration/source-folder-build-312`
- **Permanent Android Source Directory:** `VinChord-Source/`
- **Workflows:**
  - `.github/workflows/build-release.yml` — Release-only, manual dispatch, two-job isolated signing & verification (`build-release-unsigned` -> `sign-and-verify-release`), emits `build-metadata.json`.
  - `.github/workflows/ota-publish.yml` — Consolidated OTA publisher targeting `ggpandas-netizen/VinChord` using `GITHUB_TOKEN`, preserving `beta` and `stable` channels, SHA-256 + package ID + signing certificate checks, versioned releases, and rolling `ota-beta/beta.json` & `ota-stable/stable.json` pointers.

## Required GitHub Repository Setup (Manual / Direct GitHub Access)
1. **Verify Release Signing Secrets** in `ggpandas-netizen/VinChord` -> *Settings -> Secrets and variables -> Actions*:
   - `VINCHORD_KEYSTORE_BASE64`
   - `VINCHORD_KEYSTORE_PASSWORD`
   - `VINCHORD_KEY_ALIAS`
   - `VINCHORD_KEY_PASSWORD`
2. **Optional Hardening Variable (Recommended):**
   - Add repository variable `VINCHORD_RELEASE_CERT_SHA256` (the 64-char SHA-256 fingerprint of your permanent release signing certificate) so `ota-publish.yml` pins the certificate independently of the build job.
3. **Remove Legacy Debug Workflow:**
   - Ensure `.github/workflows/build-apk.yml` is removed on `migration/source-folder-build-312` so only release builds remain.
4. **Preserve Executable Permission on `gradlew`:**
   - If committing from Windows, run `git update-index --chmod=+x VinChord-Source/gradlew` before pushing.

## Staged OTA Migration (Zero Breakage for Installed Apps)
Installed VinChord builds (including Build 312) currently fetch OTA manifests from:
- `https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/ota-stable/stable.json`
- `https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/ota-beta/beta.json`

To migrate OTA into `ggpandas-netizen/VinChord` without stranding existing users:
1. **Stage 1 (Current — Build 312):** Keep `ggpandas-netizen/VinChordOTAUpdate` completely untouched (do not delete its releases, tags, or manifests). Validate `.github/workflows/build-release.yml` and `.github/workflows/ota-publish.yml` on `ggpandas-netizen/VinChord`.
2. **Stage 2 (Bridge Release — Build 313+):** Update `GitHubUpdateRepository.kt` to check `ggpandas-netizen/VinChord` (`ota-beta/beta.json`, `ota-stable/stable.json`) with fallback to `ggpandas-netizen/VinChordOTAUpdate`, and publish that bridge release's manifest to `VinChordOTAUpdate` one last time so every installed device upgrades onto the new endpoint.
3. **Stage 3 (Consolidated Steady State):** Publish all subsequent OTA releases solely through `ggpandas-netizen/VinChord` via `ota-publish.yml`, keeping `VinChordOTAUpdate` archived read-only for legacy installs.
