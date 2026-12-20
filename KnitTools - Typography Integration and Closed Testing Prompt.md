# KnitTools — Complete Typography Integration, Visual Consistency and Closed Testing Preparation

## 1. Assignment

Complete the integration, correction and verification of the existing
KnitTools typography improvements and the previously implemented
closed-testing features.

The application is currently in Google Play closed testing.

The objective is to produce one coherent, thoroughly verified local
implementation containing the approved improvements while preserving
the existing KnitTools visual identity, functionality and user data.

Complete the entire assignment autonomously.

Work through the stages in this document sequentially. Implement one
stage at a time, verify it, correct any problems discovered in that
stage, and only then continue to the next stage.

Do not implement every stage simultaneously.

Do not stop after producing a plan, an audit or a list of findings.

Do not request routine implementation decisions, device confirmation
or approval between stages.

I do not have time to supervise individual implementation decisions.

Use your professional judgement, the existing application design,
the approved visual references and the requirements below.

Continue until all stages have been completed and verified, unless
there is a genuine technical blocker that cannot be resolved within
the authorized scope.

Communicate with me in Finnish.

Keep source-code identifiers, filenames and code comments in English.

---

# 2. CRITICAL RELEASE BOUNDARY — EXCLUDE THE CHART DESIGNER

THIS IS A MANDATORY RELEASE REQUIREMENT.

The Colourwork Chart Designer, also referred to as the chart editor,
chart reader, chart designer, kaavioeditori or kaavaeditori, is a
separate future feature.

It will be released ONLY AFTER Google Play closed testing has ended
and I have explicitly authorized its integration.

It must remain completely separate from the work performed under
this assignment.

## 2.1 Known chart designer development location

The separate development worktree is currently located at:

C:/Users/EmmaH/.codex/worktrees/chart-designer/KnitTools

Its branch is:

codex/chart-designer

Its implementation currently includes an isolated experimental
source directory:

app/src/chartdesigner/

It also contains its own changes to:

app/build.gradle.kts

Known implementation identifiers include:

- ChartLabActivity
- ChartEditing
- ChartLayout
- ChartCodec
- LabChartDatabase
- ChartLibrary
- ChartLibraryModel
- ChartLibraryScreen
- ChartCanvas
- ChartControls
- ChartMeasurements
- ChartModel
- ChartOperations
- ChartWriter
- KnittedFabric
- ShadeDialog
- ChartTrialTest
- chartLab
- chartdesigner
- .chartlab
- strings_chart.xml
- chart_lab_icon.xml

The experimental Gradle profile is:

-Pknittools.isolatedTest=chartdesigner

Do not invoke this profile.

## 2.2 Absolute exclusions

Do not:

- Merge the chart designer branch.
- Cherry-pick chart designer commits.
- Copy any chart designer implementation.
- Copy its Gradle configuration.
- Copy its manifest.
- Copy its isolated test configuration.
- Copy its database, repositories or domain models.
- Copy its tests.
- Copy its resources or translations.
- Add chart designer navigation destinations.
- Add chart designer buttons, menu entries or shortcuts.
- Add chart designer settings.
- Add chart designer feature flags.
- Add chart designer dependencies.
- Introduce chart designer database migrations.
- Introduce chart designer analytics events.
- Add promotional or onboarding references to the chart designer.
- Include chart designer code behind a disabled feature flag.
- Include experimental chart designer code in the closed-testing
  integration branch.
- Include any chart designer implementation in an APK or AAB.
- Modify, clean, delete, reset or otherwise disturb the separate
  chart designer development worktree.

The editor must remain entirely outside this integration.

Hiding its entry point is insufficient.

The implementation itself must remain excluded.

## 2.3 Untracked chart designer documents and images

The older KnitTools working directory also contains unrelated
untracked development material.

Known examples include:

KnitTools - Colourwork Chart Designer - Implementation Plan.md
knittools-chart-editor.png
knittools-chart-reader.png
knittools-knitted-preview.png

Do not transfer these files into the integration worktree.

Do not delete or modify them.

Do not treat their presence as authorization to implement the
chart designer.

## 2.4 Preserve existing unrelated chart functionality

KnitTools already contains legitimate production features whose
names contain the word "chart".

For example:

- Chart Symbols
- Size Charts
- Insights charts
- Existing statistical visualizations
- Existing pattern and PDF reading functionality
- WebPatternEditorScreen

These must remain functional.

Do not remove existing production functionality merely because its
name contains "chart", "editor", "pattern" or similar terminology.

Distinguish the experimental Colourwork Chart Designer from existing
production features through actual source inspection.

## 2.5 Mandatory exclusion verification

Verify the exclusion at three separate points.

1. Before selecting the integration base.
2. After completing the integration.
3. During final release-readiness verification.

Inspect at least:

- Git history and ancestry where relevant.
- Working-tree changes.
- Untracked files.
- Gradle configuration.
- Source sets.
- Android manifests.
- Navigation destinations.
- Application entry points.
- Resources.
- Dependencies.
- Database schemas and migrations.
- Debug and release source directories.
- Generated merged manifests.
- The contents of the APKs actually built during this task.
- Any release artifact produced during this task.

Use appropriate Android build and inspection tools.

Do not rely exclusively on a filename search.

Do not claim to have inspected an AAB or release APK that was never
built.

If the proposed integration base already contains the experimental
chart designer, investigate and select an appropriate clean base
that preserves the legitimate closed-testing changes.

Do not silently remove unrelated production functionality.

Do not damage the separate experimental worktree.

The final report must contain an explicit section titled:

Kaavioeditorin poissulkeminen

State exactly how its exclusion was verified and distinguish
source-level verification from packaged-artifact verification.

---

# 3. Repository instructions and working rules

Read the applicable repository instructions before making changes.

Inspect:

- AGENTS.md
- CODEX.md
- CLAUDE.md
- .claude/rules/ui.md, if present
- Relevant Gradle configuration
- Existing Compose components
- Existing typography definitions
- Existing UI consistency tests
- Existing instrumentation tests
- Existing release and isolated-test configuration

Follow the actual project architecture and conventions.

Use the current repository as the authority for implementation
details and technology versions.

The project uses Kotlin, Jetpack Compose and Material 3.

Preserve its existing architecture, navigation structure, Room
database, DataStore, Hilt configuration and application behavior.

Do not introduce unrelated:

- Dependency upgrades
- Toolchain upgrades
- Architecture changes
- Navigation migrations
- Database migrations
- Design-system replacements
- Feature redesigns
- Large refactors
- New external services
- Artificial intelligence functionality

The application intentionally excludes AI-backed functionality,
voice commands and previously removed features.

Do not restore them.

Perform the minimum sufficient changes required to complete and
prove the requested outcome.

Preserve all existing user work.

---

# 4. Existing working trees and integration problem

There are currently separate local working trees containing
different parts of the desired implementation.

Do not assume that the current directory contains every required
feature.

## 4.1 Typography implementation

Location:

C:/Dev/KnitTools

Branch:

codex/korjaa-minimatch-110

Previously observed HEAD:

9ca99e72

This working tree contains the existing uncommitted typography
implementation covering stages 01–24.

It also contains unrelated pre-existing modifications and untracked
files.

A previous inspection found approximately 91 modified tracked
application source files and four important untracked Kotlin files.

The important untracked files include:

app/src/androidTest/java/com/finnvek/knittools/ui/navigation/BottomNavigationTypographyTest.kt

app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ProjectYarnCardPresentationTest.kt

app/src/androidTest/java/com/finnvek/knittools/ui/screens/library/MyYarnTypographyTest.kt

app/src/main/java/com/finnvek/knittools/ui/screens/counter/YarnCardAction.kt

Verify their current existence and contents.

Do not lose these files through a diff-only transfer.

## 4.2 Yarn, PDF and photo improvements

Location:

C:/Users/EmmaH/.codex/worktrees/knittools-yarn-pdf-photo/KnitTools

Branch:

codex/knittools-yarn-pdf-photo

Previously observed HEAD:

b254b86d

This working tree contains newer application code and uncommitted
implementations of:

1. Yarn dye-lot visibility.
2. Direct project PDF access from the counter.
3. Full-screen yarn photo preview with zoom and pan.
4. Related translations and regression tests.

A previous inspection found approximately 29 local application
source changes.

Important untracked test files include:

app/src/androidTest/java/com/finnvek/knittools/ui/ClosedTestingEvidence.kt

app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/CounterPdfShortcutTest.kt

app/src/androidTest/java/com/finnvek/knittools/ui/screens/yarncard/YarnPhotoPreviewTest.kt

Inspect the actual implementation and preserve all relevant files.

## 4.3 Known version divergence

During the previous review, the locally available origin/main was:

b254b86d

It was 59 commits ahead of the older typography branch.

These values are historical observations.

Recheck the current state before proceeding.

Inspect:

- git status
- git branch
- git worktree list
- git log
- git diff
- git diff --cached
- Untracked application files
- Branch ancestry
- Merge bases
- Existing remote-tracking references
- The current remote main reference through read-only inspection
  when available

Do not assume that the local branch named main is current.

Do not assume that branch HEAD contains uncommitted work.

The older typography implementation must not overwrite newer
application behavior.

A previous read-only patch applicability check found problems in
11 files.

These included:

- ProjectYarnUsageRuntimeTest.kt
- FormSheet.kt
- YarnCardPickerSheet.kt
- CounterScreen.kt
- CounterViewModel.kt
- YarnUsageRow.kt
- InsightsSections.kt
- PatternAnnotationLayerPanel.kt
- PatternImageImportSurface.kt
- ProjectOverviewSections.kt
- YarnCardDetailScreen.kt

Some differences may represent functionality already implemented
in both working trees.

Investigate the actual differences.

Do not assume that all eleven are genuine merge conflicts.

Do not blindly apply the complete typography patch.

Do not replace newer application files with complete older copies.

Integrate changes according to their intended behavior.

---

# 5. Safe integration workspace

Create a dedicated integration worktree on a separate feature
branch using the verified appropriate current closed-testing base.

Preferred branch:

codex/knittools-typography-integration

Preferred location:

C:/Users/EmmaH/.codex/worktrees/knittools-typography-integration/KnitTools

If this branch or directory already exists, inspect it before
deciding whether it belongs to this task.

Never overwrite existing work.

Use the appropriate Codex worktree attachment mechanism when
available so the new integration workspace remains accessible.

Keep the two original source working trees intact.

Keep the separate chart designer working tree completely untouched.

Do not use destructive Git operations.

Do not use:

- git reset --hard
- git clean
- Destructive checkout operations
- Automatic stashing of user changes
- Force operations
- Broad directory replacement
- Blind recursive copying
- Automatic merging of entire feature branches

Do not copy unrelated attachments, screenshots, planning files,
temporary files, credentials or ignored build products.

Do not change the default branch.

Do not commit.

Do not push.

Do not create a pull request.

Do not publish to GitHub or Google Play.

Leave the completed implementation as local uncommitted changes
in the dedicated integration worktree.

---

# 6. Existing visual references

The previous implementation was based on approved visual designs.

Inspect the actual reference material before making visual changes.

Reference root:

C:/Users/EmmaH/.codex/visualizations/2026/12/12/01a26b7a-5aa5-7292-8b3c-c2c500694c9b

## 6.1 Original implementation plan

Read:

typography/KnitTools-Typography-Implementation-Plan.md

Inspect:

typography/index.html

This material documents the existing typography proposal and
the original 24 implementation stages.

Use it as historical design and implementation context.

Do not restart the original 24-stage implementation.

Much of that work has already been completed.

The stage sequence in the current prompt governs this task.

## 6.2 Approved action-button design

Inspect:

knittools-actions-readable.html

knittools-actions-readable.png

These are important visual references for:

- Button outlines
- Button colors
- Button shapes
- Icon treatment
- Text size
- Text weight
- Vertical rhythm
- Alignment
- Light theme
- Dark theme

The final approved direction is:

Light theme:

Use the approved light-theme A appearance.

Dark theme:

Use the approved outlined appearance based on alternative B.

All relevant yarn actions must have the outlined treatment.

Do not use an orange-filled Save button.

Do not use the dark filled-button alternative.

All equivalent actions must share the same left alignment.

## 6.3 Earlier implementation evidence

Read:

typography-review/stages-04-24/Tarkistusvaiheet.md

Inspect the existing screenshots in:

typography-review/stage-01/

typography-review/stages-02-03/

typography-review/stages-04-24/

Important individual references include:

typography-review/stage-01/01-my-yarn-fi-dark-long-after.png

typography-review/stages-02-03/03-project-yarn-fi-dark-after.png

typography-review/stages-02-03/03-project-yarn-fi-light-after.png

typography-review/stages-02-03/03-project-yarn-fi-dark-stored.png

typography-review/stages-02-03/03-project-yarn-fi-light-stored.png

The earlier stages 02–03 contain the important evidence showing
multiple yarn action buttons together.

The later stage 04–24 before screenshots already include some
earlier typography improvements.

Do not mistake these for the original Google Play appearance.

## 6.4 Existing screenshot matrix

The historical screenshot gallery contains before-and-after
captures for the following views:

01-projects
06-new-project
09-project-overview
11-yarn-usage
17-counter
20-tools
21-measurements-gauge
30-library
36-my-yarn
39-yarn-card
50-insights
60-settings

The filename convention is:

{screen}-fi-{light|dark}-{before|after}.png

Inspect the relevant historical images.

They provide visual context and comparison material.

They do not prove that the newly integrated implementation works.

## 6.5 Owner-supplied Google Play reference

Inspect:

C:/Users/EmmaH/Downloads/Screenshot_20261213-005132.png

This screenshot represents the application as experienced by
the owner in the existing Google Play version.

Pay attention to:

- Actual project cards
- Realistic project names
- Fabric thumbnails
- Screen density
- Existing floating Add actions
- Trial information
- Overall visual balance

## 6.6 Existing realistic demonstration content

Additional reference material is available under:

C:/Dev/KnitTools/screenshots/pixel-9-julkaisukuvat-2026-12-04-kierros-3/fi/

Use the established presentation style and realistic demonstration
content when creating verification fixtures.

Examples include:

- Forest Cardigan
- Moss Stitch Cowl
- Sunday Socks
- Patchwork Blanket
- Linen Market Bag

Use representative synthetic project data, yarn photographs,
fabric thumbnails, multiple list items and realistic content.

Do not use the owner's personal application database or private
photographs for instrumentation testing.

---

# 7. Mandatory visual principles

The result must look unmistakably like KnitTools.

Preserve:

- Barlow Semi Condensed
- Existing KnitToolsFontFamily
- Existing application colors
- Existing light and dark themes
- Warm cream and natural brown light-theme surfaces
- Existing dark olive and charcoal surfaces
- Existing orange accents
- Existing section-label styling
- Existing rounded shapes
- Existing fabric swatches
- Existing cross-stitch icons
- Existing navigation structure
- Existing visual hierarchy
- Existing screen organization
- Existing application personality

Do not introduce a generic Material redesign.

Do not replace the application font.

Do not introduce unrelated:

- Gradients
- Decorative shadows
- New accent palettes
- Additional card layers
- Unnecessary borders
- New illustrations
- Large decorative icons
- Excessive empty space
- Dashboard-style redesigns
- Website-style controls

The visual objective is better readability and clearer interaction
within the existing KnitTools design.

Typography must remain consistent across the entire application.

Do not solve a local wrapping problem by arbitrarily shrinking
the text on that individual screen.

Prefer the existing shared typography roles and components.

Use the approved implementation plan to determine appropriate
typography roles.

Where applicable, the intended visual direction includes:

- Approximately 18 sp for important list and card names.
- Approximately 16 sp for normal readable content.
- Approximately 16 sp for important card actions.
- Approximately 14 sp for appropriate secondary information.
- Smaller typography only where genuinely justified by the role
  and available space.

Do not blindly apply these sizes to every element.

Preserve intentional exceptions such as counter numerals, compact
navigation and legitimately compact badges.

Do not globally enlarge the theme without inspecting all affected
components.

---

# 8. Device authorization and testing restrictions

SAMSUNG IS EXPLICITLY AUTHORIZED.

A physical Samsung phone is connected and available for this work.

Use the connected Samsung for device verification.

Do not ask me to confirm the phone.

Do not ask whether Samsung may be used.

Do not wait for device-selection approval.

Identify the connected Samsung through ADB and verify its
manufacturer, model and serial before issuing device commands.

Use explicit serial targeting for every device operation.

For example:

adb -s <verified-samsung-serial> ...

Do not use:

- Pixel
- Any other physical phone
- Android Emulator
- Android Virtual Device
- An emulator fallback
- Generic device commands that may target multiple devices
- Unrestricted connectedDebugAndroidTest execution across devices

If the authorized Samsung becomes unavailable, continue all
independent local work and verification.

Retry reasonable non-destructive connection checks.

Do not switch to another device.

Report genuinely blocked Samsung verification accurately.

## 8.1 Existing project-specific testing exclusions

The project-specific AGENTS.md instructions explicitly exclude
repeating previously completed checks unless separately requested.

Do not rerun:

- 320 dp width checks
- 200% font-scale checks
- Combined 320 dp and 200% checks
- TalkBack verification

This assignment does not request those checks.

Inspect:

config/manual-layout-device-tests.txt

Inspect actual instrumentation test methods before execution.

Avoid triggering excluded checks indirectly through broad suites.

Use normal device settings and relevant supported widths such as
360 dp and the actual Samsung width where appropriate.

A Compose test fixture may constrain its own content width
without changing system-wide device settings.

Do not change the owner's device font size, density, resolution,
global theme, language or accessibility settings.

Use isolated application-level configuration where necessary.

## 8.2 Protect the installed Google Play application

Use the project's verified isolated test build configuration.

The previously used configuration was:

-Pknittools.isolatedTest=activepolicy

The expected isolated application identifier was:

com.finnvek.knittools.activepolicytest

Verify these values against the current Gradle configuration.

Verify the generated application and instrumentation package
identifiers before installing anything.

Use the actual configured instrumentation runner.

An example build command, subject to repository verification, is:

.\gradlew.bat '-Pknittools.isolatedTest=activepolicy' :app:assembleDebug :app:assembleDebugAndroidTest

Never overwrite, uninstall, clear, reset or modify the owner's
normal Google Play installation.

Never touch the chart designer test application.

Never remove unrelated existing test installations.

Use only positively identified task-owned test packages.

Remove disposable task-owned test installations after verification.

Preserve existing application data.

---

# 9. Execution sequence

Complete the following stages in order.

Each stage must include:

1. Inspection of the actual current implementation.
2. Identification of confirmed problems.
3. A focused implementation.
4. Relevant regression tests.
5. Visual verification where the change affects visible UI.
6. Corrections for problems introduced or exposed by that stage.
7. A short Finnish progress update before continuing.

Continue automatically after completing each stage.

Do not wait for my approval.

Keep changes separated logically so their effects remain
understandable and verifiable.

---

# STAGE A — Integrate the existing implementations safely

## A1. Establish the correct application base

Identify the appropriate current closed-testing application base.

Verify that it contains the legitimate recent application changes.

Verify that it excludes the experimental chart designer.

Inspect the differences between the older typography worktree,
the newer yarn/PDF/photo worktree and the selected base.

Document the important differences internally before editing.

## A2. Preserve newer application behavior

The newer application base takes precedence for existing behavior,
architecture and intentionally removed functionality.

A known example is the previous instruction-paste functionality.

The older typography branch may still contain:

- PasteInstructionButton
- Liitä ohjeteksti
- Instruction paste UI in GaugeScreen
- Instruction paste UI in IncreaseDecreaseScreen
- Related parser usage and obsolete Pro access paths

This functionality was intentionally removed in later work.

The known removal commit was:

9b8f415a

Verify the current repository history.

Do not restore removed functionality because it appears in an
older screenshot, source file, test or implementation plan.

Review any overlapping recent changes involving:

- Privacy
- Analytics
- Camera handling
- Billing
- Pro access
- Trial handling
- Translations
- Navigation
- PDF handling
- Application data
- Storage
- Existing user-facing features

Preserve the current intended behavior.

## A3. Integrate the three earlier closed-testing improvements

Transfer the relevant existing yarn, PDF and photo implementations
into the dedicated integration worktree.

Preserve their tests and translations.

### A3.1 Dye-lot visibility

Verify that dye-lot information is visible in the appropriate:

- Yarn picker
- Project yarn sheet
- Project overview
- Relevant existing yarn presentations

Preserve leading zeroes.

For example:

068537
068538

Two otherwise identical yarns with different dye lots must remain
distinguishable.

Verify that selecting either item links the correct underlying
yarn identity.

Do not derive identity from the displayed name.

Do not invent a dye lot when one is missing.

### A3.2 Direct counter PDF shortcut

Preserve the existing direct PDF shortcut from the project counter.

Verify:

- An available primary project PDF can be opened.
- The previously saved page is restored.
- The correct project document is selected.
- Multiple project documents retain their existing behavior.
- Missing or unreadable files are handled correctly.
- The shortcut is absent or appropriately unavailable when the
  project has no readable primary PDF.
- Existing PDF reader controls remain reachable.
- Existing annotations and bookmarks remain intact.
- Reading-line behavior remains intact.
- Normal back navigation returns to the expected place.

Do not introduce a second source of truth for document state.

### A3.3 Full-screen yarn photograph

Preserve the existing yarn photo preview implementation.

Any photograph attached to an individual yarn card must be
eligible for preview.

The photograph may show a skein, ball of yarn, yarn label,
material, finished sample or any photograph selected by the user.

Do not introduce image recognition or artificial intelligence.

Verify:

- Opening a photo displays a full-screen preview.
- Pinch-to-zoom works.
- Panning works when zoomed.
- The image remains appropriately constrained.
- Back closes the preview.
- The image replacement action remains separate.
- Opening a preview never accidentally opens the photo picker.
- Cancelling replacement preserves the existing photograph.
- Missing and unavailable photographs are handled safely.
- Existing photo storage and cleanup behavior remains unchanged.

## A4. Establish the visual baseline

When the newer application base and existing closed-testing
features are functioning, capture the relevant baseline screens
before transferring the typography implementation.

Use consistent demonstration data and both themes.

Preserve these baseline captures for the final comparison.

## A5. Integrate the completed typography work

Transfer the existing typography improvements by intended
behavior.

Include relevant changes from all completed original stages
01–24.

Preserve important untracked Kotlin files.

Review overlapping source files individually.

Retain newer implementation details when older typography edits
touch the same function or component.

Avoid duplicate typography logic and duplicate components.

Preserve all existing behavior.

Do not weaken tests to make the integration pass.

## A6. Verify integration

Compile the integrated application and instrumentation tests.

Run focused regression tests for:

- Shared typography
- My Yarn
- Project yarn actions
- Yarn selection
- Dye lots
- Counter PDF access
- Yarn photo preview
- Navigation
- Forms
- Relevant shared UI components

Verify that no chart designer implementation has entered the
integration.

Complete Stage A before starting visual corrections.

---

# STAGE B — Correct My Yarn card layout

## B1. Known problem

Inspect:

app/src/main/java/com/finnvek/knittools/ui/screens/library/MyYarnScreen.kt

Previously relevant locations were around lines:

460–475
532
564–606

Also inspect:

app/src/main/java/com/finnvek/knittools/ui/components/BadgePill.kt

Previously relevant locations were around lines 21–39.

Line numbers may have changed after integration.

The previous implementation places a yarn thumbnail, text column,
status badge and navigation indicator into a constrained horizontal
layout.

This creates a significant risk when a long translated status badge
appears together with a photograph.

The existing linked-project typography test may hide the In Use
badge because the project line already communicates that status.

That test does not establish that an unlinked yarn with a visible
status badge and photograph has sufficient text width.

## B2. Required reproduction cases

Create representative fixtures containing:

- A real or synthetic yarn photograph.
- A long yarn name.
- A long manufacturer name.
- A long shade name.
- A dye lot with leading zeroes.
- A visible yarn status badge.
- A navigation chevron where applicable.
- Normal browsing mode.
- Selection mode.
- Linked yarn.
- Unlinked yarn.
- Yarn with no photograph.
- Yarn with a photograph.

Specifically test an unlinked yarn whose status is IN_USE.

The French translation is particularly important:

EN COURS D’UTILISATION

Previous approximate width calculations suggested that this state
could leave extremely little horizontal room for the name and
metadata.

Treat those calculations as a risk indication.

Measure actual Compose layouts before deciding on the correction.

## B3. Required correction

Ensure that the status badge cannot compress the yarn information
into an excessively narrow column.

Adapt the card layout when necessary.

A suitable solution may place the status badge on a separate
line when horizontal space is insufficient.

Preserve the compact existing arrangement when sufficient room
exists.

Retain:

- Yarn photograph
- Yarn name
- Manufacturer information
- Shade
- Dye lot
- Quantity
- Status
- Project relationship
- Existing card actions
- Selection behavior
- Existing navigation affordances

Do not solve this by reducing the main information to tiny text.

Do not hide the status.

Do not remove the photograph.

Do not force unnecessary ellipsis on important information.

Maintain the approved approximate 18 sp name and 16 sp supporting
text hierarchy where appropriate.

## B4. Verification

Verify that:

- Ordinary words are not broken at arbitrary character positions.
- Yarn information remains readable.
- Dye lots remain distinguishable.
- Long names wrap naturally.
- Extremely long unbroken user-entered values remain accessible.
- The status badge remains readable.
- Content does not overlap.
- The photograph retains its correct size and aspect treatment.
- Selection controls remain usable.
- Long-press selection still works.
- The last yarn card can be reached past the floating Add action.

Test all supported application languages.

Capture representative before-and-after screenshots in both
themes, including the French stress case.

---

# STAGE C — Correct bottom navigation and navigation rail typography

## C1. Known problem

Inspect:

ui/navigation/KnitToolsBottomBar.kt

Previously relevant sections:

65–99
199–235

Inspect:

ui/navigation/KnitToolsNavigationRail.kt

Previously relevant section:

25–60

Inspect:

ui/theme/Type.kt

Inspect:

BottomNavigationTypographyTest.kt

The current sizing algorithm may repeatedly reduce all navigation
labels until the longest label fits.

Previous inspection indicated that the lower limit could be far
below a practical readable size.

A test that only asserts that the font size is no greater than
13 sp does not prove readability.

The navigation rail may also inherit excessive letter spacing
from labelSmall.

Verify the real implementation.

## C2. Measure the actual navigation

Measure all five destinations in:

- Standard bottom navigation
- Compact or short bottom navigation
- Navigation rail
- Selected state
- Unselected state
- Light theme
- Dark theme

Use all supported languages.

Record actual rendered font sizes and text layout measurements.

Pay particular attention to:

- German
- Swedish
- Finnish
- French
- Dutch
- Portuguese
- Brazilian Portuguese

## C3. Required correction

Preserve all existing navigation destinations and their order.

Keep a consistent visual size across the five labels within
the same navigation presentation.

Aim for 12–13 sp where practical.

Use 11 sp as the preferred minimum for normal navigation labels.

If the existing geometry cannot accommodate readable labels,
inspect the available layout options before reducing typography.

Consider, in order:

1. Removing unnecessary letter spacing.
2. Reducing unnecessary internal horizontal padding.
3. Using available item width more efficiently.
4. Correcting width calculations.
5. Applying an appropriate adaptive layout.
6. Allowing a carefully designed additional text line only when
   necessary and consistent with the application.

Do not blindly clamp the size while allowing clipping.

Do not shrink the entire navigation to an unreadable size because
one translation is longer.

Do not change established translations merely to satisfy a test.

Preserve:

- Existing icons
- Existing selected-state appearance
- Existing navigation behavior
- Existing destination order
- Consistent alignment
- Appropriate touch targets of at least 48 dp

## C4. Regression tests

Improve the navigation tests so they verify:

- Actual minimum readable font size.
- Shared size consistency.
- No clipping.
- No unintended ellipsis.
- No missing destination.
- No overlap.
- Selected and unselected states.
- Standard and compact navigation.
- Navigation rail behavior.
- All supported languages.

Use representative device widths within the authorized test scope.

Capture visual evidence of the longest translations.

---

# STAGE D — Make all yarn tracking actions visually consistent

## D1. Known problem

Inspect:

ui/screens/counter/YarnUsageRow.kt

Previously relevant section:

108–123

Inspect:

ui/screens/counter/YarnManagementSheet.kt

Previously relevant section:

167

Inspect:

ui/screens/counter/YarnCardAction.kt

The previously implemented outlined treatment may currently apply
only when a yarn has no existing usage record.

When usage already exists, the Edit tracking action may revert
to a plain text action or a different indentation.

Verify the actual behavior.

## D2. Required visual treatment

Within the project yarn cards, use the same approved outlined
action treatment for:

- Track usage
- Save to My Yarn
- Edit tracking

Finnish equivalents include:

- Seuraa käyttöä
- Tallenna omiin lankoihin
- Muokkaa seurantaa

Reuse the existing YarnCardAction component where appropriate.

Use an appropriate existing pencil or edit icon for editing.

Preserve the approved ruler icon for tracking.

Preserve the approved save icon for saving yarn.

## D3. Alignment is mandatory

All equivalent action buttons must begin at precisely the same
horizontal position within equivalent yarn cards.

This includes:

- Linked yarn Track usage
- Project yarn Save to My Yarn
- Project yarn Track usage
- Linked yarn Edit tracking
- Project yarn Edit tracking

A colored yarn indicator or text-column indentation must not
shift the button to a different position.

Keep the yarn name and usage information aligned according to
their existing information hierarchy.

Align the actions independently using the correct card content
inset.

Verify:

- Outer button left edge.
- Leading icon position.
- Label start position.
- Vertical padding.
- Outline thickness.
- Corner shape.

For equivalent controls in the same layout, target no more than
one physical pixel of unintended horizontal difference.

Do not rely on visual approximation alone.

## D4. Button appearance

Dark theme:

- Transparent or card-matching interior.
- Existing orange accent outline.
- Existing readable orange accent text and icon.
- No solid orange Save button.
- No additional dark filled interior.

Light theme:

- Approved light-theme A treatment.
- Warm cream-compatible surface.
- Existing readable brown-orange accent.
- Adequate contrast.

Preserve the established treatment, approximately:

- 20 dp leading icon
- 8 dp icon-to-text gap
- 16 sp semibold action label
- Minimum 48 dp touch target

Allow natural height growth for translated labels when necessary.

Do not clip or shrink long button text excessively.

## D5. Behavioral requirements

Preserve:

- Existing click callbacks.
- Usage creation.
- Usage editing.
- Usage deletion.
- Existing usage calculations.
- Repository behavior.
- Focus handling.
- Bring-into-view behavior.
- Accessibility semantics.
- Existing Pro or trial markers where applicable.

Keep the change scoped to relevant in-card actions.

Do not redesign unrelated dialog buttons, destructive actions,
standalone rows or global text actions.

Extend ProjectYarnCardPresentationTest to cover both missing and
existing usage records.

Capture both themes with multiple relevant actions visible
simultaneously.

---

# STAGE E — Remove empty yarn section headings

Inspect:

ui/screens/counter/YarnManagementSheet.kt

Previously relevant section:

145–155

The historical screenshots showed a potential empty section
headed:

LIITETTY LANKA

The heading could remain visible when the project contained
project-specific yarn notes but no linked My Yarn cards.

Verify the actual condition.

Only display the linked-yarn section heading when that section
has corresponding visible content or an intentional, useful
empty-state message.

Do not leave an isolated heading followed by an unrelated section.

Preserve the existing ability to:

- Choose from My Yarn.
- Add a project-specific yarn.
- Save a project-specific yarn to My Yarn.
- Edit existing yarn information.
- Track usage.
- Preserve usage after unlinking.
- Access relevant empty states.

Test the following combinations:

1. No linked yarn and no project yarn notes.
2. Linked yarn only.
3. Project yarn notes only.
4. Both linked yarn and project yarn notes.
5. Previously linked yarn that has been removed.
6. A retained usage record with a missing source.
7. Multiple linked yarns.
8. Multiple project yarn notes.

Verify appropriate headings, spacing and access to actions in
both themes.

---

# STAGE F — Improve long project titles in the counter

Inspect:

ui/screens/counter/CounterScreen.kt

Previously relevant section:

2092–2104

The historical counter screenshot showed a long project title
truncated approximately as:

Audit cardigan with long sle…

Inspect whether this can be improved without compromising the
counter layout.

Prefer allowing a second line for a long project name when
the available space permits.

Preserve:

- Back navigation
- Existing project overview access
- Direct PDF shortcut
- Overflow menu
- Main counter visibility
- Counter controls
- Session controls
- Existing screen hierarchy

Do not uppercase user-entered project names.

Do not make the entire top bar excessively tall.

Do not reduce the project title to tiny text.

Where an exceptionally long title still requires truncation,
use intentional ellipsis at a sensible point and ensure the full
name remains accessible through the existing project view.

Distinguish intentional previews from accidental content loss.

For example:

- A deliberately limited project yarn note preview may be valid
  when the complete note can be opened.
- A deliberately limited overview note preview may be valid
  when the complete note is accessible.

Do not expand every preview throughout the application.

Verify the counter with:

- A short name.
- A naturally long name.
- A multidimensional project name containing numbers.
- A long uninterrupted user-entered string.
- A readable primary PDF.
- No primary PDF.
- An active session.
- Both themes.

---

# STAGE G — Correct remaining typography inconsistencies

Complete the following substages sequentially.

Do not make one large global typography change.

## G1. Library photo information

Inspect:

ui/screens/library/AllPhotosScreen.kt

Previously relevant section:

345–359

Some project names and dates appeared to retain approximately
11 sp typography, with captions around 12 sp.

Inspect the current rendered result.

Improve important information using the established hierarchy.

Evaluate combinations such as:

- 16–18 sp project name.
- 14 sp date.
- 16 sp caption.

Select the arrangement that fits the existing design and actual
thumbnail layout.

Preserve photograph sizes and useful content density.

Verify:

- Long project names.
- Long captions.
- Missing captions.
- Multiple languages.
- Different dates.
- Portrait and landscape photographs.
- Multiple projects.
- Project filtering.
- Opening and closing photographs.

Do not crop or distort photographs to make room for text.

## G2. Standalone yarn usage information

Inspect:

ui/screens/counter/YarnUsageRow.kt

Previously relevant section:

75–89

Some standalone usage metadata may still use approximately
12 sp typography.

Compare it with the updated in-card information and other
equivalent application content.

Improve readability where appropriate using the shared existing
typography roles.

Preserve all usage values, calculations and units.

Verify:

- Planned usage.
- Allocated usage.
- Used quantity.
- Remaining quantity.
- Overage.
- Unknown values.
- Zero values.
- Meters.
- Grams.
- Fractional skeins.
- Long translated unit descriptions.

Do not alter calculation behavior.

## G3. Segmented controls

Inspect the shared SegmentedToggle implementation and its tests.

The previous tests may constrain a standalone component to
360 dp without accounting for real application screen padding,
card padding or enclosing containers.

A standalone 360 dp control does not necessarily represent the
width available inside a real 360 dp screen.

Verify actual production layouts.

Check relevant segmented controls throughout the application,
including:

- Yarn status
- Gauge selections
- Calculator choices
- Settings choices
- Unit selections
- Relevant project forms
- Relevant selectors
- Size chart categories
- Other shared segmented-control consumers

Test all supported languages using actual screen-level horizontal
constraints.

Preserve the established selected and unselected appearance.

Verify that:

- Labels remain readable.
- Words do not break arbitrarily.
- Labels are not clipped.
- Labels do not overlap neighboring segments.
- Segments remain tappable.
- Touch targets remain appropriate.
- The selected state remains visually clear.

Allow adaptive height or carefully designed wrapping where
necessary.

Do not silently replace established controls with unrelated
component types.

## G4. Other remaining inconsistencies

Inspect the integrated typography implementation for additional
confirmed problems involving:

- Unintentionally tiny text.
- Fixed-height containers.
- Forced one-line labels.
- Unnecessary ellipsis.
- Excessive letter spacing.
- Excessive horizontal padding.
- Long compound words.
- Content disappearing behind fixed controls.
- Misaligned icons.
- Inconsistent equivalent action styles.
- Text rendered outside its visual container.
- Overlapping supporting text.
- Unreachable controls.

Inspect actual component usage before changing anything.

Fix confirmed inconsistencies related to this assignment.

Avoid speculative redesigns.

## G5. Intentional exceptions

Preserve justified compact typography where required.

The home-screen widget was previously reviewed separately
because of its constrained dimensions.

Do not redesign or enlarge the widget under this task unless
the current integration itself introduces a regression.

Preserve the existing floating Add actions.

Their relocation was previously considered optional.

Do not move them merely for design preference.

Verify that important list content and the final interactive
item remain reachable and unobstructed when scrolled.

---

# 10. Application-wide text wrapping requirements

Apply these requirements throughout the affected UI.

## 10.1 Ordinary words

Ordinary words must not be split randomly across lines when
reasonable layout alternatives exist.

Avoid outcomes equivalent to:

Tallen
na

seuran
taa

käyt
töä

Värjäys
erä

Anita
's

Do not treat the absence of overflow as sufficient proof.

Text may technically fit inside a container while remaining
visually unacceptable.

## 10.2 Compound words

Finnish, German, Swedish and other supported languages contain
long compound words.

Prefer natural whole-word wrapping.

Use language-aware behavior where supported by the existing
application.

Avoid arbitrary splitting of ordinary translated controls.

Do not introduce manual spaces into translations solely to
force wrapping.

Do not modify correct translations without a legitimate reason.

## 10.3 User-entered content

User-entered content may contain extremely long unbroken strings.

Examples include:

- Yarn names
- Project names
- Product codes
- Dye lots
- URLs
- Filenames
- Notes
- Manufacturer references

Prevent overlap and content loss.

Allow controlled wrapping of genuinely unbreakable content
where necessary.

Do not apply a blanket rule that makes long unbroken strings
overflow their containers.

Preserve the complete underlying value.

## 10.4 Numbers and units

Keep related numeric values and units visually associated where
practical.

Examples:

100 g
400 m
2.5 mm
068537

Avoid unnecessary splitting of ordinary dye-lot identifiers,
short quantities and short measurement expressions.

Preserve localized decimal separators and existing formatting.

Never change stored numeric values to solve a display problem.

## 10.5 Text layout verification

Where appropriate, use actual Compose text layout information.

Inspect:

- TextLayoutResult
- Actual line count
- Actual displayed text
- Line start and end offsets
- Visible line boundaries
- Horizontal and vertical overflow
- Ellipsized lines
- Measured text bounds
- Parent and child bounds
- Actual selected font size
- Actual available width

Use word-boundary-aware assertions for relevant translated labels.

A check of getLineEnd alone is insufficient to prove that words
have remained intact.

Account for intentional whitespace, punctuation, existing hyphens
and legitimately unbreakable user content.

Avoid brittle assertions based exclusively on one device's
specific physical pixel dimensions.

Use screenshot inspection in addition to automated assertions.

---

# 11. Localization requirements

The application currently supports twelve language configurations.

Verify the actual resource configuration.

Expected languages include:

- English
- Danish
- German
- Spanish
- Finnish
- French
- Italian
- Norwegian Bokmål
- Dutch
- Portuguese
- Brazilian Portuguese
- Swedish

Use the actual localized application resources.

Do not substitute manually invented English-only test labels.

Do not assume that a successful Finnish screenshot proves that
other translations fit.

Pay particular attention to:

- Long French yarn statuses.
- German navigation labels.
- Swedish navigation labels.
- Finnish compound words.
- Dutch compound words.
- Portuguese button labels.
- Brazilian Portuguese wording.
- Accented characters.
- Apostrophes.
- Long measurement labels.

Run automated layout verification across all twelve languages
for the affected navigation, segmented controls, status badges
and important yarn actions.

Use real-device screenshots for representative longer-language
cases and every confirmed visual problem.

Keep existing localization resource conventions.

Preserve placeholders, plural forms and resource types.

Never disable MissingTranslation checks.

Do not introduce hardcoded production UI strings.

---

# 12. Regression protection

Preserve all existing KnitTools functionality unless it was
intentionally removed in the newer application base.

Pay particular attention to:

- Projects
- Project folders
- Active and completed projects
- Continue project actions
- Project creation
- Project editing
- Project overview
- Main counter
- Secondary counters
- Additional counters
- Counter history
- Undo
- Work sessions
- Session recovery
- Reminders
- Notes
- Yarn cards
- Yarn images
- Yarn quantities
- Yarn status
- Yarn project relationships
- Project yarn notes
- Yarn tracking
- Dye lots
- Saved patterns
- Web patterns
- Ravelry browser behavior
- PDF documents
- Primary project PDF selection
- PDF reader
- Saved PDF position
- Reading guides
- Bookmarks
- Annotations
- Photo-to-PDF
- Progress photographs
- Library photographs
- Calculators
- Measurements and gauge
- Reference tables
- Chart symbols
- Size charts
- Insights
- Settings
- Backup and restore
- Onboarding
- Trial handling
- Pro purchase presentation
- Free and Pro access rules
- Privacy choices
- Application language
- Widgets
- Existing navigation

This assignment does not authorize unrelated changes to
business logic.

Do not move repository logic into composables.

Do not change persistence behavior to simplify UI testing.

Do not change the application database schema for typography.

Do not change subscription, purchase or trial behavior.

Do not add cloud processing.

Do not restore voice commands.

Do not restore instruction paste.

Do not implement automatic yarn-label recognition.

Do not implement the Colourwork Chart Designer.

---

# 13. Testing strategy

Previous implementation reports mentioned successful runs of:

- 2,983 passing JVM tests.
- Two skipped preview-build JVM tests.
- 63 Samsung device test executions.
- Android Lint.
- Detekt.
- ktlint.
- git diff --check.

These are historical results from another implementation state.

Do not present them as verification of the new integration.

Inspect the current tests and rerun the appropriate checks against
the final integrated implementation.

## 13.1 Local checks

Verify the actual available Gradle tasks.

Run the appropriate:

- Kotlin compilation.
- Debug application build.
- Instrumentation test compilation.
- JVM unit tests.
- Relevant source consistency tests.
- Android Lint.
- Detekt.
- ktlint.
- git diff --check.

Run the full relevant JVM suite after integration and final
corrections where practical.

Inspect test result files.

Report:

- Passed tests.
- Failed tests.
- Skipped tests.
- Tests that could not run.
- Reasons for skipped or blocked verification.

Do not silently interpret skipped tests as passed.

Do not weaken existing assertions.

Do not disable quality checks.

Do not expand suppression lists to hide problems.

Do not run external source-code upload services under this
assignment.

## 13.2 Samsung instrumentation tests

Use explicitly targeted instrumentation execution against the
authorized Samsung.

Inspect test methods before selecting them.

Reuse relevant existing tests, including where applicable:

- MyYarnTypographyTest
- ProjectYarnCardPresentationTest
- BottomNavigationTypographyTest
- SegmentedToggleTest
- ProjectYarnUsageRuntimeTest
- CounterPdfShortcutTest
- YarnPhotoPreviewTest

Add or extend focused tests for confirmed coverage gaps.

Verify actual interaction behavior as well as appearance.

Do not rely solely on test tags or node existence.

A visible node can still contain unreadable or clipped text.

Inspect actual text layout and relevant bounds.

Verify that:

- Pressing a button triggers the correct action.
- Correct yarn IDs are selected.
- Saving yarn does not duplicate usage.
- Existing tracking can be edited.
- PDF navigation opens the correct document.
- Photo preview does not replace the photograph.
- Navigation remains functional.
- Long content is reachable through scrolling.
- Controls remain tappable.
- No relevant content is hidden.

Follow the project-specific restrictions regarding excluded
device tests.

---

# 14. Final visual verification

After all implementation stages have been completed, perform
a fresh application-wide visual verification of the integrated
implementation.

Use the authorized physical Samsung.

Use the isolated test application.

Capture actual application screenshots.

Do not substitute HTML proposals, generated mockups or previous
screenshots for actual final application evidence.

## 14.1 Mandatory comparison screens

Capture before-and-after evidence in Finnish for both light and
dark themes for at least:

1. Projects.
2. New project.
3. Project overview.
4. Project yarn sheet.
5. Counter.
6. Tools.
7. Measurements and gauge.
8. Library.
9. My Yarn.
10. Yarn card detail.
11. Insights.
12. Settings.

This represents 48 primary comparison screenshots when all
twelve views have a before and after capture in both themes.

Use the verified integrated pre-typography baseline from Stage A
where appropriate.

If a complete historical state cannot be reproduced safely,
retain the existing historical reference and clearly identify
its provenance.

Never mislabel a historical screenshot as a newly captured
baseline.

## 14.2 Additional required visual evidence

Capture the following states in both themes where visually
relevant:

- A yarn card with a photograph and long status badge.
- A yarn card without a photograph.
- A long yarn name.
- Yarn selection mode.
- A project containing multiple linked yarns.
- A project containing only project-specific yarn notes.
- Aligned Track and Save buttons.
- Aligned Edit tracking buttons.
- Existing recorded yarn usage.
- Two otherwise identical yarns with different dye lots.
- The counter PDF shortcut.
- A long counter project title.
- Full-screen yarn photo preview.
- A zoomed yarn photograph.
- Library photo captions.
- Navigation with long translations.
- Segmented controls with long translations.
- Relevant empty states.
- A sufficiently long list showing access to the final item.
- Any additional screen with a confirmed corrected defect.

Include representative French, German and Swedish stress cases.

Use consistent demonstration content across comparison captures.

Maintain the same application state, relevant scroll position,
theme and device configuration wherever possible.

## 14.3 Inspect the images yourself

Open and visually inspect every final screenshot.

Do not merely generate a screenshot directory.

Do not assume screenshots are correct because their capture
tests passed.

Look carefully for:

- Words cut in the middle.
- Clipped letters.
- Missing descenders.
- Clipped accented characters.
- Accidental ellipsis.
- Text touching an icon.
- Text touching a button border.
- Text touching screen edges.
- Unintended horizontal misalignment.
- Uneven vertical spacing.
- Tiny navigation labels.
- Overlapping badges.
- Excessive empty space.
- Inconsistent equivalent controls.
- Orphaned section headings.
- Low contrast.
- Content hidden behind bottom navigation.
- Content hidden behind floating Add actions.
- Missing functionality.
- Unintended changes to application identity.

If a screenshot reveals a genuine problem, return to the
relevant component, correct it and repeat the affected tests
and screenshots.

Do not present known correctable visual defects as finished work.

---

# 15. Final screenshot gallery and review report

Create a clear local HTML comparison gallery and a Markdown
verification report.

Use a dedicated task-specific evidence location following the
existing Codex visualization conventions or an appropriate
project-local ignored evidence directory.

Keep the previous design references intact.

Do not add large screenshot collections to the production source
tree.

The gallery should make it easy to compare:

- Before and after.
- Light and dark themes.
- Original and corrected yarn cards.
- Original and corrected button alignment.
- Long text.
- Actual translated controls.
- New PDF shortcut.
- Yarn photo preview.

Include headings in Finnish.

Use simple side-by-side presentation with access to full-size
images.

Make image paths portable relative to the gallery whenever
possible.

Verify that the gallery opens and every referenced image exists.

The Markdown report must contain:

1. The selected integration worktree.
2. The integration branch.
3. The selected base commit.
4. The source worktrees inspected.
5. The existing features retained.
6. The confirmed problems corrected.
7. The important files changed.
8. Relevant implementation line references.
9. Typography decisions.
10. Button alignment verification.
11. Localization coverage.
12. Actual device information.
13. Actual test results.
14. Skipped and blocked checks.
15. Screenshot links.
16. Chart designer exclusion verification.
17. Remaining genuine limitations.
18. Confirmation that no GitHub or Google Play publication occurred.

Keep the report factual.

Do not describe planned tests as completed tests.

Do not claim complete visual coverage of views that were never
actually inspected.

---

# 16. Final closed-testing safety review

Before declaring completion, inspect the complete resulting
working-tree diff.

Verify all tracked and untracked implementation files.

Confirm that:

- The approved typography implementation is present.
- The visual corrections are present.
- Existing newer application behavior is preserved.
- Dye-lot visibility is preserved.
- Leading zeroes remain visible.
- Direct counter PDF access is present.
- Full-screen yarn photo preview is present.
- Existing photo replacement remains accessible.
- All approved yarn actions are visually aligned.
- Dark-theme yarn actions have outlined styling.
- The Save action has no solid orange fill.
- Important text remains readable.
- Navigation remains complete.
- Existing application languages remain supported.
- Existing production Chart Symbols remain present.
- Existing Size Charts remain present.
- Existing Insights charts remain present.
- Existing functionality has not been accidentally removed.
- Intentionally removed instruction paste has not returned.
- AI functionality has not returned.
- Voice functionality has not returned.
- The Colourwork Chart Designer is completely excluded.
- No experimental chart designer Gradle configuration is present.
- No chart designer source set is included.
- No chart designer navigation or application entry point exists.
- No chart designer resources are packaged.
- No chart designer database implementation is included.
- No unrelated user changes have been transferred.
- The original working trees remain preserved.
- No credentials have been copied into source control.
- No production application data has been modified.
- No publication has occurred.

Do not change the versionCode or versionName merely to complete
this assignment.

Do not prepare or upload a Google Play release unless I explicitly
request that separately.

---

# 17. Cleanup

Follow the repository's cleanup instructions.

Remove positively identified disposable artifacts created during
this assignment.

Examples include:

- Temporary test installations.
- Temporary diagnostic scripts.
- Superseded screenshot attempts.
- Temporary build copies.
- Disposable test fixtures.
- Temporary local servers.
- Task-owned background processes.
- Task-owned browser tabs.
- Task-owned capture sessions.

Preserve:

- The completed integration worktree.
- All original source worktrees.
- All pre-existing user changes.
- The original reference images.
- The final verified screenshots.
- The final comparison gallery.
- The final Markdown report.
- Relevant regression tests.
- Necessary implementation files.
- The completely separate chart designer development worktree.

Do not delete unrelated existing files.

Do not clean shared Gradle caches.

Do not terminate unrelated processes.

Verify cleanup before handing off.

---

# 18. Final response to me

Respond in clear Finnish.

Keep the final response understandable to someone who does not
write code.

Explain:

1. What was integrated.
2. What actual defects were found.
3. What was corrected.
4. Whether KnitTools still looks like KnitTools.
5. Whether any unintended word splitting or clipping remains.
6. Whether the yarn buttons are precisely aligned.
7. Whether the PDF shortcut and yarn photographs work.
8. Whether all twelve languages were checked and to what extent.
9. What was verified on the Samsung.
10. What tests passed, failed or were skipped.
11. Whether the experimental chart designer was excluded.
12. Whether the original application installation and user data
    were preserved.
13. Whether any material limitations remain.
14. Where the final implementation is located.
15. Where I can inspect the complete screenshot comparisons.
16. Where I can read the verification report.

Provide clickable local file links to the final gallery, report
and most important before-and-after comparisons.

Include representative visual evidence directly in the response
where supported.

Clearly distinguish:

- Verified implementation.
- Verified device behavior.
- Verified visual appearance.
- Unverified conditions.
- Remaining blockers.

Give an honest assessment of whether the implementation is ready
for my final review before a future closed-testing update.

Do not claim that it has been published.

---

# 19. Final execution instruction

Begin with read-only inspection.

Then complete Stage A.

Verify Stage A.

Continue with Stage B.

Verify Stage B.

Continue sequentially through all remaining stages, final
application-wide verification and cleanup.

Do not request approval between stages.

Do not implement all stages in parallel.

Do not stop after identifying correctable problems.

Do not leave routine corrections for me to perform.

Samsung is authorized.

Pixel and emulators are prohibited.

The Colourwork Chart Designer is strictly excluded until after
closed testing and a separate explicit authorization from me.

Preserve the KnitTools visual identity.

Preserve existing intended functionality.

Complete the work thoroughly.

Do not commit, push, create a pull request or publish anything.

Stop only after completing the implementation, verification,
evidence gallery, final report and cleanup, or after identifying
a genuine unresolved blocker that prevents further authorized
progress.
