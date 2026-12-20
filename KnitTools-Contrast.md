# KnitTools — Fix two contrast issues in the closed-testing integration

Implement and verify both fixes described below. Work on one at a time, testing the first before moving on to the second. Continue automatically through both fixes and the final checks. Use Finnish for progress updates and the final response. Samsung is already authorized. Resolve routine decisions independently.

## Work in the existing integration

The file containing these instructions is in a different checkout. Perform all application edits, builds and tests in this exact worktree.

`C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools`

Expected branch is `codex/knittools-typography-integration`. Verify the path, branch, status, staged and unstaged diffs, and untracked files before editing. The integration already contains extensive uncommitted changes, including changes in both target files. Preserve them in place. Read the applicable AGENTS.md, CODEX.md and CLAUDE.md. Briefly explain the verified causes and intended checks in Finnish, then proceed.

Limit production changes to the two contrast problems below. Keep the approved typography, colors elsewhere, layout, outlined yarn actions, dye lots, PDF shortcut, photo controls and existing functionality. Keep the experimental Colourwork Chart Designer entirely outside this closed-testing work. Leave its worktree, branch, source set, build profile and application untouched. Do not copy files from other worktrees or redo the original typography integration.

All paths below are relative to the integration worktree. The Kotlin UI root is `app/src/main/java/com/finnvek/knittools/ui/`. Historical Samsung screenshots are under `reports/typography-integration/`. Inspect the original images before editing. Keep the existing gallery and evidence intact.

## 1. Make project names readable on progress photo cards

Open Library → Progress photos (Kirjasto → Edistymiskuvat). Inspect `screens/library/AllPhotosScreen.kt`, function `PhotoGridItem`, around lines 345–349. The project name uses `MaterialTheme.typography.titleMedium` and `MaterialTheme.colorScheme.primary`.

Inspect both original captures.

- `reports/typography-integration/library-photos/fi-light.png`
- `reports/typography-integration/library-photos/de-dark.png`

The review measured approximately 3.0:1 in light mode and 2.49:1 in dark mode for the orange project name against the card. Recheck the current colors. Use the existing `MaterialTheme.knitToolsColors.primaryReadable` for the project name if it meets the target. The current theme defines `LightPrimaryReadable` and `PrimaryReadable` in `theme/Color.kt` and maps them in `theme/Theme.kt`. Use the theme role directly. Leave global color definitions alone.

Keep the current title weight and size, caption, date, photo crop, grid, padding, selection behavior and project filter. Verify long names, cards with and without captions, opening the correct photo and returning to the list. Check the normal and selected card appearances in both themes where applicable.

Measure the actual rendered title color against its immediate background using relative sRGB luminance. Aim for at least 4.5:1 for this normal-size text in each theme. Sample solid glyph interiors and the adjacent card surface, avoiding antialiased edges. Record the measured values. If an overlay changes the apparent colors, check the resulting pair as well.

Reuse `AllPhotosRestorationTest.photoCardsKeepNamesCaptionsAndDatesReadableAndOpenTheOriginalPhoto`. Inspect what it actually asserts. Add a focused regression assertion for the color or contrast if the current tests only verify geometry. Verify this fix before proceeding.

## 2. Improve Android system navigation icon visibility in the full-screen yarn photo viewer

Open My Yarn → a yarn card with a photo → tap the photo. The issue concerns the Samsung system buttons at the bottom of the black full-screen viewer, including Back, Home and Recents. The app's own close X is already visible. Keep the five-destination KnitTools navigation bar outside this change.

Inspect the full bottom edge in both original captures.

- `reports/typography-integration/after/features/light/03-yarn-photo-fit.png`
- `reports/typography-integration/after/features/dark/03-yarn-photo-fit.png`

The previous Samsung captures showed dark gray system icons on black in both themes, around 1.96:1. Determine whether the production route and the isolated component fixture reproduce the same result. Use the actual yarn card route as the primary check. Inspect `screens/yarncard/YarnCardDetailScreen.kt`, function `YarnPhotoDialog`, around lines 317–355, and the existing window handling in `layout/AdaptiveModalWindow.kt` and `MainActivity.kt`.

The viewer uses a full-screen Compose Dialog with its own window and a black background. Prefer a minimal dialog-window-scoped solution using the project's existing AndroidX window APIs. Verify the effective window and the installed Compose version's handling of system bars. With WindowInsetsControllerCompat, `isAppearanceLightNavigationBars = false` requests light icons suitable for a dark background. Apply the setting to the correct window while the viewer is visible and ensure it survives recomposition and reopening. Preserve the prior appearance on dismissal, including Back, the close X and error dismissal. Avoid global activity or device setting changes.

Keep the black viewer background, edge-to-edge behavior, safe drawing insets, foldable layout handling, photo fitting, pinch zoom, panning, error state and separate Change yarn photo action. Keep the status bar readable. Do not hide system navigation, add a second Back button, or modify unrelated photo viewers.

Verify in both app themes on Samsung. Inspect full-device screenshots that include Android's actual navigation bar. Cropped Compose content alone cannot verify system icons. Check the viewer before zooming, after zooming, after dismissal and after reopening. Confirm that the underlying yarn card regains its ordinary system-bar appearance. Check an unreadable photo and confirm that the viewer can still be closed. Reuse relevant `YarnPhotoPreviewTest` methods and an existing real-route test where possible.

Target clearly visible light icons with at least 3:1 contrast against the immediate background where measurable. Record the observed result. If the device currently uses gesture navigation, check the gesture indicator, preserve the owner's navigation mode and identify the remaining three-button verification gap. If the operating system overrides the requested appearance, investigate the effective dialog window treatment before claiming success.

## Samsung and verification

- Use only the connected physical Samsung. Verify manufacturer, model and serial, then explicitly target that serial for each device operation. Do not ask for device confirmation. Pixel, emulators and other devices are excluded.
- Verify the existing isolated profile `-Pknittools.isolatedTest=activepolicy`, generated application ID, test ID and runner before installation. Expected application ID is `com.finnvek.knittools.activepolicytest`. Protect the Google Play installation, its data and existing test packages. Use synthetic fixtures. Avoid commands that run on every connected device.
- Follow the repository exclusions for 320 dp, 200% font scale, their combination and TalkBack. Inspect test methods before running them. Keep system settings intact. If Samsung is unavailable, complete independent local checks and state the exact device evidence that remains missing.
- Compile the relevant application and instrumentation variants. Run focused regression checks, applicable local quality checks and `git diff --check`. Inspect the final changes relative to the starting working tree. Preserve existing tests and their assertions.
- Save paired full-resolution before-and-after captures in `reports/typography-integration/contrast-review/` using matching content, scroll positions and themes. Reuse historical images where the state matches. Identify historical baselines clearly. Inspect the final images yourself, including the bottom system bar. Keep only the necessary evidence. Remove disposable task-owned test installations, temporary files and processes.
- Leave all changes local and uncommitted. Do not stage, commit, push, create a pull request, change the app version, build a release for publication or publish anything.

Finish with a concise Finnish report showing each fix, actual before-and-after contrast measurements in both themes, clickable links to the comparison images, tests run and any remaining limitations. State whether the full-screen navigation icons were verified through the real yarn card route and whether closing the viewer restored the ordinary appearance.
