package com.example.safelock.security

import android.content.Context
import android.content.SharedPreferences
import javax.crypto.SecretKey

enum class LockCredentialType(val label: String) {
    PIN_4("4-digit PIN"),
    PIN_6("6-digit PIN"),
    PASSWORD("Password")
}

enum class AutoLockTimeout(val label: String, val durationMs: Long) {
    IMMEDIATELY("Immediately", 0L),
    SECONDS_30("30 seconds", 30_000L),
    MINUTE_1("1 minute", 60_000L),
    MINUTES_5("5 minutes", 5 * 60_000L),
    NEVER_WHILE_OPEN("On app restart only", -1L)
}

data class SafeLockSettings(
    val isSetupComplete: Boolean = false,
    val credentialType: LockCredentialType = LockCredentialType.PIN_4,
    val biometricEnabled: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.IMMEDIATELY,
    val lockEntireAppOnLaunch: Boolean = false,
    val secureDeleteOverwrite: Boolean = true,
    val blockScreenshots: Boolean = false,
    val failedAttempts: Int = 0,
    val lockoutUntilMs: Long = 0L
)

/**
 * Secure local credential and wrapped-key store backed by private SharedPreferences
 * (`safelock_prefs`, excluded from Android cloud backups and device transfers).
 * Never stores plaintext PINs, passwords, or recovery keys.
 */
class CredentialStore(
    context: Context,
    private val masterKeyProvider: MasterKeyProvider = AndroidKeyStoreMasterKeyProvider(),
    private val pbkdf2Iterations: Int = VaultCrypto.PBKDF2_ITERATIONS
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        const val PREFS_NAME = "safelock_prefs"
        private const val KEY_SETUP = "setup_complete"
        private const val KEY_CRED_TYPE = "cred_type"
        private const val KEY_CRED_SALT = "cred_salt"
        private const val KEY_CRED_HASH = "cred_hash"
        private const val KEY_CRED_ITER = "cred_iter"

        private const val KEY_DEK_KS_IV = "dek_ks_iv"
        private const val KEY_DEK_KS_CIPHER = "dek_ks_cipher"

        private const val KEY_REC_HASH_SALT = "rec_hash_salt"
        private const val KEY_REC_HASH = "rec_hash"
        private const val KEY_REC_ITER = "rec_iter"
        private const val KEY_DEK_REC_SALT = "dek_rec_salt"
        private const val KEY_DEK_REC_IV = "dek_rec_iv"
        private const val KEY_DEK_REC_CIPHER = "dek_rec_cipher"

        private const val KEY_BIOMETRIC = "biometric_enabled"
        private const val KEY_AUTO_LOCK = "auto_lock_timeout"
        private const val KEY_LOCK_APP = "lock_entire_app"
        private const val KEY_SECURE_DELETE = "secure_delete"
        private const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"
        private const val KEY_FAILED_ATTEMPTS = "failed_attempts"
        private const val KEY_LOCKOUT_UNTIL = "lockout_until"

        private const val MAX_ATTEMPTS_BEFORE_COOLDOWN = 5
        private const val COOLDOWN_MS = 30_000L
    }

    fun isConfigured(): Boolean = prefs.getBoolean(KEY_SETUP, false)

    fun readSettings(): SafeLockSettings {
        val typeName = prefs.getString(KEY_CRED_TYPE, LockCredentialType.PIN_4.name)
        val timeoutName = prefs.getString(KEY_AUTO_LOCK, AutoLockTimeout.IMMEDIATELY.name)
        return SafeLockSettings(
            isSetupComplete = prefs.getBoolean(KEY_SETUP, false),
            credentialType = LockCredentialType.entries.firstOrNull { it.name == typeName }
                ?: LockCredentialType.PIN_4,
            biometricEnabled = prefs.getBoolean(KEY_BIOMETRIC, false),
            autoLockTimeout = AutoLockTimeout.entries.firstOrNull { it.name == timeoutName }
                ?: AutoLockTimeout.IMMEDIATELY,
            lockEntireAppOnLaunch = prefs.getBoolean(KEY_LOCK_APP, false),
            secureDeleteOverwrite = prefs.getBoolean(KEY_SECURE_DELETE, true),
            blockScreenshots = prefs.getBoolean(KEY_BLOCK_SCREENSHOTS, false),
            failedAttempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0),
            lockoutUntilMs = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        )
    }

    /**
     * Initializes Safe Lock for the first time:
     * - Hashes the chosen PIN/password with PBKDF2WithHmacSHA256
     * - Generates a random 256-bit DEK
     * - Wraps DEK with Android Keystore AND with a newly generated Recovery Key
     * Returns the one-time printable Recovery Key to show to the user.
     */
    fun initializeVault(
        credentialType: LockCredentialType,
        secret: String,
        enableBiometric: Boolean = false
    ): String {
        val credHash = VaultCrypto.hashSecret(secret.toCharArray(), pbkdf2Iterations)
        val dek = VaultCrypto.generateDataEncryptionKey()
        val masterKey = masterKeyProvider.getOrCreateMasterKey()
        val ksWrapped = VaultCrypto.wrapKey(dek, masterKey)

        val recoveryKey = VaultCrypto.generateRecoveryKey()
        val normalizedRecovery = VaultCrypto.normalizeRecoveryKey(recoveryKey)
        val recHash = VaultCrypto.hashSecret(normalizedRecovery.toCharArray(), pbkdf2Iterations)
        val recWrapSalt = VaultCrypto.generateSalt()
        val recKek = VaultCrypto.deriveAesKeyFromSecret(normalizedRecovery.toCharArray(), recWrapSalt, pbkdf2Iterations)
        val recWrapped = VaultCrypto.wrapKey(dek, recKek)

        prefs.edit()
            .putBoolean(KEY_SETUP, true)
            .putString(KEY_CRED_TYPE, credentialType.name)
            .putString(KEY_CRED_SALT, credHash.saltBase64)
            .putString(KEY_CRED_HASH, credHash.hashBase64)
            .putInt(KEY_CRED_ITER, credHash.iterations)
            .putString(KEY_DEK_KS_IV, ksWrapped.ivBase64)
            .putString(KEY_DEK_KS_CIPHER, ksWrapped.cipherBase64)
            .putString(KEY_REC_HASH_SALT, recHash.saltBase64)
            .putString(KEY_REC_HASH, recHash.hashBase64)
            .putInt(KEY_REC_ITER, recHash.iterations)
            .putString(KEY_DEK_REC_SALT, VaultCrypto.encodeBase64(recWrapSalt))
            .putString(KEY_DEK_REC_IV, recWrapped.ivBase64)
            .putString(KEY_DEK_REC_CIPHER, recWrapped.cipherBase64)
            .putBoolean(KEY_BIOMETRIC, enableBiometric)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .commit()

        return recoveryKey
    }

    fun verifyCredential(secret: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (nowMs < lockoutUntil) return false

        val salt = prefs.getString(KEY_CRED_SALT, null) ?: return false
        val hash = prefs.getString(KEY_CRED_HASH, null) ?: return false
        val iter = prefs.getInt(KEY_CRED_ITER, pbkdf2Iterations)

        val valid = VaultCrypto.verifySecret(
            secret.toCharArray(),
            HashedSecret(saltBase64 = salt, hashBase64 = hash, iterations = iter)
        )
        if (valid) {
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .apply()
        } else {
            val attempts = prefs.getInt(KEY_FAILED_ATTEMPTS, 0) + 1
            val nextLockout = if (attempts >= MAX_ATTEMPTS_BEFORE_COOLDOWN) nowMs + COOLDOWN_MS else 0L
            prefs.edit()
                .putInt(KEY_FAILED_ATTEMPTS, attempts)
                .putLong(KEY_LOCKOUT_UNTIL, nextLockout)
                .apply()
        }
        return valid
    }

    fun remainingLockoutSeconds(nowMs: Long = System.currentTimeMillis()): Int {
        val lockoutUntil = prefs.getLong(KEY_LOCKOUT_UNTIL, 0L)
        if (nowMs >= lockoutUntil) return 0
        return ((lockoutUntil - nowMs + 999L) / 1000L).toInt()
    }

    /**
     * Unwraps the 256-bit DEK using the Android Keystore master key.
     */
    fun unwrapVaultKeyWithKeystore(): SecretKey? {
        val iv = prefs.getString(KEY_DEK_KS_IV, null) ?: return null
        val cipher = prefs.getString(KEY_DEK_KS_CIPHER, null) ?: return null
        return try {
            val masterKey = masterKeyProvider.getOrCreateMasterKey()
            VaultCrypto.unwrapKey(WrappedBlob(iv, cipher), masterKey)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Recovers the DEK using the user's real Recovery Key without losing encrypted files.
     */
    fun verifyAndUnwrapWithRecoveryKey(recoveryKeyInput: String): SecretKey? {
        val normalized = VaultCrypto.normalizeRecoveryKey(recoveryKeyInput)
        if (normalized.length < 16) return null

        val recHashSalt = prefs.getString(KEY_REC_HASH_SALT, null) ?: return null
        val recHash = prefs.getString(KEY_REC_HASH, null) ?: return null
        val recIter = prefs.getInt(KEY_REC_ITER, pbkdf2Iterations)

        val ok = VaultCrypto.verifySecret(
            normalized.toCharArray(),
            HashedSecret(recHashSalt, recHash, recIter)
        )
        if (!ok) return null

        val wrapSaltStr = prefs.getString(KEY_DEK_REC_SALT, null) ?: return null
        val wrapIv = prefs.getString(KEY_DEK_REC_IV, null) ?: return null
        val wrapCipher = prefs.getString(KEY_DEK_REC_CIPHER, null) ?: return null

        return try {
            val wrapSalt = VaultCrypto.decodeBase64(wrapSaltStr)
            val recKek = VaultCrypto.deriveAesKeyFromSecret(normalized.toCharArray(), wrapSalt, recIter)
            val dek = VaultCrypto.unwrapKey(WrappedBlob(wrapIv, wrapCipher), recKek)
            // Re-wrap with Android Keystore in case Keystore key was rotated/lost
            val ksWrapped = VaultCrypto.wrapKey(dek, masterKeyProvider.getOrCreateMasterKey())
            prefs.edit()
                .putString(KEY_DEK_KS_IV, ksWrapped.ivBase64)
                .putString(KEY_DEK_KS_CIPHER, ksWrapped.cipherBase64)
                .putInt(KEY_FAILED_ATTEMPTS, 0)
                .putLong(KEY_LOCKOUT_UNTIL, 0L)
                .commit()
            dek
        } catch (_: Exception) {
            null
        }
    }

    fun updateCredential(credentialType: LockCredentialType, newSecret: String) {
        val credHash = VaultCrypto.hashSecret(newSecret.toCharArray(), pbkdf2Iterations)
        prefs.edit()
            .putString(KEY_CRED_TYPE, credentialType.name)
            .putString(KEY_CRED_SALT, credHash.saltBase64)
            .putString(KEY_CRED_HASH, credHash.hashBase64)
            .putInt(KEY_CRED_ITER, credHash.iterations)
            .putInt(KEY_FAILED_ATTEMPTS, 0)
            .putLong(KEY_LOCKOUT_UNTIL, 0L)
            .commit()
    }

    /**
     * Rotates the Recovery Key by re-wrapping the active DEK under a fresh high-entropy Recovery Key.
     */
    fun rotateRecoveryKey(activeDek: SecretKey): String {
        val newRecovery = VaultCrypto.generateRecoveryKey()
        val normalized = VaultCrypto.normalizeRecoveryKey(newRecovery)
        val recHash = VaultCrypto.hashSecret(normalized.toCharArray(), pbkdf2Iterations)
        val recWrapSalt = VaultCrypto.generateSalt()
        val recKek = VaultCrypto.deriveAesKeyFromSecret(normalized.toCharArray(), recWrapSalt, pbkdf2Iterations)
        val recWrapped = VaultCrypto.wrapKey(activeDek, recKek)

        prefs.edit()
            .putString(KEY_REC_HASH_SALT, recHash.saltBase64)
            .putString(KEY_REC_HASH, recHash.hashBase64)
            .putInt(KEY_REC_ITER, recHash.iterations)
            .putString(KEY_DEK_REC_SALT, VaultCrypto.encodeBase64(recWrapSalt))
            .putString(KEY_DEK_REC_IV, recWrapped.ivBase64)
            .putString(KEY_DEK_REC_CIPHER, recWrapped.cipherBase64)
            .commit()
        return newRecovery
    }

    fun setBiometricEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BIOMETRIC, enabled).apply()
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        prefs.edit().putString(KEY_AUTO_LOCK, timeout.name).apply()
    }

    fun setLockEntireAppOnLaunch(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_LOCK_APP, enabled).apply()
    }

    fun setSecureDeleteOverwrite(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SECURE_DELETE, enabled).apply()
    }

    fun setBlockScreenshots(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_BLOCK_SCREENSHOTS, enabled).apply()
    }

    /**
     * Complete destructive reset (only when user explicitly wipes vault after losing credentials).
     */
    fun wipeCredentials() {
        masterKeyProvider.deleteMasterKey()
        prefs.edit().clear().commit()
    }
}
