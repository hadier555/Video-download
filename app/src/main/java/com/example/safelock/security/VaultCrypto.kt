package com.example.safelock.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Abstraction for wrapping/unwrapping the 256-bit Vault Data Encryption Key (DEK).
 * Production uses AndroidKeyStore (hardware-backed when available).
 */
interface MasterKeyProvider {
    fun getOrCreateMasterKey(): SecretKey
    fun deleteMasterKey()
}

class AndroidKeyStoreMasterKeyProvider(
    private val alias: String = DEFAULT_KEY_ALIAS
) : MasterKeyProvider {

    companion object {
        const val DEFAULT_KEY_ALIAS = "safelock_master_key_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }

    override fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun deleteMasterKey() {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(alias)) {
                keyStore.deleteEntry(alias)
            }
        } catch (_: Exception) {
            // Keystore cleanup best effort
        }
    }
}

data class EncryptionResult(
    val plaintextBytes: Long,
    val encryptedBytes: Long,
    val sha256Hex: String
)

data class WrappedBlob(
    val ivBase64: String,
    val cipherBase64: String
)

data class HashedSecret(
    val saltBase64: String,
    val hashBase64: String,
    val iterations: Int
)

/**
 * Cryptographic engine for Safe Lock:
 * - Chunked streaming AES-256-GCM with unique random 12-byte IV per chunk
 * - Associated Data (AAD) authenticating file header, chunk index, and EOF marker
 * - PBKDF2WithHmacSHA256 password/PIN/recovery-key hashing with constant-time compare
 * - Two-slot envelope wrapping for the 256-bit DEK (Keystore + Recovery Key)
 */
object VaultCrypto {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'L'.code.toByte(), 'K'.code.toByte(), '1'.code.toByte())
    const val DEFAULT_CHUNK_SIZE = 64 * 1024 // 64 KB chunks for smooth streaming of large videos
    private const val IV_LENGTH_BYTES = 12
    private const val GCM_TAG_BITS = 128
    const val PBKDF2_ITERATIONS = 40_000
    private const val SALT_BYTES = 16
    private const val KEY_LENGTH_BITS = 256
    private const val RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private val secureRandom = SecureRandom()

    fun generateDataEncryptionKey(): SecretKey {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return SecretKeySpec(bytes, "AES")
    }

    fun generateRecoveryKey(): String {
        val groups = (0 until 5).map {
            buildString(4) {
                repeat(4) {
                    append(RECOVERY_ALPHABET[secureRandom.nextInt(RECOVERY_ALPHABET.length)])
                }
            }
        }
        return "SLK-" + groups.joinToString("-")
    }

    fun normalizeRecoveryKey(input: String): String {
        return input.uppercase()
            .replace(Regex("""[^A-Z0-9]"""), "")
            .removePrefix("SLK")
    }

    fun hashSecret(secret: CharArray, iterations: Int = PBKDF2_ITERATIONS): HashedSecret {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        val derived = derivePbkdf2(secret, salt, iterations, 32)
        return HashedSecret(
            saltBase64 = encodeBase64(salt),
            hashBase64 = encodeBase64(derived),
            iterations = iterations
        )
    }

    fun verifySecret(secret: CharArray, stored: HashedSecret): Boolean {
        return try {
            val salt = decodeBase64(stored.saltBase64)
            val expected = decodeBase64(stored.hashBase64)
            val actual = derivePbkdf2(secret, salt, stored.iterations, expected.size)
            val matches = MessageDigest.isEqual(expected, actual)
            actual.fill(0)
            matches
        } catch (_: Exception) {
            false
        }
    }

    fun deriveAesKeyFromSecret(secret: CharArray, salt: ByteArray, iterations: Int = PBKDF2_ITERATIONS): SecretKey {
        val bytes = derivePbkdf2(secret, salt, iterations, 32)
        val key = SecretKeySpec(bytes, "AES")
        bytes.fill(0)
        return key
    }

    fun generateSalt(): ByteArray {
        val salt = ByteArray(SALT_BYTES)
        secureRandom.nextBytes(salt)
        return salt
    }

    fun wrapKey(dataKey: SecretKey, wrappingKey: SecretKey): WrappedBlob {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Do NOT pass custom IV for AndroidKeyStore with randomizedEncryptionRequired(true);
        // Keystore generates a fresh cryptographically secure IV automatically.
        cipher.init(Cipher.ENCRYPT_MODE, wrappingKey)
        val encrypted = cipher.doFinal(dataKey.encoded)
        return WrappedBlob(
            ivBase64 = encodeBase64(cipher.iv),
            cipherBase64 = encodeBase64(encrypted)
        )
    }

    fun unwrapKey(blob: WrappedBlob, wrappingKey: SecretKey): SecretKey {
        val iv = decodeBase64(blob.ivBase64)
        val ciphertext = decodeBase64(blob.cipherBase64)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, wrappingKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val raw = cipher.doFinal(ciphertext)
        val key = SecretKeySpec(raw, "AES")
        raw.fill(0)
        return key
    }

    /**
     * Encrypts [input] to [output] using chunked AES-256-GCM.
     * Computes SHA-256 of the plaintext in a single streaming pass.
     */
    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        dataKey: SecretKey,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
        totalBytesHint: Long = -1L,
        onProgress: ((copiedBytes: Long, totalBytes: Long) -> Unit)? = null
    ): EncryptionResult {
        require(chunkSize in 1024..(1024 * 1024)) { "Invalid chunk size" }
        val digest = MessageDigest.getInstance("SHA-256")
        val bufferedIn = BufferedInputStream(input, chunkSize)
        val dataOut = DataOutputStream(BufferedOutputStream(output, chunkSize))

        dataOut.write(MAGIC)
        dataOut.writeInt(chunkSize)

        var totalPlain = 0L
        var totalEnc = 8L // header bytes
        var chunkIndex = 0
        val buffer = ByteArray(chunkSize)
        var pendingBuffer = ByteArray(chunkSize)
        var pendingCount = readFull(bufferedIn, pendingBuffer)

        // Handle 0-byte empty files with a single authenticated empty final chunk
        if (pendingCount <= 0) {
            val iv = nextIv()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(buildAad(chunkSize, 0, isFinal = true))
            val encrypted = cipher.doFinal(ByteArray(0))
            dataOut.write(iv)
            dataOut.writeInt(encrypted.size)
            dataOut.write(encrypted)
            totalEnc += IV_LENGTH_BYTES + 4 + encrypted.size
        } else {
            while (pendingCount > 0) {
                val nextCount = readFull(bufferedIn, buffer)
                val isFinal = nextCount <= 0

                digest.update(pendingBuffer, 0, pendingCount)
                val iv = nextIv()
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.updateAAD(buildAad(chunkSize, chunkIndex, isFinal))
                val encrypted = cipher.doFinal(pendingBuffer, 0, pendingCount)

                dataOut.write(iv)
                dataOut.writeInt(encrypted.size)
                dataOut.write(encrypted)

                totalPlain += pendingCount
                totalEnc += IV_LENGTH_BYTES + 4 + encrypted.size
                chunkIndex++
                onProgress?.invoke(totalPlain, totalBytesHint)

                if (isFinal) break
                val tmp = pendingBuffer
                pendingBuffer = buffer.copyOf()
                pendingCount = nextCount
                tmp.fill(0)
            }
        }

        pendingBuffer.fill(0)
        buffer.fill(0)
        dataOut.flush()

        return EncryptionResult(
            plaintextBytes = totalPlain,
            encryptedBytes = totalEnc,
            sha256Hex = digest.digest().toHex()
        )
    }

    /**
     * Decrypts a chunked SLK1 AES-256-GCM stream back to plaintext.
     * Throws [AEADBadTagException] or [IOException] if tampered, truncated, or wrong key.
     */
    fun decryptStream(
        input: InputStream,
        output: OutputStream,
        dataKey: SecretKey,
        onProgress: ((writtenBytes: Long) -> Unit)? = null
    ): Long {
        val dataIn = DataInputStream(BufferedInputStream(input, DEFAULT_CHUNK_SIZE))
        val bufferedOut = BufferedOutputStream(output, DEFAULT_CHUNK_SIZE)

        val headerMagic = ByteArray(MAGIC.size)
        dataIn.readFully(headerMagic)
        if (!headerMagic.contentEquals(MAGIC)) {
            throw IOException("Invalid or corrupted Safe Lock vault file.")
        }
        val chunkSize = dataIn.readInt()
        if (chunkSize !in 1024..(1024 * 1024)) {
            throw IOException("Unsupported Safe Lock chunk header.")
        }

        var chunkIndex = 0
        var totalWritten = 0L

        while (true) {
            val iv = ByteArray(IV_LENGTH_BYTES)
            val firstByte = dataIn.read()
            if (firstByte == -1) {
                if (chunkIndex == 0) {
                    throw AEADBadTagException("Vault file is truncated (missing final chunk).")
                }
                throw AEADBadTagException("Vault file appears truncated before EOF marker.")
            }
            iv[0] = firstByte.toByte()
            if (IV_LENGTH_BYTES > 1) {
                dataIn.readFully(iv, 1, IV_LENGTH_BYTES - 1)
            }

            val cipherLen = dataIn.readInt()
            if (cipherLen < 16 || cipherLen > chunkSize + 1024) {
                throw IOException("Corrupted encrypted chunk length.")
            }
            val ciphertext = ByteArray(cipherLen)
            dataIn.readFully(ciphertext)

            // Peek 1 byte to know whether this chunk is the final chunk
            val isFinal = !hasMoreBytes(dataIn)

            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(buildAad(chunkSize, chunkIndex, isFinal))
            val plaintext = cipher.doFinal(ciphertext)

            bufferedOut.write(plaintext)
            totalWritten += plaintext.size
            plaintext.fill(0)
            chunkIndex++
            onProgress?.invoke(totalWritten)

            if (isFinal) break
        }

        bufferedOut.flush()
        return totalWritten
    }

    fun encryptBytes(plain: ByteArray, dataKey: SecretKey): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        encryptStream(plain.inputStream(), out, dataKey, chunkSize = DEFAULT_CHUNK_SIZE)
        return out.toByteArray()
    }

    fun decryptBytes(cipherBytes: ByteArray, dataKey: SecretKey): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        decryptStream(cipherBytes.inputStream(), out, dataKey)
        return out.toByteArray()
    }

    /**
     * Overwrites a private file with zeros before unlinking when [overwrite] is enabled.
     * For files larger than 16 MB, overwrites header, middle, and footer regions to stay fast.
     */
    fun secureDelete(file: File, overwrite: Boolean = true): Boolean {
        if (!file.exists()) return true
        if (overwrite && file.isFile) {
            try {
                val len = file.length()
                val zeros = ByteArray(minOf(len, 64 * 1024L).toInt().coerceAtLeast(1))
                if (len <= 16L * 1024 * 1024) {
                    FileOutputStream(file).use { out ->
                        var remaining = len
                        while (remaining > 0) {
                            val toWrite = minOf(remaining, zeros.size.toLong()).toInt()
                            out.write(zeros, 0, toWrite)
                            remaining -= toWrite
                        }
                        out.fd.sync()
                    }
                } else {
                    RandomAccessFile(file, "rws").use { raf ->
                        val offsets = listOf(0L, (len / 2).coerceAtLeast(0L), (len - zeros.size).coerceAtLeast(0L))
                        offsets.forEach { offset ->
                            raf.seek(offset)
                            raf.write(zeros)
                        }
                    }
                }
            } catch (_: Exception) {
                // Continue to unlink even if overwrite is interrupted
            }
        }
        return file.delete()
    }

    private fun nextIv(): ByteArray {
        val iv = ByteArray(IV_LENGTH_BYTES)
        secureRandom.nextBytes(iv)
        return iv
    }

    private fun buildAad(chunkSize: Int, chunkIndex: Int, isFinal: Boolean): ByteArray {
        return ByteArray(13).apply {
            MAGIC.copyInto(this, 0)
            this[4] = (chunkSize ushr 24).toByte()
            this[5] = (chunkSize ushr 16).toByte()
            this[6] = (chunkSize ushr 8).toByte()
            this[7] = chunkSize.toByte()
            this[8] = (chunkIndex ushr 24).toByte()
            this[9] = (chunkIndex ushr 16).toByte()
            this[10] = (chunkIndex ushr 8).toByte()
            this[11] = chunkIndex.toByte()
            this[12] = if (isFinal) 1 else 0
        }
    }

    private fun readFull(input: InputStream, buffer: ByteArray): Int {
        var total = 0
        while (total < buffer.size) {
            val read = input.read(buffer, total, buffer.size - total)
            if (read == -1) break
            total += read
        }
        return total
    }

    private fun hasMoreBytes(stream: InputStream): Boolean {
        stream.mark(1)
        val next = stream.read()
        return if (next == -1) {
            false
        } else {
            stream.reset()
            true
        }
    }

    private fun derivePbkdf2(secret: CharArray, salt: ByteArray, iterations: Int, outputBytes: Int): ByteArray {
        val spec = PBEKeySpec(secret, salt, iterations, outputBytes * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun encodeBase64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun decodeBase64(value: String): ByteArray = Base64.getDecoder().decode(value)

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
