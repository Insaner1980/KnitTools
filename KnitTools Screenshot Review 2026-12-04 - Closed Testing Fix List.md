# KnitTools Screenshot Review 2026-12-04: Closed Testing Fix List

Audience: Codex. Author of the review: Claude, on behalf of the project owner.
Source screenshots: `screenshots/pixel-9-julkaisukuvat-2026-12-02/<lang>/<light|dark>/<screen>.png`
(12 locales: da, de, en, es, fi, fr, it, nb, nl, pt, pt-BR, sv; 142 screens per locale and theme; `index.html` in the same folder is a viewer).

The app is about to go to Google Play closed testing. The same screenshots will be used for the Play Store listing and marketing material. This document lists everything found in the review, split into:

- **Part 1: Code and string fixes** that Codex implements in this repository.
- **Part 2: Screenshot retake checklist**, which is data and capture work, not code. Codex should not try to fake or edit screenshots. Report this list back to the owner when the code work is done.
- **Part 3: Items that need an owner decision** before implementation.

Work through Part 1 in the order given. Each item has: what is wrong, where it is seen, where the code is, what to do, and how to verify.

---

## 0. Ground rules (read before touching anything)

These come from the owner's global and project instructions. Breaking them has caused rework before.

1. **No commit, no push, no PR** unless the owner explicitly asks in that conversation. "Fix X" is not permission. When finished, report the changes and ask.
2. **Never push to `main`.** If a push is requested later, it goes to a feature branch. Do not open a PR; the owner opens it so CodeRabbit scans it.
3. **Commit messages and code comments are in Finnish.**
4. **Never use `·`, `•` or ` | ` as a separator** between words, numbers or metadata anywhere: UI, `strings.xml`, any locale, comments, docs. Use layout (separate lines, `Row` with `SpaceBetween`, different weight/colour, own pill), or a comma / parentheses in sentence-like text.
5. **Never add a coloured vertical bar on the left edge** of a card, list row or panel.
6. **All user-visible strings are resources.** Every string change must be applied to all 12 locales: `values`, `values-da`, `values-de`, `values-es`, `values-fi`, `values-fr`, `values-it`, `values-nb`, `values-nl`, `values-pt`, `values-pt-rBR`, `values-sv`. Preserve placeholders and plural quantities. `MissingTranslation` suppression is not allowed. Keys in `strings_onboarding.xml` must keep their Finnish translator-context comment; add one for any new onboarding key. `OnboardingResourcesSourceTest` enforces this.
7. **Finnish terminology:** a knitting pattern is always "ohje", never "kaava". A web-link pattern is "verkko-ohje".
8. **No hardcoded colours or dimensions.** Use `MaterialTheme.colorScheme.*`, `MaterialTheme.knitToolsColors.*` and the existing `*Dimens` objects. No inline `letterSpacing`, `fontSize` or `fontWeight` overrides outside existing exceptions.
9. **No duplicates, one source of truth.** If you need the same formatting in more than one place, extract one shared function and use it everywhere. Delete code that becomes unused in the same change. When renaming or moving, update every caller.
10. **No Pro or purchase bypasses in `main` source.** Test controls live in `src/debugShared` only.
11. Read `CLAUDE.md` and `.claude/rules/ui.md` before UI work. Look for an existing shared component (FormSheet, ToolInputCard, SegmentedToggle and others) before creating new UI.
12. Verify library or API syntax against current docs before using anything new. Do not rely on memory for version numbers.

When done, run the unit tests (`./gradlew :app:testDebugUnitTest`) and report the result honestly, including failures. Do not run `lint-check` or `security-check`; the owner runs those.

---

## Part 1: Code and string fixes

### 1.1 "Counter" / "Count" wording instead of the project's own counter label

**Problem.** Several places describe counter progress with the generic word "Counter" or "Count" instead of the project's main counter label (Rows, Rounds, Repeats or a custom label). Seen as:

- Insights project list: "Counter +28", "Counter +24" (`54-insights-details`, `53-insights-chart`). Same in every locale ("Zähler +28", "Laskuri +28" and so on).
- Session history: "Counter 79 → 86" (`15-session-history`).
- Stop session dialog: "Counter +16" (`95-stop-session`).
- Photo viewer and photo grids: "Count 0" (`40a-yarn-palette`, which accidentally captured the photo viewer).

A knitter reads "Counter +28" as meaningless. It should read like "+28 rows", "Row 79 → 86", "Row 0", or "Round 12" for a project counted in rounds.

**Strings involved** (`app/src/main/res/values/strings.xml`):

- `counter_progress_format` = `Counter %1$+d` (line ~1504)
- `session_row_range` = `Counter %1$d → %2$d` (line ~272)
- `session_row_single` = `Count %1$d` (line ~273)
- `photo_count_label_format` = `Count %d` (line ~929)

**Call sites:**

- `ui/screens/counter/CounterScreen.kt:1643` (`counter_progress_format`, stop-session summary)
- `ui/screens/insights/InsightsSections.kt:429` (`counter_progress_format`)
- `ui/components/SessionItem.kt:51-53` (`session_row_range`, `session_row_single`)
- `ui/screens/counter/PhotoComponents.kt:133`, `ui/screens/counter/PhotoGalleryScreen.kt:391`, `ui/screens/library/AllPhotosScreen.kt:350`, `ui/screens/project/ProjectOverviewSections.kt:315` (`photo_count_label_format`)

**Existing infrastructure to reuse.** The label model already exists:

- `domain/model/MainCounterLabelType.kt` (`ROWS`, `ROUNDS`, `REPEATS`, `CUSTOM`) and `resolvedMainCounterLabelType(...)`
- `domain/calculator/CounterValueFormatter.kt` (`MainCounterCountSlot`, `MainCounterLabelSlot`)
- `ui/components/MainCounterDisplayText.kt`: `mainCounterLabelText`, `mainCounterCountText`, `mainCounterCountTextInline`, `mainCounterProjectCardCountText`

**What to do.**

1. For live project counts, pass the project’s `MainCounterLabelType` and custom label from the ViewModel or UI state. For session history, use the session snapshot. Use the counter unit recorded at session start, including any saved custom label. If the session has no saved unit, display bare numbers such as “79” or “79 → 86”. Never infer the historical unit from the current project label.
2. Format through the existing `MainCounterDisplayText.kt` helpers. Add plural-aware resources per label type where needed, for example "+%d rows", "+%d rounds", "+%d repeats", "Row %1$d → %2$d", "Round %1$d → %2$d". For `CUSTOM`, use the custom label with a neutral pattern such as "%1$s %2$d → %3$d". Look at how `mainCounterCountText` already handles the four types and follow the same pattern. Do not invent a parallel system.
3. If a photo has `rowNumber == 0`, do not show "Row 0" as its caption. Show the photo date instead, or nothing. When `photo.note` exists it already wins at some call sites; make all photo call sites consistent (note first, then the label-aware row text, then nothing).
4. Remove the old generic strings from all 12 locales if nothing uses them any more.
5. Translate the new strings into all 11 other locales with correct plural forms.

**Verify.** Unit tests for the new formatting function (each label type, custom label, singular and plural, zero). Check that Insights, session history, the stop-session dialog and the photo views no longer contain the word "Counter" or "Count" in English.

### 1.2 Yarn colour and colour-number formatting is inconsistent

**Problem.** The same yarn colour is written three different ways:

- "Terracotta, #42" in the yarn picker (`11c-link-project-yarn`, `28a-choose-yarn`)
- "Forest Moss #318" in the project overview and yarn sheet (`09-project-overview`, `11-yarn-usage`)
- "Terracotta, #42, Lot L09" in My Yarn (`36-my-yarn`)

**Code.** Three hand-built joins of `colorName` and `yarn_color_number_short`:

- `ui/components/YarnCardPickerSheet.kt:~63-70`: `joinToString(", ")`
- `ui/screens/counter/CounterViewModel.kt:~739-745`: `joinToString(" ")`
- `ui/screens/library/MyYarnScreen.kt:~618-627`: `joinToString(YARN_CARD_SUMMARY_SEPARATOR)` where the constant is `", "` (line ~82)

**What to do.** Create one shared formatter, for example `yarnColorSummary(colorName, colorNumber, dyeLot = null)`, in a sensible shared place such as next to the `YarnCard` model or in `ui/components`. Use it at all three call sites. Pick one format and apply it everywhere: "Forest Moss #318" (space, no comma between name and number), then ", Lot D24-07" only where the dye lot is shown. Keep the short forms (`yarn_color_number_short`, `yarn_dye_lot_short`); the comment in `MyYarnScreen.kt` explains that long labels wrapped to two lines. Delete the now-unused local joins and the `YARN_CARD_SUMMARY_SEPARATOR` constant if it becomes unused. Remember that `CounterViewModel` uses `context.getString` while the others use `stringResource`; the shared function must work for both. A plain function that takes the already-resolved short strings, or a `Resources`/`Context` overload, is fine.

**Verify.** Unit test for the formatter: name only, number only, both, both plus lot, all blank.

### 1.3 Session recovery dialog uses technical wording

**Problem.** `96-recover-session` shows "Pending counter progress: 16" and the action "Discard pending and stop". A user does not know what "pending" means here.

**Strings:** `work_session_pending_rows_format` (`strings.xml` ~1102), `work_session_discard_pending` (~1107), and their 11 translations.

**What to do.** Rewrite in plain language and make the count label-aware, reusing the 1.1 helper. For example: "Rows counted while away: 16" (or "Rounds …" for a project in rounds), and the action "Discard time away and stop". Keep the same meaning: the progress and time recorded since the last confirmed checkpoint. Check the dialog code to make sure the new text matches what the buttons actually do before you finalise the wording. Update all locales.

### 1.4 English capitalisation is mixed (Title Case and sentence case)

**Problem.** English UI mixes Title Case and sentence case for the same kinds of elements:

- Title Case: "Counter History", "Session History", "Add Web Pattern", "Edit Web Pattern", "Rows per Tap", "Measurements and Gauge", "Increase / Decrease", "Cast On Calculator", "Yarn Estimator", "Saved Patterns", "My Yarn", "Progress Photos", "Needle Sizes", "Size Charts", "Chart Symbols", "New Project", "Add Pattern", "Add Yarn", "Backup & Restore", "How to Use KnitTools", the guide titles ("Count as You Go", "Undo Mistakes"…), the onboarding titles ("Do You Knit or Crochet?", "Tap + for Every Row"…), the Pro sheet titles ("Count Repeats Next to Your Rows"…), "Your Pro Trial Has Ended", "Start Your Next Project".
- Sentence case: "Add counter", "Add reminder", "Create folder", "Select yarn card", "Add yarn to this project", "Create project", "Project details", "Move to folder", "App language", "Review session time", "Review pattern pages", "Save pattern", and the first onboarding title "What will you make with your yarn?" (`journey_welcome_title`, `strings_onboarding.xml` ~431).

**What to do.** Convert all **English** titles, headings, sheet titles, dialog titles, buttons and menu items to **sentence case**, which is the Material 3 recommendation. Keep proper nouns: KnitTools, KnitTools Pro, Ravelry, Google Play, PostHog, Drive, Dropbox, PDF, and "My Yarn" as the feature name. Decide once whether "My Yarn" stays capitalised as a product name and apply it consistently. Section overlines are already uppercased by code (`localizedUppercase`) and are not affected.

Scope: `values/strings.xml`, `values/strings_onboarding.xml` and any other English resource file. Grep for all `<string` values in `values/` that contain two or more capitalised words and review each one. Do not change the other locales; their casing rules differ and they are already reviewed (`config/language-audit/`). If a source test asserts exact English text, update the test.

**Verify.** Report a list of every changed key with old and new text.

### 1.5 Trial-ending dialog title ends with a period

**Problem.** `92-trial-ending`: "3 days of your trial left." is the only dialog title that ends with a period.

**String:** `trial_three_days_left` in `strings_onboarding.xml` (~350), plus all locales.

**What to do.** Remove the trailing period in every locale where the title ends with one. Keep the translator comment.

### 1.6 Spanish continue card wraps "Por completar: 36" to two lines

**Problem.** `es/*/01-projects`: in the "Seguir tejiendo" card the remaining count "Por completar: 36" wraps under the number, which makes the card taller than in every other locale. The same string is long in the project rows ("Por completar: 88").

**String:** `values-es/strings.xml` `counter_target_remaining_format` = `Por completar: %1$s` (~296).

**What to do.** Shorten the Spanish text to a natural short form, for example "Faltan %1$s". Check other Spanish strings that feed the same card and the counter's "Por completar: 78 vueltas" line, and keep them consistent. Then check the same card in pt and pt-BR ("Por fazer: 36") and it ("Rimanenti: 36"), which currently fit but are close.

**Verify.** If there is a screenshot or layout test for this card, run it with `es`. Otherwise state in the report that it was not visually verified.

### 1.7 Repeat chip on the counter wraps its label in six locales

**Problem.** On the counter (`17-counter`, `18-counter-details`, `18m`, `18n`) the "REPEAT [−] 0 [+]" chip fits on one line in en, fi, da, nl, pt and pt-BR. In de ("WIEDERHOLUNG"), es ("REPETICIÓN"), fr ("RÉPÉTITION"), it ("RIPETIZIONI"), nb ("REPETISJON") and sv ("UPPREPNING") the label wraps above the buttons. The chip becomes twice as tall and pushes the big number down. The counter's first view is a documented, measured layout (see `CLAUDE.md`: hero area height measurement), so this matters.

**Code:** `ui/screens/counter/CounterWorkspaceSections.kt:~1095-1140`. The chip is a `FlowRow` constrained by `CounterDimens.CounterRepeatMinWidth` and `CounterDimens.CounterRepeatMaxWidth`, so long labels wrap.

**What to do.** Keep the chip on one line in all 12 locales. Preferred approach: raise `CounterRepeatMaxWidth` enough for the longest label, or let the chip size to its content within the screen width, and keep the label `maxLines = 1`. Do not shrink the font with an inline override (rule 8). If a label still cannot fit on a compact width, a shorter translation is acceptable; check `config/language-audit/<lang>/review.md` for existing decisions before changing translations. Keep the `FlowRow` behaviour only if it is needed for very large font scales, and document why in a Finnish comment.

**Verify.** Check the chip with the longest label (de "WIEDERHOLUNG") at default font scale on a 412 dp wide screen. Make sure the hero height measurement still fits "Lopeta" and "Kumoa" in the first view.

### 1.8 "Add pattern" sheet: saved patterns and actions look identical

**Problem.** `13-add-document`: the sheet lists saved patterns ("Moss Stitch Cowl Pattern", "Harbor Socks", "Woodland Cardigan") and then actions ("Add Web Pattern", "Import from Ravelry", "Import PDF", "Import from Drive or Dropbox", "Choose images", "Take pattern photo") in exactly the same card style. The user cannot tell which rows attach an existing pattern and which start a new import.

**What to do.** Split the sheet into two sections with the existing section overline style, for example "SAVED PATTERNS" (already there) and a second overline such as "ADD NEW". Give the action rows the existing leading-icon row style used elsewhere in the app, if one exists. Look in `ui/components` first; do not create a new row component if `SheetOptionRow` or an equivalent supports an icon. Use the app's own cross-stitch style icons; see the memory note on custom visuals (no generic Material icons where a KnitTools icon exists). New overline text needs all 12 locales.

### 1.9 Progress Photos screen lacks the project name

**Problem.** `18a-project-photos`: the project's photo screen is titled "Progress Photos" with no project name. The Notes editor (`14-notes-editor`) shows the project name as a small subtitle under its title. Opened from a project, the photo screen should do the same. The Library-level "Progress Photos" (`40-progress-photos`, with the "All Projects" filter) is a different screen and stays as is.

**What to do.** Add the same subtitle treatment the Notes editor uses, reusing the same component or style, to the project-scoped photo screen.

### 1.10 Pro gate sheets are text-heavy

**Problem.** Every Pro gate sheet (`94-pro-*`) stacks six text blocks: title, benefit, "already added stays available", "One-time purchase. No subscription.", the price (or the "unavailable" message with Retry), the trial explanation, and "Learn about Pro". Even with the price loaded this is a lot of reading before the button.

**Code:** `ProPriceDetails` is shared by the Pro page, the prompt and the trial-ending notice (see `CLAUDE.md`).

**What to do.** Inside `ProPriceDetails` only, merge "One-time purchase. No subscription." with the price line, so that it reads, for example, "€X.XX one-time purchase. No subscription." with the price emphasised. When the price is unavailable, keep the existing unavailable message and Retry. Do not change the price snapshot or launch-offer logic described in `CLAUDE.md`. Do not remove the free-trial explanation or the content-preservation sentence; both are product requirements. All locales.

**Verify.** Existing Pro price tests still pass. Report how the sheet reads with a price and without one.

### 1.11 Insights: two projects get almost the same colour

**Problem.** `52-insights-project-filter`, `50-insights`: Moss Stitch Cowl and Sunrise Baby Blanket get almost identical brown dots, so the stacked bars and the "where the time went" bar are hard to read.

**What to do.** Find where Insights assigns project colours (search `InsightsSections.kt` and the Insights ViewModel or palette). Make sure consecutive projects get clearly distinct colours from the theme's chart palette in both light and dark themes. Do not hardcode colours; extend the palette in the theme files if needed.

---

## Part 2: Screenshot retake checklist (report back to the owner, do not edit images)

The review found **no project named "test" in any locale**. The demo data is the same in all 12 languages. The following screenshots must still be retaken before they are used in the Play Store or in marketing. Unless noted, each item applies to every locale and both themes.

1. **`33-add-web-pattern`**: the background list shows "Harbor Socks" by "Elli North" with the URL **`example.invalid`**. This is test data. It is visible in de, en, fi and sv; in the other locales the row is partly hidden but still present. Delete or fix that saved pattern on the capture device and retake.
2. **Price missing on all Pro screens:** `62-knittools-pro`, `63-pro-details`, `93-trial-ended` and all 13 `94-pro-*` screens show "The purchase price is unavailable right now" with Retry, or "Price unavailable". Retake after the build is installed from the Play closed-testing track, so that the `knittools_pro` launch offer price loads.
3. **`40a-yarn-palette` is the wrong screen** in every locale. It shows the photo viewer with "Count 0" instead of a yarn palette. Retake the intended screen.
4. **`80a-welcome-welcome`, en/light only**: the whole screen is dimmed because it was captured during a transition. Retake.
5. **The project photo** in `09g-moss-stitch-cowl`, `18a-project-photos`, `40-progress-photos` and `40a`: a plastic bag of yarn with handwritten text, not a knitted item. Replace it with a clear photo of a knitted piece, ideally a moss-stitch cowl, and retake these screens.
6. **`29-ravelry`**: shows Ravelry's real website, logo and other designers' patterns and photos. Do not use it in store or marketing material because of trademark and copyright risk. It can stay for internal review.
7. **`32-saved-patterns`, `34-saved-pattern`, `35-edit-web-pattern`**: real Tin Can Knits pattern names and URLs (Barley Worsted, Flax Worsted, The World's Simplest Mittens, tincanknits.com). For store or marketing material use fictional patterns and designers.
8. **Moss Stitch Cowl counter label**: the project is knitted in the round (its PDF says "Rounds 1–4…"), but its counter says "Row 12 / 48" ("Kerros" in Finnish). On the capture device, set its main counter label to Rounds and retake every screen that shows it (`01-projects`, `09g`, `17`/`18o`, the PDF screens `100`–`109`, and the Pro gate and dialog screens with the project list behind them).
9. **The demo PDF "Moss Stitch Cowl Pattern" contains a counting error.** It says "Rounds 5–44: work the chart ten times", but the chart has 8 rounds, and 40 rounds ÷ 8 = 5 times. Correct the PDF to "five times", or make the chart 4 rounds tall. This file is not in the repository, so the owner must regenerate it. Then retake `100`–`109` and `111`–`113`. (The other numbers check out: 96 sts at 18 sts/10 cm is 53 cm; 48 rounds at 24 rounds/10 cm is 20 cm.)
10. **Status bar is not clean in any shot**: a VPN key, a "0%" notification chip, a green charging battery, and sometimes a do-not-disturb icon. The icons also change between shots. (The key icon comes from NordVPN's Threat Protection, which keeps Android's VPN service running even when the VPN is disconnected; see the Round 2 fix list, Part 2 item 8.) Before retaking, turn off NordVPN Threat Protection, clear notifications, and use Android SystemUI demo mode, for example:
    ```
    adb shell settings put global sysui_demo_allowed 1
    adb shell am broadcast -a com.android.systemui.demo -e command enter
    adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0941
    adb shell am broadcast -a com.android.systemui.demo -e command battery -e level 100 -e plugged false
    adb shell am broadcast -a com.android.systemui.demo -e command network -e wifi show -e level 4
    adb shell am broadcast -a com.android.systemui.demo -e command notifications -e visible false
    ```
    Exit with `-e command exit`. Verify the exact demo-mode commands on the target Android version before relying on them.
11. **`18-counter-details` is scrolled to a different position in each locale.** Use the same scroll position everywhere.
12. **`14-notes-editor`**: the keyboard is open in some locales and closed in others (closed in nl, pt and pt-BR in dark). Pick one.
13. **Tool screens with empty inputs** (`22`–`28`): they show "Enter valid values to see the result" or similar. For store material, fill in example values so a result is visible.
14. **Duplicates.** Use only one of each pair: `21-measurements-gauge` and `24-adjust-pattern-counts` (same state), `42-size-charts` and `42b-women-sizes`, `94-pro-widget` and `94-pro-widgetpin`, `94-pro-patterncamera` and `94-pro-patterngallery` (identical text).
15. **Data changed between shots**: Library shows 4 saved patterns in `30-library` but 3 in `31-library-reference`, and the saved-pattern set behind `33` differs from `32`. Capture the Library screens from one consistent data state.
16. **Onboarding sequence**: `80f-welcome-project` shows an empty form, but `80g-welcome-ready` shows "Forest Cardigan, next up: row 87". Fine as separate marketing shots, but do not place them side by side as a sequence.

Strongest candidates for the store listing once retaken: `01-projects`, `17-counter`, `100-project-pdf` or `108-markup`, `36-my-yarn`, `50-insights`, `80d-welcome-counter`, and one tool screen with a visible result.

---

## Part 3: Needs an owner decision before implementation

Do not implement these without an explicit go-ahead. Ask the owner, then implement only what is approved.

1. **Localised demo data for store screenshots.** All 12 locales show English project, section, yarn and pattern names ("Forest Cardigan", "Right sleeve", "Heel flap", "Natural Cream"). Localised names would look more native on the German, Finnish and other store pages, for example "Metsäneuletakki" and "Sunnuntaisukat". Options: (a) leave as is; (b) localise the `DebugDemoDataSeeder` (`app/src/debugShared/kotlin/com/finnvek/knittools/data/local/DebugDemoDataSeeder.kt`) using debug-only resources, never `main`; (c) the owner creates the data by hand per locale when capturing. The screenshot-only projects (Moss Stitch Cowl and others) are not in the seeder; they were created by hand.
2. **Pro sheet restructuring beyond 1.10.** If the owner wants the gate sheets shorter still, for example by moving the content-preservation sentence under the title or collapsing the trial text into the button label, that is a product copy decision.

---

## Reporting back

When finished, report in Finnish:

- Each Part 1 item: done, partly done (and why) or skipped (and why), with the changed files.
- Test results, with the exact command and pass or fail counts.
- What was not verified visually.
- The Part 2 checklist, unchanged, as a reminder for the owner.
- Any Part 3 questions.

Do not commit. Ask the owner whether to commit and to which feature branch.
