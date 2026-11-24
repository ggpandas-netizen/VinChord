# Vinylisen

Private source and Android build repository for Vinylisen.

## Build an APK from a ZIP

1. Upload a complete Vinylisen Android project ZIP into the `incoming/` folder (for example, `incoming/Vinylisen_01_Alpha.zip`).
2. Commit the ZIP to the `main` branch. A push that adds or updates exactly one ZIP under `incoming/` starts the build automatically.
3. Alternatively, open **Actions → Build Vinylisen APK → Run workflow** and enter the ZIP path.
4. Open the completed workflow run and download the APK artifact.

The workflow extracts the ZIP, locates the Android project by its `settings.gradle.kts`, reads `versionCode` and `versionName` from `app/build.gradle.kts`, and builds debug and unsigned release APKs.

## Version ordering (important)

Every newer Vinylisen build must have a strictly higher Android `versionCode`.

Example:
- Alpha 1: `versionCode = 1`, `versionName = "1.0.0-alpha.1"`
- Alpha 2: `versionCode = 2`, `versionName = "1.0.0-alpha.2"`
- Beta 1: `versionCode = 3`, `versionName = "1.0.0-beta.1"`

After a successful build, the workflow creates a Git tag named `vinylisen-build-<versionCode>`. Later uploads with the same or a lower versionCode are rejected, preventing an older ZIP from being mistaken for a newer build. A failed build does not reserve the version.

Do not rely on ZIP filenames or upload dates to determine which app build is newer. The Android version fields inside the source project are authoritative. Increase `versionCode` for every new build; update `versionName` so the release is easy to identify.

## Notes

- The release APK produced here is unsigned. Installable production releases require signing configuration and protected GitHub secrets.
- The debug APK uses the debug application ID suffix defined by the project.
- Workflow artifacts are retained for 30 days.
- Keep signing keys, passwords, API keys, and other secrets out of ZIP files and Git history.
