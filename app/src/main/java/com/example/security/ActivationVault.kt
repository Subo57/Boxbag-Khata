package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.securityDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "boxbag_khata_security_prefs"
)

@Immutable
data class ActivationStateSnapshot(
    val isActivated: Boolean = false,
    val activatedAtMillis: Long = 0L,
    val activatedId: String = "",
    val pendingRequestId: String = "",
    val pendingRequestedAtMillis: Long = 0L,
    val failedAttempts: Int = 0,
    val lockoutUntilMillis: Long = 0L,
    val installSalt: String = ""
)

/**
 * Seals per-device activation state using a non-exportable AES-256-GCM key in AndroidKeyStore,
 * bound strictly to the physical device fingerprint and APK signing certificate.
 */
class ActivationVault(private val context: Context) {

    private object Keys {
        val INSTALL_SALT = stringPreferencesKey("install_salt")
        val SEALED_ACTIVATION = stringPreferencesKey("sealed_activation")
        val PENDING_REQUEST_ID = stringPreferencesKey("pending_request_id")
        val PENDING_REQUESTED_AT = longPreferencesKey("pending_requested_at")
        val FAILED_ATTEMPTS = intPreferencesKey("failed_attempts")
        val LOCKOUT_UNTIL = longPreferencesKey("lockout_until")
    }

    suspend fun getOrCreateInstallSalt(): String {
        val prefs = context.securityDataStore.data.first()
        val existing = prefs[Keys.INSTALL_SALT]
        if (!existing.isNullOrBlank()) return existing
        val created = UUID.randomUUID().toString()
        context.securityDataStore.edit { it[Keys.INSTALL_SALT] = created }
        return created
    }

    suspend fun readState(snapshot: DeviceSnapshot): ActivationStateSnapshot {
        val installSalt = getOrCreateInstallSalt()
        val prefs = context.securityDataStore.data.first()
        val sealedPayload = prefs[Keys.SEALED_ACTIVATION].orEmpty()
        val pendingReqId = prefs[Keys.PENDING_REQUEST_ID].orEmpty()
        val pendingAt = prefs[Keys.PENDING_REQUESTED_AT] ?: 0L
        val failed = prefs[Keys.FAILED_ATTEMPTS] ?: 0
        val lockoutUntil = prefs[Keys.LOCKOUT_UNTIL] ?: 0L

        var activated = false
        var activatedAt = 0L
        var activatedId = ""

        if (sealedPayload.isNotBlank() && !snapshot.isClonedEnvironment) {
            val decrypted = decryptWithKeystore(sealedPayload)
            if (decrypted != null) {
                runCatching {
                    val json = JSONObject(decrypted)
                    val expectedBinding = DeviceSecurityGuard.computeDeviceBindingHash(
                        deviceId = snapshot.deviceId,
                        signingCertSha256 = snapshot.signingCertSha256
                    )
                    val storedBinding = json.optString("bindingHash", "")
                    val storedEmail = json.optString("ownerEmail", "")
                    if (storedBinding == expectedBinding && storedEmail == DeviceSecurityGuard.OWNER_EMAIL) {
                        activated = true
                        activatedAt = json.optLong("activatedAt", 0L)
                        activatedId = json.optString("activationId", "")
                    }
                }
            }
        }

        return ActivationStateSnapshot(
            isActivated = activated,
            activatedAtMillis = activatedAt,
            activatedId = activatedId,
            pendingRequestId = pendingReqId,
            pendingRequestedAtMillis = pendingAt,
            failedAttempts = failed,
            lockoutUntilMillis = lockoutUntil,
            installSalt = installSalt
        )
    }

    suspend fun savePendingRequest(requestId: String, requestedAtMillis: Long) {
        context.securityDataStore.edit { prefs ->
            prefs[Keys.PENDING_REQUEST_ID] = requestId
            prefs[Keys.PENDING_REQUESTED_AT] = requestedAtMillis
        }
    }

    suspend fun recordFailedAttempt(maxAttempts: Int = 5, lockoutDurationMs: Long = 30_000L): Pair<Int, Long> {
        var newFailed = 0
        var newLockout = 0L
        context.securityDataStore.edit { prefs ->
            newFailed = (prefs[Keys.FAILED_ATTEMPTS] ?: 0) + 1
            if (newFailed >= maxAttempts) {
                newLockout = System.currentTimeMillis() + lockoutDurationMs
                prefs[Keys.FAILED_ATTEMPTS] = 0
                prefs[Keys.LOCKOUT_UNTIL] = newLockout
            } else {
                prefs[Keys.FAILED_ATTEMPTS] = newFailed
            }
        }
        return newFailed to newLockout
    }

    suspend fun markActivated(snapshot: DeviceSnapshot, activationId: String) {
        val now = System.currentTimeMillis()
        val bindingHash = DeviceSecurityGuard.computeDeviceBindingHash(
            deviceId = snapshot.deviceId,
            signingCertSha256 = snapshot.signingCertSha256
        )
        val json = JSONObject().apply {
            put("bindingHash", bindingHash)
            put("deviceId", snapshot.deviceId)
            put("ownerEmail", DeviceSecurityGuard.OWNER_EMAIL)
            put("activationId", activationId)
            put("activatedAt", now)
        }.toString()

        val sealed = encryptWithKeystore(json)
        context.securityDataStore.edit { prefs ->
            prefs[Keys.SEALED_ACTIVATION] = sealed
            prefs[Keys.PENDING_REQUEST_ID] = ""
            prefs[Keys.PENDING_REQUESTED_AT] = 0L
            prefs[Keys.FAILED_ATTEMPTS] = 0
            prefs[Keys.LOCKOUT_UNTIL] = 0L
        }
    }

    suspend fun clearActivation() {
        context.securityDataStore.edit { prefs ->
            prefs.remove(Keys.SEALED_ACTIVATION)
            prefs[Keys.PENDING_REQUEST_ID] = ""
            prefs[Keys.PENDING_REQUESTED_AT] = 0L
            prefs[Keys.FAILED_ATTEMPTS] = 0
            prefs[Keys.LOCKOUT_UNTIL] = 0L
        }
    }

    private fun getOrCreateAesKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    private fun encryptWithKeystore(plaintext: String): String {
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateAesKey())
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv, Base64.NO_WRAP) + ":" +
            Base64.encodeToString(cipherText, Base64.NO_WRAP)
    }

    private fun decryptWithKeystore(encoded: String): String? {
        return try {
            val parts = encoded.split(":")
            if (parts.size != 2) return null
            val iv = Base64.decode(parts[0], Base64.NO_WRAP)
            val cipherText = Base64.decode(parts[1], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateAesKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "boxbag_khata_device_lock_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
