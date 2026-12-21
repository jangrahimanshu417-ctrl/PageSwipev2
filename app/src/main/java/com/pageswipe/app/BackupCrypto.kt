package com.pageswipe.app

import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * v3.6.4 "Protect backups with a password" (pure javax.crypto; unit-tested in BackupCryptoTest).
 *
 * Protected .lwb layout, version 1. NEVER change it: every protected backup ever written must keep restoring.
 * (A different layout would need a new magic, e.g. "LEAFWHIRL2", and this reader kept as it is.)
 *
 *   offset    size  field
 *   0         10    magic, ASCII "LEAFWHIRL1"
 *   10        1     key-derivation id: 1 = PBKDF2WithHmacSHA256
 *   11        4     PBKDF2 iteration count, big-endian (written as 210,000; read: 10,000–5,000,000)
 *   15        1     salt length S (16)
 *   16        S     salt, random for every file
 *   16+S      1     IV length N (12)
 *   17+S      N     AES-GCM IV, random for every file
 *   17+S+N    rest  AES-256-GCM ciphertext followed by its 16-byte authentication tag
 *
 * With S = 16 and N = 12 the header is 45 bytes and the ciphertext starts at offset 45.
 * The whole header (bytes 0 to 17+S+N) is authenticated as GCM additional data, so no field can be altered.
 * Key = PBKDF2WithHmacSHA256(password, salt, iterations, 256 bits). Plaintext = the UTF-8 backup JSON, exactly the
 * content of a plain .lwb.
 */
object BackupCrypto {
    const val MAGIC = "LEAFWHIRL1"
    private val MAGIC_BYTES: ByteArray = MAGIC.toByteArray(StandardCharsets.US_ASCII)
    const val KDF_PBKDF2_SHA256 = 1
    const val DEFAULT_ITERATIONS = 210_000
    const val MIN_ITERATIONS = 10_000
    const val MAX_ITERATIONS = 5_000_000
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val TRANSFORM = "AES/GCM/NoPadding"
    private const val KDF_NAME = "PBKDF2WithHmacSHA256"

    /** The password didn't open the file (or the file was changed after it was saved). */
    class WrongPasswordException : Exception("wrong password, or the file was changed")

    /** The file starts with the magic but its header can't be read. */
    class DamagedException(reason: String) : Exception(reason)

    fun hasMagic(head: ByteArray): Boolean =
        head.size >= MAGIC_BYTES.size && MAGIC_BYTES.indices.all { head[it] == MAGIC_BYTES[it] }

    data class Header(val kdf: Int, val iterations: Int, val salt: ByteArray, val iv: ByteArray, val length: Int) {
        override fun equals(other: Any?): Boolean =
            other is Header && kdf == other.kdf && iterations == other.iterations && length == other.length &&
                salt.contentEquals(other.salt) && iv.contentEquals(other.iv)

        override fun hashCode(): Int = (kdf * 31 + iterations) * 31 + length
    }

    /** The header of a protected file, or null when [bytes] is not one or is too short to be one. */
    fun readHeader(bytes: ByteArray): Header? {
        if (!hasMagic(bytes)) return null
        var p = MAGIC_BYTES.size
        if (bytes.size < p + 6) return null
        val kdf = bytes[p].toInt() and 0xFF
        p += 1
        val iterations = ByteBuffer.wrap(bytes, p, 4).int
        p += 4
        val saltLen = bytes[p].toInt() and 0xFF
        p += 1
        if (saltLen == 0 || bytes.size < p + saltLen + 1) return null
        val salt = bytes.copyOfRange(p, p + saltLen)
        p += saltLen
        val ivLen = bytes[p].toInt() and 0xFF
        p += 1
        if (ivLen == 0 || bytes.size < p + ivLen) return null
        val iv = bytes.copyOfRange(p, p + ivLen)
        p += ivLen
        return Header(kdf, iterations, salt, iv, p)
    }

    /** A protected backup of [plain]. */
    fun encrypt(
        plain: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom()
    ): ByteArray {
        require(password.isNotEmpty()) { "empty password" }
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val header = ByteBuffer.allocate(MAGIC_BYTES.size + 1 + 4 + 1 + salt.size + 1 + iv.size)
            .put(MAGIC_BYTES)
            .put(KDF_PBKDF2_SHA256.toByte())
            .putInt(iterations)
            .put(salt.size.toByte())
            .put(salt)
            .put(iv.size.toByte())
            .put(iv)
            .array()
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(header)
        return header + cipher.doFinal(plain)
    }

    /** The plaintext of a protected backup. Throws [WrongPasswordException] or [DamagedException]. */
    fun decrypt(file: ByteArray, password: CharArray): ByteArray {
        val h = readHeader(file) ?: throw DamagedException("the protected file's header can't be read")
        if (h.kdf != KDF_PBKDF2_SHA256) throw DamagedException("unknown protection type")
        if (h.iterations < MIN_ITERATIONS || h.iterations > MAX_ITERATIONS) throw DamagedException("damaged protection header")
        if (file.size - h.length < TAG_BITS / 8) throw DamagedException("the protected file is cut short")
        if (password.isEmpty()) throw WrongPasswordException()
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, h.salt, h.iterations), GCMParameterSpec(TAG_BITS, h.iv))
        cipher.updateAAD(file, 0, h.length)
        try {
            return cipher.doFinal(file, h.length, file.size - h.length)
        } catch (e: BadPaddingException) {
            // AEADBadTagException (a wrong key or a changed byte) is a BadPaddingException.
            throw WrongPasswordException()
        }
    }

    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, iterations, KEY_BITS)
        try {
            val bytes = SecretKeyFactory.getInstance(KDF_NAME).generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
