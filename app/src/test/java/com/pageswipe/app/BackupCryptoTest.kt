package com.pageswipe.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/** v3.6.4 "Protect with a password": encrypt → decrypt → verify, the fixed file layout, wrong passwords, tampering. */
class BackupCryptoTest {
    // Fewer PBKDF2 rounds than the app's 210,000 keep the test quick; the count is stored in the file either way.
    private val rounds = 10_000

    private val json = "{\n  \"version\": 14,\n  \"backupHeader\": {\n    \"app\": \"Leafwhirl\",\n    \"format\": 1,\n" +
        "    \"books\": 3,\n    \"rated\": 2,\n    \"savedAt\": 1766334000000\n  },\n  \"books\": [\n" +
        "    {\"id\": \"a\", \"vibe\": \"LOVED\"}, {\"id\": \"b\", \"vibe\": \"GOOD\"}, {\"id\": \"c\", \"vibe\": \"UNRATED\"}\n  ]\n}\n"

    @Test
    fun encryptDecryptVerifyRoundTrip() {
        val plain = json.toByteArray(StandardCharsets.UTF_8)
        val file = BackupCrypto.encrypt(plain, "tea & toast ☕".toCharArray(), rounds)
        assertEquals(BackupNaming.Format.ENCRYPTED, BackupNaming.sniff(file))
        val back = BackupCrypto.decrypt(file, "tea & toast ☕".toCharArray())
        assertArrayEquals(plain, back)
        // "Verify": the decrypted text carries the same record counts that were saved.
        val summary = BackupNaming.headerSummary(String(back, StandardCharsets.UTF_8))
        assertEquals(BackupNaming.Summary(3, 2, 1766334000000L), summary)
    }

    @Test
    fun fixedLayoutVersion1() {
        val file = BackupCrypto.encrypt("{}".toByteArray(), "pw123456".toCharArray(), rounds)
        assertEquals("LEAFWHIRL1", String(file.copyOfRange(0, 10), StandardCharsets.US_ASCII))
        assertEquals(1, file[10].toInt())
        assertEquals(rounds, ByteBuffer.wrap(file, 11, 4).int)
        assertEquals(16, file[15].toInt())
        assertEquals(12, file[32].toInt())
        val h = BackupCrypto.readHeader(file)
        assertNotNull(h)
        assertEquals(45, h!!.length)
        // 2 bytes of JSON + the 16-byte GCM tag after the 45-byte header.
        assertEquals(45 + 2 + 16, file.size)
        assertNull(BackupCrypto.readHeader("{\"version\":14}".toByteArray()))
    }

    @Test
    fun saltAndIvDifferEveryTime() {
        val a = BackupCrypto.encrypt("{}".toByteArray(), "pw123456".toCharArray(), rounds)
        val b = BackupCrypto.encrypt("{}".toByteArray(), "pw123456".toCharArray(), rounds)
        assertTrue(!a.copyOfRange(16, 45).contentEquals(b.copyOfRange(16, 45)))
    }

    @Test
    fun wrongPasswordAndChangedBytesAreRefused() {
        val file = BackupCrypto.encrypt(json.toByteArray(), "right-one".toCharArray(), rounds)
        try {
            BackupCrypto.decrypt(file, "wrong-one".toCharArray())
            fail("a wrong password must not open the file")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // expected
        }
        val changed = file.copyOf()
        changed[changed.size - 20] = (changed[changed.size - 20].toInt() xor 1).toByte()
        try {
            BackupCrypto.decrypt(changed, "right-one".toCharArray())
            fail("a changed byte must be caught")
        } catch (e: BackupCrypto.WrongPasswordException) {
            // expected
        }
        // The header is authenticated too: a changed iteration count is refused.
        val header = file.copyOf()
        header[14] = (header[14].toInt() xor 1).toByte()
        try {
            BackupCrypto.decrypt(header, "right-one".toCharArray())
            fail("a changed header must be caught")
        } catch (e: Exception) {
            assertTrue(e is BackupCrypto.WrongPasswordException || e is BackupCrypto.DamagedException)
        }
        try {
            BackupCrypto.decrypt(file.copyOf(50), "right-one".toCharArray())
            fail("a cut-short file must be refused")
        } catch (e: Exception) {
            assertTrue(e is BackupCrypto.WrongPasswordException || e is BackupCrypto.DamagedException)
        }
    }
}
