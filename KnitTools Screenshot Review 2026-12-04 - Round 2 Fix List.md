# KnitTools Screenshot Review 2026-12-04: Round 2 Fix List

Audience: Codex. Author of the review: Claude, on behalf of the project owner.
This is a follow-up to `KnitTools Screenshot Review 2026-12-04 - Closed Testing Fix List.md` (round 1). Read round 1's section 0, "Ground rules", first. All of those rules still apply. The short version:

- No commit, push or PR unless the owner explicitly asks. Never push to `main`. Commit messages and code comments are in Finnish.
- Never use `·`, `•` or ` | ` as separators. No coloured vertical bar on the left edge of cards or rows.
- Every string change goes into all 12 locales (`values`, `-da`, `-de`, `-es`, `-fi`, `-fr`, `-it`, `-nb`, `-nl`, `-pt`, `-pt-rBR`, `-sv`). Keep placeholders and plurals. Onboarding keys keep their Finnish translator comment. No `MissingTranslation` suppression.
- Use theme tokens and `*Dimens`. No inline `fontSize`, `fontWeight` or `letterSpacing` overrides. Reuse shared components. One source of truth. Delete code that becomes dead in the same change.
- Finnish: a pattern is "ohje", never "kaava".

Source screenshots for this round: `screenshots/pixel-9-julkaisukuvat-2026-12-04/<lang>/<light|dark>/<screen>.png` (124 screens per locale and theme). The folder `aiemmat-projektilistat/` holds the previous project-list shots for comparison.

Current state: the round 1 code changes are **uncommitted in the working tree**. Build on them. Do not revert or stash them.

Most of round 1 landed well: the Moss Stitch Cowl counts rounds, the PDF says "five times", the Repeat chip stays on one line in every locale, tool screens show results, "Add pattern" has an "Add new" section, English capitalisation is consistent, and the Progress photos screen shows the project name. This round covers what is still wrong or newly wrong.

The document has two parts:

- **Part 1: Code and string fixes** that Codex implements.
- **Part 2: Screenshot data and capture fixes.** Codex does these on the capture device or emulator if it is producing the screenshots again; otherwise it reports them to the owner. Never edit screenshot images directly.

---

## Part 1: Code and string fixes

### 1.1 Finish round 1 item 1.1: counter wording must use the project's own counter label

**Problem.** Round 1 asked for label-aware text: "+28 rows", "Row 79 → 86", "+16 rounds". Instead the generic word was only reworded:

- `counter_progress_format` = `Counter change %1$+d` (`res/values/strings.xml` ~1505). Seen in Insights (`54-insights-details`: "Counter change +28") and the stop-session dialog (`95-stop-session`: "Counter change +16").
- `session_row_range` = `Counter reading %1$d → %2$d` and `session_row_single` = `Counter reading %1$d` (~273-274). Seen in `15-session-history`.
- `work_session_pending_rows_format` = `Counter change since confirmation %1$+d` (~1102). Seen in `96-recover-session`. This one also lacks the colon that every other line in that dialog has ("Confirmed time: 37min", "Time while away: 10min").

**What to do.** Implement round 1 item 1.1 as written there; the call sites, the existing helpers (`MainCounterLabelType`, `MainCounterCountSlot`, the functions in `ui/components/MainCounterDisplayText.kt`) and the requirements are all listed in round 1. Concretely:

- Insights and the stop-session dialog: "+28 rows", "+16 rounds", "+3 repeats", or "+5 <custom label>". Use plurals.
- Session history. Use the counter unit recorded at session start, including any saved custom label. If the session has no saved unit, display bare numbers such as “79” or “79 → 86”. Never infer the historical unit from the current project label.
- Recovery dialog: "Rows counted while away: 16" (label-aware), with the colon. Keep the explanatory paragraph that was added in round 1 ("Skipping this interval saves only the confirmed time…"); it reads well.
- All 12 locales with correct plural forms. Delete the generic strings once nothing uses them.

**Verify.** Unit tests for each label type, the custom label, singular and plural, and zero. Grep `values/strings.xml` afterwards: the words "Counter change" and "Counter reading" must no longer appear in user-visible strings.

### 1.2 Gauge result headline wraps onto two lines in every locale

**Problem.** In the Measurements and gauge results (`24-adjust-pattern-counts`, `25-measure-gauge`), the big orange headline reads "20 per 10 / centimeters" and "30 per 10 / centimeters", wrapping onto two lines in all 12 locales. In Finnish it reads "20 10 senttimetriä kohti", which is awkward: two numbers in a row.

**Code.** `ui/screens/gauge/GaugePresentation.kt:~288` picks `R.string.measurement_per_10cm` ("per 10 centimeters"; fi "10 senttimetriä kohti") or `measurement_per_4in`, and the result card puts the number and this phrase together in the large result style.

**What to do.** Split the headline into two parts:

- the large value is only the number with its short unit, for example "20 sts" for stitch gauge and "30 rows" for row gauge, using existing plurals if available;
- the basis "per 10 cm" or "per 4 in" goes on its own line below it in the normal body or label style, using the short unit abbreviations the app already uses elsewhere (look for existing `cm` and `in` unit strings before adding new ones).

The same headline component may be used by other results in that screen; apply the change consistently everywhere the gauge is the headline. All locales: the Finnish result should read like "20 s" with "10 cm:llä" or "per 10 cm" beneath it. Check `config/language-audit/fi/review.md` for the preferred Finnish phrasing before choosing.

**Also in the same card:** the overline "ROWS AND HEIGHT" sits directly under the last line of the "STITCHES AND WIDTH" group with no gap (visible in `24` under "Gauge difference +11.1%" and in `25` under "Measured width 12 cm"). Add the same vertical spacing between the two groups that the card uses after the "RESULT" overline. Use an existing spacing token.

**Verify.** Check `25-measure-gauge` and `24-adjust-pattern-counts` layout with en, fi, de and pt at default font scale. The headline must fit on one line.

### 1.3 Continue card: remaining count wraps in pt and pt-BR (and possibly others)

**Problem.** In the projects list continue card (`01-projects`, and every screen that shows the list behind a dialog), pt and pt-BR now show "Por fazer:" on one line and "56" under it, because the row label is longer ("Carreira 108 / 164"). Round 1 shortened only the Spanish string, which fixed es but not the layout. Any locale with a long label and a three-digit count can break the same way.

**Code.** `ui/components/ContinueProjectCard.kt` and `ui/components/ProjectCardText.kt:~15` (`counter_target_remaining_format`). The same string is also used in `ui/screens/counter/CounterWorkspaceSections.kt:~878`.

**What to do.** Fix the layout so the remaining text never wraps inside the number row:

- keep "Row 108 / 164" and the remaining text on one row only when both fit;
- otherwise move the remaining text onto its own line below, aligned with the progress bar, instead of letting it break mid-phrase. A `FlowRow` or a measured layout is fine. The text itself is `maxLines = 1`.

Do not shrink fonts with inline overrides. Do not solve it by shortening more translations. The project list rows ("88 left" on the right of the row) already behave well; keep them as they are.

**Verify.** Check the card in pt, pt-BR, es, it, fr and de with "108 / 164" and with a five-digit target (for example "1208 / 2400"), at default font scale and at 1.3×. Report anything not verified visually.

### 1.4 Cast-on calculator suggests an adjustment when none is needed

**Problem.** `27-cast-on`: desired body width 48 cm, gauge 20 sts/10 cm, pattern repeat 4, edge stitches 2. The body is exactly 96 stitches, which is already a multiple of 4, and the result is 98 stitches. The screen still shows "Adjusted up: 102 st (51.0 cm)". That reads as if 98 is wrong.

**Code.** `domain/calculator/CastOnCalculator.kt`, `calculateWithRepeat`: `nearestDown` is 96 and `nearestUp` is always `nearestDown + patternRepeat` (100), even when the body count is an exact multiple. `ui/screens/caston/CastOnScreen.kt:~204-211` shows `adjustedDown` and `adjustedUp` whenever they differ from `result.stitches`.

**What to do.** When the exact body count is already a multiple of the repeat, return no adjusted alternatives (`adjustedDown = null`, `adjustedUp = null`). Optionally show a short confirmation line such as "Fits the pattern repeat exactly." (new string in all locales). Keep the existing behaviour when the count falls between two multiples: show both neighbours.

**Also check the width line.** "Actual width: 49.0 cm" currently includes the 2 edge stitches, while the input is labelled "Desired body width". Make the shown width the body width without edge stitches, so 96 sts gives 48.0 cm, and apply the same to the adjusted-width lines. If edge stitches are meant to count as width, rename the label instead. Pick one, explain the choice in a Finnish code comment, and say which one you picked in the report.

**Verify.** Unit tests in the existing `CastOnCalculator` test class: exact multiple (no alternatives), between multiples (both alternatives), zero edge stitches, inches mode.

### 1.5 Increase instruction ends with "K4, K1" instead of "K5"

**Problem.** `26-increase-decrease`, flat increase, 80 sts increase by 8: "K3, (K9, M1) × 8, K4, K1". The total is correct (80 sts), but a knitter writes the end as "K5".

**Code.** `domain/calculator/IncreaseDecreaseCalculator.kt:~80-85`: for flat increases one stitch is reserved and `", K1"` is appended after `buildFlatEasy(...)`, whose own trailing part may already end with `K<n>`.

**What to do.** Merge consecutive plain-knit segments at the end: if the easy pattern from `buildFlatEasy` ends with `K<n>`, replace it with `K<n+1>` instead of appending `, K1`. Keep the reason for reserving the stitch (the final M1 must not land outside the flat edge). Check that the balanced pattern path (`buildFlatBalancedPattern`) cannot produce the same adjacent `K<a>, K<b>` and fix it the same way if it can. Abbreviations come from `actionAbbreviation`; do not hardcode other stitch names.

**Verify.** Unit tests: 80 + 8 flat gives "K3, (K9, M1) × 8, K5"; a case with remainder 0; a case where the trailing remainder is 0 (result ends with "…, K1"); the circular cases do not change.

---

## Part 2: Screenshot data and capture fixes

If Codex produces the screenshots again, apply these on the capture device before recapturing. Otherwise list them for the owner. Each item names the affected screens; all apply to every locale and both themes unless noted.

1. **Patchwork Blanket photo in the project list.** In the app, the list shows a project's latest progress photo as its thumbnail (`ProjectListScreen.kt:~1406`, `latestPhotoUris`). The Patchwork Blanket has photos (`09g`, `18a`, `40-progress-photos`, `40b`, `40c`), but the list shots (`01`–`05`, and the lists behind the dialogs in `90`–`99` and `114`) show the default swatch. The screenshots therefore contradict each other. Recapture the list shots **after** the photos exist, so the blanket's photo shows. The owner has approved this; do it without asking. One real photo among default swatches shows how the feature works, and the app shows it anyway. Do not add photos to other projects.
2. **Moss Stitch Cowl and Patchwork Blanket have identical default swatches** (same brown colour, same knit texture) and sit next to each other in the list. The colour comes from `yarnColorForId(projectId, palette)`, which is `id mod palette.size`. Once the blanket shows its photo (item 1) this matters less, but avoid two identical swatches next to each other: recreate one of the colliding projects so that it gets an id that maps to a different palette colour, or reorder so that they are not adjacent. Do not change the colour algorithm for this; it is a data fix.
3. **Patchwork Blanket data does not match the photo.**
   - The photo caption is "Finished blanket", but the project is in progress (Row 132 / 220, 60 %, "Continue knitting"). Mark the project completed. The owner has decided this; do it without asking. Then use the Patchwork Blanket as the subject of `91-project-completed` ("Bound off!") so that its real photo shows there. Keep the caption "Finished blanket". Because it is completed, it no longer appears as an active project: make sure another project (Forest Cardigan) is the continue-card project, and recapture every screen where the blanket's in-progress state was visible.
   - Its section name is "Stripe 16", left over from the earlier Sunrise Baby Blanket. Use "Square 16" or "Block 16".
   - Its yarn is "Soft Nest Baby Cotton, Apricot #214", but the photo shows a multicoloured wool blanket. Link a yarn card that matches, for example a DK wool with "Assorted colours", or several yarn cards.
4. **`patterns.example.com`** is visible in `32-saved-patterns`, `33-add-web-pattern`, `34-saved-pattern` and `35-edit-web-pattern`. It looks as much like a placeholder as round 1's `example.invalid`. The owner has decided: leave these four screens out of store and marketing material. Do not ask. Do not change the address and do not recapture these screens for that reason; they stay in the full screenshot set as they are. Do not invent another domain.
5. **Insights says Forest Cardigan was "Last worked 1mo ago"** (`50`–`54`), although it is the continue-card project and its counter history (`18k`) has entries on Dec 2. Insights counts only saved work sessions. Record and save a short work session on Forest Cardigan (and ideally on Moss Stitch Cowl, which has no time at all) dated in the last few days, then recapture Insights.
6. **Counter history `18k`**: seven "Increase" entries, 101 → 108, all at 17:55 on Dec 2. Seven rows in one minute looks like test data. Spread the taps over a realistic time, or capture the history after a normal knitting session.
7. **Text cursor and focused fields** are visible in `14-notes-editor`, `23-calculate-from-gauge`, `26-increase-decrease`, `26a-decrease`, `27-cast-on` and `28-yarn-estimator` (blinking caret, orange focus border). For store shots, enter the values, then clear focus (tap outside the field or press Back once to close the keyboard) before capturing.
8. **Status bar**: much cleaner now, but the **key icon** is still visible in every shot. It is not a VPN the owner turned on: `adb shell dumpsys vpn_management` shows that `com.nordvpn.android` holds Android's VPN service. NordVPN's Threat Protection keeps that service running and only routes DNS through it, even while the VPN itself is disconnected. The owner has now turned NordVPN off on the capture device. Do not change any VPN setting yourself. Before capturing, check that `adb shell dumpsys connectivity | grep "VPN CONNECTED"` prints nothing (the `vpn_management` dump keeps listing NordVPN, but with `Active vpn type: -1` when it is off) and that the key icon is gone from a test screenshot before capturing the full set.
9. **24-hour clock in English**: session history and counter history show "17:06" and "17:55" in en. The US Play Store audience expects 12-hour time. If the capture device uses 24-hour time, switch it to the locale default for the en captures. Leave the other locales as they are.

---

## Reporting back

When finished, report in Finnish:

- Each Part 1 item: done, partly done (and why) or skipped (and why), with the changed files.
- The exact test command(s) and their pass or fail counts. Run at least `./gradlew :app:testDebugUnitTest`.
- What was not verified visually.
- For Part 2: what you changed on the capture device, and confirm that no item needed the owner's choice. Also remind the owner that NordVPN can be turned back on once capturing is finished.

Do not commit. Ask the owner whether to commit and to which feature branch.
