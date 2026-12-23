package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v3.6.6 Pip's room step: who is asked for a room. Pure logic only. */
class RoomChoiceTest {

    @Test
    fun onlyTheThreePlainThemesArePlain() {
        val plain = AppVisualTheme.entries.filter { RoomChoice.isPlain(it) }.toSet()
        assertEquals(setOf(AppVisualTheme.CLEAN_MODERN, AppVisualTheme.MIDNIGHT, AppVisualTheme.AMOLED_STARS), plain)
        assertFalse(RoomChoice.isPlain(RoomChoice.START_ROOM))
    }

    @Test
    fun freshInstallIsAsked() {
        assertTrue(RoomChoice.needsPick(savedTheme = null, roomChosen = null, welcomeAsked = false))
    }

    @Test
    fun lostSaveAfterMeetingPipIsNotAsked() {
        assertFalse(RoomChoice.needsPick(savedTheme = null, roomChosen = null, welcomeAsked = true))
    }

    @Test
    fun upgradeOnPlainThemeIsAsked() {
        for (theme in listOf(AppVisualTheme.MIDNIGHT, AppVisualTheme.CLEAN_MODERN, AppVisualTheme.AMOLED_STARS)) {
            assertTrue(RoomChoice.needsPick(theme, roomChosen = null, welcomeAsked = true))
            assertTrue(RoomChoice.needsPick(theme, roomChosen = null, welcomeAsked = false))
        }
    }

    @Test
    fun upgradeOnPaintedRoomIsNotAsked() {
        assertFalse(RoomChoice.needsPick(AppVisualTheme.BOTANICAL, roomChosen = null, welcomeAsked = true))
        // From before Pip existed (his question not yet answered): still not asked for a room.
        assertFalse(RoomChoice.needsPick(AppVisualTheme.NIGHT_TRAIN, roomChosen = null, welcomeAsked = false))
        // A retired painted room (shown as the Enchanted Archive) is not plain.
        assertFalse(RoomChoice.needsPick(AppVisualTheme.CASTLE_LIBRARY, roomChosen = null, welcomeAsked = true))
    }

    @Test
    fun theStoredFlagWins() {
        // Chosen: never again, even if the saved value is still plain.
        assertFalse(RoomChoice.needsPick(AppVisualTheme.MIDNIGHT, roomChosen = true, welcomeAsked = true))
        // Pending: asked again after a restart, even though a previewed room was saved meanwhile.
        assertTrue(RoomChoice.needsPick(AppVisualTheme.BOTANICAL, roomChosen = false, welcomeAsked = true))
        assertTrue(RoomChoice.needsPick(null, roomChosen = false, welcomeAsked = true))
    }

    @Test
    fun openingLineNamesTheClosedRoom() {
        assertTrue(RoomChoice.openingLine(AppVisualTheme.MIDNIGHT).startsWith("Midnight Lounge has closed"))
        assertTrue(RoomChoice.openingLine(AppVisualTheme.AMOLED_STARS).startsWith("Midnight Lounge has closed"))
        assertTrue(RoomChoice.openingLine(AppVisualTheme.CLEAN_MODERN).startsWith("Clean & Modern has closed"))
        assertTrue(RoomChoice.openingLine(null).startsWith("First things first"))
        assertTrue(RoomChoice.openingLine(AppVisualTheme.BOTANICAL).contains("closed its doors"))
    }
}
