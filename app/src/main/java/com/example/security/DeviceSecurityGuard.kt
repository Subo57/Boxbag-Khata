package com.example.security

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.compose.runtime.Immutable
import com.example.BuildConfig
import java.security.MessageDigest

@Immutable
data class CloneCheckResult(
    val isBlocked: Boolean,
    val reason: String = ""
)

@Immutable
data class DeviceSnapshot(
    val deviceId: String,
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val hardware: String,
    val board: String,
    val androidVersion: String,
    val sdkInt: Int,
    val securityPatch: String,
    val buildFingerprint: String,
    val supportedAbis: String,
    val appPackage: String,
    val appVersion: String,
    val signingCertSha256: String,
    val isClonedEnvironment: Boolean,
    val cloneReason: String
)

object DeviceSecurityGuard {

    const val OWNER_EMAIL = "Subhashalase7@gmail.com"

    private val virtualContainerMarkers = listOf(
        "/user/999/",
        "/user/10/",
        "/user/11/",
        "/user/12/",
        "parallel",
        "dual",
        "clone",
        "virtual",
        "lbe",
        "dkplugin",
        "excelliance",
        "shelter",
        "island",
        "sandbox",
        "multiapp"
    )

    fun checkCloneOrTamper(context: Context): CloneCheckResult {
        if (context.packageName != BuildConfig.APPLICATION_ID) {
            return CloneCheckResult(
                isBlocked = true,
                reason = "Repackaged application identifier detected (${context.packageName})."
            )
        }

        val androidUserId = Process.myUid() / 100_000
        if (androidUserId != 0) {
            return CloneCheckResult(
                isBlocked = true,
                reason = "Cloned or secondary user profile (#$androidUserId) is blocked for security."
            )
        }

        val dataPath = runCatching { context.filesDir.absolutePath.lowercase() }.getOrDefault("")
        val matchedMarker = virtualContainerMarkers.firstOrNull { marker ->
            dataPath.contains(marker)
        }
        if (matchedMarker != null) {
            return CloneCheckResult(
                isBlocked = true,
                reason = "App cloning or virtual container environment detected."
            )
        }

        if (getSigningCertSha256(context).isBlank()) {
            return CloneCheckResult(
                isBlocked = true,
                reason = "Application signing certificate could not be verified."
            )
        }

        return CloneCheckResult(isBlocked = false)
    }

    @Suppress("DEPRECATION")
    fun getSigningCertSha256(context: Context): String {
        return try {
            val pm = context.packageManager
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo ?: return ""
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures
            }
            val certBytes = signatures?.firstOrNull()?.toByteArray() ?: return ""
            sha256Hex(certBytes)
        } catch (_: Exception) {
            ""
        }
    }

    fun computeDeviceBindingHash(deviceId: String, signingCertSha256: String): String {
        val raw = "$deviceId|${Build.FINGERPRINT}|${BuildConfig.APPLICATION_ID}|$signingCertSha256"
        return sha256Hex(raw.toByteArray(Charsets.UTF_8))
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

object DeviceInfoCollector {

    @SuppressLint("HardwareIds")
    fun collect(context: Context, installSalt: String): DeviceSnapshot {
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()

        val rawDeviceKey = if (androidId.isNotBlank()) {
            "$androidId:$installSalt"
        } else {
            "install:$installSalt:${Build.FINGERPRINT}"
        }
        val compactDeviceId = DeviceSecurityGuard
            .sha256Hex(rawDeviceKey.toByteArray(Charsets.UTF_8))
            .take(20)
            .uppercase()

        val cloneCheck = DeviceSecurityGuard.checkCloneOrTamper(context)
        val certSha = DeviceSecurityGuard.getSigningCertSha256(context)
        val patchLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Build.VERSION.SECURITY_PATCH
        } else {
            "N/A"
        }

        return DeviceSnapshot(
            deviceId = compactDeviceId,
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            device = Build.DEVICE.orEmpty(),
            product = Build.PRODUCT.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            board = Build.BOARD.orEmpty(),
            androidVersion = Build.VERSION.RELEASE.orEmpty(),
            sdkInt = Build.VERSION.SDK_INT,
            securityPatch = patchLevel,
            buildFingerprint = Build.FINGERPRINT.orEmpty(),
            supportedAbis = Build.SUPPORTED_ABIS.joinToString(", "),
            appPackage = context.packageName,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            signingCertSha256 = certSha,
            isClonedEnvironment = cloneCheck.isBlocked,
            cloneReason = cloneCheck.reason
        )
    }
}
