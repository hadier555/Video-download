package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.safelock.data.SafeLockRepository
import com.example.safelock.data.VaultFileCategory
import com.example.safelock.security.CredentialStore
import com.example.safelock.security.LockCredentialType
import com.example.safelock.security.MasterKeyProvider
import com.example.safelock.security.VaultCrypto
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.GeneralSecurityException
import java.util.Random
import javax.crypto.SecretKey

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SafeLockSecurityTest {

    private class InMemoryMasterKeyProvider : MasterKeyProvider {
        private var key: SecretKey? = VaultCrypto.generateDataEncryptionKey()
        override fun getOrCreateMasterKey(): SecretKey {
            return key ?: VaultCrypto.generateDataEncryptionKey().also { key = it }
        }
        override fun deleteMasterKey() {
            key = null
        }
    }

    @Test
    fun `wrong PIN rejected, correct PIN accepted, and no plaintext stored in prefs`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CredentialStore(context, InMemoryMasterKeyProvider(), pbkdf2Iterations = 2_000)
        val recoveryKey = store.initializeVault(LockCredentialType.PIN_4, "4829", enableBiometric = false)

        val prefs = context.getSharedPreferences(CredentialStore.PREFS_NAME, Context.MODE_PRIVATE)
        val allValues = prefs.all.values.joinToString("|")
        assertFalse("Plaintext PIN must never be stored", allValues.contains("4829"))
        assertFalse("Plaintext recovery key must never be stored", allValues.contains(recoveryKey))

        assertFalse(store.verifyCredential("0000"))
        assertTrue(store.verifyCredential("4829"))
        assertEquals(0, store.remainingLockoutSeconds())
    }

    @Test
    fun `five consecutive wrong PIN attempts trigger cooldown lockout`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = CredentialStore(context, InMemoryMasterKeyProvider(), pbkdf2Iterations = 2_000)
        store.initializeVault(LockCredentialType.PIN_4, "1234", enableBiometric = false)

        val now = 1_000_000L
        repeat(5) {
            assertFalse(store.verifyCredential("9999", nowMs = now))
        }
        assertTrue(store.remainingLockoutSeconds(nowMs = now) > 0)
        // Even correct PIN is blocked during cooldown
        assertFalse(store.verifyCredential("1234", nowMs = now + 5_000L))
        // Accepted after cooldown expires
        assertTrue(store.verifyCredential("1234", nowMs = now + 35_000L))
    }

    @Test
    fun `recovery key restores exact DEK and credential change preserves encrypted files`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val keyProvider = InMemoryMasterKeyProvider()
        val store = CredentialStore(context, keyProvider, pbkdf2Iterations = 2_000)
        val recoveryKey = store.initializeVault(LockCredentialType.PIN_6, "135790")

        val originalDek = store.unwrapVaultKeyWithKeystore()
        assertNotNull(originalDek)
        val secretSample = "Top secret private document contents".toByteArray()
        val encrypted = VaultCrypto.encryptBytes(secretSample, originalDek!!)

        // Simulate wrong recovery key
        assertNull(store.verifyAndUnwrapWithRecoveryKey("SLK-AAAA-BBBB-CCCC-DDDD-EEEE"))

        // Simulate valid recovery key restoring DEK
        val recoveredDek = store.verifyAndUnwrapWithRecoveryKey(recoveryKey)
        assertNotNull(recoveredDek)
        assertArrayEquals(secretSample, VaultCrypto.decryptBytes(encrypted, recoveredDek!!))

        // Rotate recovery key and confirm old one no longer works
        val rotatedRecovery = store.rotateRecoveryKey(recoveredDek)
        assertNotEquals(recoveryKey, rotatedRecovery)
        assertNull(store.verifyAndUnwrapWithRecoveryKey(recoveryKey))
        assertNotNull(store.verifyAndUnwrapWithRecoveryKey(rotatedRecovery))

        // Change PIN -> Password and ensure encrypted data still decrypts
        store.updateCredential(LockCredentialType.PASSWORD, "VaultStrong#99")
        assertFalse(store.verifyCredential("135790"))
        assertTrue(store.verifyCredential("VaultStrong#99"))
        assertArrayEquals(secretSample, VaultCrypto.decryptBytes(encrypted, store.unwrapVaultKeyWithKeystore()!!))
    }

    @Test
    fun `chunked AES-256-GCM encrypts and decrypts empty and large multi-chunk files`() {
        val key = VaultCrypto.generateDataEncryptionKey()

        // Empty file round-trip
        val emptyEnc = VaultCrypto.encryptBytes(ByteArray(0), key)
        val emptyDec = VaultCrypto.decryptBytes(emptyEnc, key)
        assertEquals(0, emptyDec.size)

        // Large 1.5 MB multi-chunk file (~24 chunks of 64 KB)
        val largePlain = ByteArray(1_536 * 1024 + 317)
        Random(42L).nextBytes(largePlain)

        val encOut = ByteArrayOutputStream()
        val meta = VaultCrypto.encryptStream(largePlain.inputStream(), encOut, key, totalBytesHint = largePlain.size.toLong())
        assertEquals(largePlain.size.toLong(), meta.plaintextBytes)
        assertTrue(meta.encryptedBytes > meta.plaintextBytes)
        assertEquals(64, meta.sha256Hex.length)

        val encBytes = encOut.toByteArray()
        val decOut = ByteArrayOutputStream()
        val written = VaultCrypto.decryptStream(encBytes.inputStream(), decOut, key)
        assertEquals(largePlain.size.toLong(), written)
        assertArrayEquals(largePlain, decOut.toByteArray())
    }

    @Test
    fun `encrypting identical data twice uses unique IVs producing distinct ciphertexts`() {
        val key = VaultCrypto.generateDataEncryptionKey()
        val plain = "Identical content encrypted twice".toByteArray()
        val first = VaultCrypto.encryptBytes(plain, key)
        val second = VaultCrypto.encryptBytes(plain, key)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(plain, VaultCrypto.decryptBytes(first, key))
        assertArrayEquals(plain, VaultCrypto.decryptBytes(second, key))
    }

    @Test(expected = GeneralSecurityException::class)
    fun `tampered ciphertext fails authenticated GCM decryption`() {
        val key = VaultCrypto.generateDataEncryptionKey()
        val enc = VaultCrypto.encryptBytes("Integrity check payload".repeat(50).toByteArray(), key)
        // Flip one byte inside ciphertext body
        enc[enc.size - 10] = (enc[enc.size - 10].toInt() xor 0xFF).toByte()
        VaultCrypto.decryptBytes(enc, key)
    }

    @Test(expected = GeneralSecurityException::class)
    fun `decrypting with wrong key fails immediately`() {
        val correctKey = VaultCrypto.generateDataEncryptionKey()
        val wrongKey = VaultCrypto.generateDataEncryptionKey()
        val enc = VaultCrypto.encryptBytes("Private file bytes".toByteArray(), correctKey)
        VaultCrypto.decryptBytes(enc, wrongKey)
    }

    @Test
    fun `truncated vault file fails integrity check`() {
        val key = VaultCrypto.generateDataEncryptionKey()
        val largePlain = ByteArray(140 * 1024) { it.toByte() } // 3 chunks
        val enc = VaultCrypto.encryptBytes(largePlain, key)
        val truncated = enc.copyOf(enc.size / 2)
        var failed = false
        try {
            VaultCrypto.decryptBytes(truncated, key)
        } catch (e: Exception) {
            failed = e is GeneralSecurityException || e is java.io.IOException
        }
        assertTrue("Expected truncation to fail with security or IO error", failed)
    }

    @Test
    fun `file classification, storage check, and secure delete behave accurately`() {
        assertEquals(VaultFileCategory.PHOTO, SafeLockRepository.classifyCategory("image/jpeg", "pic.jpg"))
        assertEquals(VaultFileCategory.VIDEO, SafeLockRepository.classifyCategory("video/mp4", "clip.mp4"))
        assertEquals(VaultFileCategory.DOCUMENT, SafeLockRepository.classifyCategory(null, "report.pdf"))
        assertEquals(VaultFileCategory.DOCUMENT, SafeLockRepository.classifyCategory(null, "notes.docx"))
        assertEquals(VaultFileCategory.DOCUMENT, SafeLockRepository.classifyCategory(null, "sheet.xlsx"))
        assertEquals(VaultFileCategory.DOCUMENT, SafeLockRepository.classifyCategory(null, "deck.ppt"))
        assertEquals(VaultFileCategory.DOCUMENT, SafeLockRepository.classifyCategory(null, "archive.zip"))
        assertEquals(VaultFileCategory.OTHER, SafeLockRepository.classifyCategory("application/octet-stream", "data.bin"))

        assertFalse(SafeLockRepository.hasEnoughSpace(requiredBytes = 100_000_000L, availableBytes = 105_000_000L))
        assertTrue(SafeLockRepository.hasEnoughSpace(requiredBytes = 100_000_000L, availableBytes = 200_000_000L))

        val tmp = File.createTempFile("safelock_del_", ".tmp")
        tmp.writeBytes("sensitive bytes".toByteArray())
        assertTrue(tmp.exists())
        assertTrue(VaultCrypto.secureDelete(tmp, overwrite = true))
        assertFalse(tmp.exists())
    }
}
