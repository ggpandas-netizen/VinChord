package com.vinchord.player.update

import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Mandatory security verifier executed before handing any downloaded APK
 * to Android's package installer:
 *  1. File size matches manifest exactly
 *  2. SHA-256 matches manifest
 *  3. APK is structurally valid and parseable by PackageManager
 *  4. Package ID matches installed VinChord production package
 *  5. Version code is strictly newer than installed version and matches manifest
 *  6. Signing certificate SHA-256 matches currently installed release app's signing certificate
 */
class ApkSecurityVerifier(context: Context) {
    private val appContext = context.applicationContext

    suspend fun verify(
        apkFile: File,
        manifest: UpdateManifest,
        installedVersionCode: Int
    ): ApkVerificationResult = withContext(Dispatchers.IO) {
        if (!apkFile.exists() || !apkFile.isFile || apkFile.length() <= 0L) {
            return@withContext ApkVerificationResult(
                valid = false,
                sizeMatched = false,
                sha256Matched = false,
                packageIdMatched = false,
                versionNewer = false,
                signatureMatched = false,
                structurallyValid = false,
                failureReason = "Downloaded APK file is missing or empty."
            )
        }

        // 1. Exact file size match
        val actualSize = apkFile.length()
        if (actualSize != manifest.apkSizeBytes) {
            return@withContext ApkVerificationResult(
                valid = false,
                sizeMatched = false,
                sha256Matched = false,
                packageIdMatched = false,
                versionNewer = false,
                signatureMatched = false,
                structurallyValid = false,
                failureReason = "Downloaded APK size ($actualSize bytes) does not match manifest (${manifest.apkSizeBytes} bytes)."
            )
        }

        // 2. SHA-256 checksum match
        val actualSha256 = computeSha256(apkFile)
        val shaResult = verifyFileIntegrity(actualSize, actualSha256, manifest)
        if (shaResult != null) {
            return@withContext shaResult
        }

        // 3. Structural parse + signing certificate extraction via PackageManager
        val pm = appContext.packageManager
        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath)
            ?: return@withContext ApkVerificationResult(
                valid = false,
                sizeMatched = true,
                sha256Matched = true,
                packageIdMatched = false,
                versionNewer = false,
                signatureMatched = false,
                structurallyValid = false,
                failureReason = "Downloaded APK is corrupt or cannot be parsed by Android."
            )

        val installedPkg = appContext.packageName
        val installedInfo = getInstalledPackageInfo(pm, installedPkg)
        val installedCerts = extractCertSha256Set(installedInfo?.signingInfo)
        val archiveCerts = extractCertSha256Set(archiveInfo.signingInfo)

        verifyParsedArchive(
            installedPackageName = installedPkg,
            installedVersionCode = installedVersionCode,
            installedCertSha256s = installedCerts,
            archivePackageName = archiveInfo.packageName.orEmpty(),
            archiveVersionCode = archiveInfo.longVersionCode,
            archiveCertSha256s = archiveCerts,
            manifest = manifest
        )
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, path: String) = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                path,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }.getOrNull()

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, pkg: String) = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                pkg,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
        }
    }.getOrNull()

    private fun extractCertSha256Set(signingInfo: SigningInfo?): Set<String> {
        if (signingInfo == null) return emptySet()
        val sigs = if (signingInfo.hasMultipleSigners()) {
            signingInfo.apkContentsSigners
        } else {
            signingInfo.signingCertificateHistory
        } ?: return emptySet()
        val digest = MessageDigest.getInstance("SHA-256")
        return sigs.map { sig ->
            digest.reset()
            digest.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    companion object {
        fun computeSha256(file: File): String? = runCatching {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(32 * 1024)
            FileInputStream(file).use { input ->
                while (true) {
                    val read = input.read(buf)
                    if (read <= 0) break
                    md.update(buf, 0, read)
                }
            }
            md.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()

        /**
         * Pure, unit-testable size + SHA-256 check. Returns null when both match.
         */
        internal fun verifyFileIntegrity(
            actualSizeBytes: Long,
            actualSha256: String?,
            manifest: UpdateManifest
        ): ApkVerificationResult? {
            if (actualSizeBytes <= 0L || actualSizeBytes != manifest.apkSizeBytes) {
                return ApkVerificationResult(
                    valid = false,
                    sizeMatched = false,
                    sha256Matched = false,
                    packageIdMatched = false,
                    versionNewer = false,
                    signatureMatched = false,
                    structurallyValid = false,
                    failureReason = "Downloaded APK size ($actualSizeBytes bytes) does not match manifest (${manifest.apkSizeBytes} bytes)."
                )
            }
            val expectedSha256 = manifest.apkSha256.trim().lowercase()
            val normalizedActual = actualSha256?.trim()?.lowercase()
            val shaMatched = normalizedActual != null &&
                MessageDigest.isEqual(normalizedActual.toByteArray(), expectedSha256.toByteArray())
            if (!shaMatched) {
                return ApkVerificationResult(
                    valid = false,
                    sizeMatched = true,
                    sha256Matched = false,
                    packageIdMatched = false,
                    versionNewer = false,
                    signatureMatched = false,
                    structurallyValid = false,
                    failureReason = "APK SHA-256 checksum does not match the signed release manifest."
                )
            }
            return null
        }

        /**
         * Pure, unit-testable package ID, version code, and signing certificate continuity verification.
         */
        internal fun verifyParsedArchive(
            installedPackageName: String,
            installedVersionCode: Int,
            installedCertSha256s: Set<String>,
            archivePackageName: String,
            archiveVersionCode: Long,
            archiveCertSha256s: Set<String>,
            manifest: UpdateManifest
        ): ApkVerificationResult {
            val pkgMatched = archivePackageName == installedPackageName &&
                archivePackageName == UpdateVersionLogic.PRODUCTION_APPLICATION_ID
            if (!pkgMatched) {
                return ApkVerificationResult(
                    valid = false,
                    sizeMatched = true,
                    sha256Matched = true,
                    packageIdMatched = false,
                    versionNewer = false,
                    signatureMatched = false,
                    structurallyValid = true,
                    failureReason = "APK package ID ($archivePackageName) does not match installed VinChord ($installedPackageName)."
                )
            }

            val versionNewer = archiveVersionCode > installedVersionCode.toLong() &&
                archiveVersionCode == manifest.versionCode.toLong()
            if (!versionNewer) {
                return ApkVerificationResult(
                    valid = false,
                    sizeMatched = true,
                    sha256Matched = true,
                    packageIdMatched = true,
                    versionNewer = false,
                    signatureMatched = false,
                    structurallyValid = true,
                    failureReason = "APK version code ($archiveVersionCode) is not a valid newer update for build $installedVersionCode."
                )
            }

            val normalizedInstalled = installedCertSha256s.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
            val normalizedArchive = archiveCertSha256s.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
            val sigMatched = normalizedInstalled.isNotEmpty() &&
                normalizedArchive.isNotEmpty() &&
                normalizedInstalled == normalizedArchive
            if (!sigMatched) {
                return ApkVerificationResult(
                    valid = false,
                    sizeMatched = true,
                    sha256Matched = true,
                    packageIdMatched = true,
                    versionNewer = true,
                    signatureMatched = false,
                    structurallyValid = true,
                    failureReason = "APK signing certificate does not match the installed VinChord release key. Installation blocked."
                )
            }

            return ApkVerificationResult(
                valid = true,
                sizeMatched = true,
                sha256Matched = true,
                packageIdMatched = true,
                versionNewer = true,
                signatureMatched = true,
                structurallyValid = true,
                failureReason = null
            )
        }
    }
}
