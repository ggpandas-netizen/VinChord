# VinChord Source-Folder & OTA Consolidation Guide

## Current migration state

- **Repository:** `ggpandas-netizen/VinChord`
- **Integration branch:** `migration/source-folder-build-312`
- **Permanent Android source directory:** `VinChord-Source/`
- **Current app version in source:** `1.0.0-beta.1` (`versionCode 312`)
- **Application ID:** `com.vinchord.player`

The source ZIP has been imported into `VinChord-Source/`. The migration branch is not merged into `main`. The APK build workflow is manual-only; importing or changing source files does not start an APK build.

## Workflows present on the migration branch

### 1. Import source ZIP

Path: `.github/workflows/import-source-zip.yml`

- Manual workflow dispatch only.
- Intended for a future source ZIP import on `migration/source-folder-build-312`.
- Keeps the repository's existing `.github/workflows/` files rather than replacing them from an uploaded archive.
- Validates the ZIP paths and checks the expected Android project files before committing.

The current source ZIP has already been imported. Do not run this importer again unless a new archive is deliberately uploaded and its destination/overwrite plan is confirmed.

### 2. Build VinChord Release APK

Path: `.github/workflows/build-apk.yml`

- Manual workflow dispatch only.
- Builds only `assembleRelease`; it does not build debug APKs.
- Uses Java 17, Gradle wrapper, Android SDK API 37 extension 1, Build Tools 37.0.0, CMake 3.22.1, and NDK 28.2.13676358.
- Uses Gradle caching, parallel execution, and the build cache.
- Builds an unsigned release APK in the first job, then signs and verifies it in a separate job.
- Requires these repository Actions secrets:
  - `VINCHORD_KEYSTORE_BASE64`
  - `VINCHORD_KEYSTORE_PASSWORD`
  - `VINCHORD_KEY_ALIAS`
  - `VINCHORD_KEY_PASSWORD`
- Produces the `VinChord-release-signed` artifact containing `VinChord-release.apk` and `build-metadata.json`.

The build has not been started as part of this migration verification. Run it only when explicitly approved.

### 3. Publish VinChord OTA Update

Path: `.github/workflows/publish-ota.yml`

- Manual workflow dispatch only.
- Accepts a successful build run ID, exact artifact name, channel, release notes, mandatory-update flag, and minimum supported version code.
- Verifies the selected build run, artifact, APK SHA-256, package ID, and permanent signing certificate.
- Publishes immutable versioned releases and updates the rolling channel manifest.
- Currently targets `ggpandas-netizen/VinChordOTAUpdate`, not this repository.
- Requires the `OTA_PUBLISH_TOKEN` secret with permission to publish releases in the OTA repository.

Keep this destination unchanged during the staged migration. Do not publish OTA updates until a release build is approved and the OTA workflow is separately approved for use.

## Required GitHub repository setup

In `ggpandas-netizen/VinChord` → Settings → Secrets and variables → Actions, verify that all four signing secrets listed above exist and contain the permanent release keystore values. Never put the keystore, passwords, or private signing material in the repository.

In `ggpandas-netizen/VinChord`, verify the workflow permissions allow the build workflow to read repository contents and access the configured Actions secrets.

In `ggpandas-netizen/VinChordOTAUpdate`, preserve the existing OTA releases, tags, and manifests. Verify `OTA_PUBLISH_TOKEN` only when OTA publishing is intentionally prepared.

## Staged OTA migration — preserve installed-app compatibility

Existing VinChord builds may still request manifests from:

- `https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/ota-stable/stable.json`
- `https://github.com/ggpandas-netizen/VinChordOTAUpdate/releases/download/ota-beta/beta.json`

Therefore:

1. **Stage 1 — Current migration:** Keep `ggpandas-netizen/VinChordOTAUpdate` untouched. Validate the new source folder and workflows on `migration/source-folder-build-312`. Do not merge into `main` or start a release build without approval.
2. **Stage 2 — Bridge release (Build 313 or later):** Update the app's OTA client to check the new `VinChord` repository manifests first and fall back to `VinChordOTAUpdate`. Publish the bridge build's manifest to the old OTA repository one final time so installed clients can receive the bridge update.
3. **Stage 3 — Consolidated steady state:** After the bridge build is deployed and compatibility is confirmed, publish future OTA releases through `VinChord`. Keep `VinChordOTAUpdate` available for legacy clients rather than deleting its releases or manifests.

## Migration safeguards

- Do not merge this branch into `main` without explicit approval.
- Do not start APK builds without explicit approval.
- Do not change or delete the old OTA repository, releases, tags, or manifests during this migration.
- Do not change the app's version code merely to make the migration workflow run. Increment it only for an actual app release.
