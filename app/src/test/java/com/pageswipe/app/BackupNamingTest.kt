package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/** v3.6.4 backups: names and sorting, "Latest", the cleanup rules, words and old-format detection. Pure logic only. */
class BackupNamingTest {
    private val utc = ZoneOffset.UTC

    private fun e(name: String, modified: Long = 0L, size: Long = 100L, good: Boolean = true) =
        BackupNaming.Entry(key = name, name = name, lastModified = modified, size = size, good = good)

    // ---- Name format and sorting ----

    @Test
    fun fileNameIsAppDateTimeWithSecondsAndLwb() {
        val name = BackupNaming.fileName(LocalDateTime.of(2026, 12, 21, 16, 20, 5))
        assertEquals("Leafwhirl-backup-2026-12-21-162005.lwb", name)
        assertEquals(LocalDateTime.of(2026, 12, 21, 16, 20, 5), BackupNaming.parseTime(name))
        assertEquals(".Leafwhirl-backup-2026-12-21-162005.lwb.part", BackupNaming.partName(name))
        assertTrue(BackupNaming.isOwnPartName(BackupNaming.partName(name)))
    }

    @Test
    fun ownNamesAreExactlyThisAppsPattern() {
        assertTrue(BackupNaming.isOwnName("Leafwhirl-backup-2026-12-21-162005.lwb"))
        assertTrue(BackupNaming.isOwnName("Leafwhirl-backup-2026-12-20-141502.leafwhirl.json"))
        assertFalse(BackupNaming.isOwnName("Leafwhirl-backup-2026-12-21-162005 (1).lwb"))
        assertFalse(BackupNaming.isOwnName("leafwhirl-backup-2026-12-21-162005.lwb"))
        assertFalse(BackupNaming.isOwnName("Leafwhirl-backup-2026-13-45-999999.lwb"))
        assertFalse(BackupNaming.isOwnName("Leafwhirl-Backup-2026-12-20.json"))
        assertFalse(BackupNaming.isOwnName("Notes-backup-2026-12-21-162005.lwb"))
        assertFalse(BackupNaming.isOwnName(null))
    }

    @Test
    fun olderNamesAreRecognised() {
        assertTrue(BackupNaming.isRecognisedName("Leafwhirl-backup-2026-12-20-141502.leafwhirl.json"))
        assertTrue(BackupNaming.isRecognisedName("Leafwhirl-Backup-2026-12-20.json"))
        assertTrue(BackupNaming.isRecognisedName("Leafwhirl-ReadingProfile-Backup.json"))
        assertTrue(BackupNaming.isRecognisedName("Leafwhirl-ReadingProfile-Backup (1).json"))
        assertTrue(BackupNaming.isRecognisedName("PageSwipe-ReadingProfile-Backup.json"))
        assertTrue(BackupNaming.isRecognisedName("anything.LWB"))
        assertFalse(BackupNaming.isRecognisedName("holiday.json"))
        assertFalse(BackupNaming.isRecognisedName("Leafwhirl-notes.json"))
        assertFalse(BackupNaming.isRecognisedName(".Leafwhirl-backup-2026-12-21-162005.lwb.part"))
        assertFalse(BackupNaming.isRecognisedName(null))
    }

    @Test
    fun newestFirstUsesTheTimeInTheNameThenLastModified() {
        val files = listOf(
            e("Leafwhirl-backup-2026-12-01-100000.lwb", modified = 9_000_000_000_000L),
            e("Leafwhirl-backup-2026-12-03-100000.lwb", modified = 1L),
            e("Leafwhirl-ReadingProfile-Backup.json", modified = LocalDateTime.of(2026, 12, 2, 0, 0).toInstant(utc).toEpochMilli()),
            e("Leafwhirl-backup-2026-12-03-100001.lwb", modified = 1L)
        )
        assertEquals(
            listOf(
                "Leafwhirl-backup-2026-12-03-100001.lwb",
                "Leafwhirl-backup-2026-12-03-100000.lwb",
                "Leafwhirl-ReadingProfile-Backup.json",
                "Leafwhirl-backup-2026-12-01-100000.lwb"
            ),
            BackupNaming.newestFirst(files, utc).map { it.name }
        )
    }

    // ---- Latest ----

    @Test
    fun latestIsTheNewestGoodNonEmptyBackup() {
        val files = listOf(
            e("Leafwhirl-backup-2026-12-05-100000.lwb", good = false),
            e("Leafwhirl-backup-2026-12-04-100000.lwb", size = 0L),
            e("Leafwhirl-backup-2026-12-03-100000.lwb"),
            e("Leafwhirl-backup-2026-12-02-100000.lwb")
        )
        assertEquals("Leafwhirl-backup-2026-12-03-100000.lwb", BackupNaming.latest(files, utc)?.name)
        assertNull(BackupNaming.latest(listOf(e("Leafwhirl-backup-2026-12-05-100000.lwb", good = false)), utc))
        assertNull(BackupNaming.latest(emptyList(), utc))
    }

    // ---- Cleanup never deletes the newest or the only good backup ----

    @Test
    fun keepNewestNeverDeletesTheNewestOrTheOnlyGoodOne() {
        val files = (1..5).map { d -> e("Leafwhirl-backup-2026-12-0$d-100000.lwb") }
        assertEquals(
            listOf("Leafwhirl-backup-2026-12-02-100000.lwb", "Leafwhirl-backup-2026-12-01-100000.lwb"),
            BackupNaming.keepNewestPlan(files, keep = 3, zone = utc).map { it.name }
        )
        // Keep 0 still keeps the newest.
        assertFalse(BackupNaming.keepNewestPlan(files, keep = 0, zone = utc).any { it.name.contains("12-05") })
        // A single backup is never deleted.
        assertTrue(BackupNaming.keepNewestPlan(listOf(files[0]), keep = 1, zone = utc).isEmpty())
        // The kept ones are all damaged: the newest good one beyond them stays too.
        val damagedNewest = listOf(
            e("Leafwhirl-backup-2026-12-09-100000.lwb", good = false),
            e("Leafwhirl-backup-2026-12-08-100000.lwb"),
            e("Leafwhirl-backup-2026-12-07-100000.lwb")
        )
        assertEquals(
            listOf("Leafwhirl-backup-2026-12-07-100000.lwb"),
            BackupNaming.keepNewestPlan(damagedNewest, keep = 1, zone = utc).map { it.name }
        )
        // Nothing is deleted after a failed verification.
        assertTrue(BackupNaming.keepNewestPlan(files, keep = 1, verified = false, zone = utc).isEmpty())
    }

    @Test
    fun manualCleanupKeepsNewestAndOnlyGood() {
        val files = listOf(
            e("Leafwhirl-backup-2026-12-03-100000.lwb"),
            e("Leafwhirl-backup-2026-12-02-100000.lwb", good = false),
            e("Leafwhirl-backup-2026-12-01-100000.lwb", good = false)
        )
        val all = files.map { it.key }.toSet()
        assertEquals(
            listOf("Leafwhirl-backup-2026-12-02-100000.lwb", "Leafwhirl-backup-2026-12-01-100000.lwb"),
            BackupNaming.manualPlan(files, all, utc).map { it.name }
        )
        // The only good file is older than a damaged newest one: it is kept even when ticked.
        val onlyGoodOld = listOf(
            e("Leafwhirl-backup-2026-12-03-100000.lwb", good = false),
            e("Leafwhirl-backup-2026-12-02-100000.lwb")
        )
        assertTrue(BackupNaming.manualPlan(onlyGoodOld, onlyGoodOld.map { it.key }.toSet(), utc).isEmpty())
    }

    // ---- Replace deletes only own files ----

    @Test
    fun replaceDeletesOnlyOwnOlderFilesAfterAVerifiedSave() {
        val newName = "Leafwhirl-backup-2026-12-21-162005.lwb"
        val files = listOf(
            e(newName),
            e("Leafwhirl-backup-2026-12-20-100000.lwb"),
            e("Leafwhirl-backup-2026-12-19-100000.leafwhirl.json"),
            e("Leafwhirl-backup-2026-12-18-100000 (1).lwb"),
            e("Leafwhirl-ReadingProfile-Backup.json"),
            e("my-notes.txt"),
            e("Other-app-backup-2026-12-17-100000.lwb")
        )
        assertEquals(
            listOf("Leafwhirl-backup-2026-12-20-100000.lwb", "Leafwhirl-backup-2026-12-19-100000.leafwhirl.json"),
            BackupNaming.replacePlan(files, newName, verified = true, zone = utc).map { it.name }
        )
        assertTrue(BackupNaming.replacePlan(files, newName, verified = false, zone = utc).isEmpty())
        // The new file isn't there (it was removed after a failed check): nothing goes.
        assertTrue(BackupNaming.replacePlan(files.drop(1), newName, verified = true, zone = utc).isEmpty())
        // A file newer than the new one (the clock moved back) is the newest and stays.
        val clock = files + e("Leafwhirl-backup-2027-01-01-000000.lwb")
        assertFalse(BackupNaming.replacePlan(clock, newName, verified = true, zone = utc).any { it.name.startsWith("Leafwhirl-backup-2027") })
    }

    // ---- Words ----

    @Test
    fun datesInWords() {
        val now = LocalDateTime.of(2026, 12, 21, 18, 0)
        assertEquals("Today, 4:20 pm", BackupNaming.whenInWords(LocalDateTime.of(2026, 12, 21, 16, 20), now))
        assertEquals("Yesterday, 9:05 am", BackupNaming.whenInWords(LocalDateTime.of(2026, 12, 20, 9, 5), now))
        assertEquals("1 Dec, 12:00 am", BackupNaming.whenInWords(LocalDateTime.of(2026, 12, 1, 0, 0), now))
        assertEquals("21 Dec 2025, 12:30 pm", BackupNaming.whenInWords(LocalDateTime.of(2025, 12, 21, 12, 30), now))
        assertEquals("Today, 16:20", BackupNaming.whenInWords(LocalDateTime.of(2026, 12, 21, 16, 20), now, use24h = true))
        assertEquals("86 books · 41 rated · saved 21 Dec, 4:20 pm", BackupNaming.contentsLine(86, 41, "21 Dec, 4:20 pm"))
        assertEquals("1,248 books · 1 rated", BackupNaming.contentsLine(1248, 1, null))
        assertEquals("840 KB", BackupNaming.sizeLabel(840L * 1024L))
        assertEquals("1.5 MB", BackupNaming.sizeLabel(1536L * 1024L))
    }

    // ---- Old-format restore detection ----

    @Test
    fun formatSniffingAndHeaders() {
        assertEquals(BackupNaming.Format.ENCRYPTED, BackupNaming.sniff("LEAFWHIRL1\u0001rest".toByteArray()))
        assertEquals(BackupNaming.Format.JSON, BackupNaming.sniff("\uFEFF \n {\"version\": 14}".toByteArray()))
        assertEquals(BackupNaming.Format.UNKNOWN, BackupNaming.sniff("PK\u0003\u0004zip".toByteArray()))
        assertEquals(BackupNaming.Format.UNKNOWN, BackupNaming.sniff(ByteArray(0)))

        val newHead = "{\n  \"version\": 14,\n  \"backupHeader\": {\n    \"app\": \"Leafwhirl\",\n    \"format\": 1,\n" +
            "    \"books\": 86,\n    \"rated\": 41,\n    \"savedAt\": 1766334000000\n  },\n  \"phase\": \"MAIN_STUDIO\","
        assertEquals(BackupNaming.Summary(86, 41, 1766334000000L), BackupNaming.headerSummary(newHead))
        assertFalse(BackupNaming.looksLikeOldBackupHead(newHead))

        // A 3.6.3 (or PageSwipe) backup: no header, recognised from its first fields.
        val oldHead = "{\n  \"version\": 14,\n  \"phase\": \"MAIN_STUDIO\",\n  \"visualTheme\": \"MIDNIGHT\","
        assertNull(BackupNaming.headerSummary(oldHead))
        assertTrue(BackupNaming.looksLikeOldBackupHead(oldHead))
        assertTrue(BackupNaming.looksLikeOldBackupHead("{\"version\":12,\"visualTheme\":\"AMOLED\",\"books\":[]}"))
        assertFalse(BackupNaming.looksLikeOldBackupHead("{\"name\": \"a recipe\"}"))
        assertFalse(BackupNaming.looksLikeOldBackupHead("not json"))

        assertFalse(BackupNaming.jsonLooksCutShort("  \"books\": []\n}\n".toByteArray()))
        assertTrue(BackupNaming.jsonLooksCutShort("  \"books\": [ {\"id\": \"a".toByteArray()))
    }

    @Test
    fun logLinesNeverHoldPaths() {
        val line = BackupNaming.sanitizeForLog("/storage/emulated/0/Download/My secret.lwb: open failed: EACCES")
        assertFalse(line.contains("Download"))
        assertFalse(line.contains("secret"))
        assertTrue(line.contains("EACCES"))
        assertFalse(BackupNaming.sanitizeForLog("content://com.x/doc/42 refused").contains("com.x"))
    }
}
