# KnitTools – Closed testing change report

**Closed Alpha testing, December 10–12, 2026**

Version 1.0.0, builds 6 and 7

## What did testing reveal?

The December 10 Crashlytics report showed one crash affecting one user on build 6. The user opened a project counter from the home screen widget while KnitTools was closed. The app tried to open the counter before the first screen was ready.

## What was fixed?

KnitTools now waits until navigation is ready before opening the counter for the project linked to the widget. The updated automated test checks that the app process has stopped immediately before tapping the widget. This makes it possible to test the same startup scenario in future builds.

## How was the fix verified?

The updated test ran on an Android 16 emulator on December 11, 2026, using the actual KnitTools widget on the Pixel Launcher home screen.

1. The test created a project called “Widget project,” added the widget to the home screen, and verified that it displayed the correct project and a count of 3.
2. The test left the counter screen, stopped KnitTools, and verified that the app process was no longer running.
3. Tapping the widget launched KnitTools and opened the correct project’s counter at 3 without crashing.
4. The test added one row and verified that the count changed to 4, first in the app and then on the home screen widget.

**Result** — OptimizedSmokeTest#widgetLaunchAndCounter passed (1 of 1 tests). The test ran on an optimized benchmarkRelease test app built from the same source revision as build 7. The signed release bundle underwent separate package and signature checks.

## What else changed in build 7?

- **PDF patterns opened from other apps.** When another app omits the file type, KnitTools now checks it in the background so the interface stays responsive. Resuming an interrupted import also avoids an unnecessary second lookup. The automated PDF import tests now cover a request while the file type check is still in progress.
- **Pro demo code.** The input field masks the code as the user types. The way the app starts and ends demo mode was also updated.
- **Code maintenance.** This release addressed 15 findings from Sonar’s code analysis. The changes simplified the code that handles Google Play Billing connections, in-app updates, links to online patterns, and PDF annotations.

## What was released?

- **December 10, 2026** — Version 1.0.0 (build 6) was available to testers on the closed Alpha track.
- **December 11, 2026** — Version 1.0.0 (build 7) was built from a clean, isolated checkout. The bundle passed bundletool validation. The app ID and version were read directly from the bundle. All 1,436 payload files had valid signatures matching the upload certificate registered in Play Console.
- **December 11, 2026** — Build 7 was submitted to Google for review. After approval, Play Console confirmed a full rollout to the closed Alpha track across all 178 selected countries and regions.

## What changed after the release of build 7?

A code review on December 12, 2026 led to two improvements. Both were tested locally on a computer. Neither was included in build 7 distributed to testers.

**PDF annotations.** A long pen stroke with many turns could cause a stack overflow when little stack space was available. A local test reproduced the problem. The app now processes strokes in a loop without recursive calls. Both 2,048-point test strokes completed successfully even with a small stack. A comparison of 1,000 additional strokes returned the same points and pen pressure values as before.

**Insights.** Removing temporary lists and redundant calculations reduced total memory allocations by about 26% when processing the full history of 10,000 test sessions. The statistics and chart results stayed the same. This measurement was taken on a computer. Memory use on a phone was not measured.

**Verification.** Each improvement has a new unit test. In total, 3,028 tests passed and none failed. Two tests that require a separate preview build were skipped. Android Lint, Detekt and ktlint also passed.

## How was the tester’s camera issue investigated?

**Tester feedback, December 12, 2026.** One tester sent a private message and a screenshot showing where they opened the camera to add a project photo. On an HONOR Magic8 Lite, KnitTools sometimes closed after they accepted the photo. The tester reported the same behavior elsewhere in the app. Adding photos from the gallery worked, and a later attempt to take a photo directly also succeeded.

**Investigation.** The tester had enabled crash reporting, but Crashlytics showed no matching report. PostHog showed returns to the project list. These events could not establish whether the app had closed or why.

**Device tests.** The Pixel 9 ran build 7 installed from Google Play. The Samsung ran a separate test build. Both devices saved a project photo and created a PDF pattern from a photo even when the KnitTools background process was stopped while the camera was open. The reported problem could not be reproduced.

**Unreleased change.** Both camera workflows now have limited diagnostics. On Android 11 and later, if crash reporting is enabled, KnitTools can report the camera stage and Android’s process exit reason to Crashlytics on the next launch. The report adds no photos, names or project details.

**Verification and status.** All 94 targeted unit tests and four camera tests passed. In an offline test build, local reports for two different interruptions matched Android’s exit codes. Normal cancellation produced no report. Withdrawing and restoring consent did not cause an old event to be reported again. Build 7 does not include these diagnostics. The cause of the HONOR issue remains unknown.

## What should be added when testing ends?

Record any further tester feedback and how it was collected, how many testers installed the update and whether the widget crash recurred in build 7. Update the camera issue if the diagnostics reach testers or the cause and effectiveness of a fix are confirmed.

## Release records

- The application ID is com.finnvek.knittools.
- The local release bundle filename identifies 274d5e8b as the comparison point for build 6. Its source matched the merge commit for PR #313.
- The source commit for build 7 was 8815ecf5cb1ed584f86f257be263a13b74e11750. It was verified in Git before and after the build. The AAB’s embedded Git metadata did not include the commit ID (NO_VALID_GIT_FOUND).
- The SHA-256 hash of the build 7 AAB is fdc5dc462db53e4fbf9a91aae5ac84f4f52d8d994ff57439ef5d20151f8f1ef7.

[Widget and PDF import fixes, PR #314](https://github.com/Insaner1980/KnitTools/pull/314)

[Code review changes, PR #315](https://github.com/Insaner1980/KnitTools/pull/315)

[Build 7 in Play Console](https://play.google.com/console/u/0/developers/7480667534537343628/app/4976437309575729226/tracks/4700632476057712276/releases/3/details)
