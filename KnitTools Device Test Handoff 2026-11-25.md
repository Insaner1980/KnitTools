# KnitTools device test handoff (2026-11-25)

## Context

A code review on 2026-11-24 went through every area of the app at `/code-review medium` level on
branch `codex/paikalliset-muutokset-20261124` and fixed the findings. The fixes are committed and
pass all JVM unit tests (about 2 810), but **no instrumented (device) tests have been run** for them.
Several fixes only show their real behaviour on a device: SAF document deletion, WAL checkpoints,
WebView request interception and Room on a real SQLite build.

Goal of this session: run the device tests listed below on the connected Samsung, report the
results and fix genuine failures. Nothing in this list needs the user's input.

**Out of scope:** anything that needs a Ravelry login. The Ravelry checkout-detection check in
`KnitTools Code Review 2026-11-24 - Avoimet asiat.md`, section 1, waits for the user.

## Device and environment

- Device: Samsung, adb serial `RF8T30MZSHY`. If more than one device is attached, set
  `ANDROID_SERIAL=RF8T30MZSHY` so Gradle and adb target only this phone.
- `connectedDebugAndroidTest` builds the **isolated** `activepolicy` profile automatically
  (package suffix `.activepolicytest`, no INTERNET or BILLING permission). It does **not** touch the
  user's own installed KnitTools app or its data. Some tests clear the isolated package's database,
  which is expected.
- `PatternNotesNavigationRuntimeTest` needs the `notes` profile, see below.
- Classes listed in `config/manual-layout-device-tests.txt` are excluded from connected runs by
  design (320 dp, 200 % font and TalkBack checks). Do not add them here.

### Gradle notes for this machine (Windows)

- The KSP incremental cache and the build cache were corrupted during the review. If KSP fails
  with `kspCaches ... sourceToOutputs` or a cache-pack error, add
  `--no-build-cache -Pksp.incremental=false`.
- Do **not** start a `--tests` or class filter with `*`. On this machine a leading wildcard was
  expanded against repository files (Gradle then looked for a task named after a `.md` file).
  Use fully qualified names or a package prefix such as `com.finnvek.knittools.ui.screens.pattern.*`.
- A full JVM unit test run takes about 10 to 12 minutes; run long Gradle commands in the background.

## Commands

Run selected classes with the instrumentation `class` argument (comma-separated, no spaces):

```
./gradlew :app:connectedDebugAndroidTest --no-build-cache -Pksp.incremental=false -Pandroid.testInstrumentationRunnerArguments.class=<fully.qualified.Class>,<another.Class>
```

The notes profile test:

```
./gradlew :app:connectedDebugAndroidTest --no-build-cache -Pksp.incremental=false -Pknittools.isolatedTest=notes -Pandroid.testInstrumentationRunnerArguments.notesNavigationIsolated=true -Pandroid.testInstrumentationRunnerArguments.class=com.finnvek.knittools.ui.screens.pattern.PatternNotesNavigationRuntimeTest
```

Results land in `app/build/outputs/androidTest-results/connected/`; HTML reports in
`app/build/reports/androidTests/connected/`.

## Tests to run, grouped by fix

### 1. Backup export and restore cleanup (commits `b5336011`, `71f8f741`)

- A failed or cancelled export now deletes the destination document only if it was empty before
  writing (`IncompleteDestination.isEmpty` / `deleteQuietly`). An existing file chosen for
  overwrite is never deleted before writing starts.
- After a successful restore, a busy WAL checkpoint retries old-file cleanup in the background
  (5 attempts, 2 s apart), and all notes drafts are deleted.

Classes:

- `com.finnvek.knittools.repository.BackupRepositoryTest`
- `com.finnvek.knittools.ui.screens.backup.BackupCancellationRuntimeTest`
  (expects a 16-byte partial `file://` destination to remain; file URIs that did not exist before
  are not considered "created empty", so this must still pass)
- `com.finnvek.knittools.ui.screens.backup.BackupPostCommitCancellationTest`

### 2. Marked PDF export (commits `71f8f741`, `caf2b4d7`)

- Render failure or cancellation before copying now deletes the empty destination created by the
  file picker (same `IncompleteDestination` rule).
- `PdfPageRenderer.renderPage` now throws for a page outside the document instead of silently
  rendering the last page.
- Export file name keeps dots in the name and strips only `.pdf`.

Classes:

- `com.finnvek.knittools.data.storage.PatternPdfExporterTest`
- `com.finnvek.knittools.data.storage.PatternPdfExportDestinationRuntimeTest`
- `com.finnvek.knittools.data.storage.AuditPart11AnnotationRenderTest`
- `com.finnvek.knittools.data.storage.AuditPart12AnnotationRenderTest`

### 3. Ravelry browser (commit `36a38567`)

- A main-frame POST to a purchase URL now returns a 403 HTML page with the purchase message and
  opens the checkout URL in the user's browser on the main thread (only while the same WebView is
  current). Other blocked POSTs still return an empty 403.
- These tests use local fakes; no Ravelry login or network access is needed.

Classes:

- `com.finnvek.knittools.ui.screens.ravelry.RavelryBrowserStateTest`
  (`mainFramePostRequestsAreFilteredWithoutReplayingTheBody` asserts `externalActions == 0`
  synchronously; the external open is posted and guarded by `browserState.webView === view`, so
  it should still pass after `state.release(view)`. If it fails, investigate rather than relaxing
  the assertion.)
- `com.finnvek.knittools.ui.screens.ravelry.RavelryBrowserNavigationTest`

### 4. Project deletion and documents (commit `fe1129ae`)

- `CounterRepository.deleteProject` (test-only API) now delegates to the production deletion path,
  so device tests exercise the real path. It runs two transactions (active-session pre-check, then
  delete).
- Removing a project document deletes its annotation layer, annotations and bookmarks in the same
  transaction.
- Project deletion also deletes `notes-draft-<projectId>-*` files.

Classes:

- `com.finnvek.knittools.repository.ProjectDocumentRuntimeIntegrationTest`
- `com.finnvek.knittools.repository.AuditRoomContractsTest`
- `com.finnvek.knittools.repository.CounterHistoryRoomTest`
- `com.finnvek.knittools.repository.AuditPart15RoomTest`
- `com.finnvek.knittools.repository.WebPatternRepositoryRoomTest`
- `com.finnvek.knittools.repository.AuditPart07YarnBoundaryTest`

### 5. Pro gates and active-project policy (commits `249f44c0`, `30618848`, `9846e21c`)

- Project, notes, secondary counter and yarn card entitlement is resolved **before** the Room
  transaction with `ProManager.hasFeatureAfterInitialLoad` (waits up to 2 s for initial state).
- `PurchaseOwnershipCache` (DataStore `billing_ownership`) restores the last confirmed Pro
  ownership until the Play query succeeds.

Classes:

- `com.finnvek.knittools.repository.ActiveProjectPolicyRoomTest`
- `com.finnvek.knittools.ui.screens.counter.ActiveProjectPolicyRuntimeTest`
  (uses debug-only `ProPolicyTestControl`; default `activepolicy` profile)
- `com.finnvek.knittools.billing.WidgetEntitlementRuntimeTest`
- `com.finnvek.knittools.billing.AuditPart15BillingTest`

### 6. Counter, work session and widget (commits `30618848`, `47d85556`)

- Work-session timing without `BOOT_COUNT`: same boot is inferred from elapsed realtime and wall
  time within 5 minutes; a reset uptime or a larger wall jump is treated as `REBOOTED`.
- A session already in recovery review displays checkpointed plus suggested duration.
- Secondary counter writes are serialized with a Mutex in tap order.

Classes:

- `com.finnvek.knittools.ui.screens.counter.SessionRecoveryBackgroundTest`
- `com.finnvek.knittools.ui.screens.counter.ActiveSessionRecreationTest`
- `com.finnvek.knittools.widget.WidgetHostRuntimeTest`
- `com.finnvek.knittools.widget.WidgetLauncherSessionTest`
- `com.finnvek.knittools.ui.screens.counter.ProjectYarnUsageRuntimeTest`

### 7. Notes profile

- `com.finnvek.knittools.ui.screens.pattern.PatternNotesNavigationRuntimeTest` (notes command above)

### 8. Full connected suite (optional, last)

If the targeted runs pass and time allows, run the whole connected suite once:

```
./gradlew :app:connectedDebugAndroidTest --no-build-cache -Pksp.incremental=false
```

Report the total, the failures and whether each failure relates to the fixes above or is
pre-existing or flaky.

## Device tests worth adding

These fixes have no device coverage yet. Add tests if feasible without user input:

1. **Staged PDF pruning** (`SavedPatternRepository.pruneUnreferencedStagedPdfs`, called from
   `App.onCreate`): files in `filesDir/pattern_pdfs/0` older than 24 h that no database row
   references are deleted, and the onboarding draft PDF passed in `keepUris` is kept. A Room test
   can create files, set `lastModified` into the past and assert which remain.
2. **Export destination created empty** (`IncompleteDestination`): with a real `content://`
   document (for example a `DocumentsProvider` test fixture), a failure before writing deletes the
   empty document, while a pre-existing non-empty document is left untouched.
3. **Secondary counter ordering** (`CounterViewModel.persistSecondary`): rapid taps persist the
   last value even when Room completes writes out of order.

## Rules for this session

- Do not touch the user's own KnitTools installation or its data; use the isolated test packages.
- Commit only when the user asks. Never push to `main`; do not open pull requests (the user opens
  them so CodeRabbit can scan the branch).
- Commit messages and code comments in Finnish.
- Read `CLAUDE.md` and `PROJECT.md` before changing code. They describe the current design
  decisions, including the changed trial clock-tamper rules and the Insights streak.
- Lint (`lc`) has not been run for these changes; the user runs it.
