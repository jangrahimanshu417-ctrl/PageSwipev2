# Book Pharmacy story packs

New Book Pharmacy stories can reach the app without an app update. The app checks this folder on the
GitHub Pages site about once a day:

`https://jangrahimanshu417-ctrl.github.io/PageSwipev2/pharmacy/packs/index.json`

Only plain files are downloaded. Nothing about the reader is sent.

## index.json

```json
{"version": 1, "packs": [
  {"id": "pack-2026-12-a", "url": "pack-2026-12-a.json", "stories": 120}
]}
```

- `id`: letters, digits, `.`, `_` or `-` (up to 64 characters). Must be unique.
- `url`: the pack file name in this folder (other sites are ignored). Defaults to `<id>.json`.
- `stories`: how many stories the pack holds (for your reference only).
- Packs listed later count as newer. They win if the app's limit of 5,000 pack stories is reached.

## A pack file

A pack has the same shape as `app/src/main/assets/pharmacy/pharmacy.json` (the `later` lists are not needed):

```json
{
  "anxious": {
    "label": "Anxious",
    "stories": [
      {
        "id": "p2612a-anx-01",
        "title": "A short title",
        "source": "An original story",
        "paragraphs": ["First paragraph.", "Second paragraph.", "Third paragraph."],
        "take": "One sentence to carry.",
        "try": "One small thing to do in two minutes."
      }
    ]
  }
}
```

- Feeling keys: anxious, overwhelmed, restless, sleepless, uncertain, heartbroken, grieving, lonely, homesick,
  rejected, burnout, unmotivated, stuck, lost, doubting, comparing, guilty, angry, family, bigday, woke,
  grateful, proud, hopeful.
- Every story needs `id`, `title`, `paragraphs` (at least 30 words in total), `take` and `try`. `source` is optional.
  Add `"kind": "dose"` for a short pocket dose (70–160 words). Stories that don't meet this are skipped.
- Story ids must be unique across ALL packs and the built-in library. Start them with the pack name
  (for example `p2612a-…`) so they never clash.

## Rules

- **Never change a published pack.** Phones keep the copy they already downloaded. To fix or add stories,
  publish a new pack with a new `id`.
- To withdraw a pack, remove its line from `index.json`. Phones delete it at their next check.
- Keep each pack under 8 MB. Use UTF-8 and check that the JSON is valid before you upload it.

## Monthly packs

- One pack per month, named `pack-YYYY-MM-a` (a second pack in the same month is `-b`). Story ids start with
  `pYYMMa-<feeling>-` (for example `p2612a-angry-01`).
- Append each new pack as a new line at the END of `packs` in `index.json`; never remove the older ones unless
  you want those stories withdrawn from phones.
- Since v3.2.1 the app hands over unread pack stories before anything else and marks them "New arrival".

## Versions and timing (v3.5.2)

- Keep `version` in `index.json` at `1`. From 3.5.2, the app ignores an index with a higher version and keeps the packs it already has.
- A damaged or half-uploaded `index.json` no longer removes anything from phones; they keep their packs and try again later.
- Packs have no unlock date. A pack appears once it is listed in `index.json`, and each phone checks about once a day.
  Upload the January pack on 1 January, and remember that readers west of India are still on 31 December at that moment.
