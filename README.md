# PageSwipe V2 - Android app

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
7. Upload the extracted contents, **not the ZIP and not an enclosing PageSwipe folder**. The repository root must contain `app/build.gradle.kts` and `.github/workflows/build-android-apk.yml`.
8. Under **Commit changes**, enter `Add PageSwipe V2 Android app`. Commit directly to **main**, then click **Commit changes**.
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
4. Open **PageSwipe**. The deck opens straight away with a local starter set. You can optionally pick genres from the For You screen. Open Library titles load in the background; keep internet available for them.
5. Swipe left/right or use **Already Read**. Ratings feed your Reading DNA, and Matchmaker offers one pick at a time.
6. After installing, disable the temporary unknown-apps permission if you no longer need it.

This APK is debug-signed for personal testing, not a Play Store release. GitHub debug keys may change across runs. If updating fails, **export a local JSON backup before uninstalling**, reinstall, then restore. Never upload signing keys, passwords or tokens.

## Included V2 features

- Nine genres: Fiction & Magic, Thrillers & Twists, Emotional & Historical, Leadership & Mind, Sci-Fi & Big Ideas, Fiction, Self-Help, Psychology and Mentalism.
- The deck opens immediately from a local curated catalogue. Open Library titles load in the background, so the first screen is never blocked by the network.
- Left swipe / Not interested, centre **Already Read**, right swipe / Want to Read.
- Four read ratings: **Hooked!**, **Worth It!**, **Too Slow for Me!**, **Didn't Finish**. Rating opens **The Verdict**: press one of four wax seals, then tap **Seal the verdict**. Tap a seal again to undo it. For Didn't Finish, drag the ribbon bookmark along the page edge to where you stopped (5–85%, with the approximate page shown).
- Matchmaker: one unrated pick at a time, filtered by pace (Slow Burn, Fast, Breakneck) and genre or "Surprise me". Books with unknown pacing are never picked here.
- Series-aware picks, the Ex Libris card, and the 3D cover flip are kept from the 14.0-Studio build.
- The focus timer was removed. The rain sound has been replaced by **Jazz Café music**: an original lo-fi jazz loop generated on your phone, with no audio file bundled. The first time it plays, it takes a few seconds to warm up. You can also choose **My own track…** to loop any audio file from your device. Music is off on first launch and remembers your last choice afterwards. It pauses when the app goes to the background and resumes when you return.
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
- The round button at the top right opens the menu: theme, music (Jazz Café on/off, or My own track…), Save backup and Restore backup.
- Local autosave and JSON backup/restore.

## Local backup / restore

Open the top-right menu and choose **Save backup** (also on the Reading DNA tab as **Save Local Backup**) to save a JSON file to a folder on your device. Choose **Restore backup** to load a saved file. The backup includes your books, reactions and ratings (including how often you skipped each book), selected genres, theme, Reading DNA baseline and any turn-offs you unmuted. Live DNA is recalculated on restore.

Android automatic/cloud app backup is disabled. Backups saved by the V1 test build are not guaranteed to restore into V2.

## Honest metadata and test limitations

- Curated summaries and pacing/chapter tags are editorial; live catalog pacing stays unknown. Page counts vary by edition. Recommendation percentages are heuristic scores, not probabilities.
- Catalog pagination is not an endless guarantee: providers can fail, exhaust results or change ordering. Errors are visible; no saved/read/passed title is silently recycled.
- This is not an ebook reader and does not contain full copyrighted books or verified late-act spoiler notes.
- Actual native visual parity, hinge behavior, Android file permissions and audio require device testing.

## First-device test checklist

1. Check the first screen opens to the deck quickly, with no list-style setup screen.
2. Try all five themes from the top-right menu, including AMOLED Night Sky (stars only, no moon).
3. Swipe each direction and use Already Read; rate with all four ratings.
4. Open Matchmaker, change pace and genre, and tap **Show me another pick**.
5. Tap the cover to flip it in 3D, and open the Ex Libris card.
6. Open Bookshelf (The Library) and check saved books appear as spines. Tap a spine and a plaque, try Curate, and switch to the list view.
7. Turn on Jazz Café music from the top-right menu: you should see "Warming up the jazz café…" and then hear the music. Leave the app and return. Then try My own track….
8. Save a JSON backup, change something, restore it and compare.
9. Rotate the phone and, if you have one, unfold a foldable; check nothing is hidden behind controls.

## Build configuration

GitHub Actions installs Java 17, Android API 35 and Gradle 8.9, then runs:

```text
gradle --no-daemon --stacktrace testDebugUnitTest lintDebug assembleDebug
```

The Android setup action requests only `platform-tools`. Requesting the obsolete `tools` package caused an earlier `Failed to find package 'tools'` failure, so do not add it back.

AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01; minSdk 26, compile/targetSdk 35. This project uses a pinned Gradle installation, not a Gradle wrapper. For local builds, install those tools and set `ANDROID_HOME`.

V2 currently has no unit tests, so the test step checks only that the project compiles. Lint reports warnings without failing the build (`lint { abortOnError = false }`), so a green run confirms compilation, not device behaviour.
