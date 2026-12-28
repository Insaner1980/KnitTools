# Charts Lab trial, 2026-12-11

Base 8815ecf5cb1ed584f86f257be263a13b74e11750, local changes on codex/chart-designer in app/build.gradle.kts and app/src/chartdesigner. Private debug only. No integration or distribution approval.

Run from this worktree with the Android SDK configured.

```powershell
.\gradlew.bat --no-daemon --offline '-Pknittools.isolatedTest=chartdesigner' :app:assembleDebug :app:testDebugUnitTest --tests com.finnvek.knittools.ChartTrialTest
```

## Isolation

Pixel 9, Android 17. Verified com.finnvek.knittools.chartlab, KnitTools Charts Lab, distinct icon, launcher and UID. No INTERNET or BILLING permission, external file intents, test provider, app widget registration or normal App startup. The Lab has its own Tools entry. Reinstalled with adb install -r and verified a synthetic 96-cell file survived, then removed the fixture. Google Play com.finnvek.knittools stayed at versionCode 7, lastUpdateTime 2026-12-11 22:22:54. No Play content read. Room 31 and backup format 1 unchanged. Airplane mode was not toggled.

## Drawing trial

Three ChartTrialTest cases passed after correcting the floating-point screen comparison to 0.0001 px and adding exact hit equality. Pixel dark theme checks included drawing, undo/redo, erase, zoom buttons, pan, fit, pointer cancellation, read-only repeat preview and rotation. Increased grid contrast after device inspection. Compared all 96 cell centres against the asymmetric trial design after correction and rotation, and all 480 in preview. Verified a fresh blank grid after closing and reopening. The drawing is in memory only.

Pending owner trial twice with correction and zoom, including a pinch during a stroke. Check visibility under fingers, accidental marks and tool discovery before step 2. Light theme and two-finger interaction not verified on device.

## 2026-12-12 drawing controls

The owner selected the background yarn and could not see a pencil stroke. The Lab now starts with Draw in orange. Erase restores the background. Zoom buttons, pan and cell controls are under More tools. The hint follows the selected tool.

Rebuilt with the command above on the same local branch. All four ChartTrialTest cases passed. Pixel 9 dark theme, English: verified a first drag without selecting a tool, erasing a square, drawing it again, hiding pan controls, undo and a fresh blank grid. The installed APK hash matched the local build. Play build 7 and its update time were unchanged. The owner requested a blank grid. Pinch during a stroke and the owner trial remain pending.

## 2026-12-12 three-view prototype

Same local branch and build command. Blank and North Star are independent temporary 16 by 16 drawings. Draw, fill, erase, pick, add and change yarn shades, swap the active contrast with the ground, and adjust preview repeats from 1 to 8 per axis. The knit illustration uses a fixed stitch height of 0.75 times the width. It does not estimate finished size. No database or production changes.

Seven ChartTrialTest cases passed, including the original 12 by 8 trial. Pixel 9 English dark mode: verified the first drawing, shade addition, picker, fill, swap and repeat adjustments during development. Fixed excessive shading in the fabric brush and retested the final build. Compared 256 star cells and 2304 repeat cells with the original. A fixed brightness threshold misclassified 50 dark orange shadows. Comparing hue at both legs and the centre of all 1536 visible stitches matched the design. Switching between the two drafts retained edits. Reset only the Lab test session and reopened a blank chart. Installed APK SHA-256 B4366DD99A14041D6B27DD763FC8109DDA156AF7039BED04CAAD2867B026A564. Play build 7 and its update time were unchanged.

No durable save, user gauge or physical swatch comparison. Finnish resources checked statically. Light mode and two-finger gestures still need hands-on review.

## 2026-12-12 theme and yarn controls

Lab only. Reused the KnitTools light and dark themes, spaced the rulers, clipped the fabric preview and added custom shades and editing for every yarn used in Knit. Eight ChartTrialTest cases passed. Pixel 9 in English showed identical colours in all 256 cells across themes. Verified custom shade sliders, five visible yarns and menu zoom with panning. Light persisted after restart. Left a blank chart open. Installed Lab APK SHA-256 0AA9BD145298C433AA7E8B0C84FA4A01284E2C5CE00AF40503435253F8F1D4C6. Play build 7 and its update time were unchanged.

Finnish resources checked statically. Pinch gestures remain unverified. Drawings are still temporary.

## 2026-12-12 editor wording and palette

Eight ChartTrialTest cases passed. Pixel 9 light theme in English and Finnish. Checked the selected yarn hint, preset change, custom picker, repeat counts in both directions, knitted preview and larger notice. Restored the Lab locale and left a blank grid open. Installed Lab APK SHA-256 356E0CA28E726674B3A5E26BB01F03A348AE38142E0C3EA249A791BCDBCF9E25. Play build 7 and its update time were unchanged.

## 2026-12-12 pinch recovery and HEX entry

Pixel 9, English light theme. Reproduced a failed zoom-out and unwanted paint after zooming in and drawing a stitch when one pointer started on the right ruler. Replayed the same two-pointer MotionEvents on the fixed Lab. Pinching from the ruler and inside the grid both restored the 16-column chart with one painted stitch. Verified Show all and entered #5D588F with the keyboard open. The painted cell matched RGB (93, 88, 143) after zoom and fit. Nine ChartTrialTest cases passed. Removed the temporary Lab gesture instrumentation and reopened a blank chart. Installed APK SHA-256 CD2166BF444E192A9A899F1E8A738A8823B029B4992AA495763FFB6E743F1F9C. Play build 7 and its update time were unchanged.

## 2026-12-12 editor polish

Nine ChartTrialTest cases passed. Pixel 9 in English and Finnish, light and dark themes. Verified larger tab labels, outlined add and palette buttons, Apply with the keyboard open (#975324), zoomed fill instructions, repeats and softer stitch shading. Restored the Lab locale and left a blank light chart open. Installed Lab APK SHA-256 73A0076BFD4626C70C72FA767E3A0976F7AFA97457B999DBA9CC74672206325A. Play build 7 and its update time were unchanged.

## 2026-12-12 yarn palette scrolling and contrast

Ten ChartTrialTest cases passed. Pixel 9, English light theme. Six colours fit next to Add. With seven, scrolled both ways and reopened the picker from the fixed button. Measured 6.49:1 and 6.79:1 on the green tick and letter in the screenshot. Left a blank light chart open. Installed Lab APK SHA-256 697B7F684800F1118D2898D9551B987621C9462A026AD48163EC4D1E6797CD37. Play build 7 and its update time were unchanged.

## 2026-12-12 shared add button

Eleven ChartTrialTest cases passed. Pixel 9, light and dark themes, English and Finnish. Used the shared circular button to reach 16 shades. Checked the disabled button and message, editing at capacity, undo, horizontal scrolling and adding again. Restored the Lab locale and left a blank light chart open. Installed Lab APK SHA-256 705E95791602ECE222EF1CB2A29E9CDB3FD4F05269BC28DD82DEEBA91EEDA422. Play build 7 and its update time were unchanged.

## 2026-12-12 add button alignment

Compensated for transparent image margins in the Lab only. Measured the orange button on Pixel 9 at 128 px high (previously 98 px) beside 126 px swatches, both centred at y = 1846 px. Added two colours and verified six visible swatches, then reopened a blank light chart. Eleven ChartTrialTest cases passed. Installed Lab APK SHA-256 33A071C240331C425D69E6B9815B6A0DA9B45B7B5BD563F1DB8099413751FB89. Play build 7 and its update time were unchanged.

## 2026-12-12 standalone Lab

Local work on the same base and branch. The current build supersedes the earlier temporary drawing trial. It uses its own Room database (Lab schema 1) and .ktcharts files. Neither belongs to the Play application. Keep the 16 × 16 starting chart, four initial yarns and 16-colour cap from the phone trial. Valid chart dimensions are 1–300 by 1–400. The undo stack and preview tile counts are session-only. Save after each completed edit, including Undo and Redo. Only acknowledged saves survive an abrupt stop.

Added area selection, copy, move, flips, repeat, clear, resize with crop confirmation, palette names, ordering and replacement, flat knitting, first edge, gauge, repeat fit, My charts, local recovery and independent backup copies. The initial operation preview was blurry on Pixel. Rechecked crisp small-chart previews after changing the renderer. Fixed an intermediate title compilation error before the final build.

All 17 ChartTrialTest cases passed, including overlaps, asymmetric edits, invalid data, a 120,000-cell round trip, backup corruption, save coalescing and retry after simulated failure. On a physical Pixel 9, tested English and Finnish, both themes, tile and undo, crop warning and reset, stitch directions, conversion between 10 cm and 4 inches, cold restart after saving, and a 12 × 8 design with 62 available stitches. At 30 stitches and 40 rows per 10 cm the 5 × 2 illustration measured 20 × 4 cm. Restored a file from Downloads, mirrored the copy, and checked that the original stayed intact. The same test file with trailing data was rejected without inserting any rows. Removed test designs and the test file. Left a saved blank light chart open.

Installed com.finnvek.knittools.chartlab SHA-256 61AB7F128CB3253633382AC0BD87D201425DB4352924661199AEA9C9EE297E00. Play build 7 retained its original update time. No production migration, project or yarn-card integration, PNG/PDF export or release change. Still needed before accepting the standalone milestone are an owner comparison with a physical swatch, broader device and performance trials, real storage exhaustion and release language review. A future integration needs its own migration and backup review against the then-current shipping database.

## 2026-12-12 yarn colour confirmation

Preset taps now select a draft. Save commits the shade and optional yarn name together. All 18 ChartTrialTest cases passed. On Pixel 9, verified name before colour with keyboard Done, selection before name, Cancel, name-only editing, custom colour selection and reopening the saved test chart. Deleted the test chart and verified the original design payload was unchanged. Lab APK SHA-256 808976AADF0ACD61AACEEE0E160AD50975D559AEF39FEE0D547A1D1CCEEC280E.

## 2026-12-19 integrated private Lab

The isolated worktree was fast-forwarded to acb42914 (Room 32) on codex/chart-designer. No release or Play integration. Use the explicit chartdesigner debug profile for the owner's com.finnvek.knittools.chartlab installation. The disposable chartcheck package is for ChartDeviceTest and ChartReaderUiTest only. Never run destructive tests against the owner's Lab or Play app.

Open Tools → Colourwork chart. Existing version 1 Lab designs are copied transactionally on first library access or full backup, whichever comes first. The original database remains on the device. A project copy is independent of the library. Use the project overview or counter actions to follow the next row, change the starting row or repeats, edit the copy or save it back to the library on removal. For example, after 28 completed rounds, starting at 21 with two repeats of eight, work round 29 (chart row 1 of repeat 2). The project counter remains authoritative. The reader shows neighbouring repeats and colour runs in knitting order. Tap any row to browse without changing progress, then return to the counter. Projects with custom or repeat units can stay manual. Automatic tracking requires explicit confirmation for these units. The reader asks for review after geometry or unit changes.

Save a selected area as a new chart to reuse it. Place a saved chart in another design with optional transparent background. Existing colours keep their destination yarn references. Choose a yarn card and a separate screen colour in the palette. This never assigns the card to the project or consumes stock.

For complete recovery use Settings → Backup in the Lab. Its private data version 3 includes project copies, tracking settings and yarn references. Older supported backups restore without charts. Portable .ktcharts files carry independent design snapshots, not project identities or live yarn links. PNG and PDF include only stitches, orientation, symbols and colours. Do not import a Lab archive into Play.

The private database extension is registered on the live and validation connections of the Lab only. A future public integration still requires a reviewed Room migration from the then-current public schema, compatibility tests, localisation beyond English and Finnish and an explicit release decision. No new entitlement or analytics event was introduced.

### Local verification

Use the separate worktree and the following offline builds. Run the device tests on a fresh disposable chartcheck installation only. The backup test replaces that package's database with synthetic content.

```powershell
.\gradlew.bat --offline --no-daemon '-Pknittools.isolatedTest=chartdesigner' :app:assembleDebug :app:testDebugUnitTest --tests "*ChartTrialTest" --tests "*ChartReadingTest" --tests "*ChartPrintTest" --tests "*CounterRepositoryWidgetActionTest" --tests "*MeasurementCalculatorTest" --tests "*RepeatSectionLogicTest" --tests "*UiConsistencySourceTest"
.\gradlew.bat --offline --no-daemon '-Pknittools.isolatedTest=chartcheck' :app:assembleDebug :app:assembleDebugAndroidTest
```

Pixel 9, Android 17. In the isolated test app, opened Tools, created the star example in dark mode, inspected its knitted preview and the My Yarn action, opened a project chart in light mode, completed row 28, undid it and opened the project copy's export options. After the first trial, the reader was changed to centre short sections and show adjacent repeats together. Checked the updated reader visually at the repeat boundary and tapped the preceding row. It showed 4A 4B 3A 1B in the correct direction without moving the project counter.

Addressed two backup edge cases. A backup made before opening the library must contain pre-existing Lab designs. A verified older archive with no chart tables must restore using empty tables, whereas a current archive missing those entries must fail. Pixel tests exercised both formats. Combining the two backup types requires care. Restoring a full backup replaces current content including charts. Restoring a .ktcharts file adds independent designs.

The maximum-size trial initially took 65.44 seconds for ten open, edit, preview and close cycles. The first draw used stale empty bounds and could draw 120,000 individual cells before the overview became available. The corrected canvas chooses the overview from its actual drawing size, builds the bitmap on demand and looks up the palette by slot. Repeating the same ten cycles on the Pixel took 6.98 and 7.29 seconds, with no corresponding long-frame warnings in the test processes. These are end-to-end debug test times. They do not establish frame rate or touch latency.

Final results for the local changes on acb42914 were 76 JVM tests and five Pixel tests passed. ChartDeviceTest covered first backup, project copies, stale writes, counter changes, yarn references, deletion, v2/v3 restore, thumbnail orientation with non-consecutive slots and reopening PNG, A4 and Letter pages. ChartReaderUiTest covered touch selection across a repeat boundary, pausing, a widget-path update, following, undo and the 300 × 400 editing trial. The test package used synthetic data only and was removed. English and Finnish XML keys and argument positions matched across 195 localised entries.

Installed com.finnvek.knittools.chartlab SHA-256 A1B144CD169C0DA9901736336C2E7E03E5C429C2A97FBFCCA063C0DA3D623E72. Verified the installed APK against app/build/chartdesigner/outputs/apk/debug/app-debug.apk and compared the old Lab database and WAL hashes before and after upgrade. Play version 11 retained its original update time. No release build or distribution. Physical swatch comparison, printing at actual size, wider device and performance checks and real storage exhaustion remain unverified.

## 2026-12-19 — Language and device verification

Private worktree on acb42914, uncommitted. All twelve app resource configurations now include 197 translatable chart entries each, including 16 colour names. The Lab name is fixed. Dates and decimal formats use the app locale. The reading grid distinguishes rows and rounds. A failed or cancelled write now includes the staging step in the incomplete-document cleanup.

The second example is an editable 16 × 16 motif inspired by the sock in PXL_20261201_065130006.RAW-01.MP.jpg. It uses two-by-two blocks and an approximate four-yarn palette. No photo, metadata or other personal information is bundled. Stitch counts and gauge were not measured from the sock.

Rebuild checks from this worktree with the pinned dependencies available locally.

```powershell
.\gradlew.bat --offline --no-daemon '-Pknittools.isolatedTest=chartdesigner' :app:assembleDebug :app:testDebugUnitTest --tests "*Chart*Test" --tests "*Gauge*Test" --tests "*Counter*Test" --tests "*Locale*Test" --tests "*Session*Test" --tests "*Yarn*Test" --tests "*Measurement*Test" --tests "*RepeatSection*Test" --tests "*UiConsistencySourceTest" --tests "*Language*Test" --tests "*ProjectCompletion*Test" --tests "*ProjectFolder*Test" --tests "*ProjectDocument*Test" --tests "*PatternBookmark*Test" --tests "*ReadingLine*Test" --continue
.\gradlew.bat --offline --no-daemon '-Pknittools.isolatedTest=chartcheck' :app:assembleDebug :app:assembleDebugAndroidTest
.\gradlew.bat --offline --no-daemon '-Pknittools.isolatedTest=activepolicy' :app:assembleDebug :app:testDebugUnitTest --tests "*Backup*Test" --tests "*Migration*Test" --tests "*UiConsistencySourceTest" --continue
```

On a fresh disposable chartcheck installation use the AndroidJUnitRunner for com.finnvek.knittools.chartcheck.test. Run com.finnvek.knittools.ChartDeviceTest first and separately, then ChartLocaleUiTest and ChartReaderUiTest. The other eight suites are MigrationTest, MigrationAuditTest, ActiveSessionMigration21Test, PatternAnnotationMigration17Test, PatternBookmarkMigration20Test, ProjectDocumentMigration22Test, ProjectFolderMigration23Test and SavedPatternAvailabilityMigration19Test in com.finnvek.knittools.data.local. Never seed or clear the owner's app.

Pixel 9, Android 17, default device size, font scale 1.15. Opened the sock from Tools, inspected the fabric preview, drew a full row and waited for the saved indicator. After force-stopping the disposable app and reopening the design, all 256 sampled cell colours matched. Eight warmed swipes on the zoomed knitted preview yielded 198 frames with eight flagged as janky by Android gfxinfo (4.04%, 27 ms p95). This single debug sample was taken before the title adjustment and does not measure end-to-end touch latency. The emulator started while the Pixel was locked was closed before testing.

The initial Finnish tool-label test flagged Pyyhi. Allocated the full button width to each label. Inspection also showed the default Finnish sock title was cut off. The title now uses the app's font range and may wrap to two lines. The language test includes a long Danish title. UI checks cover drawing controls, repeat settings and read-only preview in both themes, a pinch without painting, painting and reopening after activity recreation, and simulated viewports of 780 × 380, 900 × 600 and 768 × 1024 dp. These do not substitute for a physical tablet or a knitter's language review.

At eight repeats in each direction, the first overview softened adjacent colours. On the Pixel, 11,200 of 16,384 centres differed from the palette when sampled directly from the screen. Disabling bitmap filtering on that rendering path fixed this. Both the Compose screenshot test and an independent sampling of the Finnish 128 × 128 display found zero mismatches. The Finnish example title was also checked on the phone in both drawing and knitted views.

Device result in the final disposable build was 10 editor tests plus 55 database migration tests, all passing. This includes ten cycles with 120,000 cells, a truncated portable backup, export failures and cancellation for PNG, A4 and Letter, full backup and recovery, reset, decrement, undo, completion, reopening, yarn links and counter follow. Migration coverage here is for the existing app database through schema 32. Lab-specific storage is still private.

The standard isolated debug build (activepolicy) passed 173 JVM tests. It was not installed. Its resources and DEX files lacked the three checked editor keys and all five checked editor classes. Keep the public checkout separate until a future integration decision. The device tests used the disposable offline package, subsequently removed. Both retained screenshots show synthetic content only.

Unverified outside the lab are physical knitting and paper output, a real tablet, native-speaker review of the knitting terms, actual disk exhaustion and every document provider. A real upgrade from the future public database requires its own migration and compatibility review. No Play or remote changes.

The final chartdesigner debug run passed 1,214 JVM tests in 149 suites, with zero skips and zero failures. This count includes app regressions and 30 dedicated designer tests. All 197 × 12 translated resource configurations were found in the APK. The offline build initially lacked the pinned KSP marker in the shared Gradle cache. A normal Gradle resolution restored it without changing dependency versions.

The installed Lab APK matched app/build/chartdesigner/outputs/apk/debug/app-debug.apk, SHA-256 46E1A99068ABA7578047B4EC6810E6C1688906B732B44F0A471342A8AA95EF2F. The Lab database and WAL hashes matched before and after the upgrade. Google Play version 11 retained its prior update time of 2026-12-19 07:39:25. Pixel screenshots from the final disposable build are app/build/chartdesigner/sukkakuvio.png and app/build/chartdesigner/neule-esikatselu.png.

## Competitor features, 19 December 2026

See [COMPETITOR-PLAN.md](COMPETITOR-PLAN.md) for the reference products, scope and open acceptance criteria. This increment is isolated to the private chartdesigner source set. No database changes, subscriptions, server features or Play distribution are included.

### Try it on a phone

- Open Tools → Colourwork chart. Choose a motif, create a name with the lettering option or use the system photo picker. For a printed grid, crop to the outside of the grid, enter both dimensions and turn on grid sampling. For a photo, inspect the converted colours before saving. Automatic height uses an approximate stitch aspect ratio of 0.75. Correct the height manually if necessary.
- Open the sock example. In the menu choose the band fitting tool and enter 60. The smallest horizontal repeat is four stitches. Rotate the preview to see the join. At 62, choose the spacing of the two extra background stitches and inspect the preview before applying. Undo returns to the previous chart. For a shaped item the preview only represents its unshaped band.
- Use the drawing menu for mirrors, shapes, a magnifier or pen-only drawing. Open the first star in the gallery, set the float limit to five and include the horizontal join. Selecting row five shows an eight-stitch carry of A over the join and a suggested catch at stitch nine. These suggestions are temporary. They assume stranded knitting and refer to adjacent copies of the same row.
- Compare yarn colours in grayscale or compare a named library copy with a second chart. In the difference view black marks unequal visible colours at identical coordinates. Independent copies remain editable. For TXT, CSV and SVG the output describes a single design. TXT follows knitting order, CSV starts at the upper left and SVG omits the grid. An editable .ktcharts file includes the chart and colour names. Keep personal information out of these names when sharing.
- For the stitch cue, enable stitch tracking in the project and confirm a matching count in chart settings. The reader shows the next yarn and how much of its group remains within this repeat. Manual browsing leaves the live position alone. The stitch buttons do not silently advance the main counter.

### Verification

The Pixel 9 ran the disposable chartcheck package. All 15 device tests passed together on the repeat run (6 storage and rendering, 6 editor UI and locale, 3 project reader). The first run exposed two test assumptions. A clickable checkbox and a status label shared the same text. A tap chosen for a 12-column grid missed the next row after reduction to six columns. The corrected checks use the actionable control and a point within the new row. The tested app logic was unchanged.

The phone suite covered round-trip of one editable copy, old and current backups, damaged files, synthetic grid import, orientation, diacritics, PNG and PDF rendering, the 12-language light and dark editor loop, tablet-sized and short-window overrides, pinch cancellation, finger exclusion in pen mode, undo after fitting a 62-stitch band, restoring a partial round, main-counter reset, manual browsing, widget updates and undo. The phone test covered finger rejection only. A physical active pen was unavailable. The locale loop inspects the main editor, not every dialog in all languages. The project exclusions for 320 dp, 200% type and TalkBack were respected.

Manual checks used only synthetic projects. Evidence in app/build/chartdesigner includes kuviokirjasto.png, mallikerta-60.png and langanjuoksu-5.png. After the screenshots the two menu labels for saving and inserting were broadened in all languages. No UI test exercised those new wordings directly.

The local photo test used PXL_20261201_065130006.RAW-01.MP.jpg via KNITTOOLS_CHART_PHOTO. The JVM read a bounded sample and tested four-colour conversion of the entire photo and a crop, deterministic results and saving and reopening both designs. The image was neither packaged nor uploaded. There is no measured stitch recognition accuracy. A separate Android test used a local content URI, a known grid and an unreadable file. The system picker was not tested with a real personal photo.

The new code uses three deprecated Material slider overloads in ChartPhotoDialog. The current pinned dependency supports them. Full project analysis, production distribution, physical swatching and paper printing were outside this check.

The broad local run passed 1,228 tests in 150 suites with no skips or failures. Of these, 44 cover the private editor directly, including the 14 new ChartToolsTest cases. The remaining tests include counters, gauge, sessions, yarn, languages, project documents and reader regressions. The final wording-only build reused the up-to-date JVM result. A fresh aapt2 inspection found 255 localizable resources in all 12 configurations and verified both updated Finnish and English menu labels. The Lab name is intentionally unlocalized.

The owner APK in app/build/chartdesigner/outputs/apk/debug/app-debug.apk was installed as an in-place update on Pixel 9. Installed SHA-256 matched 215BF6D01ECFC7A8B05C0BFAC3942045C8D142D43B8891B83B821F0DEC4C91D6. The Lab database and WAL hashes were identical before and after installation. Play version 12 retained its 2026-12-19 13:18:29 update time. Both disposable test packages were removed and the owner package retained its original UID. No release, commit or push was made.

## 19 December 2026 — project sections, history, layers and stitch charts

Private codex/chart-designer worktree only. The changes are not enabled for closed testing. The standard source set still has ChartIntegration.enabled = false and no chart tables. The Lab uses full backup data version 4. It reads earlier Lab backups and regular backups. A regular build must not import a v4 Lab backup.

### Working with this build

- Attach a chart to a range in a project. Add another range for the next part. The committed counter can select the next range and Undo returns to the previous one. Explicitly parallel charts still need a choice. Manual browsing stays independent.
- Use the library for notes, favourites and collections. Versions can compare a saved design and restore a separate copy. Automatic history stores the previous design on a saved design change. It keeps at most 20 per chart under a shared 20 MiB payload budget. Earlier history can expire sooner. Section and metadata edits are not permanent named checkpoints.
- For overlays, lock the lower layer and draw above it. Ground A is transparent within the stack. Editable files contain layer names and hidden data. Flattening keeps the visible colours and removes the other information, including stitch symbols and catches. Keep a copy for later structural work.
- In the symbol tool, enter operations as worked. A four-stitch cable occupies four cells. Row input and output checks help locate differences. They cannot certify that a whole garment is knittable. Some general grid operations require flattening. Exact repeat fitting considers all planes and stored catches, including hidden layers.
- Use the reverse view for stranded knitting. Stored binding points do not recolour stitches. The transition check concerns adjacent different rounds of one chart. It does not infer a carry into the next piece or across a vertical restart.
- Weigh a sample and enter the sample stitch count, grams, passes and optional allowance. The estimate assumes the same average weight per worked colour stitch. It shows project quantities only with usable measurements. It never changes stash or usage. Compare estimates with a swatch.
- The import controls adjust tilt and taper. The system photo picker provides source images. The conversion samples colours, with no verified automatic reconstruction of a knitted fabric. Print titles are user-supplied. Test paper sizes before distribution.

### Verification

The owner APK is app/build/chartdesigner/outputs/apk/debug/app-debug.apk. SHA-256 1AB351B2878EDF42353A01DC50202A6EC4F888197D74A82BEF8E73A80B71C221. The final build passed 1,241 JVM tests in 151 suites, including 57 private chart tests. No tests were skipped. The first run found a format error in the allowance label and an incorrect expected seam value. The reverse example carries yarn A over two stitches. Both corrections were verified by the rerun. The local image test read PXL_20261201_065130006.RAW-01.MP.jpg via KNITTOOLS_CHART_PHOTO. The source file was not embedded or uploaded. The APK has 305 translatable entries in each of 12 configurations, verified with aapt2. The debug manifest has no internet or billing permission.

Eight Android tests passed on Pixel 9 in com.finnvek.knittools.chartcheck. They cover migration of the old unique project link, ID sequences, working ranges and overlap, revision retention and deletion, backup round trips including earlier versions, yarn remapping, advanced file round trip, invalid input, cancelled writes, PNG and PDF reopening, and lettering. The tests use their own synthetic data. The phone was locked for UI testing.

On the read-only Android emulator, four reader tests and seven editor UI tests passed. Coverage includes changing section and undo, restoring a partial round, ten edit and reopen cycles at 300 × 400, layered drawing, inserting a four-cell C4F, undo, versions, the estimate dialog, fitting, pinch and stylus guard behaviour, short and wide windows, and the main editor in 12 languages in light and dark themes. The first instrumentation launch after each fresh emulator boot timed out during process startup before the locale tests began. Both retries completed. A separate cold start of the final disposable app outside instrumentation succeeded in 8,586 ms on the same emulator. The startup timeouts remain a limitation of this verification. There was no corresponding failure in the Pixel storage runs.

The separate activepolicy debug build with charts disabled passed all 143 backup tests in 16 suites with zero skips. The totals for the two JVM runs and the device runs describe distinct selections. The unit suites do not replace a release build or a full app audit.

The in-place update on Pixel 9 matched the owner SHA-256 above and retained UID 10199. SHA-256 values for both chart-lab.db and knittools.db and both WAL files stayed identical across installation. The owner app was deliberately left unopened. Migration was exercised on synthetic data. Play version 12 retained its 2026-12-19 13:18:29 update time. The disposable packages were removed. No commit, push or release.

### Open evidence and product work

The status table in [COMPETITOR-PLAN.md](COMPETITOR-PLAN.md) describes the remaining work. The tests do not certify every translated dialog, accessibility combinations excluded by project instructions, a physical pen, paper output, physical gauge or fit, or colour recognition accuracy. Five calls in ChartPhotoDialog still use supported deprecated Material slider overloads. The new motif filters, three vision simulations and alignment have not had a separate visual inspection on a physical phone. The vision matrix and fitting algorithms have JVM coverage. No external sync, voice integration or public sharing service was added.

## 19 December 2026 — shaping, photo correction, artwork, instructions and project yarn

These notes supersede the limitations of earlier builds where the implementation has changed. See [the status by feature](COMPETITOR-PLAN.md#implementation-status).

### Using the editor

1. Start a colour chart or choose a motif from one of 13 families. Filter by two or three colours and exact fit. Tap a library motif to make your own chart. Use a selection to reuse part of your work. Stamping uses the active layer and the visible colours of the source.
2. Open Gauge, choose the unit and measure a swatch. Enter stitch count and measured width, row count and measured height, or both pairs. Check the dimensions before applying. Changing units retains the exact density. The chart keeps the resulting gauge. It does not import a draft from another calculator screen.
3. For a photo of knitting, crop first. Enable four corners and move the corners of the enlarged area onto the fabric. Choose knitted fabric and confirm the proposed counts or enter them yourself. Check the dots and correct individual colours on the image before saving. Only the resulting colour chart is stored. The dots are a heuristic, not calibrated probabilities.
4. Choose a technique in the check dialog. Use the reverse and catch positions for stranded work. Intarsia gives colour blocks. Duplicate stitch gives positions against background A. Include the transition to the first round only if the pattern repeats vertically.
5. For structural work, add symbols with their span, input and output. A custom command keeps its original meaning when mirrored. Built-in paired decreases and cables change direction. Keep the entire span inside the selection. Locked artwork can be copied to a new file without unlocking it.
6. In garment placement, select the piece, specify the first and last stitch counts and the number of rows. Check the join and remainder, rotate the view or unwrap it. Save a separate colour template if useful. No-stitch cells mark the outline. This earlier build left shaping to the knitter. The update below adds optional shaping commands.
7. Open a linked chart in a project to use the project reminders and yarn plan. Use a weighed swatch and confirm metres per skein and grams per skein. Saving replaces the planned metres for that project yarn with the upper estimate. It preserves stock, allocated and used amounts. Include the other pieces when planning the whole project.
8. Export the entire chart or an intact selection. The written PDF appendix follows working order. Include yarn names only if desired. The editable file also contains hidden data. The fabric PNG, comparison PNG and vertical MP4 use visible colours. Large charts progress in groups on video.

### Validation details

- Only the private chart source set changed in this round. Standard integration remains disabled. No release was submitted. The isolated packages use no Internet or Play billing permission.
- Pixel 9 completed all 10 device tests. The content checks include old chart data, backup import and export, ID remapping, PNG and PDF, invalid input, interrupted exports, text rendering and two photo-style PNG layouts. The first video test found a real stall after 63 frames on the Pixel hardware encoder. With the compatible software encoder preferred for this offline export, all 112 frames were written. Android reopened the MP4 at 432 × 768, checked the duration and read the first and final frames.
- In a separate two-process run the test wrote a chart, changed the first four stitches to a cable and signalled a committed write. The host stopped only the disposable process. The next invocation read the exact cable chart and the preceding revision and removed the fixture. The terminated writer is expected to report a process interruption. This verifies recovery after a committed save. It does not promise to recover an in-flight stroke.
- Both the read-only emulator and Pixel 9 passed the full 15-test UI run covering the main surface in all 12 languages and both themes, short and wide layouts, the 300 × 400 edit and reopen loop, the four-corner photo and correction screens, a custom stitch and its mirrored selection, garment preview, swatch units, layer editing, yarn planning and stale revisions, live stitch tracking and section changes with Undo. The emulator initially timed out during instrumentation startup under load, before any test method. Ordinary cold launch succeeded in 8,414 ms. After Android package verification the 15 tests ran together in 409.174 s. The Pixel run took 55.413 s. The emulator was then shut down. These runs precede the final project resize confirmation. The Pixel run includes the enlarged crop alignment markers. The final Pixel rerun passed all 15 in 57.363 s, including cancellation and confirmation of resizing a project copy, unchanged original and unchanged project count.
- The chart test suite checks all 204 motifs for valid data, storage and placement. Reducing the accent to the main foreground, rotating and reflecting leaves 204 distinct masks. This rules out straightforward copies. It is not a judgement of artistic quality.
- The final owner build passed 1,253 JVM tests across 152 suites with zero skips, including 69 private chart tests. The APK contains 358 translated entries in each of 12 configurations. File location is app/build/chartdesigner/outputs/apk/debug/app-debug.apk. SHA-256 2D9DAEA0AF277CAE05BF4BEA36A7683C8597A11A4CAAD5C32127B04B0F34771C.

### Photograph calibration

No source photo is packaged or copied to the phone. The optional local test reads the owner's original JPEG using KNITTOOLS_CHART_PHOTO. It samples two hand-labelled regions of the same photograph and saves neither the input nor its metadata in chart files.

| Area | First alignment | Adjusted corners | Flagged for review after adjustment | Suggested spacing after adjustment |
| --- | --- | --- | --- | --- |
| Sock checks, 6 × 4 | 17 of 24 | 21 of 24 | 7 | 6 × 4 |
| Stripes, 9 × 7 sample points | 42 of 63 | 63 of 63 | 1 | 31 × 7 |

The expected colours and acceptance thresholds were unchanged after the first measurement for each region. Corner coordinates were calibrated after inspecting the misses. The second pass is **calibration on the same image**. The wider dark stripes and narrow pale stripes make the colour result sensitive to where the probes land. The stripe comparison uses nine samples across each band. It does not specify the true number of stitches across the fabric. The spacing suggestion is optional and did not set either reference grid. A separate synthetic checker exposed a harmonic tie giving 16 columns instead of eight. Choosing the lower frequency on equal strength fixed the 8 × 8 test.

### Verification boundaries

The automated checks do not prove physical fit, yarn consumption, drape, pen feel, print quality, recognition across photographs or superiority over other apps. They exercise the main editor across locales and check resource completeness, not every translation in context. Previously completed checks excluded by the repository were not repeated. The chart photo controls still have five deprecated Material slider overload warnings. The ordinary Play build was not rebuilt in this round.

### Pixel installation

The same final disposable build passed all 10 device tests again in 21.215 s. Both temporary packages were verified and removed. An in-place installation of the private Lab on Pixel 9 matched the owner APK hash above and retained UID 10199. Both databases and both WAL files matched their pre-install hashes byte for byte. The owner app remained unopened after the update. The Play package remained at version 12, UID 10399, last updated 2026-12-19 13:18:29. No commit, push or release.

## 19 December 2026 — measured shaping and fabric recognition

### Using the new controls

- Open image import. Set gauge directly or measure a swatch. Leave the row field empty to derive height from the selected edges and the stitch-to-row density ratio. An explicit row count wins. Printed-grid mode uses the entered counts. The resulting chart retains the gauge.
- For finished fabric, crop closely, set four corners and confirm the suggested or measured count. Refine alignment adjusts the corners and the curvature inside them. Undo returns to the previous frame. Compare uncertain cells with the source before saving. A suggestion can be wrong even when the yarn colours look right.
- In garment placement, apply finished dimensions in the chart's units. For a scarf use widths, for circular pieces use circumferences. Decide on ease before entering measurements. The app does not infer a body size. Intermediate row targets replace the default shaping schedule. Entering the same row again revises that target.
- Step between changes to inspect consumed and produced stitches. Increase rows use gaps between stitches. Paired decreases consume two stitches each. If an interval is too short, change the target or the available rows. Saving creates an independent chart from the visible colour pattern with new shaping instructions. Turn off shaping commands for a placement outline only. Existing structural symbols are kept in the source.
- The seven profiles are starting points. Check the join, partial repeats, mirrored instructions and actual fit. Heel turns, a thumb gusset, drape and automatic garment assembly are outside these profiles.

### Colour checks on local photos

Use KNITTOOLS_CHART_PHOTO for the original sock and stripe photograph and KNITTOOLS_CHART_PATCH for the separate dark blanket square with a red insert. The optional tests use local files only. No test image or path is embedded in the app. Each grid is fixed before scoring.

| Region | Before automatic alignment | After automatic alignment | Interpretation |
| --- | --- | --- | --- |
| Sock checks, initial corner placement | 20/24 | 24/24 | Calibration image. The earlier sampler returned 17/24 with this frame |
| Sock checks, manually adjusted corners | 24/24 | 24/24 | Same checks. Two cells flagged before alignment and none afterwards. Suggested grid 6 × 4 |
| Blanket stripes, adjusted corners | 63/63 | Not scored | Colour probes only. Suggested spacing 31 × 7 did not determine the reference grid |
| Red insert, separate photo | 55/55 | 55/55 | Eight boundary points were labelled ambiguous before testing. One flag before alignment and two afterwards |

These small samples measure colour classification in selected regions. They do not measure automatic recovery of a complete pattern. Calibration and independent probes are kept separate. The curved-grid test also checks an evenly spaced image with a brightness gradient. A small score improvement caused by pixel rounding originally moved a correctly placed corner. The minimum improvement now prevents that shift.

### Shaping and device evidence

A one-off check against the compiled placement code enumerated every pair of counts from 1 to 300 for a two-row piece in each of the seven profiles. Of 630,000 inputs, 313,950 changed counts were feasible, 2,100 were straight and 313,950 could not be made with the supported operations in one row. The independent check counted K as one input, paired decreases as two and gap increases as zero. It verified that increases sit between worked stitches and that every feasible output had the requested length in both mirror directions. The library tests additionally cover measured waists, custom sections, row transitions, yarn counts, catches and chart round trips.

Pixel 9 ran the final disposable build with 16 UI tests in 73.877 s and 10 device tests in 20.742 s. The first UI run on this build reported two failures while locating the landscape hierarchy and the swatch text field. Another instrumentation suite was also observed on the phone. All 16 passed with the same APKs after resetting only the disposable package. The cause of the transient failures was not isolated. Both disposable packages were verified and uninstalled.

- The image test applies 20 stitches and 30 rows per 10 cm to a square image with a 40-stitch width. It checks the derived 60 rows, selects the detected 8 × 8 grid, asks for alignment, reviews the result and returns to the crop.
- A separate 12 × 8 printed-grid fixture recovered all 96 centre colours across one-pixel rules. Transparent and half-transparent black pixels were composited over white. A corrupt file was rejected.
- The hat test enters 30 cm, 4 cm and 14 cm with the same gauge. It applies a target of 52 stitches at row 18, centres the colourwork and saves a copy. Reading it back confirms a 60 × 42 grid, 52 stitches at row 18, eight at the finish and no mismatched row transitions. The original remains 16 stitches wide.

### Final local checks and installation

- The broad debug run passed 1,259 tests in 152 suites, including 75 tests in the seven private chart suites. No failures, errors or skips. The first compilation stopped on a duplicated test-file tail. The rerun followed removal of the exact duplicate. Coverage includes chart editing, counter integration, gauge, measurement, yarn, sessions, locales, UI consistency, reading lines and project documents.
- All 372 translatable chart entries and their format arguments matched across the 12 XML sets. The packaged APK contained all 12 configurations for each entry. The locale test opens the editor in both themes. Full linguistic review of every screen is still outstanding.
- Pixel 9 received the in-place Charts Lab update. The installed SHA-256 matched 58813A7CFFFF429A0A9874E7AA67908E1A094F43B6CAB0743AE43ACEF68207D4. The private package retained UID 10199 and lacked internet and Play billing permissions. Both database files and both write-ahead logs were byte-identical across installation. The Play app retained version code 12, UID 10399 and its 2026-12-19 13:18:29 update time. No public or closed-testing distribution.

## 19 December 2026 — complete garments, sock heels and thumb gussets

### How to use the planner

1. Open a motif in the private editor and choose Place on garment → Create a complete pattern. Supply stitch and row gauge directly or from a measured swatch. All pieces share that gauge.
2. Select a round yoke pullover, raglan pullover, socks or mittens. Enter a collection name and finished measurements with the intended ease. The example button fills an empty form. It does not choose a size for the wearer. For socks, measure the foot from the pickup line to the end of the toe.
3. Check rounded stitch and row counts and the resulting dimensions. Preview each part, including written transitions. Save creates numbered independent charts in one database transaction. Unavailable measurements or a failed write must never produce a partial set.
4. Open the numbered parts in My Charts. Their notes include the gauge and the instructions at the join. Notes are also available from Place on garment and the project reader menu. A project attachment snapshots chart notes locally. Later changes to the library entry do not update a working copy automatically.
5. The chart uses the visible motif colours and generates new stitch instructions. The original, including hidden layers and custom commands, remains available. Recheck incomplete colour repeats and floats at changing widths. The pattern notes describe the generated version. If you edit its construction, revise the notes too.

### Construction checks

The reference gauge is 20 stitches and 30 rows per 10 cm.

- The sweater examples have 200 body stitches, 36 stitches at each cuff and 64 at each upper arm. Holding eight stitches at each of the four underarm edges leaves 296 in the yoke. Work 56 sleeve and 92 body stitches twice. The chart finishes with 50 stitches per half, 100 in all. Both yokes include the collar in their measured depth. A circular yoke distributes decreases across the fabric. A raglan shapes the two edges of each sleeve and body panel.
- The sock example has 48 stitches and a 24-row flap over 24 stitches. The square turn leaves eight heel stitches. Picking up 12 per edge and including 24 instep stitches gives 56. Four paired decreases return the round to 48. The toe leaves eight to graft. Follow the written turns between the flat heel chart and the foot chart. The turns are not full rounds for the project counter.
- The mitten example starts with 40 stitches. Six paired increases expand a one-stitch gusset to 13 within a 52-stitch round. Hold stitches 2 through 14 or 39 through 51 in working order and cast on one replacement to restore 40. Pick up the replacement at the opening with the held 13 to start each thumb at 14. Work the shared thumb chart twice.
- Full KnitTools backup preserves the local metadata. A standalone editable chart file carries its grid and instructions encoded as symbols. It excludes local collection notes and yarn IDs. Keep the written transitions with the set when sharing.

Templates do not simulate fabric tension, drape or the stretch of the neck opening. They provide a bottom-up circular sweater, a square-heel cuff-down sock and a side-gusset mitten. Try on the work and check the blocked gauge. No physical sample or competitive usability trial was performed.

### Verification of complete sets

- Pixel 9 passed 17 UI tests in 73.340 seconds and 11 device tests in 20.927 seconds on the isolated check build. Each template was created through the editor with the example dimensions and the saved charts were read independently. The four collections contained 4, 4, 3 and 5 charts respectively. The original source remained 16 stitches wide. The sock test compared the stored turn to the expected localized counts.
- All nine assembly messages were formatted with the example counts in each supported locale. The main editor was exercised in both themes. This is format and flow evidence, not native-speaker review.
- A deliberately oversized second note failed inside the transaction. No partial chart or note remained. A separate test preserved the instruction snapshot through attachment and full backup restore, without copying the original favourite flag.
- An independent local check iterated 1,751 feasible palm and thumb count pairs at their shortest supported gusset and hand intervals. It read the actual operation grid on both sides, reconciled incoming and outgoing stitches, restored the palm count with the bridge, and checked both the eight-stitch hand closure and the thumb closure of at most eight stitches.
- The first broad local run exposed a four-argument limit in the format test. The heel uses seven integer arguments. The acceptance test now supplies seven and still compares every translated placeholder with the base text. The rerun passed all 1,265 tests in 153 suites with no skips. This includes 81 private chart tests. The sweater cases cover 280 combinations of body and sleeve counts. The heel cases cover 61 valid circumferences from 16 to 256 in steps of four, with the next size rejected when the pickup round exceeds 300.
- All 413 translatable chart entries were present in each of the 12 packaged configurations, including 41 additions. The APK has no internet or Play billing permission.
- The Pixel 9 owner update matched SHA-256 6A1629D8DE8B9CE3D51CD21DEF0347AFED991294B0BFF7F76DFF0E58EB70DB51. Private UID 10199 and the hashes of both databases and both write-ahead logs were unchanged. The owner app was not launched after updating. Both disposable packages were removed. Play retained version code 12, UID 10399 and update time 2026-12-19 13:18:29. Nothing was distributed.

## More constructions and a portable set of instructions, 19 December 2026

Choose **Place on garment → Create a complete pattern** in the chart menu. Set a stitch and row gauge, select the construction and any heel or thumb variation, then enter finished measurements including the intended ease. Review the parts in working order. Export the text at this point to keep the yarn keys, chart rows and assembly instructions in one UTF-8 document. Saving the charts creates a collection, leaving the starting chart intact. Later edits to individual charts do not rewrite an exported file.

At 20 stitches and 30 rows per 10 cm the examples give these joins.

- The top-down raglan starts with 100 neck stitches. Work the half chart twice to reach 296 stitches. Holding 56 per sleeve leaves 92 per body panel. Two eight-stitch bridges give a 200-stitch body. Pick up eight to work each sleeve from 64 to 36.
- For the straight drop shoulder, each 100-stitch panel reserves 50 stitches at the neck and 25 per shoulder. An open cardigan replaces the front with two mirrored 50-stitch panels. The 64-stitch sleeve fits 48 rows on either side of the shoulder. The sleeveless version uses the entered armhole depth. These pieces have straight neck and shoulder edges.
- A 48-stitch sock can use a plain or reinforced flap with the square turn, a German short-row heel over 24 stitches divided 8 / 8 / 8, or a heel over two sets of 24 picked up after the toe. The short-row instructions are in the leg notes. Individual partial rows do not advance the chart counter.
- Both mittens and fingerless mitts support the side and inset gussets, one-sided increases and a waste-yarn opening. The example uses six paired increases or twelve single increases. For the waste-yarn opening pick up seven on each edge. The fingerless edges finish with ribbing. One thumb chart serves both hands.
- The beanie and cowl use circumference and height. The example starts with 104 stitches and the beanie closes with eight.

These are calculated patterns for finished measurements. No physical fit, yarn stretch, drape or competitive superiority has been established.

### Verification of the expanded selection

- The isolated Pixel 9 build passed 19 editor and reader tests in 100.545 seconds. The garment flows used 17 sets across 11 constructions and six additional variations. Each saved part was read back for gauge, stitch balance, kind and selected variation. The source stayed 16 stitches wide. The tests formatted the new messages in each supported language and opened the editor in both themes. They do not establish native-speaker approval of every knitting term.
- All 12 device tests passed in 21.206 seconds. The UTF-8 test wrote and read two eight-round charts, both colour codes, accented names, ordered notes and 16 direction lines. Other tests included a failed multi-part save, full project backup and restore, failed export cleanup and reopening images, PDF and video. Both disposable packages were verified and removed from the phone.
- The broader JVM run passed 1,270 tests in 153 suites, zero skipped. This includes 86 private tests and both local photo checks. The added coverage exercises 140 top-down raglan sizes against their bottom-up joins, 266 valid heel and circumference combinations, and 788 fingerless thumb and size combinations at short lengths. Of the 788, 219 must reject oversized increases before creating a chart.
- All 455 translatable entries were present in each of the 12 packaged configurations. The Lab APK has neither internet nor Play billing permission. The Pixel 9 installation matched SHA-256 0630537B545CA4CC74AB460C6399A95A9ACDC143922AB8F65C057AC5D0BBC0E2 with UID 10199. Both databases and both write-ahead logs matched their pre-update hashes. The personal Lab was left closed. Play remained at version code 12, UID 10399, last updated 2026-12-19 13:18:29. Nothing was distributed.

## Set-in sleeves, back-neck shaping and graded sizes, 19 December 2026

In **Place on garment → Create a complete pattern**, use a blocked gauge and finished measurements with ease included. The following example uses 20 stitches and 30 rows per 10 cm.

- **Set-in sleeve sweater** generates eight editable charts in working order. Each panel starts at 100 stitches. Hold four at each side and work the 92 central stitches to 76 across the shoulders. Join 13 at each shoulder, leaving 50 for the straight neckline. The sleeve grows from 36 to 64 in the round. Hold eight and work the 56 remaining stitches flat for the cap. Match its centre to the shoulder and join each set of eight underarm stitches.
- **Back neck rise** is optional on the round yoke and both raglans. Blank or zero keeps the neckline level. A 2 cm rise adds six local rows. For the top-down example, pause on round 7 after 31 stitches and mark the centre of the back. The turn distances are 25, 33 and 42 stitches past the marker in each direction. The chart uses the main yarn on that round. Read the turns in the part notes or the text export. Each pair adds two local passes. Only the completed circular round advances the project counter.
- **Number of sizes** accepts one through five. Choose three, enter 100 and 108 cm for the first and last chest measurements and leave the other final fields blank. The body counts are 200, 208 and 216 stitches. Select a size in the review to inspect its parts. Save or export includes every size, with a size index and part number. If rounded measurements coincide or a single size cannot be shaped, the whole set must be corrected before saving.

The matching calculation approximates each sloping section from its horizontal and vertical distance. It accepts a difference of at most one row height per side, excluding the separately grafted underarm. It assumes symmetrical armholes and no added sleeve-cap ease. The results are estimates until a sample has been knitted, blocked and measured. Physical fit and relative usability against competing apps remain unverified.

### Verification of fitted sleeves and grading

- The Pixel 9 isolated test build passed 20 UI tests in 107.396 seconds. The new flow saved eight charts for the set-in sweater, read both flat caps and compared the cap instructions against the actual stitch counts. The three-size raglan flow selected size 3 in preview, saved 12 charts and confirmed 200, 208 and 216 body stitches, with the six-row neck plan in all three yokes. The locale check included the new assembly instructions, turn distances and formatted seam lengths.
- All 12 device tests passed in 20.816 seconds, including transactional rollback, full backup restore, text export, media exports and cleanup. Both verified temporary packages were removed.
- The first local seam test exposed floating-point error exactly at the one-row acceptance boundary. The comparison now includes 0.00000001 mm for numerical noise. All 14 garment tests then passed. Coverage includes 96 combinations of cap and armhole measurements, 270 neckline combinations across three constructions and tests for invalid dimensions and grading in both units. Seam lengths were independently reconstructed from the rows in each chart.
- The final JVM run passed 1,273 tests across 153 suites, zero skipped. It included 89 private chart tests and both local photos. The owner APK contained all 474 translatable resources in each of 12 configurations and requested neither internet nor Play billing permission.
- The Pixel 9 owner update matched SHA-256 63C82D432A78EF7F6249876D93726145337D9D7EBFD339E0749A45E39D1A7056 with UID 10199. The app stayed closed. Both databases and both write-ahead logs retained their pre-update hashes. The Play app retained version code 12, UID 10399 and update time 2026-12-19 13:18:29. Nothing was distributed.

## Necklines and independent armholes, 19 December 2026

**Create a complete pattern** now offers a straight, round, scoop, V or square neck on a set-in pullover, drop shoulder pullover, slipover and open cardigan. A straight neck keeps the original circumference input. For other shapes enter the finished opening width and front depth. An empty or zero back depth leaves a straight back. A positive value shapes the back independently. For a V, allow enough right-side rows for all the neck decreases. The optional back-neck short rows on circular yokes and raglans remain a separate technique.

- The split notes identify the stitches to hold and the starting count for each shoulder. Each shoulder has its own editable flat chart. The first direction accounts for the parity of the preceding rows. If the neckline overlaps the armhole, both decreases can fall on one row.
- The front and back overview places the live cells of the actual charts side by side, with the right side of the fabric facing the viewer. Right and left in the instructions refer to the wearer. The overview shows the laid-flat pieces and has no simulation of fabric drape.
- For a set-in sleeve choose the emphasis independently on the right and left. A shift moves underarm stitches between front and back while preserving the total underarm and bust counts. At 20 stitches per 10 cm with an eight-stitch underarm, a 1 cm shift toward more front decreases leaves two held at the front and six at the back. The opposite emphasis exchanges those numbers. The upper panels still meet at the requested shoulder width.
- Each sleeve cap is fitted to both seam lengths before the opposite sleeve is oriented for the other arm. The instructions identify the front edge, the shoulder seam position along the bound-off top and both graft counts. The two sides of the cap end on the same row. The fit limit is one row height per edge. A setting outside the available shaping space is rejected before saving.

The shifts adjust the distribution of shaping and the underarm join. The separate height and length controls are described below. The neck finish includes instructions to pick up and bind off. The designer still chooses the pickup rate for the yarn and desired stretch.

### Verification of neckline and armhole options

- The isolated Pixel 9 build passed 21 editor and reader tests in 130.003 seconds. Four new sets were saved through the UI and their parts read back. They covered a V-neck set-in sweater with opposite shaping on the two arms (12 charts), a round-neck vest (6), a scoop-neck cardigan (9) and a square-neck drop shoulder pullover (8). The checks located both panel previews, compared the final shoulder counts and checked the cap notes against the front and back stitches held on the correct side.
- All 12 device tests passed in 19.797 seconds, including the backup, transactional save and export checks. Both disposable packages were verified and removed from the Pixel. The first compilation attempt timed out on a shared Gradle cache lock from another process. The successful run used the same checkout without the build cache.
- Seventeen garment tests passed in the targeted run. The new cases check 72 independent armhole combinations and 48 neckline, construction and back-depth combinations. The seam test reconstructs both sides from the actual decrease symbols. The assembly test checks that no live cells overlap, the split conserves stitches, the shoulder widths match and each worked colour above the hem follows the source repeat, including the reflected cardigan panel.
- The full selected JVM run passed 1,276 tests across 153 suites with no skips, including 92 private chart tests and the two local photo tests. The APK contains all 504 translatable resources in each of 12 configurations. Content and placeholders were checked automatically. Native-speaker review and fit trials are still outstanding.
- The private Pixel 9 update matched SHA-256 5B8371EC9DC2ABD51BC8162FB99F9DA003097F2195F62F4332C550DCE5AE42C9 with UID 10199. Both databases and both write-ahead logs matched the pre-update hashes. The personal installation stayed closed. Play retained version code 12, UID 10399 and update time 2026-12-19 13:18:29. Nothing was distributed.

## Unequal shoulder heights and sleeve lengths

Use the wearer’s right and left throughout. With level shoulders and matching sleeves selected, the existing measurements still generate the original pieces.

1. Choose the higher shoulder. Enter the measurements of the lower side and the vertical difference between the two shoulders. The preview shows the realised height rounded to a whole pair of rows at the selected gauge.
2. On a sweater or cardigan, choose **Measure sleeves separately** to enter cuff-to-underarm length and wrist circumference for each arm. The upper-arm circumference is shared. These controls are independent of shoulder height. The sleeve comparison aligns the two underarms even for top-down work.
3. For a size series, enter each final measurement that changes. The selected higher side applies to the whole series. Use separate sets if the higher side changes. Review each size before saving or exporting.

A 2 cm shoulder difference at 30 rows per 10 cm adds six rows. At the same gauge, 44 cm and 41 cm sleeves take 132 and 123 rows from cuff to underarm. Each sleeve has its own shaping schedule. The colour pattern meets the underarm at the same repeat row.

- **Set-in sweater and vest.** The higher shoulder extends the front and back equally. The set-in sweater recalculates both edges of the corresponding cap using the [set-in sleeve seam geometry](https://tkga.org/wp-content/uploads/issue_archives/2013/Set-In%20Sleeves.pdf#page=2). Each edge must match within one row height.
- **Drop shoulder and cardigan.** Both sides keep the same sleeve opening. The instructions give separate side seam endpoints. In the example with a 38 cm body and a raised left shoulder, the right seam ends at row 114 and the left at row 120.
- **Round yoke and raglan in either direction.** Work the [German short rows](https://www.knitpro.eu/en/usa/blog/how-to-knit-german-short-rows) centred on the selected sleeve at the wide end of the yoke. The marker is counted from the start of the full round. If back-neck rise is enabled, follow the two sequences in round order, each from its own marker. Count only full rounds in the chart. The paired passes are in the written instructions.

### Host verification of unequal shoulders and sleeves, 2026-12-19

- The private debug APK built successfully. All 1,281 selected JVM tests passed across 153 suites with no skips or failures. These included 97 private chart tests, of which 22 cover whole garments. The two existing local photo checks matched 24 of 24 sock cells and 63 of 63 blanket samples. Those two crops do not establish general recognition accuracy.
- The garment tests covered 120 combinations of flat construction, neckline, raised side and height, 72 sleeve pairs and 54 circular yoke and raglan cases. The archive test encoded and reopened all seven asymmetric sets, checking the chart contents and working direction. Portable charts exclude local yarn IDs. This host test did not exercise the Android database.
- A separate host calculation checked all seven constructions at 14 × 20, 18 × 24, 22 × 30, 25 × 36 and 28 × 40 stitches and rows per 10 cm. All 35 sets passed the row balance and height checks. The right shoulder was 2 cm higher. Sleeved examples used 44 and 50 cm lengths and 18 and 16 cm wrist circumferences. The checks allowed half a row for sleeve length, one row for paired shoulder passes and one stitch for even cuffs.
- The signed debug APK has package ID com.finnvek.knittools.chartlab and SHA-256 10503DE722AC2E0A104564AA01EC5AC2EC3FF2EFAB2D0CE53936E93F762EF7D8. It has no internet or billing permission. The packaged resources contain all 519 translatable entries in each of 12 configurations. A host stress check of long combined yoke instructions used at most 1,839 of 2,000 note characters.
- Android test sources compiled, including the new four-set save and reopen flow. No device tests ran on this build. No installation, upload or distribution took place. Device review, independent language review and physical fit after blocking remain open.

## Measurement profiles, shaping and project hand-off

### Using a profile

Choose **Place on garment** and **Create a complete pattern** on a chart. Select the construction, check the gauge and enter the measurements. The finished measurement list shows the dimensions implied by the rounded stitch and row counts. Turn on **Save measurements and motif as a profile** in the preview to save a separate snapshot with the collection name.

Open **Measurement profiles** in the library to recalculate the original motif with a different size or gauge. Choose a profile from inside another chart’s garment form to use the current colours and motif with the saved measurements and gauge. Saving makes new charts. Use a distinct collection name to keep the sets easy to tell apart. Originals, including hand edits and linked yarn cards, stay separate. Deleting a profile leaves the saved charts in place, and deleting charts leaves the independent profile in place.

The private full backup now uses Lab data version 5. Earlier backups have no profiles. Portable chart files contain the chart data only. Keep the full app backup to transfer profiles and project metadata.

### Dimensions and checks

- With chest ease enabled, enter a body measurement and one signed allowance in the displayed unit. The editable initial allowance is 10 cm or its equivalent in inches. For example, 100 cm plus 10 cm at 20 stitches per 10 cm gives 220 stitches. Negative allowances reduce the measurement. Other fields still refer to finished dimensions.
- Round yokes and both raglan directions accept hem and waist circumferences and the distance from hem to waist. The distance includes the ribbed band. Four changes per shaping round keep both halves balanced. The waist row is counted in the actual knitting direction.
- On set-in sleeves, choose separate sleeve measurements and then individual upper arms. The cuff, underarm and both cap seams are checked independently. If no narrow cap fits, the solver can widen the bind-off up to half the upper-arm stitch count while retaining the one-row-height tolerance on each edge. Some invalid combinations have an explicit range for the affected measurement.
- **Copy this size to a project** adds the selected size in the displayed order. Each generated chart is counted once. Check repeats for pairs and instructions for short rows. New tracked sections start after the current count and every existing tracked section. Nonstandard counter units stay manual unless explicitly confirmed. The operation leaves the project count, previous sections and yarn inventory unchanged.
- The A4 export covers one selected size. It includes the collection title, finished measurements, illustrated part instructions and full chart tiles with row directions and keys. The overview shows the chart in working orientation. Text export includes all sizes and written rows. The A4 book is limited to 150 pages and 150,000 chart cells in total.
- In the fabric photo review, repeat-based corrections are optional. The search compares confirmed colours horizontally and vertically. A suggested correction needs agreement from at least two matching positions. Conflicting evidence leaves the stitch alone. Applying a batch is reversible in the review. The suggestions concern colours only.

### Pixel 9 and local photo checks, 20 December 2026

- The isolated chartcheck build passed 20 editor and four reader tests in 154.161 seconds after the restore fix. The editor ran under 12 locale configurations in light and dark themes. Four sets with unequal shoulders or sleeves were saved and read back. The tests compared the front and back shoulder heights, short-row markers and cardigan seam instructions.
- The profile flow saved a shaped waist, reused the measurements with a different ease and checked that the original charts stayed unchanged. With seven rows already completed, the four new sections started at rows 8, 122, 254 and 386. The counter stayed at seven. A separate two-size check appended only the second size after two eight-row repeats ending at 52. The first attempt used 45, which the overlap guard correctly rejected.
- The first real version 4 restore exposed a missing file error. The validator now derives the missing tables from the verified archive version. The same inventory without the profile table passes for version 4 and fails for version 5. All 13 device tests passed after this fix in 93.915 seconds, including restores of versions 2 to 5, rollback, project links, every page of the fitted sweater PDF, PNG and video.
- A separate test saved an edit, wrote a checkpoint and stopped the disposable process before the test returned. After restart the current and previous designs both matched. The two test packages were removed. All device tests used the isolated app.
- Two local photos supplied three selected areas. Automatic alignment improved a rough sock crop from 20 to 24 matching stitches out of 24. Stripes matched 63 of 63 labelled points. A red motif matched 55 of 55 labelled points. These are colour checks on selected regions. They do not establish accuracy on unseen fabrics or automatic recognition of stitch types.
- The final Lab build passed 1,430 selected JVM tests in 169 suites with no skips, including 103 private chart tests and 143 backup tests. A separate run of the standard implementation with the activepolicy profile passed all 143 backup tests in 16 suites after the restore fix. The APK contains 543 translatable entries in each of 12 configurations. Independent language and physical fit checks remain open.
- The private signed debug APK installed over the earlier Pixel 9 Lab app without opening it. The device and local SHA-256 matched D43A53C9246A76866207591DC48A99373FCC343B641BFC476F06A40E92811505. Both databases and both write-ahead logs retained their original hashes. The Lab package kept UID 10199 and had no internet or billing permission. The Play package kept UID 10399, version code 13 and its original update timestamp. There was no distribution.

## Structure suggestions and fitting, 20 December 2026

### Reading fabric

Choose a finished fabric photo, crop the area to the intended grid, confirm its columns and rows, and open the review. Turn on **Find eyelets and cables**. The app searches for openings at two scales and for sustained diagonal fibres. It checks surrounding contrast and discounts the valleys between plain knit columns. Suggestions are limited to 256 per crop. A smaller area and a close, evenly lit photograph are preferable to an entire garment.

The frame shows the proposed location. Choose **Place stitches manually** to add either stitch type at the selected cell. This mode opens automatically when no suggestions are found. Tap near the edge of the detail to move across the chart. Return to suggestions to resume the same item. Tap the image to move it. Each eyelet is paired with an adjacent decrease, shown in visual left-to-right order. For a cable, choose which pair passes in front. Arrows leave a suggestion unconfirmed. White dots mark accepted stitches. Undo reverses a whole pair or crossing. Select **Use the first colour for the whole chart** to ignore shadows in a single-colour piece. Return to cropping resets the review. Check the finished symbols against the original before knitting.

A visible opening does not identify the original increase or the location of its decrease. Four-stitch cables are one possible interpretation. The app cannot recover hidden strands or a complete pattern from a photograph. Lace and cables may overlap or be missed in a mixed fabric.

### Fitting a top

Open a whole-garment preview and select **3D fitting preview**. Use the front, back and side controls or drag horizontally. Change the wearer's chest measurement with the minus and plus controls to hold it constant across sizes. Reset uses the current finished measurement less the entered allowance. Without an allowance it starts at the finished measurement. The estimated minimum stretch is the difference divided by the finished chest, rounded up to a whole percent. Measurement changes in the viewer affect neither source measurements nor project counts.

The seven upper-body constructions use the generated charts, shaping, independent sleeves and gauge. The preview wraps the rows around elliptical cross sections and draws the surfaces in depth order. Arm position, folds and the join between sleeve and shoulder are approximations. The model does not measure fibre elasticity, seam tension or fabric weight. Check a washed swatch and the garment on the intended wearer.

### Reproducible source checks

`ChartToolsTest.structureFamiliesAcrossLightingAndGridSizes` uses an optional local directory supplied as `KNITTOOLS_CHART_SWATCHES`. The table gives the file number for each JPEG. Use the original files for 0–4 and the Commons 960-pixel-wide versions for 5–28. File 8 is locally named 8.jpg. The test crops and three sampling grids per source are defined in the test. The app and repository contain no downloaded images.

| ID | Wikimedia Commons source | Credit | Licence | Subject |
| --- | --- | --- | --- | --- |
| 0 | [Knit Texture Eyelet Lace.jpg](https://commons.wikimedia.org/wiki/File:Knit_Texture_Eyelet_Lace.jpg) | beep1o | [CC BY-SA 2.0](https://creativecommons.org/licenses/by-sa/2.0/) | Eyelet lace |
| 1 | [Zopfmuster 2.jpg](https://commons.wikimedia.org/wiki/File:Zopfmuster_2.jpg) | Ryj | public domain | Cables |
| 2 | [Knitcable.jpg](https://commons.wikimedia.org/wiki/File:Knitcable.jpg) | Mollie Taylor | [CC BY 2.5](https://creativecommons.org/licenses/by/2.5/) | Cables |
| 3 | [Knit stockinette stitch.jpg](https://commons.wikimedia.org/wiki/File:Knit_stockinette_stitch.jpg) | Kawan856 | CC0 | Stockinette |
| 4 | [Garterstitch.jpg](https://commons.wikimedia.org/wiki/File:Garterstitch.jpg) | mollie knits | [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) | Garter |
| 5 | [Portion de tricot en point mousse et torsarde.jpg](https://commons.wikimedia.org/wiki/File:Portion_de_tricot_en_point_mousse_et_torsarde.jpg) | Lunagrouh | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Cable and garter |
| 6 | [Knitting lace with notes.jpg](https://commons.wikimedia.org/wiki/File:Knitting_lace_with_notes.jpg) | Lisa Risager | [CC BY-SA 2.0](https://creativecommons.org/licenses/by-sa/2.0/) | Lace |
| 7 | [Braided cable close up.jpg](https://commons.wikimedia.org/wiki/File:Braided_cable_close_up.jpg) | Psiĥedelisto | CC0 | Braided USB cord, negative control |
| 8 | [Stockinette example front.JPG](https://commons.wikimedia.org/wiki/File:Stockinette_example_front.JPG) | Pschemp | [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/) | Stockinette |
| 9 | [Ribbing after blocking by WordRidden.jpg](https://commons.wikimedia.org/wiki/File:Ribbing_after_blocking_by_WordRidden.jpg) | WordRidden | [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) | Ribbing |
| 10 | [Moss stitch.jpg](https://commons.wikimedia.org/wiki/File:Moss_stitch.jpg) | Jilted Ballerina | [CC BY 2.0](https://creativecommons.org/licenses/by/2.0/) | Moss stitch |
| 11 | [Niebling Lace Lyra completed.jpg](https://commons.wikimedia.org/wiki/File:Niebling_Lace_Lyra_completed.jpg) | Teresacurl | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Open lace |
| 12 | [Hand knit hat with cable stitch pattern.jpg](https://commons.wikimedia.org/wiki/File:Hand_knit_hat_with_cable_stitch_pattern.jpg) | Nadav Spiegelman | [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) | Cable hat |
| 13 | [Knitted Lace shawl - detail.jpg](https://commons.wikimedia.org/wiki/File:Knitted_Lace_shawl_-_detail.jpg) | Jill Robidoux | CC BY 2.0 | Fine shawl lace |
| 14 | [Knitting faggoting 001.jpg](https://commons.wikimedia.org/wiki/File:Knitting_faggoting_001.jpg) | Linda Spashett (Storye book) | CC BY 3.0 | Openwork on the needles |
| 15 | [Flätstickning.jpg](https://commons.wikimedia.org/wiki/File:Flätstickning.jpg) | Hobbsansak | CC BY-SA 4.0 | Grey cables |
| 16 | [Lavoro a nodi su maglione, fatto ai ferri.jpg](https://commons.wikimedia.org/wiki/File:Lavoro_a_nodi_su_maglione,_fatto_ai_ferri.jpg) | PROPOLI87 | CC BY-SA 4.0 | Red cables |
| 17 | [Ribbstickning.jpg](https://commons.wikimedia.org/wiki/File:Ribbstickning.jpg) | Hobbsansak | CC BY-SA 4.0 | Grey ribbing |
| 18 | [Blue wool texture.jpg](https://commons.wikimedia.org/wiki/File:Blue_wool_texture.jpg) | M0tty | CC BY-SA 3.0 | Blue garter |
| 19 | [Frosted Ferns doily.jpg](https://commons.wikimedia.org/wiki/File:Frosted_Ferns_doily.jpg) | Teresacurl | CC BY-SA 4.0 | Fine white lace |
| 20 | [WoolSweat.jpg](https://commons.wikimedia.org/wiki/File:WoolSweat.jpg) | Liralen Li | CC BY-SA 2.0 | Dark wool with cables |
| 21 | [Stockinette.jpg](https://commons.wikimedia.org/wiki/File:Stockinette.jpg) | Mollie Taylor | CC BY 2.0 | Red stockinette |
| 22 | [Rätstickning.jpg](https://commons.wikimedia.org/wiki/File:Rätstickning.jpg) | Hobbsansak | CC BY-SA 4.0 | Grey garter |

The first seven photographs were used during initial development. Later examples exposed false lace on ribbing and garter, misclassified crossings on open mesh and missed cables in dark wool. Further changes use directional contrast, repeated shadows and the contrast of the fabric against its backing. The first 23 sources form the development set. The earlier results below predate the lighting changes. For the six additional sources and the current acceptance checks, see the lighting section. Two separately supplied local photographs still test colour sampling.

### Photo results

The stricter count below requires at least one proposal of the intended family and no proposals of the other family. On plain stitches, ribbing, moss stitch, garter or the control cord the expected result is an empty list. Each crop uses its designated grid and two variations at 80% and 120%, rounded down. The extra brightness runs multiply each input RGB channel by the indicated factor, truncate and clamp before sampling.

| Brightness | Knitting photos with expected result | Braided cord with no suggestions |
| --- | --- | --- |
| Original | 62 of 66 | 3 of 3 |
| 80% | 57 of 66 | 2 of 3 |
| 120% | 54 of 66 | 2 of 3 |

At original brightness all 22 photos met the criterion on their designated grid. Fine lace 13 had no marks on the coarser grid, white lace 19 had none on the finer grid, and dark wool 20 had none on either alternative. At altered brightness, dark lace could look like a crossing and bright ridges could look like openings. These examples informed tuning. They cannot establish accuracy on unseen photographs, individual stitch positions or crossing directions.

### Fitting checks

An additional local sweep generated 345 measurement sets over the seven tops, applicable necklines, left shoulder lift and separate sleeve lengths where supported. It used 86%, 100% and 112% of the example sizes at 14 × 20, 18 × 24, 22 × 30, 25 × 36 and 28 × 40 stitches and rows per 10 cm. Of these, 23 exceeded the chart size limit. All 322 in range produced nonempty 96 × 96 views with clear borders at 0°, 45°, 90°, 135°, 180° and 270° (1,932 frames). This verifies rendering bounds. Fit after washing, actual stretch, printed scale and review by native-speaking knitters remain unverified.

### Pixel 9 verification

The final disposable offline build, SHA-256 `275F6540BDD6811C563B9489D3D8FB46D02845F6482AD31FFF0BC4063BA66122`, passed the following tests on the physical Pixel 9 over wireless debugging.

- 26 interface tests in 162.962 seconds. These include the editor in 12 locales and both themes, reviewing and undoing a proposed eyelet, switching to manual cable placement, working from a photo with no suggestions, front and back fitting views, reopening garment sets and following the project counter.
- 14 device tests in 25.090 seconds. These include rendering and chart round trips, translated formatting, backup and recovery, project links and exports. The test app and instrumentation were removed and their absence verified.

The final local run passed 1,435 tests in 170 suites with zero errors, failures or skips. This included 108 private chart tests, the two local photographs and all 69 subject and grid combinations in the public regression set. The test and owner APKs each contained 554 translatable chart resources across all 12 supported locales. No repeat checks of 320 dp, 200% font scaling or TalkBack were run under the repository exclusion.

The signed owner APK at `app/build/chartdesigner/outputs/apk/debug/app-debug.apk` matched the installed Pixel 9 package `com.finnvek.knittools.chartlab` with SHA-256 `29C3A6E42FBADD8ADBE712558B69E3C40320FDC7FE98547D3046A287121E0987`. Neither internet nor billing permission was present. The in-place update preserved both database and both write-ahead log hashes. The Lab retained UID 10199 and was left closed. The separate Play app retained UID 10399, version code 13 and update time 2026-12-20 16:50:07. No release or distribution was performed.

## Reading fine yarn in variable light, 20 December 2026

**Knitted fabric → Correct over photo → Find eyelets and cables** uses local brightness correction automatically. Turn on **Enhance detail in greyscale** to see the corrected luminance while placing stitches. Turn it off to compare the original. Neither view changes the yarn palette, the crop, the original pixels nor the current edits. Tap Undo to reverse an accepted pair or cable.

The detector measures the 2nd and 98th percentiles over overlapping windows of eight stitch pitches. It interpolates the local levels and bounds the contrast gain. A second gradient spacing checks whether a diagonal extends beyond individual strands. At high density a smaller opening detector requires a uniform two-by-two core surrounded by contrasting pixels. A single speck is insufficient. The source must have at least 5.5 pixels per grid interval and the rectified sample must retain at least six. A closer crop with eight or more source pixels is preferable. Chart and photo limits have not changed.

### Lighting comparison

The same crops, three grids per photo and family criterion were applied to the previous and current code. Lighting variations operate on the rectified source in memory. Fractions below count image and grid pairs. Independent photos were selected after the changes to the detector. Each image appears repeatedly, so these are correlated regression checks on 28 photographs. They do not measure how many stitches were recovered correctly.

| Condition | Earlier, 22 photos | Current, 22 photos | Earlier, six additional photos | Current, six additional photos |
| --- | ---: | ---: | ---: | ---: |
| Original | 62/66 | 65/66 | 12/18 | 14/18 |
| 80% brightness | 57/66 | 65/66 | 13/18 | 17/18 |
| 120% brightness | 54/66 | 65/66 | 15/18 | 17/18 |
| 55% brightness | 45/66 | 65/66 | 12/18 | 14/18 |
| Left to right, 48% to 113% | 55/66 | 65/66 | 12/18 | 14/18 |
| Diagonal shadow, 60% on one side | 55/66 | 64/66 | 12/18 | 13/18 |
| Warm light | 59/66 | 65/66 | 13/18 | 17/18 |
| Low contrast | 45/66 | 63/66 | 12/18 | 14/18 |
| Total | 432/528 | 517/528 | 101/144 | 120/144 |

Warm light scales RGB by 0.85 and then by 1.2, 1.0 and 0.65 respectively. Low contrast uses 52% of each channel plus 65 on an 8-bit scale. The braided cord control is excluded from both photo groups. It gave no suggestions in all 24 current checks. The independent set had one case with incorrect suggestions, down from 20. The other 23 misses gave no suggestions. On fine lace samples 13 and 19 the family match improved from 13/48 to 48/48.

The developer-set position check compares sets of (cell, operation) with each photo's original light at the same grid. The sum of intersection sizes divided by the sum of union sizes increased from 34.1% to 84.3% at 55% brightness. This measures repeatability, not correctness. Positions on the independent photos still change noticeably, particularly under low contrast (16.5% overlap versus 26.2% before). Do not rely on an individual crossing direction or infer a whole pattern without review.

Known misses include the coarsest grid on dark wool 20, some low-contrast lace and the draped shawl 24. A sharp diagonal shadow caused false marks on ribbing 9 and on shawl 23. The brightness runs simulate changes to photos and cannot stand in for every camera, physical light source or yarn. Use a straight section in diffuse light, confirm the grid and add missing pairs by hand.

### Additional photo sources

| ID | Wikimedia Commons source | Credit | Licence | Subject |
| --- | --- | --- | --- | --- |
| 23 | [Knitting moss-and-fern shawl.jpg](https://commons.wikimedia.org/wiki/File:Knitting_moss-and-fern_shawl.jpg) | Lisa Dusseault | CC BY 2.0 | Fine lace on the needles |
| 24 | [Spring Thaw Shawl.jpg](https://commons.wikimedia.org/wiki/File:Spring_Thaw_Shawl.jpg) | distelfliege | CC0 | Draped lace |
| 25 | [Close up of multi-coloured knitting stitches.jpg](https://commons.wikimedia.org/wiki/File:Close_up_of_multi-coloured_knitting_stitches.jpg) | Brian Sawyer | CC BY-SA 2.0 | Multicolour stockinette |
| 26 | [Green wool texture.jpg](https://commons.wikimedia.org/wiki/File:Green_wool_texture.jpg) | Antoine Motte dit Falisse (M0tty) | CC BY-SA 3.0 | Green wool texture |
| 27 | [Trico.jpg](https://commons.wikimedia.org/wiki/File:Trico.jpg) | Ana Ramos | CC BY-SA 2.0 | Cable swatch |
| 28 | [Lavoro ai ferri a punto legaccio.jpg](https://commons.wikimedia.org/wiki/File:Lavoro_ai_ferri_a_punto_legaccio.jpg) | PROPOLI87 | CC BY-SA 4.0 | Garter stitch |

### Verification on Android

The offline disposable APK (`A326F464A0E34CB8E5807F15525586ECC5697A8A3AF3816A32E13905ADF31A4B`) passed 14 device tests in 121.033 seconds and 26 interface tests in 163.547 seconds on the physical Pixel 9. The eyelet review test toggles the new enhanced view around an edit, switches back to the original and verifies Undo. The other tests cover manual placement, repeat correction, returning to crop, chart creation, reader and project integration, all languages in light and dark themes, storage and recovery.

Five focused tests passed on a separate temporary Android 16 emulator. Its System UI displayed a not-responding dialog during the first pass. The second pass completed without that dialog in 98.8 seconds. The temporary packages were removed and the emulator shut down. The repository exclusions for 320 dp, 200% font scaling and TalkBack remain in effect.

Both APKs included 555 translatable chart resources across all 12 supported locales. The owner APK (`F350A6B40DB9D9118D4A7BFF63B6904712E96CB4DC354CC507C649CBCC67D9B1`) passed signature verification and matched the installed Pixel 9 Lab package. Both database and both write-ahead log hashes were unchanged. Play version code 13 retained its update time of 2026-12-20 16:50:07. No release or distribution.

The additional host stress run used a synthetic 1,600 × 1,600 input with a repeated dark spot and a brightness ramp. It checked the bounded output, the size of the greyscale buffer and preservation of the source at square grids of 100, 160, 200 and 246 cells and at the 300 × 400 limit. At the limit the sample was insufficient for automatic proposals. This was a bounds check, not a count of correctly classified stitches.

The final host run passed 1,437 tests in 170 suites, including 110 private editor tests. No failures, errors or skips were recorded. The automated test reproduced the 528 development cases, 24 negative controls and 144 additional cases above. User-supplied photographs stayed local. The labelled sock patch matched 24/24 colours, a rough patch improved from 20/24 to 24/24 after alignment, blanket stripes matched 63/63 and the separate red insert matched all 55 unambiguous colour labels before and after alignment. These colour checks do not verify individual stitch operations.
