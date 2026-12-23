# Leafwhirl - Android app (formerly PageSwipe)

**Leafwhirl: Your Reading DNA. Books that know you.**

Leafwhirl is a book-discovery app first: every swipe, rating and finished book teaches your Reading DNA, and the app uses it to find books that fit you. The **Book Pharmacy** (short stories for how you feel) is its standout extra, not the whole app.

Native Kotlin, Jetpack Compose and Material 3 book discovery for Android phones, tablets and foldables. Requires Android 8.0 or newer. No Android Studio, API key or app account is needed to try the GitHub-built APK.

V2 keeps the smooth, feature-rich base of the 14.0-Studio build and applies the V2 design: a deck that opens immediately, a 3D cover flip, stars-only AMOLED theme, and the Matchmaker tab.

**Build status:** this source has not been compiled on a local machine. Compilation, JVM tests and Android lint must succeed in GitHub Actions before installation. Device testing is still required.

## Beginner guide: upload the source

Repository: https://github.com/jangrahimanshu417-ctrl/PageSwipev1

1. Download the new **PageSwipe-v2-GitHub-source.zip** package. Do not use any earlier PageSwipe ZIP.
2. In Windows File Explorer, right-click the ZIP and select **Extract All**, then **Extract**.
3. Open the extracted folder. You should see `app`, `.github`, `.gitignore`, `build.gradle.kts`, `gradle.properties`, `settings.gradle.kts` and this `README.md`. These are the contents to upload.
4. Open your repository in your browser and sign in to GitHub.
5. If it is empty, click **uploading an existing file** in the Quick setup area. If files already exist, click **Add file > Upload files**.
6. Drag all the items from step 3 into the upload area, including the **app** and **.github** folders. Wait until the upload list finishes loading.
7. Upload the extracted contents, **not the ZIP and not an enclosing Leafwhirl folder**. The repository root must contain `app/build.gradle.kts` and `.github/workflows/build-android-apk.yml`.
8. Under **Commit changes**, enter `Add Leafwhirl V2 Android app`. Commit directly to **main**, then click **Commit changes**.
9. Return to the repository's **Code** tab. Check that `app` and `.github` are at the top level. Open `.github`, then `workflows`, and confirm `build-android-apk.yml` exists.

If a folder was missed, repeat **Add file > Upload files** for that folder. Do not choose GitHub's suggested Android workflow: the package already contains the correct one.

## Beginner guide: make and download the APK

1. Open the **Actions** tab in your repository.
2. If GitHub asks you to enable workflows, enable them for this repository.
3. Select **Build PageSwipe Android APK** on the left. A push to `main` starts it automatically.
4. If no run appears, click **Run workflow**, select **main**, then click the green **Run workflow** button.
5. Click the newest run. Yellow means queued/running. Allow around 5-15 minutes on the first build; dependency downloads can take longer.
6. Wait for a **green check mark**. If the run is red, open **test-and-build**, then the failed step. Share that run URL or the error text with Copilot; do not install an unverified or unrelated APK.
7. On the successful run's summary page, scroll down to **Artifacts**.
8. Click **PageSwipe-v2-apk**. GitHub downloads an artifact ZIP; you must be signed in.
9. Extract that downloaded ZIP. The installable file is **app-debug.apk**. The original source ZIP is not installable.

If the workflow is missing, check step 9 of the upload guide. If your branch is not `main`, choose it in **Run workflow** or change the repository's default branch to `main`; automatic pushes are configured for `main`.

## Beginner guide: install on Android

1. Transfer `app-debug.apk` to your phone using USB, your own OneDrive, or another transfer method you trust.
2. Open it using your phone's Files app.
3. If Android blocks the installation, open the offered settings and allow **Install unknown apps** for that specific Files/browser app. Return and tap **Install**.
4. Open **Leafwhirl**. The deck opens straight away with a local starter set. You can optionally pick genres from the For You screen. Open Library titles load in the background; keep internet available for them.
5. Swipe left/right or use **Already Read**. Ratings feed your Reading DNA, and Matchmaker offers one pick at a time.
6. After installing, disable the temporary unknown-apps permission if you no longer need it.

This APK is debug-signed for personal testing, not a Play Store release. GitHub debug keys may change across runs. If updating fails, **save a backup (menu › Backup & restore › Quick save) before uninstalling**, reinstall, then restore. Never upload signing keys, passwords or tokens.

## New in v3.6.6: Pip asks for your room
- On first run, after the opening (and the restore offer, if there is a backup), Pip asks which reading room feels
  like home before his tour question. The app changes behind him as you tap each room, so you see the real room,
  and he waits until you tap **Make this my room**. You can change rooms any time in Settings.
- Clean & Modern and Midnight Lounge have been removed; only the painted rooms remain (plus Ansh's Study once
  found). If you were on one of them, or restore a backup that was, Pip asks you once to pick a new room. If you
  were already in a painted room, nothing changes and you are not asked.
- Vintage Study is the new default room.

## New in v3.6.5: old backups always restore
- Backup lists (All backups, Restore latest, Import a file) now search Backups, Download and Documents (and their
  Leafwhirl folders, one level deep) and recognise a backup by what's inside it, not its name, so older .json backups,
  renamed copies and .txt copies are found. Import a file has "Show every .json file".
- Sharing a backup to Leafwhirl (or Open with) now always opens Leafwhirl's own window and shows the restore card,
  even during the opening or Pip's welcome. Anything that can't be restored gets a clear one-line reason.
- Safety: automatic clean-up and "Replace previous backup" now only ever delete new .lwb backups. Older .json backups
  are never removed automatically (you can still tick them in Clean up old backups).

## New in v3.6.4: Backup & restore, Pip's letters and bigger buttons

**Backup & restore** (see "Local backup / restore" below for every detail)
- **Backup & restore** replaces the Backups window: one full-screen page in the top-right menu, with no system file or
  folder picker anywhere (no more Work-profile tab).
- Backups are `Leafwhirl-backup-yyyy-MM-dd-HHmmss.lwb` in **Internal storage › Backups › Leafwhirl**, after one
  "Allow access". Without access they go to Documents/Backups/Leafwhirl.
- Every backup is written safely, then read back and checked. A bad file is deleted and older ones are kept.
- **When I save**: Replace previous (default), Keep a new copy, or Ask each time.
- **Auto backup**: daily and after big changes. Silent unless it fails; keeps the newest 14 (or 7 or 30).
- Replace and Auto backup only ever remove `Leafwhirl-backup-….lwb` files. From 3.6.5, older-format backups
  (`.leafwhirl.json` and any other non-.lwb file) are never removed automatically, only when ticked in Clean up.
- **Restore** from an in-app list (Latest tag, dates in words, sizes, what's inside). One confirm card with
  **Replace everything** or **Merge** (the newest version of each book wins; removed books stay removed).
- Optional **password protection** (PBKDF2 + AES-GCM).
- **Clean up old backups**, **Share a copy**, **Import a file** (Download, Documents, Backups).
- **Open with / Share → Leafwhirl** for .lwb files (from 3.6.5 also any old .json or .txt backup, judged by content).
- A first-run "Restore your latest backup?" before Pip's welcome.
- Older backups (.leafwhirl.json, Leafwhirl-Backup-*.json, ReadingProfile backups) still restore.
- Backups now also carry **Pip's letters** and your **notes to future you**. Older backups simply don't have them.
  Restoring never loses a letter or a note that is already on this phone, and a note you let go never comes back.

**Pip's monthly letter and notes to future you**
- On the 1st of each month Pip leaves you a short letter about the month before: a few kind lines, never a score.
  Open it when it appears, or later from menu › **Pip's letters**.
- At the end of a Book Pharmacy story you can write a one-line **note to future you**. Pip brings it back some weeks
  later, one evening. Keep it (it is filed under Pip's letters › Notes from you) or let it go.
- A new **Pip's monthly letter** switch sits under menu › **Daily notifications**, below the morning and evening
  notes. It sends one quiet notification on the 1st, and only when a letter is waiting.

**Prettier and easier to tap**
- The garden bunny is the same size by day and by night, and its hops, landings and naps are smoother (one picture at
  a time, never two). The little bunny that hops along the bookshelf no longer shrinks mid-hop.
- Festival sparkles, lights and confetti loop seamlessly, with no jump every few hours.
- **Bigger buttons**: nearly every button, chip and link now has a touch area of at least 48 dp. Most look the same; a few
  small ones are a touch roomier (filter chips, the read-aloud pill, the Day/Night choices, the view toggle). The
  bookcase spines and shelf plaques keep their size, so a tap never lands on the book next door.
- Old pictures the app no longer uses were removed, so the app is a little smaller.

**Story packs**
- The **February story pack** (120 new stories, "small lights in late winter") is ready. It is not listed in the
  packs `index.json` until 1 February, so phones see it from then.

## New in v3.6.3: backups live in Internal storage/Backups/Leafwhirl
*(History: v3.6.4 replaced this with the Backup & restore page; there is no folder picker any more.)*
- In v3.6.3, **Internal storage › Backups › Leafwhirl** became the home of every backup. The first Quick save asked you
  once to pick **Internal storage › Backups**; after that every backup saved there with no picker, and the Backups
  window said "Saving to Internal storage/Backups/Leafwhirl".
- Documents/Backups/Leafwhirl was only used if no folder could be chosen, and the app said so.

## New in v3.6.2: one Backups window, saved to your own Backups folder
*(History: v3.6.4 replaced the Backups window, Save as…, Import… and the folder chooser with the Backup & restore page.)*
- The menu's backup items became one **Backups** item. It opened a window with **Backup folder** (Choose folder /
  Change), **Quick save**, **Restore latest backup**, **Save as…**, **Import…** and **Share backup**.
- You chose the **Backups** folder at the top of the phone's storage once. Every backup then went to
  **Backups/Leafwhirl** as Leafwhirl-backup-yyyy-MM-dd-HHmmss.leafwhirl.json (these files still restore in v3.6.4).
- With no folder chosen, Quick save used **Documents/Backups/Leafwhirl** (Android 10 and later).
- Save as… and Import… opened the phone's own Files picker, starting in the Leafwhirl backup folder.
- Restoring a backup never changed the chosen backup folder.

## New in v3.6.1: backups that always save
*(History: replaced by v3.6.2's Backups window and then by v3.6.4's Backup & restore; these files still restore.)*
- **Save backup** now writes the file straight to this phone's **Downloads › Leafwhirl** folder, with no "Save to"
  screen in between, so a Work profile (on or off) can no longer get in the way. Files are dated, e.g.
  Leafwhirl-Backup-2026-12-20.json. (Android 9 and older still use the "Save to" screen.)
- **Save backup to…** opens the "Save to" screen on this phone's Downloads, so you can pick any other place.
- **Share backup** sends the file to any app: Google Drive, email, Files and so on.
- **Restore backup** opens on this phone's Downloads first.
- If a save is cancelled or the screen can't open, the app now says so instead of doing nothing.

## New in v3.6.0: Pip's tour and smoother swiping
- **Meet Pip, the firefly elf.** On first open, after the Leafwhirl opening, Pip politely asks whether you'd like a
  short tour or would rather explore on your own. The tour has five stops (hello, the book card, the tab bar, the
  settings menu, goodbye) with a soft spotlight, Back / Next and Skip at every step.
- **One-time hints.** If you took the tour, Pip pops by once the first time you open the Book Pharmacy, the Meadow,
  a reader with the word card, Rooms, Matchmaker, Reading DNA and the Morning Edition. "No more hints" turns them off.
- **Settings → Take the tour with Pip** replays the tour any time.
- **Smoother swiping.** The card now follows your finger frame by frame, flies off from your release speed, a quick
  flick counts as a swipe, a half swipe springs back softly, and the next book rises from underneath instead of
  popping in. Calm motion keeps it gentle.
- Pip's art (lw_pip_fly, lw_pip_point, lw_pip_sit, lw_pip_firefly) is cut straight from the approved concept painting.

## New in v3.5.2: the polish pass

A full independent review of every screen, line by line: about 210 fixes, with nothing new to learn.

- **Kinder words everywhere:** every line that guessed how you feel or judged your habits was rewritten, including feeling hints, reminders, streaks, greetings and Year in Books. The daily check-in now also offers **Steady** and **Low**.
- **Safer data:** a damaged story-pack download, or restoring the wrong file, can no longer wipe your packs or your shelf. Saving now happens in the background, in order.
- **Smoother:** dozens of animations no longer rebuild themselves on every frame, sharing no longer pauses the screen, and rooms stop animating when they are out of sight.
- **Rooms:** doubled code-drawn flames, flat green leaf discs, see-through figures and misplaced glows are gone; every candle glow and glint sits on its painted light. The shelf bunny is now the Meadow's painted bunny, and the midnight owl is a new hand-painted owl that blinks and dozes.
- **Meadow:** the held can always draws on top, the bunny is the same size by day and night, and it never shows twice during a day/night change.
- **Reading:** the word card moves aside after a fold so it never covers the word, and the highlight always stays on the right word.
- **Fixed crashes:** zero-size screens in celebrations, an empty feeling list, duplicate books, a NaN mix value and old backup dates.
- **Art:** the "good day" bottles are now golden yellow so they stand apart from the amber ones, and the white pressed flowers show on the keepsake card.

## New in v3.5.1

- **Word card stays open when you fold or unfold:** the dictionary card refits the new screen and keeps the same word.
- **The watering can stays visible while you carry it,** by day, at dusk and at night.
- **The Meadow bunny wakes up when you water it,** hops to a dry spot and settles down again.
- **Art Deco room:** the ghostly ceiling-fan shadow is gone.

## New in v3.5

- **Upright on phones:** on phones Leafwhirl stays upright for the best reading; tablets and foldables turn freely.
- **New room magic:** in the room view (triple tap), four quiet, living moments: a book that opens itself and turns its pages, a quill that writes a glowing line in the air, a sunbeam or moonbeam with drifting dust, and golden letters that lift off a page, swirl and return. Built from hand-painted pieces with real movement.
- **Dictionary on the open book:** a long-press now always opens the exact word under your finger, on either page.
- **Fold and unfold freely:** the same story stays open at the same place, and every screen refits instantly to the cover or inner screen.
- **Tablets read as an open book** in both orientations.
- **Watering can:** follows your finger with no lag, and is bigger, sharper and easier to grab.

## New in v3.4

- **Works beautifully on every device:** bar phones held sideways, tablets in both orientations and foldables. Every screen was laid out again for short, wide screens (a slim side rail for the tabs, side-by-side card and details, two-column dialogs), and turning the phone keeps your place without reloading.
- **Wide room paintings:** all 12 rooms have hand-painted landscape versions, day and night, used whenever the screen is wider than tall.
- **Open-book reading:** on wide screens the Book Pharmacy and the Morning Edition readers show stories as an open book with two facing pages. Swipe or tap the page edge to turn.
- **Carry the watering can:** in the Lighter days garden, pick up the can and water exactly the flowers you choose. It stays where you leave it.
- **Calmer room magic:** room view now plays one believable moment at a time, with long quiet gaps (a book easing off a shelf, a crane rising from the tea table), lit by the room itself.
- **Smaller fixes:** Reading DNA and Taste Match work off the main thread; a "Still learning" note in Taste Match; Mountain Cabin snow stays in the window; TalkBack ignores the hidden UI during room view; larger read-aloud chips; widgets resize to short and wide shapes.

## New in v3.3

- **Your Lighter days garden, to visit:** tap the "Lighter days" card in the Book Pharmacy to step into a hand-painted hillside meadow. Every time a story left you a little lighter, one flower grows there, in its own place for good. The hillside follows the real time of day: misty morning, bright midday, golden afternoon and a moonlit night with fireflies.
- **Each flower remembers:** tap a flower to see it pressed on a little keepsake card with the day it bloomed and the story you were reading (flowers from before this version remember their day only). It never mentions how you were feeling.
- **Wander and touch:** drag to walk along the hillside (it drifts slowly by itself when you rest), brush your finger through the flowers and they sway, tap the brass watering can to water them, and look out for butterflies, a sparrow and a bunny who start to visit as the garden grows.
- **It grows with you:** a stepping-stone path appears at 7 flowers, a lantern at 21, a bench under a cherry tree at 50 and a birdbath at 100.
- **Planted in front of you:** after "Yes, thanks", the celebration now opens onto the garden and your new flower grows right there. Close it to return to the Pharmacy.
- **Calm motion** keeps the garden still: no drifting or swaying, and things simply fade in. The garden is part of your backup file.

## New in v3.2.1

- **Kinder Book Pharmacy wording:** the "Your usual" card is gone. The app never tells you which feeling you pick most, the screen reader no longer counts how often a feeling was opened, and the Lighter days garden no longer names the feeling behind a flower.
- **New stories every month, no app update needed:** stories from the monthly packs (docs/pharmacy/packs) are handed over before anything else, marked "New arrival" in gold the first time you read them. The first pack, pack-2026-12-a, adds 120 new stories (5 for every feeling).

## New in v3.2

- **Lamp-lit aisle opening:** on a cold start you arrive in a quiet library aisle at dusk. A brass lamp at the far end glows, the view drifts slowly down the aisle, one book lights up and slides out toward you, and "Leafwhirl · Books that know you" fades in. About 3.8 seconds, tap to skip. The paintings are prepared before it starts and heavy start-up work waits for it, so it stays smooth. With **Calm motion**, it is a short cross-fade.
- **Room view:** triple-tap an empty part of any painted room. Everything in front fades away, the camera drifts slowly across the whole painting, the room comes alive, and then storybook magic blooms in: floating books, pages flying like birds, glowing paper cranes, koi of light and more, different in every room. Double-tap (or Back) to return to exactly where you were.
- **Hand-painted Pharmacy:** the feelings are hand-painted glass bottles with readable parchment tags, on a sunlit window shelf by day and in a walnut apothecary cabinet at night. The "Lighter days" garden and the secret prescription's leaves are hand-painted too.
- **Full painting first:** a Pharmacy story now opens with its whole painting on screen, uncropped, before the story begins. Tap the header to see it again.
- **More natural read-aloud:** Leafwhirl picks the best voice on your phone (including Google's natural online voices when you're connected), with a voice picker and natural pauses.
- **Classier starlight** in the lamp-chain Easter egg.
- **Backup:** finding the secret room is now kept in your backup file.
- **Removed:** quiet rain and fireplace sounds.

## New in v3.1

- **"Today's dose" widget:** long-press your home screen → Widgets → Leafwhirl → **Today's dose**. A parchment slip with a wax seal shows one Book Pharmacy pocket dose a day: the feeling, the title and its one-line takeaway. It changes shortly after midnight (and when you open the app on a new day). Tap it to open the Pharmacy tab.
- **Predictive back:** on Android 13 and later (with predictive back on; standard on Android 15+), the book sheet on the Bookshelf and the Reading Desk shrink and round slightly as you drag the back gesture, so you can see where you are going. Let go to close, or drag back to cancel. Calm motion uses a simple fade.
- Also in v3.1: an online dictionary fallback, read aloud and four new painted rooms (Mountain Cabin, Seaside Reading Porch, Kyoto Tea Room and Night Train Cabin).

## Included V2 features

- Nine genres: Fiction & Magic, Thrillers & Twists, Emotional & Historical, Leadership & Mind, Sci-Fi & Big Ideas, Fiction, Self-Help, Psychology and Mentalism.
- The deck opens immediately from a local curated catalogue. Open Library titles load in the background, so the first screen is never blocked by the network.
- Left swipe / Not interested, centre **Already Read**, right swipe / Want to Read.
- Four read ratings: **Hooked!**, **Worth It!**, **Too Slow for Me!**, **Didn't Finish**. Rating opens **The Verdict**: press one of four wax seals, then tap **Seal the verdict**. Tap a seal again to undo it. For Didn't Finish, drag the ribbon bookmark along the page edge to where you stopped (5–85%, with the approximate page shown).
- Matchmaker: one unrated pick at a time, filtered by pace (Slow Burn, Fast, Breakneck) and genre or "Surprise me". Books with unknown pacing are never picked here.
- Series-aware picks and the Leafwhirl Reading DNA card are kept from the 14.0-Studio build (the 3D cover flip became the book-opening animation in 2.8.1).
- The focus timer was removed, and the library stays silent.
- **Taste Engine v2** learns from every signal: Hooked! (strong +), Worth It! (+), Want to Read / swipe right (mild +), Too Slow (mainly a pace −), Didn't Finish (strong −, stronger when early) and swipe left (mild −; one skip is a nudge, repeated skips of similar books add up). It learns smoothed affinities for genre, pace, length, mood, author, series and synopsis keywords, plus a contrastive trait profile (toward what you like, away from what you reject). Reading DNA now moves away from skipped and abandoned books too, and says what it was computed from (e.g. "12 likes, 9 skips and 2 DNFs"). Genre traits are transparent editorial heuristics, not psychological measurements.
- **Turn-offs:** when the evidence is clear (e.g. 3+ skips in a genre you never like, 2 DNF/Too Slow in a genre, a DNF by an author, 2 skips of an author, a DNF in a series), that genre/author/series is muted from For You, Matchmaker and web discovery, and close copies of books you hated are hidden. The Reading DNA tab lists everything under **What I've learned** with one-tap **Unmute**; an unmute sticks unless much stronger new evidence arrives. Picking a muted genre yourself in the filters (3 or fewer genres) still shows it. **Bring Back Skipped** only makes skipped books visible again — what was learned from them is kept.
- For You mixes in variety (no long runs of one genre or author) and a **Wildcard** card about 1 in 8 from a genre you haven't explored much.
- For You has temporary genre/pace filters and pull-down refresh plus a refresh button. Unknown pacing remains included and explicitly labelled. Fresh remote batches use saved pagination and exclude books already in the profile by work identity, ISBN or normalized title/author.
- **Bookshelf** is now **The Library**: books you saved with Want to Read stand as spines on a bookcase crafted for each theme. Tap a spine to pull the book out and see its cover, details and actions (Pin as Up Next, Finished & Rate, Open in Play Books, Remove). Tap a shelf's brass plaque to open just that shelf.
  - **Curate** filters by genre, pace, mood and length, and can sort by pinned, recently saved, shortest, longest, title or Reading-DNA match. You can arrange the shelves by genre, pace, mood or length.
  - A toggle switches to the classic list view, which uses the same filters.
  - Pinned books carry a silk ribbon.
- Open Library search and manual add, plus public Google Play Books links. No Google Books API key is needed.
- Five themes share one reading-room layout: Vintage Study (dark espresso and champagne gold), Clean & Modern, Botanical Conservatory, Midnight Lounge and **AMOLED Night Sky** (pure black with stars only, no moon).
- The book screen shows a 3D cover on a halo, then a reading dossier: the spoiler-free story, your reading fit, and a ratings desk with reader ratings and notes from the catalogue or Google Books / Open Library. No critic reviews are shown. On an unfolded screen the dossier sits in a second column.
- The round button at the top right opens the menu: theme, Blind Date, Year in Books, bookplates, Taste match, lighting, Daily notifications, Pip's letters and Backup & restore.
- Local autosave, plus backups and restores from menu › **Backup & restore** (see below).

## New in v2.4

- **Quote of the Open:** a quote from a famous book each time you open the app, never repeated until you have seen them all. Phone: a quiet line at the top of For You (tap to open, ✕ to hide it for now). Unfolded: in the footer. The open card has **Share**.
- **Reading Desk:** in a Bookshelf book's details tap **Start reading**. The desk sits at the top of the Bookshelf tab (tap the strip to open it) and a **Continue reading** card appears at the top of For You. Set your page with the stepper or by typing; see the ribbon bookmark, % done, time left (estimated at 40 pages an hour until your own pace is learned from timed sittings) and this week's reading streak as wax seals. **Finished!** opens the Verdict.
- **Highlights journal:** save your own lines (with an optional page) from the desk or the book details. Tap a line to edit or delete it. Leafwhirl never writes these for you.
- **Blind Date with a Book:** the 🎁 Blind Date chip wraps every card in kraft paper; with it off, about one card in six still arrives wrapped (never two in a row). The tag shows only the genre, pace, moods, page count and the start of the spoiler-free premise. Want to Read or **Unwrap** tears the paper open.
- **Page-curl swipe** on Vintage Study and Botanical Conservatory (other themes keep the slide).
- **Daily mood check-in:** on the first open of each day, pick Cosy, Restless, Curious, Focused, Heartbroken or Surprise me to tune For You (or tap Not now).
- **More shelves for you** under the deck: Because you loved…, Short reads for a busy week, Finish the series and Wildcards (only rows with at least three books; muted items never appear).
- **Find on Google Play Books** wherever a book's details show (searches by ISBN when known, else title and author).
- **Cover-tinted details** and **open the book:** book details pick up the cover's colour; tap the cover to open the hardback and read the premise inside.
- Backups now include your page, reading log and highlights. Older backups restore with these empty.

## New in v2.5

- **Reading sky:** on the Reading DNA tab, every book you've read and rated is a star (brighter, bigger = loved more); lines join books of the same genre into a constellation, labelled plainly ("Thrillers · 7 books") with a poetic name beneath. Pinch to zoom in and see the book titles, tap a star to see its book; a short "How to read your sky" guide shows once (reopen it with **?**). **Share** makes a picture of your sky.
- **Year in Books:** a swipeable story of the current year: books finished or marked read, pages turned, minutes timed at the desk, top genre, longest streak, longest and quickest book, the books you loved, and a line from your own highlights. The last card has **Share my year**. Open it from the Reading DNA card, the strip at the top of the Bookshelf, or the menu. Books rated before v2.5 have no finish date, so they are listed as undated rather than counted in the year.
- **Leafwhirl bookplates:** engraved bookplates with wax seals and a LEAFWHIRL banner for milestones (first book, 5/10/25/50/100 books, 1,000/5,000/10,000 pages, 3/7/30/100-day streaks, first and 10 highlights, first Blind Date unwrapped, first Daily Serial finished, first Didn't Finish, 5 genres, first Hooked!), one for each new genre read, one for each room you read in, and a seasonal plate (monsoon, Diwali lamps, winter, spring blossom…) for every week with at least a page read. New plates slide out of an envelope the next time the app opens (several at once become one combined reveal); the collection (Reading DNA, Bookshelf strip or menu) shows locked ones as faint debossed outlines with a hint.
- **Home-screen widget "Tonight's pick":** long-press your home screen → Widgets → Leafwhirl. It shows the current top pick and why it was picked; tap to open the app. It stays secret while Blind Date is on.
- **Taste match:** menu → Taste match (or the Reading DNA card). Share your code (PS1-…) or QR; paste a friend's code or **Scan QR** (Google's scanner, no camera permission). You see a match %, shared loves, where you differ and three books from your own deck/shelf you could both enjoy. The code holds only learned leanings, never titles or names. Save friends with a nickname.
- **Lighting by time of day:** a faint rose-gold dawn, clear day, amber golden hour and a warmer night vignette. Toggle in the menu (on by default).
- **Gentle daily reminder:** menu → Daily reading reminder. Off by default; pick a time (21:00 suggested), see a preview, save. Android 13+ asks for notification permission only when you turn it on. One notification a day at most, rescheduled after a reboot.
- **Blind Date** now has its own gift-wrapped card at the top of For You, and a menu entry.
- Backups now include finish dates, earned bookplates, saved friends' codes, reminder and lighting settings. Older backups still restore (this phone's bookplates, friends and settings are kept).

## New in v2.6 — living rooms

- **Six new rooms:** The Grand Library, The Enchanted Archive, Monsoon Haveli, Paris Bookshop, Scriptorium and Art Deco Salon join Vintage Study and Botanical Conservatory as painted rooms. Each has a day and a night painting and palette.
- **Rooms that move:** the painting breathes (a slow camera drift that also follows phone tilt), window light sways with dust floating in it, and every flame and lamp flickers. Each room has its own life: floating candles, gliding books and shooting stars in the Enchanted Archive; rain, ripples, drips and distant lightning in the Haveli; fireflies at night and butterflies by day in the conservatory; string lights, river shimmer and coffee steam in Paris; candle smoke and ink glints in the Scriptorium; a gleam across the gold sunburst in the Art Deco Salon; a turning record in the Vintage Study; banker's lamps in the Grand Library.
- **Pull-chain brass lamp:** in a painted room, pull the lamp's chain (top right) or tap it. Light washes out from the lamp and the room switches between day and night. Menu → **Follow time of day** goes back to automatic: night from 7 pm to 6 am.
- **The Corridor:** menu → **Change room** opens a corridor of doors. Swipe along, then tap a door: it swings open and you step into the room. A one-time banner points the way.
- **Details:** covers have a gold-foil sheen that moves when you tilt the phone. A silk ribbon hangs from the book you're reading, on the desk and on the shelf, and sways when you scroll or tilt. Painted rooms add paper grain, an ink-bleed effect on headings and deckled edges on the quote card. Empty screens show a cat asleep on a shelf (an owl in the Enchanted Archive). A flipbook replaces the spinners, and an hourglass appears on long waits.
- **Festivals & seasons** (menu → **Festival decorations**, on by default): Diwali diyas, Holi colour, Eid lanterns, Christmas lights, New Year confetti, monsoon rain on the glass, winter frost and autumn leaves, chosen by your phone's date. The Diwali, Holi and Eid dates for 2026–2035 were checked against timeanddate.com and drikpanchang.com.
- **Calm motion** (menu, off by default): still light with no particles, sway or foil motion. It also switches on automatically when Android's animations are turned off.
- Backups include the new settings: room lighting, festival decorations, calm motion and the Corridor hint.
- The swipe card does a real page curl in every painted room, and a swiped book lands on the Bookshelf.

## New in v2.7 — The Morning Edition

- **The Morning Edition:** the first time you open Leafwhirl each day, a calm front page appears: the masthead with today's date and the day's quote (it still never repeats), **Today's serial** (a five-minute instalment of a public-domain classic), **Today's story** (a complete public-domain short story), the **Book Pharmacy**, **Start a focus session**, **Schedule 20 minutes** and your reading speed. **Open my library** or Back closes it. You can open it again from the menu or from the slim card at the top of For You. To turn the daily greeting off, untick menu → **Open with the Morning Edition** (it's on by default).
- **Focus Session** (menu, or the Morning Edition): a quiet full-screen timer for 15, 25 or 45 minutes, or open-ended. It keeps the screen on. If you want Do Not Disturb, Leafwhirl asks once for Android's Do Not Disturb access. Your usual setting always returns when the session ends. At the end, the minutes go into the Reading Desk log for the book you're reading, and you can note the pages you read. With no book on the desk, the minutes still count as a reading day.
- **Read page one:** when Google Books has a free preview of a book, a quiet **Read page one** link appears under the Play Books and Amazon buttons. Only books found through Google Books search can show it.
- **Your time on cards:** a book with a known page count shows an estimate like "≈ 7 h 40 m for you · 16 evenings of 30 min". The estimate starts from an average speed of 238 words a minute. It then learns your speed from Morning Edition reading and from focus sessions where you noted pages.
- **Lock Screen Line** (menu, off by default): puts the day's quote on your lock screen, drawn in your room's colours. It updates on your first open of the day and from a quiet daily alarm that sends no notification. Some phones don't let apps change the lock screen; if yours doesn't, Leafwhirl tells you once. Turning it off makes the lock screen match your home-screen wallpaper again.
- **3 min read tile:** menu → **Add '3 min read' to quick settings**. On Android 13 and later, the phone asks you to confirm; on older phones, you add it in the quick settings editor. Tap the tile to open a short Book Pharmacy story (two to three minutes).
- **Book Pharmacy feelings (v2.9.0):** 16 feelings and 101 stories. New: **Just woke up** (shown first), **Uncertain**, **Doubting myself**, **Burnt out**, **Before a big day** and **Missing home**, each with six or seven stories and two books for later.
- **Book Pharmacy "Yes, thanks":** after a story, a six-second full-screen nature scene matched to the feeling you came in with (a lotus pond, a moonlit meadow, birds coming home, a peacock opening its tail…; new in v2.9.0: curtains opening on a sunrise, mist lifting off a valley towards a lighthouse, a seedling growing into a tree in flower under one star, a hammock in dappled shade after rain, a hawk rising as the sun crests a peak, and a little home at dusk with a diya on the step; new in v3.0.0 for the new feelings: rain clearing to a double rainbow over a park bench, stars gathering into a compass rose, a rose and a sunflower blooming side by side, a paper boat drifting out at sunset, a family home lighting its windows one by one, lanterns rising from a riverside ghat, golden leaves lifting like confetti under a sunburst, and a seed sprouting at dawn as a skein of birds flies in) says "You can come here anytime you want.", with a soft chime that stays silent when the phone is on silent or vibrate. Tap anywhere to skip. With calm motion on, it is a still, slowly opening bloom.
- **Reading appointment:** **Schedule 20 minutes** opens your calendar app with a 20-minute "Reading time · Leafwhirl" slot at the next half hour. Leafwhirl doesn't need calendar permission.
- **One notification a day:** the daily reminder (off by default) is still Leafwhirl's only notification. It now carries today's edition headline, and tapping it opens the Morning Edition.
- Backups now include the Morning Edition settings, your learned reading speed, Lock Screen Line, focus minutes and the Morning Edition's own progress (serial place and story and pharmacy history).

## New in v2.8.1 — rooms

- **The Castle Library:** a new painted room in an old castle school, with floating candles that bob and flicker, an owl that glides past the high windows now and then, dust in the window light by day and candlelit dust at night, and a book on a high shelf that sometimes nudges itself. Its door in the Corridor is gothic, with iron straps and candlelight, and it carries a **New room** tag.
- **More of each room shows:** the reading page over the painting is now light in the middle, and only the top and bottom bars get a real wash. Cards are slightly see-through, with a soft shadow in the room's colour. Body text has a faint halo, so it stays sharp over the painting.
- **Depth:** the painting moves slowly as you scroll and as you tilt the phone, and a soft out-of-focus foreground moves faster in front of it: leaves in the conservatory, rain beads on the glass in the haveli, a stone arch in the Scriptorium and the castle, candle glow in the Enchanted Archive, and dark column edges in the Grand Library.
- **Livelier rooms:** sheets of rain and a swaying lantern in the haveli; street lamps and people walking along the quay outside the Paris window; a ceiling-fan shadow and a fountain in the Art Deco Salon; a page that turns on the Scriptorium desk; firelight and a clock pendulum's glint in the Vintage Study; falling petals in the conservatory; glowing motes in the Enchanted Archive; and window light moving across the Grand Library tables.
- **Each room has its own look:** cards, buttons and section labels match the room, for example stitched leather in the Vintage Study, brass plaques in the Grand Library, jali corners in the haveli, a striped awning in Paris, an illuminated capital in the Scriptorium, double gold rules in the Art Deco Salon and a stone arch with a candle-gold rule in the castle.
- **Day and night fade:** with **Follow time of day**, the room fades from day to night over about 45 minutes around 7 pm, and back from night to day around 6 am. The lamp chain fades between the two in about a second.
- **AMOLED Night Sky has been retired.** If you were using it, Leafwhirl opens in Midnight Lounge, and backups that use it restore to Midnight Lounge. Clean & Modern and Midnight Lounge stay plain, with no painting.
- **Calm motion** keeps everything still: no parallax, foreground motion or room animation.

## Local backup / restore

Open the top-right menu and choose **Backup & restore** (v3.6.4). Backups live in **Internal storage › Backups › Leafwhirl**
(`/storage/emulated/0/Backups/Leafwhirl/`) as `Leafwhirl-backup-yyyy-MM-dd-HHmmss.lwb`, where they stay even if the app is
removed. No system file or folder picker is used anywhere (it could open the Work profile). The screen has, in order:
- **Status line**: "Last backup: Today, 4:20 pm · Backups/Leafwhirl", or "No backups yet".
- **Allow access** (once): Android 11+ opens "All files access" for Leafwhirl; Android 8–10 ask for the storage permission.
  The card goes away once allowed or after **Not now** (then a small "Allow access" stays on this screen only). Without
  access, backups are saved in **Documents/Backups/Leafwhirl** instead (Android 10+), and the screen says so in one line.
- **Quick save**: one tap, no dialog; the status line names the file and folder. (Also the Reading DNA tab's **Save Local Backup**.)
- **Restore latest** and **All backups**: an in-app list, newest first, with a **Latest** tag, the date in words, the size and
  what's inside ("86 books · 41 rated"). It looks in Backups/Leafwhirl, Backups, Documents/Backups/Leafwhirl, Download,
  Download/Leafwhirl, Documents, Documents/Leafwhirl, Leafwhirl and the top of Internal storage (and one folder below
  Download, Documents and Backups), and recognises a backup by what is inside, whatever it is called: any .lwb, and any
  .json, .txt or extension-less file whose first lines are a Leafwhirl or PageSwipe backup. Protected files say "Locked ·
  enter password to see"; damaged files are greyed out with the reason (tap one to see it in full).
- **When I save**: **Replace previous backup** (default: the new file is written and checked, then older
  `Leafwhirl-backup-….lwb` files in that folder are deleted; from 3.6.5 older-format `.leafwhirl.json` backups and any
  other file are always kept), **Keep a new copy each time**, or **Ask each time**.
- **Auto backup** (on by default): once a day and about two minutes after a big change (a library import, a Merge restore, 25
  shelf edits), silent unless it fails. Keeps the newest **7 / 14 / 30** (default 14) `.lwb` backups; older-format
  backups are never trimmed.
- **Protect backups with a password** (off by default): PBKDF2 + AES-GCM, files start with `LEAFWHIRL1`. The password is never stored
  as text; it is kept encrypted by a key in this phone's Android Keystore so auto backups can protect files too.
- **Clean up old backups**: tick files (with sizes) or "Keep newest N", then **Delete ticked**. Only Backups/Leafwhirl
  and the fallback folder are listed. "Keep newest N" ticks only `.lwb` backups; an older-format `.leafwhirl.json`
  backup is deleted only if you tick it yourself.
- **Share a copy**: the Android share sheet (Drive, email, a chat…).
- **Import a file**: the same places and the same content check, plus a **Show every .json file** switch that lists every
  .json and .txt file there, so an old backup can be picked by name even if the check misses it.
- **Open with… / Share → Leafwhirl**: any file type from any app (a Files app may send a .json as JSON, text or "any
  type"); only what is inside decides. A file that isn't a backup, or can't be read, gets one plain line saying why.
- **Backup diagnostics** (link at the bottom): the last 50 backup events, with no book titles, file names or passwords.

Every restore (the list, Restore latest, Import a file, Open with… Leafwhirl, Share → Leafwhirl, and the first-run
"Restore your latest backup?") ends in one confirm card: what's inside, the password if the file is protected, and
**Replace everything** or **Merge** (the newest version of each book wins; books removed on either phone stay removed).
Every file is written as a hidden `.part` file, synced, renamed, then read back and fully checked (book and rated counts);
a file that fails is deleted and older backups are kept. Older backups still restore: `.leafwhirl.json` (3.6.2–3.6.3),
`Leafwhirl-Backup-*.json` (3.6.1), `Leafwhirl-ReadingProfile-Backup.json` and `PageSwipe-ReadingProfile-Backup.json`.

The backup settings belong to this phone and are never in a backup or changed by a restore. The backup includes your books, reactions and ratings (including how often you skipped each book), what you are reading (page, reading log and highlights), finish dates, bookplates, saved friends' taste codes, reminder and lighting settings, selected genres, theme, Reading DNA baseline, any turn-offs you unmuted, and (from v3.6.4) Pip's letters and your notes to future you. Live DNA is recalculated on restore.

**Google Play note:** "All files access" (MANAGE_EXTERNAL_STORAGE) is fine for a sideloaded app, but Google Play only
allows it for a few kinds of apps (file managers, backup apps and the like) and asks for a declaration. A Play release
may have to drop it and use the Documents/Backups/Leafwhirl fallback only.

Android automatic/cloud app backup is disabled. Backups saved by the V1 test build are not guaranteed to restore into V2.

## Honest metadata and test limitations

- Curated summaries and pacing/chapter tags are editorial; live catalog pacing stays unknown. Page counts vary by edition. Recommendation percentages are heuristic scores, not probabilities.
- Catalog pagination is not an endless guarantee: providers can fail, exhaust results or change ordering. Errors are visible; no saved/read/passed title is silently recycled.
- This is not an ebook reader and does not contain full copyrighted books or verified late-act spoiler notes.
- Actual native visual parity, hinge behavior and Android file permissions require device testing.

## First-device test checklist

1. Check the first screen opens to the deck quickly, with no list-style setup screen.
2. Open menu → Change room and visit every room, including the new Castle Library; pull the lamp chain in each.
3. Swipe each direction and use Already Read; rate with all four ratings.
4. Open Matchmaker, change pace and genre, and tap **Show me another pick**.
5. Tap the cover to open the book like a real hardback, and share the Reading DNA card.
6. Open Bookshelf (The Library) and check saved books appear as spines. Tap a spine and a plaque, try Curate, and switch to the list view.
7. Close the app fully and reopen it a few times: a different book quote greets you each time (top of For You on a phone, bottom-left footer when unfolded). Tap it to open the card and try Share.
8. Quick save a backup (menu › Backup & restore), change something, restore it and compare.
9. Rotate the phone and, if you have one, unfold a foldable; check nothing is hidden behind controls.

## Build configuration

GitHub Actions installs Java 17, Android API 35 and Gradle 8.9, then runs:

```text
gradle --no-daemon --stacktrace testDebugUnitTest lintDebug assembleDebug
```

The Android setup action requests only `platform-tools`. Requesting the obsolete `tools` package caused an earlier `Failed to find package 'tools'` failure, so do not add it back.

AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01; minSdk 26, compile/targetSdk 35. This project uses a pinned Gradle installation, not a Gradle wrapper. For local builds, install those tools and set `ANDROID_HOME`.

V2 currently has no unit tests, so the test step checks only that the project compiles. Lint reports warnings without failing the build (`lint { abortOnError = false }`), so a green run confirms compilation, not device behaviour.
