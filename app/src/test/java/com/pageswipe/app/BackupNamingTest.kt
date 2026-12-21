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
        // v3.6.5: the older-format .leafwhirl.json backup is never removed by Replace.
        assertEquals(
            listOf("Leafwhirl-backup-2026-12-20-100000.lwb"),
            BackupNaming.replacePlan(files, newName, verified = true, zone = utc).map { it.name }
        )
        assertTrue(BackupNaming.replacePlan(files, newName, verified = false, zone = utc).isEmpty())
        // The new file isn't there (it was removed after a failed check): nothing goes.
        assertTrue(BackupNaming.replacePlan(files.drop(1), newName, verified = true, zone = utc).isEmpty())
        // A file newer than the new one (the clock moved back) is the newest and stays.
        val clock = files + e("Leafwhirl-backup-2027-01-01-000000.lwb")
        assertFalse(BackupNaming.replacePlan(clock, newName, verified = true, zone = utc).any { it.name.startsWith("Leafwhirl-backup-2027") })
    }

    @Test
    fun olderFormatBackupsAreRemovedOnlyWhenTicked() {
        assertTrue(BackupNaming.isAutoRemovableName("Leafwhirl-backup-2026-12-21-162005.lwb"))
        assertFalse(BackupNaming.isAutoRemovableName("Leafwhirl-backup-2026-12-20-141502.leafwhirl.json"))
        assertFalse(BackupNaming.isAutoRemovableName("Leafwhirl-backup-2026-12-21-162005 (1).lwb"))
        assertFalse(BackupNaming.isAutoRemovableName("Leafwhirl-backup-2026-13-45-999999.lwb"))
        assertFalse(BackupNaming.isAutoRemovableName("my books.lwb"))
        assertFalse(BackupNaming.isAutoRemovableName(null))
        val files = listOf(
            e("Leafwhirl-backup-2026-12-21-100000.lwb"),
            e("Leafwhirl-backup-2026-12-20-100000.lwb"),
            e("Leafwhirl-backup-2026-12-19-100000.lwb"),
            e("Leafwhirl-backup-2026-12-14-201530.leafwhirl.json"),
            e("Leafwhirl-backup-2026-12-01-100000.leafwhirl.json"),
            e("Leafwhirl-Backup-2026-11-02.json")
        )
        val autoDrop = listOf("Leafwhirl-backup-2026-12-20-100000.lwb", "Leafwhirl-backup-2026-12-19-100000.lwb")
        assertEquals(autoDrop, BackupNaming.keepNewestPlan(files, keep = 1, zone = utc).map { it.name })
        assertEquals(
            autoDrop,
            BackupNaming.replacePlan(files, "Leafwhirl-backup-2026-12-21-100000.lwb", verified = true, zone = utc).map { it.name }
        )
        // Only older-format files left: automatic cleanup removes nothing.
        assertTrue(BackupNaming.keepNewestPlan(files.drop(3), keep = 1, zone = utc).isEmpty())
        // The reader can still tick them in "Clean up old backups".
        val ticked = setOf("Leafwhirl-backup-2026-12-14-201530.leafwhirl.json", "Leafwhirl-backup-2026-12-01-100000.leafwhirl.json")
        assertEquals(ticked.toList(), BackupNaming.manualPlan(files, ticked, utc).map { it.name })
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

    // ---- v3.6.5: old backups are recognised by what is inside, never by the name ----

    /** The first lines of a real pre-3.6.4 backup (base363 serializeToJson, Android org.json toString(2)). */
    private val oldBackupHead = """
{
  "version": 14,
  "phase": "MAIN_STUDIO",
  "visualTheme": "LAMPLIT_LIBRARY",
  "selectedStyles": [
    "FICTION_MAGIC",
    "EMOTIONAL_HISTORICAL"
  ],
  "baselineDna": {
    "openness": 62,
    "needForCognition": 55,
    "narrativeTransportation": 71,
    "socialCognition": 58,
    "pacingMomentum": 49,
    "sampleSize": 12
  },
  "liveReadingDna": {
    "archetype": "The Lantern Keeper",
    "ratedBooksCount": 86
  },
  "books": [
    {
      "id": "b0001",
      "title": "Book one",
      "author": "Author one",
      "vibe": "HOOKED",
""".trimStart()

    private fun utf16le(text: String): ByteArray =
        byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)

    @Test
    fun oldPrettyBackupHeadIsRecognisedByContent() {
        val plain = oldBackupHead.toByteArray()
        assertEquals(BackupNaming.Format.JSON, BackupNaming.sniff(plain))
        assertNull(BackupNaming.headerSummary(oldBackupHead))
        assertTrue(BackupNaming.looksLikeOldBackupHead(oldBackupHead))
        assertTrue(BackupNaming.looksLikeBackupHead(plain))
        // A UTF-8 BOM, Windows line ends, UTF-16 (some editors), compact JSON.
        assertTrue(BackupNaming.looksLikeBackupHead(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + plain))
        assertTrue(BackupNaming.looksLikeBackupHead(oldBackupHead.replace("\n", "\r\n").toByteArray()))
        assertEquals(BackupNaming.Format.JSON, BackupNaming.sniff(utf16le(oldBackupHead)))
        assertTrue(BackupNaming.looksLikeBackupHead(utf16le(oldBackupHead)))
        assertTrue(BackupNaming.looksLikeBackupHead("{\"version\":14,\"phase\":\"MAIN_STUDIO\",\"books\":[".toByteArray()))
        // Keys sorted by another tool ("version" far below the books) and a stray line above the JSON.
        val sorted = "{\n  \"baselineDna\": {\"openness\": 62},\n  \"books\": [\n    {\"author\": \"A\", \"id\": \"b1\", " +
            "\"title\": \"T\", \"vibe\": \"HOOKED\"},"
        assertTrue(BackupNaming.looksLikeBackupHead(sorted.toByteArray()))
        val strayLine = "My Leafwhirl backup from the old phone\n$oldBackupHead"
        assertEquals(BackupNaming.Format.UNKNOWN, BackupNaming.sniff(strayLine.toByteArray()))
        assertTrue(BackupNaming.looksLikeBackupHead(strayLine.toByteArray()))
        // The v3.6.4 header and the protected magic count too.
        assertTrue(BackupNaming.looksLikeBackupHead("{\n  \"version\": 14,\n  \"backupHeader\": {\"books\": 3},".toByteArray()))
        assertTrue(BackupNaming.looksLikeBackupHead("LEAFWHIRL1\u0001rest".toByteArray()))
    }

    @Test
    fun otherFilesDoNotLookLikeBackups() {
        assertFalse(BackupNaming.looksLikeBackupHead("{\"name\": \"a recipe\", \"steps\": []}".toByteArray()))
        assertFalse(BackupNaming.looksLikeBackupHead("{\"version\": 3, \"settings\": {}}".toByteArray()))
        assertFalse(BackupNaming.looksLikeBackupHead(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertFalse(BackupNaming.looksLikeBackupHead("hello world".toByteArray()))
        assertFalse(BackupNaming.looksLikeBackupHead(ByteArray(0)))
        // JSON that starts after the first KB is not a backup's start.
        assertFalse(BackupNaming.looksLikeBackupHead(("x".repeat(1100) + oldBackupHead).toByteArray()))
    }

    @Test
    fun recognitionDoesNotDependOnTheName() {
        // Every name a backup may have ended up with is opened and judged by content.
        listOf(
            "Leafwhirl-backup-2026-12-14-201530.leafwhirl.json",
            "Leafwhirl-Backup-2026-11-02.json",
            "Leafwhirl-ReadingProfile-Backup (1).json",
            "PageSwipe-ReadingProfile-Backup.json",
            "Leafwhirl-ReadingProfile-Backup.json.txt",
            "Leafwhirl-ReadingProfile-Backup",
            "my books.json",
            "Backup 21.12.2026",
            "old.bak",
            "anything.LWB"
        ).forEach { assertTrue(it, BackupNaming.isSniffableName(it)) }
        listOf(".hidden.json", ".Leafwhirl-backup-2026-12-21-162005.lwb.part", "photo.jpg", "notes.pdf", "", null)
            .forEach { assertFalse(it.toString(), BackupNaming.isSniffableName(it)) }
        assertEquals("json", BackupNaming.extensionOf("Leafwhirl-ReadingProfile-Backup (1).JSON"))
        assertEquals("txt", BackupNaming.extensionOf("Leafwhirl-ReadingProfile-Backup.json.txt"))
        assertNull(BackupNaming.extensionOf("Leafwhirl-ReadingProfile-Backup"))
        assertNull(BackupNaming.extensionOf("Backup 21.12.2026"))
        // "Show every .json file" lists .json and .txt whatever they hold.
        assertTrue(BackupNaming.isJsonOrTextName("my books.json"))
        assertTrue(BackupNaming.isJsonOrTextName("notes.TXT"))
        assertFalse(BackupNaming.isJsonOrTextName("x.lwb"))
        assertFalse(BackupNaming.isJsonOrTextName(".x.json"))
    }

    @Test
    fun backupTextIsDecodedAndFoundInsideStrayText() {
        assertEquals("{\"books\":[]}", BackupNaming.decodeText(utf16le("{\"books\":[]}")))
        assertEquals("{\"a\":1}", BackupNaming.decodeText(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "{\"a\":1}".toByteArray()))
        assertEquals("{\"books\":[]}", BackupNaming.extractJsonObject("note above\n{\"books\":[]}\n-- \nSent from my phone"))
        assertNull(BackupNaming.extractJsonObject("no json here"))
        // UTF-16 ends "}\u0000" and some tools pad with NULs: not cut short.
        assertFalse(BackupNaming.jsonLooksCutShort("]\n}".toByteArray(Charsets.UTF_16LE)))
        assertFalse(BackupNaming.jsonLooksCutShort(byteArrayOf('}'.code.toByte(), 0, 0, 0)))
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
