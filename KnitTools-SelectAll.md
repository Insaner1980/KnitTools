# KnitTools — Improve the contrast of “Valitse kaikki” in Library selection mode

Implement this single correction, verify it and finish autonomously. Communicate in Finnish. The connected physical Samsung is authorized without further confirmation.

## Work in the existing integration

This prompt is stored in a different checkout. Perform all application edits, builds and tests in the following worktree.

`C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools`

Verify branch `codex/knittools-typography-integration`, read the applicable project instructions, and inspect the current staged, unstaged and untracked changes. Preserve all existing work, including the uncommitted typography integration and the two earlier contrast fixes. Briefly explain the approach in Finnish, then proceed.

## Inspect and fix the shared action

Open `app/src/main/java/com/finnvek/knittools/ui/screens/library/LibraryTopBar.kt`. Inspect the selection-mode branch around lines 46–49. The upper-right TextButton calls onSelectAll and displays R.string.select_all. The Finnish label is “Valitse kaikki”. This same top bar serves Edistymiskuvat (AllPhotosScreen), Omat langat (MyYarnScreen) and Tallennetut ohjeet (SavedPatternsScreen).

Use the following existing Samsung screenshots as baselines for this action. Their filenames refer to the previous project-name fix. Inspect the text in the upper-right corner.

- `reports/typography-integration/contrast-review/photos-light-selected-after.png` — Finnish “Valitse kaikki”, approximately 3.63:1.
- `reports/typography-integration/contrast-review/photos-dark-selected-after.png` — German “Alle auswählen”, approximately 3.62:1.

Apply the existing theme role `MaterialTheme.knitToolsColors.primaryReadable` to the enabled content color of this TextButton through the project's Material 3 button color API. Preserve the default disabled appearance. Check the existing theme imports and usage in AllPhotosScreen.kt. Make the change once in LibraryTopBar. Keep the current button type, transparent background, typography, spacing, translations, touch target, semantics, callbacks and selection behavior. Leave the global palette, other actions, photo card titles and photo viewer alone. Keep the experimental Colourwork Chart Designer entirely separate.

## Verify the result

1. Use the Samsung with its current settings and synthetic data in the isolated activepolicy debug app. Verify the device model, target its explicit serial, verify the generated package and runner before installation, and protect the owner's Play installation and data. Pixel and emulators are excluded. Follow the project exclusions for 320 dp, 200% font scale, their combination and TalkBack.
2. Check selection mode in all three screens in both light and dark themes. Use multiple items. Verify that the action stays readable, fits alongside the selection count and triggers the expected selection. Check the filtered photo list with another project outside the filter. Confirm that exiting selection mode restores the normal toolbar. Avoid destructive actions.
3. Capture matching before-and-after evidence for the photo selection toolbar in both themes. Reuse the two historical baselines when the content and locale match. Also inspect “Valitse kaikki” in Finnish in both themes. Measure the rendered text against the adjacent toolbar background using relative sRGB luminance and solid glyph pixels. Require at least 4.5:1 in both themes. Report measured values and check that the longer German label still fits.
4. Reuse relevant Compose tests. Where practical, add one focused regression assertion for the action itself in both themes. Run the relevant build, focused tests and git diff --check. Preserve previous evidence and save new screenshots under `reports/typography-integration/contrast-review/select-all/`. Clean up only task-owned test installations and temporary artifacts. If Samsung is unavailable, finish independent local checks and identify the remaining verification gap.

Keep the full Android script checklist and Play Console work for a separate task. Leave the changes local and uncommitted. Do not stage, push, create a pull request or publish.

Finish with a concise Finnish report containing the changed file, measured contrast in each theme, verified screens, test results, any limitations and clickable links to the comparison images.
