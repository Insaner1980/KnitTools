# KnitTools: Remove the "Paste instruction" feature

Date: 2026-12-09
Archived plan for revision `d4c80a93`. The removal was implemented in `9b8f415a` and merged in PR #309. The steps below describe the original work. The parser and paste button are already gone from the app source. Generated profile entries are covered in the maintenance notes below.

## Decision

Remove the "Paste instruction" feature from the app completely. It appears in Gauge (Measurements and gauge → Adjust pattern counts) and in Increase/Decrease.

Why:

- It began as a Gemini Nano feature (commit `f0a96100`). When AI was removed (commit `47314386`), only the regex fallback was kept. Regex recognizes only a few fixed English sentence forms, and the hint itself says "English instructions only", but the app ships in 12 languages.
- It saves almost no effort. The pasted text contains the same two or three numbers that the user can type straight into the fields.
- It takes the most visible spot at the top of both calculators, and its UI is broken: the input box touches the button, there are two buttons with the same label, a long hint sits inside the field as a label, and a leftover AI-era spinner and "Parsing…" state remain.

The rest of the calculators stays as it is. Gauge and Increase/Decrease keep all of their own fields, results and behavior.

## Scope: what to remove

### 1. Feature code (delete files)

- `app/src/main/java/com/finnvek/knittools/ui/components/PasteInstructionButton.kt`
- `app/src/main/java/com/finnvek/knittools/domain/calculator/InstructionParser.kt` (also contains `ParsedInstruction`)

Before deleting, grep the whole `app/` tree (main, test, androidTest, debug and other source sets) for `InstructionParser`, `ParsedInstruction` and `PasteInstructionButton` to confirm nothing outside the list below uses them.

### 2. Gauge

- `ui/screens/gauge/GaugeScreen.kt`: remove the `PasteInstructionButton` call in `AdjustmentFields`, the `onPaste` parameter (in `GaugeContent` and `AdjustmentFields`), the `viewModel.onAction(GaugeAction.Paste(it), locale)` wiring and the `ParsedInstruction` import.
- `ui/screens/gauge/GaugeUiState.kt`: remove `GaugeAction.Paste`.
- `ui/screens/gauge/GaugeViewModel.kt`: remove the `GaugeAction.Paste` branch and `paste`, `pasteGauge`, `pasteSwatch`, `swatchSourceUnit`, `pasteInput` and any other helper that only paste used. Keep shared conversion helpers that other code still calls.
- `proState` and `proAccessReady` in `GaugeUiState`, and the `combine(proManager.proState, proManager.initialStateReady)` collector in `GaugeViewModel`, look as if only paste used them. Verify this. If nothing else reads them, remove them and the `ProManager` injection if it becomes unused (update the Hilt constructor and test factories).
- `onSeePro` in `GaugeScreen` existed only for the paste Pro prompt. If it becomes unused, remove it from `GaugeScreen` and from the `GaugeScreen(...)` call in `ui/navigation/NavGraph.kt` (around line 772).

### 3. Increase/Decrease

- `ui/screens/increase/IncreaseDecreaseScreen.kt`: remove the `PasteInstructionButton` block (around line 99), `applyIncDecInstruction`, and the `ParsedInstruction` and `PasteInstructionButton` imports.
- `homeViewModel`, `proState` and `proAccessReady` in this screen appear to exist only for paste. If they become unused, remove them together with the `onSeePro` parameter, and update the `IncreaseDecreaseScreen(...)` call in `NavGraph.kt` (around line 742).

### 4. Pro gate, prompt and analytics

- `pro/ProState.kt`: remove `ProFeature.INSTRUCTION_PASTE`. Check that no code persists or iterates `ProFeature` by name or ordinal in a way that would break.
- `ui/components/ProPromptSheet.kt`: remove `ProPromptSource.InstructionPaste` and its branches (analytics detail, title, body, retention line).
- `analytics/UsageAnalytics.kt`: remove `UsageDetail.PRO_INSTRUCTION_PASTE`. Removing it only stops a client-side event label from being sent. Note this in the summary.

### 5. Strings (all 12 locales: values, da, de, es, fi, fr, it, nb, nl, pt, pt-rBR, sv)

Delete these keys from every locale. They are used only by the removed code:

- `strings.xml`: `paste_instruction`, `instruction_hint`, `instruction_hint_increase`, `instruction_hint_gauge`, `parsing_instruction`, `instruction_parsed`, `instruction_parse_failed`
- `strings_onboarding.xml`: `pro_prompt_instruction_paste_title`, `pro_prompt_instruction_paste_body`, `onboarding_pro_retention_paste`

Before deleting each key, grep for it to confirm it has no other consumer, especially the generic-sounding `instruction_parse_failed`. Also delete the Finnish translator-context comment above each removed key.

**Rewrite, do not delete:** `onboarding_pro_group_workflow_body` (used by `ui/screens/pro/ProFeatureSections.kt`, shown on the Pro page and in the onboarding price step). It currently promises the removed feature:

> Add repeat, shaping and section counters, row reminders and the home-screen widget. Turn pattern photos into a PDF and fill calculators from pasted instructions.

New English text:

> Add repeat, shaping and section counters, row reminders and the home-screen widget. Turn pattern photos into a PDF.

In each translation, remove only the matching "fill calculators from pasted instructions" clause and keep the rest of the existing wording. Keep the Finnish context comment and update it if it mentions pasting.

Follow the project string rules in `CLAUDE.md`: every locale stays complete, no `MissingTranslation` suppression, and `OnboardingResourcesSourceTest` must still pass.

### 6. Tests

- Delete `app/src/test/.../domain/calculator/InstructionParserTest.kt`.
- Delete `app/src/test/.../InstructionHintLocalizationTest.kt`. Check its second test, which also checks `delete_reminder_confirm`. If that check is still valuable, move it to an existing localization test instead of losing it.
- `app/src/test/.../ui/screens/gauge/GaugeScreenParsingTest.kt`: remove only the paste tests (the ones that use `GaugeAction.Paste` or `InstructionParser`). Keep the other tests in the file. If nothing remains, delete the file.
- `app/src/test/.../ui/screens/gauge/GaugeViewModelTest.kt`: remove the three paste tests (around lines 497–545). If `ProManager` or Pro state is removed from the ViewModel, update the test setup.
- `app/src/test/.../pro/ProActionAccessTest.kt`: remove the `"Paste instruction" to ProFeature.INSTRUCTION_PASTE` entry.
- `app/src/androidTest/.../ui/screens/gauge/GaugeScreenTest.kt`: delete `existingProPasteActionStaysGatedAndAcceptedInputContinuesOnce`, and drop `onPaste = { false }` from the other `GaugeContent` calls.
- Grep the test and androidTest trees for any remaining reference to the removed symbols and string keys, including source-scanning tests such as `UiConsistencySourceTest` and `OnboardingResourcesSourceTest`.

### 7. Generated and config files

- `app/detekt-baseline.xml`: remove `<ID>TooManyFunctions:InstructionParser.kt:InstructionParser</ID>`.
- `app/src/release/generated/baselineProfiles/baseline-prof.txt` (and `startup-prof.txt` if affected) still lists the removed classes. Do not hand-edit generated profiles. Stale class rules are ignored at build time, and the next `./gradlew :app:generateBaselineProfile` run will drop them. Mention this in the summary.

### 8. Living documentation

Update these so they no longer describe the feature:

- `.claude/rules/ui.md`: remove the sentence "Regex-liittäminen käyttää `INSTRUCTION_PASTE`-ominaisuutta" and the "liittäminen" item in the list of discoverable Pro features. Keep the rest of the bullet.
- `AGENTS.md` and `CODEX.md`: remove the "Paste-to-parse uses the regex-only `domain/calculator/InstructionParser`…" bullet.
- `PROJECT.md`: remove the regex paste paragraph (around line 745), the `INSTRUCTION_PASTE` row in the Pro feature table (around line 918) and the `InstructionParserTest` row (around line 2514). Adjust neighboring text that referred to them.
- `ONLINE_OFFLINE.md`: remove or rewrite the "Calculator paste uses…" sentence (around line 42).
- `LANGUAGE_AUDIT.md`: drop `InstructionParser.kt`, `InstructionParserTest` and `InstructionHintLocalizationTest` from the tables (around lines 157 and 697).
- `KNITTOOLS-VISUAL-STYLE.md`: remove the `PasteInstructionButton.kt` row (around line 1109).

Do not edit historical plans and handoffs (`KnitTools Onboarding - *.md`, `KNITTOOLS_REMAINING_WORK_HANDOFF.md`, `KnitTools Screenshot Review *.md`, anything under `build/` or `.gradle/`). They record past state.

## Out of scope

- Any other Pro feature, Pro pricing, or the trial journey.
- The calculators' own fields, results, validation and layout, apart from removing the paste block.
- Changing the wording of the remaining Pro copy beyond the one clause above.

## Verification

1. `./gradlew :app:compileDebugKotlin :app:compileDebugUnitTestKotlin :app:compileDebugAndroidTestKotlin`
2. `./gradlew :app:testDebugUnitTest`, which must include `OnboardingResourcesSourceTest`, `UiConsistencySourceTest`, the Gauge tests and `ProActionAccessTest`.
3. `./gradlew :app:lintDebug` with no new `UnusedResources` or `MissingTranslation` findings for the touched keys.
4. Final grep over `app/` and the living docs for: `InstructionParser`, `ParsedInstruction`, `PasteInstruction`, `INSTRUCTION_PASTE`, `InstructionPaste`, `PRO_INSTRUCTION_PASTE`, `instruction_paste`, `paste_instruction`, `instruction_hint`, `parsing_instruction`, `instruction_parsed`, `instruction_parse_failed`, `retention_paste`, `pasted instructions`. Only the generated baseline profiles and the historical documents listed above may still match.
5. Do not run on-device instrumentation tests. List which androidTest files changed so the owner can run them.

## Done when

- Neither calculator shows a paste button, and both still work as before.
- The Pro page and the onboarding price step no longer promise filling calculators from pasted instructions, in all 12 languages.
- The build, unit tests and lint pass, and the final grep is clean apart from the allowed files.
- Nothing is committed or pushed. The owner reviews the diff first.
