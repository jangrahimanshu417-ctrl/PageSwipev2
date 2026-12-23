package com.pageswipe.app

/**
 * v3.6.6 Pip's room step: the plain themes (Clean & Modern, Midnight Lounge and the long-retired AMOLED Night Sky)
 * are gone, so Pip asks for a painted room once: on a fresh install (before his tour question), and for a reader whose
 * saved theme (or a restored backup's) is a plain one. Pure rules only (no Android), so they are unit tested.
 */
object RoomChoice {
    /** Where the picker starts; also the default theme everywhere. */
    val START_ROOM: AppVisualTheme = AppVisualTheme.VINTAGE_STUDY

    /** A plain (non-painted) theme: never rendered any more, and the reader on it is asked for a room. */
    fun isPlain(theme: AppVisualTheme): Boolean =
        theme == AppVisualTheme.CLEAN_MODERN ||
            theme == AppVisualTheme.MIDNIGHT ||
            theme == AppVisualTheme.AMOLED_STARS

    /**
     * Whether Pip must ask for a room. [savedTheme]: the theme exactly as saved (before mapping), null when nothing
     * has been saved yet (a fresh install). [roomChosen]: this install's flag, null before it was ever decided, false
     * while a pick is pending, true once a room is chosen. [welcomeAsked]: Pip's tour question was already answered.
     */
    fun needsPick(savedTheme: AppVisualTheme?, roomChosen: Boolean?, welcomeAsked: Boolean): Boolean = when {
        roomChosen != null -> !roomChosen
        // Nothing saved: a fresh install asks; someone who already met Pip (a lost save) is left alone.
        savedTheme == null -> !welcomeAsked
        // An upgrade: only a reader on a plain theme is asked; a painted room counts as chosen.
        else -> isPlain(savedTheme)
    }

    /** Pip's opening line: the room the reader was on has closed (returning readers), else the first-run line. */
    fun openingLine(from: AppVisualTheme?): String = when (from) {
        AppVisualTheme.MIDNIGHT, AppVisualTheme.AMOLED_STARS ->
            "${AppVisualTheme.MIDNIGHT.label} has closed its doors. Which room would you like now?"
        AppVisualTheme.CLEAN_MODERN ->
            "${AppVisualTheme.CLEAN_MODERN.label} has closed its doors. Which room would you like now?"
        null -> "First things first \u2014 which reading room feels like home?"
        else -> "Your old room has closed its doors. Which room would you like now?"
    }
}
