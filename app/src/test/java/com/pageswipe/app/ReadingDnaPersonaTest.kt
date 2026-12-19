package com.pageswipe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v3.1 Reading DNA: simulated readers. Each persona rates / saves / skips books from a fixed synthetic catalogue
 * (with subject tags and placeholder traits, like books found online) and must see the books that fit them
 * outrank the ones that don't. Popularity may only break ties: a weak match with a poor reader rating must still
 * beat a strong non-match with millions of 5-star ratings. Pure logic (no Android Context), fixed clock.
 */
class ReadingDnaPersonaTest {

    private companion object {
        const val NOW = 1_800_000_000_000L
        const val DAY = 86_400_000L
    }

    private class Ev(val id: String, val change: (BookVolume) -> BookVolume)

    private fun rated(id: String, vibe: ShelfVibe, days: Int = 10, fav: Boolean = false, dnf: Int? = null): Ev =
        Ev(id) { it.copy(vibe = vibe, ratedAt = NOW - days * DAY, isAllTimeFavourite = fav, dnfPercent = dnf) }

    private fun skipped(id: String, depth: Int, n: Int = 1, days: Int = 5): Ev =
        Ev(id) { it.copy(skipCount = n, isDismissed = true, dismissedAt = NOW - days * DAY, skipDepth = depth) }

    private fun bk(
        id: String,
        title: String,
        author: String,
        style: BookThemeStyle,
        pacing: String,
        pages: Int,
        premise: String,
        subjects: List<String>
    ): BookVolume = BookVolume(
        id = id,
        title = title,
        author = author,
        style = style,
        pacing = pacing,
        pages = pages,
        synopsis = "Premise (Spoiler-Free): $premise Pacing & Vibe: $pacing.",
        subjects = subjects
    )

    private fun catalogue(): List<BookVolume> = listOf(
        bk("fantasy_0", "The Ember Crown", "Ada Ashdown", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 240, "An orphaned apprentice discovers forbidden magic. A wizard guild hides an ancient prophecy.", listOf("Fantasy fiction", "Magic", "Wizards", "Quests (Expeditions)")),
        bk("fantasy_1", "The Silver Spire", "Ben Belmora", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 270, "Dragons wake beneath the mountain kingdom. The exiled princess must master sorcery.", listOf("Magic", "Dragons", "Epic fantasy", "Sorcery")),
        bk("fantasy_2", "The Hollow Grimoire", "Cleo Corvane", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 300, "A wizard guild hides an ancient prophecy. A quest across enchanted forests and ruined castles.", listOf("Dragons", "Wizards", "Quests (Expeditions)", "Kingdoms")),
        bk("fantasy_3", "The Crimson Throne", "Dev Dunmere", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 330, "The exiled princess must master sorcery. An orphaned apprentice discovers forbidden magic.", listOf("Wizards", "Epic fantasy", "Sorcery", "Fantasy fiction")),
        bk("fantasy_4", "The Whispering Dragonfire", "Esme Elstrom", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 360, "A quest across enchanted forests and ruined castles. Dragons wake beneath the mountain kingdom.", listOf("Epic fantasy", "Quests (Expeditions)", "Kingdoms", "Magic")),
        bk("fantasy_5", "The Gilded Citadel", "Finn Fallow", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 390, "An orphaned apprentice discovers forbidden magic. A wizard guild hides an ancient prophecy.", listOf("Quests (Expeditions)", "Sorcery", "Fantasy fiction", "Dragons")),
        bk("fantasy_6", "The Ashen Sigil", "Gus Garrick", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 420, "Dragons wake beneath the mountain kingdom. The exiled princess must master sorcery.", listOf("Sorcery", "Kingdoms", "Magic", "Wizards")),
        bk("fantasy_7", "The Moonlit Wyrm", "Hana Halloran", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 450, "A wizard guild hides an ancient prophecy. A quest across enchanted forests and ruined castles.", listOf("Kingdoms", "Fantasy fiction", "Dragons", "Epic fantasy")),
        bk("fantasy_8", "The Thorned Scepter", "Ines Ivers", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 240, "The exiled princess must master sorcery. An orphaned apprentice discovers forbidden magic.", listOf("Fantasy fiction", "Magic", "Wizards", "Quests (Expeditions)")),
        bk("fantasy_9", "The Sunken Rune", "Jude Jessamy", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 270, "A quest across enchanted forests and ruined castles. Dragons wake beneath the mountain kingdom.", listOf("Magic", "Dragons", "Epic fantasy", "Sorcery")),
        bk("fantasy_10", "The Starborn Keep", "Kai Kestrel", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 300, "An orphaned apprentice discovers forbidden magic. A wizard guild hides an ancient prophecy.", listOf("Dragons", "Wizards", "Quests (Expeditions)", "Kingdoms")),
        bk("fantasy_11", "The Iron Familiar", "Lena Lorne", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 330, "Dragons wake beneath the mountain kingdom. The exiled princess must master sorcery.", listOf("Wizards", "Epic fantasy", "Sorcery", "Fantasy fiction")),
        bk("fantasy_12", "The Veiled Chalice", "Milo Marrow", BookThemeStyle.FICTION_MAGIC, "Slow-burn, immersive", 360, "A wizard guild hides an ancient prophecy. A quest across enchanted forests and ruined castles.", listOf("Epic fantasy", "Quests (Expeditions)", "Kingdoms", "Magic")),
        bk("fantasy_13", "The Winter Oath", "Nora Nightingale", BookThemeStyle.FICTION_MAGIC, "Steady, engaging", 390, "The exiled princess must master sorcery. An orphaned apprentice discovers forbidden magic.", listOf("Quests (Expeditions)", "Sorcery", "Fantasy fiction", "Dragons")),
        bk("thriller_0", "The Dead Witness", "Ada Abbott", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 240, "A detective hunts a cunning serial killer. The police chase a ruthless killer through the city.", listOf("Thrillers", "Suspense", "Detective and mystery stories", "Serial murderers")),
        bk("thriller_1", "The Silent Alibi", "Ben Burke", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 270, "A missing witness holds the final clue. Every suspect hides a deadly secret.", listOf("Suspense", "Murder", "Psychological thriller", "Police procedural")),
        bk("thriller_2", "The Cold Verdict", "Cleo Cross", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 300, "The police chase a ruthless killer through the city. A frantic countdown to stop another murder.", listOf("Murder", "Detective and mystery stories", "Serial murderers", "Missing persons")),
        bk("thriller_3", "The Final Motive", "Dev Drummond", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 330, "Every suspect hides a deadly secret. A detective hunts a cunning serial killer.", listOf("Detective and mystery stories", "Psychological thriller", "Police procedural", "Thrillers")),
        bk("thriller_4", "The Broken Ransom", "Esme Easton", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 360, "A frantic countdown to stop another murder. A missing witness holds the final clue.", listOf("Psychological thriller", "Serial murderers", "Missing persons", "Suspense")),
        bk("thriller_5", "The Blind Suspect", "Finn Flint", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 390, "A detective hunts a cunning serial killer. The police chase a ruthless killer through the city.", listOf("Serial murderers", "Police procedural", "Thrillers", "Murder")),
        bk("thriller_6", "The Burning Evidence", "Gus Graves", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 420, "A missing witness holds the final clue. Every suspect hides a deadly secret.", listOf("Police procedural", "Missing persons", "Suspense", "Detective and mystery stories")),
        bk("thriller_7", "The Hidden Confession", "Hana Hunter", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 450, "The police chase a ruthless killer through the city. A frantic countdown to stop another murder.", listOf("Missing persons", "Thrillers", "Murder", "Psychological thriller")),
        bk("thriller_8", "The Last Trace", "Ines Irving", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 240, "Every suspect hides a deadly secret. A detective hunts a cunning serial killer.", listOf("Thrillers", "Suspense", "Detective and mystery stories", "Serial murderers")),
        bk("thriller_9", "The Bitter Fugitive", "Jude Judd", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 270, "A frantic countdown to stop another murder. A missing witness holds the final clue.", listOf("Suspense", "Murder", "Psychological thriller", "Police procedural")),
        bk("thriller_10", "The Quiet Informant", "Kai Kane", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 300, "A detective hunts a cunning serial killer. The police chase a ruthless killer through the city.", listOf("Murder", "Detective and mystery stories", "Serial murderers", "Missing persons")),
        bk("thriller_11", "The Sharp Hostage", "Lena Locke", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 330, "A missing witness holds the final clue. Every suspect hides a deadly secret.", listOf("Detective and mystery stories", "Psychological thriller", "Police procedural", "Thrillers")),
        bk("thriller_12", "The Lost Pursuit", "Milo Mercer", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 360, "The police chase a ruthless killer through the city. A frantic countdown to stop another murder.", listOf("Psychological thriller", "Serial murderers", "Missing persons", "Suspense")),
        bk("thriller_13", "The Black Ledger", "Nora North", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 390, "Every suspect hides a deadly secret. A detective hunts a cunning serial killer.", listOf("Serial murderers", "Police procedural", "Thrillers", "Murder")),
        bk("romance_0", "The Scandalous Season", "Ada Aldridge", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 240, "A governess falls for a brooding duke. Two families feud across a glittering season.", listOf("Historical fiction", "Love stories", "Romance", "Family saga")),
        bk("romance_1", "The Tender Promise", "Ben Beaumont", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 270, "Ballrooms and scandal test a forbidden romance. A widow rebuilds her estate and her heart.", listOf("Love stories", "Regency", "Historical romance", "Courtship")),
        bk("romance_2", "The Golden Courtship", "Cleo Carrington", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 300, "Two families feud across a glittering season. Letters across the war keep a promise alive.", listOf("Regency", "Romance", "Family saga", "Aristocracy")),
        bk("romance_3", "The Secret Garden", "Dev Darcy", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 330, "A widow rebuilds her estate and her heart. A governess falls for a brooding duke.", listOf("Romance", "Historical romance", "Courtship", "Historical fiction")),
        bk("romance_4", "The Forbidden Ballroom", "Esme Ellery", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 360, "Letters across the war keep a promise alive. Ballrooms and scandal test a forbidden romance.", listOf("Historical romance", "Family saga", "Aristocracy", "Love stories")),
        bk("romance_5", "The Gentle Duchess", "Finn Fairfax", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 390, "A governess falls for a brooding duke. Two families feud across a glittering season.", listOf("Family saga", "Courtship", "Historical fiction", "Regency")),
        bk("romance_6", "The Rose Heiress", "Gus Grantham", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 420, "Ballrooms and scandal test a forbidden romance. A widow rebuilds her estate and her heart.", listOf("Courtship", "Aristocracy", "Love stories", "Romance")),
        bk("romance_7", "The Velvet Waltz", "Hana Hartley", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 450, "Two families feud across a glittering season. Letters across the war keep a promise alive.", listOf("Aristocracy", "Historical fiction", "Regency", "Historical romance")),
        bk("romance_8", "The Summer Letters", "Ines Ingram", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 240, "A widow rebuilds her estate and her heart. A governess falls for a brooding duke.", listOf("Historical fiction", "Love stories", "Romance", "Family saga")),
        bk("romance_9", "The Lady Estate", "Jude Jennings", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 270, "Letters across the war keep a promise alive. Ballrooms and scandal test a forbidden romance.", listOf("Love stories", "Regency", "Historical romance", "Courtship")),
        bk("romance_10", "The Sweet Bride", "Kai Kingsley", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 300, "A governess falls for a brooding duke. Two families feud across a glittering season.", listOf("Regency", "Romance", "Family saga", "Aristocracy")),
        bk("romance_11", "The Brave Locket", "Lena Langley", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 330, "Ballrooms and scandal test a forbidden romance. A widow rebuilds her estate and her heart.", listOf("Romance", "Historical romance", "Courtship", "Historical fiction")),
        bk("romance_12", "The Wild Sonnet", "Milo Montague", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 360, "Two families feud across a glittering season. Letters across the war keep a promise alive.", listOf("Historical romance", "Family saga", "Aristocracy", "Love stories")),
        bk("romance_13", "The Distant Meadow", "Nora Nash", BookThemeStyle.EMOTIONAL_HISTORICAL, "Steady, engaging", 390, "A widow rebuilds her estate and her heart. A governess falls for a brooding duke.", listOf("Family saga", "Courtship", "Historical fiction", "Regency")),
        bk("scifi_0", "The Quantum Drift", "Ada Asimova", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 240, "A starship engineer decodes an alien signal. An android questions the station's orders.", listOf("Science fiction", "Space opera", "Time travel", "Space colonies")),
        bk("scifi_1", "The Orbital Protocol", "Ben Banks", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 270, "The colony fleet drifts between dying galaxies. A pilot jumps through a collapsing wormhole.", listOf("Space opera", "Artificial intelligence", "Extraterrestrial beings", "Robots")),
        bk("scifi_2", "The Neon Nebula", "Cleo Cixin", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 300, "An android questions the station's orders. Rebels hack the orbital network.", listOf("Artificial intelligence", "Time travel", "Space colonies", "Dystopias")),
        bk("scifi_3", "The Void Signal", "Dev Delany", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 330, "A pilot jumps through a collapsing wormhole. A starship engineer decodes an alien signal.", listOf("Time travel", "Extraterrestrial beings", "Robots", "Science fiction")),
        bk("scifi_4", "The Solar Horizon", "Esme Egan", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 360, "Rebels hack the orbital network. The colony fleet drifts between dying galaxies.", listOf("Extraterrestrial beings", "Space colonies", "Dystopias", "Space opera")),
        bk("scifi_5", "The Binary Colony", "Finn Forde", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 390, "A starship engineer decodes an alien signal. An android questions the station's orders.", listOf("Space colonies", "Robots", "Science fiction", "Artificial intelligence")),
        bk("scifi_6", "The Stellar Singularity", "Gus Gibsen", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 420, "The colony fleet drifts between dying galaxies. A pilot jumps through a collapsing wormhole.", listOf("Robots", "Dystopias", "Space opera", "Time travel")),
        bk("scifi_7", "The Ion Vector", "Hana Herbertson", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 450, "An android questions the station's orders. Rebels hack the orbital network.", listOf("Dystopias", "Science fiction", "Artificial intelligence", "Extraterrestrial beings")),
        bk("scifi_8", "The Nova Station", "Ines Ishida", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 240, "A pilot jumps through a collapsing wormhole. A starship engineer decodes an alien signal.", listOf("Science fiction", "Space opera", "Time travel", "Space colonies")),
        bk("scifi_9", "The Cryo Array", "Jude Jemison", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 270, "Rebels hack the orbital network. The colony fleet drifts between dying galaxies.", listOf("Space opera", "Artificial intelligence", "Extraterrestrial beings", "Robots")),
        bk("scifi_10", "The Hyper Frontier", "Kai Kovac", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 300, "A starship engineer decodes an alien signal. An android questions the station's orders.", listOf("Artificial intelligence", "Time travel", "Space colonies", "Dystopias")),
        bk("scifi_11", "The Lunar Engine", "Lena Leckie", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 330, "The colony fleet drifts between dying galaxies. A pilot jumps through a collapsing wormhole.", listOf("Time travel", "Extraterrestrial beings", "Robots", "Science fiction")),
        bk("scifi_12", "The Photon Relay", "Milo Martine", BookThemeStyle.SCIFI_BIG_IDEAS, "Steady, engaging", 360, "An android questions the station's orders. Rebels hack the orbital network.", listOf("Extraterrestrial beings", "Space colonies", "Dystopias", "Space opera")),
        bk("scifi_13", "The Rogue Exodus", "Nora Novik", BookThemeStyle.SCIFI_BIG_IDEAS, "Breakneck page-turner", 390, "A pilot jumps through a collapsing wormhole. A starship engineer decodes an alien signal.", listOf("Space colonies", "Robots", "Science fiction", "Artificial intelligence")),
        bk("literary_0", "The Quiet Harbour", "Ada Atwood", BookThemeStyle.FICTION, "Slow-burn, immersive", 240, "A grieving daughter returns to her quiet hometown. Two estranged sisters share one last summer.", listOf("Literary fiction", "Family life", "Coming of age", "Small town")),
        bk("literary_1", "The Small Kitchen", "Ben Barnes", BookThemeStyle.FICTION, "Slow-burn, immersive", 270, "Old letters reopen a family wound. A small town remembers the flood.", listOf("Family life", "Grief", "Domestic fiction", "Memory")),
        bk("literary_2", "The Late Orchard", "Cleo Cusk", BookThemeStyle.FICTION, "Slow-burn, immersive", 300, "Two estranged sisters share one last summer. A widower learns to paint again.", listOf("Grief", "Coming of age", "Small town", "Siblings")),
        bk("literary_3", "The Long Inheritance", "Dev Doerr", BookThemeStyle.FICTION, "Slow-burn, immersive", 330, "A small town remembers the flood. A grieving daughter returns to her quiet hometown.", listOf("Coming of age", "Domestic fiction", "Memory", "Literary fiction")),
        bk("literary_4", "The Paper Rooms", "Esme Enright", BookThemeStyle.FICTION, "Slow-burn, immersive", 360, "A widower learns to paint again. Old letters reopen a family wound.", listOf("Domestic fiction", "Small town", "Siblings", "Family life")),
        bk("literary_5", "The Salt Shoreline", "Finn Franzen", BookThemeStyle.FICTION, "Slow-burn, immersive", 390, "A grieving daughter returns to her quiet hometown. Two estranged sisters share one last summer.", listOf("Small town", "Memory", "Literary fiction", "Grief")),
        bk("literary_6", "The Slow Tides", "Gus Groff", BookThemeStyle.FICTION, "Slow-burn, immersive", 420, "Old letters reopen a family wound. A small town remembers the flood.", listOf("Memory", "Siblings", "Family life", "Coming of age")),
        bk("literary_7", "The Still Porch", "Hana Haddon", BookThemeStyle.FICTION, "Slow-burn, immersive", 450, "Two estranged sisters share one last summer. A widower learns to paint again.", listOf("Siblings", "Literary fiction", "Grief", "Domestic fiction")),
        bk("literary_8", "The Tender Lanterns", "Ines Ishmael", BookThemeStyle.FICTION, "Slow-burn, immersive", 240, "A small town remembers the flood. A grieving daughter returns to her quiet hometown.", listOf("Literary fiction", "Family life", "Coming of age", "Small town")),
        bk("literary_9", "The Little Mornings", "Jude Joyce", BookThemeStyle.FICTION, "Slow-burn, immersive", 270, "A widower learns to paint again. Old letters reopen a family wound.", listOf("Family life", "Grief", "Domestic fiction", "Memory")),
        bk("literary_10", "The Open Window", "Kai Kent", BookThemeStyle.FICTION, "Slow-burn, immersive", 300, "A grieving daughter returns to her quiet hometown. Two estranged sisters share one last summer.", listOf("Grief", "Coming of age", "Small town", "Siblings")),
        bk("literary_11", "The Morning Rivers", "Lena Lively", BookThemeStyle.FICTION, "Slow-burn, immersive", 330, "Old letters reopen a family wound. A small town remembers the flood.", listOf("Coming of age", "Domestic fiction", "Memory", "Literary fiction")),
        bk("literary_12", "The Empty Afternoon", "Milo Moss", BookThemeStyle.FICTION, "Slow-burn, immersive", 360, "Two estranged sisters share one last summer. A widower learns to paint again.", listOf("Domestic fiction", "Small town", "Siblings", "Family life")),
        bk("literary_13", "The Faded Attic", "Nora Niven", BookThemeStyle.FICTION, "Slow-burn, immersive", 390, "A small town remembers the flood. A grieving daughter returns to her quiet hometown.", listOf("Small town", "Memory", "Literary fiction", "Grief")),
        bk("business_0", "The Lean Strategy", "Ada Adler", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 240, "A practical guide to leading teams through change. Negotiation tactics from boardrooms and startups.", listOf("Leadership", "Management", "Strategic planning", "Entrepreneurship")),
        bk("business_1", "The Bold Leader", "Ben Bennis", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 270, "How managers build strategy that lasts. Building organisations that learn quickly.", listOf("Management", "Business", "Teams in the workplace", "Organizational behavior")),
        bk("business_2", "The Clear Teams", "Cleo Collins", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 300, "Negotiation tactics from boardrooms and startups. Founders share hard lessons on scaling companies.", listOf("Business", "Strategic planning", "Entrepreneurship", "Negotiation")),
        bk("business_3", "The Radical Playbook", "Dev Drucker", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 330, "Building organisations that learn quickly. A practical guide to leading teams through change.", listOf("Strategic planning", "Teams in the workplace", "Organizational behavior", "Leadership")),
        bk("business_4", "The Agile Startup", "Esme Edmondson", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 360, "Founders share hard lessons on scaling companies. How managers build strategy that lasts.", listOf("Teams in the workplace", "Entrepreneurship", "Negotiation", "Management")),
        bk("business_5", "The Steady Boardroom", "Finn Fried", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 390, "A practical guide to leading teams through change. Negotiation tactics from boardrooms and startups.", listOf("Entrepreneurship", "Organizational behavior", "Leadership", "Business")),
        bk("business_6", "The Smart Management", "Gus Grove", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 420, "How managers build strategy that lasts. Building organisations that learn quickly.", listOf("Organizational behavior", "Negotiation", "Management", "Strategic planning")),
        bk("business_7", "The Deep Execution", "Hana Horowitz", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 450, "Negotiation tactics from boardrooms and startups. Founders share hard lessons on scaling companies.", listOf("Negotiation", "Leadership", "Business", "Teams in the workplace")),
        bk("business_8", "The Simple Growth", "Ines Isaacson", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 240, "Building organisations that learn quickly. A practical guide to leading teams through change.", listOf("Leadership", "Management", "Strategic planning", "Entrepreneurship")),
        bk("business_9", "The Strong Culture", "Jude Jobsen", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 270, "Founders share hard lessons on scaling companies. How managers build strategy that lasts.", listOf("Management", "Business", "Teams in the workplace", "Organizational behavior")),
        bk("business_10", "The Rapid Decisions", "Kai Kotter", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 300, "A practical guide to leading teams through change. Negotiation tactics from boardrooms and startups.", listOf("Business", "Strategic planning", "Entrepreneurship", "Negotiation")),
        bk("business_11", "The Focused Scale", "Lena Lencioni", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 330, "How managers build strategy that lasts. Building organisations that learn quickly.", listOf("Strategic planning", "Teams in the workplace", "Organizational behavior", "Leadership")),
        bk("business_12", "The Open Mission", "Milo Maxwell", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 360, "Negotiation tactics from boardrooms and startups. Founders share hard lessons on scaling companies.", listOf("Teams in the workplace", "Entrepreneurship", "Negotiation", "Management")),
        bk("business_13", "The Great Advantage", "Nora Nadella", BookThemeStyle.LEADERSHIP_MIND, "Steady, idea-led", 390, "Building organisations that learn quickly. A practical guide to leading teams through change.", listOf("Entrepreneurship", "Organizational behavior", "Leadership", "Business")),
        bk("selfhelp_0", "The Calm Habits", "Ada Allen", BookThemeStyle.SELF_HELP, "Steady, idea-led", 240, "Simple daily habits that build lasting calm. Small steps toward confidence and joy.", listOf("Self-help", "Habits", "Mindfulness", "Self-esteem")),
        bk("selfhelp_1", "The Tiny Mornings", "Ben Brown", BookThemeStyle.SELF_HELP, "Steady, idea-led", 270, "Mindful routines for anxious mornings. Breathing exercises that quiet stress.", listOf("Habits", "Happiness", "Motivation (Psychology)", "Stress management")),
        bk("selfhelp_2", "The Happy Mindset", "Cleo Clear", BookThemeStyle.SELF_HELP, "Steady, idea-led", 300, "Small steps toward confidence and joy. Gratitude journaling to rewire your thinking.", listOf("Happiness", "Mindfulness", "Self-esteem", "Meditation")),
        bk("selfhelp_3", "The Mindful Breath", "Dev Duhigg", BookThemeStyle.SELF_HELP, "Steady, idea-led", 330, "Breathing exercises that quiet stress. Simple daily habits that build lasting calm.", listOf("Mindfulness", "Motivation (Psychology)", "Stress management", "Self-help")),
        bk("selfhelp_4", "The Gentle Routine", "Esme Emmons", BookThemeStyle.SELF_HELP, "Steady, idea-led", 360, "Gratitude journaling to rewire your thinking. Mindful routines for anxious mornings.", listOf("Motivation (Psychology)", "Self-esteem", "Meditation", "Habits")),
        bk("selfhelp_5", "The Brighter Change", "Finn Fogg", BookThemeStyle.SELF_HELP, "Steady, idea-led", 390, "Simple daily habits that build lasting calm. Small steps toward confidence and joy.", listOf("Self-esteem", "Stress management", "Self-help", "Happiness")),
        bk("selfhelp_6", "The Kinder Healing", "Gus Gilbertson", BookThemeStyle.SELF_HELP, "Steady, idea-led", 420, "Mindful routines for anxious mornings. Breathing exercises that quiet stress.", listOf("Stress management", "Meditation", "Habits", "Mindfulness")),
        bk("selfhelp_7", "The Whole Balance", "Hana Hanh", BookThemeStyle.SELF_HELP, "Steady, idea-led", 450, "Small steps toward confidence and joy. Gratitude journaling to rewire your thinking.", listOf("Meditation", "Self-help", "Happiness", "Motivation (Psychology)")),
        bk("selfhelp_8", "The Fearless Steps", "Ines Iyer", BookThemeStyle.SELF_HELP, "Steady, idea-led", 240, "Breathing exercises that quiet stress. Simple daily habits that build lasting calm.", listOf("Self-help", "Habits", "Mindfulness", "Self-esteem")),
        bk("selfhelp_9", "The Easy Joy", "Jude Jeffers", BookThemeStyle.SELF_HELP, "Steady, idea-led", 270, "Gratitude journaling to rewire your thinking. Mindful routines for anxious mornings.", listOf("Habits", "Happiness", "Motivation (Psychology)", "Stress management")),
        bk("selfhelp_10", "The Joyful Practice", "Kai Kabat", BookThemeStyle.SELF_HELP, "Steady, idea-led", 300, "Simple daily habits that build lasting calm. Small steps toward confidence and joy.", listOf("Happiness", "Mindfulness", "Self-esteem", "Meditation")),
        bk("selfhelp_11", "The Balanced Courage", "Lena Lamott", BookThemeStyle.SELF_HELP, "Steady, idea-led", 330, "Mindful routines for anxious mornings. Breathing exercises that quiet stress.", listOf("Mindfulness", "Motivation (Psychology)", "Stress management", "Self-help")),
        bk("selfhelp_12", "The Present Clarity", "Milo Manson", BookThemeStyle.SELF_HELP, "Steady, idea-led", 360, "Small steps toward confidence and joy. Gratitude journaling to rewire your thinking.", listOf("Motivation (Psychology)", "Self-esteem", "Meditation", "Habits")),
        bk("selfhelp_13", "The Grateful Rituals", "Nora Neff", BookThemeStyle.SELF_HELP, "Steady, idea-led", 390, "Breathing exercises that quiet stress. Simple daily habits that build lasting calm.", listOf("Self-esteem", "Stress management", "Self-help", "Happiness"))
    )

    private fun subjectExtras(): List<BookVolume> = listOf(
        bk("ca_1", "Lake Kestrel", "Ola Penn", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("Coming of age", "Friendship", "Summer camps")),
        bk("ca_2", "Pinewood Days", "Rhea Quill", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("Coming of age", "Friendship", "Summer camps")),
        bk("ca_3", "Canoe Season", "Sol Tamm", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("Coming of age", "Friendship", "Summer camps")),
        bk("ca_4", "Firefly Cabin", "Uma Vale", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("Coming of age", "Friendship", "Summer camps")),
        bk("ca_5", "Bunk Eleven", "Wes Yarrow", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("Coming of age", "Friendship", "Summer camps")),
        bk("wa_1", "Iron Ridge", "Zed Arno", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("War stories", "Military history", "Battles")),
        bk("wa_2", "Trench Lines", "Bea Colt", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("War stories", "Military history", "Battles")),
        bk("wa_3", "Last Bastion", "Cal Dorn", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("War stories", "Military history", "Battles")),
        bk("wa_4", "Shellfire Coast", "Dot Eyre", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("War stories", "Military history", "Battles")),
        bk("wa_5", "Siege Winter", "Eli Frost", BookThemeStyle.FICTION, "Steady, engaging", 300, "A quiet novel about ordinary people.", listOf("War stories", "Military history", "Battles"))
    )

    private fun shelf(events: List<Ev>, extra: List<BookVolume> = emptyList()): List<BookVolume> {
        val changes = HashMap<String, Ev>()
        for (e in events) changes[e.id] = e
        return (catalogue() + extra).map { b -> changes[b.id]?.change?.invoke(b) ?: b }
    }

    private fun learned(books: List<BookVolume>, profile: TasteProfile, id: String): Double {
        val b = books.firstOrNull { it.id == id } ?: error("no book $id")
        return TasteEngine.score(b, profile).learned
    }

    private fun assertPersona(
        name: String,
        events: List<Ev>,
        match: List<String>,
        other: List<String>,
        extra: List<BookVolume> = emptyList()
    ) {
        val books = shelf(events, extra)
        val profile = TasteEngine.buildProfile(books, TasteOverrides(), NOW)
        assertTrue("$name has signals", profile.hasSignals)
        val m = match.map { learned(books, profile, it) }
        val o = other.map { learned(books, profile, it) }
        val worstMatch = m.minOrNull() ?: 0.0
        val bestOther = o.maxOrNull() ?: 0.0
        assertTrue(
            "$name: every matching book outranks every other one (worst match $worstMatch vs best other $bestOther)",
            worstMatch > bestOther + 0.1
        )
        // Popularity alone cannot beat taste.
        val weakButMine = TasteEngine.supplyRankScore(worstMatch, false, TasteEngine.popularityNudge(3.0, 3, 0))
        val famousButNotMine = TasteEngine.supplyRankScore(bestOther, false, TasteEngine.popularityNudge(4.95, 2_000_000, 0))
        assertTrue("$name: popularity cannot beat taste ($weakButMine vs $famousButNotMine)", weakButMine > famousButNotMine)
        // The shown % follows the same order and stays honest (1..99, no 55..98 band).
        val pm = TasteEngine.matchPercent(worstMatch)
        val po = TasteEngine.matchPercent(bestOther)
        assertTrue("$name: match % order ($pm vs $po)", pm >= po)
        assertTrue(pm in 1..99 && po in 1..99)
    }

    /** Loves epic fantasy, passed on a few thrillers. */
    @Test
    fun fantasyLover() = assertPersona(
        "fantasyLover",
        listOf(
            rated("fantasy_0", ShelfVibe.LOVED, days = 10),
            rated("fantasy_1", ShelfVibe.LOVED, days = 10),
            rated("fantasy_2", ShelfVibe.LOVED, days = 10),
            rated("fantasy_3", ShelfVibe.LOVED, days = 10),
            rated("fantasy_4", ShelfVibe.LOVED, days = 10),
            rated("fantasy_5", ShelfVibe.LOVED, days = 10),
            skipped("thriller_0", depth = 2, n = 1, days = 5),
            skipped("thriller_1", depth = 2, n = 1, days = 5),
            skipped("thriller_2", depth = 2, n = 1, days = 5)
        ),
        match = listOf("fantasy_8", "fantasy_9", "fantasy_10", "fantasy_11"),
        other = listOf("thriller_8", "thriller_9", "thriller_10", "thriller_11", "business_8", "business_9", "romance_8", "romance_9")
    )

    /** Binges breakneck thrillers; called two slow literary novels too slow. */
    @Test
    fun thrillerBinge() = assertPersona(
        "thrillerBinge",
        listOf(
            rated("thriller_0", ShelfVibe.LOVED, days = 10),
            rated("thriller_1", ShelfVibe.LOVED, days = 10),
            rated("thriller_2", ShelfVibe.LOVED, days = 10),
            rated("thriller_3", ShelfVibe.LOVED, days = 10),
            rated("thriller_4", ShelfVibe.LOVED, days = 10),
            rated("thriller_5", ShelfVibe.LOVED, days = 10),
            rated("literary_0", ShelfVibe.TOO_SLOW, days = 10),
            rated("literary_1", ShelfVibe.TOO_SLOW, days = 10)
        ),
        match = listOf("thriller_8", "thriller_9", "thriller_10", "thriller_11"),
        other = listOf("literary_8", "literary_9", "literary_10", "literary_11", "selfhelp_8", "selfhelp_9")
    )

    /** Loves slow-burn literary fiction; dropped two thrillers early. */
    @Test
    fun literarySlowReader() = assertPersona(
        "literarySlowReader",
        listOf(
            rated("literary_0", ShelfVibe.LOVED, days = 10),
            rated("literary_1", ShelfVibe.LOVED, days = 10),
            rated("literary_2", ShelfVibe.LOVED, days = 10),
            rated("literary_3", ShelfVibe.LOVED, days = 10),
            rated("literary_4", ShelfVibe.LOVED, days = 10),
            rated("thriller_0", ShelfVibe.DNF, days = 10, dnf = 20),
            rated("thriller_1", ShelfVibe.DNF, days = 10, dnf = 20)
        ),
        match = listOf("literary_8", "literary_9", "literary_10", "literary_11"),
        other = listOf("thriller_8", "thriller_9", "thriller_10", "thriller_11", "scifi_8", "scifi_9")
    )

    /** Loves science fiction; read the details of two romances and passed. */
    @Test
    fun sciFiFan() = assertPersona(
        "sciFiFan",
        listOf(
            rated("scifi_0", ShelfVibe.LOVED, days = 10),
            rated("scifi_1", ShelfVibe.LOVED, days = 10),
            rated("scifi_2", ShelfVibe.LOVED, days = 10),
            rated("scifi_3", ShelfVibe.LOVED, days = 10),
            rated("scifi_4", ShelfVibe.GOOD, days = 10),
            rated("scifi_5", ShelfVibe.GOOD, days = 10),
            skipped("romance_0", depth = 3, n = 1, days = 5),
            skipped("romance_1", depth = 3, n = 1, days = 5)
        ),
        match = listOf("scifi_8", "scifi_9", "scifi_10", "scifi_11"),
        other = listOf("romance_8", "romance_9", "romance_10", "romance_11", "selfhelp_8", "selfhelp_9")
    )

    /** Loves historical romance and saved one more. */
    @Test
    fun romanceReader() = assertPersona(
        "romanceReader",
        listOf(
            rated("romance_0", ShelfVibe.LOVED, days = 10),
            rated("romance_1", ShelfVibe.LOVED, days = 10),
            rated("romance_2", ShelfVibe.LOVED, days = 10),
            rated("romance_3", ShelfVibe.LOVED, days = 10),
            rated("romance_4", ShelfVibe.LOVED, days = 10),
            rated("romance_5", ShelfVibe.WANT_TO_READ, days = 10)
        ),
        match = listOf("romance_8", "romance_9", "romance_10", "romance_11"),
        other = listOf("scifi_8", "scifi_9", "scifi_10", "scifi_11", "thriller_8", "thriller_9")
    )

    /** Reads leadership and self-help; passes on fantasy covers. */
    @Test
    fun nonfictionLeader() = assertPersona(
        "nonfictionLeader",
        listOf(
            rated("business_0", ShelfVibe.LOVED, days = 10),
            rated("business_1", ShelfVibe.LOVED, days = 10),
            rated("business_2", ShelfVibe.LOVED, days = 10),
            rated("business_3", ShelfVibe.LOVED, days = 10),
            rated("selfhelp_0", ShelfVibe.GOOD, days = 10),
            rated("selfhelp_1", ShelfVibe.GOOD, days = 10),
            skipped("fantasy_0", depth = 2, n = 1, days = 5),
            skipped("fantasy_1", depth = 2, n = 1, days = 5),
            skipped("fantasy_2", depth = 2, n = 1, days = 5),
            skipped("fantasy_3", depth = 2, n = 1, days = 5)
        ),
        match = listOf("business_8", "business_9", "business_10", "business_11"),
        other = listOf("fantasy_8", "fantasy_9", "fantasy_10", "fantasy_11", "romance_8", "romance_9")
    )

    /** Loves fantasy AND thrillers; dropped romances, passed on self-help after reading about it. */
    @Test
    fun mixedTaste() = assertPersona(
        "mixedTaste",
        listOf(
            rated("fantasy_0", ShelfVibe.LOVED, days = 10),
            rated("fantasy_1", ShelfVibe.LOVED, days = 10),
            rated("fantasy_2", ShelfVibe.LOVED, days = 10),
            rated("thriller_0", ShelfVibe.LOVED, days = 10),
            rated("thriller_1", ShelfVibe.LOVED, days = 10),
            rated("thriller_2", ShelfVibe.LOVED, days = 10),
            rated("romance_0", ShelfVibe.DNF, days = 10, dnf = 20),
            rated("romance_1", ShelfVibe.DNF, days = 10, dnf = 20),
            skipped("selfhelp_0", depth = 3, n = 1, days = 5),
            skipped("selfhelp_1", depth = 3, n = 1, days = 5),
            skipped("selfhelp_2", depth = 3, n = 1, days = 5)
        ),
        match = listOf("fantasy_8", "fantasy_9", "fantasy_10", "thriller_8", "thriller_9", "thriller_10"),
        other = listOf("romance_8", "romance_9", "romance_10", "selfhelp_8", "selfhelp_9", "selfhelp_10")
    )

    /** Loved three fantasies but flicks past many fantasy covers in a second: glances must not bury the genre. */
    @Test
    fun coverSkimmer() = assertPersona(
        "coverSkimmer",
        listOf(
            rated("fantasy_0", ShelfVibe.LOVED, days = 10),
            rated("fantasy_1", ShelfVibe.LOVED, days = 10),
            rated("fantasy_2", ShelfVibe.LOVED, days = 10),
            skipped("fantasy_3", depth = 1, n = 1, days = 5),
            skipped("fantasy_4", depth = 1, n = 1, days = 5),
            skipped("fantasy_5", depth = 1, n = 1, days = 5),
            skipped("fantasy_6", depth = 1, n = 1, days = 5),
            skipped("fantasy_7", depth = 1, n = 1, days = 5)
        ),
        match = listOf("fantasy_9", "fantasy_10", "fantasy_11", "fantasy_12"),
        other = listOf("business_8", "business_9", "business_10", "business_11", "selfhelp_8", "selfhelp_9")
    )

    /** Reads every thriller blurb and passes: considered passes count. */
    @Test
    fun consideredPasser() = assertPersona(
        "consideredPasser",
        listOf(
            rated("scifi_0", ShelfVibe.GOOD, days = 10),
            rated("scifi_1", ShelfVibe.GOOD, days = 10),
            skipped("thriller_0", depth = 3, n = 1, days = 5),
            skipped("thriller_1", depth = 3, n = 1, days = 5),
            skipped("thriller_2", depth = 3, n = 1, days = 5),
            skipped("thriller_3", depth = 3, n = 1, days = 5),
            skipped("thriller_4", depth = 3, n = 1, days = 5),
            skipped("thriller_5", depth = 3, n = 1, days = 5)
        ),
        match = listOf("business_8", "business_9", "scifi_8", "scifi_9"),
        other = listOf("thriller_8", "thriller_9", "thriller_10", "thriller_11")
    )

    /** Pinned twelve fantasy all-time favourites and loved two thrillers: per-genre normalising keeps thrillers alive. */
    @Test
    fun oneFavouriteGenre() = assertPersona(
        "oneFavouriteGenre",
        listOf(
            rated("fantasy_0", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_1", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_2", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_3", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_4", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_5", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_6", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_7", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_8", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_9", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_10", ShelfVibe.LOVED, days = 10, fav = true),
            rated("fantasy_11", ShelfVibe.LOVED, days = 10, fav = true),
            rated("thriller_0", ShelfVibe.LOVED, days = 10),
            rated("thriller_1", ShelfVibe.LOVED, days = 10)
        ),
        match = listOf("thriller_8", "thriller_9", "thriller_10", "thriller_11"),
        other = listOf("romance_8", "romance_9", "romance_10", "romance_11", "business_8", "business_9")
    )

    /** Loved romances three years ago, loves science fiction now: old ratings fade. */
    @Test
    fun recencyFade() = assertPersona(
        "recencyFade",
        listOf(
            rated("romance_0", ShelfVibe.LOVED, days = 1100),
            rated("romance_1", ShelfVibe.LOVED, days = 1100),
            rated("romance_2", ShelfVibe.LOVED, days = 1100),
            rated("romance_3", ShelfVibe.LOVED, days = 1100),
            rated("romance_4", ShelfVibe.LOVED, days = 1100),
            rated("scifi_0", ShelfVibe.LOVED, days = 3),
            rated("scifi_1", ShelfVibe.LOVED, days = 3),
            rated("scifi_2", ShelfVibe.LOVED, days = 3)
        ),
        match = listOf("scifi_8", "scifi_9", "scifi_10", "scifi_11"),
        other = listOf("romance_8", "romance_9", "romance_10", "romance_11")
    )

    /** Pinned two romances years ago: all-time favourites never fade. */
    @Test
    fun favouriteNeverFades() = assertPersona(
        "favouriteNeverFades",
        listOf(
            rated("romance_0", ShelfVibe.LOVED, days = 1100, fav = true),
            rated("romance_1", ShelfVibe.LOVED, days = 1100, fav = true),
            rated("romance_2", ShelfVibe.LOVED, days = 1100),
            rated("romance_3", ShelfVibe.LOVED, days = 1100),
            skipped("selfhelp_0", depth = 2, n = 1, days = 5),
            skipped("selfhelp_1", depth = 2, n = 1, days = 5)
        ),
        match = listOf("romance_8", "romance_9", "romance_10", "romance_11"),
        other = listOf("selfhelp_8", "selfhelp_9", "selfhelp_10", "selfhelp_11", "business_8", "business_9")
    )

    /** Calls slow books too slow: fast picks from untried genres beat slow ones. */
    @Test
    fun briskPaceReader() = assertPersona(
        "briskPaceReader",
        listOf(
            rated("thriller_0", ShelfVibe.LOVED, days = 10),
            rated("thriller_1", ShelfVibe.LOVED, days = 10),
            rated("thriller_2", ShelfVibe.LOVED, days = 10),
            rated("literary_0", ShelfVibe.TOO_SLOW, days = 10),
            rated("literary_1", ShelfVibe.TOO_SLOW, days = 10),
            rated("literary_2", ShelfVibe.TOO_SLOW, days = 10)
        ),
        match = listOf("scifi_9", "scifi_11", "scifi_13"),
        other = listOf("fantasy_8", "fantasy_10", "fantasy_12", "literary_8", "literary_9")
    )

    /** Same coarse genre, different subject tags: the subjects decide. */
    @Test
    fun subjectsWithinGenre() = assertPersona(
        "subjectsWithinGenre",
        listOf(
            rated("ca_1", ShelfVibe.LOVED, days = 10),
            rated("ca_2", ShelfVibe.LOVED, days = 10),
            rated("ca_3", ShelfVibe.LOVED, days = 10),
            skipped("wa_1", depth = 3, n = 1, days = 5),
            skipped("wa_2", depth = 3, n = 1, days = 5),
            skipped("wa_3", depth = 3, n = 1, days = 5)
        ),
        match = listOf("ca_4", "ca_5"),
        other = listOf("wa_4", "wa_5"), extra = subjectExtras()
    )

    /** Only ever saves self-help books. */
    @Test
    fun savesOnly() = assertPersona(
        "savesOnly",
        listOf(
            rated("selfhelp_0", ShelfVibe.WANT_TO_READ, days = 10),
            rated("selfhelp_1", ShelfVibe.WANT_TO_READ, days = 10),
            rated("selfhelp_2", ShelfVibe.WANT_TO_READ, days = 10),
            rated("selfhelp_3", ShelfVibe.WANT_TO_READ, days = 10),
            rated("selfhelp_4", ShelfVibe.WANT_TO_READ, days = 10)
        ),
        match = listOf("selfhelp_8", "selfhelp_9", "selfhelp_10", "selfhelp_11"),
        other = listOf("thriller_8", "thriller_9", "thriller_10", "thriller_11", "scifi_8", "scifi_9")
    )

    /** Loves science fiction, gave up late on one: the genre survives (its near-copies don't). */
    @Test
    fun lateDnfStillLikesGenre() = assertPersona(
        "lateDnfStillLikesGenre",
        listOf(
            rated("scifi_0", ShelfVibe.LOVED, days = 10),
            rated("scifi_1", ShelfVibe.LOVED, days = 10),
            rated("scifi_2", ShelfVibe.LOVED, days = 10),
            rated("scifi_3", ShelfVibe.LOVED, days = 10),
            rated("scifi_4", ShelfVibe.DNF, days = 10, dnf = 70)
        ),
        match = listOf("scifi_8", "scifi_10"),
        other = listOf("romance_8", "romance_9", "romance_10", "romance_11")
    )

    // ---- engine rules ---------------------------------------------------------------------------

    @Test
    fun coldStartIsAnHonestFiftyAndPopularityOnlyBreaksTies() {
        val books = catalogue()
        val profile = TasteEngine.buildProfile(books, TasteOverrides(), NOW)
        assertFalse(profile.hasSignals)
        assertEquals(0.0, learned(books, profile, "fantasy_3"), 0.0)
        assertEquals(50, TasteEngine.matchPercent(0.0))
        assertEquals("Still learning · no ratings yet", TasteEngine.confidenceNote(profile))
        assertEquals("50% · Still learning · no ratings yet", TasteEngine.matchLabel(50, profile))
        val popular = TasteEngine.supplyRankScore(0.0, false, TasteEngine.popularityNudge(4.6, 5000, 0))
        val obscure = TasteEngine.supplyRankScore(0.0, false, TasteEngine.popularityNudge(3.2, 10, 0))
        assertTrue(popular > obscure)
        assertTrue(TasteEngine.popularityNudge(5.0, 10_000_000, 0) <= TasteEngine.POPULARITY_CAP)
        assertTrue(TasteEngine.popularityNudge(1.0, 0, 0) >= -TasteEngine.POPULARITY_CAP)
        assertTrue(TasteEngine.popularityNudge(0.0, 0, 5000) <= TasteEngine.POPULARITY_CAP)
    }

    @Test
    fun matchPercentIsHonestAndOnlyClampedForDisplay() {
        assertEquals(50, TasteEngine.matchPercent(0.0))
        assertEquals(35, TasteEngine.matchPercent(-0.5))
        assertEquals(8, TasteEngine.matchPercent(-2.0))
        assertEquals(99, TasteEngine.matchPercent(10.0))
        assertEquals(1, TasteEngine.matchPercent(-10.0))
        assertTrue(TasteEngine.matchPercent(1.0) > TasteEngine.matchPercent(0.5))
        assertEquals(50, TasteEngine.coldStartPercent(0))
        assertEquals(65, TasteEngine.coldStartPercent(40))
        assertEquals(35, TasteEngine.coldStartPercent(-40))
    }

    @Test
    fun stillLearningUntilFifteenRatings() {
        val four = shelf((0 until 4).map { rated("fantasy_$it", ShelfVibe.LOVED) })
        val p4 = TasteEngine.buildProfile(four, TasteOverrides(), NOW)
        assertEquals(4, p4.ratingCount)
        assertEquals(DnaConfidence.LEARNING, p4.confidence)
        assertEquals("Still learning · 4 ratings", TasteEngine.confidenceNote(p4))
        assertEquals("71% · Still learning · 4 ratings", TasteEngine.matchLabel(71, p4))
        val many = shelf((0 until 14).map { rated("fantasy_$it", ShelfVibe.LOVED) } + (0 until 2).map { rated("thriller_$it", ShelfVibe.GOOD) })
        val p16 = TasteEngine.buildProfile(many, TasteOverrides(), NOW)
        assertEquals(16, p16.ratingCount)
        assertEquals(DnaConfidence.STEADY, p16.confidence)
        assertNull(TasteEngine.confidenceNote(p16))
        assertEquals("82% match", TasteEngine.matchLabel(82, p16))
        // Skips are not ratings.
        val skips = shelf((0 until 9).map { skipped("thriller_$it", depth = 2) })
        assertEquals(0, TasteEngine.buildProfile(skips, TasteOverrides(), NOW).ratingCount)
    }

    @Test
    fun skipsNeverTouchPace() {
        val books = shelf((0 until 8).map { skipped("thriller_$it", depth = TasteEngine.SKIP_CONSIDERED) })
        val profile = TasteEngine.buildProfile(books, TasteOverrides(), NOW)
        assertTrue(profile.hasSignals)
        assertTrue(profile.paceAffinity.isEmpty())
        assertTrue((profile.genreAffinity[BookThemeStyle.THRILLERS_TWISTS] ?: 0.0) < 0.0)
    }

    @Test
    fun aGlanceAtTheCoverWeighsFarLessThanAConsideredPass() {
        assertTrue(TasteEngine.skipWeightFor(1, TasteEngine.SKIP_GLANCE) < TasteEngine.skipWeightFor(1, TasteEngine.SKIP_LOOKED))
        assertTrue(TasteEngine.skipWeightFor(1, TasteEngine.SKIP_LOOKED) < TasteEngine.skipWeightFor(1, TasteEngine.SKIP_CONSIDERED))
        assertTrue(TasteEngine.skipWeightFor(5, TasteEngine.SKIP_CONSIDERED) <= 1.3)
        assertTrue(TasteEngine.skipWeightFor(3, TasteEngine.SKIP_GLANCE) > TasteEngine.skipWeightFor(1, TasteEngine.SKIP_GLANCE))
        val glance = shelf((0 until 5).map { skipped("thriller_$it", depth = TasteEngine.SKIP_GLANCE, days = 1) })
        val considered = shelf((0 until 5).map { skipped("thriller_$it", depth = TasteEngine.SKIP_CONSIDERED, days = 1) })
        val pg = TasteEngine.buildProfile(glance, TasteOverrides(), NOW)
        val pc = TasteEngine.buildProfile(considered, TasteOverrides(), NOW)
        val ag = pg.genreAffinity[BookThemeStyle.THRILLERS_TWISTS] ?: 0.0
        val ac = pc.genreAffinity[BookThemeStyle.THRILLERS_TWISTS] ?: 0.0
        assertTrue("glance $ag vs considered $ac", ag > ac)
        assertTrue(learned(glance, pg, "thriller_9") > learned(considered, pc, "thriller_9"))
    }

    @Test
    fun quickSwipesAloneNeverQuietAnAuthor() {
        val a = bk("au_1", "Night Ferry", "Quinn Harrow", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 300, "A ferry crossing turns deadly.", listOf("Thrillers"))
        val b = bk("au_2", "Dock Nine", "Quinn Harrow", BookThemeStyle.THRILLERS_TWISTS, "Breakneck page-turner", 300, "A dock worker sees too much.", listOf("Thrillers"))
        fun profileFor(depth: Int): TasteProfile {
            val books = catalogue() + listOf(
                a.copy(skipCount = 1, isDismissed = true, dismissedAt = NOW - DAY, skipDepth = depth),
                b.copy(skipCount = 1, isDismissed = true, dismissedAt = NOW - DAY, skipDepth = depth)
            )
            return TasteEngine.buildProfile(books, TasteOverrides(), NOW)
        }
        val key = TasteEngine.authorKey("Quinn Harrow")
        assertFalse(key in profileFor(TasteEngine.SKIP_GLANCE).mutedAuthors)
        assertTrue(key in profileFor(TasteEngine.SKIP_CONSIDERED).mutedAuthors)
    }

    @Test
    fun ratingsFadeWithAboutANineMonthHalfLife() {
        assertEquals(1.0, TasteEngine.fadeOf(0L, NOW), 1e-9)
        assertEquals(1.0, TasteEngine.fadeOf(NOW, NOW), 1e-9)
        assertEquals(0.5, TasteEngine.fadeOf(NOW - 270L * DAY, NOW), 1e-6)
        assertEquals(TasteEngine.FADE_FLOOR, TasteEngine.fadeOf(NOW - 3650L * DAY, NOW), 1e-9)
        assertTrue(TasteEngine.fadeOf(NOW - 30L * DAY, NOW) > TasteEngine.fadeOf(NOW - 300L * DAY, NOW))
    }

    @Test
    fun allTimeFavouritesNeverFade() {
        fun worstRomance(fav: Boolean): Double {
            val books = shelf((0 until 3).map { rated("romance_$it", ShelfVibe.LOVED, days = 1100, fav = fav) })
            val profile = TasteEngine.buildProfile(books, TasteOverrides(), NOW)
            return (8 until 12).map { learned(books, profile, "romance_$it") }.minOrNull() ?: 0.0
        }
        val pinned = worstRomance(true)
        val faded = worstRomance(false)
        assertTrue("pinned $pinned vs faded $faded", pinned > faded + 0.5)
    }

    @Test
    fun manyFavouritesAreAllowedAndNormalisedPerGenre() {
        val books = shelf(
            (0 until 12).map { rated("fantasy_$it", ShelfVibe.LOVED, fav = true) } +
                (0 until 2).map { rated("thriller_$it", ShelfVibe.LOVED) }
        )
        val profile = TasteEngine.buildProfile(books, TasteOverrides(), NOW)
        assertEquals(12, profile.favouriteCount)
        assertTrue((profile.genreAffinity[BookThemeStyle.FICTION_MAGIC] ?: 0.0) < 1.0)
        assertTrue(learned(books, profile, "thriller_9") > 0.5)
        assertTrue(profile.lovedBooks.take(12).all { it.isAllTimeFavourite })
        // A later "didn't finish" wins over an old pin.
        assertFalse(TasteEngine.isFavourite(books.first { it.id == "fantasy_0" }.copy(vibe = ShelfVibe.DNF)))
    }

    @Test
    fun placeholderTraitsCarryNoWeightButRealTraitsDo() {
        fun kb(id: String, o: Int, c: Int, t: Int, s: Int, m: Int): BookVolume =
            bk(id, "Mind Study " + id.last(), "Tess Ward" + id.last(), BookThemeStyle.PSYCHOLOGY, "Steady, idea-led", 300, "How minds weigh choices.", listOf("Psychology"))
                .copy(opennessTrait = o, cognitionTrait = c, transportationTrait = t, socialEmpathyTrait = s, momentumTrait = m)
        val loves = listOf(kb("kt_1", 88, 94, 64, 70, 72), kb("kt_2", 84, 90, 68, 74, 70), kb("kt_3", 86, 93, 62, 71, 69))
            .map { it.copy(vibe = ShelfVibe.LOVED, ratedAt = NOW - 10 * DAY) }
        val near = kb("kt_4", 86, 92, 66, 72, 70)
        val far = kb("kt_5", 52, 55, 90, 92, 70)
        val placeholder = kb("kt_6", 70, 70, 75, 70, 80)
        val books = catalogue() + loves + listOf(near, far, placeholder)
        val profile = TasteEngine.buildProfile(books, TasteOverrides(), NOW)
        assertTrue(TasteEngine.hasDefaultTraits(placeholder))
        assertEquals(0.0, TasteEngine.traitScore(placeholder, profile), 0.0)
        assertTrue(TasteEngine.traitScore(near, profile) > 0.3)
        assertTrue(TasteEngine.traitScore(near, profile) > TasteEngine.traitScore(far, profile))
        assertTrue(TasteEngine.score(near, profile).learned > TasteEngine.score(far, profile).learned)
    }

    @Test
    fun subjectTagsAreNormalisedAndHousekeepingDropped() {
        val out = TasteEngine.normalizeSubjects(
            listOf("Fiction, fantasy, epic", "Magic -- Fiction", "nyt:hardcover-fiction=2008-01-01", "Quests (Expeditions)", "Large type books")
        )
        assertEquals(listOf("fantasy", "epic", "magic", "quests"), out)
    }

    @Test
    fun keywordsIncludeNeighbouringWordPhrases() {
        val b = bk("kw_1", "Harbour Lights", "Ida Moss", BookThemeStyle.FICTION, "Steady, engaging", 300, "A small town keeps a dangerous secret. Dragons sleep nearby.", listOf("Small towns"))
        val tokens = TasteEngine.tokensFor(b)
        assertTrue(tokens.contains("small town"))
        assertTrue(tokens.contains("dangerous secret"))
        assertTrue(tokens.contains("harbour light"))
        assertFalse(tokens.contains("secret dragon"))
        assertFalse(tokens.any { it.startsWith("a ") })
        assertTrue(TasteEngine.subjectsFor(b).contains("small towns"))
    }

    @Test
    fun swipeDwellDecidesHowCloselyTheReaderLooked() {
        assertEquals(TasteEngine.SKIP_GLANCE, SwipeDwell.classify(1_000L, false))
        assertEquals(TasteEngine.SKIP_LOOKED, SwipeDwell.classify(4_000L, false))
        assertEquals(TasteEngine.SKIP_CONSIDERED, SwipeDwell.classify(8_000L, false))
        assertEquals(TasteEngine.SKIP_LOOKED, SwipeDwell.classify(600_000L, false))
        assertEquals(TasteEngine.SKIP_LOOKED, SwipeDwell.classify(-1L, false))
        assertEquals(TasteEngine.SKIP_CONSIDERED, SwipeDwell.classify(500L, true))
        val b = catalogue().first()
        val once = DnaEvents.skipped(b, NOW, TasteEngine.SKIP_CONSIDERED, 91)
        val twice = DnaEvents.skipped(once, NOW + DAY, TasteEngine.SKIP_GLANCE, -1)
        assertEquals(2, twice.skipCount)
        assertEquals(TasteEngine.SKIP_CONSIDERED, twice.skipDepth)
        assertEquals(91, twice.shownMatch)
        assertTrue(twice.isDismissed)
        val saved = DnaEvents.saved(b, NOW, 88)
        assertEquals(ShelfVibe.WANT_TO_READ, saved.vibe)
        assertEquals(NOW, saved.ratedAt)
        assertEquals(88, saved.shownMatch)
    }

    @Test
    fun accuracyCountsHighMatchesTheReaderActedOn() {
        val c = catalogue()
        val books = listOf(
            c[0].copy(shownMatch = 90, vibe = ShelfVibe.WANT_TO_READ),
            c[1].copy(shownMatch = 88, skipCount = 1, isDismissed = true),
            c[2].copy(shownMatch = 86, vibe = ShelfVibe.LOVED),
            c[3].copy(shownMatch = 70, vibe = ShelfVibe.WANT_TO_READ),
            c[4].copy(shownMatch = 95),
            c[5].copy(shownMatch = 92, vibe = ShelfVibe.DNF)
        )
        val acc = DnaAccuracy.of(books)
        assertEquals(4, acc.highMatchCount)
        assertEquals(2, acc.keptCount)
        assertTrue(acc.ready)
        assertEquals(50, acc.keptPercent)
        assertFalse(DnaAccuracy.of(books.take(2)).ready)
    }

    // ---- v3.5.2: Year in Books across the year boundary, garbled taste codes ----------------------

    private fun finishedOn(id: String, date: java.time.LocalDate): BookVolume =
        catalogue().first { it.id == id }.copy(
            vibe = ShelfVibe.GOOD,
            // Midday local time, so no time zone or DST shift can move it to another day.
            finishedAt = date.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() + 12L * 3_600_000L
        )

    @Test
    fun yearInBooksKeepsLastYearUntilSomethingIsFinishedInJanuary() {
        val books = listOf(finishedOn("fantasy_0", java.time.LocalDate.of(2026, 12, 20)))
        assertEquals(2026, YearInBooksEngine.storyYear(books, java.time.LocalDate.of(2026, 12, 31)))
        assertEquals(2026, YearInBooksEngine.storyYear(books, java.time.LocalDate.of(2027, 1, 1)))
        assertEquals(1, YearInBooksEngine.compute(books, 2026).finished.size)
        val newYear = books + finishedOn("thriller_0", java.time.LocalDate.of(2027, 1, 3))
        assertEquals(2027, YearInBooksEngine.storyYear(newYear, java.time.LocalDate.of(2027, 1, 4)))
        assertEquals(2027, YearInBooksEngine.storyYear(books, java.time.LocalDate.of(2027, 2, 1)))
        assertEquals(2027, YearInBooksEngine.storyYear(emptyList(), java.time.LocalDate.of(2027, 1, 1)))
    }

    @Test
    fun yearInBooksCountsFocusOnlyDaysAndSurvivesCorruptDays() {
        val day = java.time.LocalDate.of(2026, 3, 1).toEpochDay()
        val b = catalogue().first().copy(
            readingLog = listOf(
                ReadingLogEntry(day = day, pages = 10),
                ReadingLogEntry(day = day + 1, pages = 0, focusMinutes = 20),
                ReadingLogEntry(day = day + 2, pages = 5),
                ReadingLogEntry(day = Long.MAX_VALUE / 2, pages = 3)
            )
        )
        val s = YearInBooksEngine.compute(listOf(b), 2026)
        assertEquals(3, s.readingDays)
        assertEquals(3, s.longestStreak)
        assertEquals(15, s.pagesLogged)
    }

    @Test
    fun garbledOrHostileTasteCodesNeverCrash() {
        val v = TasteVector(FloatArray(9) { 0.5f }, FloatArray(3) { -0.3f }, FloatArray(4) { 1f }, intArrayOf(10, 20, 30, 40, 50), 12)
        val code = TasteCode.encode(v)
        assertEquals(12, TasteCode.decode("Here is mine: $code, enjoy!")?.signals)
        val samples = ArrayList<String>()
        samples += listOf("", "PS1-", "PS1-" + "A".repeat(21), "PS1-" + "!".repeat(22), "ps1-" + "_".repeat(22), "x".repeat(5000), "\u0000PS1-\uFFFF")
        val alphabet = "AZaz09-_"
        for (i in 4 until code.length) alphabet.forEach { c -> samples += code.substring(0, i) + c + code.substring(i + 1) }
        samples.forEach { raw ->
            val d = TasteCode.decode(raw)
            if (d != null) {
                assertTrue(d.genres.all { it in -1f..1f } && d.paces.all { it in -1f..1f } && d.moods.all { it in -1f..1f })
                assertTrue(d.traits.size == 5 && d.traits.all { it in 0..100 } && d.signals in 0..255)
            }
        }
        assertNull(TasteCode.decode("PS1-" + "!".repeat(22)))
    }
}
