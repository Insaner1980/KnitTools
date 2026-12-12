# KnitTools Screenshot Review, Round 3: Data Fix List

Audience: Codex. Author of the review: Claude, on behalf of the project owner.
Reviewed set: `screenshots/pixel-9-julkaisukuvat-2026-12-04-kierros-2` (124 screens, 12 locales, light and dark).

All the ground rules from `KnitTools Screenshot Review 2026-12-04 - Closed Testing Fix List.md` (section 0) still apply. The most important ones:

- No commit, push or PR unless the owner explicitly asks. Never push to `main`. Commit messages and code comments are in Finnish.
- Never edit screenshot images directly. Fix the data on the capture device, then recapture.
- No Pro or purchase bypasses in `main` source. Demo data changes belong in `src/debugShared` only.

The owner has made every decision this round needs. **Do not ask the owner anything; just do it.** The NordVPN key icon is gone; do not change any VPN setting.

---

## Status

Round 2 worked. Every app fix is visible and correct, the status bar key icon is gone, and the continue card and gauge fit in every locale that was checked. What remains are six data and capture problems. All of them are in demo or capture-device data, not in the app's production code.

---

## Part 1: Data fixes

For each item, fix **both**:

1. **The capture device data**, which was edited by hand during round 2 and no longer matches a fresh seed. For example, "Sunrise Baby Blanket" was renamed "Patchwork Blanket" and has real photos. Keep those hand edits. Do **not** wipe and reseed the device. A safe method:
   - Use only the dedicated debug installation. Stop all writers, run `PRAGMA wal_checkpoint(TRUNCATE)` through its debug database connection and require a successful checkpoint with no busy readers. Close all connections and stop the app. Keep it stopped throughout the transfer. If any journal, WAL or SHM file remains, stop and resolve it through SQLite before continuing.
   - In a Bash shell with binary redirection, set `pkg` to the debug package and `db` to the database filename. In an empty local folder, run `adb exec-out run-as "$pkg" cat "databases/$db" > original.db`. Compare SHA-256 hashes with the device file. Preserve this backup and edit a copy named `edited.db` with SQLite.
   - Commit the edits, checkpoint again, require `PRAGMA integrity_check` to return `ok` and close SQLite. Confirm there are no sidecar files locally or on the device and the device database still matches the backup.
   - Check that the staging filename is unused. Run `adb shell -T run-as "$pkg" tee "databases/$db.new" < edited.db > /dev/null` and verify the staged SHA-256 against the edited copy. Only if every check passed, run `adb shell run-as "$pkg" mv "databases/$db.new" "databases/$db"` and restart the debug app. Verify the edits and the preserved hand-made data.

2. **`app/src/debugShared/kotlin/com/finnvek/knittools/data/local/DebugDemoDataSeeder.kt`**, so that a fresh demo seed does not reproduce the problem. The seeder does not need to reproduce the hand-made Patchwork Blanket state. It only needs to avoid the same defects.

### 1.1 Every demo session must store its counter unit

**Problem.** Since Room v31, a session stores the counter unit it was recorded in (`SessionEntity.counterUnit`, written through `encodeSessionUnit()`). A session without a unit shows only numbers. All demo sessions were created before or without this, so they show no unit. Only the sessions Codex recorded in round 2 have one. The result is mixed:

- `15-session-history`: the first row reads "Row 101 → 108", but the four older rows read "79 → 86", "72 → 79" and so on.
- `54-insights-details`: Moss Stitch Cowl reads "+4 rounds", but every other project reads a bare "+35", "+24", "+16", "+9" or "+8".

The app logic is correct: old real-user sessions without a unit should stay unit-less. The demo data is what is wrong.

**What to do.**

- On the device, set `counterUnit` on every session that has none. Use the value that `encodeSessionUnit()` produces for that project's current main counter label. Produce it the same way the app does; do not hand-write a format.
  - Forest Cardigan: Rows
  - Sunday Socks: Rows
  - Linen Market Bag: Rounds
  - Patchwork Blanket: Rows
  - Cable Beanie: Rows (its counter shows "Row 96 / 96")
  - Moss Stitch Cowl: Rounds
- In `DebugDemoDataSeeder.seedSessions`, set `counterUnit` on every `SessionEntity` from the owning project's label, through the same encoder. Do not duplicate the encoding logic.
- Expected result:
  - `15` shows "Row … → …" on every row;
  - `54` shows "+35 rows", "+16 rows", "+9 rounds" and so on for every project;
  - Insights shows a project's change with a unit wherever every session of that project in the range shares the same saved unit, as the project rule in `CLAUDE.md` requires.

### 1.2 Cable Beanie is completed but has no completion event

**Problem.** `51`–`54` say "Project completions: 1 completion" and list only Patchwork Blanket. Cable Beanie is also completed (`09f`, and the Completed section of `01`). Insights counts completions from the `project_completions` table (`ProjectCompletionEntity`, `CounterProjectDao.insertCompletion`, `buildInsightsCompletions`). The seeder sets `isCompleted = true` and `completedAt` on Cable Beanie but never inserts a completion event. Patchwork Blanket has one only because it was completed through the app UI.

**What to do.**

- On the device, insert one `project_completions` row for Cable Beanie: `projectId` = its id, `completedAt` = its `completedAt` value, `zoneId` = `Europe/Helsinki`.
- In the seeder, insert a `ProjectCompletionEntity` for every project it seeds as completed, with the same `completedAt`. Use the DAO, not raw SQL.
- Expected result: "2 completions" in All time, listing Patchwork Blanket (Dec 4) and Cable Beanie (its date).

### 1.3 Patchwork Blanket needs a believable work history

**Problem.**

- `91-project-completed` ("Bound off!") says "Time worked 2h 28min" for a whole 132-row blanket started on Sep 3. That reads as test data, and this is meant to be a marketing shot.
- Insights (`54`) says Patchwork Blanket was "Last worked 1mo ago", although it was finished on Dec 4.
- Its three sessions (rows 104 → 128) are leftovers from the old Sunrise Baby Blanket.

**What to do (device data).**

- Replace the blanket's sessions with a realistic history. Use 12–20 sessions spread unevenly between Sep 3 and Dec 4, 2026, at plausible evening and weekend times (Europe/Helsinki). Each lasts 35–110 minutes.
- Aim for a total time of about 18–25 hours.
- The rows must be continuous and run from 0 to 132: each session's `startRow` is the previous session's `endRow`, and `rowsWorked = endRow - startRow`.
- Store the unit on every session, as in 1.1.
- The last session ends on Dec 4, 2026, before the completion time. Set the completion event and the project's `completedAt` to a few minutes after that session ends.
- Keep the counter history consistent: no counter history entry may contradict these sessions. If entries exist for the blanket, they must fall inside or between the sessions with matching values.
- Check that this does not break other numbers already in the screenshots. The streak, "Active N of M days" and the week-by-week chart may change; that is expected and fine.
- Expected result:
  - "Bound off!" shows a time in the 18–25 h range, "Final count 132 rows", "Started Sep 3, 2026" and "Finished Dec 4, 2026";
  - Insights shows the blanket as "Last worked" on Dec 4 ("today" or "2d ago", depending on the capture date);
  - "All time" may now start in September.

No seeder change is needed for 1.3, because the seeder's blanket is a different project. Do keep the seeder's own blanket sessions continuous after 1.1.

### 1.4 Patchwork DK yarn card

**Problem.** `36-my-yarn` shows "Patchwork DK, DK, 1 skein, Assorted colours" with an "In use" pill but no "For …" project line. It is not linked to any project, and one skein is not enough for a blanket.

**What to do (device data).**

- Link the Patchwork DK yarn card to Patchwork Blanket.
- Set its quantity to 12 skeins.
- Set its status to Finished, because the blanket is done.
- Keep the blanket's project yarn note ("Patchwork DK, Assorted colours") and make sure it points to this card, so the project's Yarn sheet shows one usage summary, as the app's rule requires.
- Expected result in `36`: the card reads "DK, 12 skeins, Assorted colours, For Patchwork Blanket", with the Finished state shown the way the app shows it.

### 1.5 Photo timestamps

**Problem.** Both blanket photos are dated "Dec 4, 2026, 12:00 PM" (`40b`, `40c`). Two photos at exactly noon look generated.

**What to do.** Give them distinct, natural times after the completion time from 1.3, for example 3:12 PM and 3:16 PM. "Finished blanket" comes first and "Patchwork detail" second. Change only the stored timestamp; keep the images and captions.

---

## Part 2: Capture fix

### 2.1 Silent-notifications icon in `01-projects`

**Problem.** The `en/light/01-projects.png` status bar shows a crossed-out bell left of the wifi icon. No other screen shows it.

**What to do.**

- Before recapturing, hide it: turn off Do Not Disturb or silent mode, or use SystemUI demo mode with notifications and status icons hidden.
- Then check **every** final PNG programmatically. Crop the status bar to the left of the wifi icon in every locale and theme, and compare it with a clean reference. Flag any screen with an extra icon.
- Recapture every flagged screen.

---

## Part 3: What to recapture

Recapture these in **all 12 locales and both themes**, after all of Part 1 is done, from one consistent data state:

| Screens | Reason |
| --- | --- |
| `01-projects` | 2.1 (and any other screen the status bar scan flags) |
| `09f-completed-project` | 1.2 |
| `09g-patchwork-blanket` | 1.3 |
| `15-session-history` | 1.1 |
| `18a-project-photos`, `40-progress-photos`, `40b-patchwork-blanket-finished`, `40c-patchwork-blanket-detail` | 1.5 |
| `11c-link-project-yarn`, `28a-choose-yarn`, `36-my-yarn` | 1.4 |
| `50-insights` to `54-insights-details` | 1.1, 1.2, 1.3 |
| `91-project-completed` | 1.3 |

Before saving a screen, check that it still matches everything that was already correct in round 2: Forest Cardigan "Row 108 / 164", the Moss Stitch Cowl rounds, the PDF text "five times", and no focused fields.

Save to a **new** folder, `screenshots/pixel-9-julkaisukuvat-<date>-kierros-3`. Keep the round 2 folder unchanged. Copy the round 2 screens that did not change into the new folder, so it is a complete set, and say in the report which files were copied and which were recaptured. Regenerate `index.html` and the check file for the new folder.

After capturing, restore the Pixel's own settings (language, font size, clock format, demo mode, notification and DND state) as in round 2.

---

## Reporting back

When finished, report in Finnish:

- For each item 1.1–1.5 and 2.1: done or not, and how (device data, seeder or both), with the changed files.
- The exact test command(s) and their pass or fail counts. Run at least `./gradlew :app:testDebugUnitTest` if the seeder changed.
- The new values on the key screens: the "Bound off!" time, the completions count, and the `54` project lines.
- Which screens were recaptured and which were copied from round 2.
- What was not checked visually.

Do not commit. Ask the owner whether to commit and to which feature branch.
