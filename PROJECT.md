# KnitTools Product and Engineering Reference

## Scope and source snapshot

KnitTools is a local-first Android workspace for knitting, crochet and other craft projects. This reference describes the user's workflows, the screens and state behind them, the persistence and integration boundaries, and the existing test infrastructure. Product behavior follows the linked implementation, checked-in configuration and exported Room schema. Dated test results refer to the specific build and environment recorded for each run.

| Source snapshot | Value |
| --- | --- |
| Inspected | December 22, 2026. Release integration and locale inventory checked December 25, 2026, Europe/Helsinki. |
| Reference revision | Local release integration on `main` at `c1ec55c8`. Historical evidence retains its original revision. |
| App ID and namespace | `com.finnvek.knittools` |
| App version | `1.0.0`. The Gradle default is `versionCode = 6`. Play bundles take their version code from `-Pknittools.versionCode=N`. The default does not identify a distributed build. |
| Android support and build | Minimum API 29, target API 37, compile SDK 37.2, Build Tools 37.0.0 |
| Modules | `:app` and `:baselineprofile` |
| Room | Version 35, 21 tables, 227 columns, exported versions 1–35 |
| App languages | [14 languages](#localization) for both the app and guide. System follows the device language. |
| Main application sources | 494 Kotlin files in `app/src/main`. Variant code includes one in `debug`, five in `debugShared` and four in `release` |
| Test sources | 406 Kotlin and one Java file in `test`, two Kotlin files in `testDebug`, two in `sharedTest`, 244 Kotlin and two Java files in `androidTest` |
| Profile and visible UI automation | Six Kotlin files in `baselineprofile/src` and 20 Maestro scenarios plus a shared launcher YAML file |

The feature descriptions and inventories refer to the revision above. Read source links at `67ce9478`. Relative paths start at the repository root and can show older code when opened in the December 5 checkout (`9ca99e72`). Links to files added since the December 5 checkout point to the exact GitHub revision and require repository access. Counts include helpers and fixtures. Package shorthand such as `repository/CounterRepository.kt` starts at `app/src/main/java/com/finnvek/knittools` unless a source set is specified. Dated test results apply only to their recorded builds.

**Release boundary.** Closed testing has ended. The first public release includes all 14 languages, PDF chart tracking, Chart Symbols and Insights charts. The [colourwork chart editor](#colourwork-chart-editor-in-development) remains separate. Neither [bundle](#alpha-and-production-bundles) grants automatic tester access.

### December changes by task

| What the user wants to do | Where to start | What is saved |
| --- | --- | --- |
| Pick up a project after a break | [Continue and Next step](#main-counter-target-history-and-undo) | One editable instruction per project. Completing it clears that field. |
| Check a reading against actual work | [Counter History → Lost count?](#checking-and-correcting-a-count) | Viewing leaves the count alone. Confirming a correction records one history event. |
| Read a project PDF or line up two known rows | [Counter shortcut and reader](#pdf-reading-annotations-and-creation) | The primary document opens with its own reader state. Aligning the guide preserves the main count. |
| Fix a tilted pattern photo | [Review and straighten images](#reviewing-images-before-pdf-creation) | Adjustments apply per staged page. The source photo stays intact. |
| Find earlier work or inspect yarn | [Progress photos and yarn previews](#photos-and-yarn) | The project photo keeps its original reading. A yarn-card preview leaves the stored image in place. |
| Check working pace | [Working pace in Insights](#working-pace-and-recorded-units) | Sessions keep the unit selected at Start. Free and Pro show minutes per row for eligible row data. |
| Understand access on a tester's phone | [Entitlements](#entitlement-model-and-feature-gates) and [Play bundles](#alpha-and-production-bundles) | Check ownership of the Play product and the personal trial dates. |

### Finding the relevant part of the project

| Area | Start here |
| --- | --- |
| First launch and daily use | [Feature availability](#feature-availability-at-a-glance), [onboarding and the guide](#first-launch-guidance-and-the-bundled-guide), [projects](#projects-and-organization), [counter](#counting-reminders-and-notes), [work sessions](#sessions-timing-and-recovery) |
| Library and project content | [PDFs and documents](#patterns-project-documents-and-pdf-workflows), [Library interactions](#library-errors-selection-and-navigation), [yarn and photos](#yarn-usage-and-progress-photos), [Ravelry](#current-ravelry-integration) |
| UI design and interaction | [Routes and entry points](#navigation-and-external-entry-points), [theme and component contracts](#visual-system-and-accessibility), [screen composition](#screen-composition-and-interaction-reference), [localization](#localization) |
| State, data and files | [Canonical call chains](#canonical-call-chains), [state lifetime](#state-lifetime-and-recovery-ownership), [Room dictionary and migrations](#persistence-reference), [private files](#files-pdf-processing-and-cleanup), [backup and replacement restore](#manual-backup-and-replacement-restore) |
| Entitlement and network behavior | [Free, trial and Pro](#pro-trial-and-billing), [network, privacy and telemetry](#security-privacy-and-telemetry) |
| Builds, testing and release | [Toolchain and variants](#toolchain-dependencies-and-build-variants), [test infrastructure](#testing-and-evidence), [feature-to-test map](#feature-to-test-ownership-map), [dated results](#dated-test-and-release-evidence), [remaining release verification](#supported-limits-and-unresolved-verification) |

## Contents

- [Product and feature behavior](#product-and-feature-behavior)
  - [Product model and everyday workflows](#product-model-and-everyday-workflows)
  - [Feature availability at a glance](#feature-availability-at-a-glance)
- [First launch, guidance and the bundled guide](#first-launch-guidance-and-the-bundled-guide)
  - [Eight-step onboarding journey](#eight-step-onboarding-journey)
  - [Starter-project setup and the compact Projects start state](#starter-project-setup-and-the-compact-projects-start-state)
  - [Contextual notices and project completion](#contextual-notices-and-project-completion)
  - [Offline guide and contextual actions](#offline-guide-and-contextual-actions)
- [Projects and organization](#projects-and-organization)
  - [Projects, folders, sorting, and selection](#projects-folders-sorting-and-selection)
    - [Completion and deletion boundaries](#completion-and-deletion-boundaries)
- [Counting, reminders and notes](#counting-reminders-and-notes)
  - [Main counter, target, history, and Undo](#main-counter-target-history-and-undo)
    - [Checking and correcting a count](#checking-and-correcting-a-count)
    - [Main-counter step size: presets and custom amounts](#main-counter-step-size-presets-and-custom-amounts)
    - [Step-size state and asynchronous ownership](#step-size-state-and-asynchronous-ownership)
  - [Secondary, extra, repeating, shaping, and repeat-section counters](#secondary-extra-repeating-shaping-and-repeat-section-counters)
  - [Stitch tracking and row reminders](#stitch-tracking-and-row-reminders)
  - [Local notes and concurrent editors](#local-notes-and-concurrent-editors)
- [Sessions, timing and recovery](#sessions-timing-and-recovery)
  - [Work sessions and history](#work-sessions-and-history)
    - [Time anchors and recovery decisions](#time-anchors-and-recovery-decisions)
- [Patterns, project documents and PDF workflows](#patterns-project-documents-and-pdf-workflows)
  - [Library, patterns, and project documents](#library-patterns-and-project-documents)
    - [Library errors, selection and navigation](#library-errors-selection-and-navigation)
  - [PDF reading, annotations, and creation](#pdf-reading-annotations-and-creation)
    - [Reviewing images before PDF creation](#reviewing-images-before-pdf-creation)
  - [Rendering, mapping, and annotation budgets](#rendering-mapping-and-annotation-budgets)
  - [Markup and chart interaction details](#markup-and-chart-interaction-details)
    - [Editing existing text annotations](#editing-existing-text-annotations)
  - [Annotated export budgets and failure behavior](#annotated-export-budgets-and-failure-behavior)
  - [Import and cleanup decision points](#import-and-cleanup-decision-points)
- [Yarn, usage and progress photos](#yarn-usage-and-progress-photos)
  - [Photos and yarn](#photos-and-yarn)
    - [Usage revisions and failure results](#usage-revisions-and-failure-results)
    - [Photo commit and cancellation boundaries](#photo-commit-and-cancellation-boundaries)
  - [Image creation and photo replacement](#image-creation-and-photo-replacement)
- [Calculators and reference library](#calculators-and-reference-library)
  - [Calculators and reference material](#calculators-and-reference-material)
    - [Interpretation of calculation results](#interpretation-of-calculation-results)
- [Insights and activity](#insights-and-activity)
  - [Insights](#insights)
    - [Working pace and recorded units](#working-pace-and-recorded-units)
    - [Activity charts and completions](#activity-charts-and-completions)
  - [Insights resource and consistency evidence](#insights-resource-and-consistency-evidence)
- [Widgets, preferences and Android services](#widgets-preferences-and-android-services)
  - [Widgets, preferences, help, reviews, and updates](#widgets-preferences-help-reviews-and-updates)
- [Current Ravelry integration](#current-ravelry-integration)
  - [Reachable Android behavior](#reachable-android-behavior)
  - [Navigation, settings, and accepted boundary](#navigation-settings-and-accepted-boundary)
  - [PDF downloads into Save Pattern](#pdf-downloads-into-save-pattern)
  - [Ravelry backend history](#ravelry-backend-history)
  - [Reachability and security matrix](#reachability-and-security-matrix)
- [Pro, trial, and billing](#pro-trial-and-billing)
  - [Entitlement model and feature gates](#entitlement-model-and-feature-gates)
  - [Pro presentation and trial journey](#pro-presentation-and-trial-journey)
  - [Trial persistence and clock handling](#trial-persistence-and-clock-handling)
  - [Google Play purchase and restore](#google-play-purchase-and-restore)
  - [Entitlement enforcement and continued access](#entitlement-enforcement-and-continued-access)
- [Manual backup and replacement restore](#manual-backup-and-replacement-restore)
  - [Workflow and archive contract](#workflow-and-archive-contract)
  - [Budgets and validation](#budgets-and-validation)
  - [Export snapshot and provider IO](#export-snapshot-and-provider-io)
  - [Identity rebasing and replacement transaction](#identity-rebasing-and-replacement-transaction)
  - [Cold-start recovery from a backup](#cold-start-recovery-from-a-backup)
  - [Drive, Dropbox, and future synchronization](#drive-dropbox-and-future-synchronization)
  - [Backup implementation ownership](#backup-implementation-ownership)
- [Navigation and external entry points](#navigation-and-external-entry-points)
  - [Graphs and route inventory](#graphs-and-route-inventory)
  - [Back stack, visibility, and ownership](#back-stack-visibility-and-ownership)
  - [Activity intents and widget launch](#activity-intents-and-widget-launch)
  - [Incoming PDF identity, restoration and stale actions](#incoming-pdf-identity-restoration-and-stale-actions)
  - [Route contracts and transient presentation](#route-contracts-and-transient-presentation)
- [Visual system and accessibility](#visual-system-and-accessibility)
  - [Identity and theme ownership](#identity-and-theme-ownership)
  - [Palette and semantic colors](#palette-and-semantic-colors)
  - [Typography, shapes, dimensions, and assets](#typography-shapes-dimensions-and-assets)
  - [Shared component contracts and screen hierarchy](#shared-component-contracts-and-screen-hierarchy)
  - [Responsive layout, semantics, focus, and feedback](#responsive-layout-semantics-focus-and-feedback)
  - [Screen composition and interaction reference](#screen-composition-and-interaction-reference)
- [Architecture and lifetime](#architecture-and-lifetime)
  - [Layers and canonical ownership](#layers-and-canonical-ownership)
  - [Startup and activity lifetime](#startup-and-activity-lifetime)
  - [Coroutines, Flow, state restoration, and concurrency](#coroutines-flow-state-restoration-and-concurrency)
  - [Canonical call chains](#canonical-call-chains)
  - [State lifetime and recovery ownership](#state-lifetime-and-recovery-ownership)
- [Persistence reference](#persistence-reference)
  - [Room ownership and constraints](#room-ownership-and-constraints)
  - [Complete table dictionary](#complete-table-dictionary)
    - [counter_projects](#counter_projects)
    - [counter_history](#counter_history)
    - [yarn_cards](#yarn_cards)
    - [sessions](#sessions)
    - [active_sessions](#active_sessions)
    - [row_reminders](#row_reminders)
    - [progress_photos](#progress_photos)
    - [project_counters](#project_counters)
    - [project_yarn_notes](#project_yarn_notes)
    - [saved_patterns](#saved_patterns)
    - [pattern_annotation_layers](#pattern_annotation_layers)
    - [pattern_annotations](#pattern_annotations)
    - [pattern_bookmarks](#pattern_bookmarks)
    - [project_documents](#project_documents)
    - [project_folders](#project_folders)
    - [project_folder_assignments](#project_folder_assignments)
    - [project_yarn_usage](#project_yarn_usage)
    - [project_completions](#project_completions)
    - [onboarding_projects](#onboarding_projects)
    - [project_creation_receipts](#project_creation_receipts)
  - [Migration chain](#migration-chain)
  - [Preferences and other persisted state](#preferences-and-other-persisted-state)
  - [Column semantics and weak relationships](#column-semantics-and-weak-relationships)
- [Files, PDF processing, and cleanup](#files-pdf-processing-and-cleanup)
  - [Ownership and provider surface](#ownership-and-provider-surface)
  - [Deletion and reference safety](#deletion-and-reference-safety)
- [Security, privacy, and telemetry](#security-privacy-and-telemetry)
  - [Android manifest and external surface](#android-manifest-and-external-surface)
  - [Local content, network, and secret boundaries](#local-content-network-and-secret-boundaries)
  - [Release Crashlytics](#release-crashlytics)
  - [Optional release usage analytics](#optional-release-usage-analytics)
  - [Debug-only Sentry](#debug-only-sentry)
  - [Integration boundaries](#integration-boundaries)
  - [App manifest versus dependency-merged manifest](#app-manifest-versus-dependency-merged-manifest)
  - [Network and data boundary map](#network-and-data-boundary-map)
  - [Secret configuration and release obligations](#secret-configuration-and-release-obligations)
- [Localization](#localization)
  - [Languages and selection](#languages-and-selection)
  - [Formatting, units, and terminology](#formatting-units-and-terminology)
  - [Resource and input conventions](#resource-and-input-conventions)
- [Toolchain, dependencies, and build variants](#toolchain-dependencies-and-build-variants)
  - [Repository/module structure and Android build](#repositorymodule-structure-and-android-build)
  - [Dependency catalog](#dependency-catalog)
  - [Variants, isolated tests, and release admission](#variants-isolated-tests-and-release-admission)
    - [Alpha and Production bundles](#alpha-and-production-bundles)
  - [Baseline Profile](#baseline-profile)
  - [Compatibility pins, generated outputs, and release artifacts](#compatibility-pins-generated-outputs-and-release-artifacts)
- [Build automation and artifacts](#build-automation-and-artifacts)
- [Testing and evidence](#testing-and-evidence)
  - [Current test architecture](#current-test-architecture)
  - [Maestro visible UI flows](#maestro-visible-ui-flows)
  - [Feature-to-test ownership map](#feature-to-test-ownership-map)
  - [Running focused tests](#running-focused-tests)
  - [Text annotation editing validation](#text-annotation-editing-validation)
  - [Dated test and release evidence](#dated-test-and-release-evidence)
- [Source ownership and project references](#source-ownership-and-project-references)
  - [Repository source map](#repository-source-map)
- [Current status, limitations, and document authority](#current-status-limitations-and-document-authority)
  - [Implemented and reachable](#implemented-and-reachable)
  - [Integrated language and interface work](#integrated-language-and-interface-work)
  - [Colourwork chart editor in development](#colourwork-chart-editor-in-development)
    - [Creating, editing and saving a chart](#creating-editing-and-saving-a-chart)
    - [From a photograph to a draft](#from-a-photograph-to-a-draft)
    - [Reading, shaping and project use](#reading-shaping-and-project-use)
    - [Files and evidence for the private editor](#files-and-evidence-for-the-private-editor)
  - [Retained, partial, historical, and planned](#retained-partial-historical-and-planned)
  - [Supported limits and unresolved verification](#supported-limits-and-unresolved-verification)
  - [Related documents and authority](#related-documents-and-authority)
  - [Maintaining this reference](#maintaining-this-reference)

## Product and feature behavior

### Product model and everyday workflows

KnitTools is a local-first Android knitting/crochet companion. A project connects counting, pattern documents/web metadata, notes, yarn and usage, progress photos, reminders, saved work sessions and completion history. There is no KnitTools account or content-sync backend. The current Ravelry integration is its website in an in-app browser.

The five top-level tabs are **Projects, Library, Tools, Insights and Settings**. Projects is the ordinary start graph. First launch can show the eight-step onboarding journey before that graph; the compact empty Projects state and its local demo remain separate. Initial loading is explicit: default empty values are not proof that no projects or entitlement exist.

| Everyday workflow | User path | Important distinction |
| --- | --- | --- |
| Start or resume work | New Project → Counter; project card → overview; Continue button → Counter | Opening/navigating does not start a timed session |
| Keep counting context | Main +/−/Reset/Undo, target, compact secondary, stitches and extra counters | Each kind has its own stored state/rules; actual writes go through repositories |
| Organize a project | Overview sections and overflow actions | Overview shares Projects-scoped Counter state and the existing content editors |
| Read a pattern | Import/share/download PDF or attach a Library PDF → project reader | Metadata-only web/Ravelry links do not become readable PDFs |
| Record time | Explicit Start → persisted active session → Stop/review → saved session | Background correctness uses Room time anchors, not a background ticker |
| Keep yarn information | Project notes/links and independent planned/allocated/used amounts; Library My Yarn | Project usage never automatically deducts global stash quantity |
| Use tools/references | Tools calculators; Library reference material | Calculations/reference lookup are local; Copy and Ravelry have explicit separate boundaries |
| Review activity | Insights range and project filters, Session History and completions | Time and completion history are basic features. [Row totals and minutes per row](#working-pace-and-recorded-units) are free when all contributing sessions record Rows and net progress is positive. |
| Keep a backup | Settings → Backup & Restore → SAF export or confirmed replacement | Restore replaces local content; it is neither merge nor automatic sync |

Project creation is immediately usable at count zero. Optional setup suggestions, contextual notices and the offline guide help users discover features without creating required setup tasks. Free use, optional user-started trial and one-time Pro purchase share one content model; creation/admission gates and access to existing content are documented separately below.

### Feature availability at a glance

| User capability | Where it lives | Current implementation boundary |
| --- | --- | --- |
| Projects, craft/unit labels, folders, sorting, completion/reopening | Projects / project overview | Local Room data; one free active-project admission rule |
| Main count, target, history and Undo | Counter / Counter History | Atomic repository changes; target does not cap counting |
| Next step | Counter and Projects Continue card | Optional project text, independent of Notes, reminders and session timing |
| Lost count? and Correct count | Counter History | Latest available project photo and later changes. Correction requires an active project, a usable photo and explicit confirmation. |
| Secondary, extra, repeating, shaping and repeat-section counters | Counter and its content/actions sheets | Creation gates vary; persisted counters remain distinct from entitlement |
| Stitch tracking and row reminders | Counter | Stitches reset with a successful row change; reminders are in-app, not scheduled notifications |
| Start/Stop timing and recovery | Counter / Session History | One persistent active session; reviewed recovery for untrusted time |
| Saved PDFs, website metadata, retained Ravelry rows | Library / Saved Pattern detail | Local metadata and private PDFs; no current API import client |
| Multiple project PDFs and independent reader state | Project overview / PDF reader documents sheet | `project_documents` owns relations, ordering and reader state |
| Markup, chart regions/trackers, bookmarks and guides | PDF reader | Normalized geometry; bounded operations; project/master layer distinction |
| Photo-to-PDF creation | Pattern picker / image review | Camera and gallery staging, zoom, rotation, straightening, ordering and bounded conversion. No OCR. |
| Progress images | Project Photos / Library All Photos | Browse by photo, see the recorded count and date, open the viewer, share or delete. |
| Yarn cards, project yarn notes and amounts | Library My Yarn / project Yarn sheet | Separate metadata, reciprocal links and canonical meter usage |
| Practical calculations and reference tables | Tools / Library Reference | Local arithmetic/data |
| Statistics and activity visualization | Insights | Session-zone-aware time, progress, conditional minutes per row and completion counts. Charts, fabric, completion timeline and streaks require feature access. |
| Home-screen counter | Glance widget | Shared active project and canonical counter writes; Pro gate |
| Preferences and portability | Settings | Per-app language, visual/interaction settings, manual replacement backup |
| Trial and one-time Pro purchase | Pro Upgrade / contextual prompts / Settings | User-started local 14-day trial and Play INAPP product |
| Tester access | Same as Production | Older test builds can still grant Pro until updated. New builds ignore previous local demo activations. |
| Ravelry website browsing and selected PDF download | Global in-app browser | Website login/cookies, HTTPS download into Save Pattern |

The backend API, OAuth callbacks, old native Ravelry search/detail/import screens, cloud synchronization, voice processing, and AI-powered parsing are not currently reachable Android features.

## First launch, guidance and the bundled guide

### Eight-step onboarding journey

The first-launch journey is a full-screen `OnboardingScreen` before the ordinary Projects UI. `OnboardingViewModel.loadDraft` creates a draft only when no stored draft, dismissed welcome or existing project makes that inappropriate. Existing users are determined from **all** projects, including completed projects and projects hidden by folder filters. External PDF/share/counter requests have their own startup priority; the journey must not consume them as a demonstration action.

| Step in `OnboardingStep` | User-visible behavior | State and correctness boundary |
| --- | --- | --- |
| `Welcome` | KnitTools stamp, craft illustration, introduction, usage switch, independent crash-reporting switch and policy link | Continue saves the draft choices before opening Craft and works with sharing off |
| `Craft` | Illustrated Knitting, Crochet and Both choices | A tap selects and advances; Both creates knitting projects unless the project form changes the craft |
| `Needs` | Select what the app should remember: counting, pattern, returning, yarn or projects | Multiple selections preserve selection order; wording follows craft; these answers personalize presentation, not feature access |
| `Counter` | Working local +/−/Undo demo over a three-row pattern with a following reading line | `demoPatternRow(count)` is zero-based `floorMod(count, 3)`; two successful positive demo changes reveal a return card; no real count/session/history write |
| `Toolbox` | Two-column feature grid with feature names, cross-stitch icons and benefit text | `pickedJourneyTools` comes first in Needs selection order; Counting/Returning map to Counter, Projects to Insights; highlighted tiles are recommendations, not checkboxes; three icon details animate once |
| `Project` | Empty name field with a localized example, craft, starting count, optional target/PDF | Default starting count is zero; demo count is never copied; shared project validation and repository admission apply |
| `Ready` | Created project's name, next count and optional PDF name between hairlines | Available only after committed creation; no return to the form; Back and Continue advance to Price |
| `Price` | Shared Pro benefits/free content, confirmed offer, optional trial, purchase or free continuation | `onboardingPriceMode` decides Loading/Trial/Purchase/Continue/Skip from loaded facts; unavailable sales must not trap the user |

The step list describes the full route. [OnboardingPriceMode](app/src/main/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingPriceMode.kt) waits for readiness, skips Price for `PRO_PURCHASED`, and offers Continue for a running trial. An eligible unstarted trial takes precedence over a purchase quote. If the trial is unavailable, an available offer permits purchase, a pending product lookup waits and a terminal lack of an offer skips the step.

`OnboardingDraft` persists ID, step, ordered Needs choices, craft and explicit-choice state, demo count/history/increment tally, raw form text, options visibility, copied PDF URI/name, created project ID, completion and pending-exit state in **`onboarding_state` DataStore**. Demo history keeps the last 100 states and uses the project's 99,999 start-count ceiling. Undo does not decrease the tally that revealed the return example. The draft also records whether the journey was skipped when that is known. Back can revisit Welcome from Craft. Welcome Skip finishes directly and declines only undecided purposes. Skip on a later step leads to Price. Leaving Price continues into the app.

`CounterRepository.createOnboardingProject` performs project creation, optional document attachment and the unique draft receipt in **one Room transaction**. Schema 26's `onboarding_projects(draftId, projectId)` receipt prevents a second project when process death happens after commit but before DataStore catches up. Reload resumes an interrupted Ready as Ready; other unfinished drafts with a committed receipt resume Price. If a different project was created meanwhile, the old unfinished journey is completed rather than creating a duplicate. The receipt is not backed up as user content.

The PDF draft uses `OnboardingPdfStorage` and app-owned storage. Replacing/removing it persists the new draft before deleting the previous unused copy; a failed draft write cleans its new copy, and cleanup after persistence cannot undo a successful draft operation. Creation success remains authoritative if remembering the last craft subsequently fails.

`startTrial` queues the introductory trial journey only for `TrialStartResult.Started`, with onboarding origin recorded, before completing the draft. AlreadyActive completes without a second start introduction; expired/tampered/failed starts retain explicit feedback. Confirmed purchased status can finish the journey with Pro-active feedback. `exitPending` reopens the already-created project after interruption and is acknowledged separately; it is not a request to create another project.

Welcome edits and opening the policy do not commit a choice or emit a choice event. Continue saves both purposes before advancing. Settings → Privacy saves each choice independently. Both switches default to off. Returning users with an unknown crash decision can dismiss the privacy update in Projects or open Settings. Existing explicit usage decisions carry forward. The first measurable onboarding step after a new usage opt-in is normally Craft. [Optional release usage analytics](#optional-release-usage-analytics).

Welcome keeps the two pending choices in saveable UI state keyed by draft ID and privacy revision. Rotation can restore those edits. A newer Settings decision invalidates the old draft. Continue waits for a readable preference record. The preference write accepts the expected snapshot or an already-matching pair, so retrying after an interrupted step transition preserves the saved choices. Skip ignores pending switches and declines only purposes still undecided on disk. Welcome screen measurement samples the usage grant at entry. Opting in on Continue never retroactively records that Welcome impression.

The scrollable Welcome body places a centered title and introduction below the stamp and illustration, then a Privacy heading, two full-width switch rows with descriptions, dividers and an underlined policy link. The header illustration uses a 76 dp target height and a 114 dp artwork width when space permits. Each row exposes one switch action across its label and description. The footer keeps Continue separate from the scrollable body. The policy opens the external browser, and a failed launch shows local feedback. Settings reuses the same switch row and link. [Privacy controls](app/src/main/java/com/finnvek/knittools/ui/components/PrivacyChoices.kt)

A project creation attempt records submission before persistence. If the transaction reports an exception, the ViewModel reads the draft receipt. An existing receipt resumes the committed project. A confirmed missing receipt reports a write failure. Invalid input and the active-project limit have their own reasons. Cancellation propagates. The first counter-demo change qualifies for its one-time event only after its draft write succeeds and the observed usage grant still matches.

Visual assets are bundled clay-style WebP illustrations shown by shared `CraftIllustration`. Toolbox and choices use shared glyphs and staggered entrances; no infinite hero animation is required. Ready is a noninteractive summary, not a second Continue control. The preview build's simulated price/purchase UI belongs only to the isolated onboarding package; release uses the real billing/no-op variant facade.

Sources: [OnboardingDraft.kt](app/src/main/java/com/finnvek/knittools/domain/model/OnboardingDraft.kt), [OnboardingViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingViewModel.kt), [OnboardingScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingScreen.kt), [OnboardingSteps.kt](app/src/main/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingSteps.kt), [OnboardingToolbox.kt](app/src/main/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingToolbox.kt), [OnboardingPriceMode.kt](app/src/main/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingPriceMode.kt), [OnboardingPdfStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/OnboardingPdfStorage.kt).

### Starter-project setup and the compact Projects start state

The ordinary empty Projects screen remains `ProjectsStartState` after the full journey. It is a separate presentation from onboarding and from the real project workspace. Its local example does not create project/history/session data.

An active starter project's overview can show a flat **Project setup** section directly below Continue. Its four optional suggestions are Target, Pattern, Yarn and Work Time. They derive from an actual target, an attached project document or compatible web pattern, linked yarn/project yarn notes, and a saved session. A positive count does not satisfy Target, and starting at zero is immediately usable. Incomplete suggestions sort first; complete rows have no action. There is no aggregate progress meter or all-done message.

Hide persists in `onboarding_state`. When all four facts become complete, the section remains for the current visit and is hidden on a later visit, including return to a reused navigation entry. `ProjectSetupVisit(projectId, routeEntryGeneration)` distinguishes navigation return from recreation; `CounterViewModel` owns persistence and the current celebration visit. Work Time opens the Counter actions sheet at its Work Session section for the selected project. The destination waits for that project and an unblocked entry. Opening the sheet leaves the timer stopped until the user selects Start.

Sources: [ProjectSetupProgress.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/ProjectSetupProgress.kt), [ProjectSetupList.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectSetupList.kt), [ProjectsStartState.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectsStartState.kt).

### Contextual notices and project completion

Guidance is delivered through onboarding, the bundled guide and inline notices. `ContextualNotice` places explanatory text and two button-role actions between horizontal hairlines. The neutral Skip action aligns with the start of the message and the primary action with its end. The component uses localized text and shared touch-size and color tokens.

| Surface | Visibility and actions |
| --- | --- |
| Projects backup notice | Appears below the active list from seven days after the first recorded use when any project exists, including a completed project or a project outside the current folder. The first-use date is initialized on application-scope IO. Skip persists the dismissal. The primary action opens Backup & Restore. A successful export records that a backup was created and also hides the notice. |
| Project PDF follow notice | Appears above the reader's bottom bar when a project counter and ready document are available, follow is off, and the one-time notice is neither dismissed nor blocked. Menus, sheets and markup suppress it. Skip persists dismissal. Enable uses the active document's normal follow command. A successful resolution dismisses the notice; the top-bar guide control independently opens settings without changing values. |

Both dismissals live in the separate `onboarding_state` store. The reader notice has one app-level dismissal. Follow itself remains document-specific. The former floating-tip state is removed when the onboarding store is first read.

`ProjectCompletedSheet` consumes a committed, single-project completion event once by event ID. The Counter retains the event snapshot while clearing the selected project. Bulk completion and repeated requests for an already-completed project produce no celebration. Reopening allows a later completion event. Next opens ordinary project creation with the current quota and folder rules.

[ContextualNotice.kt](app/src/main/java/com/finnvek/knittools/ui/components/ContextualNotice.kt), [ProjectListViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListViewModel.kt), [PatternViewerBottomBar.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerBottomBar.kt), [OnboardingStateRepository.kt](app/src/main/java/com/finnvek/knittools/repository/OnboardingStateRepository.kt), [ProjectCompletedSheet.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectCompletedSheet.kt).

### Offline guide and contextual actions

The bundled **How to Use KnitTools** guide has 17 topics and 155 articles. [GuideContent.kt](app/src/main/java/com/finnvek/knittools/ui/screens/guide/GuideContent.kt) connects each article to localized steps, examples, related articles and actions. [GuideIllustrations.kt](app/src/main/java/com/finnvek/knittools/ui/screens/guide/GuideIllustrations.kt) uses read-only controls and sample data. All 14 locales include the offline [guide resources](app/src/main/res/values/strings_guide.xml). Search matches article text and localized terms on the device. Queries stay out of analytics.

Settings and the project overview footer both open the guide in the originating tab. Back restores the article or search results and scroll position. Project actions use the originating project when suitable. Without a target, users choose among eligible projects or can create one. Navigation checks the originating entry after asynchronous lookups. The guide is free to read. Pro markers wait for initial entitlement readiness and linked tools keep their normal access rules.

Sources: [GuideContent.kt](app/src/main/java/com/finnvek/knittools/ui/screens/guide/GuideContent.kt), [GuideScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/guide/GuideScreen.kt), [GuideViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/guide/GuideViewModel.kt), [GuideNavigation.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/GuideNavigation.kt).

## Projects and organization

### Projects, folders, sorting, and selection

Ordinary project creation accepts an optional starting count (empty means 0; valid range 0–99,999) and target (empty means no target; otherwise 1–99,999). `ProjectStartValues` is the shared parser, including the existing target dialog. `CounterRepository.createProject` resolves an existing attempt receipt before checking the active-project quota. A new project stores its starting values directly. Its initial count creates no history row, session checkpoint, linked-counter delta or reading-line movement. Undo immediately after creation does nothing. Imported-PDF creation keeps its existing behavior.

The Create variant of `ProjectDetailsSheet` uses shared labeled fields, a craft-aware next-count helper, and a noninteractive `ContinueProjectCard` preview only before the first project. Name, craft and starting count are immediately visible; unit/custom label and target are under saveable **More options**. Restored advanced values open the disclosure. Collapsing preserves values, clears focus and cannot hide blocking validation errors; IME traversal visits only visible fields. Edit mode keeps name/craft/label scope. Unfiltered `observeHasAnyProject()` drives first-project behavior even when completed projects or other folders are hidden. Successful ordinary creation remembers the craft and marks the starter project only when the database was empty before insertion. Pending creation preserves count/target through quota retries; Java serial UID remains 1 while payload version 3 carries a saved attempt ID for idempotent submission. The submission reader discards earlier payload versions because they have no durable attempt ID.

**Creation.** New Project uses the shared `ProjectDetailsSheet`/`FormSheet`. The draft includes a name, craft type, main-counter label, optional custom label, starting count and optional target. Names are trimmed and must be nonblank. `ProjectNameRules` compares trimmed `Locale.ROOT` lowercase names across existing projects; a collision becomes `Name (2)`, then the next free suffix. This is a repository naming rule, not a database unique index. Custom count labels are trimmed and limited to 32 UTF-16 units. At the boundary the sanitizer backs up to a character break and avoids splitting a surrogate pair. An empty result falls back to the craft’s default label. [Label rules](app/src/main/java/com/finnvek/knittools/domain/model/MainCounterLabelType.kt)

`CounterRepository.createProject` checks the active-project quota and optional folder in the transaction that inserts both project and assignment. The form defaults to the last-created craft (initially knitting), its default counter label, and a zero starting count. New-project completion opens Counter. A project created from an incoming PDF is knitting/rows and unfiled; project plus PDF attachment is one transaction, so attachment failure does not consume the free slot with an empty project. `ProjectNameRules` has no independently enforced maximum name length; the 50-unit folder/extra-counter limit must not be invented for project names. Archive text-field limits remain a separate acceptance boundary.

**List and overview.** Normal cards open `project_overview/{projectId}`. A card uses the newest progress photo or a craft-specific `FabricSwatch`, the original-cased name, section/progress text and, for completed items, completion date. It has no separate counter button. The Continue hero body opens overview; its separate continue control opens Counter. The overview and Counter use one Projects-scoped `CounterViewModel` and the shared `ProjectContentHost`.

The overview displays the project photo or fabric fallback, name, completion state, Continue card, yarn, pattern/documents, notes, photos, reminders and total recorded work. The Photos section previews up to three images. The Reminders section distinguishes a genuinely empty list from one containing only completed reminders. See all opens the full list when it contains entries beyond the preview. Edit details, folder move, completion/reactivation and delete belong to the actions menu. Opening the overview does not start a session.

**Sorting and visibility.** `ProjectSortOrder` offers Updated, Name and Created; default is Updated. Active Updated sorts by `updatedAt DESC`, completed Updated by `completedAt DESC`, Name by SQLite `COLLATE NOCASE ASC`, and Created by `createdAt DESC`, with `id DESC` tie-breaks. Active/completed flows are SQL sorted before folder filtering. The completed-project visibility preference is global and defaults false. Continue picks the first visible active project in that order with `count > 0`; with no positive-count candidate there is no hero. The active count still includes the hero project. The hero is not another independently persisted project selection.

**Folders.** The Projects title is a `ScreenTitleSelector` that opens a scrollable folder sheet. All Projects and Unfiled are typed virtual filters; neither is a database row or sentinel folder ID. A missing assignment means Unfiled. Each project has at most one assignment. Folder creation, rename, ordering and deletion are free metadata operations.

Folder names preserve trimmed display text, reject controls and Unicode line/paragraph separators, and have a 50-unit Kotlin string limit. Uniqueness is NFC-normalized plus `Locale.ROOT` lowercase. Bulk moves deduplicate IDs and validate every project and destination before writing. Deleting a folder deletes its assignments and leaves projects intact.

`ProjectListViewModel` stores its folder filter in `SavedStateHandle`. A new task starts at All Projects. A restored folder is checked only after an actual organization snapshot, so an initial empty placeholder cannot invalidate a valid filter. Folder mutations must not alter project timestamps, counters, sessions, files, documents, photographs or yarn.

**Selection.** Long press enters multi-select; active and completed rows can be selected together when visible. The shared `SelectionActionBar` exposes move, complete, and destructive delete. Selection is reconciled with visible rows when filters/visibility change; Select All does not act on hidden projects. Bulk complete/delete processes projects sequentially and stops on the first unavailable/failing result; earlier successful projects are not rolled back as one batch. Folder bulk moves instead validate the whole set and write their metadata transactionally. Library, Insights, widgets, ID navigation and histories are not filtered by the Projects folder selection.

**Completion, reopening and deletion.** Completion records each active-to-completed transition in `project_completions` with a zone, in the same repository transaction as the lifecycle change. Reopening clears the current completion state but preserves events; a later completion adds another event. Existing multiple active projects remain usable without Pro. New creation or reopening is admitted free when no active project exists; an additional active project needs current access. Completed projects do not use the free active quota.

An active work session introduces an explicit completion/save-or-discard decision and stale-session checks. Deletion resolves the active session before deleting, cascades project-owned records, clears reciprocal yarn links, and cleans unused private files after commit. These operations are not implemented by removing a list item optimistically.

Sources: [ProjectListViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListViewModel.kt), [ProjectCreationActions.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectCreationActions.kt), [ProjectFolderRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectFolderRepository.kt), [ProjectNameRules.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectNameRules.kt), [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt).

#### Completion and deletion boundaries

A project can move from Active to Completed between separate Room emissions. Projects removes IDs already present in the completed snapshot from the active list before applying the folder filter. A loaded folder snapshot also dismisses a pending delete confirmation if its target has disappeared. On the Move screen, Retry after a read failure reloads folders. Retry after a failed move uses the saved move request for that project. [ProjectListViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListViewModel.kt) and [ProjectFolderMoveViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectFolderMoveViewModel.kt)

The project lifecycle is not a universal read-only flag over every related table. Canonical main-count changes reject completed projects, and the repository also rejects adding a new extra counter to a completed project. Existing content operations have their own guards; do not infer that every note, file, reminder or metadata mutation is prohibited merely from completion. The completion writer now verifies that the row still exists before recording the transition, so a delayed action cannot manufacture an event for a deleted project.

Project deletion collects the candidate files in the Room transaction and commits the project and child-row deletions. After commit, the repository requests a refresh of all placed counter widgets so they can resolve another active project or show the empty state. It then cleans up photos, drafts, captures and unreferenced PDFs even if the widget refresh fails. A failed transaction leaves the widgets and files alone. [Deletion ordering test](app/src/test/java/com/finnvek/knittools/repository/DeletionCleanupOrderingTest.kt) Completion and reopening preserve documents, yarn usage and prior completion events. The optional destination folder is validated in the same transaction as project creation and the active-project entitlement check.

## Counting, reminders and notes

### Main counter, target, history, and Undo

**Next step.** On the counter, use Add next step to record where to resume. The pencil reopens the [editor](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/screens/counter/NextStepComponents.kt) to edit the instruction or mark it done. Cancel discards the draft. The [Projects Continue card](app/src/main/java/com/finnvek/knittools/ui/components/ContinueProjectCard.kt) shows the saved instruction and newest project photo when that image loads. Completing the step clears only the instruction.

[CounterViewModel](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt) keeps the draft and the original value. [CounterRepository](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt) trims the text, rejects blank or oversized input, and uses the original value to guard both edits and completion. If the write fails or another edit won, the editor keeps the draft and reports the failure. The field belongs to the project and survives backup and restore independently of notes, reminders, counter readings and the numeric step size.

`nextStep` is nullable text in `counter_projects`. The repository accepts 1–262,144 Kotlin string units after trimming (`BackupLimits.MAX_FIELD_CHARACTERS`). `updateNextStep` compares the expected text and project ID before writing. A general project edit preserves the current stored instruction. Marking a step done neither finishes the project nor appends a note. An older backup can restore with no instruction.

The main workspace prioritizes the unit label, a large count, increase/decrease controls and Undo. The count label is Rows, Rounds, Repeats or custom text; craft-aware/localized display slots come from `CounterValueFormatter` and `MainCounterDisplayText`, not scattered hard-coded row strings.

Increment/decrement use a positive configured step. Arithmetic uses wider intermediates, floors at zero and saturates at `Int.MAX_VALUE`. A change that reaches a bound without changing the count is a no-op and does not replace the reversible history. Reset is a persisted change to zero. A positive optional target adds the common progress bar and localized “of”/remaining text; users may continue beyond it. Completed projects reject working-count mutations.

`CounterRepository.applyMainCounterChange` rereads the current project, then updates count/history, resets current stitch if tracking is enabled, applies linked-counter deltas, follows the active document's reading line, and checkpoints an active session inside one `DatabaseTransactionRunner` boundary. Widget count changes use `applyWidgetCountChange`, which delegates to this same operation.

History rows store the action, before/after values and timestamp, plus nullable linked-counter and session-undo snapshots. Undo chooses the newest **inserted history ID**, independently of wall-clock movement, and requires the matching project, nonnegative unequal values, a current count equal to the recorded new value, and a supported reversible action with consistent direction. It writes the previous value and deletes that history row atomically with dependent counter/reader/session work. Repeated Undo can walk earlier valid rows; it is not a transient UI-only snapshot or arbitrary historical restore.

The counter workspace gates startup content on project selection, preferences, Pro state, active-session state and initial session refresh. Its reminder, extra-counter, document and completed-session observations must each carry the selected project ID. A valid empty result counts as loaded. Switching projects must not expose the previous project's readiness or data. [CounterViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt)

Schema 27's `linkedCounterDeltasJson` stores each affected counter's **actual clamped delta**. Undo reverses those deltas rather than the requested main delta, and does not modify a counter linked after that history entry. Legacy null snapshots keep their inverse-main-delta fallback. Schema 28's `sessionUndoJson` stores session row-accounting anchors. Restoration requires the same session token and unchanged reviewed duration/row baseline. Matching recovery tokens restore row fields directly; a transition from no recovery into an unreviewed recovery state is handled explicitly, including transfer of pending/unreviewed progress for LONG_RUNNING. A new session or explicit review baseline cannot be rewound. Old/malformed/inapplicable snapshots keep the compatible fallback, and **elapsed time is never restored backwards**. Backup remaps embedded counter IDs and clears session undo snapshots because restoration creates new session identities.

Undo of a Reset that predates the active session updates the observed-row anchor without crediting restored pre-session progress as work. It uses session identity when the snapshot exists and the history/start timestamp for legacy rows. Reset at zero preserves the earlier Undo value.

The ViewModel can update the count optimistically. Post-write reads check project-selection, observation and action versions before publishing. If the write reports no change and the readback fails, the ViewModel can restore the last confirmed count and stitch for the same project while preserving the current step. It updates local repeat-section presentation and syncs the widget only from a fresh persisted read. Committed facts own history and celebrations.

Counter History is a separate route with a project label, date grouping and locale/device time-format display. Missing/deleted project state leaves the route. The completed-session ceiling described below is not a limit on counter-history rows.

#### Checking and correcting a count

**Counter History → Lost count?** opens [CountRecoveryScreen](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/screens/counterhistory/CountRecoveryScreen.kt). The Counter actions sheet can add a hint below Counter History when a project photo with a recorded reading can be displayed. The comparison remains accessible from history even if there is no photo. This helps someone compare their work with a progress photo. Session recovery deals separately with uncertain elapsed time.

1. [CountRecoveryViewModel](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/screens/counterhistory/CountRecoveryViewModel.kt) resolves the project and presents its current count, the newest available project photo and the events strictly after the photo timestamp. The photo query orders by `createdAt DESC, id DESC`. An unavailable newer file can be skipped. Opening the comparison photo enlarges it read-only. A missing photo and an empty event list have different messages.
2. A saved photo reading of zero means unknown. A current count of zero is still displayed. The increase summary requires a known starting reading and an unbroken chain of increases from that reading to the current count, ordered by time then history ID. Gaps, decreases, resets and corrections suppress that inference. The user can still inspect the events. The app does not infer a historical unit from today's editable label or count stitches from pixels.
3. **Correct count** accepts a different whole number from 0 to 2,147,483,647. Grouped input must round-trip through the current locale. The sheet previews the main change, clamped values for eligible linked counters and any stitch reset. Its one-unit controls are independent of the project's normal step size. Reviewing, editing and cancelling make no history entry.
4. [CounterRepository.correctMainCounter](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt) rereads the active project, latest history ID, comparison photo and linked readings inside the transaction. The [comparison snapshot](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/domain/model/CountCorrection.kt) includes the label and current stitches. A changed snapshot or undecodable image prevents the write. A successful save records `correction` and the actual before/after counts, applies the normal linked, stitch and reading-line updates, and refreshes widgets after commit. Session accounting is restricted to that project.
5. When the latest event is an eligible correction for this photo, **Undo correction** replaces the correction action. Undo checks the latest history ID, matching photo, expected count and confirmed stitches again. A later change cannot be silently undone in its place. [LinkedCounterDeltas](app/src/main/java/com/finnvek/knittools/data/local/LinkedCounterDeltas.kt) stores the optional `photoId` alongside numeric counter IDs in `linkedCounterDeltasJson`. Restore remaps that reference when the photo survives. The original photo reading remains unchanged.

Sources: [CounterLogic.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/CounterLogic.kt), [CounterValueFormatter.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/CounterValueFormatter.kt), [CounterHistoryViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counterhistory/CounterHistoryViewModel.kt), [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt).

#### Main-counter step size: presets and custom amounts

**Meaning and entry point.** The circular `×N` button between the main minus and plus buttons displays the selected project's saved `counter_projects.stepSize`, initially **1**. It opens `MainCounterStepSheet`; it does not cycle through values or multiply the existing count. A tap on plus/minus adds/subtracts the configured amount once. Tapping the main hero/count surface uses the same increment action and step; activating the step ring or another child control must not also trigger that surface increment. The image buttons use ordinary `clickable` actions, without hold-to-repeat. This is a basic feature with no Pro gate. It does not change the step of the secondary counter, stitch counter or independently configured extra counters.

**Editor contract.** The shared `FormSheet` title follows the main counter label: **Rows per Tap**, **Rounds per Tap**, **Repeats per Tap**, or `<custom label> per Tap`. Its description is “Choose how much one tap adds or subtracts.” A `SegmentedToggle` offers **1, 2, 5** and a `NumberInputField` accepts a **Custom amount** with placeholder `10`. Opening with a preset selects that segment and leaves the text empty; another saved value pre-fills the custom field and selects no preset. Selecting a preset clears custom text. Editing custom text clears the preset, even if the typed value is `1`, `2` or `5`; the two input modes are mutually exclusive.

`parseMainCounterStepSize` in `CounterLogic.kt` trims surrounding whitespace, requires nonempty digit-only text, parses an `Int` without overflow, and accepts **1–99 inclusive** (`MAX_MAIN_COUNTER_STEP_SIZE = 99`). Empty text, zero, negatives, signs such as `+5`, fractions, decimal separators, scientific notation, values above 99 and overflow are invalid. Invalid custom input shows the localized range error and disables Save; a selected preset remains valid with an empty custom field. Typing or choosing a preset changes only the draft. Cancel/dismiss before saving leaves the saved step unchanged.

**Save, failure and lifecycle.** `ProjectContentHost` keeps sheet visibility in `rememberSaveable(state.projectId)` and keys the sheet composition by project ID. Preset/custom drafts are `rememberSaveable`; busy/error state and the save `Job` are in-memory. The route passes its expected project ID to the public, non-suspending `CounterViewModel.setStepSize(size, expectedProjectId, onResult): Job`. This captures the selection generation before launching in `viewModelScope`; private `saveStepSize` serializes saves through `stepSizeSaveMutex`, validates the range and checks both project ID and selection generation before and after the repository call. A stale sheet, a switch to another project or a reopened selection cannot apply a late result to the current UI. After success, the ViewModel updates the step on the latest counter state, preserving any count observed while the write was suspended.

While saving, the confirm action shows busy state, repeat Save is blocked, Cancel/dismiss callbacks are guarded, and preset/text changes are ignored. The result callback closes the sheet on success; `false` keeps the draft open, displays “Could not save the step size. Try again.” and allows retry. Ordinary write exceptions become failure; coroutine cancellation is rethrown. `DisposableEffect` cancels the returned job when the sheet leaves composition, preserving cancellation when its project/route disappears. Cancellation or a stale result after a database commit is not a compensating database rollback.

**Persistence boundary.** `CounterRepository.updateProjectStepSize` validates **1–99** on injected `@IoDispatcher`, checks that the project still exists inside `DatabaseTransactionRunner`, then calls `CounterProjectDao.updateStepSize`. That SQL updates only `stepSize` and `updatedAt`. Saving a step does not change the count, add/delete counter history, reset stitches, move linked counters or reading guides, or start/finalize/checkpoint a session. Even saving the same step executes this timestamp update. The setter has no completed-project check; the separate working-count mutation still rejects completed projects. This reuses the existing Room column and model default of 1, with no schema migration or global DataStore preference. The 99 limit belongs to the new-input/save contract: `CounterLogic` itself only enforces a lower bound of 1 and does not retroactively clamp existing positive stored steps to 99.

**Counting, history and widget behavior.** Each main-button tap remains one `applyMainCounterChange` transaction and one history entry for a real count change. The repository rereads the persisted count and step; it does not trust an optimistic UI value or simulate N individual taps. At count 12 with ×5, plus produces 17 and minus produces 7. At count 2, minus with ×5 produces 0, an actual delta of −2; near `Int.MAX_VALUE`, increment similarly clamps. A no-op at a bound adds no history. One Undo restores the whole previous tap, including a clamped tap, and retains the currently configured step. Changing the step itself creates no Undo entry and does not erase earlier history. Reset still means zero, not subtraction by one configured step.

Actual signed count deltas drive linked extra counters, current-stitch reset, active-document reading-line follow and active-session row checkpointing through their existing canonical transaction rules. `applyWidgetCountChange` delegates to this same repository operation, so widget plus/minus also use the project's saved step even though the widget has no step editor. Step settings remain independent per project.

**Presentation and accessibility.** `MainCounterStepButton` uses the shared circular `CounterStepButtonFace`, a transparent interior, neutral ring/text at ×1 and primary ring/readable-primary text above 1. `CounterButtons` measures the label using dimensions owned by `CounterDimens`: 8 dp padding per side, a **48–96 dp** ring size and 8 dp gaps from the main buttons. The control exposes Button semantics and a localized description containing the label-specific title, current step and Change action. Plus/minus descriptions include the configured amount above 1; at 1 they retain the existing singular unit wording. The visible multiplier uses the multiplication sign `×`, via resources, rather than a literal ASCII `x`.

For steps above 1, successful local count changes in `increment`, `decrement` and `reset` attempt to emit a project-tagged `MainCounterStepFeedback` containing the **actual clamped UI delta**. A signed value such as `+5` or `−2` appears beside the main number for **900 ms** in a reserved 72 dp area; no delta is shown for step 1, a no-op or Undo. Collection is active only while the route lifecycle is STARTED, uses `collectLatest` and clears on replacement, lifecycle exit or project change. The flow has no replay and one extra buffer slot, so feedback is transient/best-effort. The delta is emitted before persistence, not as a save receipt; authoritative repository rereads can correct the optimistic count. Decorative delta text has cleared semantics to avoid a second announcement of the counter change.

Implementation entry points: [MainCounterStepSheet.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/MainCounterStepSheet.kt), [CounterScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreen.kt), [CounterWorkspaceSections.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterWorkspaceSections.kt), [CounterViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt), [MainCounterDisplayText.kt](app/src/main/java/com/finnvek/knittools/ui/components/MainCounterDisplayText.kt), [CounterDimens.kt](app/src/main/java/com/finnvek/knittools/ui/theme/CounterDimens.kt), [CounterProjectDao.kt](app/src/main/java/com/finnvek/knittools/data/local/CounterProjectDao.kt). See the [feature-to-test ownership map](#feature-to-test-ownership-map) for the corresponding tests.

#### Step-size state and asynchronous ownership

The stored main-counter step is exposed through presets and custom input. The repository's setter changes only the selected project's step and update timestamp; it is not a count mutation and therefore creates no count-history row, session row delta or reminder hit. A subsequent increment/decrement uses the persisted step through the canonical counter change.

The ViewModel serializes saves with a mutex and returns its save Job to the sheet. **Sheet disposal cancels that Job**; user dismissal is blocked while saving. Project/selection identity is checked before and after writing, and success updates the latest counter state without replacing an intervening count. A cancellation or stale result after commit cannot roll back that committed write. This boundary is separate from extra-counter step fields and adds no Pro feature.

### Secondary, extra, repeating, shaping, and repeat-section counters

The compact legacy secondary counter belongs to `counter_projects.secondaryCount`. It is not a named extra counter and must not be copied into `project_counters`. Its monotonic `secondaryCounterUsed` flag preserves use after trial/Pro ends.

Named extra counters are project-owned rows with a positive step, order and typed configuration. Add Counter validates a trimmed nonblank name of at most 50 Kotlin string units, a nonnegative count and valid type-specific fields. Existing item menus expose rename, reset and delete. Counters lists the main counter first, followed by every visible named counter. The main name is optional and separate from its unit. Count-up edits can change the name, value, target, unit, step and link without changing the counter type.

| Type | Persisted configuration and current behavior |
| --- | --- |
| `COUNT_UP` | The optional target is informational. Counting continues past it. Repeat and shaping fields are cleared. |
| `REPEATING` | Positive `repeatAt`; direct increment wraps `(count + step) % repeatAt` when the threshold is reached |
| `SHAPING` | Nonnegative starting stitches, signed stitch change, positive `shapeEveryN`; the counter increments normally and the display shows its cadence cycle |
| `REPEAT_SECTION` | Positive start row, inclusive end at/after start, positive repeat total; position is derived from main rows and cannot be linked as a delta counter |

**Presentation differs from raw storage.** `CounterValueFormatter.cyclePosition` returns zero for a zero/nonpositive count and otherwise a one-based cycle position, showing the cycle length at exact positive multiples. It uses `repeatAt` for repeating counters and `shapeEveryN` for shaping. A directly wrapped repeating count can therefore be zero. Shaping stores and validates starting-stitch and change metadata and displays the configured cadence. Automatic stitch-total forecasting and next-shaping-row calculation are outside the implemented scope.

**Linked counters.** The add draft can mark eligible extra counters linked to main. The canonical main transaction adds the actual signed main-count delta to their stored count, clamped to `0..Int.MAX_VALUE`, and records each actual linked delta in history. This path does not call the direct repeating increment/modulo routine; linked and manually incremented repeating counters must not be documented as identical storage transitions. Snapshot-backed Undo reverses the recorded per-counter deltas; legacy history uses the inverse main delta. Repeat-section counters are excluded because they already derive position. Newly created extra counters use positive sort order so they cannot match the legacy zero-order secondary-counter backfill filter.

**Repeat sections.** With length `end - start + 1`, section state starts at count zero/repeat one before the start. Within the range, repeat and row are derived with quotient/remainder. At `start + length * repeats - 1` and beyond, the section is complete and clamps to its final tracked repeat. Progress uses wider arithmetic. This state is interpreted through `RepeatSectionLogic` and the formatter; the generic extra-counter increment/decrement do not advance a repeat section.

Creation requires `MULTIPLE_COUNTERS` and, for shaping/repeat sections, its specialized feature gate. Existing counters remain content when access ends. Legacy generated “Pattern repeat” duplicates are excluded at the UI boundary, not promoted into another canonical counter.

Sources: [ProjectCounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectCounterRepository.kt), [ProjectCounterLogic.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/ProjectCounterLogic.kt), [RepeatSectionLogic.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/RepeatSectionLogic.kt), [MultiCounterComponents.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/MultiCounterComponents.kt).

The compact secondary counter serializes taps in the ViewModel. Each repository step reads the stored secondary value in its transaction before adding or subtracting one. This matters at zero, where a decrement followed by an increment produces one. Its step is independent of the main counter's custom step. First use checks entitlement. An existing secondary counter remains usable after entitlement ends. [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt) and [CounterViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt)

### Stitch tracking and row reminders

Stitch tracking is independent of secondary and extra counters. Enabling tracking without a positive total opens the total dialog; confirming stores the total and enables tracking together, and cancellation leaves it disabled. Editing the total alone preserves the prior tracking choice. Current stitch is constrained to `0..stitchCount`; lowering the total clamps it. Disabling preserves the total and resets the current position, while clearing the total disables tracking. A successful main-row change resets the tracked current stitch. Completed-project guards apply to working stitch mutations.

Reminders are project-owned in-app messages for an exact target row or positive repeat-interval multiples. Message text is trimmed, nonblank and at most 200 characters. Creation is Pro-gated; existing reminders have edit/delete actions through `ReminderRepository` with project ownership and optional expected-row checks. Dismissal/presentation is separate from data ownership.

These reminders are not Android alarms, WorkManager timers, push notifications or a notification-permission feature. They do not promise an alert for every intermediate row skipped by a larger step. The counter's active alert and haptic behavior depend on current matching state.

Sources: [ReminderLogic.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/ReminderLogic.kt), [ReminderRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ReminderRepository.kt), [CounterViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt), [ReminderComponents.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/ReminderComponents.kt).

Dismissal records the current row and the set of acknowledged reminder IDs. Acknowledging one of several reminders at the same count leaves the others eligible. A repeat can become eligible at a later matching count. The stored reminder row and the transient dismissal have separate owners. [CounterUiStateReducers.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterUiStateReducers.kt)

Reminder matching is exact: the configured target itself matches, and a repeating reminder matches when the current count is at or above the target and its difference from the target is divisible by the positive repeat interval. A multi-step count jump is evaluated at its resulting count; it is not an instruction to replay every skipped row. Completed reminders do not trigger. Repository validation requires a positive target, a null or positive interval, and a nonblank message; message normalization trims and limits it to 200 Kotlin string units without cutting a surrogate pair. Updates/deletes validate project ownership and, where supplied, the expected reminder snapshot. See `domain/calculator/ReminderLogic.kt` and `repository/ReminderRepository.kt`.

### Local notes and concurrent editors

Notes are available as a project content sheet and a full-screen `notes_editor/{projectId}` destination. The full editor's top bar says Notes; `ProjectNameLabel` supplies context while preserving the project name's case. There is no remote journal processing, cleanup model, voice transcript or cloud rewrite.

`NotesEditorViewModel` debounces saves by 1,000 ms, exposes immediate save/discard and write-failure state, and retains later typing across an older write result. Inline draft text and merge base share a 16,384-string-unit budget. Larger drafts use a saved UUID and project-scoped `NotesDraftStorage` backed by `AtomicFile` in `noBackupFilesDir`. On a normal restore the editor tries its disk draft, then inline state, then the Room note. An interrupted final save can also leave a recovery patch, which the editor checks first. A clean immediate save adopts the latest observed text without rewriting it. Focus and cursor-only callbacks do not submit text changes. Abrupt termination before the draft or Room write can lose the latest edit. [NotesDraftStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/NotesDraftStorage.kt)

`CounterRepository.saveProjectNotes` compares the requested result against its editor base and current stored content. Concurrent independent content is merged instead of blindly overwriting the latest project row; merged blocks use the existing separator convention. `notesCreated` is monotonic and preserves access to content previously created under entitlement. A new nonblank first use requires authorization/current access.

Sources: [NotesEditorViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/notes/NotesEditorViewModel.kt), [NotesEditorScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/notes/NotesEditorScreen.kt), [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt).

| Notes editor event | What the next editor or write sees |
| --- | --- |
| Typing continues during autosave | The next write waits for the interrupted job and rereads Room. If the earlier write had already committed a merge, reconciliation uses the pre-merge text and the merged result to preserve later corrections and deletions alongside independent edits. |
| The editor closes with unsaved changes | The final writer runs in application scope. It retains the reconciled draft and its base before the Room write. A successful save clears recovery state. If a reconciliation read fails, the final writer retains the last edit and its base. A missing project ends the write. |
| A long final draft also fails to write to disk | Saved state can hold a bounded patch containing SHA-256 hashes of the base and result, common prefix and suffix lengths, and replacement text. A matching base allows reconstruction. A matching result means the edit reached Room. |
| The patch cannot be encoded, or no longer matches Room | The editor uses the available disk or inline draft, or the stored note. It exposes save failure and holds automatic saving until the user acts. A large replacement can exceed the patch budget too. |
| Project deletion or replacement restore commits | Cleanup removes private draft files for the deleted project, or all prior project drafts after replacement. Room owns the saved project note. |

The editor observes entitlement alongside the project. Losing access preserves the draft. For first-note creation, the repository can await initial access before acquiring the write transaction, then reads the current row and checks the applicable authorization inside the transaction. Existing notes and the persisted `notesCreated` flag preserve editing after trial expiry. [NotesDraftPatch.kt](app/src/main/java/com/finnvek/knittools/ui/screens/notes/NotesDraftPatch.kt) and [NotesEditorViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/notes/NotesEditorViewModel.kt)

## Sessions, timing and recovery

### Work sessions and history

**Explicit work lifecycle.** Start/Stop actions control a single Room-owned active session across the application. Navigation, backgrounding, opening history, and ViewModel clearing do not start or finalize it. A UI ticker updates visible timing; durable wall-clock/elapsed-realtime/boot/zone anchors establish correctness while the app is not ticking.

Starting distinguishes Started, Already Active, Project Conflict, Missing Project, Completed Project, History Limit Reached, and Persistence Failure. Only one active project session exists. Main app/widget counter changes checkpoint trusted duration and net counter progress in the same transaction as counting. Completed session rows store start/end counter values (legacy row-named fields), display minutes, exact seconds, net counter progress, and a zone captured at session start. The completed-session retention ceiling is 100,000 rows.

**Timing and recovery.** On the same trusted boot, elapsed time is checkpointed seconds plus the nonnegative elapsed-realtime difference, with saturating addition. Recovery review is required for invalid anchors, changed boot count, regressing elapsed realtime, or an unreviewed interval of at least 86,400 seconds. When either boot count is unavailable (some devices do not maintain `BOOT_COUNT`, and a read can fail transiently), the session requires review without a suggested duration. Reasons are `REBOOTED`, `BOOT_IDENTITY_UNAVAILABLE` (missing boot identity), `INVALID_ANCHORS`, and `LONG_RUNNING`. A session already in review displays checkpointed plus suggested duration until it is resolved. A credible wall-clock duration after reboot is a suggestion, not silently trusted time.

**Review actions.** Active records carry a stable `sessionToken` and a `recoveryIntervalToken`. Stop/discard/prompt/recovery operations reject stale context. Stop refuses automatic finalization while review is needed. Recovery Add continues from new trusted anchors; Discard and Edit finalize through idempotent token-guarded repository transactions. Invalid duration, stale action, history limit, and persistence failures remain explicit outcomes. Completion/deletion UI decisions do not replace repository safeguards.

**History and metrics.** Session History supports project context and a delete menu. Completed history rows have no edit action; duration editing belongs to active-session recovery. Display minutes remain compatible with old rows, but calculations use exact `durationSeconds` and `rowsWorked`. New zone IDs preserve the original local day when a session is later viewed elsewhere; legacy null zones fall back to the current device zone. Cross-midnight splitting belongs to the metrics/Insights calculation, not a naive UTC-date grouping.

**Unit at Start.** `CounterRepository` takes the resolved main-counter label when the session begins. `active_sessions.counterUnit` stores `ROWS`, `ROUNDS`, `REPEATS` or `CUSTOM:` followed by the custom name. Recovery retains that value. Finalization copies it to `sessions.counterUnit` even if the user has changed the project label in the meantime. Finalization clamps duration and net progress to nonnegative values. Display minutes round positive seconds up. A session with less than one second and no progress produces no history entry. The active timer contributes to Insights only after a completed session is saved.

Migration 30→31 leaves both kinds of existing session without a unit. Missing or unrecognized units read as unknown. Session History labels the starting reading with the recorded unit when available. It adds the numeric end reading only when the count changed. With no unit, both readings are plain numbers. Changing the project label never reclassifies past work. Backup and restore preserve these distinctions. See [Working pace and recorded units](#working-pace-and-recorded-units), [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt), [ActiveSessionEntity.kt](app/src/main/java/com/finnvek/knittools/data/local/ActiveSessionEntity.kt), [SessionEntity.kt](app/src/main/java/com/finnvek/knittools/data/local/SessionEntity.kt) and [ActiveSessionMappers.kt](app/src/main/java/com/finnvek/knittools/data/local/ActiveSessionMappers.kt).

Sources: [ActiveSessionTiming.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/ActiveSessionTiming.kt), [ActiveSessionResults.kt](app/src/main/java/com/finnvek/knittools/repository/ActiveSessionResults.kt), [SessionTimeSource.kt](app/src/main/java/com/finnvek/knittools/data/time/SessionTimeSource.kt), [SessionHistoryViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/session/SessionHistoryViewModel.kt), [SessionMetrics.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/SessionMetrics.kt).

#### Time anchors and recovery decisions

`ActiveSessionTiming` separates trusted elapsed time from wall-clock suggestions. An active row contains a stable recovery token, project ID, start/checkpoint wall time, elapsed-realtime values, boot identity, zone, row anchors and pending/recovery facts. Monotonic deltas are trusted only when the boot identity is known and unchanged. Missing boot identity, reboot, malformed anchors or an unreviewed interval of at least 24 hours require review. A display ticker only refreshes the UI and cannot establish background correctness.

A main-app or widget count change checkpoints trusted session time and the actual signed count delta inside the count transaction. This allows net counter progress to fall when a user decrements or undoes. Recovery Add accepts the reviewed duration and continues from new trusted anchors; Edit and Discard finalize through the stable token, with Discard retaining the trusted portion rather than inventing elapsed work. Stop/recovery writes and removal of the active row are atomic and repeated token-based finalization cannot create a duplicate completed session.

The Stop summary is tied to the session snapshot the user saw. If a widget changes the session rows before confirmation, the screen can refresh the summary. A decrement can reduce progress already accumulated during review, down to zero accepted rows. Undoing a decrement from before this session or from another session must not credit new work. Recovery Add requires usable new timing anchors. Session History displays both endpoints for a decreasing count and a single value when they coincide. [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt), [CounterSessionUndo.kt](app/src/main/java/com/finnvek/knittools/data/local/CounterSessionUndo.kt) and [SessionItem.kt](app/src/main/java/com/finnvek/knittools/ui/components/SessionItem.kt)

Native writers cap completed sessions at 100,000; the check and insertion occur inside the same transaction, including completion/replacement/recovery paths. Existing larger histories are not truncated. Long-session analysis can inspect at most 366 local-day segments per session. These are source-level resource bounds, not a measured maximum-history performance guarantee.

## Patterns, project documents and PDF workflows

### Library, patterns, and project documents

**Library.** The hub leads to Saved Patterns, My Yarn, All Photos, and Measurement Cards. Library state is independent of the Projects folder filter. Saved Patterns includes local PDFs, retained Ravelry metadata, and user-added website links. A saved item can be attached through a project picker that includes active and completed projects.

**Measurement Cards.** Each person has a name, optional clothing and shoe sizes, six optional body measurements, custom measurements and notes. Lengths use millimetres internally. Switching between centimetres and inches changes the display without rounding the stored values.

**Saved Pattern identity.** The existing `saved_patterns` row uses `SavedPatternSource` (`Ravelry`, `LocalFile`, `WebLink`, `Other`, `Unknown`) and nullable source fields. Source enum definitions live in `domain/model/SavedPattern.kt`. Persisted fields are `ravelryPatternId`, original/canonical URL, local PDF URI, offline availability, update/sync timestamps, and `PatternAvailability` (`free`, `paid`, `unknown`). Compatibility getters such as `ravelryId` do not justify restoring integer-zero or old URL sentinels in storage.

Duplicate matching checks Ravelry ID, canonical URL, normalized original URL, then title/designer only when explicitly requested. Details own available actions according to actual source/file availability. Missing observed items leave their detail route. Remote thumbnails use the shared HTTPS-only component and disappear on invalid/missing/failed URLs rather than inserting a placeholder or project-owned duplicate image.

A local PDF can have a null designer. Source labels and filenames are presentation metadata. `PatternDisplayNames` cleans filename-like labels and supplies a UI fallback, while shared `WebPatternMetadata` renders only the applicable website metadata. Migration 29→30 preserves references while clearing known localized source labels from legacy local PDF designer fields. [PatternDisplayNames.kt](app/src/main/java/com/finnvek/knittools/domain/model/PatternDisplayNames.kt) and [WebPatternMetadata.kt](app/src/main/java/com/finnvek/knittools/ui/components/WebPatternMetadata.kt)

**Website links.** Titles and optional designers use the shared safe-text boundary (120 string units); title is required.  Add/Edit Web Pattern saves a local title/designer/URL. Valid HTTP links are permitted with an insecure-link warning; browsing revalidates before an external browsable `ACTION_VIEW`. Ravelry pattern links instead enter the in-app Ravelry browser. Compatible old `Other` rows count as web patterns only without a local PDF and with a valid non-Ravelry web URL.

A web pattern is free metadata. It creates no offline PDF or `project_documents` relation and has no backend import/Pro path. Attach/unlink/replacement/delete must preserve project PDF documents. `SavedPatternRepository` owns metadata edits and linked-title propagation; `CounterRepository.attachSavedPatternMetadata` / `unlinkSavedPatternMetadata` own transactional replacement and stale-action checks. Replacing linked metadata asks for confirmation against the observed expected saved-pattern ID.

**Concurrent website edits.** If the initial edit lookup fails, Retry requests the saved pattern again. Opening an existing link retains the title, designer, URL and `updatedAt` it was opened with. If another editor saves first, the next save loads the latest row and presents the two versions field by field. A field edited on just one side is preselected from that side. Equal values select the saved value. When both sides changed a field differently, the user must choose before Save becomes available. Each valid HTTP candidate shows its own warning. Dismissing the comparison returns to the draft. Its choices and version survive recreation. Saving validates the resulting fields against the displayed version. A third intervening edit triggers a fresh comparison. A deleted or incompatible row produces unavailable or noneditable feedback. [Field comparison](app/src/main/java/com/finnvek/knittools/ui/screens/library/WebPatternEditReview.kt), [editor state](app/src/main/java/com/finnvek/knittools/ui/screens/library/WebPatternEditorViewModel.kt), [editor UI](app/src/main/java/com/finnvek/knittools/ui/screens/library/WebPatternEditorScreen.kt)

**Remote cover images.** The thumbnail loader accepts a trimmed HTTPS URL up to 2,048 characters on a Ravelry image shard such as `images4.ravelrycache.com` or `images4-a.ravelrycache.com`. The numbered host may have a single-letter suffix. The authority permits the default port or explicit 443 and excludes user information. The Ktor client checks each outgoing request, including a redirect. An invalid or failed thumbnail disappears from the layout. This rule applies to thumbnail loading. Website links and selected PDF downloads have separate URL rules. [Thumbnail URL](app/src/main/java/com/finnvek/knittools/domain/model/PatternThumbnailUrl.kt), [network client filter](app/src/main/java/com/finnvek/knittools/data/remote/PatternThumbnailNetwork.kt)

**Readable documents.** A project may own multiple `project_documents` relations with label, order, availability, saved-pattern reference, stable document key, primary flag, and independent reader state. `ProjectDocumentRepository` owns creation, rename, reorder, primary selection, removal, and reference-aware cleanup. A nonempty document set has exactly one primary document. Document removal and metadata unlink are different operations.

`projectDocumentId` identifies a relation/order; `documentKey` owns annotation/bookmark identity. The selected/active document drives reading-line updates. The old PDF/reader fields on `counter_projects` are compatibility data, not an alternative authority. A shared file must survive removal of one Library/project reference while another reference remains.

**Open/Share PDF.** The app accepts PDF `ACTION_VIEW` and `ACTION_SEND` streams and copies transient grants immediately into `pattern_pdfs/0`. Save Pattern offers an editable cleaned label, one-tap attachment to an active project, new-project creation subject to the active quota, or Library-only saving. New project plus PDF is one repository transaction, so a failed attach does not leave an empty new project. Successful project saves open the overview; Library saves open detail.

Pending URI and name are restorable through `SavedStateHandle` while the private file passes canonical-location checks. Busy guards prevent duplicate writes and dismissal during a write. A failed save retains the pending file for retry. Explicit discard and replacement use the shared reference check. Startup also handles abandoned staged copies as described under [import and cleanup](#import-and-cleanup-decision-points).

**Shared text.** `PatternShareCoordinator` preserves one pending and one queued payload; duplicates are ignored and a third distinct payload returns Busy rather than overwriting pending work. Parsing permits at most one distinct canonical HTTP(S) URL. The parser limits text to 16,384 UTF-16 units, the subject to 4,096 and a URL to 2,048. Adjacent bracketed links are evaluated separately. Canonicalization removes a trailing host dot and resolves path segments such as a single or double dot, including encoded dots, before checking for a Ravelry pattern. Empty, ambiguous, malformed, and overlong input have typed failures. Recognized Ravelry pattern URLs open the website flow; there is no automatic backend preview request.

Sources: [SavedPatternRepository.kt](app/src/main/java/com/finnvek/knittools/repository/SavedPatternRepository.kt), [SavedPattern.kt](app/src/main/java/com/finnvek/knittools/domain/model/SavedPattern.kt), [ProjectDocumentRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectDocumentRepository.kt), [SavedPatternDetailScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/library/SavedPatternDetailScreen.kt), [WebPatternUrl.kt](app/src/main/java/com/finnvek/knittools/domain/model/WebPatternUrl.kt).

#### Library errors, selection and navigation

| User interaction | Observable behavior |
| --- | --- |
| A saved-pattern deletion fails on the list or detail page | The shared Library ViewModel records a monotonically increasing error ID and a handled ID in saved state. A resumed screen presents the error. The snackbar host acknowledges it when the message enters composition. Returning to the list can therefore show an error queued before departure. Once visible, it stays handled on later visits. |
| My Yarn save/delete or All Photos delete fails | Each operation has its own error ID. Delivery is serialized per error kind so two screens cannot present the same handled ID. The state carries the latest ID of that kind. |
| A manual yarn form is submitted | The open form remembers the current success ID at submission and closes when a later save succeeds. Opening a fresh form after an earlier save leaves it open. With an empty selection, My Yarn and All Photos dismiss their bulk-delete confirmations. |
| A link arrives while the web-pattern editor is open | The editor consumes requests by ID. A queued Ravelry share waits for the open editor to close, preserving the user's draft. Closing the editor handles its own opening request. A later share can then open its destination. |
| Save Pattern finishes | Saving to Library opens the Library tab and the saved-pattern detail as a single-top destination. Saving to a project opens that project's overview. An unsuccessful save keeps control with the import flow. |

[LibraryViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/library/LibraryViewModel.kt), [LibraryErrorSnackbar.kt](app/src/main/java/com/finnvek/knittools/ui/screens/library/LibraryErrorSnackbar.kt), [NavGraph.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/NavGraph.kt) and [IncomingPdfHost.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/IncomingPdfHost.kt)

### PDF reading, annotations, and creation

The PDF icon in the [Counter toolbar](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreenDecisions.kt) opens a readable primary PDF directly. It waits until the document and pattern results both belong to the selected project and restoration has finished. The click handler checks the target again. Switching projects or changing the primary document cannot redirect an old tap. The regular pattern action remains available for adding a document or resolving an unavailable file.

**Reader controls.** The same top-bar component serves project and Library PDFs. Reading mode shows the document title with its accessibility focus target and opens the reading-guide settings from a dedicated toolbar icon. Mark up changes the title to the localized Mark up label and reveals annotation Undo/Redo and Done.

| Control group | Project reader | Library reader |
| --- | --- | --- |
| Reading-guide menu | Horizontal visibility, follow/pause, return to current count, vertical visibility/centering, marker and calibration actions where applicable | Local horizontal and vertical guide controls |
| Overflow | Jump to page, project documents and notes, applicable layer and export actions. Clear Page is a markup action | Jump to page and applicable markup/layer/export actions |
| Bottom controls | Counter minus/plus, previous/next page, a compact page indicator and the Bookmarks button. The adaptive bar stacks count and page controls if the measured labels and buttons do not fit | Previous/next page and page position |
| Contextual guidance | The one-time follow notice can appear immediately above the controls | The Library viewer has its own saved-UI guide state |

The project reader's count buttons use the same step and counter operation as the main Counter. The reader prioritizes usable page space, including a 48 dp top bar and reduced bottom-bar padding in short windows. [PatternViewerBottomBar.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerBottomBar.kt)

The reader keeps a renderer bound to the active PDF URI and closes the owned instance on IO when the effect ends, including cancellation during setup. Rendered bitmaps are keyed by renderer and page. The toolbar, overlay visibility and editable gestures also check that annotation owner, project document ID and page match the display. The project and Library viewers apply the same display-context check.

**Guides and calibration.** Project page, horizontal-line enabled/Y/follow state, vertical-guide enabled/X, and row mapping are persisted per document. Manual page/horizontal movement pauses follow without creating a marker. Only explicit row-marker and two-point calibration actions write mappings. Return-to-row and mapping changes recompute with zero row delta. Library horizontal/vertical guides are `rememberSaveable(patternUri)` state, with no project/saved-pattern schema path.

**Align two rows.** Place the line at a known position and enter its number, then repeat at a different position. The prompts adapt to rows, rounds, repeats or a custom label. The [landscape bar](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/screens/pattern/LandscapeRowCalibrationBar.kt) separates positioning from number entry so the chart stays visible. Saving the mapping leaves the project count unchanged. The feedback distinguishes active, paused and disabled following.

The [reading-line handle](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternReadingLineHandle.kt) supports dragging and accessibility adjustments. The viewport places the label near the visible line and accounts for scrolling. A manual move pauses following. Ordinary scrolling must use the latest line position when the viewport settles. Library guide visibility changes can produce consented usage events. Moving a guide does not create a project mapping in the Library.

The reading line uses the following priority when the app or widget commits a main-counter change. [RowMappingParser.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/RowMappingParser.kt)

1. Use the exact marker for the new count. If several match, a unique match on the current page resolves the tie.
2. Interpolate between markers on one page. Prefer the current page, then a single eligible page elsewhere.
3. If there is no same-page bracket and there is no ambiguous exact match, consider the nearest lower and upper marked counts. Each endpoint must be unique, the upper count must lie on a later page, and its position must advance. Interpolate along `page + normalized Y`. For example, halfway from page index 0 at 0.8 to page index 1 at 0.4 lands at index 1 near 0.1.
4. Otherwise use the current-page fallback. Exact and interpolated results count as calibrated. A fallback does not. Late actions remain bound to the document and mapping that initiated them.

Page numbers shown to users start at one. Before a positive page count arrives the page label is hidden and both page arrows are disabled. The compact indicator has a full spoken page description. In Jump to page, a reading-line page change preserves a number being typed. Saving an unchanged, cleaned-up rename field preserves the original stored label. Marked-export naming removes the PDF extension while retaining a version such as `Shawl v1.2`. [PatternViewerScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerScreen.kt) and [PatternViewerBottomBar.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerBottomBar.kt)

The project reader passes the current `MainCounterCountSlot` to the bottom bar and the reading-line position label. `mainCounterCountText` formats the project’s selected Rows, Rounds, Repeats or custom unit. Calibration fields also use the current unit. Generic actions such as Follow main counter talk about the operation. Stored row-mapping identifiers keep their historical names, and chart rows and columns describe spatial coordinates.

**Bookmarks.** Project bookmarks have a trimmed nonempty name of at most 50 string units, validated page/Y, and the active project's document key. Names may repeat. Order is page, Y, creation, ID. Detach preserves bookmarks, reattachment of the same document restores them, replacement hides the old document's bookmarks, and project deletion cascades. A jump pauses follow and issues a one-shot viewport focus request after page rendering. Bookmarks are free and excluded from annotation export.

**Layers and tools.** Library owns an editable saved-pattern master layer. A project viewer renders that reusable master read-only plus its own editable overlay for the same document key. Detach deactivates project ownership without deleting edits; same-document reattach restores it. Tools include pen, highlighter, eraser, select, line, arrow, rectangle, ellipse, text, callout, and chart. Text/callout open an editor; chart tracking resolves domain drafts/counter identities rather than creating a separate opaque counter system.

Coordinates are normalized page coordinates transformed once by `PatternPageCoordinateTransform`. Pointer movement remains in ViewModel memory; persistence occurs at gesture/command boundaries. A 50-command in-memory undo/redo stack is document/layer-context guarded. `PatternAnnotationCanvasRenderer` renders viewer overlays and rasterized export consistently. Budget/codec checks reject unsafe overlarge legacy pages as a whole while retaining rows; they do not silently display a truncated prefix.

The overlay tracks the active pointer throughout a gesture, including stylus lift while a finger is still down. A moved release point is appended to its stroke. Cancellation clears an unfinished active stroke. Eraser motion outside the displayed page is ignored. Scaling applies one factor to the selection and shifts the whole shape inside the page to preserve proportions near an edge. [PatternAnnotationOverlay.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationOverlay.kt) and [PatternAnnotationEditing.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/PatternAnnotationEditing.kt)

A failed freehand write retains a retryable stroke with its original edit context. Retry operates on the pending stroke in queue order when the context is still current, the editable layer is visible and a write is idle. A newer successful stroke can coexist with an older failed one. Clear Page captures the committed removed rows from the DAO in the deletion transaction, so its inverse does not depend on the UI's last observed page snapshot.

**Editing existing text.** Selecting an editable text-box annotation exposes **Edit text**, which reuses the text editor with its existing content. Save updates that same annotation; Cancel leaves persisted content unchanged. The project overlay is editable, while a reusable Library master remains read-only inside a project. The master can be edited in its owning Library viewer. Blank text cannot be saved; repository validation also enforces the versioned payload and page budgets. Successful changes participate in the existing Undo/Redo history. The editor stays bound to its original target rather than following a later selection; see [the editing contract](#editing-existing-text-annotations) for stale-context and concurrent-write handling. This changes app-owned text-box annotations, not the PDF's original embedded text.

**Export.** Marked PDF export uses MediaStore Downloads or Android sharing. It renders a complete PDF privately before creating a pending download or handing a read-only URI to another app. It preserves the source, reports progress and cleans the temporary file. The output is rasterized, so searchable text, vectors and links from the source PDF are lost. Reading guides and bookmarks are omitted. [Export budgets and failure behavior](#annotated-export-budgets-and-failure-behavior)

**Camera/gallery.** Photo-to-PDF creation uses photo/PDF wording, not a document scanner claim. Camera captures and Photo Picker images are immediately copied into a private session, ordered in a restorable ViewModel draft, bounded/decoded, and converted page by page. Limits: 20 pages, 25 MiB/image, 200 MiB/session, 1,800-pixel long edge, 32 MiB reserve. Animated images are rejected; transparency is flattened onto white. Camera and gallery photo-to-PDF entry points are gated by `PATTERN_CAMERA_SCAN`; document import/reading is separate. Gallery's narrow/large-font provider fallback is described under storage/accessibility.

Sources: [PatternViewerScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerScreen.kt), [PatternAnnotationViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModel.kt), [PatternAnnotationRepository.kt](app/src/main/java/com/finnvek/knittools/repository/PatternAnnotationRepository.kt), [PatternDocumentStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/PatternDocumentStorage.kt), [PdfPageRenderer.kt](app/src/main/java/com/finnvek/knittools/data/storage/PdfPageRenderer.kt).

#### Reviewing images before PDF creation

Open a staged camera or gallery image to check detail before attaching it. Pinch or use the zoom controls, pan to an edge and double-tap to fit the image again. Closing the preview returns to the list. A preview failure can be dismissed. A page flagged as invalid blocks conversion until removed. Reorder pages or remove individual pages there. Removing the last page returns to the import choices.

**Straighten image** offers a grid, 90° left turns, fine adjustment from −15° to +15° in tenths of a degree and Restore original. Apply updates that page's preview and thumbnail. The [adjustment model](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/domain/model/PatternImageAdjustment.kt) normalizes whole turns and computes rotated bounds. The [import ViewModel](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternImageImportViewModel.kt) keeps the adjustment with its staged page through reordering. [ImagePagePdfWriter](app/src/main/java/com/finnvek/knittools/data/storage/ImagePagePdfWriter.kt) renders the selected pages in visible order. Reviewing and rotating leave source bytes intact. The generated PDF, once attached, is a project document. There is no separate editable image layer in the PDF reader.

**Page-change feedback.** The repository compares consecutive committed snapshots for the active document. An automatic page-change event requires the same document ID, following enabled, a changed count and a changed page. Initial loading, switching documents and moving the page alone produce no such event. In the Library reader, actual renderer page count determines when page navigation is available. Back in markup mode returns to reading mode before exiting the reader. [ProjectDocumentRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectDocumentRepository.kt), [reader instrumentation](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternReadingAssistanceComposeTest.kt)

**Annotation compatibility.** A geometry edit overlays the newly encoded fields onto the stored JSON object. Equal-length arrays merge element by element so unknown metadata on individual points survives moving and undoing an annotation. When an edit changes an array’s length, the new array replaces it. Page budgets and supported payload versions still apply. [PatternAnnotationPayloadCodec.kt](app/src/main/java/com/finnvek/knittools/domain/model/PatternAnnotationPayloadCodec.kt)

### Rendering, mapping, and annotation budgets

| Boundary | Current limit / behavior |
| --- | --- |
| Display PDF rendering | Bounded render dimensions, maximum side 4,096 pixels; failed-render bitmaps recycled |
| Row-mapping JSON | 256 KiB, at most 4,096 markers; malformed entries handled independently, duplicate row/page keeps first, deterministic page/row order |
| Annotation payload | Version 1, maximum 256 KiB UTF-8; freehand maximum 2,048 points |
| Chart shape | Rows/columns 1–999, total at most 10,000 cells |
| One layer/page | Normally 256 annotations, with limits of 16,384 work units and 2 MiB of payload. A page containing only migrated freehand paths with no point lists can exceed the count cap within the work and byte limits. |
| Bounded page reads | [PatternAnnotationDao](app/src/main/java/com/finnvek/knittools/data/local/PatternAnnotationDao.kt) probes at most 16,385 rows for count and payload size, then validates the loaded page. Unsafe pages are rejected as a whole without deleting stored rows. |
| Selection | The project can display its overlay and the Library master. Hit testing checks the [page budget](app/src/main/java/com/finnvek/knittools/domain/model/PatternAnnotationPageBudget.kt) on its input. Only the editable layer can be erased. |
| Hit testing | Deterministic highest z-index/ID within bounded geometry |
| Undo/redo | 50 in-memory commands, context/stale guards |

Annotation codec/page budget and repository checks are distinct from export-wide caps. `PatternPageCoordinateTransform` applies normalized-to-rendered geometry once; export and view share `PatternAnnotationCanvasRenderer`. Chart tracker references must be rebased during restore alongside counter IDs.

### Markup and chart interaction details

Markup tools are user commands over a normalized page: freehand pen/highlighter, eraser, selection, line/arrow/rectangle/ellipse, text boxes, symbolic callouts, chart regions and chart trackers. Highlighter axis lock and optional pressure affect drawing; pointer movement remains a draft until commit. Selection supports moving/resizing, duplication, deletion and z-order changes. Dragging an annotation clamps its translation to the page bounds while preserving its existing dimensions. Resizing is a separate command. Undo/redo stores at most 50 commands in memory and is invalidated by a changed owner/layer context; it is not a persistent cross-launch history.

Callouts use check, cross, star, exclamation or note symbols plus title/description. Codec normalization bounds stroke width to 0.5–64, text size to 8–96 sp, finite unit coordinates to page space, and coordinate precision to five decimal places. The payload version is 1, encoded UTF-8 is at most 256 KiB, and freehand point count is at most 2,048.

A chart region records page bounds, name, rows/columns and row/column directions. A tracker adds a main/extra-counter reference, counter-start value, grid-start index, optional end wrapping, color/opacity and C2C origin. Row direction is top-to-bottom or bottom-to-top; column direction is left-to-right, right-to-left or alternating. The same stored counter identity must be preserved/rebased through attachment/restore rather than guessed from a counter name.

| Tracker mode | Highlight behavior |
| --- | --- |
| Active row | Cells in the resolved current row |
| Active column | Cells in the resolved current column |
| Crosshair | Union of current row and column |
| Completed cells | Cells from the beginning through the current index |
| C2C diagonal | Current cell in the configured corner-to-corner diagonal traversal |

A missing referenced counter produces unavailable tracking rather than silently choosing a different counter. Grid limits are 1–999 in each direction and 10,000 cells per chart. The ViewModel's highlight aggregation also applies the 20,000-cell page/document budgets; export applies its own tracker-work ceiling. These mechanisms do not prove physical-stylus pressure accuracy, all gesture combinations, PDF fidelity or maximum device performance.

Sources: [PatternAnnotationTypes.kt](app/src/main/java/com/finnvek/knittools/domain/model/PatternAnnotationTypes.kt), [ChartTrackerResolver.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/ChartTrackerResolver.kt), [PatternAnnotationViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModel.kt), [PatternAnnotationPayloadCodec.kt](app/src/main/java/com/finnvek/knittools/domain/model/PatternAnnotationPayloadCodec.kt).

Ellipse hit testing uses distance to the ellipse boundary, including circle and axis cases, so the tolerance is applied in normalized page coordinates. Project editing uses its visible active overlay. Library editing uses its visible master. The annotation DAO's checked mutation entry points validate the layer before writing or deleting, while the repository owns the project/document context and page budgets. A successful command that returns after its edit context changes must not enter the new context's Undo stack. [PatternAnnotationGeometry.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/PatternAnnotationGeometry.kt), [PatternAnnotationDao.kt](app/src/main/java/com/finnvek/knittools/data/local/PatternAnnotationDao.kt), and [PatternAnnotationViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModel.kt)

#### Editing existing text annotations

**Entry point and draft ownership.** `PatternAnnotationToolbar` exposes `onEditText` only for a selected editable text annotation. `PatternAnnotationViewModel.patternToolbarActions()` in `PatternViewerScreen.kt` wires it to `PatternAnnotationViewModel.editSelectedText()`. The ViewModel captures `PatternAnnotationTextEdit(owner, annotation)`; the shared `PatternTextEditorDialog` is keyed to that edit and initializes its local `rememberSaveable` text from `TextBoxPayload.text`. Existing `onAddTextBox` / `addTextBox` creation remains separate. The dialog uses `ScrollableFormDialog`, localized Edit text/error copy and the shared neutral Cancel button. While saving, editing, Save, Cancel and dismissal are disabled. Cancel before saving performs no write; saving text identical to the opening snapshot simply closes the editor without creating a command.

**Target and permission binding.** `saveTextEdit(edit, text)` accepts only the exact active edit object, then verifies the owner, editable layer, original page and continued presence of the original annotation ID. Changing selection while the editor is open does not retarget it. A page change, including away and back, clears the edit; an owner/layer-context change also clears it and the command history. Observing that the annotation has disappeared clears the edit. Cancelled or invalidated callbacks cannot reopen the old operation. UI checks are not the persistence authority: the transaction rechecks ownership and the document key. Project writes require the matching project-owned active layer; a saved-pattern owner may write only its own master. A project cannot use this path to edit the Library master.

**Transactional update and concurrent changes.** The write path is `PatternAnnotationCommand.EditText` → `PatternAnnotationRepository.updateText` → `PatternAnnotationDao.updateText`. The DAO's Room transaction reloads the layer and the bounded original page, requires the original ID and `TEXT_BOX` kind, and compares the decoded current annotation with the editor's expected snapshot. `updatedAt` is deliberately excluded from that comparison: undo/restore can produce the same content with a newer timestamp. Changes to decoded text, styling, bounds, ordering or other annotation content cause failure instead of a last-writer-wins overwrite. This is a content comparison, not a monotonic revision-token contract. Missing rows fail; this path uses update, never insert/restore/upsert, so a late save cannot recreate a deleted annotation. The transaction also runs the existing whole-page budget validation after the update, so a failed budget check rolls back the write.

**Payload preservation and validation.** `PatternAnnotationPayloadCodec.replaceText` validates the stored version-1 text payload, replaces only the `text` member in its current raw JSON object, then validates the resulting payload again. It preserves unrelated JSON members, including unknown future fields, rather than rebuilding the payload from the decoded model. The row retains its ID, layer, page, geometry, styling, z-order, creation time and payload version; only text and `updatedAt` change. The timestamp advances to at least the previous timestamp plus one. Blank/whitespace-only text, unsupported versions and payloads over 256 KiB UTF-8 are rejected; the early string-length bound is not a substitute for the final encoded-byte check. Valid text is not trimmed, and multiline/Unicode content is preserved. No schema, dependency, source-PDF rewrite or separate annotation Pro gate is introduced.

**Undo, errors and cancellation.** `EditText.apply()` constructs its inverse from the successfully returned annotation and the previous text. Undo and Redo therefore use the same checked text-update path and preserve unknown fields; a competing content change can reject a stale history operation. The existing 50-command, in-memory history remains scoped to the owner/layer context. A normal save failure retains the dialog's draft and displays a localized error; a conflict requires closing and reopening to capture a fresh snapshot. Coroutine cancellation is rethrown by the command pipeline. Cancellation before the Room commit rolls back the transaction; cancellation observed after commit does not imply rollback of durable text. Only a command whose success is delivered in the matching context adds its inverse to the UI history; there is no persistent undo history across process death.

Sources: [PatternAnnotationToolbar.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationToolbar.kt), [PatternAnnotationViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModel.kt), [PatternAnnotationCommand.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationCommand.kt), [PatternAnnotationRepository.kt](app/src/main/java/com/finnvek/knittools/repository/PatternAnnotationRepository.kt), [PatternAnnotationDao.kt](app/src/main/java/com/finnvek/knittools/data/local/PatternAnnotationDao.kt), [PatternAnnotationPayloadCodec.kt](app/src/main/java/com/finnvek/knittools/domain/model/PatternAnnotationPayloadCodec.kt).

### Annotated export budgets and failure behavior

The exporter uses a source-side ceiling of 14,400 pixels, maximum 100 pages, rendered bitmap side 1,800, at most 3.24 million pixels/page and 48.6 million total. Annotation export caps include 2,000 annotations, 16 MiB payload, 250,000 work units, and 20,000 tracker work units. The temporary PDF is capped at 200 MiB, with 32 MiB reserve (232 MiB combined admission requirement).

Marked export renders one bitmap at a time. Android `PdfDocument` retains its page representation until writing. [PatternPdfExporter.kt](app/src/main/java/com/finnvek/knittools/data/storage/PatternPdfExporter.kt) renders privately. [PatternPdfDestination.kt](app/src/main/java/com/finnvek/knittools/data/storage/PatternPdfDestination.kt) accepts a display name and an output choice. It never opens a caller-supplied destination URI.

| Point of failure | Destination handling |
| --- | --- |
| Reading, rendering or validation fails | No public entry is created. The private temporary file is cleaned up. |
| Copying to Downloads fails | Only a newly inserted pending row is used on the selected mounted volume. The exporter checks remaining bytes against free space on the destination descriptor and preserves the 32 MiB reserve. It stays pending until the closed file size matches the completed PDF. On failure the app attempts to delete only its pending row. Publication queues confirmation independently of the reader lifecycle. |
| The user cancels sharing or the receiver fails | The receiving app controls upload. Only the completed copy is shared with temporary read permission. The app prunes share copies older than one day at startup and on later shares to allow delayed reads. |

Export is rasterized page by page, so it is not a lossless editable-vector PDF round trip.

### Import and cleanup decision points

| Input/action | Ownership and success boundary | Failure/cancellation behavior |
| --- | --- | --- |
| SAF PDF chosen for project | Persist read permission where supported, copy into app-owned storage, validate through `PdfPageRenderer`, then attach transactionally | Copy/attachment result determines success; failed unpublished copy is removed when possible |
| PDF Open/Share from another app | Immediately copy transient grant to `pattern_pdfs/0`; Save Pattern chooses project/new project/Library | Pending draft restored only for an existing canonical private file; busy/mutex guards reject duplicate save |
| Ravelry PDF download | Download cache file over HTTPS, then use the same validated private-copy/Save Pattern flow | MIME/filename alone is insufficient; partial cache/private copy cleaned; provider/download errors remain separate |
| Gallery selection | Copy accepted unique source URIs into the current private import session immediately | Duplicate selection is ignored; invalid/animated/oversize input has explicit failure; external URI is not permanent project state |
| Camera result | Target tied to initiating project and permission/result state | Abandoned/cancelled/late result cleans its owned target instead of attaching to another project |
| Image conversion | Decode and write pages sequentially, flatten transparency onto white; generated PDF attaches only after creation | Cancellation/failed attach removes temporary/unpublished output; original durable source is preserved |
| Remove document or Library PDF | Database relation removed first; shared-file gate checks all current references | Other relations retain shared bytes; physical failure can leave an orphan |
| Replace photo | New unique file exists before publishing URI; old file removed after success | Failed URI publication removes the replacement, preserving the previous photo |

The private PDF copy budget is the smaller of 100 MiB and Android allocatable storage minus a 32 MiB reserve. The import requires a positive budget, at least one PDF page and positive dimensions for page one. Content providers are read through a bounded asset-descriptor stream, respecting any declared offset and length. File URIs use a bounded local stream. A mutex serializes PDF copies before opening the provider, so a project import can wait for an active share. Unassigned shared copies use fresh UUID filenames. The suggested display label is kept separately. Failed or cancelled handoff cleans a private copy that never reached its caller. [PatternDocumentStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/PatternDocumentStorage.kt)

Private PDF filenames are cleaned, limited to 180 characters including extension/suffix, and written without replacing an existing file. Document display labels use their own 50-unit limit and `PatternDisplayNames`; filesystem naming and UI labeling are different contracts.

Image-to-PDF success requires an attachment result accepted by the ViewModel, including an already-present document. A typed failure triggers a reference check. A confirmed commit preserves the result when the original response was lost. An unreadable reference check leaves the PDF in place and returns a recoverable attachment error. The trial photo-PDF marker and success event follow the accepted attachment outcome. [PatternImageImportViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternImageImportViewModel.kt)

Restored image selections are revalidated on IO against the canonical project/session directory and the actual size and count budgets. Files outside the session, missing files and over-budget pages are excluded. The staging writer checks currently usable bytes as it copies to preserve its free-space reserve and reports low storage explicitly. Generated PDFs must reopen as readable before they are returned. A private PDF copy that cannot be returned after a cancelled IO handoff is deleted on the cleanup path. The unassigned PDF directory also removes leftover `.tmp` files on its first preparation in the process. Committed files follow the shared reference check. [PatternDocumentStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/PatternDocumentStorage.kt) and [PatternImageStagingFiles.kt](app/src/main/java/com/finnvek/knittools/data/storage/PatternImageStagingFiles.kt)

At startup, backup recovery precedes yarn-photo pruning. For staged shared PDFs, the app reads the onboarding draft and waits for the Activity to report its restored incoming PDF, including a null result. It protects both URIs. In `pattern_pdfs/0`, a regular file at least 24 hours old is a candidate for the ordinary Library/project/legacy reference check. Recent files and protected drafts stay in place. Camera/gallery capture sessions have a separate seven-day stale-age default. [App.kt](app/src/main/java/com/finnvek/knittools/App.kt) and [SavedPatternRepository.kt](app/src/main/java/com/finnvek/knittools/repository/SavedPatternRepository.kt)

The progress-photo viewer can share an image through `ACTION_SEND`, an app FileProvider URI, `ClipData` and temporary read permission. The selected receiving app/provider then owns its copy/access. FileProvider does not expose the source PDF or the whole private files root.

## Yarn, usage and progress photos

### Photos and yarn

**Progress photos.** Project Photos stores each image privately with a counter reading, an optional note and the creation time. Project Gallery and Library All Photos offer viewing and row menus; All Photos uses the shared project filter. The photo viewer is fully opaque. Capture-target creation and abandoned-target deletion belong to `ProgressPhotoRepository` / `CounterViewModel` on injected IO, not composables. New capture requires Pro access. Previously saved photos remain accessible. Notes are capped at 100 characters; image processing is bounded to a 1,920-pixel edge and JPEG quality 80.

[ProgressPhotoGrid](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/screens/counter/ProgressPhotoGrid.kt) is shared by the project gallery and Library All Photos. A browse hint explains that tapping opens the viewer. Adjacent cards reserve space for names and up to two lines of caption, then align the saved reading and localized date. Narrow cards can stack the metadata. The viewer keeps the reading and actions accessible while a long caption scrolls. Library selection and bulk deletion follow the visible project filter.

[ProgressPhoto.recordedCount](app/src/main/java/com/finnvek/knittools/domain/model/ProgressPhoto.kt) treats zero as an absent historical reading. Other values are displayed as a localized count independent of subsequent project edits. The [Continue thumbnail](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/ui/components/ContinuePhotoThumbnail.kt) and [Lost count?](#checking-and-correcting-a-count) help resume work without changing the saved photo.

Availability has three outcomes. A readable image is visible. A missing app-owned file or blank URI allows removal of its stale photo row. When an external file or content URI cannot be opened, the gallery filters it from the result but preserves the row so a later observation can show it again. [ProgressPhotoStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/ProgressPhotoStorage.kt) and [ProgressPhotoRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProgressPhotoRepository.kt)

**My Yarn.** A yarn card stores brand/name/fiber, grams/length per skein, needle/gauge information, color/dye lot, weight category/care bitset, optional private photo, integer stash quantity, status, and optional project link. Status is In Stash, In Use, or Finished; unsupported stored values normalize to In Stash. Quantity defaults to one stash unit and is a nonnegative integer, not a meter/gram balance.

**Inspecting a yarn photo.** On [Yarn Card detail](app/src/main/java/com/finnvek/knittools/ui/screens/yarncard/YarnCardDetailScreen.kt), an empty photo area offers Add. Tapping an existing image opens a fitted preview. Change launches the picker. Back closes the preview. Changing card or photo dismisses the old preview, and a failed image can still be replaced. Reopening starts fitted without the previous pan or zoom. A replacement becomes authoritative only after the repository saves it.

New yarn-card creation requires `UNLIMITED_YARN`; there is no implemented numeric free-card allowance. Edits/existing cards remain supported after entitlement ends. Do not invent a free limit of several cards. Status uses `SegmentedToggle` below the name and a shared trailing status pill on list cards. Linked cards show the localized project line; redundant In Use decoration is hidden where that line already communicates it. Yarn weight uses eight standardized Ravelry labels plus editable imported/Other text. `StandardYarnWeight` no longer stores a `ply` hint, and `YarnWeightField` does not display one: a thickness category does not establish the yarn's strand construction. The persisted category labels remain unchanged.

Yarn detail's care section displays each selected symbol with its localized text in a 144 dp-wide item. `CareSymbolIcon` retains its 28 dp semantic icon, draws an explicit hand entering a wash tub, and places tumble-dry temperature dots inside the circle. Washing labels specify Celsius. The existing care bitset/selection model is unchanged; glyph corrections do not alter stored care values.

The Yarn Weight Category field opens a full-width list of standard values from a read-only field. Other enables text editing, and an existing nonstandard value opens in editable mode. Choosing a standard value switches back to selection mode. [YarnWeightField.kt](app/src/main/java/com/finnvek/knittools/ui/screens/library/YarnWeightField.kt)

Detail routes observe the actual card. Missing rows exit; edits use repository results and observation instead of optimistic local-only state. `YarnCardRepository` owns reciprocal `linkedProjectId` and project yarn-ID CSV writes; `YarnCardLinks` parses/formats that CSV, capped at 1,000 IDs per project. Photo replacement copies first, persists the new URI, then deletes the old private photo. Startup pruning removes unreferenced yarn-photo files.

**Project yarn notes.** A lightweight project-owned yarn description can exist without a Library card. Save to My Yarn creates/reuses a linked card and preserves the note through `savedYarnCardId` in one transaction. If usage already exists, it binds that record rather than creating duplicate usage; saving a note does not create usage automatically.

For yarn usage, the summary builder tracks which usage IDs have already matched. If several notes refer to the same saved card, the card's usage appears on one matching note. Editing the linked card can also update the project's yarn summary through the combined card and selected-ID observations, without a write to the project. [ProjectYarnUsageIdentity.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectYarnUsageIdentity.kt) and [CounterViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt)

`CounterViewModel` retains the pending Add project yarn save with its project ID. A recreated `YarnManagementSheet` can rejoin that deferred result. The ViewModel consumes only the matching completed request, so the restored form can finish one insertion without submitting a second. The pending deferred is scoped to the ViewModel lifetime. [ProjectYarnNoteCreationRestoreTest.kt](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ProjectYarnNoteCreationRestoreTest.kt)

Every existing note exposes Edit and Delete through the shared `RowOverflowMenu` in `YarnManagementSheet`. Edit reuses `ProjectYarnForm`, prefilled with name, description, quantity and notes. It works before and after Save to My Yarn and adds no Pro gate. Cancel closes the draft without writing. While saving, the form disables input and dismissal and clears keyboard focus. A failed save leaves the draft visible with an inline, accessibility-announced error and permits retry; a missing note or conflicting edit requires closing and reopening the editor.

`CounterViewModel.editProjectYarnNote` checks the selected project and calls `ProjectYarnNoteRepository.edit` on injected IO. The repository reads, compares and updates the existing row inside `DatabaseTransactionRunner`; it never inserts a replacement. Blank names are rejected, and the creation normalization is reused: trim name/description/notes and clamp quantity to at least one. The four editable fields are compared against the opening snapshot. A different concurrent edit returns `Conflict`; a missing row or mismatched note/project identity returns `Missing`. If the current fields already equal the normalized draft, retry succeeds without another write, including after cancellation of a response following commit. Pre-commit failure or cancellation rolls back; post-commit cancellation does not undo the saved row.

Only the four editable fields and the note's own `updatedAt` change. The current row supplies its ID, project ownership, creation time and latest `savedYarnCardId`, so a concurrent Save to My Yarn link is preserved and a deleted note cannot be recreated. Editing stays local to the project note: it does not modify the linked Library card, global stash quantity, usage identity or amounts, reciprocal project links, project timestamps/counters, sessions, documents or files, and it never creates or duplicates usage. This editor is separate from ordinary project Notes and Library yarn-card editing.

**Project usage.** A yarn card and the project note referring to it resolve to one logical `project_yarn_usage` record. Planned, allocated, and used amounts are independent nullable canonical `Double` meters: null means unknown, zero means known zero. Remaining is allocated minus used; negative values display overage. Converting grams or fractional skeins requires a user-confirmed positive meter/gram relationship. Usage has no Pro gate and does not deduct global stash quantity, update project timestamps/counters, touch sessions, or change files/documents.

`ProjectYarnUsageRepository` owns coherent observation, source identity, validation, revision checks, and transactional create/update/delete. Source deletion preserves editable usage through nullable source FKs and a creation-time name snapshot. Live source names take priority when available. Unlinking, completion, and reopening retain usage.

Sources: [YarnCardRepository.kt](app/src/main/java/com/finnvek/knittools/repository/YarnCardRepository.kt), [ProjectYarnNoteRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectYarnNoteRepository.kt), [YarnManagementSheet.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/YarnManagementSheet.kt), [ProjectYarnUsageRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectYarnUsageRepository.kt), [YarnCardDetailScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/yarncard/YarnCardDetailScreen.kt), [ProgressPhotoRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProgressPhotoRepository.kt).

When creating usage from a project yarn note, the repository checks the resolved yarn-card ID across the project’s source items. If a second note points to a card that already has usage, the action returns the existing usage row. Both notes can still retain their own descriptive metadata. [ProjectYarnUsageRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectYarnUsageRepository.kt)

#### Usage revisions and failure results

Creating usage requires a current project-owned source and at least one known, finite, nonnegative amount. A note and its saved card are resolved before duplicate detection; a repeated create returns the existing logical record. Update/delete require the current `updatedAt` revision and project ownership. Updates advance the revision monotonically with checked arithmetic; stale actions return a typed result instead of overwriting another editor.

Amounts are never rounded back from their display text. Meter/yard conversion, gram conversion and fractional skein conversion are calculation choices over the same stored meters. A positive input that underflows to zero is invalid. If either skein conversion parameter is supplied, the positive length/weight relationship must be valid. The inventory's integer quantity, the estimator's suggested purchase count and a project's allocated/used meters are three independent values.

#### Photo commit and cancellation boundaries

Progress photos now use Android `ImageDecoder` with software allocation and sampled output, including decoder-applied orientation. A capture note is limited without cutting a UTF-16 surrogate pair. After an insert failure or cancelled response, `ProgressPhotoRepository` checks persisted references in a non-cancellable IO cleanup block before deleting a newly copied file. An indeterminate check conservatively retains the file.

Yarn photo replacement follows the same integrity principle: if persistence may already have committed, reread the card before discarding the new image. Delete only a copy known to be unreferenced; retain uncertain copies for restart pruning. A cancelled caller is not proof that a database transaction failed. These commit/cancellation safeguards protect files without claiming every cancellation response means “nothing changed.”

### Image creation and photo replacement

Photo-to-PDF uses `ImagePagePdfWriter`. It writes each image as RGB scanlines, composites transparency over white, compresses the stream, then releases the page bitmap. Only PDF object offsets and page IDs accumulate for the final page tree and cross-reference table. A conversion that succeeds before project attachment can leave a pending output in saved state. Cancelling that draft checks whether the generated PDF has acquired a reference before deleting it. [ImagePagePdfWriter.kt](app/src/main/java/com/finnvek/knittools/data/storage/ImagePagePdfWriter.kt) and [PatternImageImportViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternImageImportViewModel.kt)

`PatternImageImportViewModel` owns ordered/restorable pending image state; storage deduplicates selected source URIs and immediately copies accepted images. Default is Android Photo Picker; when width <360 dp and font scale ≥1.5, `OpenMultipleDocuments` supplies the explicit accessibility fallback. URI permissions are not saved as durable project image references.

Pattern-image limits are 20 pages, 25 MiB per image, 200 MiB per session, 1,800-pixel decoded long edge, and 32 MiB free-space reserve. Decode is sampled/bounded and pages are rendered sequentially; animated content is rejected and alpha becomes white. Generated PDFs attach only through `CounterRepository`. Stale capture pruning considers only credible positive/nonfuture timestamps older than seven days.

`ProgressPhotoStorage` samples bounded images to a 1,920-pixel edge/JPEG 80. `YarnPhotoStorage` copies raw source bytes into a private `.jpg` path, bounded to 25 MiB and reserve 32 MiB; the filename is not a guarantee of transcoding. Yarn replacement deletes a failed new copy, commits the new URI before old deletion, and serializes swaps/pruning/backup coordination. `App.onCreate` schedules unreferenced yarn-photo pruning for interrupted swaps.

## Calculators and reference library

### Calculators and reference material

**Calculator input.** Enter measurements and counts directly. The old instruction-paste button, parser and `INSTRUCTION_PASTE` entitlement have been removed. Copying a calculation result, receiving a shared website link and importing a PDF are separate operations.

Tools presents local calculators plus Ravelry; Library's Reference section opens the reference pages. Calculator actions do not write Room, preferences, project notes, or network services. Copy writes plain text to the clipboard. Optional project context for Gauge is navigation context, not automatic project mutation.

| Tool | Implemented calculation / behavior | Authority |
| --- | --- | --- |
| Increase/Decrease | Positive current/change counts; paired decreases require two source stitches each. M1 requires at least two starting stitches and at most N−1 flat / N circular increases. Computes easy/balanced instructions and rejects overflow | `IncreaseDecreaseCalculator` |
| Measurements and Gauge | Unit conversion, swatch/manual stitch and row density, count for desired size, size from count, and adjustment from pattern gauge to actual gauge | `MeasurementCalculator`, `GaugeViewModel`, `GaugePresentation` |
| Cast On | Canonical density from per-10-cm/per-4-inch gauge; rounds without a repeat, or chooses the nearest usable repeat from the unrounded exact body count; adds edge stitches afterward and reports alternatives/actual widths | `CastOnCalculator` |
| Yarn Estimator | Positive finite total length, length/skein, grams/skein; raw exact skeins from division, display formatting separate; purchase count `ceil(total/lengthPerSkein)`, total grams from whole purchase count | `YarnEstimator` |
| Needle Sizes | 38 metric rows from 1.5–25 mm; numbered Japanese 0–15 use their exact Clover diameters instead of nearby US/metric equivalents; metric-prefix or normalized exact regional search | `NeedleSizeData` |
| Needle search examples | Metric prefixes are accepted. A decimal comma becomes a point, so `3,50` can match 3.5 mm. US sizes also use the normalized decimal form. UK/Canadian and Japanese identifiers use exact matching. | [NeedleSizeData](app/src/main/java/com/finnvek/knittools/domain/calculator/NeedleSizeData.kt) |
| Size Charts | 46 body-measurement rows and 123 measurements, including 58 ranges; canonical cm and derived inches across Baby, Child/Youth, Women, Men, Head and Hand | `SizeChartData`, `SizeMeasurement` |
| Abbreviations | Resource-backed localized meanings/descriptions and case-insensitive search; current knitting/crochet selector returns the same dataset | Abbreviation data/screen |
| Chart Symbols | 24 resource-backed, code-drawn right-side reference symbols; four-/six-stitch cables have wider canvases; pattern-specific keys still take precedence | `ChartSymbolData`, `ChartSymbolScreen` |

Measurements keep raw edit text and canonical `Double` millimeters/counts-per-millimeter in `GaugeViewModel` and `SavedStateHandle`. Unit switches preserve canonical values; stitch and row density keep separate manual/swatch provenance. Density is count/length, size is count/density, and adjusted count is actual density times original pattern size. Display rounding never feeds arithmetic. Whole-count conversion rejects nonfinite/negative/overflow values; some results legitimately round to zero.

Measurements Copy is bound to the current valid result state. `GaugeViewModel` rejects a stale or blank copy action, then the screen writes plain text and reports Copy after clipboard success. Measurements tracks the first valid result per task in the ViewModel. Increase/Decrease, Cast On and Yarn Estimator track it once per composition visit. [GaugeViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/gauge/GaugeViewModel.kt) and [UsageAnalytics.kt](app/src/main/java/com/finnvek/knittools/ui/UsageAnalytics.kt)

Sources: [MeasurementCalculator.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/MeasurementCalculator.kt), [GaugeViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/gauge/GaugeViewModel.kt), [IncreaseDecreaseCalculator.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/IncreaseDecreaseCalculator.kt), [CastOnCalculator.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/CastOnCalculator.kt), [YarnEstimator.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/YarnEstimator.kt).

#### Interpretation of calculation results

The Yarn Estimator keeps the exact converted length when a saved card fills the per-skein field. The displayed field may round to a whole yard or metre. Editing that field switches the calculation to the entered value. This affects the ceiling at a whole-skein boundary. In the gauge input selector, stitch and row density can independently come from direct input or a measured swatch. Each axis shows the fields for its own source. [YarnEstimatorScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/yarn/YarnEstimatorScreen.kt) and [GaugeScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/gauge/GaugeScreen.kt)

A cast-on desired width describes the body. With a repeat, distance is measured from the exact `Double` body count, avoiding whole-stitch prerounding that could select the wrong multiple. For example, 12.4 body stitches with repeat 8 selects 16 rather than prerounding to 12 and treating it as a tie at 8. Edge stitches are added after that selection, and reported actual width includes those edges. A nearest-repeat tie selects the valid lower alternative; a zero lower body repeat is not offered. There is no negative or overflowing total. Gauge input in inches uses an actual four-inch length, not an assumed ten-centimeter equivalent.

Yarn Estimator calculates a whole-skein purchase from a known total length. Exact fractional skeins and total weight for the rounded-up purchase are separate results. The weight badge keeps lowercase `g`. **Choose from My Yarn** opens `YarnCardPickerSheet` in the estimator. Choosing a card fills the skein length and weight fields, leaving the total unchanged. A valid length is converted to yards when imperial and rounded half-up to whole units for the prefilled field. Weight stays in grams and preserves its decimal precision. If only one measure parses, the other field is empty. If neither parses, the estimator shows a message and keeps the previous fields. The sheet can offer Add Yarn through its navigation callback. [YarnEstimatorScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/yarn/YarnEstimatorScreen.kt), [YarnCardPickerSheet.kt](app/src/main/java/com/finnvek/knittools/ui/components/YarnCardPickerSheet.kt)

Increase/Decrease validates arithmetic in wider integer types before converting the result. Paired decreases consume two source stitches per decrease. An M1 consumes an existing bar between stitches once, so insufficient bars return `NotEnoughBarsForIncrease` and no valid pattern, replacing the former excessive-increase warning. Flat Easy instructions reserve a final `K1` so their final M1 remains inside the edge; balanced flat instructions also retain a trailing knit group. The generated `K`, `M1` and `K2tog` notation remains knitting notation even though the application supports crochet projects.

**Reference-data detail.** `NeedleSizeData` contains Japanese sizes 0–15 at 2.1, 2.4, 2.7, 3.0, 3.3, 3.6, 3.9, 4.2, 4.5, 4.8, 5.1, 5.4, 5.7, 6.0, 6.3 and 6.6 mm. An unavailable regional association is `—`; 2.0 or 4.0 mm is not silently assigned the nearest Japanese size. The existing US and UK/Canadian conventions and search behavior remain.

`SizeChartData` now has Baby 5, Child/Youth 8, Women 9, Men 8, Head 7 and Hand 9 rows. Baby uses 3/6/12/18/24-month labels and chest/waist/hips, with no preemie body row or head/length columns. Child/Youth retains chest/waist/hips/arm-to-underarm length, omitting height. Women spans XS–5XL and Men S–5XL with source ranges; labels no longer assert local clothing-number equivalents. Head includes Preemie, Baby, Toddler, Child, Tween, Women and Men ranges. Hand distinguishes three child age bands and Women/Men S/M/L via `SizeLabel.Resource.groupResId`. These are body measurements, not finished garment dimensions.

`SizeMeasurement` keeps lower and upper cm/inch endpoints; formatting preserves both endpoints with an en dash, uses localized decimals, and derives inches from cm/2.54 rather than copying independently rounded source inches. Integral values display without decimals; other values use one. Source attribution in the data files and saved audit is not a new external standards verification by this documentation update.

`ChartSymbolData` omits the unsupported knitwise-slip entry; abbreviation teaching about slipping remains a separate reference. The renderer distinguishes twisted loops, centered/directional decreases, branched M1/lifted increases and KFB, and a detached purl dot for P2tog. Cable canvases are 64 or 96 dp wide by 32 dp high, with four/six cell ticks and an uninterrupted foreground band indicating the held-front group. Single-cell symbols remain 32×32 dp. The adopted right-side convention is described in the localized disclaimer; the app does not assert one universal pattern key.

## Insights and activity

### Insights

Insights combines saved sessions, projects and completion events in `InsightsUiState`. Repository flows expose loading explicitly so seeded empty lists cannot replace the skeleton before Room emits. Aggregation runs upstream on injected IO. Time, progress, eligible row totals and pace, period comparisons and completion counts/history are basic features. `INSIGHTS_CHARTS` controls the activity chart, project fabric and completion timeline. `STREAK` controls streaks.

The title menu offers All Time (default), This Week and This Month. The project pill offers all projects or a single active or completed project independently of the Projects folder. `SavedStateHandle` retains the project and range. If the selected project disappears, the filter returns to all projects. The same selection determines whose sessions can affect working pace. A project with no contributing time cannot suppress another project's pace. With no time in range, the hero, statistics and trend are omitted. Completions can still appear independently.

In the all-project view, each project’s signed progress uses its own recorded unit if every contributing session for that project agrees. This works for rounds, repeats and identical custom labels too. Missing or differing units give a signed number alone (`counter_step_delta`). A project can therefore show its unit even when the combined row statistics are hidden. Selecting one project replaces the mix with a last-worked note when there is time in range. The Session History link remains available even in an empty range. The last-worked date uses the latest session’s saved zone when available, falling back to the device zone.

#### Working pace and recorded units

**Free and Pro both show minutes per row.** A trial or purchase makes no difference to the data requirements. One eligible session is sufficient. Even one included second produces a positive display minute. Chart and streak thresholds do not apply.

1. Select the saved sessions for the project filter. All Time has no lower cutoff. This Week begins on the first weekday of the app locale (system locale by default) and This Month on day one, relative to today on the device. Each cutoff is midnight in the session’s recorded zone, with the device zone as fallback. A session ending at the cutoff contributes nothing. For a session crossing it, `SessionMetrics` subtracts the rounded proportional shares of time and net progress before the cutoff. If a clock change at midnight repeats part of the previous date, that interval is excluded as well.
2. Count only contributions with positive time. Positive `durationSeconds` takes precedence, followed by positive stored minutes converted to seconds. With neither, nonzero progress gets one second and zero progress gets none. A recorded zone makes even a zero `rowsWorked` authoritative. With no zone and zero recorded progress, legacy data uses the positive part of end minus start, capped at `Int.MAX_VALUE`.
3. `InsightsSessionAccumulator` checks **every** contributing session, including those with zero progress. `allSessionsMeasureRows` requires a nonempty selection with `ROWS` throughout. `InsightsViewModel` passes this to `rowMetricsAvailable`. One session recorded in Rounds, Repeats, a custom unit (even one named “Rows”) or an unknown unit suppresses both the aggregate row count and pace. Filtering out the incompatible contribution can restore them.
4. `InsightsScreen` includes the statistics section only when the range has positive display minutes. `InsightsStatsRow` shows the row total only for positive net rows with that flag set. Pace also requires a value from `MinutesPerRowFormatter`. Rows-only data can set the flag while net progress is zero or negative. In that case the formatter returns `Unavailable` and neither column appears. Time and other applicable statistics remain visible.

The calculation divides **total included seconds by 60 and then by total net rows**. Each session contributes its time and progress before rounding. It rounds to the nearest whole minute, with half minutes rounding up. Below 30 seconds per row the rounded value would be zero, so the display uses `<1`. Exactly 30 seconds gives 1 minute and exactly 90 seconds gives 2. The visible measure is minutes per row.

| Saved work in the selection | Result in Insights |
| --- | --- |
| 20 minutes for 10 rows and another 10 minutes for 0 rows, both recorded as Rows | 10 rows and 3 minutes per row. The second session adds time. |
| The same work plus a timed Rounds session on another project | The combined row total and pace disappear. Selecting just the Rows project restores both. |
| An older session with no unit plus a new Rows session on the same project | Changing the project label cannot supply the missing unit. A range containing only the new session can show pace. |

The blanket suppression introduced in `84134f62` on October 30 applied before session units were recorded. `393e3801` restored conditional row statistics on December 7. The reference revision includes this change. See [SessionMetrics.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/SessionMetrics.kt), [InsightsSessionAccumulator.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsSessionAccumulator.kt), [InsightsViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsViewModel.kt), [MinutesPerRowFormatter.kt](app/src/main/java/com/finnvek/knittools/domain/calculator/MinutesPerRowFormatter.kt), [InsightsScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsScreen.kt) and [InsightsSections.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsSections.kt).

#### Activity charts and completions

Active dates for the range stats are restricted to the selected range through **device today**; the streak uses every loaded active date through device today, because Insights loads the full session history for every range, even if an already completed instant falls on tomorrow in its stored session zone. The All Time presentation first date is clamped to today, preventing a reversed start/end range. Stored zones, session timestamps, exact seconds, duration totals and project filters are preserved. The aggregate has no upper cutoff at device midnight. A saved session dated tomorrow in its own zone can therefore affect time, row eligibility and pace without adding an active day or a future chart bucket.

| Range | Chart buckets |
| --- | --- |
| This Week | Locale-first-weekday through today, daily |
| This Month | First day of current month through today, daily |
| All Time, no first session | Current-month daily axis |
| All Time, under one month of history (also across a month boundary) | Daily from first session through today |
| All Time, at least one but less than six calendar months since the first session date | Locale-aligned weeks from the first session’s week through this week |
| All Time, six calendar months or more | Monthly buckets, up to the latest 12 months. The display window does not truncate All Time totals. |

The time chart retains empty intervals. It needs positive total minutes and at least two displayed buckets with positive minutes. Eligible users see the chart and Free users see a Pro prompt when that threshold is met. This threshold has no effect on working pace. The week/month trend compares the equivalent elapsed part of the previous period, capped at its end, if the baseline reaches 30 minutes. Percent change is rounded to an integer.

With time in the selected range and `STREAK` access, the statistics show a current run of at least two consecutive active dates ending today or yesterday. Otherwise a best run of at least two days can appear. Streaks use the selected projects’ full history through today, including days before the chosen range.

The chart supports selection, tap/horizontal drag, previous/next accessibility actions, and a selected baseline marker. This Week labels every day through today. Other axes sample labels with a limit of five for days, four for weeks and six for months. A daily axis ending today explicitly labels Today and leaves extra room around it beyond seven buckets. The All Time project fabric has its own window of up to 26 locale-aligned weeks, including this week. It uses code-drawn texture and separate project strips for work on the same date. It starts no earlier than the first session’s week and needs chart access and at least one active date in that window. The time chart’s two-bucket threshold does not apply.

Each completion counts, including another completion after reopening. The selected project and period filter both the count and history. The section appears when events exist, previews up to three and offers Show More for a longer history. The completion timeline requires `INSIGHTS_CHARTS` and at least two nonempty completion buckets. It sizes buckets to the available width and scrolls horizontally when necessary. Completions are accepted through the full current week or month end (All Time through `LocalDate.MAX`). Their axis can extend to an accepted future event. The session chart normally ends today. [InsightsCompletionSection.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsCompletionSection.kt)

Sources: [InsightsViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsViewModel.kt), [InsightsSessionAccumulator.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsSessionAccumulator.kt), [InsightsChartModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsChartModel.kt), [InsightsProjectFabricModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsProjectFabricModel.kt).

### Insights resource and consistency evidence

Current `SessionDao` reads at most **256 rows per keyset query**. `CounterRepository` holds one Room transaction across session existence/project-activity facts, earliest local date and all history batches, aggregates each batch before releasing it, and publishes only a completed snapshot. Cancellation is checked per batch/session. Invalidation triggers replacement calculation; it does not create the consistent snapshot itself.

`SessionDao` uses separate all-project and single-project queries for project activity, earliest session start and first-date batches. Activity summarizes each project by its latest session start. The first-date cursor orders by session ID and applies its timestamp bound before Kotlin resolves the stored zone. Both query variants feed the same Insights display rules. [SessionDao.kt](app/src/main/java/com/finnvek/knittools/data/local/SessionDao.kt)

Insights requests the full session history for the selected project scope in every range (`start = null`). This lets a streak cross the start of the displayed week or month. In Kotlin the accumulator splits sessions using their saved zones, counts streak dates through today and restricts the previous-period comparison to its own window. The first All Time date uses candidates within 36 hours of the earliest UTC start. Sparse 4,096-day bit blocks hold activity dates. A stored-zone date after today can contribute duration while remaining outside the active-day display. [InsightsSessionAccumulator.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsSessionAccumulator.kt) and [InsightsViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsViewModel.kt)

[config/insights-session-budget.md](config/insights-session-budget.md) explains ceilings and performance limits. Analysis may split up to 366 day segments/session; full 100,000-row history can require substantial aggregate work/storage. The session transaction can delay writers. Independently observed projects/completion events/gates do not make the entire combined UI one database-wide snapshot. Neither batching nor pure tests establish maximum device latency/memory.

## Widgets, preferences and Android services

### Widgets, preferences, help, reviews, and updates

The Glance counter uses four responsive size declarations: 120×48, 120×80, 160×160 and 300×160 dp. Small layout becomes stacked at sufficient height; its card now uses zero vertical padding in every small-layout branch, avoiding the previous extra inset in the 120×48 normal-font layout. Medium/large show more project/target content. English widget name/description say Project Counter rather than Row Counter. All instances follow shared application-owned active-project state rather than independently configured project databases. The resolver accepts a still-active stored project, then falls back to the latest active project, or empty/default data.

Widget actions go through the nonexported action receiver, resolve `WIDGET` access through the bounded Pro readiness check, invoke the canonical repository count change, reread current state and refresh instances. Missing/completed projects are not countable. UI refresh failure is best effort after persistence, and a Pro-required widget opens a contextual prompt. Cold-start readiness waits are bounded. A previously confirmed purchase can supply access from the local ownership cache until a successful Play query updates it.

The regular widget body opens the in-app counter via a nonexported launcher activity. Widget buttons keep the count-write path separate. After a committed count change, an IO failure in `replaceIfCurrent` is caught and the action still requests a refresh. Glance can then read the committed count from the repository.

Widget rendering distinguishes `ProActionAccess.Unknown` from `Locked` and collects `featureAccessFlow` inside Glance content, so later access results can replace the initial loading/error state. Unknown offers a bounded purchase-restore/refresh retry; Locked directs the user to the existing Pro path. Ready Allowed/Trial state resolves the **shared widget store before stale per-instance data**, then the latest active project. `syncAll` persists shared state and updates each placed instance; one removed/failing instance must not prevent the others from refreshing. Launcher-ID discovery runs on IO because the Glance call performs synchronous framework work. If the launcher reports zero instances, the update returns before constructing a Glance widget.

`CounterWidgetPinHost.requestPin` tracks the request, and `hasInstalledWidgets` checks actual launcher IDs for trial progress. `CounterWidgetReceiver.onEnabled` reports the first enabled instance. `CounterWidgetActions` reports a count event after a changed repository result and active-project refresh. Widget telemetry waits up to one second for initial persisted analytics consent. The optimized driver's widget case is outside CI's configured two-method subset. [CounterWidgetPinHost.kt](app/src/main/java/com/finnvek/knittools/data/widget/CounterWidgetPinHost.kt), [CounterWidgetActions.kt](app/src/main/java/com/finnvek/knittools/widget/CounterWidgetActions.kt), and [OptimizedSmokeTest.kt](baselineprofile/src/benchmarkRelease/java/com/finnvek/knittools/baselineprofile/OptimizedSmokeTest.kt)

General Settings contains Language, Theme, Haptic Feedback, Keep Screen Awake and Imperial Units. The KnitTools Pro row opens the Pro page in all states. Settings also offers Restore Purchases unless the status is Purchased. Data contains Backup & Restore. Info starts with the bundled How to Use KnitTools guide and external Help and Guide. Privacy shows independent usage and crash-report switches, a policy link and a summary, followed by the app version. Help is an external website action with browser failure handling. There is no general Ravelry account-management or cloud-sync settings page.

A Google Play rating request becomes eligible after 20 successful increments, decrements, resets or Undo actions through `CounterViewModel`. The project PDF reader uses that same path. Widget changes and the separate Lost count? correction flow do not increment the review counter. The threshold counts actions, so a single change of five rows counts once. While the activity is resumed, it can make the request directly on the Counter screen. Returning to Projects is not a prerequisite. The manager stores the count and request flag in `review_state`, claims an eligible request atomically and releases the claim if the flow could not be launched. Once it calls Play to launch the flow, the flag stays set even if Play shows nothing. [Counter actions](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt), [activity trigger](app/src/main/java/com/finnvek/knittools/MainActivity.kt), [review manager](app/src/main/java/com/finnvek/knittools/pro/InAppReviewManager.kt)

Google Play supplies the rating card and controls its appearance. KnitTools controls when to request it and which app screen the user sees behind it. [Google Play design guidelines](https://developer.android.com/guide/playcore/in-app-review#design-guidelines)

`InAppUpdateManager` uses flexible updates. Activity creation checks availability; resume checks an already downloaded update. Download completion produces an indefinite Restart snackbar, and Restart calls completion. Duplicate flows/listener notifications are guarded and Activity destruction cleans the listener. The dated Pixel check below exercised the review service only.

Sources: [CounterWidget.kt](app/src/main/java/com/finnvek/knittools/widget/CounterWidget.kt), [CounterWidgetDataResolver.kt](app/src/main/java/com/finnvek/knittools/widget/CounterWidgetDataResolver.kt), [CounterWidgetActions.kt](app/src/main/java/com/finnvek/knittools/widget/CounterWidgetActions.kt), [CounterWidgetState.kt](app/src/main/java/com/finnvek/knittools/widget/CounterWidgetState.kt), [SettingsScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/settings/SettingsScreen.kt), [InAppReviewManager.kt](app/src/main/java/com/finnvek/knittools/pro/InAppReviewManager.kt), [InAppUpdateManager.kt](app/src/main/java/com/finnvek/knittools/pro/InAppUpdateManager.kt).

## Current Ravelry integration

### Reachable Android behavior

Tools → Ravelry, Import from Ravelry, a shared Ravelry pattern link, a Ravelry URL entered in the web-pattern editor and Open on a saved Ravelry pattern all lead to the global `ravelry_browser` destination. Its optional `url` and `requestId` arguments identify the requested page and restoration context. Users sign in on the website and can select a PDF for download.

The user signs in to the website. Android has no Ravelry password form, native OAuth state machine, access/refresh-token store, callable search client or connected-account screen. Website cookies and DOM storage can keep the site session across browser openings. The app does not implement a native Disconnect action or a separate password manager. A website search or account page is Ravelry UI rendered by WebView.

A valid optional start URL must pass `ravelryPageUrlOrNull`: HTTPS and the exact host `ravelry.com` or `www.ravelry.com`. Invalid/missing input opens the default Ravelry pattern search page. This validator is distinct from the broader rules used for page navigation and checkout detection.

Existing Saved Pattern rows whose source is Ravelry remain readable, editable through their applicable local actions, attachable as metadata and openable on the website. Their availability, designer, URL and optional HTTPS thumbnail remain metadata. Their existence does not mean the removed API client can import or refresh them. A newly downloaded PDF enters the ordinary local Save Pattern workflow.

Sources: [RavelryBrowserScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/ravelry/RavelryBrowserScreen.kt), [RavelryLinks.kt](app/src/main/java/com/finnvek/knittools/ui/screens/ravelry/RavelryLinks.kt), [NavGraph.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/NavGraph.kt).

### Navigation, settings, and accepted boundary

The WebView enables JavaScript and DOM storage. File and content access are disabled. Cookie acceptance is enabled; debugging follows `BuildConfig.DEBUG`. The inspected implementation adds no JavaScript-to-native bridge or certificate-error bypass. Disposal flushes cookies and destroys the WebView; it does not clear the website account session.

`RavelryBrowserState` is screen-owned and uses a request-keyed `rememberSaveable` Saver. It captures bounded WebView history before release/state saving rather than retaining a live WebView through recreation. The **whole serialized Bundle is capped at 32 KiB**, with an 8 KiB history/metadata budget. AndroidX bounded save is used when available; the compatibility path measures the resulting Parcel too. Both visited and original history URLs must be eligible Ravelry HTTPS pages without credentials/checkout; oversized, unsafe or unusable snapshots fall back to the last eligible page (URL length at most 2,048), or pattern search. A new request ID cannot reuse another request's state. This is bounded browser-state restoration, not a guarantee that website form state survives every renderer/provider version.

Back skips ineligible history entries. Every navigation/download/progress callback checks that its WebView is still the current instance. `onRenderProcessGone` disposes the failed renderer using previously captured metadata and shows a local error/Retry surface; Retry creates a fresh view and safe fallback instead of querying the dead renderer. Source: [RavelryBrowserState.kt](app/src/main/java/com/finnvek/knittools/ui/screens/ravelry/RavelryBrowserState.kt).

Navigation is classified by `ravelryNavigation`:

| Request | Behavior |
| --- | --- |
| Non-HTTPS scheme, including HTTP, intent, file and content | Block |
| Recognized checkout or payment destination during in-app navigation | The classifier matches Ravelry checkout hosts and purchase path segments, plus PayPal, Stripe and Braintree hosts. The app shows the purchase message and opens the last eligible Ravelry page externally so checkout can start in that browser session. |
| Ordinary user main-frame navigation to a non-Ravelry HTTPS host | Open externally |
| Ravelry HTTPS navigation | Allow in WebView |
| HTTPS server redirect or subframe on another host | May remain in WebView |

Direct requests to recognized payment destinations get an empty local 403 when intercepted, including requests inside frames. Only a main-frame purchase opens the external browser. If a checkout document reaches the current WebView after a redirect, `onPageStarted` stops loading, substitutes a local page with the localized notice and hands the last eligible Ravelry page to the external browser. The handoff starts from that page in the browser’s own session. On WebViews with document-start script support, a guard also stops recognized payment HTML inside frames before its scripts run. Older WebViews lack that additional frame protection. With a 307 or 308 redirect, the original request can reach the destination before the app observes the resulting document. [RavelryBrowserScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/ravelry/RavelryBrowserScreen.kt) and [RavelryLinks.kt](app/src/main/java/com/finnvek/knittools/ui/screens/ravelry/RavelryLinks.kt)

Consequently, this is not a universal “Ravelry hosts only” network firewall. Redirects, frames and downloaded documents can involve external HTTPS hosts. The initial URL validator is narrower than navigation's Ravelry subdomain/payment handling; do not use one as proof of the other's restrictions. For a purchase-classified initial URL on an allowed start host, the browser offers that address to the external browser and loads pattern search inside the app. During an existing browsing session, the external purchase handoff uses the last eligible page.

System Back first navigates WebView history when possible; the app top-bar back action exits the browser route. Bottom navigation is hidden on this route. External browser failures are handled by the app rather than making a native purchase flow.

The project records a November 25 physical-device check with a real Ravelry account for the checkout handoff. The recorded check covers the purchase handoff on the site as it behaved that day. Site changes, purchased-file availability and other account states require separate evidence. [Security decisions](config/security-decisions.md)

### PDF downloads into Save Pattern

The WebView download callback accepts a PDF candidate by MIME type or suggested filename. `WebPdfDownloader` downloads to `cache/web_pdf_downloads`; `IncomingPdfViewModel` then copies through `PatternDocumentStorage.copyPdfToInternal`, which validates a readable PDF and the private-storage budget. The download cache copy is cleaned after handoff. A filename or MIME match alone does not establish that the body is a valid PDF.

The downloader uses HTTPS at every hop, resolves relative redirects and permits at most five redirects. It asks the WebView cookie store for cookies for each exact requested URL rather than forwarding a previous host's Cookie header. It supplies the browser user agent, uses 30-second connect/read timeouts, streams in 64 KiB chunks and caps bytes at 100 MiB. Declared length does not replace the streamed-byte check. Cancellation is checked while copying; connection and output cleanup run through their owning finally/cancellation paths.

The Save Pattern sheet can attach to an existing project, create a project with normal free/Pro admission, or save to Library only. Discard deletes the private pending copy when it remains unused. The file does not need to appear in the public Downloads directory. The user must already be allowed to download the document through the website session; no paywall/access-control bypass is implemented.

Source: [WebPdfDownloader.kt](app/src/main/java/com/finnvek/knittools/data/remote/WebPdfDownloader.kt). Tests use controlled request/stream behavior; they do not prove all CDN cookies, redirect chains or Ravelry account states.

### Ravelry backend history

Android moved to Ravelry's website on October 9, 2026, removing the native API client, OAuth callback and Firebase Auth/Functions dependencies. The Firebase Crashlytics dependency and release mapping configuration remain, with runtime reporting requiring a separate grant. The inspected revision contains no tracked Functions source, tests or deployment files. The existing project record dates cloud removal of all nine legacy functions to November 21, 2026, following a monitoring check. [Former backend implementation](config/ravelry-backend-progress.md)

### Reachability and security matrix

| Surface | Current Android behavior |
| --- | --- |
| Search and sign in | Ravelry website in WebView, with website-owned authentication |
| Download PDF | Selected website download → validated private PDF → Save Pattern |
| Saved Ravelry data | Existing Room source, availability, URL and thumbnail fields remain readable |

A WebView session is not encrypted app-managed OAuth token storage. No native password form, JavaScript credential bridge, certificate-bypass callback, universal cookie-clear action or backend Disconnect action is implemented. The downloader reads cookies only for the URL it is about to request. Website logout and external-browser cookies are separate sessions.


## Pro, trial, and billing

### Entitlement model and feature gates

[ProState](app/src/main/java/com/finnvek/knittools/pro/ProState.kt) exposes one set of 13 feature gates. [ProManager](app/src/main/java/com/finnvek/knittools/pro/ProManager.kt) resolves the following states in order. The first matching state wins.

| Status | Source and lifetime | Result |
| --- | --- | --- |
| `PRO_PURCHASED` | Play ownership, including the existing local ownership cache while Play refreshes | Pro access. Takes precedence over the trial. |
| `TRIAL_ACTIVE` | The user started the personal 14-day trial and its clock is valid | Pro access for the remaining trial period |
| `TRIAL_NOT_STARTED` | No previous trial start | Free policy and an eligible trial offer |
| `TRIAL_EXPIRED` | A previous trial is no longer active | Free policy with continued access to eligible existing content |

`hasPermanentAccess` reflects Play ownership. `isPro` also includes an active trial. In ordinary debug builds `hasFeature` separately unlocks the gates without changing the state, purchase record or trial clock. The isolated active-policy tests disable that debug override.

| `ProFeature` | Admission / access behavior |
| --- | --- |
| `UNLIMITED_PROJECTS` | New/reactivated active projects beyond the free single-active-project policy; completed projects do not consume the quota |
| `NOTES` | New notes use; monotonic `notesCreated` preserves existing note access |
| `SECONDARY_COUNTER` | New legacy secondary-counter use; `secondaryCounterUsed` preserves existing use |
| `WIDGET` | Widget actions/presentation check cold-start-safe entitlement |
| `ROW_REMINDERS` | Creation of row reminders |
| `PROGRESS_PHOTOS` | New progress-photo capture flow |
| `MULTIPLE_COUNTERS` | Creation of additional counters |
| `SHAPING_COUNTER` | Shaping-counter creation in addition to extra-counter admission |
| `REPEAT_SECTION` | Repeat-section creation in addition to extra-counter admission |
| `PATTERN_CAMERA_SCAN` | Camera and gallery photo-to-PDF creation; name is internal, user copy says photo/PDF |
| `INSIGHTS_CHARTS` | Activity chart, All Time project fabric and completion timeline. Basic totals, eligible minutes per row and completion history remain free. |
| `STREAK` | Current/best streak access |
| `UNLIMITED_MEASUREMENT_CARDS` | The first card is free. Pro or an active trial allows additional cards. Existing cards remain readable, editable and deletable. |
| `UNLIMITED_YARN` | New Library yarn-card creation; no numeric free-card allowance |

Ordinary main counting, saved session time, [eligible row totals and pace](#working-pace-and-recorded-units), basic completion data, folders, web-pattern metadata, project usage, PDF import/reading, bookmarks, and local backup are not globally hidden behind Pro. Annotation code inspected here has no separate annotation Pro gate.

Onboarding Phase 7 centralizes action presentation in `proActionAccess` and `ProMarker`. Marker readiness uses `ProManager.initialStateReady`, independently of existing `initialControlsReady`. Project creation/reactivation and Save PDF use the unfiltered active count; notes and the compact counter retain their monotonic-use exceptions. Resolver values are computed in each owning composable and reused for action semantics. `ProMarkerDimens` and light/dark `proMarkerContainer`, `proMarkerContent`, and `proMarkerStitch` tokens define the shared woven label.

| Action access | Marker |
| --- | --- |
| Unknown | None until initial state is ready |
| Allowed | None for free, previously unlocked, purchased or debug-open access |
| Locked | Filled PRO label |
| Trial | Transparent TRIAL label with stitched outline |

Markers sit on Add actions, including Projects, overview, notes, photos, yarn, counters and reminders. Existing Save PDF loading/quota behavior remains intact. The compact repeat counter and widget action remain discoverable behind their existing pending Pro flow. Phase 9 supplies benefit-first `WidgetPin` prompt copy and explicit trial/purchase terms. `CounterWidgetPinHost` owns launcher support and the framework pin request; unsupported launchers receive manual instructions. Opening the compact repeat counter after trial does not increment it. Phase 11 entitlement rebalancing is excluded.

Existing data is retained when trial/purchase access ends. Notes/secondary access specifically uses persisted monotonic flags; existing counters, yarn cards and stored content remain distinct from creating new gated content. Reactivation/new-project limits are still repository-enforced. A UI Pro badge or an already-open sheet is not enforcement.

`ProManager` distinguishes `initialStateReady` from `initialControlsReady`. The former waits for available entitlement facts and a ready ownership result, while the latter can also accept a failed query so the UI can offer recovery. `featureAccessAfterInitialLoad` uses a single two-second timeout for the initial wait, including any needed Billing wait. It evaluates the current state afterward. Widgets can observe later access changes through `featureAccessFlow`.

### Pro presentation and trial journey

The Pro page is an editorial, cardless screen in this order: fixed-height craft illustration, heading and real personal facts when available, status pill, stitched `LaunchPriceTag` with the purchase action inside, outlined trial action, Pro Adds, trial journey, compact expandable Free Forever and Restore purchases when ready. The illustration shrinks or disappears in short windows. A valid launch quote can show its original price, computed saving and deadline; those values come from Play rather than a hard-coded currency/discount. The expired-trial body appears only for expired status. Contextual prompts lead with the feature benefit and explain that the user-started 14-day trial requires no payment method and never becomes a charge. Users who own Pro do not receive an onboarding upsell; presentation uses loaded `ProStatus`, not debug feature unlock.

`ProPriceDetails` supplies the same quote to Pro, contextual prompts and the trial-ended notice. The isolated onboarding preview may supply a simulated offer and local purchase dialog; it is not evidence of a real product, Play price or successful purchase. Missing product/price data does not disable an otherwise eligible local trial or free use. The planned launch campaign is one calendar month after actual public release in Europe/Helsinki; the public release date remains unset in repository instructions. The personal 14-day trial is independent and does not reserve a launch price.

**After closed testing.** New builds use the normal Free limits, explicit 14-day trial and Google Play ownership. The app has no local redemption field and ignores earlier demo markers. Installing an update preserves existing projects and purchases.

**Individual gift.** Use a single-use Google Play promotion for the one-time product `knittools_pro`. Share the unused code privately with the intended recipient. After redemption the existing billing flow checks Play ownership on resume or through Restore purchases. No shared key is packaged with the app.


The Pro page and Settings display a known `TRIAL_ACTIVE` state while Play purchase readiness is unresolved. `ProPurchaseSection` renders the trial status pill before its loading or purchase-query-error branch, and Settings uses the same readiness-or-active-trial condition for its status text. Purchase readiness continues to govern paid offer and purchase presentation. The November 14 Maestro flow covers both surfaces and restart with Play purchase information unavailable. [ProUpgradeScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pro/ProUpgradeScreen.kt), [SettingsScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/settings/SettingsScreen.kt), and [Maestro testing](#maestro-visible-ui-flows)

`TrialJourneyStateRepository.state` is nullable until all four Room observations, onboarding state and `ProManager.initialStateReady` have supplied their real values. It supplies the unfiltered active count and latest active project, plus projects, named counters, yarn cards and progress photos whose `createdAt` belongs to `[trialStartTimestamp, trialStartTimestamp + 14 days)`. The end is exclusive, so later free additions do not appear as trial activity after expiry. The calculation uses a nonnegative timestamp difference to avoid overflow. `ProjectCounterRepository.getAllCounters()` maps the new all-project DAO observation and uses the existing retry boundary. Summary wording uses localized plurals and the platform locale-aware list formatter; unknown or empty summaries remain absent.

`TrialJourneyContent` is shared by the Pro page and `TrialJourneySheet`. Its `OverviewLinkRow` actions and text progress (`trial_journey_progress`) use actual facts; the sheet uses `trial_journey_intro`. The ordinary journey offers widget pinning, adding a `REPEATING` counter, adding a project, opening this week's Insights chart and camera-to-PDF. Without an active project it offers project creation and the chart. An **onboarding-origin** start sheet omits chart/photo-PDF: it offers widget/repeat-counter/project with an active project, or only first-project creation without one. `TrialJourneyFacts.steps(fromOnboarding)` owns this difference.

Choosing a journey action hides the sheet temporarily. It returns when the user comes back, including after cancellation, until explicit Close consumes the pending journey or all its visible steps are done. `TrialJourneyNavigation` routes into existing actions; creation retains its admission/draft flow, and Counter actions wait for the intended project/readiness/modal gates. Opening a destination is not completion evidence.

`CounterDestination` owns selection of the requested project before rendering the shared Counter content or handing off a journey action. Its request identity and current-entry guards prevent a stale load from consuming a newer request. Journey requests remain pending until the matching action is handled; their saved-state payload contains only primitive fields. Missing project targets return through the existing Projects fallback.

`CounterWidgetPinHost.hasInstalledWidgets` queries the launcher's actual widget IDs and is refreshed when the UI resumes. A successful pin request is not proof of installation. Widgets have no creation timestamp, so they can complete a checklist row but never enter the timestamped trial summary. `trial_chart_seen_for_start` and `trial_photo_pdf_created_for_start` in the existing onboarding store bind the other two observations to the trial start. The chart marker requires the actual visible weekly chart and resumed lifecycle; photo-PDF completion requires a successful camera/gallery PDF attachment. Ordinary PDF import cannot satisfy it, and best-effort guidance persistence cannot change an already successful import result.

Both Pro entry ViewModels request the singleton `TrialJourneyCoordinator` only for `TrialStartResult.Started`, before returning the contextual result/resuming the pending original action; onboarding also records its origin. Already-active or failed starts do not queue another introduction. MainActivity saves/restores pending and onboarding-origin flags in its instance-state bundle. No additional DataStore is created for the process queue. Presentation waits for real facts, a resumed route and clear modal surfaces.

`TrialManager.claimTrialThreeDayNotice()` evaluates current persisted timing and claims `trial_three_day_notice_shown` in one serialized edit, only for an active untampered trial with exactly three days remaining. It returns true only after the write succeeds. The host waits for initial facts and clear startup/modal gates before claiming, and saves a pending notice across recreation. The trial-ended notice uses the same personal summary and gives Continue Free and See Pro equal visual weight. Existing explicit-launch suppression and one-time end-notice ownership remain in place.

### Trial persistence and clock handling

[TrialManager.kt](app/src/main/java/com/finnvek/knittools/pro/TrialManager.kt) implements a **14-day, user-started** local trial. It is not automatically activated by installation or backed by a server account. Preferences DataStore `trial_state` stores:

`trial_start_timestamp`, `last_known_timestamp`, `clock_tampered`, `trial_end_notice_shown`, `trial_three_day_notice_shown`, `trial_elapsed_duration_millis`, `trial_anchor_wall_clock_millis`, `trial_anchor_elapsed_realtime_millis`, and `trial_anchor_boot_count`.

A valid time snapshot has positive wall time, nonnegative elapsed realtime, and a boot count that is either unavailable or nonnegative. Clean unstarted legacy state can start only from a valid snapshot. Corruption writes tampered=true; legacy active timing or malformed partial anchors fails closed rather than trusting a reset trial.

Same-boot timing advances with nonnegative elapsed-realtime delta. A later boot uses nonnegative wall delta plus one hour per boot-count increment, accepted only when consistent with elapsed realtime. When either boot count is unavailable (some devices do not maintain `BOOT_COUNT`, and a read can fail transiently), a nondecreasing elapsed realtime is treated as the same boot and consumes the larger of the elapsed and forward wall deltas; a reset elapsed realtime is treated as one reboot. A wall-clock correction backwards during the same boot is not tampering, because the anchored duration already advances from the monotonic clock. Decreasing boot identity, wall rollback across a reboot, reversed/inconsistent anchors and overflow tamper-lock entitlement. `daysRemaining` uses ceiling days; active requires remaining duration and no tamper flag. Refresh delay is the smaller of 15 minutes and next elapsed-day boundary, then 15 minutes after expiry.

There is no general trial-key cleanup routine; evaluations overwrite persisted state, with absent boot anchor removed when appropriate. Manual backup excludes these keys. App reset/reinstallation/Android storage policy and live Play ownership are separate from this local implementation; do not claim server-enforced perpetual trial identity.

Clock snapshots are taken inside the serialized DataStore edit used for start/refresh. This ordering prevents overlapping operations from persisting an older snapshot after a newer one and incorrectly marking an ordinary concurrent request as clock tampering. The local trial still is not a server-backed identity or a cryptographic entitlement.

`TrialManager` serializes start, refresh and three-day claims with its state mutex. It samples current wall/elapsed/boot facts inside the safe preference edit. A claim succeeds only for an active trial with valid clock state, exactly three days remaining and a successfully persisted marker. [TrialManager.kt](app/src/main/java/com/finnvek/knittools/pro/TrialManager.kt)

### Google Play purchase and restore

[BillingManager.kt](app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt) queries the **one-time INAPP product `knittools_pro`**. There is no subscription tier or hard-coded price. UI uses Play `formattedPrice`. `SelectedOneTimeOffer` binds formatted price, micros, currency, purchase-option ID, offer ID/token and optional launch start/end/full-price fields in one snapshot. Pending one-time purchases are enabled.

Offer selection first excludes rentals/preorders. It prefers an eligible `offerId == "launch"` with a nonblank token and finite interval `start < end`, active in `[start, end)`. Otherwise it considers non-launch offers without a time window. Ordering is deterministic: no offer ID first, then no limited-quantity metadata, purchase-option ID, offer ID, micros and token. An original full price is retained only if greater than the selected price. The legacy single-offer property is used only when the list is empty. Application language does not choose billing currency.

When a price surface resumes, it clears the earlier review flag and requests a coalesced refresh. A price that changed while the surface was absent can be accepted on the first tap at its newly displayed price. If the displayed quote changes during refresh or expires before purchase, the user must tap again after seeing the revised quote. Query generations and BillingClient identity reject superseded replies. A timed job invalidates an expired launch quote. On service disconnect the client requests product details again through automatic reconnection. Loading, pending payment and in-flight checkout suppress duplicate launches. [BillingManager.kt](app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt)

The Billing client connects asynchronously, enables automatic reconnection, and caps explicit connection attempts at three with two-second spacing. Initial purchase readiness has a two-second wait boundary. Restore queries owned INAPP purchases and returns Restored, Not Found, or Failed. Matching PURCHASED records unlock local entitlement immediately, before acknowledgement; PENDING emits pending state without unlocking.

Acknowledgement requires a matching purchased, unacknowledged record with a nonblank token. Retryable network/disconnected/unavailable/error/item-not-owned responses requery purchases with up to three retries five seconds apart; nonretryable failures stop. Ack failure does not immediately remove in-memory entitlement. ITEM_ALREADY_OWNED triggers requery; empty/failing restore emits an explicit already-owned restore failure.

Play-confirmed ownership also has a local cold-start path. The Hilt binding supplies a Preferences DataStore named `billing_ownership` with a Boolean `pro_owned`. A cached true can restore access while the same client still awaits its first ownership result. Successful purchase callbacks and successful ownership queries update the cache. An empty successful query clears ownership. A failed query leaves the established value available. Live purchase, refund and acknowledgement still depend on Play. [PurchaseOwnershipCache.kt](app/src/main/java/com/finnvek/knittools/billing/PurchaseOwnershipCache.kt)

Main Activity waits for initial launch/Pro readiness before claiming a one-time passive trial-ended notice. Explicit Pro/widget/share/counter launches suppress that passive notice so it does not compete with the requested flow. Continue Free dismisses it; See Pro opens the upgrade flow. Notice claiming is persisted through `TrialManager`, not inferred from every recomposition.

`BillingManager` handles `ITEM_ALREADY_OWNED` from both the purchase-update callback and the immediate `launchBillingFlow` result by querying owned purchases. It does not grant Pro from that response code alone. A successful query containing no qualifying purchased item, or a failed query, produces the already-owned restoration failure message. Pending items do not unlock access.

Purchase initiation compares the displayed `SelectedOneTimeOffer` with the current selection and validates the finite launch window `start <= now < end`. A changed offer requires another explicit tap. The product-details response must match `knittools_pro` and `INAPP`. Already-owned recovery uses one active job. Successfully acknowledged tokens are retained for the client lifecycle to suppress duplicate acknowledgement from stale callbacks. [BillingManager.kt](app/src/main/java/com/finnvek/knittools/billing/BillingManager.kt)

Purchase queries check both client identity and request generation. A failed query preserves established entitlement; a successful empty response can remove it. When Play disconnects during a checkout, host pause/return and checkout generation identify the flow. Reconciliation requires a successful ownership query started after that host returned before releasing the disconnected flow. Acknowledgement retries wait while a current ownership query is in flight. Cancelling the latest query while ownership is unresolved exposes a retry path. Live checkout, pending payment, refunds and revocation require Play evidence.

### Entitlement enforcement and continued access

The creation form can check access before submitting. Ordinary project creation, imported-PDF creation and reopening also resolve additional-project access before waiting for a Room transaction. Inside the transaction the repository checks current entitlement and the active-project count. With zero active projects the Free path can proceed. Creating a new yarn card, including from a project note, similarly waits outside the write transaction and rechecks current access inside it. Existing cards use their own edit path. A stale enabled control on screen cannot authorize those writes. [CounterRepository.kt](app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt), [YarnCardRepository.kt](app/src/main/java/com/finnvek/knittools/repository/YarnCardRepository.kt) and [ProjectYarnNoteRepository.kt](app/src/main/java/com/finnvek/knittools/repository/ProjectYarnNoteRepository.kt)

The feature enum names use cases, not separate paid tiers. `hasFeature` currently returns the same trial or purchase decision for each feature, plus the debug-only override. There is no subscription renewal state or per-feature Play SKU.

| Operation after trial/Pro ends | Current policy |
| --- | --- |
| Use existing active projects | Existing multiple active rows are retained and usable |
| Create or reopen a project | Allowed free when zero active projects remain; another active project requires entitlement at the repository boundary |
| Read PDFs, web metadata, bookmarks and basic history | Local content remains; no global pattern-reading paywall |
| Edit existing notes / use previously used secondary | Allowed through stored monotonic usage flags |
| Operate/rename/reset/delete existing extra counters | Existing content; creation remains separately gated |
| Edit existing yarn metadata, quantities/photos/links | Existing card remains; creating a new Library card requires `UNLIMITED_YARN` |
| Maintain project yarn notes / usage amounts / folders / backup | No separate Pro gate for these local data operations |
| Create reminder/photo/image-PDF or use widget | Owning operation checks the corresponding feature/admitted action |
| Review time, progress and working pace | Still available on Free. The selected sessions determine whether row totals and minutes per row can be shown. |
| View the activity chart, project fabric, completion timeline or streak | `INSIGHTS_CHARTS` and `STREAK` control these presentations. The underlying records are preserved. |

Contextual prompts retain pending user actions so that a successful trial activation can resume the requested operation. A stored admission for an in-flight camera/photo/editor action has a narrow initiating context; it is not permission to bypass unrelated future creation checks. UI badges and debug feature unlock must never be described as a real Play purchase.

## Manual backup and replacement restore

### Workflow and archive contract

[BackupScreen.kt](app/src/main/java/com/finnvek/knittools/ui/screens/backup/BackupScreen.kt) and [BackupViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/screens/backup/BackupViewModel.kt) expose user-selected SAF export and import preview. Confirmed restore **replaces all current project data**; it is not a merge. Preview/confirmation state is separate from a live mutation.

[BackupRepository.kt](app/src/main/java/com/finnvek/knittools/repository/BackupRepository.kt) coordinates [data/backup](app/src/main/java/com/finnvek/knittools/data/backup). A `.knittools-backup` file is an `application/octet-stream` ZIP with format version 1, data version 1 or 2 (version 2 when distinct PDF sources share a content path), schema 35 on new exports, `manifest.json`, 19 `tables/<table>.jsonl` streams and content-addressed `files/<sha256>.bin` entries. The table format uses ordered column headers and arrays of primitive values.

The manifest records format, data and schema versions, creation time, informational app version and bounded path/size/hash metadata. The reader accepts **format 1, data versions 1–2 and Room schemas 25–35**. Backups made before schema 34 restore with an empty measurement card list. Archives from before schema 31 can lack `counterUnit` in both active and completed sessions. Those units remain unknown after restore. A pre-32 project can omit `nextStep`, which restores as null. Photos from earlier versions retain a null history boundary. Old history headers may omit linked-counter and session-undo snapshots. Preflight checks archive structure, inventory, hashes and row data using a shadow Room database before replacement. Archives are unencrypted and unauthenticated. Anyone with access to the archive can read the included user content.

For a correction, [BackupIdentityMap](app/src/main/java/com/finnvek/knittools/data/backup/BackupIdentityMap.kt) translates the photo reference separately from the linked counters. If there is no replacement photo ID the optional reference is omitted. Blank imported `nextStep` text becomes null. The [private chart editor](#colourwork-chart-editor-in-development) has a separate experimental extension. Its newer backup data versions are outside this reader’s accepted range.

Included: 19 of the 21 tables, measurement cards, durable referenced PDFs, progress photos and yarn photos, relationships, annotation payloads, mappings/bookmarks, folders/usage/completions, and active-session recovery state. Excluded: onboarding draft and ordinary project creation receipts, preferences/language/theme/consent, trial/Play state, credentials/WebView cookies, widget configurations/launch tokens, caches/pending capture sessions, diagnostics, and raw SQLite files. Destination settings remain destination-owned.

A normal export uses data version 1. When distinct source PDFs have identical bytes, the export uses version 2 to retain both logical files while storing the payload once. The first source uses the plain hash path and additional sources use bounded copy numbers such as `files/<sha256>.bin#2` in the table data. A shared source reuses its reference. The suffix names a restored PDF copy and never creates a ZIP entry or photo reference.

### Budgets and validation

| Boundary | Limit |
| --- | --- |
| Archive input and extracted bytes | 512 MiB each |
| One table / all table streams | 32 MiB / 64 MiB |
| Rows per table | 100,000 |
| Completed sessions | 100,000, shared with session persistence ceiling |
| Total rows | 250,000 |
| One JSON row / field | 2 Mi / 256 Ki UTF-16 characters |
| Durable file | 200 MiB; yarn photos retain the smaller 25 MiB boundary |
| Durable files count / aggregate | 2,000 / 448 MiB |
| Identity mapping entries | 100,000 per table / 150,000 total |
| Manifest | 512 KiB |
| ZIP entries | 2,020 |
| Free-space reserve | 32 MiB, in addition to required staging/publication bytes |

Limits are admission/streaming checks, not promises that every device can complete a maximum-sized backup. Native session writer and backup reader share the session ceiling. Validation checks trusted column headers, scalar types, nullability, bounded integers/booleans, foreign keys, folder names/normalization, yarn-ID lists, annotation payload/page budgets, file inventory and production Room constraints. Soft/embedded identities are resolved or reserved during rebasing. Do not infer that every possible semantic enum/string value is independently validated merely because SQLite import succeeds.

ZIP validation cross-checks local and central names, flags, method, sizes and CRC where represented. It enforces filename and offset bounds and checks that populated legacy directory fields agree with ZIP64 values. Manifest paths are allowlisted tables and hash-derived attachments `files/<sha256>.bin`. Hashes and allowlisted names do not excuse a contradictory ZIP structure. These checks are enforced before live replacement. The hashes detect corruption/inconsistency; an attacker able to rewrite the archive and its manifest can compute new hashes, so the archive is not authenticated.

### Export snapshot and provider IO

Export freezes/stages external content before the locked database/private-file snapshot. This is **not one simultaneous snapshot across arbitrary external providers and Room**. A newly referenced external file not prestaged causes failure rather than being silently omitted. Database transaction, `PatternFileReferenceCoordinator`, yarn-photo coordination, and the backup mutex preserve the app-owned boundary.

A fully validated private archive precedes the destination copy. The SAF provider can fail or retain partial output. At `67ce9478`, `ContentResolverBackupProviderIo` shares two transfer slots across reads and writes, including document transfers using this implementation. At most one transfer per URI authority is admitted. A second request for the same authority or a third concurrent transfer fails before the provider descriptor opens. These are provider limits, independent of the backup screen’s operation state. Optional metadata lookup and cleanup each have a separate single slot and a two-second timeout.

The transfer watchdog allows **30 seconds without progress** during provider calls, including open, read, write, flush and close. Positive byte progress resets the deadline. Zero-byte reads do not. The buffer is 64 KiB. Cancellation requests provider cancellation and descriptor closure and propagates to the caller without waiting for a stalled provider to exit. The slot and authority remain reserved until the worker and any pending abort tasks finish. A provider that ignores cancellation can retain capacity until process restart. The timeout does not bound the duration of a complete backup.

Before staging a backup, the export path records whether the selected destination is verifiably empty. A failed export, including cancellation, attempts to delete that initially empty destination. An unknown provider size does not establish emptiness. The writer rejects a known canonical file alias of its private source before opening the destination for truncation. Transfer failure signals an error when closing a provider descriptor. A provider can retain partial output or decline deletion. [BackupProviderIo.kt](app/src/main/java/com/finnvek/knittools/data/backup/BackupProviderIo.kt) and [IncompleteDestination.kt](app/src/main/java/com/finnvek/knittools/data/storage/IncompleteDestination.kt)

### Identity rebasing and replacement transaction

Preview uses a selection UUID and confirmation state held in the ViewModel. Selecting another archive invalidates the previous preview, and cancelling preparation releases only that selection. The private archive and shadow Room state are validated before confirmation. During live replacement UI cancellation/Back is blocked. New IDs are allocated above current destination rows/sequences to invalidate stale actions. Rebase foreign keys, soft links, yarn CSV, stable document keys and embedded chart or linked-counter IDs with their owners.

Restored files receive fresh private paths such as `pattern_pdfs/0/restore-<UUID>-<sha256>.pdf`. Version 2 PDF copies add their copy number to the restored filename. Active sessions get fresh session/recovery tokens and enter review. Successful restore clears stale navigation state and refreshes widgets best effort.

Replacement records an atomic `restore-files.json` journal before publishing the files. Directory synchronization covers the journal and durable file publication. After new files exist, one Room transaction replaces rows and reseeds SQLite sequences. Failure before commit preserves old rows and files. [BackupRestoreFiles.kt](app/src/main/java/com/finnvek/knittools/data/backup/BackupRestoreFiles.kt)

Journal cleanup requires a successful full WAL checkpoint followed by a fresh reference lookup. If the checkpoint is busy, both file sets and the journal remain available. When cleanup leaves the restore directory behind, application-scope IO retries up to five times at two-second intervals, under the operation lock and outside pending or active directories. Startup recovery can resume a later cleanup. After successful replacement the repository also removes private notes drafts for superseded project IDs. [BackupRepository.kt](app/src/main/java/com/finnvek/knittools/repository/BackupRepository.kt)

### Cold-start recovery from a backup

Before entering onboarding or the ordinary navigation graph, `MainActivity` checks the writable database on IO. When the helper reports a failed initial open, the app shows the themed backup recovery surface. Retry clears the remembered failure and attempts the same database again. Restore lets the user choose and preview an archive, then explicitly confirm replacement. Export is unavailable on this surface. [Startup decision](app/src/main/java/com/finnvek/knittools/MainActivity.kt), [backup screen](app/src/main/java/com/finnvek/knittools/ui/screens/backup/BackupScreen.kt)

For an unreadable installation, restore builds and closes a complete candidate database with a rollback journal, syncs the staged database, checks cancellation and renames it to `knittools.db.recovered-N` beside the predecessor. The parent directory is synced before the helper advances. A directory-sync error attempts to move the candidate back. The original main file, WAL and shared-memory file retain their names. Later opens select the newest contiguous generation. A readable installation uses the ordinary in-place replacement transaction. [Database publication](app/src/main/java/com/finnvek/knittools/data/local/RecoverableOpenHelper.kt), [restore transaction and cleanup](app/src/main/java/com/finnvek/knittools/repository/BackupRepository.kt)

An unreadable predecessor cannot supply a reliable attachment list. The recovered generation records canonical files in backup-owned roots that were present outside the restored reference set. This inventory is written once to `<active database name>.attachments.json`. Startup yarn-photo and staged-PDF pruning and restore-journal cleanup preserve those paths across restarts. Later unreferenced files remain eligible for ordinary cleanup. An unpublished recovery candidate has a separate cleanup path that can release its staged outputs while the original database is unreadable.

### Drive, Dropbox, and future synchronization

Any installed SAF provider may let users manually select a local/cloud file for PDF import or backup. There is no Drive/Dropbox SDK, OAuth, automatic synchronization, conflict resolution service, or cross-device live counter/session sync. Pattern PDF v1 import remains `OpenDocument(application/pdf)` plus grants/private copy.

[config/future-sync-spec.md](config/future-sync-spec.md) records future specification work: manual export/import or backup/restore precedes continuous sync. Background/offline/conflict handling, credentials, provider lifecycle and Pro policy need an explicit new spec. Do not market cross-device sync from a functioning file picker.

### Backup implementation ownership

| Component | Responsibility |
| --- | --- |
| `BackupRepository` | Operation/selection mutex, source staging, content locks, preview/revalidation, shadow/live transaction and widget refresh |
| `BackupArchive` / `BackupZipStructure` | Allowlisted ZIP layout, structural inventory, bounded streaming extraction/writing and hashes |
| `BackupFormat` / `BackupBudget` | Format/schema versions, table order, shared limits and overflow-safe accounting |
| `BackupTables` | Trusted-schema JSONL headers/rows, bound SQL values, content checks, clear/import order and database verification |
| `BackupFiles` | Five durable URI columns, hash-deduplicated payloads and versioned references for distinct PDFs with identical bytes |
| `BackupIdentityMap` | Fresh identities, FK/soft-link/document-key/chart-counter rewriting and sequence reservation |
| `BackupRestoreFiles` | Fresh file plan, durable journal, publication and reference-aware post-commit cleanup |
| `BackupProviderIo` | Android descriptor ownership, two transfer slots with one transfer per authority, progress deadlines and cancellation |
| `BackupViewModel` | UI phases, selection UUID, preview lifetime, confirmation, user-visible result and back/cancel policy |

The five URI columns are `counter_projects.patternUri` (compatibility), `saved_patterns.localPdfUri`, `project_documents.localPdfUri`, `progress_photos.photoUri` and `yarn_cards.photoUri`. Export enumerates references rather than copying entire directories. A missing required referenced file fails the operation; unused/orphan files are excluded.

A successful export is a validated local archive followed by a completed provider write. A successful restore is replacement of local authoritative records/files. Neither outcome establishes cloud-provider synchronization, remote replication, encryption, authenticity, live OAuth, or a merge/conflict policy. Native content can exceed archive-specific field/table budgets, so an otherwise valid large note/history/file collection may require reducing its size before this backup format accepts it; no silent truncation is promised.

## Navigation and external entry points

### Graphs and route inventory

[Screen.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/Screen.kt) defines routes and `TopLevelDestination`; [NavGraph.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/NavGraph.kt) registers destinations and arguments. `TopLevelNavigation` centralizes tab switching; the backup completion action in `NavGraph` clears restored stacks. Required positive entity IDs are checked before resolving content; unavailable/deleted entities pop or return to the owning tab instead of rendering stale data.

| Graph | Start destination | Main shared state |
| --- | --- | --- |
| `projects_tab` | `project_list` | Projects-graph `CounterViewModel` |
| `library_tab` | `library` | Library-graph `LibraryViewModel`; yarn detail uses the Library parent |
| `tools_tab` | `tools` | Tool-specific ViewModels/state |
| `insights_tab` | `insights` | `InsightsViewModel`; project Session History has its own route state |
| `settings_tab` | `settings` | Settings/Backup route ViewModels |

| Destination / exact route template | Owning graph and arguments | Entry / state behavior |
| --- | --- | --- |
| `project_list` | Projects | List, folders, selection, sorting, Continue |
| `project_overview/{projectId}` | Projects; required Long ID | Project card/attachment result; selects validated project and uses overview mode |
| `counter` | Projects; no project-ID argument | Uses selected shared project after selection succeeds |
| `photo_gallery` | Projects | Each entry retains its project ID, waits for the matching shared Counter state and filters photos to that project |
| `pattern_viewer/{projectId}?selectedProjectDocumentId={selectedProjectDocumentId}` | Projects; required project Long, optional document Long default `-1` | Project document reader; active/primary resolution when optional selection is absent |
| `session_history/{projectId}` | Registered in Projects and Insights; required Long | Project session history with route-owned ViewModel |
| `counter_history/{projectId}` | Projects; required Long | Main-counter audit history |
| `count_recovery/{projectId}` | Projects, required positive Long | Counter History → Lost count? opens photo comparison. Correct count is a sheet on this route. Invalid or missing project state cannot target another project. |
| `notes_editor/{projectId}` | Projects; required Long | Full-screen local editor |
| `gauge?projectId={projectId}` | Registered in Projects and Tools; optional nullable string | Measurements/Gauge with optional project context; bare `gauge` is valid |
| `library` | Library | Library hub |
| `saved_patterns` | Library | Saved-pattern list/selection |
| `saved_pattern_detail/{savedPatternId}` | Library; required Long | Observed detail; unavailable rows leave |
| `library_pattern_viewer/{savedPatternId}` | Library; required Long | Requires a local PDF; Library master layer |
| `my_yarn` | Library | Yarn list/selection |
| `my_yarn_from_estimator` | Tools | Yarn Estimator’s Add Yarn action opens My Yarn with the add flow requested on entry. This instance uses the Tools graph’s LibraryViewModel. |
| `yarn_card_detail/{cardId}` | Library; required Long | Observed card through Library parent state |
| `all_photos` | Library | Project-filtered photo list/selection |
| `measurement_cards` | Library | Personal measurements, detail and editor |
| `tools` | Tools | Calculator and Ravelry launcher |
| `increase_decrease` | Tools | Increase/decrease tool |
| `cast_on` | Tools | Cast-on tool |
| `yarn` | Tools | Yarn Estimator |
| `needles` | Library | Needle conversion/reference |
| `size_charts` | Library | Measurement categories |
| `abbreviations?craftType={craftType}` | Library; default `KNITTING`, domain fallback | Craft-context abbreviation reference |
| `chart_symbols` | Library | Chart-symbol reference |
| `insights` | Insights | Aggregated metrics/filter/chart state |
| `settings` | Settings | Preferences, Pro, data, information |
| `guide` | Registered in Settings and Projects | Bundled guide root; original tab remains selected |
| `guide/{topic}` | Registered in Settings and Projects; stable topic key | Local topic; unknown key falls back to root |
| `backup` | Settings | Manual export/preview/confirmed replacement |
| `pro_upgrade` | Global | Trial, Play price/purchase, restore, status |
| `ravelry_browser?url={url}&requestId={requestId}` | Global; optional encoded URL and request identity | Validated start page or default Ravelry search page; different incoming requests have independent restoration identity |
| `web_pattern_editor?origin={origin}&projectId={projectId}&patternId={patternId}` | Global dialog destination | `FormSheetDialogHost`; manual/share, project, or edit context validated by editor state |

The web editor accepts manual/share context without an entity ID, project context with project ID, and edit context with pattern ID. Invalid combinations do not grant arbitrary entity mutation. Query values are encoded by route builders. Project/session/gallery/reader routes must use their validated selection rather than a last-known unrelated project.

### Back stack, visibility, and ownership

- Tab switching uses single-top navigation, saved/restored tab state, and pop-up-to the root start destination. Selecting the current tab is a no-op. Successful replacement restore clears saved tab stacks and resets to Projects so stale pre-restore IDs cannot select restored content.
- Project overview and Counter share the Projects-scoped `CounterViewModel`; matching reciprocal navigation reuses a previous destination for the same project where possible. This is not a second independent project editor.
- Counter selection is asynchronous. A Counter back-stack entry retains its intended project ID, restores that project if shared ViewModel selection changed, and waits for a matching result before rendering. Missing projects fall back to Projects. Project overview returns to an existing Counter entry only when it belongs to the same project. PDF and annotation ViewModels are route-scoped and follow the document/layer context.
- Both the navigation bar and rail are hidden for Pro Upgrade, Ravelry, project and Library PDF readers, Notes, Lost count?, Web Pattern Editor and Backup. They remain available on overview, Counter, calculators, Counter History and Session History. [TopLevelNavigation.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/TopLevelNavigation.kt)
- Ravelry system Back first uses WebView history when available; its toolbar Back exits the route. PDF Back respects active reading/markup behavior. Sheet/dialog dismissal follows pending/busy state rather than always cancelling in-flight persistence.
- List selection in Saved Patterns, My Yarn, and All Photos is cleared when leaving its route. Folder state and global completed visibility have the different lifetimes described above.
- Incoming-PDF and Library attachment success open the overview. The web editor's Open Project completion also calls `openProjectOverview`; the Yarn detail's linked-project action and Insights project actions use the internal counter-launch path. Do not assume every attachment-related action has the same destination.

### Activity intents and widget launch

`MainActivity` is an exported single-top activity with launcher, PDF Open/Share, and `ACTION_SEND text/plain` filters. `onNewIntent` routes through the same incoming handlers. PDF handling resets the consumed intent action to `ACTION_MAIN`, clears data/type/`EXTRA_STREAM`, and tracks consumption separately from the mutable Intent, because Activity restoration can supply the original system Intent again. There is no registered native Ravelry OAuth completion URI.

PDF acceptance checks explicit/resolved MIME for VIEW, or PDF SEND with a stream. Text sharing is bounded before its browser/editor decision. A PDF or text share reaches its own handler independently of counter-launch extras. Ordinary widget taps enter `WidgetCounterLaunchActivity`, a nonexported relay issuing a fresh one-time launch ID on IO per tap. `CounterLaunchTokenStore` caps the store at 100 IDs with a 24-hour TTL. Issue and consume require successful preference persistence; on commit failure the store attempts to restore its preceding state. Issue failure opens the regular activity without a counter request. The token authorizes a navigation request, and project selection separately resolves the ID through Room.

[CounterLaunchValidation](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/CounterLaunchValidation.kt) owns the pending validation across activity recreation. A request requires the open-counter flag and a nonblank launch ID. An already handled ID returns before token storage is read. For a fresh request the token store records a receipt bound to the activity attempt and requested project. Recreation can resume that same attempt. An unrelated attempt cannot replay its token. A new launch ID is validated even for the same project.

The entry points are [MainActivity.kt](app/src/main/java/com/finnvek/knittools/MainActivity.kt), [WidgetCounterLaunchActivity.kt](app/src/main/java/com/finnvek/knittools/widget/WidgetCounterLaunchActivity.kt), [CounterLaunchRequest.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/CounterLaunchRequest.kt), [CounterLaunchTokenStore.kt](app/src/main/java/com/finnvek/knittools/data/storage/CounterLaunchTokenStore.kt), [CounterDestination.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/CounterDestination.kt), and the [app manifest](app/src/main/AndroidManifest.xml).

### Incoming PDF identity, restoration and stale actions

[IncomingPdfIntent.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/IncomingPdfIntent.kt), [IncomingPdfViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/IncomingPdfViewModel.kt) and [IncomingPdfHost.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/IncomingPdfHost.kt) separate four identities: the received Activity intent, the asynchronous copy request version, the private staged PDF URI, and the eventual project or Library row. They are not interchangeable deduplication keys.

| Boundary | Current behavior | State and action ownership |
| --- | --- | --- |
| Same-process Activity recreation | The retained ViewModel owns `pdfIntentConsumed`; a matching original PDF intent is cleared without starting another copy | Mutating the first Intent object alone is insufficient to prevent replay |
| Interrupted receive on startup | While a receive is active, clear matching original-Intent data without duplicating the copy. With a restored URI and no active receive, make it eligible again | Retained ViewModel and restored-source paths have different in-flight state |
| Saved Activity state | `MainActivity` saves the consumed flag when `pdfIntentConsumed && !receiving`. The ViewModel keeps the interrupted source URI in `SavedStateHandle` until receipt finishes. Startup checks this source before other intent dispatch | Same-process recreation suppresses duplicate copy. A recreated owner can retry an interrupted copy while provider permission and bytes remain available |
| Explicit new intent | `onNewIntent` resets PDF consumption before dispatch | A new deliberate share remains eligible, including after the previous PDF was discarded; the flag is not permanent URI deduplication |
| Pending PDF restoration | `SavedStateHandle` stores URI, name and fixed import origin. Restoration accepts only an existing app-owned file directly inside `pattern_pdfs/0` | A malformed saved value or another private file cannot become a pending import merely by supplying a URI |
| Two Android PDF shares arrive together | The receiver admits one provider copy at a time. It ignores a second share during that receipt, before recording a start event or opening another provider. The same URI can be shared again after completion or failure. | A separate request version also rejects superseded results, including a website download that finishes late. Unused copies undergo reference-aware cleanup. |
| Attach, new project, Library save and dismiss | The host captures the displayed `pdf.localUri` and passes `expectedPdfUri`; the ViewModel checks equality under `pendingMutex` before acting | A callback from PDF A must not save, attach or discard PDF B after replacement |
| In-flight save and another import | Save/publication and pending replacement use the same mutex; `busy` blocks duplicate save taps | The new document remains pending after the earlier operation finishes; success belongs to the initiating operation |
| Save failure or duplicate attachment | Failure keeps the pending PDF available for retry; already-attached/duplicate results open the requested project and clean only an unused copy | Failure feedback, database commitment and physical cleanup are separate outcomes |
| Abandoned staging cleanup | Explicit disposal checks current references. Startup also checks staged files at least 24 hours old after draft restoration | Onboarding and pending shared PDFs are protected separately from database references. Physical deletion is best effort |

The text-share coordinator restores its pending and queued requests from private saved state. External Intent extras cannot seed those fields. Test both replay suppression and malformed external state when changing the startup route. [PatternShareCoordinatorViewModel.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/PatternShareCoordinatorViewModel.kt) and [PatternShareIntentRestoreTest.kt](app/src/androidTest/java/com/finnvek/knittools/PatternShareIntentRestoreTest.kt)

Successful attachment/new-project creation emits `OpenProject`; successful Library save emits `OpenSavedPattern`. The host collects these outcomes with lifecycle awareness and delegates navigation. Presentation readiness, Pro marker readiness and mutation admission are separate: a visible sheet is not proof that all controls or entitlements have loaded.

`IncomingPdfViewModelTest` covers stale callbacks, overlapping copies/publication, duplicate taps, invalid restoration, failed-save retry and owner cancellation. `PatternShareIntentRestoreTest` has two PDF scenarios: a staged PDF is not copied again when the original Intent is restored, and a discarded PDF does not reopen while a later share is accepted. Those PDF cases require `.activepolicytest` or `.notestest`. They reconstruct Activity saved state/original Intent; their existence is not evidence of a fresh OS process-kill/provider-grant test. Text-share consumption has its own coordinator and test.

### Route contracts and transient presentation

The inventory has 34 distinct leaf route templates plus five top-level graph routes. Gauge, Session History, the guide root and guide topics each have registrations in two graphs. Onboarding and startup database recovery are presented outside the ordinary graph. A route string is not necessarily a public Android deep link. The manifest declares launcher/text/PDF intents and no browsable native OAuth/app-link route.

| Parameter | Validation / default |
| --- | --- |
| Required `projectId`, `savedPatternId`, `cardId` | Navigation Long plus positive-ID check; route loading then verifies the actual row |
| `selectedProjectDocumentId` | Optional Long sentinel `-1` at navigation boundary; selected relation must belong to the requested project |
| Gauge `projectId` | Optional nullable string parsed defensively by `optionalGaugeProjectId`; malformed/missing context does not grant a project mutation |
| Abbreviations `craftType` | String default `KNITTING`; domain parser supplies a supported craft fallback |
| Ravelry `url` | Optional nullable encoded string; screen applies its own HTTPS start-page validation |
| Editor `origin` | `manual`, `project`, `share`, `edit`; unsupported value rejected by typed route model |
| Editor IDs | Manual/Share require no positive IDs; Project requires project-only ID; Edit requires pattern-only ID |

Project content sheets, photo/PDF preview dialogs, image import surface, reminder/counter forms, layer/bookmark sheets and contextual Pro prompts are presentation state within routes, not additional `Screen` routes. Photo Gallery has no URL parameter. Its back-stack entry saves the originating project ID and restores that project on return, including after an intervening counter launch. Note edits check both the current entry and photo ownership. [PhotoGalleryDestination.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/PhotoGalleryDestination.kt)

During async selection the route checks its originating back-stack entry before navigating. Required-argument fallback pops if possible and otherwise opens the owning tab. Counter/overview reciprocal navigation pops the previous matching destination when appropriate. Restoring a full backup clears all saved top-level stacks and replaces the current stack with Projects; file/ID rebasing also protects late old actions.

## Visual system and accessibility

### Identity and theme ownership

The implemented visual identity uses warm parchment/light olive surfaces or dark olive surfaces, an orange main action, condensed readable type, stitch graphics, and fabric textures. Current layouts take precedence over older Fable/Projects design plans; the product guidance calls this “70s Craft Revival.” [CLAUDE.md](CLAUDE.md) supplies product/visual guidance; code owns actual rendering.

[KnitToolsTheme in Theme.kt](app/src/main/java/com/finnvek/knittools/ui/theme/Theme.kt) provides Material 3 plus project-specific extended colors. System is the default. Users can also select Light or Dark. Colors are fixed project palettes, not wallpaper-derived dynamic color. Use semantic tokens instead of scattering raw colors.

### Palette and semantic colors

[Color.kt](app/src/main/java/com/finnvek/knittools/ui/theme/Color.kt) and `Theme.kt` are the palette/mapping authorities. The following values are hexadecimal sRGB, not contrast certification.

| Token / role | Dark | Light |
| --- | --- | --- |
| Background | `#1E1E12` | `#E8E4D0` |
| Surface | `#2E2E20` | `#D2CDB5` |
| Surface high | `#3A3A2A` | `#BBB59A` |
| Surface medium-high | — | `#C8C3A8` |
| Surface highest | `#454535` | `#A49D80` |
| Primary action | `#C45100` | `#C45100` |
| Primary container | `#D4722A` | Same primary-container token |
| On primary | `#FFFFFF` | `#FFFFFF` |
| On accent | `#161610` | `#161610` |
| Secondary | `#93AE4F` | `#394B18` |
| Secondary muted | `#6B8A35` | No separate light-muted token |
| Secondary container | `#3A4020` | `#D0DDB5` |
| Tertiary | `#C9A435` | `#9A7B18` |
| Tertiary container | `#3A3520` | `#E8DFB5` |
| Primary text | `#E8E4D0` | `#2E2A1E` |
| Secondary text | `#B8B4A0` | `#4C4634` |
| Muted text | `#A8A491` | `#4A473C` |
| Dusty rose | `#B8908F` | `#9E706E` |
| Section label | `#C49B9A` | `#6E4745` |
| Error foreground | `#F4A0A0` | `#822328` |
| Content on error | `#161610` | `#FFFFFF` |
| Error container | `#3A2020` | `#EAD0D0` |
| Success | `#8BA44A` | `#8BA44A` |
| Divider | `#3A3A2A` | `#C5C0A8` |
| Navigation background | `#161610` | `#DDD8C3` |
| Navigation inactive text | `#B0AC92` | `#5A5440` |
| Navigation active background token | `#3A2010` | `#EAD0B5` |
| Ravelry teal | `#5F8A8B` | `#4A7172` |
| Card container | Surface high | `#D6D0B8` |
| Input field | Surface highest | `#F3F0E3` |
| Screen field | Surface highest | Light card container |
| Empty-state text | Muted text | `#5C5545` |
| Placeholder text | Secondary text | Light empty-state text |
| Action surface | `#1A2E2B` | `#C4D9D0` |
| Readable primary text | `#FAA664` | `#7A2D00` |
| Neutral yarn | `#4A4A38` | `#BDB69A` |
| Empty activity cell | `#464633` | `#AFA98C` |
| Low activity intensity | Secondary muted | `#B8C47A` |
| Inactive slider track | `#6A6A54` | `#827A61` |
| Yarn action container | Transparent | Light background |

`selectedCardContainer` uses primary at 7% alpha. Table header uses dark surface-highest/light card container. Dark activity intensity uses SecondaryMuted/Secondary/Tertiary/PrimaryContainer; light uses LightActivityLow/Secondary/Tertiary/Primary. Status messages use the readable primary for information, secondary for success and the theme error color for failure. The icon and optional title share that foreground. Body copy uses on-surface-variant and the container announces updates as a polite live region. [StatusMessage.kt](app/src/main/java/com/finnvek/knittools/ui/components/StatusMessage.kt)

The deterministic project/yarn palette in `YarnColorPalette` has eight slots. Dark: `#CC6821`, `#8BA44A`, `#C9A435`, `#B8908F`, `#A57B5D`, `#5E8D7D`, `#9A82AA`, `#B57357`. Light: `#C45100`, `#687A38`, `#8A7024`, `#966765`, `#976949`, `#517B6D`, `#836A93`, `#A85A3A`. Entity-derived stable selection makes color consistent across project/yarn/fabric views. Static color tests do not prove a complete rendered screen passes contrast requirements.

### Typography, shapes, dimensions, and assets

[Type.kt](app/src/main/java/com/finnvek/knittools/ui/theme/Type.kt) uses **Barlow Semi Condensed**, not Outfit. Five bundled static TTF weights are Regular 400, Medium 500, SemiBold 600, Bold 700, ExtraBold 800, paired with system sans fallback. The SIL OFL license is [barlow_semi_condensed_ofl.txt](app/src/main/assets/licenses/barlow_semi_condensed_ofl.txt).

| Bundled font file under `app/src/main/res/font` | Weight |
| --- | --- |
| [barlow_semi_condensed_regular.ttf](app/src/main/res/font/barlow_semi_condensed_regular.ttf) | 400 |
| [barlow_semi_condensed_medium.ttf](app/src/main/res/font/barlow_semi_condensed_medium.ttf) | 500 |
| [barlow_semi_condensed_semibold.ttf](app/src/main/res/font/barlow_semi_condensed_semibold.ttf) | 600 |
| [barlow_semi_condensed_bold.ttf](app/src/main/res/font/barlow_semi_condensed_bold.ttf) | 700 |
| [barlow_semi_condensed_extrabold.ttf](app/src/main/res/font/barlow_semi_condensed_extrabold.ttf) | 800 |

| Material typography | Size / weight | Letter spacing where explicit |
| --- | --- | --- |
| Display large / medium / small | 57 Bold / 45 Bold / 36 SemiBold sp | Large `-0.25 sp` |
| Headline large / medium / small | 32 Bold / 28 SemiBold / 24 SemiBold sp | Default |
| Title large / medium / small | 22 SemiBold / 16 SemiBold / 14 Medium sp | Medium `0.15`, small `0.1 sp` |
| Body large / medium / small | 16 Regular / 14 Regular / 12 Regular sp | `0.5` / `0.25` / `0.4 sp` |
| Label large / medium / small | 14 SemiBold / 12 SemiBold / 11 SemiBold sp | `0.1` / `0.5` / `1.5 sp` |

Project-card name is 18 sp; Continue count 22 sp Bold; extra-counter name 17 sp and value headline-medium Bold. Project names are never uppercased. `SectionLabel` uppercases ordinary section labels; `ProjectNameLabel` preserves user content. Main counter fits from 115 sp down to 48 sp with bounded fitting iterations. Insights hero is 76 sp ExtraBold (minimum 52), secondary 46 Bold, units 26/20; stat values 20 Bold (minimum 14), axis 14. Width fitting is implemented behavior, not proof that all locale/font combinations remain comfortably readable.

Shared roles in `Type.kt` include `sectionHeading` at 14 sp with 1 sp tracking, `referenceTerm` and `yarnItemName` at 18 sp, `photoCount` at 16 sp SemiBold and `proMarkerLabel` at 12 sp. Project yarn actions share a label inset. The full yarn note remains editable even when the list preview is shortened. The Counter title permits two lines in regular height and one in compact height. The Continue thumbnail uses a 64 dp slot.

[Shapes.kt](app/src/main/java/com/finnvek/knittools/ui/theme/Shapes.kt) uses 8/12/16 dp small/medium/large radii. Pills use 50% rounding; overview hero is 24 dp. Shared spacing is 4/8/12 dp, common content padding 16/24 dp, icons 20 dp. [ComponentDimens.kt](app/src/main/java/com/finnvek/knittools/ui/theme/ComponentDimens.kt), [CounterDimens.kt](app/src/main/java/com/finnvek/knittools/ui/theme/CounterDimens.kt), [ProjectListDimens.kt](app/src/main/java/com/finnvek/knittools/ui/theme/ProjectListDimens.kt), [ProjectOverviewDimens.kt](app/src/main/java/com/finnvek/knittools/ui/theme/ProjectOverviewDimens.kt), and [InsightsDimens.kt](app/src/main/java/com/finnvek/knittools/ui/theme/InsightsDimens.kt) own screen constants.

| Component / layout | Important dimensions |
| --- | --- |
| Form sheet | Horizontal 20 dp, bottom 32 dp, content gap 12 dp, actions minimum 48 dp |
| Sheet choices | Minimum 56 dp height, 16×12 dp padding |
| Project list | 16 dp sides; cards gap 10, padding start/vertical/end 10/10/14 |
| Project thumbnail | 72 dp normal / 56 compact, radius 14, text gap 14 |
| Continue hero | Padding 20, gap 12, action 72 dp touch / 64 visual |
| List bottom | 112 dp clearance for New Project button (64 visual, 16 margin) |
| Progress | 4 dp track, on-surface track alpha 0.15 |
| Counter | 24 dp horizontal; hero arrangement/height is measured; regular control width maximum 360 dp, large variant scales by 1.4 |
| Main +/- | 144 dp targets with 125/123 dp image visuals |
| Undo | 92 dp target/visual; action gap 16 |
| Extra-counter card | Minimum 88 dp, radius 16, padding 22×18 |
| Extra +/- and overflow | 56 dp touch / 42 visual; overflow 48 |
| Overview | Sides 16, photo hero 210 / no-photo 96, rows 56, radius 24 |
| Overview yarn/steppers | Swatch 48, stepper visual 44 / touch 48 |
| Content glyph / empty state | Row glyph 28, empty graphic 96, padding 32, gap 24 |

Counter images (`counter_plus_button.webp`, `counter_minus_button.webp`, `counter_undo_button.webp`, `counter_continue_button.webp`) and splash artwork are density-independent raster assets. Launcher assets have density variants. `CrossStitchIcon`, `CrossStitchGlyph`, `CrossStitchDimens`, and accent mapping share project-content glyphs; `FabricSwatch` draws knitting/crochet/yarn texture in code. These graphics are not a separate remote asset service.

### Shared component contracts and screen hierarchy

- Every standard sheet uses the theme surface and `SheetTitle`. Project actions is the explicit exception whose title is a project card. Choices use `SheetOptionRow`; form actions use `FormSheetActions` and a filled confirmation button.
- `LabeledTextField` and `NumberInputField` use labels above the same frame. `ProjectYarnForm` is a shared `FormSheet`; usage uses `SheetTitle`, segmented units, and shared form actions. Unit text is not duplicated in labels and values.
- Plain confirmations use `ConfirmationDialog`; destructive delete/replace selects destructive styling. Custom AlertDialog remains for forms/multiple choices. `CancelButton` is always neutral; Material-dialog confirm actions are text buttons.
- `RowOverflowMenu` holds applicable row actions; completed session rows offer Delete only. `SelectionActionBar` is one low row of text actions with red delete. `ProjectFilterPill` / `FilterMenuItem` are shared by Insights and Library Photos. FilterChip is restricted to the PDF annotation palette.
- Project cards use `ProjectCard` in a shaped Surface, with thumbnail, two-line name, optional section/pattern line, progress/completion/session state, and selection. They open overview and contain no counter button. `ContinueProjectCard` is the shared working-entry card. The old cardless `ProjectListItem` description is obsolete.
- Counter's measured hero includes the count, step/Undo, image controls and the Start/active-session strip. The strip is text with an action and uses measured space during the layout choice. Target, secondary and stitch controls move below the hero when space is limited. Named extra counters precede Next step and project content. `ProjectContentHost(overview = true)` uses the overview sections and shared Continue card.
- Library is a destination hub with focused lists/details, not a Projects-folder view. My Yarn places status under the name and usage actions inside the card. Tools uses calculator input/result components and text actions such as Choose from My Yarn. Gauge choices and Size Chart categories use `SegmentedToggle`.
- Insights uses range/project filters, hero, compact stats/trend, chart, completion data, and activity fabric according to available data. Settings is divided into General, Pro, Data, and Info; backup belongs to Data. Notes has only the Notes top-bar title. PDF labels are cleaned by `PatternDisplayNames`.

`UiConsistencySourceTest` enforces exact component exception lists. Source-contract enforcement prevents certain structural regressions; it does not verify screenshot geometry or interaction on a device.

### Responsive layout, semantics, focus, and feedback

`AdaptiveLayoutSize` uses **measured host content constraints**, after navigation/insets, with width classes at 600 and 840 dp. A navigation rail is used at width ≥600 dp and height ≥480 dp; a short wide window uses the 64 dp `ShortNavigationBar`. `ContentWidthPolicy` caps Forms at 600 dp, ListDetail at 840 dp and Charts at 1,200 dp. Separating/occluding folds select one unobstructed pane, preferring top/start when areas tie. Centered titles share their content column.

`rememberCounterHeroLayout` measures the session strip, caption, number, target, buttons and supporting controls. It tries regular and compact stacked layouts, including an inline strip with a height-limited number. It can move the stitch tracker alone or all supporting controls below the hero so that Stop, the main actions and Undo can fit. The side-by-side fallback requires at least **552 dp** of content width. A candidate at least 600×840 dp uses 1.4× controls if the larger stacked layout fits. Extra stacked height is capped at 64 dp. Number fitting uses the widths of the individual displayed characters, including grouping spaces, plus a height limit where needed. [CounterHeroLayout.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterHeroLayout.kt) and [CounterWorkspaceSections.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterWorkspaceSections.kt)

Counter content tiles use two-plus-two-plus-one at narrow width and three-plus-two from 480 dp. Projects cards can use two columns from 760 dp list width; short windows move New Project to the top bar. Project-card compact mode uses width <320 dp or font scale above `FontScaleThresholds.COMPACT` (1.3); `LARGE` is 1.5. `SegmentedToggle` uses radio-button semantics, selectable grouping and minimum 48 dp targets; its shared implementation owns wrapping/grid behavior. Gallery import has a compact-window SAF fallback. These are current source contracts, not a new visual test run.

Below 480 dp of content height, the shared illustration helper caps height at the smaller of the regular height and 84 dp. It hides the illustration at that height when the font scale exceeds the compact threshold, or at any font scale below 360 dp. Short onboarding price actions can sit side by side. Short PDF viewers use 48 dp top bars and reduced bottom padding; annotation palettes are capped at Form width. [AdaptiveLayout.kt](app/src/main/java/com/finnvek/knittools/ui/layout/AdaptiveLayout.kt), [CounterHeroLayout.kt](app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterHeroLayout.kt), [FontScaleThresholds.kt](app/src/main/java/com/finnvek/knittools/ui/theme/FontScaleThresholds.kt) and screen dimension owners define the exact rules.

The five top-level destinations use icons and localized uppercase labels. Selected icons use the primary color, and selected label text uses the theme's `primaryReadable` in the tall bar, short bar and rail. Inactive content uses its semantic colors. The Material indicator uses the navigation container color. Bottom-bar labels start at 13 sp with zero added letter spacing. Measurement tries a common size in 0.5 sp steps down to 11 sp. The regular bar can distribute widths according to the measured labels. The short bar places icons inline only when the labels fit beside them. [KnitToolsBottomBar.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/KnitToolsBottomBar.kt) and [KnitToolsNavigationRail.kt](app/src/main/java/com/finnvek/knittools/ui/navigation/KnitToolsNavigationRail.kt)

Image-backed controls expose Button roles and localized descriptions; decorative image/glyph descriptions are null. `LabeledCounterImageButton` keeps the clickable action before `clearAndSetSemantics` so the combined label/Pro badge does not remove activation. Form fields use keyboard/IME and focus handling through their shared components; route changes, sheet closure, and picker outcomes are state-owned. Custom chart selection exposes next/previous actions. Gesture-based PDF editing, viewport focus after bookmark jumps, and system Back require runtime testing beyond semantics inspection.

Counter image press feedback animates in 90 ms with scale/translation (up to 1.8% shrink and 1.5 dp shift), and disabled alpha 0.62. Shared result transitions use 6 dp displacement and 200/150 ms enter/exit constants. Startup considers system animation availability. A universal custom reduced-motion/focus-ring implementation has not been established by this inspection.

Root `PreferenceAwareHapticFeedback` gates Compose/default long-press haptics using the DataStore preference; explicit counter vibration is also preference-gated. Keep-screen-awake is opt-in. The source manifest does **not** lock activity orientation. Window resize, rotation and restoration belong to the adaptive layout/navigation contracts. Splash styling is fixed by Android theme resources while app preference/theme initialization resolves; it is not evidence of an independently themed night splash.

Source-level adaptation and test availability are recorded here without treating them as fresh visual proof. Existing runtime evidence is consolidated under Testing and evidence.

Current layouts use a wrapping `FlowRow` for Continue-card count/target content, a weighted label group that keeps the Settings unit switch visible, and measured chart-axis labels that omit colliding ticks while reserving space for Today. Weekly chart semantics now have their own weekly resource rather than falling through to the monthly description. These are source-observed adaptations; no fresh rendering claim is made.

Shared `FormSheet` uses a current dismissal flag in `confirmValueChange` and blocks Back while cancellation is disabled. A pending save can therefore retain its editor and draft across attempted hide gestures. PDF page bitmap state is keyed by renderer and page, so a page transition does not publish the preceding page's retained bitmap as the new page. Bookmark viewport focus is consumed only when its target page is rendered.

The markup palette uses the shared Form-width cap. The project PDF bottom bar measures localized count and page samples against available width before choosing its layout. Highlighter axis selection lives with tool style controls. Reading-guide accessibility actions are shared via `PatternReadingGuideAccessibility.kt`. [PatternAnnotationToolbar.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationToolbar.kt) and [PatternReadingGuideAccessibility.kt](app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternReadingGuideAccessibility.kt)

**Project-specific validation policy:** the previously completed 320 dp, 200% font, combined and TalkBack checks must not be repeated without the user's explicit request for those checks. This documentation pass inspected source and existing evidence only.

### Screen composition and interaction reference

| Screen family | Implemented hierarchy and controls | State / adaptation details |
| --- | --- | --- |
| Onboarding | Welcome → Craft → Needs → Counter → Toolbox → Project → Ready → Price | Persisted draft and transactional creation receipt; shared illustrations/forms/price sections; explicit free exit |
| Projects | Folder title selector, Continue hero, active/completed sections, tonal `ProjectCard` list/grid, New Project image pill and optional backup notice | SQL ordering, measured grid/add placement and selection use the same project rows. Backup visibility uses the unfiltered project set |
| Project overview | Transparent top bar, latest photo or 96 dp fabric placeholder, name/status, Continue card, hairline sections | Photo hero 210 dp; project name is not uppercased; menu owns lifecycle/manage actions |
| Counter | Session strip, fitted main count, image plus/minus, Undo and central ×N step editor, Next step and an optional primary PDF shortcut. Supporting controls can move below the hero | Count feedback stays with the hero. Extra counters precede Next step and the five content tiles |
| Saved Pattern detail | Name/designer, one primary open action, source and project sections, edit/delete overflow | PDF, web and retained Ravelry data choose actions according to actual file/source state |
| Yarn detail | Fitted photo preview or Add action, separate Change action, name, status segments, large quantity with steppers, hairline information sections | Title appears after name scrolls away; imported weight text remains editable |
| Library / Tools | Accent-title `HubListItem` cards; Library separates My Collection and Reference | Tools has five current entries; its historical `HomeScreen` name is not the app's start route |
| Calculator | `ToolScreenScaffold`, grouped `ToolInputCard`, labeled fields and segmented options, result or `ResultPlaceholder` | Scrollable content, localized inputs/results; Copy is explicit clipboard output |
| Insights | Range in app-bar title, right-aligned project pill, time, conditional row total and minutes per row, trend, day/week/month chart, completions and fabric as applicable | Empty sections omitted; single-project view omits redundant mix and links to Session History |
| Settings | General → Pro → Data → Info → Privacy, with an app version below the privacy summary | Restore shows its operation state. Privacy shows a loading indicator until the choices are readable, then presents two independent switches |
| PDF | Reading mode shows the document title and dedicated guide button. Mark up switches toolbar/title and exposes annotation history. Overflow owns document/layer actions. | The project bottom bar retains counting, page and bookmark actions. Document and page identity bind rendering and markup. [Reader controls](#pdf-reading-annotations-and-creation) |

Project glyphs cover the five counter content tiles and overview links; shared cross-stitch empty states accompany Photos. Fabric distinguishes knitting V stitches, crochet strands and neutral twisted yarn. Image placeholders do not infer a photographed yarn's real color. `RemotePatternImage` is reserved for validated HTTPS thumbnails and removes failed images from layout.

My Yarn and the shared yarn picker use `YarnCard.displayName`. It trims parts and avoids repeating a brand already present as the name or its case-insensitive prefix followed by a space. It falls back to a localized card label when both parts are empty. Denser cross-stitch glyphs scale their own coordinate grid inside the shared icon bounds. [YarnCard.kt](app/src/main/java/com/finnvek/knittools/domain/model/YarnCard.kt) and [CrossStitchIcon.kt](app/src/main/java/com/finnvek/knittools/ui/components/CrossStitchIcon.kt)

Form focus is explicitly managed where the workflow needs it. The shared web editor requests the missing title first for a prefilled shared URL, moves through title/URL/designer fields using FocusRequesters/IME actions, and validates before save. Recovery dialog headings request focus. Bookmark jumps publish a one-shot request that waits for the rendered page before moving viewport focus. These code mechanisms do not establish successful spoken TalkBack traversal.

Animation source includes navigation fades (150 ms exit; 100 ms entry after 150 ms delay), result transitions, counter press feedback, expanding reference rows and the splash reveal. Splash exit is 760 ms with reveal/fade constants and bypasses animation when platform animators are disabled. No comprehensive per-feature reduced-motion audit ran.

Keyboard behavior is primarily Compose field/IME and focus behavior. There is no documented desktop-style command palette or global hardware-key shortcut map. Adaptive source and test scenarios exist for short/wide/tablet/fold constraints; only actual executions establish behavior on a particular device/window/IME configuration.

## Architecture and lifetime

### Layers and canonical ownership

| Layer | Responsibility and boundaries |
| --- | --- |
| `domain/model`, `domain/calculator` | Domain rules, typed values, pure arithmetic/geometry/timing/validation; no composable persistence |
| `data/local` | Room entities/DAOs/migrations/constraints and transaction adapter |
| `data/datastore`, `data/storage`, `data/time`, `data/remote`, `data/backup` | Preferences, framework/file/provider access, clock anchors, website PDF download, bounded archive infrastructure |
| `repository` | Storage-to-domain seam; transactional writes, coherent observation, entitlement/data validation, cleanup ownership |
| `ui/screens`, `ui/components`, `ui/navigation`, `ui/theme` | ViewModels, state collection, rendering, navigation, shared visual contracts |
| `di` | Hilt database/analytics/dispatcher bindings |
| `billing`, `pro`, `widget` | Play connection/purchases, trial/feature state, Glance state/actions through repository semantics |

The app is Hilt-based, single-activity, Compose/Material 3, with Room, Preferences DataStore, Flow, and ViewModels. Compose observes state; repositories write DAOs. Avoid business rules in composables, direct UI DAO writes, a second PDF renderer, ad-hoc yarn CSV, or duplicate counter/date/annotation formatting logic.

### Startup and activity lifetime

[App.kt](app/src/main/java/com/finnvek/knittools/App.kt) initializes variant-specific diagnostics, release consent-aware analytics, billing/Pro, and application-owned cleanup. Stored app language applies asynchronously from the application scope, never through startup `runBlocking`. Backup-journal recovery precedes yarn-photo pruning and the reference-aware staged-PDF pass. Stale pattern-capture cleanup runs separately on IO. Debug `DemoDataSeeder` is a facade to `DebugDemoDataSeeder`, which performs one transaction and reuses repository writers; release is a no-op.

Billing/Pro initial state and widget refresh are asynchronous; widget refresh after readiness is best effort. Startup cleanup catches ordinary failures while preserving cancellation. Android `onTerminate` is not a reliable process-death cleanup mechanism. Main Activity resolves preferences/theme, splash, single-top intents, per-app locales, keep-awake and navigation; lifecycle callbacks do not persist completed work sessions.

MainActivity distinguishes same-process Activity recreation through the retained non-configuration instance. Such recreation receives no new splash window, so its splash gate starts resolved. A cold start or process restoration has no retained instance and still waits for the real splash exit callback. Startup reporting and passive trial notices share this gate; a saved-state Boolean must not bypass the actual splash after process death.

### Coroutines, Flow, state restoration, and concurrency

[DispatchersModule.kt](app/src/main/java/com/finnvek/knittools/di/DispatchersModule.kt) provides `@IoDispatcher` for boundary-crossing blocking work and `@ApplicationScope` with `SupervisorJob` and Main dispatcher. `AppDispatchers.Main` resolves `Dispatchers.Main.immediate` on access, so a newly created scope uses the main dispatcher installed for the current test. Billing/Pro own their process-lifetime state scopes. ViewModels use `viewModelScope` for screen work; application scope is reserved for final persistence/cleanup that must outlive the ViewModel, with injected IO still selected for blocking operations.

UI-facing Room flows apply `retryOnRepositoryReadFailure` **after mapping**. The retry boundary preserves cancellation and caps backoff; a read or mapper failure cannot permanently terminate state sharing. Loading is represented explicitly where empty defaults would be misleading. Typed operation results distinguish validation/stale/missing/entitlement/storage failures; expected rejection is not an invented success.

`SavedStateHandle` owns transient/restorable selection/drafts such as folder filters, Gauge numeric canonical state, pending imports and share requests. `rememberSaveable` handles appropriate presentation state, such as Library guides. Room owns project/session/document truth. Persistable provider permission is not permanent app-owned storage: transient selected images/PDFs must be copied where required.

Selected project and document changes use context/generation guards so delayed work cannot write the new selection using old draft data. Session actions use tokens; metadata attachment uses expected IDs; usage updates use revision checks. Mutexes coordinate pending PDF import, file-reference/restore operations and yarn-photo changes. These locks serve different boundaries; they are not a substitute for Room transactions.

[DatabaseTransactionRunner.kt](app/src/main/java/com/finnvek/knittools/data/local/DatabaseTransactionRunner.kt) coordinates multi-DAO repository mutations. Main counter/history/link/session/reading writes, bidirectional yarn links, document ownership, project admission, completion events, and replacement restore each keep their stated atomic boundary. File operations cannot join a SQLite transaction: cleanup inputs are captured first, database mutation commits first, then unused files are deleted best effort.

**Database failure or pre-commit cancellation leaves files intact**. A post-commit cleanup failure may leave an orphan but must not present the committed deletion as rolled back. `SavedPatternRepository.deleteLocalPatternFileIfUnused` is the shared-PDF deletion gate, coordinated with file-reference operations. Backup provider worker ownership and cancellation have additional limits described in the backup section.

### Canonical call chains

| User trigger | UI / asynchronous owner | Canonical mutation boundary | Durable outcome |
| --- | --- | --- | --- |
| Main +/−/Reset/Undo | `ProjectContentHost` → `CounterViewModel` | `CounterRepository.applyMainCounterChange` | Count/history, linked deltas, stitch reset, active-session checkpoint, active-document follow |
| Save or complete Next step | `NextStepSheet` → `CounterViewModel.submitNextStep` | `CounterRepository.saveNextStep` or `completeNextStep` → `CounterProjectDao.updateNextStep` | Only the matching project's `nextStep` changes when the stored value still matches the editor's original value |
| Check and correct count | `CountRecoveryScreen` → `CountRecoveryViewModel` | `observeCountRecovery` → `correctMainCounter` or `undoCountCorrection` | Compare a fresh photo, project and history snapshot, change linked counters atomically and refresh widgets after commit |
| Save main step (×1/×2/×5/custom) | `MainCounterStepSheet` → `CounterViewModel.setStepSize`, `viewModelScope` job/result callback | `updateProjectStepSize` → transaction → `CounterProjectDao.updateStepSize` | Existing project `stepSize` and `updatedAt` only; no count/history/session mutation |
| Widget +/− | `CounterWidgetActions` and Hilt `WidgetEntryPoint` | `applyWidgetCountChange` → main mutation | Same semantics followed by best-effort widget state refresh |
| Open counter from widget | `WidgetCounterLaunchActivity` → `MainActivity` → `CounterDestination` | Issue and consume launch ID, then load the requested project | Single-use persisted launch ID and validated entry selection; opening does not change the project count |
| New project | `ProjectCreationActions` / list VM | `createProject` transaction | Durable receipt, project and optional folder assignment share a transaction. Replayed submissions resolve the receipt before checking the current cap |
| Stop / resolve recovery | Counter's session state/actions | Token-guarded `CounterRepository` session methods | Final session plus singleton deletion, or reviewed continuation |
| Complete / reopen | Project actions/list VM | Lifecycle transaction and current completion generation | Completion event appended; reopening preserves events |
| Attach PDF | Incoming/picker/reader VM | Storage preflight then Counter/Document repository transaction | Saved pattern/document/layer/metadata coherence |
| Attach web metadata | Editor / attachment VM | Expected-ID `attachSavedPatternMetadata` | Metadata link only; PDFs preserved |
| Change yarn link | Counter or yarn VM | `YarnCardRepository.updateLinkedProjectId` | Card soft link plus project CSV stay reciprocal |
| Edit project yarn note | Editor coroutine → `CounterViewModel.editProjectYarnNote`, injected IO | `ProjectYarnNoteRepository.edit` → transaction → `ProjectYarnNoteDao.update` | Existing row only; editable-field conflict detection, current Library link and usage relationships preserved |
| Save project yarn note to Library | Yarn sheet VM | `ProjectYarnNoteRepository.saveToMyYarn` | Note retained, card created/reused, existing usage identity bound once |
| Edit project amounts | `ProjectYarnUsageViewModel` | Revision-checked usage repository transaction | Canonical nullable meter amounts; no stash/counter/session side effect |
| Replace yarn photo | `YarnCardViewModel` | Photo mutex, bounded copy, repository URI swap | Old bytes removed after successful persistence |
| Draw / edit annotation | `PatternAnnotationViewModel` | Context-bound repository command at gesture end | Versioned payload in owning layer; pointer stream remains memory |
| Undo Clear Page | `PatternAnnotationViewModel` → inverse command from `PatternAnnotationCommand.ClearPage` | `PatternAnnotationRepository.clearPage` and transactional DAO deletion | Undo input reflects the actual committed rows removed from the editable page |
| Restore backup | `BackupViewModel` | Revalidated shadow import, fresh files/IDs, live Room transaction | All content replaced; journal recovers cleanup after interruption |

### State lifetime and recovery ownership

| State | Owner | Survives / does not imply |
| --- | --- | --- |
| Counts, notes, relationships, completed sessions/events | Room | Durable after committed writes; UI state is not an alternate persistence source |
| Active session and recovery decisions | Singleton Room row and stable tokens | Background/process recreation via anchors; no background ticking requirement |
| Selected project | Projects-scoped Counter VM and the Counter entry's saved project ID | Overview and related destinations share state. Counter entry selection is revalidated before rendering |
| Main step / step-editor draft | Room `counter_projects.stepSize` / project-keyed sheet `rememberSaveable` | Saved value is durable per project; draft is separate, busy/error/job are transient, sheet disposal cancels its save job |
| Selected document / bookmarks | Reader VM and per-document Room state | Stale relation/owner is rejected; a label/order change does not change annotation identity |
| Folder filter | List VM `SavedStateHandle` | Restoration only after a real snapshot validates the ID; not a global preference |
| Gauge draft | Route VM `SavedStateHandle` | Raw text plus canonical values; no automatic project or preference writes |
| Notes draft and merge base | Editor saved state, project-scoped draft file and Room | Short drafts fit inline. Long drafts use a private file. Final-save recovery can apply a bounded patch to a matching Room note. |
| Image/PDF draft | Import VM saved state and validated private staging files | A lost/invalid file cannot be restored merely because a URI string survived |
| Incoming PDF intent consumption | Activity-owned incoming-PDF ViewModel plus Activity saved-state flag | Retained through rotation; completed handling survives saved-state restoration, while an interrupted receive remains retryable and a new intent resets consumption |
| Library reading guides | `rememberSaveable(patternUri)` | Presentation restoration; no project/document schema row created |
| Play price and ownership | Billing client quote in memory, `billing_ownership` DataStore, and Play ownership query | The quote expires independently. The last confirmed purchase can bridge a cold start. A successful ownership query replaces the cached value. Manual project backup excludes both. |
| Website login | WebView cookies/storage | Website session retained locally; not native OAuth or app identity |
| Restore preview approval | Selection-owned VM memory | Process recreation does not recreate approval to replace content |
| Onboarding draft / committed receipt | `onboarding_state` DataStore / Room `onboarding_projects` | Restores the journey; transactional receipt prevents duplicate project creation after interrupted draft persistence |
| Contextual notices | `OnboardingStateRepository` and the current surface | First-use date, export and dismissal facts persist. Project membership and reader readiness come from the current screen state |
| Trial-start sheet | `TrialJourneyCoordinator` plus Activity saved state | Pending/origin survive recreation; choosing an action does not consume the journey |
| Browser history / renderer | Request-keyed `RavelryBrowserState` Saver | Bounded safe history or fallback crosses recreation; live WebView is destroyed, not retained |

Application `onTerminate` is not guaranteed on Android process death. Durable correctness must come from committed data and explicit recovery, not a teardown callback. Temporary UI scopes can cancel; token/revision/generation guards prevent their late results from mutating a different current entity.

Expected validation/missing/stale/feature failures use typed result models. Read failures may retry after mapping; writes are not universally blindly retried. Some final cleanup/flush paths deliberately suppress ordinary errors and can leave an orphan or unsaved draft. Describe the owning path's result rather than promising every failure is visible or every operation automatically recovers.

## Persistence reference

### Room ownership and constraints

[KnitToolsDatabase.kt](app/src/main/java/com/finnvek/knittools/data/local/KnitToolsDatabase.kt) declares schema 35 and 21 entities. [DatabaseModule.kt](app/src/main/java/com/finnvek/knittools/di/DatabaseModule.kt) opens `knittools.db`, registers every manual migration plus Room auto-migrations, and installs constraints. Destructive fallback is not configured. Exported JSON schemas 1–35 are available in [app/schemas/com.finnvek.knittools.data.local.KnitToolsDatabase](app/schemas/com.finnvek.knittools.data.local.KnitToolsDatabase). Version 33's identity hash is `114d7b83706cbe1f281aa45af661d560`. Schema 29 adds `project_creation_receipts` (`MIGRATION_28_29`). Schema 30 allows a missing designer on saved patterns and clears localized placeholders from imported PDF rows. Schema 31 adds nullable counter units to active and saved sessions. Schema 32 adds the optional project `nextStep`. Schema 33 adds the counter history boundary captured with a progress photo.

| Table | Entity / DAO | Canonical writer / meaning |
| --- | --- | --- |
| `counter_projects` | `CounterProjectEntity` / `CounterProjectDao` | `CounterRepository`; project lifecycle, main/secondary/stitch counts, notes, compatibility reader fields |
| `counter_history` | `CounterHistoryEntity` / `CounterProjectDao` | Main-counter transaction and validated Undo |
| `yarn_cards` | `YarnCardEntity` / `YarnCardDao` | `YarnCardRepository`; stash metadata/quantity, photo and reciprocal links |
| `measurement_cards` | `MeasurementCardEntity` / `MeasurementCardDao` | `MeasurementCardRepository` stores local measurements independently of projects |
| `sessions` | `SessionEntity` / `SessionDao` | `CounterRepository`; completed exact session records |
| `active_sessions` | `ActiveSessionEntity` / `SessionDao` | `CounterRepository`; one active session, timing/recovery/token anchors |
| `row_reminders` | `RowReminderEntity` / `RowReminderDao` | `ReminderRepository`; project in-app reminders |
| `progress_photos` | `ProgressPhotoEntity` / `ProgressPhotoDao` | `ProgressPhotoRepository`; project image records |
| `project_counters` | `ProjectCounterEntity` / `ProjectCounterDao` | `ProjectCounterRepository`, canonical main transaction for derived/linked updates |
| `project_yarn_notes` | `ProjectYarnNoteEntity` / `ProjectYarnNoteDao` | `ProjectYarnNoteRepository`; lightweight project yarn metadata |
| `saved_patterns` | `SavedPatternEntity` / `SavedPatternDao` | `SavedPatternRepository`; Library source metadata and local PDF references |
| `pattern_annotation_layers` | `PatternAnnotationLayerEntity` / `PatternAnnotationLayerDao` | `PatternAnnotationLayerRepository`, transactional attachment |
| `pattern_annotations` | `PatternAnnotationEntity` / `PatternAnnotationDao` | `PatternAnnotationRepository`; bounded versioned normalized payloads |
| `pattern_bookmarks` | `PatternBookmarkEntity` / `PatternBookmarkDao` | `PatternBookmarkRepository`; project/document-key reading positions |
| `project_documents` | `ProjectDocumentEntity` / `ProjectDocumentDao` | `ProjectDocumentRepository`; project PDF relation and reader-state authority |
| `project_folders` | `ProjectFolderEntity` / `ProjectFolderDao` | `ProjectFolderRepository`; metadata organization |
| `project_folder_assignments` | `ProjectFolderAssignmentEntity` / `ProjectFolderDao` | Folder repository / transactional project creation |
| `project_yarn_usage` | `ProjectYarnUsageEntity` / `ProjectYarnUsageDao` | `ProjectYarnUsageRepository`; canonical independent meter amounts |
| `project_completions` | `ProjectCompletionEntity` / `CounterProjectDao` | `CounterRepository`; every completion transition |
| `onboarding_projects` | `OnboardingProjectEntity` / `CounterProjectDao` | `CounterRepository.createOnboardingProject`; idempotent draft receipt |
| `project_creation_receipts` | `ProjectCreationReceiptEntity` / `CounterProjectDao` | `CounterRepository.createProject` records ordinary project creation attempts for safe retries |

The table dictionary below reproduces column affinity, nullability, default, key, index, and FK metadata from the current exported schema. Kotlin booleans/enums/timestamps can use INTEGER/TEXT storage; affinity alone does not replace domain validation. Auto-generated primary IDs are distinct from the active-session singleton or project-keyed folder assignment.

**Additional installed constraints not fully expressed by the schema JSON:**

- `ActiveSessionSchemaConstraints` insert/update triggers require singleton ID 1; project deletion cascades its active row.
- Annotation layers require exactly one owner (project XOR saved pattern); owner+document-key uniqueness and triggers restrict a project to at most one active layer. Layer deletion cascades annotations.
- `ProjectDocumentSchemaConstraints` prevents multiple primary documents. Repositories maintain the stronger invariant: exactly one primary if the project document set is nonempty.
- Folder assignments are keyed by project ID; folder deletion cascades assignments, leaving projects unfiled. Name uniqueness is stored in `normalizedName` and enforced by a unique index.
- Usage source indexes are unique per project/card and project/note; both nullable source FKs use `SET NULL`, so deleting source metadata preserves usage. Repository identity additionally coalesces a note and its saved card.

Project `linkedPatternId`, yarn `linkedProjectId`, project yarn-ID CSV, and note `savedYarnCardId` include soft relationships that must be maintained by repository transactions. Do not assume every non-null ID has an FK. Saved-pattern indexes for Ravelry/URLs/PDF are lookup indexes, not a comprehensive SQL uniqueness policy.

`RecoverableOpenHelper` opens the newest contiguous database generation through `PreservingSQLiteOpenHelperFactory`. A missing database can be initialized normally. An existing zero-byte database counts as a failed first open. On an initial failure for an existing file, the helper remembers the failure and keeps the file and SQLite sidecars together. The startup recovery screen offers Retry and restoration from a selected backup. [Cold-start recovery](#cold-start-recovery-from-a-backup)

Default document reader state is page 0, null mapping, horizontal disabled/Y 0.5/follow true, vertical disabled/X 0.5. Canonical document state supersedes retained project columns. Stable document keys, not a mutable file label or relation order, bind annotation/bookmark ownership.

### Complete table dictionary

#### counter_projects

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `name` | TEXT | No | — |
| `count` | INTEGER | No | — |
| `craftType` | TEXT | No | `'KNITTING'` |
| `mainCounterLabelType` | TEXT | No | `'ROWS'` |
| `mainCounterCustomLabel` | TEXT | Yes | `NULL` |
| `readingLineEnabled` | INTEGER | No | `0` |
| `readingLineYFraction` | REAL | No | `0.5` |
| `readingLineFollowCurrentRow` | INTEGER | No | `1` |
| `verticalReadingGuideEnabled` | INTEGER | No | `0` |
| `verticalReadingGuideXFraction` | REAL | No | `0.5` |
| `secondaryCount` | INTEGER | No | — |
| `secondaryCounterUsed` | INTEGER | No | `0` |
| `stepSize` | INTEGER | No | — |
| `notes` | TEXT | No | — |
| `notesCreated` | INTEGER | No | `0` |
| `createdAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |
| `sectionName` | TEXT | Yes | `NULL` |
| `stitchCount` | INTEGER | Yes | `NULL` |
| `isCompleted` | INTEGER | No | `0` |
| `totalRows` | INTEGER | Yes | `NULL` |
| `completedAt` | INTEGER | Yes | `NULL` |
| `yarnCardIds` | TEXT | No | `''` |
| `linkedPatternId` | INTEGER | Yes | `NULL` |
| `patternUri` | TEXT | Yes | `NULL` |
| `patternName` | TEXT | Yes | `NULL` |
| `currentPatternPage` | INTEGER | No | `0` |
| `patternRowMapping` | TEXT | Yes | `NULL` |
| `stitchTrackingEnabled` | INTEGER | No | `0` |
| `currentStitch` | INTEGER | No | `0` |
| `targetRows` | INTEGER | Yes | `NULL` |
| `nextStep` | TEXT | Yes | — |
| `mainCounterName` | TEXT | Yes | — |

Indexes: `index_counter_projects_linkedPatternId` (`linkedPatternId`).

Foreign keys: none declared.

#### counter_history

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `action` | TEXT | No | — |
| `previousValue` | INTEGER | No | — |
| `newValue` | INTEGER | No | — |
| `timestamp` | INTEGER | No | — |
| `linkedCounterDeltasJson` | TEXT | Yes | — |
| `sessionUndoJson` | TEXT | Yes | — |

Indexes: `index_counter_history_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### yarn_cards

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `brand` | TEXT | No | — |
| `yarnName` | TEXT | No | — |
| `fiberContent` | TEXT | No | — |
| `weightGrams` | TEXT | No | — |
| `lengthMeters` | TEXT | No | — |
| `needleSize` | TEXT | No | — |
| `gaugeInfo` | TEXT | No | — |
| `colorName` | TEXT | No | — |
| `colorNumber` | TEXT | No | — |
| `dyeLot` | TEXT | No | — |
| `weightCategory` | TEXT | No | — |
| `careSymbols` | INTEGER | No | — |
| `photoUri` | TEXT | No | — |
| `createdAt` | INTEGER | No | — |
| `quantityInStash` | INTEGER | No | `1` |
| `status` | TEXT | No | `'IN_STASH'` |
| `linkedProjectId` | INTEGER | Yes | `NULL` |

Indexes: `index_yarn_cards_linkedProjectId` (`linkedProjectId`).

Foreign keys: none declared.

#### sessions

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `startedAt` | INTEGER | No | — |
| `endedAt` | INTEGER | No | — |
| `startRow` | INTEGER | No | — |
| `endRow` | INTEGER | No | — |
| `durationMinutes` | INTEGER | No | — |
| `durationSeconds` | INTEGER | No | `0` |
| `rowsWorked` | INTEGER | No | `0` |
| `zoneId` | TEXT | Yes | — |
| `counterUnit` | TEXT | Yes | — |

Indexes: `index_sessions_projectId` (`projectId`); `index_sessions_startedAt` (`startedAt`); `index_sessions_endedAt_startedAt` (`endedAt`, `startedAt`); `index_sessions_projectId_endedAt_startedAt` (`projectId`, `endedAt`, `startedAt`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### active_sessions

Primary key: `singletonId`.

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `singletonId` | INTEGER | No | — |
| `sessionToken` | TEXT | No | — |
| `projectId` | INTEGER | No | — |
| `startedAtWallMillis` | INTEGER | No | — |
| `startZoneId` | TEXT | No | — |
| `startRow` | INTEGER | No | — |
| `lastObservedRow` | INTEGER | No | — |
| `trustedLastObservedRow` | INTEGER | No | — |
| `trustedRowsWorked` | INTEGER | No | — |
| `pendingRowsWorked` | INTEGER | No | — |
| `reviewedRowsWorked` | INTEGER | No | — |
| `reviewedLastObservedRow` | INTEGER | No | — |
| `unreviewedRowsWorked` | INTEGER | No | — |
| `checkpointedDurationSeconds` | INTEGER | No | — |
| `reviewedDurationBaselineSeconds` | INTEGER | No | — |
| `segmentStartedAtWallMillis` | INTEGER | No | — |
| `segmentStartedElapsedRealtimeMillis` | INTEGER | No | — |
| `bootCount` | INTEGER | Yes | — |
| `recoveryReason` | TEXT | Yes | — |
| `recoveryIntervalToken` | TEXT | Yes | — |
| `recoverySuggestedDurationSeconds` | INTEGER | Yes | — |
| `recoveryPromptShown` | INTEGER | No | — |
| `updatedAtWallMillis` | INTEGER | No | — |
| `counterUnit` | TEXT | Yes | — |

Indexes: `index_active_sessions_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### row_reminders

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `targetRow` | INTEGER | No | — |
| `repeatInterval` | INTEGER | Yes | — |
| `message` | TEXT | No | — |
| `isCompleted` | INTEGER | No | — |
| `createdAt` | INTEGER | No | — |

Indexes: `index_row_reminders_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### progress_photos

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `photoUri` | TEXT | No | — |
| `rowNumber` | INTEGER | No | — |
| `note` | TEXT | Yes | — |
| `createdAt` | INTEGER | No | — |
| `historyIdAtCapture` | INTEGER | Yes | — |

Indexes: `index_progress_photos_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### project_counters

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `name` | TEXT | No | — |
| `count` | INTEGER | No | — |
| `stepSize` | INTEGER | No | — |
| `repeatAt` | INTEGER | Yes | — |
| `sortOrder` | INTEGER | No | — |
| `createdAt` | INTEGER | No | — |
| `counterType` | TEXT | No | `'COUNT_UP'` |
| `startingStitches` | INTEGER | Yes | `NULL` |
| `stitchChange` | INTEGER | Yes | `NULL` |
| `shapeEveryN` | INTEGER | Yes | `NULL` |
| `repeatStartRow` | INTEGER | Yes | `NULL` |
| `repeatEndRow` | INTEGER | Yes | `NULL` |
| `totalRepeats` | INTEGER | Yes | `NULL` |
| `currentRepeat` | INTEGER | Yes | `NULL` |
| `linkedToMainCounter` | INTEGER | No | `0` |
| `target` | INTEGER | Yes | — |
| `unitType` | TEXT | Yes | — |
| `customUnit` | TEXT | Yes | — |

Indexes: `index_project_counters_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### project_yarn_notes

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `name` | TEXT | No | — |
| `description` | TEXT | No | — |
| `quantity` | INTEGER | No | `1` |
| `notes` | TEXT | No | — |
| `savedYarnCardId` | INTEGER | Yes | `NULL` |
| `createdAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |

Indexes: `index_project_yarn_notes_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### saved_patterns

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `source` | TEXT | No | — |
| `ravelryPatternId` | INTEGER | Yes | — |
| `name` | TEXT | No | — |
| `designerName` | TEXT | Yes | — |
| `thumbnailUrl` | TEXT | Yes | — |
| `difficulty` | REAL | Yes | — |
| `gaugeStitches` | REAL | Yes | — |
| `gaugeRows` | REAL | Yes | — |
| `needleSize` | TEXT | Yes | — |
| `yarnWeight` | TEXT | Yes | — |
| `yardage` | INTEGER | Yes | — |
| `availability` | TEXT | No | — |
| `originalUrl` | TEXT | No | — |
| `canonicalUrl` | TEXT | No | — |
| `localPdfUri` | TEXT | Yes | — |
| `isAvailableOffline` | INTEGER | No | — |
| `savedAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |
| `lastSyncedAt` | INTEGER | Yes | — |

Indexes: `index_saved_patterns_ravelryPatternId` (`ravelryPatternId`); `index_saved_patterns_canonicalUrl` (`canonicalUrl`); `index_saved_patterns_originalUrl` (`originalUrl`); `index_saved_patterns_localPdfUri` (`localPdfUri`).

Foreign keys: none declared.

#### pattern_annotation_layers

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | Yes | — |
| `savedPatternId` | INTEGER | Yes | — |
| `documentKey` | TEXT | No | — |
| `isActive` | INTEGER | No | — |
| `createdAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |

Indexes: `index_pattern_annotation_layers_projectId_documentKey` (`projectId`, `documentKey`; unique); `index_pattern_annotation_layers_savedPatternId_documentKey` (`savedPatternId`, `documentKey`; unique).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION; `savedPatternId` → `saved_patterns` (`id`), delete CASCADE, update NO ACTION.

#### pattern_annotations

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `layerId` | INTEGER | No | — |
| `page` | INTEGER | No | — |
| `kind` | TEXT | No | — |
| `payloadVersion` | INTEGER | No | — |
| `payloadJson` | TEXT | No | — |
| `zIndex` | INTEGER | No | — |
| `createdAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |

Indexes: `index_pattern_annotations_layerId_page_zIndex` (`layerId`, `page`, `zIndex`).

Foreign keys: `layerId` → `pattern_annotation_layers` (`id`), delete CASCADE, update NO ACTION.

#### pattern_bookmarks

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `documentKey` | TEXT | No | — |
| `name` | TEXT | No | — |
| `pageIndex` | INTEGER | No | — |
| `yFraction` | REAL | No | — |
| `createdAt` | INTEGER | No | — |

Indexes: `index_pattern_bookmarks_project_document_position` (`projectId`, `documentKey`, `pageIndex`, `yFraction`, `createdAt`, `id`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### project_documents

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `savedPatternId` | INTEGER | Yes | — |
| `documentKey` | TEXT | No | — |
| `label` | TEXT | No | — |
| `localPdfUri` | TEXT | No | — |
| `sortOrder` | INTEGER | No | — |
| `isPrimary` | INTEGER | No | — |
| `currentPage` | INTEGER | No | — |
| `rowMapping` | TEXT | Yes | — |
| `readingLineEnabled` | INTEGER | No | — |
| `readingLineYFraction` | REAL | No | — |
| `readingLineFollowCurrentRow` | INTEGER | No | — |
| `verticalReadingGuideEnabled` | INTEGER | No | — |
| `verticalReadingGuideXFraction` | REAL | No | — |
| `createdAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |

Indexes: `index_project_documents_project_order` (`projectId`, `sortOrder`, `id`); `index_project_documents_project_primary` (`projectId`, `isPrimary`); `index_project_documents_project_key` (`projectId`, `documentKey`; unique); `index_project_documents_project_uri` (`projectId`, `localPdfUri`; unique); `index_project_documents_project_saved_pattern` (`projectId`, `savedPatternId`; unique); `index_project_documents_savedPatternId` (`savedPatternId`); `index_project_documents_localPdfUri` (`localPdfUri`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION; `savedPatternId` → `saved_patterns` (`id`), delete SET NULL, update NO ACTION.

#### project_folders

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `name` | TEXT | No | — |
| `normalizedName` | TEXT | No | — |
| `sortOrder` | INTEGER | No | — |

Indexes: `index_project_folders_normalizedName` (`normalizedName`; unique).

Foreign keys: none declared.

#### project_folder_assignments

Primary key: `projectId`.

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `projectId` | INTEGER | No | — |
| `folderId` | INTEGER | No | — |

Indexes: `index_project_folder_assignments_folderId` (`folderId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION; `folderId` → `project_folders` (`id`), delete CASCADE, update NO ACTION.

#### project_yarn_usage

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `yarnCardId` | INTEGER | Yes | — |
| `projectYarnNoteId` | INTEGER | Yes | — |
| `sourceNameSnapshot` | TEXT | No | — |
| `plannedMeters` | REAL | Yes | — |
| `allocatedMeters` | REAL | Yes | — |
| `usedMeters` | REAL | Yes | — |
| `metersPerSkein` | REAL | Yes | — |
| `gramsPerSkein` | REAL | Yes | — |
| `createdAt` | INTEGER | No | — |
| `updatedAt` | INTEGER | No | — |

Indexes: `index_project_yarn_usage_projectId_yarnCardId` (`projectId`, `yarnCardId`; unique); `index_project_yarn_usage_projectId_projectYarnNoteId` (`projectId`, `projectYarnNoteId`; unique); `index_project_yarn_usage_yarnCardId` (`yarnCardId`); `index_project_yarn_usage_projectYarnNoteId` (`projectYarnNoteId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION; `yarnCardId` → `yarn_cards` (`id`), delete SET NULL, update NO ACTION; `projectYarnNoteId` → `project_yarn_notes` (`id`), delete SET NULL, update NO ACTION.

#### project_completions

Primary key: `id` (auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `projectId` | INTEGER | No | — |
| `completedAt` | INTEGER | No | — |
| `zoneId` | TEXT | Yes | — |

Indexes: `index_project_completions_projectId` (`projectId`).

Foreign keys: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION.

#### onboarding_projects

Primary key: `draftId` (not auto-generated).

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `draftId` | TEXT | No | — |
| `projectId` | INTEGER | No | — |

Unique index: `index_onboarding_projects_projectId` (`projectId`).

Foreign key: `projectId` → `counter_projects` (`id`), delete CASCADE, update NO ACTION. The draft receipt prevents duplicate project creation after retry and is excluded from logical backups.

#### project_creation_receipts

Primary key is `attemptId` (TEXT). The unique `index_project_creation_receipts_projectId` covers `projectId`, which references `counter_projects.id` with delete CASCADE and update NO ACTION.

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `attemptId` | TEXT | No | — |
| `projectId` | INTEGER | No | — |
| `wasFirstProject` | INTEGER | No | — |

`CounterRepository.createProject` stores the receipt in the same transaction as the project and any folder assignment. Retrying the same attempt returns the recorded result before the project limit is checked. Receipts are installation-local and excluded from backups.

#### measurement_cards

Each card has an auto-generated integer primary key and a validated JSON payload.

| Column | SQLite affinity | Nullable | SQL default |
| --- | --- | --- | --- |
| `id` | INTEGER | No | — |
| `cardJson` | TEXT | No | — |

### Migration chain

Room exports every version 1–35. Versions 1→2 and 2→3 use declared auto-migrations; subsequent migrations are explicitly registered. Schema snapshots, migration implementation, constraint callbacks, and migration tests must change together for new persistent state.

| Transition | Implemented change / preservation boundary |
| --- | --- |
| 1→2 | Adds yarn cards |
| 2→3 | Adds project section/stitch/completion/yarn fields and completed sessions |
| 3→4 | Adds reminders, progress photos, and additional counters |
| 4→5 | Adds Saved Patterns and project linked-pattern field |
| 5→6 | Adds stash quantity/status/project linkage and shaping/repeating counter fields/backfill |
| 6→7 | Adds legacy PDF/reader/stitch/repeat-section and annotation state |
| 7→8 | Adds project target rows |
| 8→9 | Adds session-start index |
| 9→10 | Adds exact session seconds/rows with guarded legacy backfill |
| 10→11 | Adds session time/project query indexes |
| 11→12 | Adds project yarn notes |
| 12→13 | Adds craft/main-label/reading-line and linked extra-counter fields |
| 13→14 | Rebuilds saved-pattern source, URL, and local-PDF metadata while preserving IDs |
| 14→15 | Adds soft-link lookup indexes |
| 15→16 | Adds nullable session zone ID |
| 16→17 | Adds annotation layers/rows and migrates legacy payloads; stable keys such as `saved:<id>:v1` or `legacy-project:<id>` |
| 17→18 | Adds monotonic secondary-counter/notes-used flags; old projects marked used, new defaults false |
| 18→19 | Replaces boolean pattern availability with `free`/`paid`/`unknown`; legacy true→free, false→unknown; rebuild preserves layer/annotation ownership |
| 19→20 | Adds bookmarks, reading-line follow flag, and vertical-guide state while preserving PDF/mapping/layers/triggers |
| 20→21 | Adds singleton `active_sessions`; prior data unchanged |
| 21→22 | Adds `project_documents`; backfills primary relations from nonblank legacy PDFs with reader state, retains project compatibility columns |
| 22→23 | Adds only empty folders/assignments; no earlier table changes |
| 23→24 | Adds only empty project yarn usage plus four indexes; no amount backfill |
| 24→25 | Adds project completion events; backfills at most one valid current completion per completed project, nullable legacy zone |
| 25→26 | Adds only onboarding project draft receipts and their unique project index; preserves earlier tables |
| 26→27 | `MIGRATION_26_27` adds nullable `counter_history.linkedCounterDeltasJson` TEXT for actual linked-counter history deltas; preserves existing history with null snapshots |
| 27→28 | `MIGRATION_27_28` adds nullable `counter_history.sessionUndoJson` TEXT for session row-accounting undo snapshots; preserves existing history with null snapshots |
| 28→29 | `MIGRATION_28_29` adds ordinary project creation receipts and their unique project index |
| 29→30 | Rebuilds `saved_patterns` with nullable `designerName`, clears localized import labels for legacy local PDFs and preserves saved IDs, document links, layers, annotations and triggers. [SavedPatternMigration30.kt](app/src/main/java/com/finnvek/knittools/data/local/SavedPatternMigration30.kt) |
| 30→31 | `MIGRATION_30_31` adds nullable `counterUnit` to active and saved sessions. Earlier session rows retain null units and their original data. |
| 31→32 | `MIGRATION_31_32` adds nullable `nextStep` to `counter_projects`. Existing projects start with a null Next step. |
| 32→33 | `MIGRATION_32_33` adds nullable `historyIdAtCapture` to `progress_photos`. Existing photos retain timestamp comparisons. |
| 33→34 | `MIGRATION_33_34` creates the empty `measurement_cards` table. |
| 34→35 | `MIGRATION_34_35` adds nullable main name, extra target and unit fields. Older backups restore these as null. |

Migration 24→25 requires a credible completion timestamp at/after creation; it does not invent all historical completion cycles. Session null zones and completion null zones keep the established current-device-zone fallback. Migration 18→19 must preserve tables that reference the rebuilt saved-pattern table; a successful table rebuild without those rows is not a correct migration.

Useful deterministic ordering includes document `sortOrder,id`, extra-counter `sortOrder,id`, bookmark `pageIndex,yFraction,createdAt,id` and descending session `startedAt,id`. Counter Undo chooses newest inserted history ID; display ordering must not be mistaken for the authoritative Undo choice when wall time moves. Do not substitute composition order or mutable names for persistent tie-breakers.

### Preferences and other persisted state

`PreferencesManager` owns `last_project_craft_type`, which defaults to Knitting for missing or unknown values. `OnboardingStateRepository` separately uses the `onboarding_state` Preferences DataStore. It records `initialized_version`, `first_use_epoch_day`, `welcome_dismissed`, `starter_project_id`, `project_setup_hidden`, `project_setup_celebrated`, `backup_created`, `backup_notice_dismissed` and `reading_line_notice_dismissed`. The store replaces corrupt preferences with empty defaults and is excluded from backup.

`journey_draft_v1` holds the persisted first-launch draft. Existing Benefits drafts are mapped to Project. Reading state or draft removes obsolete floating-tip keys from previous installations. Successful backup export sets `backup_created` as a best-effort guidance update after the archive operation succeeds.

Trial activity uses `trial_chart_seen_for_start` and `trial_photo_pdf_created_for_start`. Zero means unset. Writes ignore invalid starts and retain the newest recorded trial start. The one-time trial-notice claim belongs to `trial_state` and the pending start sheet is Activity saved state.

| Preference | Default / ownership |
| --- | --- |
| `theme_mode` | Light (1); System=0, Dark=2 |
| `app_language` | System; persistence/migration mirror of platform locale APIs |
| `haptic_feedback` | true |
| `keep_screen_awake` | false |
| `use_imperial` | false |
| `show_completed_projects` | false |
| Project sort | Updated; typed `ProjectSortOrder` persisted value |
| Usage and crash decisions | Missing means unknown and effectively off. Welcome records purpose-specific choices and notice versions. Settings can change either purpose independently. |
| Language migration flag | Tracks migration to Android per-app locale ownership |

The privacy record distinguishes a missing purpose, an explicit decline and an explicit grant. A legacy `usage_analytics_enabled` Boolean with no notice version retains its original meaning. A crash grant requires notice version 2 and a nonempty grant ID. Welcome writes both decisions in one preferences edit. Settings writes one purpose at a time. Changed decisions update `privacy_revision`. Revoking usage rotates its queue generation. Revoking crash reporting removes its grant ID, and a later grant gets a new ID. An IO error emits an unreadable state and retries with a delay from 100 ms up to 3.2 seconds. Collection waits for a valid grant. [Preference encoding](app/src/main/java/com/finnvek/knittools/data/datastore/UsageAnalyticsConsent.kt), [preference flows](app/src/main/java/com/finnvek/knittools/data/datastore/PreferencesManager.kt)

Projects shows the privacy-update notice when preferences have loaded, the crash decision is unknown and `privacy_update_dismissed` is false. Presentation waits for a resumed Projects screen and yields to creation and other blocking UI. Dismiss records only the notice dismissal. Settings from this notice records dismissal and opens Settings, where each purpose can be changed. The notice is available in the empty and populated Projects layouts. [Projects screen](app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListScreen.kt)

API 33+ uses `LocaleManager`; older versions use `AppCompatDelegate`. Startup asynchronously applies stored language. A language change writes its mirror before applying platform state; changing raw DataStore directly is not the whole locale implementation.

Other persisted stores have deliberately separate boundaries:

- `trial_state` DataStore: trial timing, tamper and end-notice anchors, excluded from manual backup. [Trial persistence](#trial-persistence-and-clock-handling)
- `billing_ownership` DataStore stores the last Play-confirmed `pro_owned` Boolean. The read defaults to false. See [Google Play purchase and restore](#google-play-purchase-and-restore).
- `review_state` DataStore: `review_requested` and `action_count`; safe-default corruption handling, excluded from manual backup.
- Widget Preferences DataStore/Glance state: chosen app-owned project/count presentation; refresh after restore rather than importing old widget configurations.
- Private `counter_launch_tokens` SharedPreferences: one-use UUID launch records, capped at 100 with 24-hour validity; synchronous commit must succeed for consumption.
- `SavedStateHandle` / saved-instance state: restorable drafts, pending PDFs/shares, filters/selection; not the manual backup format.
- WebView cookies/DOM storage: website session state; not an app Ravelry account or exported backup content.
- Crash/analytics/Play SDK storage: integration-managed state; not project content backup.
- Restore staging and `restore-files.json`: private recovery bookkeeping, not user-visible Library entries.

### Column semantics and weak relationships

The full dictionary above is the schema contract, while these interpretations prevent common misuse:

| Data group | Meaning and constraints outside raw affinity |
| --- | --- |
| Project counters and timestamps | Main/secondary/stitch integers are working values; `updatedAt` is not a folder/usage revision or a session clock |
| `counter_projects.stepSize` | Project-specific main-button/widget amount, default 1; new editor/setter accepts 1–99; saving also updates `updatedAt`, with no count/history side effects; distinct from each `project_counters.stepSize` |
| `counter_projects.nextStep` | Optional resume instruction. Independent of project notes, creation receipts, session state and completion history. |
| `counter_history.linkedCounterDeltasJson` | Numeric keys represent real linked-counter deltas. A correction can also carry `photoId` for the comparison image. Older entries can lack either snapshot. |
| Project `totalRows` versus `targetRows` | Retained completion/progress information and explicit count target are different fields; do not combine them because both mention rows |
| Legacy project reader/PDF fields | Compatibility/migration/read-cleanup inputs; new reader state belongs to a document relation |
| Yarn per-skein fields | Several descriptive quantities are TEXT to preserve imported/manual content; project usage uses validated canonical REAL meters |
| Yarn-card quantity | Integer stash units, independent from meter amounts and allocation |
| `sessions.durationMinutes` | Compatibility/display minutes; exact timing uses `durationSeconds` |
| `sessions.rowsWorked` | Net counter progress recorded for the session. A zone makes a recorded zero authoritative. See [legacy fallback and working pace](#working-pace-and-recorded-units). |
| `active_sessions.counterUnit` and `sessions.counterUnit` | Nullable text captured at Start and retained on finalization, recovery and restore. A current project label cannot fill a historical gap. |
| Session/completion `zoneId` | New records preserve event zone; legacy null uses current device-zone fallback |
| Active anchors | Wall time, monotonic elapsed time and boot identity have different roles; restored foreign anchors require review |
| `linkedPatternId`, `linkedProjectId`, yarn CSV, `savedYarnCardId` | Soft links maintained by repositories; no corresponding SQL foreign key in several cases |
| `documentKey` | Stable annotation/bookmark identity, not file label, current page or relation ID |
| Annotation payload | Kind + version + bounded JSON, normalized coordinates, stable chart-counter references |
| Usage `sourceNameSnapshot` | Creation-time fallback after source loss; live source name takes precedence |
| Completion rows | Events, including repeated lifecycle cycles; not just the current number of completed project rows |

The installed trigger names are `active_sessions_require_singleton_id_insert/update`, `pattern_annotation_layers_owner_insert/update`, `pattern_annotation_layers_active_insert/update`, and `project_documents_primary_insert/update`. The document triggers prevent more than one primary; repository ordering/selection/removal logic maintains at least one for a nonempty set. The schema JSON alone does not fully describe these trigger invariants.

Deleting a project cascades its history, sessions/active session, reminders, photos, extra counters, notes, annotation layers/annotations, bookmarks, documents, folder assignment, usage and completion events. Deleting a yarn source sets nullable usage foreign keys to null; it does not erase recorded amounts. Deleting a saved pattern removes its master layers and clears document saved-pattern foreign keys, while reference-aware cleanup preserves still-used PDF bytes.

## Files, PDF processing, and cleanup

### Ownership and provider surface

[AppFileStorage.kt](app/src/main/java/com/finnvek/knittools/data/storage/AppFileStorage.kt) resolves app-owned file/URI compatibility, validates canonical paths, and centralizes FileProvider authority and share URI construction. A missing owned URI must not be reinterpreted as an arbitrary external provider read.

| Location | Content / lifetime |
| --- | --- |
| `files/pattern_pdfs/<projectId>` | Imported/generated private PDFs; `0` is used for incoming/Library/restore staging destinations |
| `files/pattern_captures/<projectId>/<sessionId>` | Private photo-to-PDF source session; copied images and camera captures |
| `cache/shared_pattern_pdfs` | Finished PDFs available for deferred reading by selected share targets |
| `files/progress_photos/<projectId>` | Durable project progress images |
| `files/progress_photos/<projectId>/pending` | Temporary camera originals. Startup prunes abandoned captures after a day. |
| `files/yarn_photos/<cardId>` | Durable private yarn-card images |
| `cache/pattern_exports` | Temporary annotated export PDFs |
| `cache/web_pdf_downloads` | Temporary HTTPS website download files before private import |
| `noBackupFilesDir/manual-backup/<UUID>` | Validated export/preview/restore staging and recovery files |
| `noBackupFilesDir/notes-draft-<projectId>-<UUID>.json` | Large draft and merge base used for editor recovery. Manual backup reads committed Room notes |

FileProvider exposes pattern captures, progress photos and the dedicated cache/shared_pattern_pdfs directory for completed exports. Yarn photos and pattern PDFs are not broad share roots. Historical `patterns/...` and yarn FileProvider URIs remain internally resolvable for read/cleanup compatibility without restoring those roots to exported provider paths. [file_paths.xml](app/src/main/res/xml/file_paths.xml) and manifest authority must remain aligned with the helper.

Pattern import uses SAF `OpenDocument(application/pdf)` and persistable URI grants where available, then creates a unique private copy, validates at least one PDF page, reserves disk space, and cleans failed/cancelled copies. Website download and private PDF import independently enforce 100 MiB ceilings. The private copy also requires the 32 MiB space reserve. Image-to-PDF and backup use their own budgets. Copied labels/filenames are cleaned by `PatternDisplayNames` and bounded filename logic (180-character PDF filename limit).

### Deletion and reference safety

Project deletion, document removal, saved-pattern deletion, and pattern detach collect app-owned cleanup references before the authoritative database transaction. A shared PDF is deleted only when Library, project documents, and still-relevant legacy project URIs no longer reference it. The cleanup gate checks exact URI references and resolves canonical app-owned files to preserve references using a different compatible URI spelling. Deleting an annotation layer is a database ownership action, not permission to remove a shared source file.

Physical cleanup is best effort after commit; failures leave orphans for the owning cleanup/recovery path rather than misreport rollback. Failed attachment/import cleans the unattached copy when possible. Progress-photo pruning, yarn-photo pruning, capture-session pruning, shared-PDF deletion, and backup-journal recovery have separate rules; there is no universal filesystem sweep that is safe for every directory.

## Security, privacy, and telemetry

### Android manifest and external surface

[AndroidManifest.xml](app/src/main/AndroidManifest.xml) requests INTERNET and VIBRATE; camera hardware is optional. Both photo capture paths delegate to `ActivityResultContracts.TakePicture()` without requesting CAMERA, after their existing product/Pro admission checks. No broad storage permission is required for SAF/Photo Picker. There is no `RECORD_AUDIO` permission, `SpeechRecognizer`, `TextToSpeech`, conversational voice command, or production microphone flow.

The app declares `allowBackup=false`, cloud/device-transfer exclusions, `usesCleartextTraffic=false`, RTL support and locale config. Exported `MainActivity` uses singleTop and adjustResize with no orientation lock. `CounterWidgetReceiver` is exported behind `BIND_APPWIDGET`. The widget action receiver, launch relay and FileProvider are nonexported. FileProvider grants temporary access to its two image roots. Check the merged manifest for any variant or dependency additions.

General web patterns use `WebPatternUrl`: trim/length ≤2,048, HTTP(S), valid authority/port, no userinfo/control/unsafe whitespace/bad percent encoding, canonicalized IDN/lowercase host/default port, and rejection of localhost/.local/noncanonical or private/reserved literal IP forms. It does not resolve DNS. Revalidation precedes external browsable `ACTION_VIEW`; missing browser/security/runtime failures become typed results. HTTP warning does not authorize cleartext in the Ravelry WebView/downloader.

Incoming MIME/content and text parsing have the independent bounds described above. URLs/labels from external pages/intents remain untrusted input. File ownership is checked before cleanup; export/camera FileProvider grants are not a broad private-data publication surface.

### Local content, network, and secret boundaries

Room and private files own project content. Ravelry website pages and HTTPS document/thumbnail hosts are network integrations. Play Billing, Play Review/Update, consented PostHog and separately consented Firebase Crashlytics each have an external data boundary.

Signing material, Google-services configuration, PostHog project configuration and debug Sentry DSN are private configuration mechanisms. Describe variable/file names only; never print real values. Historical backend Ravelry credentials were Secret Manager values. Tracked `app/google-services.json` is forbidden by the release-surface policy. A PostHog public project token is ingestion configuration, not permission to send user content.

Manual backups contain sensitive unencrypted user content. Explicit export grants access to the selected provider; Android automatic backup is disabled. Clipboard Copy places user-selected calculator output in the system clipboard. These are real data boundaries, not a blanket claim that no data can leave the device.

### Release Crashlytics

Crash reporting is off until a committed grant loads. The manifest defaults automatic collection to false and removes `FirebaseInitProvider`. Google Firebase can receive eligible crash and freeze diagnostics, including incidental error text, as well as installation and session information during normal use. The app excludes older consent periods from diagnostic delivery and preserves the Play Billing transport path. Withdrawal blocks new report transfers. An active transfer may finish, full SDK shutdown takes effect at the next app start, and re-enabling can require a restart. Android vitals operates independently. [Security decision](config/security-decisions.md#firebase-crashlytics).

Release R8 mapping upload remains a build operation. The November 24 checklist records Firebase receipt of a mapping from a local test-signed bundle and local retracing of a synthetic frame. Debug and benchmark mapping uploads remain disabled. [First release checklist](JULKAISUTARKISTUKSET.md).

**Crash consent and process lifetime.** A crash opt-in creates a local grant ID. Before starting Firebase for a new grant, `CrashReporting` clears older private Crashlytics and Sessions stores, commits a prepared-generation marker, then rereads the permission. One process can initialize the SDK for one grant. Withdrawal clears its active capture ID and disables SDK collection. A transient preferences read failure can recover to the same grant in that process. After withdrawal and a new opt-in, the next process activates the new grant. Android vitals has its own collection and reporting path. [CrashReporting.kt](app/src/main/java/com/finnvek/knittools/analytics/CrashReporting.kt)

**Queued delivery.** The manifest registers `PrivacyTransportBackendFactory` for the Google CCT transport. During capture it marks Crashlytics reports and Firebase quality-session records with the active grant. Admission to send and writes to crash consent share a lock. A send already admitted can finish after the lock is released. At send time it reads the committed grant again, including for jobs restored before the first Activity. Only matching diagnostics pass, with the local marker value cleared. An unreadable grant produces a retry for stamped diagnostics. Untagged and stale diagnostics and transport-health records are dropped. Other events, including Play Billing records in a mixed batch, retain their destination. Release enables this code path, as do the isolated active-policy debug and configured optimized test variants used for offline verification. [Transport implementation](app/src/main/java/com/finnvek/knittools/analytics/PrivacyTransportBackendFactory.kt), [variant configuration](app/build.gradle.kts)

**Camera interruptions.** On Android 11 (API 30) and later, [CameraExitReporting](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/main/java/com/finnvek/knittools/analytics/CameraExitReporting.kt) can mark four phases under an active crash-report grant. They cover the progress camera, progress save, pattern camera and pattern inspection. Android receives a digest of the phase and grant generation as the process state summary. On a subsequent start, the most recent exit must match that generation. The app deduplicates by exit timestamp and rechecks committed consent before recording a nonfatal `CameraProcessExit` with phase and Android exit reason. This marker contains no photo, path, project name or project ID. An exit reason alone cannot establish what caused the interruption.

### Optional release usage analytics

`App` observes the committed usage decision and revocation generation from `PreferencesManager.privacyChoices` and applies them to the process-wide `PostHogAnalytics` controller. An absent or declined decision keeps it off. Normal debug and benchmark variants disable collection. The release configuration uses PostHog Android 4.2.4 and EU ingestion. With consent, `detectAppLanguage=true` lets the Android SDK report `$app_language` on Android 13 and later when the language has resolved. Initial payloads can omit it. App language is separate from Play billing currency. `UsageAnalytics` accepts `UsageEvent` plus zero or more `UsageDetail` enum entries. ViewModels receive the interface and Compose obtains it through `LocalUsageAnalytics`. The interface has a no-op default for local consumers and tests. Product code passes fixed properties from the enums. Lifecycle and screen properties are constructed within the controller. [Event and consent contract](config/posthog.md)

| Area | Event trigger and useful interpretation | Fixed dimensions where present |
| --- | --- | --- |
| App and screen lifecycle | `app opened`, `app backgrounded`, `$screen` and `screen exited` describe observed foreground intervals. Route changes close the preceding interval. Enabling consent while foregrounded starts measurement from that point | Allowlisted screen and `duration_seconds` from a monotonic clock |
| Onboarding and projects | After durable completion the path is guided, skipped or omitted for ambiguous legacy drafts. The first persisted counter demo change emits `onboarding demo used` once per draft. Onboarding attempts report submission, confirmed project creation or typed failure | Originating `step`, completion `path`, creation `source` and `reason`. Demo has no app-specific properties |
| Calculators | First valid result per tool visit or Measurements task. Measurements Copy follows successful clipboard write | `tool` |
| Main counter and work sessions | Increment/decrement and Undo are requests. Step, target and stitch controls have their own events. Session start is a request, while session saved follows repository success. Extra-counter creation and use are separate | `counter_type` or enabled/disabled `setting` |
| PDF imports | File, shared PDF, Ravelry, onboarding, gallery and camera have a fixed origin. Outcomes include started, succeeded, failed and cancelled where emitted. Success means each flow's admission point, such as staged onboarding PDF, existing document opening or confirmed project attachment | `source` and bounded failure `reason` |
| Reader and annotations | Reading aid changes, bookmark creation/opening, annotation tool selection, committed annotation creation and export outcome | `aid`, `setting` or `annotation_tool` |
| Library, projects and local content | Successful web pattern save, project completion/reopening, folder creation/move, yarn card creation/link/usage, notes save and progress photo addition. Notes reports at most once per editor instance | Web `source` where present |
| Backup | Export/restore start, success, failure and cancellation. Start follows file selection, so cancellation can occur before a start event | Bounded `reason` |
| Widget | Pin request, first enabled instance, and changed count after repository/refresh handling. A pin request can fail or be declined. Widget events wait briefly for initial consent | Fixed event only |
| Insights | Range selection and a real visible chart once per range per ViewModel | `range` |
| Guidance and Pro prompts | Welcome demo/tools/dismissal, guide/topic opening and contextual prompt shown/dismissed/details requested | Fixed `topic` and `feature` |

The screen mapper strips a query or route arguments and maps guide-topic routes to `guide_topic`. It recognizes 32 standard names and eight onboarding names. The standard names are `tools`, `counter`, `increase_decrease`, `gauge`, `cast_on`, `yarn`, `needles`, `size_charts`, `abbreviations`, `chart_symbols`, `settings`, `backup`, `pro_upgrade`, `yarn_card_detail`, `ravelry_browser`, `project_list`, `project_overview`, `guide`, `guide_topic`, `photo_gallery`, `pattern_viewer`, `notes_editor`, `session_history`, `counter_history`, `library`, `saved_patterns`, `saved_pattern_detail`, `web_pattern_editor`, `library_pattern_viewer`, `my_yarn`, `all_photos` and `insights`. Onboarding names are `onboarding_welcome`, `onboarding_craft`, `onboarding_needs`, `onboarding_counter`, `onboarding_toolbox`, `onboarding_project`, `onboarding_ready` and `onboarding_price`. Unknown routes are dropped. Modal actions use dedicated events where instrumented. A process exit can omit an exit or background event, and screen time includes idle foreground time. A missing completion leaves the reason unknown.

Navigation destinations and screen-event names have separate inventories. For example, `count_recovery` has a navigation route but no entry in `ANALYTICS_SCREENS`. The correction draft, photo reading and Next step text are outside the screen-name payload.

Product events exclude project and account identifiers, names, counter and calculator values, input text, notes, URLs, documents, annotations, images, quantities, billing state and raw error messages. The SDK supplies pseudonymous identifiers and technical context. Capture disables GeoIP enrichment on every event. Automatic capture, profiles, replay, feature flags, surveys, push capture and SDK crash capture are disabled. Counts represent consenting users and best-effort delivery. Filter out `traffic=verification` in product usage reports while retaining ordinary events without a `traffic` property.

**Revocation and delivery.** `PostHogAnalytics` disables capture and synchronously closes the current client's HTTP admission gate before SDK retirement/queue cleanup. `PostHogConsentClient` retires that gate irreversibly before `optOut`/`close`; later flush/retry/close cannot reopen it. Denied calls get a local discard response without transport, which must not be counted as delivered events. Requests admitted before retirement are already in flight and are cancelled best effort; they may have reached the server. Previously delivered data can remain with the vendor.

The persisted consent collector records the requested revision and schedules SDK work in application scope on IO. It can observe a subsequent opt-out while the first client is still initializing. Revocation cancels delivery on the retired client. [PostHogAnalytics.kt](app/src/main/java/com/finnvek/knittools/analytics/PostHogAnalytics.kt)

Each SDK instance gets a never-reused `cache/knittools-usage-analytics/consent-<UUID>` directory for its event/replay/log/legacy prefixes. Old recognized directories are cleaned narrowly and are never imported or reused, including after process death, deletion failure or rapid off/on. Consent-off rotates a local DataStore generation marker so an observation that skips the intermediate off state still retires the prior client. SDK consent persistence is disabled; DataStore remains authoritative. Queue/SDK initialization and retirement are serialized separately from short event/state locks, so revoking an unfinished initialization does not need to wait for it to finish. A superseded initializer cannot become the active client.

This deliberately sacrifices durable cross-process delivery, even while consent remains on. Cleanup can leave ineligible bytes after interruption; storage deletion success is not what controls delivery eligibility. Automatic HTTP retries/redirects are disabled. The implementation uses version-specific PostHog internal configuration seams for HTTP/storage prefixes; changes to the declared SDK require real-SDK consent/queue regression validation. The [dated evidence](#dated-test-and-release-evidence) identifies the SDK, device and delivery scope of the recorded receipts.

The November 13 receipt records real Android SDK 3.75.0 delivery of three synthetic events on an isolated API 36 run, followed by a server-side aggregate check for that verification window. The Android test uses explicit `posthogLive=true`, an isolated controller and storage, and the actual EU HTTP transport. Controlled real-SDK queue tests have a local recording transport and cover different failure boundaries. Production signing, a published build and vendor-side retention remain outside those results. [PostHogLiveDeliveryTest.kt](app/src/androidTest/java/com/finnvek/knittools/analytics/PostHogLiveDeliveryTest.kt) and the local `reports/posthog-verification/VERIFICATION.md` receipt.

Owning sources include [UsageAnalytics.kt](app/src/main/java/com/finnvek/knittools/analytics/UsageAnalytics.kt), [PostHogAnalytics.kt](app/src/main/java/com/finnvek/knittools/analytics/PostHogAnalytics.kt), [PostHogConsentClient.kt](app/src/main/java/com/finnvek/knittools/analytics/PostHogConsentClient.kt), and [PreferencesManager.kt](app/src/main/java/com/finnvek/knittools/data/datastore/PreferencesManager.kt).

### Debug-only Sentry

Sentry Android core is `debugImplementation` only with initialization under [app/src/debug](app/src/debug); release source is no-op. DSN comes from ignored debug configuration/environment; no DSN means no initialization. Automatic startup/provider collection is disabled; traces/profiles, activity/frame collection, NDK, broad breadcrumbs, screenshots/view hierarchy and related automatic features are disabled. There is no Sentry Gradle upload plugin. Debug diagnostics are not a release analytics opt-in substitute.

### Integration boundaries

The accepted design covers the website browser and its cookies, on-device trial timing, client-side Play entitlement, user-selected Android providers, post-commit file cleanup, rasterized PDF export and unencrypted manual backup. Each boundary is described in its feature chapter. [Recorded product and data decisions](config/security-decisions.md)

### App manifest versus dependency-merged manifest

The source manifest's explicit permission contract is INTERNET and VIBRATE. SDK manifests can add normal permissions/components; the complete permission set must be checked in the merged manifest.

Existing local merged artifacts were inspected read-only: debug artifact timestamp 2026-10-15 21:04 EEST, release artifact timestamp 2026-10-14 02:06 EEST. They are **historical build outputs**, not freshly merged manifests for the inspected HEAD. Both additionally show ACCESS_NETWORK_STATE, Play BILLING, WAKE_LOCK, RECEIVE_BOOT_COMPLETED, FOREGROUND_SERVICE and the application signature-protected dynamic-receiver permission.

Their dependency surface includes permission-protected Glance RemoteViews, WorkManager job/diagnostic components, Profile Installer's DUMP-protected receiver, Firebase initialization/discovery/session/transport components and private Billing/Play proxy activities. Debug additionally includes Compose preview/test support and Sentry providers, with Sentry automatic initialization disabled by the debug manifest. Such dependency services do not implement project synchronization or background session ticking.

The November 30 local release-manifest check confirmed that automatic Crashlytics collection defaults to false and the packaged manifest omits FirebaseInitProvider. The optimized offline test APK was exercised separately. The signed Play artifact has its own release checks. [Dated evidence](#dated-test-and-release-evidence)

### Network and data boundary map

| Integration | Initiator / data category | Consent/configuration boundary |
| --- | --- | --- |
| Ravelry website | User opens browser; HTTPS pages, normal website cookies and user agent | Website sign-in; no native OAuth client |
| Website PDF hosts | User selects download; HTTPS requests/cookies appropriate to each URL | 100 MiB download ceiling, redirects validated by scheme, private PDF verification |
| Remote thumbnails | HTTPS on an allowed Ravelry image shard, including redirect destinations, through Coil/Ktor | Source metadata; no project-photo upload |
| Generic pattern/help website | Explicit external browsable action | External browser/provider owns its page/session behavior |
| Google Play | Product query, purchase/restore/ack, review/update | Play services/store configuration; no app payment-card form |
| Firebase Crashlytics | Release R8 mapping upload during build | Runtime reports and Firebase quality sessions require independent crash consent |
| PostHog EU | Allowed usage/lifecycle/screen events and durations | Release only, lazy client after opt-in, defaults off |
| Sentry | Developer-configured debug diagnostics | Debug DSN only; no release dependency |
| SAF/Photo Picker/camera | User-selected content or destination | Provider permissions/grants; provider may independently access network |
| Retired Ravelry backend | No retired deployment files are tracked | The existing project record reports cloud retirement on November 21, 2026 |

The configured endpoint is not an exhaustive packet-capture inventory of each vendor SDK. Play, websites, document providers and pseudonymous analytics have their own transport/storage behavior. Local-content privacy should be described per boundary, not as an absolute “no network/no data leaves the device” claim.

### Secret configuration and release obligations

| Configuration | Location/mechanism | Never document or commit |
| --- | --- | --- |
| Release signing | Four `KNITTOOLS_KEYSTORE_*/KEY_*` variables listed in build section | Keystore bytes, passwords or signing material |
| Firebase Android config | Ignored `app/google-services.json` or Base64 CI variable | Private local config contents; never promote placeholder to release |
| PostHog ingestion token | Ignored `posthog.properties` / configured environment | Actual value or personal/project-secret API keys |
| Debug Sentry | Ignored `debug.credentials.properties` / DSN environment | Actual DSN/config values |
| Historical backend OAuth | Firebase Secret Manager names and server-only exchange | Client secrets, access/refresh tokens, browser proofs or state values |

Keep signing credentials, private service configuration and debug diagnostics configuration in their configured local or CI inputs.

The repository contains public-facing text and a Play Data safety change list for this version. These files describe the intended disclosures. The served policy, submitted Play declaration and publisher practices require separate evidence. [Privacy text](PRIVACY-POLICY.md), [Play changes](config/security-decisions.md#publisher-handoff-for-the-policy-and-google-play) and [online/offline reference](ONLINE_OFFLINE.md).

## Localization

### Languages and selection

[locales_config.xml](app/src/main/res/xml/locales_config.xml), [AppLanguage.kt](app/src/main/java/com/finnvek/knittools/data/datastore/AppLanguage.kt), Android resource directories, and `PreferencesManager` are the authorities.

| Language | Tag / resource directory |
| --- | --- |
| English | `en`, base `values` |
| Danish | `da`, `values-da` |
| German | `de`, `values-de` |
| Spanish | `es`, `values-es` |
| Finnish | `fi`, `values-fi` |
| French | `fr`, `values-fr` |
| Italian | `it`, `values-it` |
| Japanese | `ja`, `values-ja` |
| Korean | `ko`, `values-ko` |
| Norwegian Bokmål | `nb`, `values-nb` |
| Dutch | `nl`, `values-nl` |
| Portuguese | `pt`, `values-pt` |
| Brazilian Portuguese | `pt-BR`, `values-pt-rBR` |
| Swedish | `sv`, `values-sv` |

System is a selection mode in addition to the 14 language options. Settings displays Brazilian Portuguese as `Português (Brasil)`. `AppLanguage.BRAZILIAN_PORTUGUESE` stores and applies `pt-BR`; existing Portuguese retains `pt`, its resources and saved preferences. `fromLanguageTag` matches the first tag case-insensitively before base-language fallback: `pt-BR`/`PT-br` select Brazilian Portuguese, while `pt-PT` and `pt-AO` fall back to `pt`. No separate Latin-American Spanish locale is configured. Android fallback handles unsupported device languages. Runtime language uses per-app platform/AppCompat APIs; DataStore is only the mirror/migration state. `supportsRtl` does not mean an Arabic/Hebrew translation or RTL device proof exists.

Each of the 14 languages, including base English, has **2,343 translatable resources**. These comprise **2,300 strings, 42 plurals and one string array**. The total includes 612 resources in `strings_guide.xml`. Each plural and array counts once, regardless of the number of forms or items.

`strings_onboarding.xml` currently has **249 named string/plural resources per locale**, included in the totals above. Name/type parity and placeholder/plural source contracts are distinct from editorial quality, Android ICU selection and rendered fit. An old audit count or hash is not current evidence after resources change.

[LANGUAGE_AUDIT.md](LANGUAGE_AUDIT.md), [shared corrections](config/language-audit/shared-fixes.md) and the locale reports under [config/language-audit](config/language-audit) preserve dated content decisions and technical receipts. Their historical key inventories are not the current inventory above. This documentation task does not rerun those suites, conduct a native-speaker review, or certify every localized screen/OS combination.

### Formatting, units, and terminology

UI strings/plurals/content descriptions use Android resources; numbers/dates use locale-sensitive helpers. Session list items use the stored event zone for date/time and respect the current locale and 12/24-hour preference. A null or invalid event zone falls back to the device zone. Insights uses stored session zones and the locale first weekday. [SessionItem.kt](app/src/main/java/com/finnvek/knittools/ui/components/SessionItem.kt) and [LocaleDateFormat.kt](app/src/main/java/com/finnvek/knittools/ui/components/LocaleDateFormat.kt). Folder uniqueness uses Unicode NFC/Root lowercase, not language-sensitive display sorting. Project names preserve original case.

Canonical calculation data uses mm, density/counts-per-mm and meters; user display can use metric/imperial units. Inches derive from canonical measurements; Yarn Estimator length can switch meters/yards while weight remains grams and its result preserves lowercase `g`. Gauge raw input is preserved independently from formatted output. Size Charts use localized numeric formatting (integral zero decimals, otherwise one), including both endpoints of ranges.

Finnish product terminology calls a knitting pattern an “ohje” and a web pattern a “verkko-ohje”; localized My Yarn uses `my_yarn_title`. Filename-like imported labels are cleaned without inventing designer metadata. English knitting abbreviations remain deliberately limited. Translations do not imply distinct crochet abbreviation data.

Accessibility/source tests and historical instrumented locale evidence are listed below. Dedicated layout executions and language evidence apply to their recorded device settings and locale selections.

### Resource and input conventions

Onboarding uses `values/strings_onboarding.xml` and matching da, de, es, fi, fr, it, ja, ko, nb, nl, pt, pt-rBR and sv files. Each key has a Finnish translator-context comment; MissingTranslation suppression is prohibited. English screen titles retain Title Case; other languages use natural local casing and craft idioms. Finnish uses ohje and verkko-ohje, and My Yarn uses each language's existing product name. `OnboardingResourcesSourceTest` checks configured locales, key sets/types, placeholders, plural quantities, translator comments, live consumers and wording rules. `ProLocalizationSourceTest` preserves Pro/Billing localization coverage and the current active-project policy copy. The release-readiness plan and historical onboarding report remain separate from a current test verdict.

English defaults are in `values/`; each supported language mirrors the translatable resource names. Preview/constants marked `translatable=false` are excluded from parity counts. Brazilian Portuguese has its own complete `values-pt-rBR` resources alongside `values-pt`. No separate regional translation directory is configured for es-419 or en-GB; locale formatting may still use the selected runtime region.

`MeasurementNumberParser` is the shared boundary for supported decimal/integer input. Preserve raw text while editing and separate parse validity from formatted display. `LocaleNumberFormatter`, `MeasurementNumberFormatter`, localized date helpers, duration and minutes-per-row formatters prevent per-screen decimal/time conventions from diverging. Needle reference search additionally normalizes comma decimal input and matches metric prefixes or exact regional labels.

Knitting instructions generated by Increase/Decrease retain standard `K`, `M1` and `K2tog` notation. Numeric field parsing accepts ASCII digits, the locale decimal separator or a dot, with negative values only where requested. Grouping separators and exponent notation are not accepted. Empty text, a sign alone when permitted, or a trailing decimal separator can remain incomplete edit state. Nonfinite/underflow/out-of-range values are rejected; integer fields stay within Int bounds.

Knitting/crochet abbreviation routes currently select the same source dataset, so a distinct comprehensive crochet dictionary must not be promised.

Plural resources and whole localized phrases are used where counts/grammar matter. Insights keeps range wording out of the middle of a hero sentence and uses standalone number/noun phrases. Dates with stored event zones and app-language formatting are separate from the physical device's current zone and time-format preferences. Resource name equality does not validate every placeholder, grammatical case, translation meaning or runtime ICU result.

Shared counter-related copy distinguishes a count from a known row/round unit. Main-counter labels still follow the selected project label; the project reader’s current count and reminder count labels follow that same project setting. Session progress and history use the unit recorded at Start. The photo caption helper prefers a nonblank note and falls back to a nonzero saved reading labeled as a count. Gallery cards also show the date separately. A photo has no session-style unit snapshot. Kotlin/database field names and geometric chart rows retain their existing meaning. Instructional references clarify slip orientation, yarn-in-front/behind relative to the worker, source body-size categories and the right-side chart convention rather than inferring those meanings from an English abbreviation alone.

`relativeDayText`, shared by `InsightsProjectRow` and `InsightsLastWorkedNote`, uses `pluralStringResource(R.plurals.relative_time_months_ago, months, months)` for `months = days / 30`. The 30/59/60/90-day cases therefore select and display 1/1/2/3 months with the same value. Today/yesterday/day/week thresholds and approximate month arithmetic are unchanged. Spanish has distinct singular/plural wording; locale-specific one/other or one/many/other forms are retained, including the regional Brazilian set.

## Toolchain, dependencies, and build variants

### Repository/module structure and Android build

| Area | Purpose |
| --- | --- |
| `app` | Android application, variant code/resources, tests and Room schema exports |
| `baselineprofile` | Android test module targeting the app for profile generation/benchmark infrastructure |
| `gradle`, root/app Gradle files | Wrapper/toolchain/catalog/dependency verification and build configuration |
| `config` | Build/test configuration, integration notes and operating limits |
| `tools`, `scripts` | Local PowerShell build, install, test and release helpers |
| `.github` | Android build and test workflows, optimized smoke and dependency-update configuration |
| `docs`, root plans | Product/design/implementation history; must be checked against current source |
| `reports`, build directories | Mostly ignored local evidence/generated outputs, not current production source |

[settings.gradle.kts](settings.gradle.kts) includes only `:app` and `:baselineprofile`; Foojay resolver convention is 1.0.0. Repositories are Google, Maven Central and Gradle plugin portal as applicable, with project repository additions forbidden. AGP built-in Kotlin is used; do not restore a separate `org.jetbrains.kotlin.android` plugin by habit.

[gradle-wrapper.properties](gradle/wrapper/gradle-wrapper.properties) pins **Gradle 9.9.3** and its distribution SHA-256. [gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties) selects ADOPTIUM/Eclipse Temurin **JDK 17**; Java source/target and CI are 17. [gradle.properties](gradle.properties) enables build/configuration cache, disables parallel project execution, limits workers to two, gives Gradle 2 GiB heap, and uses in-process Kotlin compilation. AndroidX, nontransitive R and R8 full mode are configured.

### Dependency catalog

[gradle/libs.versions.toml](gradle/libs.versions.toml) is the version authority; [app/build.gradle.kts](app/build.gradle.kts) and [build.gradle.kts](build.gradle.kts) establish actual use and overrides. BOM-managed libraries do not have separately declared catalog versions.

| Tool/library | Current declared version | Role |
| --- | --- | --- |
| Android Gradle Plugin | 9.5.3 | App/test plugin, built-in Kotlin toolchain |
| Kotlin Compose/serialization plugin | 2.4.21 | Compose compiler and serialization |
| KSP | 2.3.15 | Room/Hilt code generation |
| Compose BOM | 2026.12.00 | UI, Foundation, Animation, Material 3, tooling/tests |
| Navigation Compose | 2.10.2 | Current route graphs |
| Lifecycle | 2.11.1 | ViewModel/lifecycle-aware collection/process lifecycle |
| Hilt / AndroidX Hilt | 2.61 / 1.4.0 | Injection / Compose ViewModel integration |
| Room | 2.8.5 | Persistence/compiler/testing |
| Coroutines | 1.11.0 | Core/Android/Play integration and tests |
| DataStore | 1.3.0 | Preferences/trial/widget state |
| Core KTX / Activity Compose / AppCompat | 1.19.1 / 1.13.0 / 1.8.0 | Android integration/per-app language |
| WebKit / WindowManager | 1.18.0 / 1.5.1 | WebView state support and adaptive/fold-aware window information |
| Kotlinx serialization | 1.13.0 | Domain payload/archive JSON and Room support |
| Guava | 33.8.0-android | Required compatibility dependency |
| Splashscreen | 1.2.0 | Android launch surface |
| Play Review / Update | 2.0.2 / 2.1.0 | Play integrations |
| Billing | 9.1.0 | One-time Pro |
| Glance | 1.2.0 | Widget rendering |
| Coil | 3.7.0 | Compose image loading; explicit `coil-network-ktor3` for remote thumbnails |
| Ktor | 3.6.2 | Core/OkHttp image-network support; mock client in tests |
| WorkManager | 2.12.0 | Constrained Glance transitive runtime; does not implement continuous sync |
| Firebase BOM | 35.2.0 | Current Android Crashlytics dependency |
| Google DataTransport CCT backend | 5.0.1 | Direct transport dependency used to filter queued crash and quality-session records |
| Google Services / Crashlytics plugin | 4.6.0 / 3.0.8 | Variant configuration/mapping integration |
| PostHog | 4.2.4 | Release opt-in usage analytics with consent delivery/queue boundary |
| Sentry Android core | 8.67.0 | Debug-only diagnostics |
| Baseline Profile / Benchmark | 1.5.0 | Stable producer/benchmark tooling |
| Profile Installer | 1.4.1 | Profile installation support |
| Wire runtime | 7.2.2 | Explicit security-compatible resolution override |
| ktlint | Gradle plugin 14.2.0, engine 1.8.0 | Kotlin formatting and style checks |
| Detekt | 2.0.0-alpha.5 | Temporary AGP 9 compatibility exception |
| Compose rules | Detekt 0.6.3, ktlint 0.6.10 | The integrations use separate versions. The Detekt rules share its alpha.5 core |
| Android security lint | 1.0.4 | Additional lint checks |
| Compose stability analyzer | 0.15.0 | Debug stability baseline/report |
| JaCoCo | 0.8.16 | Debug JVM coverage report |
| Dependency Analysis | 3.21.0 | Applied in the root and both modules, provides `buildHealth` |
| JUnit / MockK / Turbine | 4.13.2 / 1.14.12 / 1.2.1 | JVM tests |
| org.json | 20260814 | JVM Android-JSON-compatible tests |
| AndroidX Test JUnit / Runner / Espresso | 1.3.0 / 1.7.0 / 3.7.0 | Device/Compose test support |
| OWASP Dependency-Check / SonarQube plugin | 13.0.0 / 7.6.0.18749 | Configured analysis tools |

Root buildscript forces Jackson core/databind **2.23.0** and jsoup **1.24.1**, plus selected Guava/jose4j/JDOM/Bouncy Castle versions for tooling. Subprojects constrain Guava flavor/version and Wire 7.2.2. A resolution override is distinct from a direct app dependency or a vulnerability verdict. Detekt alpha is an explicit temporary exception; retain it until a stable AGP-compatible release is verified. Baseline tooling uses stable 1.5.0. The dependency-analysis plugin is applied. The November 24 local `buildHealth` run produced reports for both modules and reported an AGP-version compatibility warning.

[gradle/verification-metadata.xml](gradle/verification-metadata.xml) records artifact verification checksums with metadata verification enabled and signature verification disabled. Update it only with verified resolved dependencies/artifacts; XML presence is not proof of a newly resolved graph.

### Variants, isolated tests, and release admission

Normal debug includes tooling, Sentry and the debug demo facade/shared test support. Release source implements no-op debug diagnostics/demo behavior, is nondebuggable, minifies and shrinks resources with [proguard-rules.pro](app/proguard-rules.pro). Baseline plugin supplies `benchmarkRelease` and `nonMinifiedRelease` producer support; neither placeholder configuration is a release certificate.

`-Pknittools.isolatedTest=activepolicy|notes|onboarding` configures debug packages `.activepolicytest`, `.notestest` or `.onboardingpreview`. [app/src/isolatedTest/AndroidManifest.xml](app/src/isolatedTest/AndroidManifest.xml) removes INTERNET/BILLING. Active-policy tests disable ordinary debug feature unlock. The onboarding preview uses `app/build/onboarding`, a KnitTools Preview label, persisted preview setup and simulated offer/purchase UI; its release facade is a no-op. The direct `connectedAndroidTest` and `connectedDebugAndroidTest` tasks select `activepolicy` by default unless a profile is given. They also pass `notClass` from [manual-layout-device-tests.txt](config/manual-layout-device-tests.txt) to exclude the dedicated layouts and TalkBack checks. Direct APK assembly without these tasks or an explicit profile uses ordinary debug.

`-Pknittools.optimizedSmoke=true` is a **different**, opt-in artifact path for `benchmarkRelease` and `nonMinifiedRelease`, using `com.finnvek.knittools.optimizedtest`. It requires non-debuggable, nonproduction-signed profile artifacts and verifies minification/resource shrinking for benchmarkRelease. [app/src/optimizedSmoke/AndroidManifest.xml](app/src/optimizedSmoke/AndroidManifest.xml) marks the target test-only and removes INTERNET/BILLING; it gets generated placeholder Firebase configuration and an empty analytics token. Ordinary release still requires the real release prerequisites below. This test artifact is not a distributable release.

Release artifact tasks require:

1. `KNITTOOLS_KEYSTORE_PATH`, `KNITTOOLS_KEYSTORE_PASSWORD`, `KNITTOOLS_KEY_ALIAS`, `KNITTOOLS_KEY_PASSWORD`, and an existing keystore.
2. Real ignored `app/google-services.json` or `KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64`, validated for the application package.
3. A syntactically valid PostHog project token from `KNITTOOLS_POSTHOG_PROJECT_TOKEN` or ignored `posthog.properties` (`projectToken`). SDK consent remains off by default even when the build requires ingestion configuration.

Debug/benchmark/nonminified producer variants can use generated ignored placeholders if no real Firebase configuration exists. Release artifacts cannot. `lintRelease` without artifact tasks may skip Google Services generation when real configuration is absent; passing lint in that path is not proof of a signed release artifact. Debug DSN uses `KNITTOOLS_SENTRY_DSN`/`SENTRY_DSN` or ignored local debug configuration.

When generated from `KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64`, the release input is checked before writing. The decoded JSON must carry project metadata, the expected Android package's client, a mobile SDK app ID and a configured API key. The known placeholder is rejected. A structurally valid config still requires release service verification.

The build disables generated Hilt unit-test Java compile tasks through a targeted workaround and reads AGP built-in Kotlin output directories for JaCoCo. Do not assume older AGP class paths or automatically remove these compatibility details without checking the owning configuration/tests.

#### Alpha and Production bundles

[app/build.gradle.kts](app/build.gradle.kts) defines separate build and verification tasks. [JULKAISUTARKISTUKSET.md](JULKAISUTARKISTUKSET.md) owns the release procedure. Supply `-Pknittools.versionCode=N` to both commands, using the intended fresh Play version code in place of `N`. The allowed numeric range in Gradle is 1–2,100,000,000.

| Intended destination | Build task | Verification immediately before upload | File under `app/build/outputs/play/` | `closed_test_pro` |
| --- | --- | --- | --- | --- |
| Closed testing – Alpha | `:app:bundleAlpha` | `:app:verifyAlphaBundle` | `KnitTools-ALPHA-N.aab` | false |
| Production | `:app:bundleProduction` | `:app:verifyProductionBundle` | `KnitTools-PRODUCTION-N.aab` | false |

Build each destination separately. Generic release bundling and the retired Alpha switch are rejected. Verification checks the packaged application ID and version code, the compiled access flag and the expected upload signing certificate on bundle entries. It reports the file's SHA-256. Match that exact file, destination, version and digest to the release record and Play preview. Production requires a fresh Production build with a higher version code. Do not promote old Alpha artifacts that grant tester access. Building and verification alone establish no Play submission or rollout.

### Baseline Profile

[baselineprofile/build.gradle.kts](baselineprofile/build.gradle.kts) uses the Android test plugin, namespace `com.finnvek.knittools.baselineprofile`, target `:app`, and connected-device producer configuration. A generator/profile installer is configured; no new profile generation or measured startup/render performance was executed here.

### Compatibility pins, generated outputs, and release artifacts

| Configuration | Why it matters |
| --- | --- |
| AGP built-in Kotlin plus Compose/serialization plugins | There is no separate Kotlin Android plugin declaration; compiler/plugin updates must follow the actual AGP toolchain |
| Detekt alpha.5 + Compose Rules 0.6.3 | Repository-approved temporary compatibility exception; incompatible rules introduce another Detekt core |
| Dependabot Compose Rules ignore | `io.nlopez.compose.rules:*` versions >=0.6.4 are excluded until the Detekt compatibility decision changes |
| Runtime constraints | Serialization core, Guava Android, Kotlin stdlib-jdk7, WorkManager runtime/ktx and Wire have explicit resolution rules in the Gradle configuration |
| Hilt unit-test task workaround | `hiltJavaCompile*UnitTest` tasks disabled deliberately; JVM tests still compile/run through their configured path |
| Compose stability | Shared config explicitly marks `java.time.LocalDate` immutable; debug baseline is tracked, other dumps local |
| JaCoCo | Coverage uses AGP built-in Kotlin and Javac debug classes, with a guard for empty class inputs |
| Gradle wrapper | Distribution SHA-256 verification and URL validation are configured |
| Dependency verification | Checksums include previous artifacts too; presence of an old component/version is not evidence it is currently resolved |

Debug APK output is normally `app/build/outputs/apk/debug/app-debug.apk`; Android-test APK and release/bundle outputs are generated below the usual `app/build/outputs` trees. Outputs are ignored and must not be treated as inspected source. Release R8 uses the optimized default configuration plus the currently minimal project ProGuard file. Resource shrinking and R8 full mode are enabled. Mapping upload is enabled only for the release build type. The [release checklist](JULKAISUTARKISTUKSET.md) records the mapping check for one local test-signed bundle.

The profile producer runs on the isolated `nonMinifiedRelease` target. Empty and populated launches wait for the `startup_ready` marker and expected Projects content, and compare session identity across collection. Both contribute to the Startup Profile. A separate Baseline Profile scenario exercises project overview, Counter increment/decrement, Library, Increase/Decrease, Insights and navigation between two PDF pages. Its fixture restores the starting count and checks completed history. The producer requires a disposable fixture with `startupFixtureResetAllowed=true`. [BaselineProfileGenerator.kt](baselineprofile/src/main/java/com/finnvek/knittools/baselineprofile/BaselineProfileGenerator.kt)

The optimized sibling has a separate cold-start macrobenchmark. It pairs empty and populated installations with either no compilation profile or partial compilation requiring the Baseline Profile, ten iterations per case by default. It waits for the same readiness marker and expected content. Timing requires API 34+ or an already-rooted shell to reset compilation while preserving the fixture. [StartupTimingBenchmark.kt](baselineprofile/src/benchmarkRelease/java/com/finnvek/knittools/baselineprofile/StartupTimingBenchmark.kt)


## Build automation and artifacts

[Build & Test](.github/workflows/build.yml) runs on pushes to main and changes proposed for main. The workflow uses commit-pinned Actions, Eclipse Temurin JDK 17 and the Android SDK packages `platforms;android-37.2` and `build-tools;37.0.0`.

| Job | Build and test scope | Evidence produced |
| --- | --- | --- |
| `build` | Assembles debug, runs `:app:testDebugUnitTest`, and runs the configured Gradle quality tasks | JVM test and lint reports are retained for seven days. Eligible runs also prepare compiled classes, dependency JARs and JaCoCo XML in a one-day artifact |
| `sonar` | Separate job consumes the prepared build outputs and uses the base revision’s scanner configuration on same-repository changes. Fork contributions and Dependabot are excluded by the workflow condition | Quality-gate result |
| `optimized-smoke` | Builds the R8-minified, resource-shrunk `benchmarkRelease` test target and separate UiAutomator driver. Runs `projectCounterSessionAndNavigation` and `freeGateTrialAndAdaptiveTransitions` on a disposable AOSP API 36 x86_64 emulator | Smoke reports, APK output metadata and benchmark mapping are retained for seven days |
| `functions` | Checks that the retired Functions and Firebase deployment files are absent from tracked source. The existing display name is Functions (Node 22) | Repository file-presence result |

The optimized package is non-debuggable, uses the `.optimizedtest` ID and has no network or billing permissions. Its tests cover user journeys through an optimized build. The production signing key, Play distribution, service configuration and Android 17 device behavior have separate evidence requirements.

[tools/ad.ps1](tools/ad.ps1) installs the debug APK with `adb install -r` through the shared Android checker. [tools/tc.ps1](tools/tc.ps1) delegates the test run. The wrapper resolves the checker under `ANDROID_CHECK_ROOT` if set, otherwise under `C:\Dev\Android-check`. An explicit invalid root fails. Device execution depends on the APK variant, selected device, test filter and test-runner arguments.

## Testing and evidence

### Current test architecture

The source-set counts in the [snapshot](#scope-and-source-snapshot) include fixtures and helpers. `sharedTest` is available to both JVM and Android tests. The external optimized driver has seven test methods, and CI selects two. The checked-in Maestro suite has 19 regular scenarios, one onboarding scenario and a shared launcher fixture.

Representative shared support includes [CounterHistoryTestSupport.kt](app/src/test/java/com/finnvek/knittools/repository/CounterHistoryTestSupport.kt) for MockK counter/history recording, [ContrastTestSupport.kt](app/src/test/java/com/finnvek/knittools/ui/theme/ContrastTestSupport.kt) for luminance and contrast, [ViewTestSupport.kt](app/src/androidTest/java/com/finnvek/knittools/ui/ViewTestSupport.kt) for Android View traversal, [BackupTestContext.kt](app/src/androidTest/java/com/finnvek/knittools/ui/screens/backup/BackupTestContext.kt) for fixture-owned storage, and [CounterActivityTestFixture.kt](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/CounterActivityTestFixture.kt) for shared Activity/Compose/database setup.

| Mechanism | Representative current source | What it verifies / limit |
| --- | --- | --- |
| Pure JVM domain tests | [domain/calculator](app/src/test/java/com/finnvek/knittools/domain/calculator), [domain/model](app/src/test/java/com/finnvek/knittools/domain/model) | Arithmetic/overflow, labels, timing, URLs, payload/page geometry, row mapping and units; no platform PDF/provider/Room runtime |
| Repository JVM tests | [repository](app/src/test/java/com/finnvek/knittools/repository) | Transaction contracts, fake DAO failures, main/history/link/session/notes/usage results and stale actions; fakes are not SQLite FK/trigger proof |
| Coroutines/ViewModels | [ui/screens](app/src/test/java/com/finnvek/knittools/ui/screens) | State reducers, restoration, selected-context races, loading, cancellation and aggregates with test schedulers/MockK/Turbine |
| Billing/trial JVM | [billing](app/src/test/java/com/finnvek/knittools/billing), [pro](app/src/test/java/com/finnvek/knittools/pro) | Clock/tamper/boot boundaries, purchase recovery/readiness/ack states; not real Play Console/backend validation |
| Backup JVM | [data/backup](app/src/test/java/com/finnvek/knittools/data/backup) | ZIP structure, hashes/budgets/identity rewriting, provider deadlines/admission/rejection/late work with controlled fakes |
| Real Room instrumentation | [data/local](app/src/androidTest/java/com/finnvek/knittools/data/local), [repository](app/src/androidTest/java/com/finnvek/knittools/repository) | Migrations, FKs/triggers, coherent snapshots/concurrency, all-table replacement and rollback on Android SQLite |
| Compose instrumentation | [ui/screens](app/src/androidTest/java/com/finnvek/knittools/ui/screens), [ui/components](app/src/androidTest/java/com/finnvek/knittools/ui/components) | Route/back, dialogs/sheets, counter/session/usage/reader interaction, focus and semantics; only the actual executed configuration is proven |
| Rendering/storage instrumentation | [data/storage](app/src/androidTest/java/com/finnvek/knittools/data/storage) | Android renderer/canvas/storage behavior, bounded PDF/image processing |
| Localization/accessibility | Resource/source contracts, `YarnUsageLocalizationTest`, image-button semantics and usage-focus tests | Names/format rules/ICU plurals/selected semantics; not native-language editorial quality or universal 200% layout fit |
| Source-contract tests | [ArchitectureSingleSourceSourceTest.kt](app/src/test/java/com/finnvek/knittools/ArchitectureSingleSourceSourceTest.kt), UI/release/ownership source tests | Specific structural/textual decisions; intentionally different from executing those user flows |
| Baseline Profile | [baselineprofile/src](baselineprofile/src) | Empty and populated startup fixtures plus core workflows. Cold-start timing is a separate four-case macrobenchmark |
| Optimized external runtime driver | [OptimizedSmokeTest.kt](baselineprofile/src/benchmarkRelease/java/com/finnvek/knittools/baselineprofile/OptimizedSmokeTest.kt), [optimized-smoke.ps1](tools/optimized-smoke.ps1) | UiAutomator against a non-debuggable R8/resource-shrunk test artifact; helper checks package/manifest/APK/driver/mapping identity and expected executed-test count; disposable emulator only |

Migration-specific instrumentation covers layered annotations (17), availability rebuild (19), bookmarks/guides (20), active sessions (21), project documents (22), folders (23), and broader migration paths. Schema-24 usage/schema-25 completion source/export/backup tests add their own boundaries; do not label every schema change as freshly instrumented from file existence.

Counter/session tests cover actual main-value rereads, concurrent writes, Undo eligibility, linked deltas, active checkpoint and recovery token idempotence. Real Room snapshot tests exercise cancellation releasing writers, project deletion/history replacement between batches and keyset filtering. Backup tests include 10,000/10,001/100,000 accepted sessions, 100,001 rejection, identity/annotation/file failures, and provider ownership. Native history is retained; the admission ceiling does not truncate older oversize histories.

### Maestro visible UI flows

The checked-in [Maestro suite](.maestro/README.md) contains 19 normal-debug flows, one isolated first-launch flow, a PowerShell runner and a two-page PDF fixture. The main runner omits the Ravelry sign-in flow unless `-IncludeLive` is supplied. The runner requires an emulator serial and verifies the AVD name `KnitToolsMaestro`. Each flow clears its target app data. Normal debug uses `com.finnvek.knittools` with demo data/Pro unlock. First launch uses `-Pknittools.isolatedTest=onboarding` and `com.finnvek.knittools.onboardingpreview` with simulated prices and disabled real billing/network services.

`.maestro/run.ps1 -Device <serial>` runs the main suite and stages/registers the fixture in Downloads. Add `-Onboarding` to select the first-launch flow. The runner sorts the selected YAML files and writes JUnit XML and diagnostic output under ignored `reports/maestro/`. The system PDF picker and drawing gesture have device-specific coordinates. The backup flow uses a fresh filename for the run, and the camera flows use the disposable emulator's camera feed. The relevant flows assert a reopened value or history row after restart.

| Flow | Observable behavior covered by the November 14 receipt |
| --- | --- |
| `01-project-counter` | Project creation, increment/decrement, Undo and zero clamp. Explicit session survives restart and saves history showing 0 to 2 |
| `02-calculators` | Numeric results for Increase/Decrease, Cast On and Yarn Estimator |
| `03-web-pattern` | Invalid URL rejection, save and persistence |
| `04-yarn` | Yarn creation, quantity increment and persistence |
| `05-library-reference` | Needles, size charts, abbreviations, chart symbols, progress photos and opening Insights |
| `06-settings-guide` | Light/dark themes, five guide topics and backup entry |
| `07-notes` | Replace notes, autosave and reopen |
| `08-folders` | Create folder and create a project in the selected folder |
| `09-pdf` | Import two pages, bookmark, change the counter from the viewer, draw a mark, export and reopen |
| `10-measurements` | Convert 25.4 cm to 10 in, copy, and reject invalid numeric input |
| `11-extra-counter-reminder` | Add extra counter, save reminder, trigger it at row 2 and dismiss it |
| `12-language` | English to Finnish to English, with persisted choice |
| `13-backup` | Export count 1, change it to 2, restore this run's archive and verify count 1 |
| `14-pro-trial` | Start local trial and see its state on Pro and Settings after restart without Play purchase information |
| `15-project-lifecycle` | Create crochet project at round 8, increment, complete, reopen and delete |
| `16-photo` | Capture a progress photo, see it with the count and reopen it |
| `17-project-yarn` | Add project yarn, calculate 125 m remaining from 200 m allocated and 75 m used, and verify persistence |
| `18-ravelry-browser` | Load the live sign-in page and return to Tools |
| `19-photo-pdf` | Convert a camera image into a one-page project PDF and reopen it |
| `onboarding/01-first-launch` | Welcome journey, crochet selection, counter demonstration, first project, free continuation and subsequent launch |

The dated receipt used Maestro CLI 2.12.0 on an API 32 Pixel 4 emulator, around 393 dp at normal font size. Main XML records 18 passes and one system-picker scrolling failure. The corrected PDF flow and onboarding each have a separate passing XML. Thus 20 distinct flows have a passing execution across those receipts. The main suite retains its original failure. The report also records successful debug/preview builds and app ktlint. The recorded PDF inspection confirmed two exported pages and a visible red annotation on page 2, with the original fixture hash preserved. Evidence lives in local `reports/maestro/report.md`, `main.xml`, `pdf-rerun.xml` and `onboarding.xml`.

This coverage gives one-device evidence for the listed user actions. Production entitlement limits, real Play purchases and restore, trial expiry, Ravelry account login/downloads, widget interaction, complete Insights arithmetic, other languages and screen configurations, physical camera behavior and all file or annotation formats require their own evidence. Keep production data and packages out of destructive test setup. The project restricts repeating the previously completed 320 dp, 200% font, combined and TalkBack checks without an explicit request.

### Feature-to-test ownership map

Follow a test name to its source. The path identifies the execution environment. Look under `src/test` for JVM tests, `src/androidTest` for instrumented tests, and `baselineprofile` for the external driver. Where a class name exists in both app test source sets, the table links each file separately. Execution results are listed in [dated test and release evidence](#dated-test-and-release-evidence).

| Behavior / realistic failure path | Current owning tests |
| --- | --- |
| Active-project quota and reopening races | [ActiveProjectPolicyTest](app/src/test/java/com/finnvek/knittools/repository/ActiveProjectPolicyTest.kt), [ActiveProjectPolicyRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/ActiveProjectPolicyRoomTest.kt), isolated [ActiveProjectPolicyRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ActiveProjectPolicyRuntimeTest.kt), [CounterReactivationPolicyTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterReactivationPolicyTest.kt) |
| Onboarding persistence, initialization and backup markers | [OnboardingStateRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/OnboardingStateRepositoryTest.kt), [LastProjectCraftPreferenceTest](app/src/test/java/com/finnvek/knittools/data/datastore/LastProjectCraftPreferenceTest.kt), backup ViewModel tests; onboarding state is separate from backup contents |
| Eight-step onboarding, draft restoration, receipt idempotence and PDF cleanup | [OnboardingDraftTest](app/src/test/java/com/finnvek/knittools/domain/model/OnboardingDraftTest.kt), [OnboardingViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingViewModelTest.kt), [OnboardingProjectRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/OnboardingProjectRoomTest.kt), [OnboardingPdfStorageTest](app/src/test/java/com/finnvek/knittools/data/storage/OnboardingPdfStorageTest.kt), [OnboardingNavigationTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingNavigationTest.kt), [OnboardingScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingScreenTest.kt); project commit and DataStore completion are separate failure boundaries |
| Toolbox selection order/animation and price modes | [OnboardingToolboxTest](app/src/test/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingToolboxTest.kt), [OnboardingToolboxAnimationTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingToolboxAnimationTest.kt), [OnboardingPricePolicyTest](app/src/test/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingPricePolicyTest.kt), [OnboardingPreviewTest](app/src/test/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingPreviewTest.kt), [AdaptiveOnboardingLayoutTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/onboarding/AdaptiveOnboardingLayoutTest.kt); preview and real purchase are separate paths |
| Starting count, target, pending draft compatibility and creation form | [ProjectStartValuesTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ProjectStartValuesTest.kt), [CounterRepositoryCreateProjectTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryCreateProjectTest.kt), [ProjectCreationActionsTest](app/src/test/java/com/finnvek/knittools/ui/screens/project/ProjectCreationActionsTest.kt), [ProjectCreationStateTest](app/src/test/java/com/finnvek/knittools/ui/screens/project/ProjectCreationStateTest.kt), [ProjectDetailsSheetTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/ProjectDetailsSheetTest.kt); real Room and isolated policy cases in [ActiveProjectPolicyRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/ActiveProjectPolicyRoomTest.kt) / [ActiveProjectPolicyRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ActiveProjectPolicyRuntimeTest.kt) |
| Projects start-state eligibility, dismissal, Tools and local demo | [ProjectsStartStateViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/project/ProjectsStartStateViewModelTest.kt), [ProjectFoldersScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/project/ProjectFoldersScreenTest.kt), [WelcomeExampleCardTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/WelcomeExampleCardTest.kt); no repository writes from the example and once-per-process demo analytics |
| Backup and reading-line notices | [ContextualNoticeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/project/ContextualNoticeTest.kt) covers the seven-day threshold, project presence, successful export, persisted Skip, reader blockers, enabling follow and English/Finnish action alignment. [OnboardingStateRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/OnboardingStateRepositoryTest.kt) covers persisted setup and legacy-key removal |
| Project setup across visits | [ProjectSetupProgressTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ProjectSetupProgressTest.kt), [CounterProjectSetupTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterProjectSetupTest.kt), [ProjectSetupListTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/project/ProjectSetupListTest.kt), [ProjectSetupNavigationTest](app/src/androidTest/java/com/finnvek/knittools/ui/navigation/ProjectSetupNavigationTest.kt) cover setup facts, persistence, return to a reused entry and navigation to the Work Session action |
| Bundled guide content, actions and graph ownership | [GuideContentTest](app/src/test/java/com/finnvek/knittools/ui/screens/guide/GuideContentTest.kt), [GuideResourcesSourceTest](app/src/test/java/com/finnvek/knittools/GuideResourcesSourceTest.kt), [GuideViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/guide/GuideViewModelTest.kt), [GuideScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/guide/GuideScreenTest.kt), [GuideNavigationTest](app/src/androidTest/java/com/finnvek/knittools/ui/navigation/GuideNavigationTest.kt); topic round trips, unknown-topic fallback, all actions, loaded project selection, stale-entry rejection, Pro readiness and reset feedback |
| Contextual Pro marker states, contrast and semantics | [ProActionAccessTest](app/src/test/java/com/finnvek/knittools/pro/ProActionAccessTest.kt), [ProMarkerContrastTest](app/src/test/java/com/finnvek/knittools/ui/theme/ProMarkerContrastTest.kt), [ProMarkerTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/ProMarkerTest.kt), [UiConsistencySourceTest](app/src/test/java/com/finnvek/knittools/ui/UiConsistencySourceTest.kt); context/status/readiness/flag matrix, shared resolver calls and unchanged exception lists |
| Pro consumer readiness, discovery and widget pinning | [ProPresentationConsumersTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/ProPresentationConsumersTest.kt), [ProjectFoldersScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/project/ProjectFoldersScreenTest.kt), [CounterProActionsTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/CounterProActionsTest.kt), [CounterProReadinessTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterProReadinessTest.kt), [CounterWidgetPinHostTest](app/src/test/java/com/finnvek/knittools/data/widget/CounterWidgetPinHostTest.kt); unfiltered project quota, independent marker/control readiness, merged action semantics, visible gated actions and supported/unsupported/declined pin requests |
| Committed completion events and next-project action | [CounterRepositoryCelebrationTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryCelebrationTest.kt), [CounterCompletionCelebrationTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterCompletionCelebrationTest.kt), [ProjectListCompletionCelebrationTest](app/src/test/java/com/finnvek/knittools/ui/screens/project/ProjectListCompletionCelebrationTest.kt) and [ProjectCompletedSheetTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/project/ProjectCompletedSheetTest.kt) cover the event snapshot, consumption and ordinary creation handoff |
| Trial journey facts, progress, start queue and three-day notice | [TrialJourneyStateRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/TrialJourneyStateRepositoryTest.kt), [TrialThreeDayNoticeTest](app/src/test/java/com/finnvek/knittools/pro/TrialThreeDayNoticeTest.kt), [OnboardingStateRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/OnboardingStateRepositoryTest.kt), [ProjectCounterRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/ProjectCounterRepositoryTest.kt), [TrialJourneyStartViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/pro/TrialJourneyStartViewModelTest.kt), [InsightsTrialJourneyTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsTrialJourneyTest.kt), [PatternImageImportViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/pattern/PatternImageImportViewModelTest.kt), [TrialJourneyUiTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pro/TrialJourneyUiTest.kt), [TrialJourneyPresentationTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pro/TrialJourneyPresentationTest.kt), [TrialJourneyNavigationTest](app/src/androidTest/java/com/finnvek/knittools/ui/navigation/TrialJourneyNavigationTest.kt), [TrialNoticeRestorationTest](app/src/androidTest/java/com/finnvek/knittools/pro/TrialNoticeRestorationTest.kt); real loading, half-open trial window, active-project targeting, markers, successful-start queueing, actual visible/import completion, modal settling/focus, restored direct actions, atomic claims, persistence failure and notice recreation without repeat claims. Execution receipts are tracked separately in `reports/onboarding-implementation/PROGRESS.md` |
| Onboarding resource lifecycle | [OnboardingResourcesSourceTest](app/src/test/java/com/finnvek/knittools/OnboardingResourcesSourceTest.kt), [BrazilianPortugueseLocaleContractTest](app/src/test/java/com/finnvek/knittools/BrazilianPortugueseLocaleContractTest.kt), [ReferenceResourceLocalizationTest](app/src/test/java/com/finnvek/knittools/ReferenceResourceLocalizationTest.kt), [OnboardingLocalePresentationTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/OnboardingLocalePresentationTest.kt); configured locale parity, types/placeholders/plurals/comments and live consumers; no MissingTranslation suppression |
| Next step editor, Continue card, concurrent writes and restore | [NextStepRuntimeTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/NextStepRuntimeTest.kt), [CounterRepositoryMainCounterChangeTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryMainCounterChangeTest.kt), [CounterHistoryRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/CounterHistoryRoomTest.kt), [BackupRepositoryTest](app/src/androidTest/java/com/finnvek/knittools/repository/BackupRepositoryTest.kt) |
| Lost count? timeline, localized correction input, stale saves and on-device interaction | [CountRecoveryPresentationTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/ui/screens/counterhistory/CountRecoveryPresentationTest.kt), [CountCorrectionInputTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/ui/screens/counterhistory/CountCorrectionInputTest.kt), [CountRecoveryViewModelTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/ui/screens/counterhistory/CountRecoveryViewModelTest.kt), [CountRecoveryRuntimeTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/counterhistory/CountRecoveryRuntimeTest.kt) |
| Primary PDF shortcut and progress-photo presentation | [CounterPdfShortcutTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/CounterPdfShortcutTest.kt), [ProgressPhotoDiscoverabilityTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ProgressPhotoDiscoverabilityTest.kt), [PhotoCaptionPreviewTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/ui/screens/counter/PhotoCaptionPreviewTest.kt), [PhotoViewportStateTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/ui/screens/counter/PhotoViewportStateTest.kt) |
| Pattern image review, adjustment geometry and rendered page order | [PatternImageReviewRuntimeTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternImageReviewRuntimeTest.kt), [PatternImageAdjustmentTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/domain/model/PatternImageAdjustmentTest.kt), [ImagePagePdfWriterTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/data/storage/ImagePagePdfWriterTest.kt) |
| Yarn image inspection and readable project and Library actions | [YarnPhotoPreviewTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/yarncard/YarnPhotoPreviewTest.kt), [ProjectYarnCardPresentationTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ProjectYarnCardPresentationTest.kt), [MyYarnTypographyTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/library/MyYarnTypographyTest.kt) |
| Navigation typography and Library guide visibility events | [BottomNavigationTypographyTest](app/src/androidTest/java/com/finnvek/knittools/ui/navigation/BottomNavigationTypographyTest.kt), [LibraryReadingGuideAnalyticsTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/LibraryReadingGuideAnalyticsTest.kt) |
| Play ownership, recreated widget launches and export grants | [ProManagerTest](app/src/test/java/com/finnvek/knittools/pro/ProManagerTest.kt), [CounterLaunchValidationTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/CounterLaunchValidationTest.kt), [DocumentExportDestinationTest](https://github.com/Insaner1980/KnitTools/blob/67ce9478ae8610f15a3149108325e6bc1394f3a9/app/src/test/java/com/finnvek/knittools/data/storage/DocumentExportDestinationTest.kt) |
| Current-row main writes, Undo and widget semantics | [CounterRepositoryMainCounterChangeTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryMainCounterChangeTest.kt), [CounterHistoryRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/CounterHistoryRoomTest.kt), [CounterRepositoryWidgetActionTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryWidgetActionTest.kt), [CounterMainWriteResultTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterMainWriteResultTest.kt) |
| Snapshot-backed Undo, clock reversal and late observation | [CounterUndoIntegrityRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/CounterUndoIntegrityRoomTest.kt), [CounterSessionUndoTest](app/src/test/java/com/finnvek/knittools/repository/CounterSessionUndoTest.kt), [CounterHistoryContractTest](app/src/test/java/com/finnvek/knittools/CounterHistoryContractTest.kt), [CounterUndoSourceTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterUndoSourceTest.kt) and counter ViewModel tests cover actual linked deltas, same-session/interval row accounting and forward-only elapsed time |
| Reset, session boundaries and failed optimistic counts | [CounterLogicTest](app/src/test/java/com/finnvek/knittools/domain/calculator/CounterLogicTest.kt), [CounterRepositoryActiveSessionTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryActiveSessionTest.kt) and [MainCounterStepViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/MainCounterStepViewModelTest.kt) cover Reset at zero, Undo of a pre-session reset and rollback to the last confirmed count when both change and readback fail |
| Main step parsing, whole-tap Undo and isolated persistence | [CounterLogicTest](app/src/test/java/com/finnvek/knittools/domain/calculator/CounterLogicTest.kt) (1–99 parsing/rejections, arithmetic bounds and whole-step changes); [CounterRepositoryMainCounterChangeTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryMainCounterChangeTest.kt) (step setter validation, missing project, exact DAO write/transaction; canonical count mutations) |
| Main step async save, failure/retry, stale selection and feedback | [MainCounterStepViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/MainCounterStepViewModelTest.kt) (actual clamped feedback, step-1/no-op suppression, failed/retried write, intervening count observation, switched/reopened selection, selection change before coroutine start, cancellation/unlocked retry, invalid/stale requests) |
| Main step sheet and control hit regions | [MainCounterStepSheetTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/MainCounterStepSheetTest.kt) (preset/custom exclusivity, invalid input, failed-save retry and disposal cancellation; en/fi/de × both themes at combined 320 dp/200%); [CounterTouchBoundsTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/CounterTouchBoundsTest.kt) (×1/×5/×99, control separation/semantics, ring opening and narrow/large-font configurations) |
| Session anchors, recovery, completion/deletion choices | [ActiveSessionTimingTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ActiveSessionTimingTest.kt), [CounterRepositoryActiveSessionTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryActiveSessionTest.kt), [WorkSessionComposeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/WorkSessionComposeTest.kt), [ActiveSessionProcessTest](app/src/androidTest/java/com/finnvek/knittools/repository/ActiveSessionProcessTest.kt) |
| Completion events and Insights filtering | [ProjectCompletionContractTest](app/src/test/java/com/finnvek/knittools/ProjectCompletionContractTest.kt), [InsightsCompletionModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsCompletionModelTest.kt), [InsightsCompletionViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsCompletionViewModelTest.kt), [InsightsCompletionSectionTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/insights/InsightsCompletionSectionTest.kt) |
| Folder uniqueness, moves, restoration and SQL behavior | [ProjectFolderRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/ProjectFolderRepositoryTest.kt), [ProjectFolderDatabaseTest](app/src/androidTest/java/com/finnvek/knittools/data/local/ProjectFolderDatabaseTest.kt), [ProjectFolderRepositoryIntegrationTest](app/src/androidTest/java/com/finnvek/knittools/repository/ProjectFolderRepositoryIntegrationTest.kt), [ProjectFoldersViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/project/ProjectFoldersViewModelTest.kt) |
| Counter/form domain rules and shaping cadence | [ProjectCounterLogicTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ProjectCounterLogicTest.kt), [ProjectCounterRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/ProjectCounterRepositoryTest.kt), [AddCounterFormValidationTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/AddCounterFormValidationTest.kt), [ShapingCounterSourceTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/ShapingCounterSourceTest.kt), [RepeatSectionLogicTest](app/src/test/java/com/finnvek/knittools/domain/calculator/RepeatSectionLogicTest.kt) |
| Notes drafts, concurrent base merge and failure | [CounterRepositoryNotesMergeTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryNotesMergeTest.kt), [NotesEditorViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/notes/NotesEditorViewModelTest.kt), [NotesEditorFailureTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/notes/NotesEditorFailureTest.kt) |
| Project yarn note identity, normalization and concurrent writes | [ProjectYarnNoteEditRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/ProjectYarnNoteEditRoomTest.kt): same-row update and database reopen, linked/unlinked usage preservation, invalid name, failure before commit, cancellation before/after commit, competing editable fields/deletion/Save to My Yarn, ownership checks and simultaneous editors |
| Project yarn note editor state and accessibility | [ProjectYarnNoteEditViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/ProjectYarnNoteEditViewModelTest.kt): project guard, no Pro check, failure results and cancellation propagation; [ProjectYarnNoteEditUiTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ProjectYarnNoteEditUiTest.kt): prefill, Cancel, save/reopen, validation/retry, conflict/missing errors, pending-save dismissal guard, keyboard/scrolling, 48 dp touch targets, text fit and native accessibility focus; en/fi/de × both themes, with 320 dp, 200% font and their combination in the device matrix |
| Yarn reciprocal links, replacement photo and usage revisions | [YarnCardRepositoryDomainApiTest](app/src/test/java/com/finnvek/knittools/repository/YarnCardRepositoryDomainApiTest.kt), [YarnCardPhotoReplacementTest](app/src/test/java/com/finnvek/knittools/repository/YarnCardPhotoReplacementTest.kt), ProjectYarnUsageRepositoryTest ([instrumented](app/src/androidTest/java/com/finnvek/knittools/repository/ProjectYarnUsageRepositoryTest.kt), [JVM](app/src/test/java/com/finnvek/knittools/repository/ProjectYarnUsageRepositoryTest.kt)) (JVM and Android), usage focus/runtime/localization tests |
| PDF relation ownership, primary constraints and selection | [ProjectDocumentRepositoryTest](app/src/test/java/com/finnvek/knittools/repository/ProjectDocumentRepositoryTest.kt), [ProjectDocumentDatabaseTest](app/src/androidTest/java/com/finnvek/knittools/data/local/ProjectDocumentDatabaseTest.kt), [ProjectDocumentRuntimeIntegrationTest](app/src/androidTest/java/com/finnvek/knittools/repository/ProjectDocumentRuntimeIntegrationTest.kt), [PatternViewerViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerViewModelTest.kt) |
| Guides, mapping, bookmarks and document lifecycle | [ReadingLineLocationResolverTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ReadingLineLocationResolverTest.kt), [RowMappingParserTest](app/src/test/java/com/finnvek/knittools/domain/calculator/RowMappingParserTest.kt), [PatternBookmarkLifecycleTest](app/src/androidTest/java/com/finnvek/knittools/data/local/PatternBookmarkLifecycleTest.kt), [PatternReadingAssistanceComposeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternReadingAssistanceComposeTest.kt) |
| PDF display, annotation retry and Clear Page Undo | [PatternViewerTopBarTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerTopBarTest.kt), [PatternAnnotationViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModelTest.kt), [PatternAnnotationCommandTest](app/src/test/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationCommandTest.kt), and real Room PatternAnnotationPageBudgetTest ([instrumented](app/src/androidTest/java/com/finnvek/knittools/repository/PatternAnnotationPageBudgetTest.kt), [JVM](app/src/test/java/com/finnvek/knittools/domain/model/PatternAnnotationPageBudgetTest.kt)) |
| Schema 30 preserved data and null designer | [MigrationTest](app/src/androidTest/java/com/finnvek/knittools/data/local/MigrationTest.kt) and [BackupRepositoryTest](app/src/androidTest/java/com/finnvek/knittools/repository/BackupRepositoryTest.kt); migration and restored older snapshots exercise different inputs |
| Annotation normalization, context races, pressure and budgets | [PatternAnnotationPayloadCodecTest](app/src/test/java/com/finnvek/knittools/domain/model/PatternAnnotationPayloadCodecTest.kt), [PatternAnnotationGeometryTest](app/src/test/java/com/finnvek/knittools/domain/calculator/PatternAnnotationGeometryTest.kt), [PatternAnnotationEditingTest](app/src/test/java/com/finnvek/knittools/domain/calculator/PatternAnnotationEditingTest.kt) (including a text box dragged to the page edge with size, text and colors preserved), [PatternAnnotationEditorContextTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationEditorContextTest.kt), [PatternAnnotationInputPressureTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationInputPressureTest.kt), page-budget tests |
| Existing text annotation editing, raw payload preservation and stale writes | [PatternAnnotationPayloadCodecTest](app/src/test/java/com/finnvek/knittools/domain/model/PatternAnnotationPayloadCodecTest.kt), [PatternAnnotationTextRoomTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationTextRoomTest.kt) with `AnnotationTextTestFixture`: validation, identity/style/unknown-field preservation, database reopen, cancel, permissions, history, stale context/deletion and commit/cancellation boundaries |
| Text editor interaction, translations and accessibility | [PatternAnnotationTextUiTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationTextUiTest.kt): real toolbar/ViewModel/Room wiring, prefill, Save/Cancel, Undo/Redo, read-only master, concurrent-write error/draft retention, keyboard/scrolling, touch bounds, text fit and native accessibility focus |
| PDF/image import and bounded raster export | [PatternDocumentFilesTest](app/src/test/java/com/finnvek/knittools/data/storage/PatternDocumentFilesTest.kt), [PatternImageImportViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/pattern/PatternImageImportViewModelTest.kt), [PatternImagePdfPipelineTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternImagePdfPipelineTest.kt), [PatternDocumentStoragePdfImportTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternDocumentStoragePdfImportTest.kt), [PatternPdfExporterTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternPdfExporterTest.kt) and [PatternPdfExportBudgetTest](app/src/test/java/com/finnvek/knittools/data/storage/PatternPdfExportBudgetTest.kt) cover staging, renderer checks, budget refusal and cleanup after cancellation or provider failure |
| Backup structure, limits, rollback, provider admission/deadline | [BackupArchiveTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupArchiveTest.kt), [BackupZipStructureTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupZipStructureTest.kt), [BackupProviderAdmissionTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupProviderAdmissionTest.kt), [BackupProviderDeadlineTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupProviderDeadlineTest.kt), [BackupRepositoryTest](app/src/androidTest/java/com/finnvek/knittools/repository/BackupRepositoryTest.kt), [BackupRestoreProcessTest](app/src/androidTest/java/com/finnvek/knittools/repository/BackupRestoreProcessTest.kt) |
| Equal-byte PDF copies and restored link identity | [BackupFilesTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupFilesTest.kt), [BackupArchiveTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupArchiveTest.kt), [BackupIdentityMapTest](app/src/test/java/com/finnvek/knittools/data/backup/BackupIdentityMapTest.kt) and [BackupRepositoryTest](app/src/androidTest/java/com/finnvek/knittools/repository/BackupRepositoryTest.kt). Use the process test to investigate durability around publication/commit, and check which interruption it actually induces |
| Shared text/PDF intent queue and restoration | [PatternShareCoordinatorViewModelTest](app/src/test/java/com/finnvek/knittools/ui/navigation/PatternShareCoordinatorViewModelTest.kt), [PatternShareIntentRestoreTest](app/src/androidTest/java/com/finnvek/knittools/PatternShareIntentRestoreTest.kt), [IncomingPdfViewModelTest](app/src/test/java/com/finnvek/knittools/ui/navigation/IncomingPdfViewModelTest.kt), [ExternalActivityResultOwnershipTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ExternalActivityResultOwnershipTest.kt); distinguish original-Intent/saved-state reconstruction, stale-URI callback rejection and controlled owner cancellation from actual OS process-kill evidence |
| Ravelry browser navigation, restoration, renderer loss and downloads | [RavelryLinksTest](app/src/test/java/com/finnvek/knittools/ui/screens/ravelry/RavelryLinksTest.kt), [RavelryBrowserNavigationTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/ravelry/RavelryBrowserNavigationTest.kt), [RavelryBrowserStateTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/ravelry/RavelryBrowserStateTest.kt), [RavelryRendererLossTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/ravelry/RavelryRendererLossTest.kt), [RavelryBrowserSourceTest](app/src/test/java/com/finnvek/knittools/RavelryBrowserSourceTest.kt), [WebPdfDownloaderTest](app/src/test/java/com/finnvek/knittools/data/remote/WebPdfDownloaderTest.kt); bounded eligible history and stale-instance rejection are distinct from live site/login behavior |
| General website validation/external intents | [WebPatternUrlTest](app/src/test/java/com/finnvek/knittools/domain/model/WebPatternUrlTest.kt), [WebPatternRepositoryRoomTest](app/src/androidTest/java/com/finnvek/knittools/repository/WebPatternRepositoryRoomTest.kt), [ExternalWebLinkIntentTest](app/src/androidTest/java/com/finnvek/knittools/ui/platform/ExternalWebLinkIntentTest.kt), editor route/screen tests |
| Play/trial/readiness failure paths | [BillingManagerTest](app/src/test/java/com/finnvek/knittools/billing/BillingManagerTest.kt), [BillingRecoveryTest](app/src/test/java/com/finnvek/knittools/billing/BillingRecoveryTest.kt), [TrialManagerTest](app/src/test/java/com/finnvek/knittools/pro/TrialManagerTest.kt), [ProManagerTest](app/src/test/java/com/finnvek/knittools/pro/ProManagerTest.kt), [WidgetReadinessRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/pro/WidgetReadinessRuntimeTest.kt) |
| Checkout disconnect and acknowledge/restore races | [BillingRecoveryTest](app/src/test/java/com/finnvek/knittools/billing/BillingRecoveryTest.kt) covers host return before reconciliation, recovery from cancelling the latest ownership query, and deferred acknowledgement retry. Live Play uses separate verification |
| Launch quote validity, refresh, explicit re-tap and shared price UI | [OneTimePurchaseOfferTest](app/src/test/java/com/finnvek/knittools/billing/OneTimePurchaseOfferTest.kt), [BillingPriceRefreshTest](app/src/test/java/com/finnvek/knittools/billing/BillingPriceRefreshTest.kt), [LaunchPriceTagTest](app/src/test/java/com/finnvek/knittools/ui/components/LaunchPriceTagTest.kt), [LaunchPriceTagUiTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/LaunchPriceTagUiTest.kt); finite eligible launch versus regular offers, expiry/generation and presentation |
| Visual semantics/design contracts | [UiConsistencySourceTest](app/src/test/java/com/finnvek/knittools/ui/UiConsistencySourceTest.kt), [CounterTouchBoundsTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/CounterTouchBoundsTest.kt), [SegmentedToggleTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/SegmentedToggleTest.kt), [SheetTitleTest](app/src/androidTest/java/com/finnvek/knittools/ui/components/SheetTitleTest.kt), [ProjectListContrastTest](app/src/test/java/com/finnvek/knittools/ui/theme/ProjectListContrastTest.kt), palette/font-fallback tests |
| Gauge canonical precision and restoration | [MeasurementCalculatorTest](app/src/test/java/com/finnvek/knittools/domain/calculator/MeasurementCalculatorTest.kt), [MeasurementNumberParserTest](app/src/test/java/com/finnvek/knittools/domain/calculator/MeasurementNumberParserTest.kt), [GaugeViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/gauge/GaugeViewModelTest.kt), [GaugeScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/gauge/GaugeScreenTest.kt), [GaugeNavigationRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/gauge/GaugeNavigationRuntimeTest.kt) |
| M1 capacity/placement and exact cast-on repeat choice | [IncreaseDecreaseCalculatorTest](app/src/test/java/com/finnvek/knittools/domain/calculator/IncreaseDecreaseCalculatorTest.kt) expands easy/balanced output for 2–50 stitches in both styles, checks unique valid bars and total stitches; [CastOnCalculatorTest](app/src/test/java/com/finnvek/knittools/domain/calculator/CastOnCalculatorTest.kt) covers 11.6/12.0/12.4 midpoint behavior, edge additions and metric/imperial input |
| Reference ranges, Japanese diameters and shared symbols | [NeedleSizeDataTest](app/src/test/java/com/finnvek/knittools/domain/calculator/NeedleSizeDataTest.kt), [SizeChartDataTest](app/src/test/java/com/finnvek/knittools/domain/calculator/SizeChartDataTest.kt), [ChartSymbolDataTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ChartSymbolDataTest.kt); [SharedAuditSymbolsRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/SharedAuditSymbolsRuntimeTest.kt) exercises production chart/care renderers in both themes; geometry/source coverage is distinct from an independent standards review |
| Historical counter units after label edits | [InsightsCounterUnitsTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsCounterUnitsTest.kt) covers missing units across label and project-filter changes. The Room-backed [InsightsCounterUnitsRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/insights/InsightsCounterUnitsRuntimeTest.kt) starts with Rounds, changes to Repeats during the session and checks that 61 seconds, 10 units and Rounds survive. Later label changes leave row pace hidden for that Rounds session. |
| [Working pace](#working-pace-and-recorded-units) | [InsightsSessionAccumulatorTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsSessionAccumulatorTest.kt) covers empty, Rows-only and missing-unit input and per-project unit agreement. [MinutesPerRowFormatterTest](app/src/test/java/com/finnvek/knittools/domain/calculator/MinutesPerRowFormatterTest.kt) covers unavailable, under-one-minute and rounded results. |
| Stored-zone dates beyond device today | [InsightsSessionZoneRangeTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsSessionZoneRangeTest.kt) covers All Time/week/month/project filters, first-date clamping, active-day denominators, unchanged durations and English compositions; JVM composition is not Android ICU/rendering |
| Relative month plural selection | [InsightsRelativeMonthTextTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/insights/InsightsRelativeMonthTextTest.kt) covers both production last-worked components at 30/59/60/90 days plus day/week controls and Spanish plural selection |
| Regional language integration | [AppLanguageTest](app/src/test/java/com/finnvek/knittools/data/datastore/AppLanguageTest.kt), [BrazilianPortugueseLocaleContractTest](app/src/test/java/com/finnvek/knittools/BrazilianPortugueseLocaleContractTest.kt), [ReferenceResourceLocalizationTest](app/src/test/java/com/finnvek/knittools/ReferenceResourceLocalizationTest.kt), [AppLanguageObservationTest](app/src/androidTest/java/com/finnvek/knittools/data/datastore/AppLanguageObservationTest.kt), [BrazilianPortugueseResourcesTest](app/src/androidTest/java/com/finnvek/knittools/data/datastore/BrazilianPortugueseResourcesTest.kt); tag matching, resources/placeholders, plural categories and platform synchronization |
| Insights snapshot/cancellation/resource behavior | [SessionInsightsDatabaseTest](app/src/androidTest/java/com/finnvek/knittools/data/local/SessionInsightsDatabaseTest.kt), [InsightsQueryCancellationTest](app/src/test/java/com/finnvek/knittools/ui/screens/insights/InsightsQueryCancellationTest.kt), [InsightsDeviceBudgetTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/insights/InsightsDeviceBudgetTest.kt), accumulator/chart/fabric/metrics tests |
| Widget host and refresh | [WidgetHostRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/widget/WidgetHostRuntimeTest.kt), [CounterWidgetDataResolverTest](app/src/test/java/com/finnvek/knittools/widget/CounterWidgetDataResolverTest.kt), [CounterWidgetRefreshTest](app/src/test/java/com/finnvek/knittools/widget/CounterWidgetRefreshTest.kt) |
| Widget launch tokens and Counter entry ownership | [CounterLaunchTokenStoreTest](app/src/test/java/com/finnvek/knittools/data/storage/CounterLaunchTokenStoreTest.kt), [WidgetHostRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/widget/WidgetHostRuntimeTest.kt), [ProjectOverviewNavigationTest](app/src/androidTest/java/com/finnvek/knittools/ui/navigation/ProjectOverviewNavigationTest.kt) |
| Yarn Estimator saved-card prefill and unit formatting | [YarnEstimatorScreenTest](app/src/test/java/com/finnvek/knittools/ui/screens/yarn/YarnEstimatorScreenTest.kt) and [YarnEstimatorTest](app/src/test/java/com/finnvek/knittools/domain/calculator/YarnEstimatorTest.kt) |
| Layout, session controls and title wrapping | [AdaptiveCounterTest](app/src/androidTest/java/com/finnvek/knittools/ui/navigation/AdaptiveCounterTest.kt) covers visible Stop, Undo and completion actions at/past target. [SessionStopTitleTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/SessionStopTitleTest.kt) measures the Finnish Stop heading’s word boundaries. [WorkSessionComposeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/WorkSessionComposeTest.kt), [PatternViewerTopBarTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternViewerTopBarTest.kt), [InsightsCompletionSectionTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/insights/InsightsCompletionSectionTest.kt) and [ControlTrackContrastTest](app/src/test/java/com/finnvek/knittools/ui/theme/ControlTrackContrastTest.kt) cover their respective surfaces |
| Consent delivery/queue revocation, initialization races and data minimization | [PostHogAnalyticsTest](app/src/test/java/com/finnvek/knittools/analytics/PostHogAnalyticsTest.kt), [PostHogAnalyticsConcurrencyTest](app/src/test/java/com/finnvek/knittools/analytics/PostHogAnalyticsConcurrencyTest.kt), [PostHogQueueConsentTest](app/src/test/java/com/finnvek/knittools/analytics/PostHogQueueConsentTest.kt), [PostHogAndroidConsentRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/analytics/PostHogAndroidConsentRuntimeTest.kt), [AutomaticBackupRulesTest](app/src/test/java/com/finnvek/knittools/AutomaticBackupRulesTest.kt); local/real-SDK controlled transport assertions are distinct from vendor delivery/retention |
| Default Compose haptics respect preferences | [PreferenceAwareHapticFeedbackTest](app/src/test/java/com/finnvek/knittools/ui/PreferenceAwareHapticFeedbackTest.kt), [CounterHapticSourceTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterHapticSourceTest.kt); shared long-press gate and explicit counter-vibration policy |
| Privacy preferences and restored edits | Disk-backed choice combinations, legacy usage decisions, stale draft rejection and a returning project owner opening Settings. [PrivacyChoicesTest](app/src/test/java/com/finnvek/knittools/data/datastore/PrivacyChoicesTest.kt), [PrivacyUpgradeRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/onboarding/PrivacyUpgradeRuntimeTest.kt) |
| Offline crash diagnostics and queue ownership | Mixed billing/diagnostic batches, unreadable grants, initialization, withdrawal and isolated process restarts. [PrivacyTransportBackendTest](app/src/test/java/com/finnvek/knittools/analytics/PrivacyTransportBackendTest.kt), [PrivacyStartupRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/analytics/PrivacyStartupRuntimeTest.kt) |
| Database recovery and predecessor attachments | Empty or unreadable database, sidecars, cancelled publication, journal recovery and pruning across restarts. [DatabaseCorruptionPreservationTest](app/src/androidTest/java/com/finnvek/knittools/data/local/DatabaseCorruptionPreservationTest.kt), [BackupRepositoryTest](app/src/androidTest/java/com/finnvek/knittools/repository/BackupRepositoryTest.kt), [BackupRepositoryFailureTest](app/src/test/java/com/finnvek/knittools/repository/BackupRepositoryFailureTest.kt) |
| Simultaneous website metadata edits | Independent edits, conflicting fields, recreation, another intervening save and HTTP warnings on either candidate. [WebPatternEditorViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/library/WebPatternEditorViewModelTest.kt), [WebPatternEditorScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/library/WebPatternEditorScreenTest.kt) |
| PDF source and destination ownership | Declared provider subsection, waiting for an active copy, descriptor-close failure and incomplete writes to empty or existing output. [PatternDocumentStoragePdfImportTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternDocumentStoragePdfImportTest.kt), [PatternPdfExporterTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternPdfExporterTest.kt) |
| Welcome analytics and real SDK delivery | [OnboardingAnalyticsConsentTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/onboarding/OnboardingAnalyticsConsentTest.kt) exercises both switch drafts across rotation, an external policy visit, confirmation and a newer Settings decision. [PostHogLiveDeliveryTest](app/src/androidTest/java/com/finnvek/knittools/analytics/PostHogLiveDeliveryTest.kt) requires explicit opt-in to exercise EU ingestion with synthetic traffic. The controlled queue cases exercise revocation with a local recorder |
| Yarn creation through recreation | [ProjectYarnNoteCreationRestoreTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/counter/ProjectYarnNoteCreationRestoreTest.kt) holds the pending save through Activity recreation and checks that one completed request creates one note |
| Optimized session and launcher widget | [OptimizedSmokeTest](baselineprofile/src/benchmarkRelease/java/com/finnvek/knittools/baselineprofile/OptimizedSmokeTest.kt) includes session save/navigation, real launcher widget interaction and five other flows. CI executes `projectCounterSessionAndNavigation` and `freeGateTrialAndAdaptiveTransitions` |
| Interrupted notes autosave, merge and recovery | [NotesEditorViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/notes/NotesEditorViewModelTest.kt) exercises corrections after a committed save, inline/file size transitions, failure of both final writes and patch/base mismatch. [CancelledNotesMergeRoomTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/notes/CancelledNotesMergeRoomTest.kt) exercises cancellation and merge against real Room. |
| Library errors across navigation and recreation | [LibraryErrorStateTest](app/src/test/java/com/finnvek/knittools/ui/screens/library/LibraryErrorStateTest.kt) exercises cancelled delivery, handled IDs and restored yarn success IDs. [SavedPatternsWebScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/library/SavedPatternsWebScreenTest.kt) exercises errors reported while the list is absent and while another snackbar is queued. |
| Cross-page following and markup gestures | [ReadingLineLocationResolverTest](app/src/test/java/com/finnvek/knittools/domain/calculator/ReadingLineLocationResolverTest.kt) covers forward, reverse and ambiguous brackets. [PatternAnnotationEditingTest](app/src/test/java/com/finnvek/knittools/domain/calculator/PatternAnnotationEditingTest.kt) covers fitting a shape at an edge. [PatternAnnotationPointerCancellationTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationPointerCancellationTest.kt) and [PatternAnnotationInputPressureTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationInputPressureTest.kt) exercise Compose pointer input. |
| Destination ownership and PDF lifetime | [PatternAnnotationViewModelTest](app/src/test/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationViewModelTest.kt) covers cancellation around the annotation read and IO handoff. [PatternPdfExporterTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternPdfExporterTest.kt) covers output cleanup. [PatternImagePdfPipelineTest](app/src/androidTest/java/com/finnvek/knittools/data/storage/PatternImagePdfPipelineTest.kt) exercises per-page streaming. [ProjectDocumentRuntimeIntegrationTest](app/src/androidTest/java/com/finnvek/knittools/repository/ProjectDocumentRuntimeIntegrationTest.kt) covers staged-PDF age and references. |
| Access and displayed state when data changes during an action | [CounterRepositoryDomainApiTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryDomainApiTest.kt) exercises loss of entitlement during imported-PDF preflight. [CounterRepositoryCreateProjectTest](app/src/test/java/com/finnvek/knittools/repository/CounterRepositoryCreateProjectTest.kt) covers ordinary creation, quota and receipt replay. [BillingPriceRefreshTest](app/src/test/java/com/finnvek/knittools/billing/BillingPriceRefreshTest.kt) checks price changes while the surface is absent. [CounterViewModelCompletionTest](app/src/test/java/com/finnvek/knittools/ui/screens/counter/CounterViewModelCompletionTest.kt) checks a committed completion after a newer session action. |
| Independent unit sources and calculation precision | [GaugeScreenTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/gauge/GaugeScreenTest.kt) exercises gauge input fields. [YarnEstimatorScreenTest](app/src/test/java/com/finnvek/knittools/ui/screens/yarn/YarnEstimatorScreenTest.kt) checks skein counts near an imperial rounding boundary. |
| Shared links during editing | [PatternShareQueueRuntimeTest](app/src/androidTest/java/com/finnvek/knittools/ui/screens/library/PatternShareQueueRuntimeTest.kt) covers a queued share during save and a shared Ravelry link while an editor draft is open. |
| Visible local trial while Play lookup fails | Local Maestro `14-pro-trial.yaml` verifies the status surfaces before and after restart. Billing result and persisted trial-state tests cover their separate owners |

Locale source tests now discover configured tags through `ProjectSourceFiles.configuredResourceDirectories()`, translating regional `pt-BR` into Android's `values-pt-rBR` qualifier, and parse all applicable text-resource files. Existing source/UI tests were aligned to recorded counter units, numeric fallbacks for missing units, conditional pace and current resource placement. Runtime fixtures also wait for relevant PDF readiness, scope duplicate selectors, and measure actual rendered text lines; such test repairs do not establish new product behavior.

The Android suite includes destructive/process-style scenarios and opt-in fixture controls. Use the isolated application profiles and explicit runner arguments where required; ordinary connected instrumentation must not be assumed safe against a user's normal app data. The existence of a process probe does not prove that every kill point or all OEM process policies were exercised.

### Running focused tests

From the repository root on Windows, the Gradle wrapper supports the following local targets.

| Target | Typical use |
| --- | --- |
| `.\gradlew.bat :app:testDebugUnitTest --tests "com.finnvek.knittools.domain.calculator.PatternAnnotationEditingTest"` | Run a focused JVM test class for geometry changes |
| `.\gradlew.bat :app:testDebugUnitTest` | Run the ordinary debug JVM suite. Variant-only tests may assume a corresponding test profile |
| `.\gradlew.bat :app:testDebugUnitTest "-Pknittools.isolatedTest=onboarding" --tests "com.finnvek.knittools.ui.screens.onboarding.OnboardingPreviewTest"` | Exercise preview-only JVM behavior with the preview configuration |
| `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest "-Pknittools.isolatedTest=activepolicy"` | Build the isolated app and instrumentation APKs for a selected device and suite |
| `.\gradlew.bat :app:connectedDebugAndroidTest "-Pknittools.isolatedTest=notes" "-Pandroid.testInstrumentationRunnerArguments.notesNavigationIsolated=true" "-Pandroid.testInstrumentationRunnerArguments.class=com.finnvek.knittools.ui.screens.pattern.PatternNotesNavigationRuntimeTest"` | Exercise the notes navigation flow on the selected test device with the isolated notes package. |
| `.\gradlew.bat :app:jacocoDebugUnitTestReport` | Run or reuse the debug JVM tests and generate the JaCoCo report for the configured class set |

The Gradle `--tests` filter accepts a class or method pattern. In Android instrumentation, select the app/driver APK pair, the intended device serial, the runner and class filter consistently. For instance, `ActiveProjectPolicyRuntimeTest` needs the `activepolicy` package. `PatternNotesNavigationRuntimeTest` needs the `notes` package and `notesNavigationIsolated=true`. The network-free profiles isolate destructive fixtures from the ordinary application ID. Preview and normal debug artifacts are written to different locations. [Build variants](#variants-isolated-tests-and-release-admission)

Ordinary debug JVM XML results live under `app/build/test-results/testDebugUnitTest/`. The onboarding profile uses the corresponding results directory below `app/build/onboarding/`. Device test results and runner output identify the executed class, tests run and skips. Gradle task outcomes distinguish a current execution from cache reuse. JaCoCo excludes generated and selected UI, widget, integration and Android-specific classes. Its coverage percentage describes that configured JVM class set.

The repository already exercised 320 dp, 200% font, their combination and TalkBack. Repeat those dedicated device checks only on explicit request for those configurations. Local semantics, preview or resource tests have their own narrower scope. [Repository instructions](AGENTS.md)

### Text annotation editing validation

The owning instrumentation uses [AnnotationTextTestFixture.kt](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/AnnotationTextTestFixture.kt): a uniquely named, file-backed Room database with synthetic project/document/master/overlay data and an assertion that the target package is `com.finnvek.knittools.activepolicytest`. Closing and reopening that database checks persisted state, not just ViewModel memory.

- [PatternAnnotationTextRoomTest.kt](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationTextRoomTest.kt) has 17 cases covering edits, geometry moves and Undo, and preservation of unrelated payload fields, reopen persistence, Cancel and late callbacks, repeated Undo/Redo and delete/restore history, stale Undo, invalid text, project read-only versus Library edit permission, page/document changes, deletion, selection changes and competing text/style/geometry writes. The failure test throws after the update inside an outer real Room transaction, before commit. Separate cancellation tests suspend before commit or after the outer transaction has returned, cancel the operation, and assert both the cancellation result and database contents; the post-commit case also reopens the database. These controlled boundaries do not simulate every process-kill or provider failure.
- [PatternAnnotationTextUiTest.kt](app/src/androidTest/java/com/finnvek/knittools/ui/screens/pattern/PatternAnnotationTextUiTest.kt) has two scenarios for each of en/fi/de/fr × light/dark, giving 16 cases per display configuration. It exercises the production toolbar action wiring with the real ViewModel/repository, long multiline Unicode text, IME visibility, scrolling, text/input and native accessibility focus, minimum 48 dp touch bounds, label fit, read-only behavior and conflict feedback. Instrumentation arguments `textWidth` and `textFontScale` verify the requested device configuration. This is focused editor coverage, not a full PDF-reader journey or spoken TalkBack audit.
- [PatternAnnotationPayloadCodecTest.kt](app/src/test/java/com/finnvek/knittools/domain/model/PatternAnnotationPayloadCodecTest.kt) covers text replacement, unknown-field preservation, escaped Unicode and invalid/oversized/unsupported-version input. Existing `PatternAnnotationPageBudgetTest` and `PatternAnnotationEditorContextTest` remain companion regressions for bounded writes and editor context behavior.

Execution results for earlier builds are listed under [Dated test and release evidence](#dated-test-and-release-evidence). The project forbids repeating its previously completed 320 dp / 200% / TalkBack checks without an explicit request for those checks.

### Dated test and release evidence

| Date and source | Recorded result | Scope |
| --- | --- | --- |
| December 22, source inventory | Compared the reference tree with the exported Room schema, translation keys, route declarations, version catalog and test sources. Checked the isolated chart work separately. | Documentation check only. No Android build, app test, device run, live analytics query or Play submission. |
| November 30, Pixel 9 review request | The locally installed debug build sent the request and the Play review service responded. No rating card appeared. | The device had recorded 47 actions and a prior request. The request flag was temporarily reset for this check and the original preference record was verified afterward. The appearance of the card remains unverified. |
| November 30, Welcome privacy and diagnostics | The local verification report records 56 targeted JVM passes, eight selected instrumentation passes and four crash-grant phases run across processes. Samsung Galaxy A13 (SM-A135F, Android 14/API 34) produced an actual crash and ANR that the SDK placed in its local DataTransport queue. Both Finnish themes were captured. | Isolated packages had no INTERNET permission. Positive delivery-to-queue cases used synthetic cached Firebase settings. Release manifest checks and all 13 release-surface checks passed in that run. A separate offline R8 build initialized Crashlytics after Continue. Firebase Console receipt and a distribution-signed bundle were outside the run. Local record: `reports/welcome-privacy-2026-11-30/VERIFICATION.md`. |
| November 26, local debug checks | The `test-check` manifest records execution of both `:app:testDebugUnitTest` and `:app:connectedDebugAndroidTest` with one connected device. The local `TEST-SM-A135F - 14.xml` for the Samsung device lists 1,251 passes, 49 skips, zero failures and zero errors. | Local manifest `reports/runs/20261126T021941199-03c0cc32/manifest.json` records a dirty worktree based on `0adc6c24` with a stable input fingerprint during the run. Its JVM case count is unverified. Later notes and Library changes postdate this run. |
| November 25, grouped device runs | Focused receipts report 35 backup, 16 PDF export/render, 17 browser navigation/state, 87 Room/document, seven session/widget and six notes cases passing in their respective runs. | In `reports/device-test-handoff-2026-11-25/`, group 05's final combined policy/billing/widget run still records four failures in 41 cases. The narrower widget/billing rerun records five passes. The browser tests use controlled navigation. These totals belong to separate runs and include reruns. |
| November 24, morning release upgrade | 2,799 passed and two profile-only skips in ordinary debug; all three cases in the preview class passed in onboarding mode, for 2,801 distinct passing JVM tests. Debug and release Lint, R8, duplicate-class check and release bundle succeeded. | The earlier local checkout and its build inputs. Local report `reports/julkaisuvalmius-2026-11-24.md` can be absent from a fresh clone. |
| November 24, Samsung Galaxy A13 on Android 14 | 44 selected instrumented tests passed. A synthetic project and count survived an in-place upgrade and process restart. The trial/purchase readiness paths, widget host, PDF import/viewer and selected Compose flows were exercised. | Isolated no-network/no-billing packages. The earlier local report records the exact scope. |
| November 24, same-day follow-up | The local PostHog receiver captured `$app_language = fi` and confirmed that revocation dropped the previous queue. Firebase acknowledged the matching R8 mapping. The synthetic stack frame was retraced locally. Bundletool validated the test-signed AAB. | A separate, later local build. These checks cover consent behavior, mapping receipt and local retracing. The final upload-key-signed artifact and a real received Play crash have no recorded result. [First release checklist](JULKAISUTARKISTUKSET.md) |
| November 20, Gradle wrapper | The manifest reports `:app:testDebugUnitTest` executed and the build succeeded. | Case count was unverified and instrumentation was not run. Local `reports/runs/20261120T195602686-d3cd6e2b/manifest.json`. |
| November 14, Maestro | 18 of 19 main flows passed together. The corrected PDF flow and isolated first launch subsequently passed in focused runs. | Disposable API 32 emulator and the recorded debug/preview builds. Local `reports/maestro/report.md` and JUnit output. [Maestro scope](#maestro-visible-ui-flows) |
| November 13, PostHog | 396 targeted JVM tests, one Android consent UI test and one opt-in live-delivery test passed. The server query matched the three synthetic verification events. | API 36 and the older SDK/isolated controller. The local `reports/posthog-verification/VERIFICATION.md` receipt describes the query and build. |

The earlier November 24 bundle and later test-signed bundle have different hashes. The November 24 checklist tracked Android 17, Android 10, Play internal installation and an outstanding real Crashlytics result under the earlier automatic-reporting configuration. The dated runs cover their revisions and build variants. This reference uses current source for behavior and prior receipts for execution results.

## Source ownership and project references

[AGENTS.md](AGENTS.md) and [CODEX.md](CODEX.md) own the repository's working rules. [CLAUDE.md](CLAUDE.md) describes product wording and visual conventions. Current routes, repositories, migrations, resource values and build configuration supply implementation facts. Historical plans record intent at their dates.

### Repository source map

| Directory / owner | Main implementation responsibilities |
| --- | --- |
| Root `App`, `MainActivity`, `MainActivityTheme` | Hilt startup/cleanup, theme/locale readiness, activity intents, review/update and navigation host |
| `domain/model` | Typed project/craft/count/source/availability/folder/document/session/yarn/annotation models and validation |
| `domain/calculator` | Counter/repeat/timing, numeric measurement/estimation, reference data, geometry/chart/reading-line and increase/decrease rules |
| `data/local` | All 21 entities, DAOs, exported migration chain, schema constraints, safe open helper and SQL chunking |
| `data/datastore` | App preferences and locale migration/safe-read-write mechanisms |
| `data/storage` | App-owned URI boundaries, photo/PDF pipelines, renderer/exporter and counter-launch trust tokens |
| `data/backup` | Logical archive, bounded validation/provider IO, identity/file publication and recovery |
| `data/remote/WebPdfDownloader` | Selected browser PDF HTTPS download only |
| `repository/CounterRepository` | Main project/count/history/session/completion and attachment coordination |
| `repository/ProjectCounterRepository`, `ReminderRepository` | Project-owned counter/reminder validation and mutation results |
| `repository/YarnCardRepository`, `ProjectYarnNoteRepository`, `ProjectYarnUsageRepository` | Reciprocal links, private photos, note-to-card conversion and independent usage amounts |
| `repository/ProjectFolderRepository` | Coherent organization snapshot, folder/membership operations |
| `repository/ProjectDocumentRepository`, `SavedPatternRepository` | Canonical readable relations and Library metadata; shared-PDF reference safety |
| Annotation/layer/bookmark repositories | Ownership/context, bounded normalized payload and reading position commands |
| `ui/navigation` | All routes, graph scoping, incoming PDF/share coordination and safe arguments |
| `ui/screens/project`, `counter`, `session`, `counterhistory`, `notes` | Project workspaces, content sheets, timer decisions and persisted histories/editors |
| `ui/screens/library`, `yarncard`, `pattern`, `ravelry` | Library/detail editors, private reader/markup/import, current website browser |
| `ui/screens/gauge`, `increase`, `caston`, `yarn`, references | Local calculators, canonical edit state and resource-backed references |
| `ui/screens/insights` | Bounded aggregation, chart/fabric/completion models and data-dependent rendering |
| `ui/screens/pro`, `settings`, `backup` | Entitlement prompts/purchase display, preferences and replacement backup UI |
| `ui/components`, `ui/theme` | Shared controls/text/formatting/semantics, fabric/glyphs and visual tokens |
| `widget` | Glance rendering, application-shared display state and repository action receiver |
| `billing`, `pro`, `analytics`, `di` | Play connection/trial/features, controlled telemetry and singleton/dispatcher bindings |
| Debug/debugShared/release source sets | Demo/test-policy/diagnostic facades; debug-only controls never become release setters |

## Current status, limitations, and document authority

### Implemented and reachable

The main app supports onboarding, starter-project setup, contextual notices, the bundled guide, projects/folders/lifecycle, overview and main counter/history, Next step, photo-based count comparison and correction, secondary/stitch/extra/repeat/cadence counters, notes/reminders, explicit sessions and reviewed recovery, Library PDF/web/retained Ravelry metadata, multiple project documents, private import/share/photo-to-PDF with per-page straightening, layered markup/chart tools/export, guides/calibration/bookmarks, progress/yarn photos, yarn inventory/project notes/usage, calculators/references, Insights with [conditional minutes per row](#working-pace-and-recorded-units) on Free and Pro, completion events, Glance widgets, preferences, trial/one-time Pro and manual replacement backup.

Release PostHog is optional. Release Crashlytics requires independent opt-in. Its separate build-time mapping upload remains configured. Debug Sentry, sample data and isolated test control are variant-specific. Ravelry currently means its website in WebView and selected website PDFs entering Save Pattern.

“Implemented” here means present source and reachable code, subject to validation/entitlement/state rules. It does not imply fresh runtime, Play approval, live vendor delivery or a deployed version distributed to users.

### Integrated language and interface work

**Japanese and Korean are included in this release tree.** Settings passes the selected language through `SettingsViewModel` and `PreferencesManager` to AppCompat. The manifest references the 14-language configuration. Language splitting is disabled. The table records the development work originally reviewed on December 22 before integration into main.

| Area | Integrated implementation | Change from the December 20 snapshot |
| --- | --- | --- |
| Language | Japanese (`ja`, 日本語) and Korean (`ko`, 한국어) are selectable in the local Settings implementation. Body Large and Medium use phrase-aware line breaking for those languages. | 14 languages in Settings and the offline guide. System remains a separate choice. |
| Theme | A missing or unrecognized theme preference resolves to System. An explicit saved Light or Dark choice still wins. | The earlier default was Light. |
| Keyboard | `KnitToolsNavigationScaffold` hides the bottom bar while the software keyboard is visible. | The additional condition applies to the bottom bar. The rail keeps its own layout rule. |
| Widget | Count actions carry the widget instance ID as well as the project ID. The receiver checks the installed widget IDs for its provider. | The additional check concerns count actions. Opening Counter already has separate launch validation. |
| File operations and persistence | Separate provider admission for backups, document transfers and document metadata, cleanup of interrupted photo writes, and a check for deleted projects after writing note drafts | The backup format and table inventory above remain the baseline. |
| Billing | A runtime failure when preparing or opening the Play purchase flow clears the in-flight flag and reports purchase failure. Cancellation clears the flag and propagates. | Local handling of launch errors, with the same product and access model. |

### Colourwork chart editor in development

**The editor is unfinished. It is excluded from the first public release.** No release number, date or final entitlement policy is assigned here. The following inventory describes the private implementation as of December 22. Individual controls and formats may change before release.

| Already in the main app | Separate editor work |
| --- | --- |
| Library → Chart Symbols explains stitch notation. | Draw a new grid and define symbols, layers and repeats. |
| The PDF reader overlays a chart region, tracker, markers or guides on an existing page. | Edit the design itself and read a linked section while working on a project. |
| Insights charts show recorded activity and completions. | Preview a motif, knitted fabric, garment or generated measurements. |
| Photo-to-PDF preserves ordered page images in a document. | Sample an image into proposed cells that the user reviews and corrects. |

**Where the code lives.** The private worktree `codex/chart-designer` is based on `acb42914` with local changes. Its `app/build.gradle.kts` selects `app/src/chartdesigner` for isolated debug profiles `chartdesigner` (`.chartlab`) and `chartcheck` (`.chartcheck`). Non-debug variants are disabled for those profiles. A separate `app/src/standard` implementation of `ChartIntegration` keeps the editor out of ordinary builds in that worktree. The Kotlin files below are under `app/src/chartdesigner/kotlin/com/finnvek/knittools` in that worktree. They are absent from the reference revision.

#### Creating, editing and saving a chart

1. **Start in Tools → Colourwork chart.** Open a saved design, start a blank grid, use a library motif or lettering, or import an image. `ChartEditing.kt` bounds a motif to 1–300 stitches across and 1–400 rows high. These limits apply to an editable grid. A PDF annotation uses its own limits.
2. **Draw and reuse.** Select yarn colours, draw, erase, fill, sample a cell, use shapes or mirrors, zoom and pan. The palette includes custom colours. A selection can become a reusable motif or be stamped into the active layer. A named copy can be changed independently. Visibility and locking let the user work above an existing layer. Flattening keeps the visible colours and discards information such as hidden layers, symbols and catch positions.
3. **Check the repeat.** The editor can show tiled repeats, the join around a band and the effect of extra background stitches. Inspect yarn contrast, reverse-side carries and catch positions for stranded work. Intarsia and duplicate-stitch views answer different questions. Stitch symbols can carry an abbreviation, instructions, input/output counts and a grid width. Row checks flag discrepancies without guaranteeing a workable garment.
4. **Return to saved work.** `ChartLibrary` and `ChartStore` hold named designs, notes, favourites, collections, yarn links and saved revisions. In-memory drawing Undo/Redo is separate from stored versions. History retains up to 20 previous versions per design within a shared 20 MiB payload budget. Comparing versions and restoring a copy allow changes to be reviewed without replacing the current design.

#### From a photograph to a draft

A system-picked image can be cropped and aligned to the intended grid. For a printed grid, enter its dimensions. For knitted fabric, adjust the four corners, review suggested or manually entered rows and columns, and compare the sampled colours with the image. Correct cells in the review before saving. Local greyscale enhancement can make fine details easier to see.

Eyelet and cable detection produces suggestions. Users can inspect the marked position or place a stitch manually. Lighting, fine yarn, motifs and overlapping structures can hide or mimic a feature. A visible hole cannot determine the original increase and decrease pair. The source does not establish automatic recovery of hidden strands, construction or complete instructions from a photo.

#### Reading, shaping and project use

| Task | Private implementation and limits |
| --- | --- |
| Follow a chart | `ProjectChart.kt` and `ChartReading.kt` support project sections with a starting number, repeats and working direction. For a mapped section the next position uses the completed count plus one. For example, a four-row motif starting at 11 shows row 1 of repeat 1 at count 10, and row 1 of repeat 2 at count 14 if another repeat is configured. |
| Keep the reader in context | A committed change or Undo can cross a section boundary. Parallel sections need a choice. Manual browsing leaves the live count alone. The optional stitch cue needs a matching stitch total divisible by the motif width and reports the next yarn and remaining run. |
| Check fit and shaping | Enter stitch and row gauge, set edge counts or finished measurements, inspect partial repeats and shaping, then compare flat, wrapped or knitted previews. The chart keeps its own gauge. |
| Build a pattern | The Lab includes sweater and cardigan constructions, slipovers, socks, mittens, fingerless mitts and cowls. Controls include neckline, armhole and shoulder shaping, unequal sleeves, heel and thumb options, size grading and reusable measurement profiles. Rounded counts determine displayed finished measurements. A selected size can be copied to a project. |
| Inspect a garment | The 3D fitting preview uses the generated chart, gauge and measurements. Ease and size can be compared from different directions. Folds, shoulder joins and arm placement are approximate. |
| Plan yarn | A weighed sample and confirmed yarn measurements can produce an estimate. Explicitly saving the estimate to a linked project yarn updates planned metres using the upper estimate. Allocated, used and stash quantities remain separate. |

#### Files and evidence for the private editor

The export dialog supports an editable `.ktcharts` file, PNG, SVG, CSV, TXT, A4 or Letter PDF, and selected visual exports including MP4. A portable editable file can contain hidden layers. A rendered image shows the visible result. A chart file alone does not carry the full project's metadata and measurement profiles.

The Lab extends the database through `ChartSchema` and adds six backup streams for designs, yarn links, revisions, revision yarn links, details and measurement profiles. Its full backup writer selects **data version 5**. Its reader handles earlier layouts with missing tables. The ordinary app documented here accepts only data versions 1–2. Do not rely on an editor backup as a replacement backup for the ordinary app. The Lab tables are excluded from the 20-table Room dictionary above.

The private source set contains `TRIAL.md`, domain tests and device tests for editing, reading, storage, fitting and export. Its December 20 notes cover specific host and Android runs. Those results describe private builds and do not establish release readiness. The public feature list and supported backup contract remain separate until integration.

### Retained, partial, historical, and planned

| Classification | Concrete current boundary |
| --- | --- |
| Colourwork chart editor | [Private, incomplete implementation](#colourwork-chart-editor-in-development). The editor is excluded from the first public release. Existing PDF chart tracking and Chart Symbols remain available. |
| Calculator instruction paste | Removed from the calculator UI, domain parser, Pro gates and usage feature list. Manual input and result copying remain. |
| Retired backend | Ravelry OAuth/search/import source, deploy configuration and tests removed from the repository |
| Removed Android integration | Native Ravelry API/OAuth/search/detail/import/client, Auth/Functions dependencies and completion manifest callback |
| Compatibility data | Legacy project PDF/reader columns, old file/URI resolution and saved metadata accessors; current authority is documented above |
| Shaping scope | Setup fields and cadence counter/display are implemented; no current automatic stitch-total forecast/next-shaping-row calculator |
| Shared reference limitation | Knitting/crochet abbreviation context currently returns the same dataset |
| Floating guidance | Onboarding and the bundled guide teach features. Inline notices cover backups, PDF follow mode and the privacy update. The former floating-tip preference keys are removed on read |
| Profile versus smoke scope | The profile producer collects two startup fixtures and one core workflow. The optimized smoke driver has seven methods, of which CI selects two. The separate timing suite has four cold-start configurations |
| Recorded future work | Continuous cloud sync specification |
| Intentionally absent | Voice/microphone/TTS, model-backed parser/cloud notes/content processing, release Sentry/replay, Firebase AI/ML Kit/Gemini, native storage-provider OAuth and automatic content sync |

### Supported limits and unresolved verification

| Area | Established fact / remaining verification |
| --- | --- |
| Source snapshot | Current behavior is described from source. [Dated test and release evidence](#dated-test-and-release-evidence) identifies the builds and devices exercised |
| Reading the dated results | The JVM, instrumented, Maestro and Play results each describe the named build and environment. The November 26 debug run predates subsequent notes and Library changes. Current test sources describe their coverage. |
| UI/accessibility | Measured adaptive layouts, semantics and focused tests exist; none rerun here. Prior 320 dp, 200%, combined and TalkBack configurations require an explicit request before repetition |
| Shaping | Stored shaping setup and cadence display are available in the existing counter flow |
| Working pace | [Free and Pro](#working-pace-and-recorded-units) require positive recorded time, positive net rows and only Rows units in the selection. Missing historical units cannot be recovered from a project’s current label. |
| Large session history | 100,000-session writer/archive admission and bounded queries; maximum device latency/memory and writer blocking not measured here |
| File/provider resilience | Bounded copy/ownership/journals exist; hostile provider cancellation can retain admission, partial exported output can remain |
| Backup | Format 1, data versions 1–2, schemas 25–35. Replacement only; archives are unencrypted and unauthenticated |
| Cleanup | SQL commits before best-effort file deletion; orphans possible, with directory-specific pruning rather than a universal sweep |
| Browser | Arbitrary HTTPS redirect/subframe/download destinations can pass; retained website session, no native Disconnect/DNS firewall |
| Google Play rating card | The threshold is 20 successful count actions through `CounterViewModel`. The November 30 device check reached the review service without displaying the card. Visual appearance on a tester’s installation remains unverified here. |
| Billing and trial | Verify Play purchase, redemption, acknowledgement, refund, revocation, expired trial and Free limits in the intended environment. |
| Telemetry | The November 30 Samsung run reached the local Firebase queue. A local queue record or uploaded mapping alone cannot establish server receipt and symbolization for a particular Play build. The dated PostHog records in the test section apply only to their recorded environments. |
| Retired Ravelry backend | Recorded November 21 deletion and empty function list are historical. Current cloud state was outside the verification scope |
| Release | Closed testing is separate from Production. The target-specific build and verification tasks are present. Check the actual release record for a distributed version, its signing and digest, Play status and device coverage. No current Play status was queried for this reference. |
| Privacy and contact | Repository policy text and the publisher handoff document the intended disclosures. The live policy and Play declaration were outside this source check. |
| Localization | App and guide resources cover all 14 languages. Translation quality and rendered layout need their own evidence. |

### Related documents and authority

| Source | Use and caveat |
| --- | --- |
| [AGENTS.md](AGENTS.md), [CODEX.md](CODEX.md) | Working rules, code ownership, security, visual conventions and conditional device verification |
| [CLAUDE.md](CLAUDE.md) | Product wording and visual direction. Its review threshold agrees with the current implementation. The Ravelry section in this reference describes the current website integration |
| [README.md](README.md) | Short product overview. The current toolchain versions are in the [catalog](gradle/libs.versions.toml) and [wrapper](gradle/wrapper/gradle-wrapper.properties) |
| [ONLINE_OFFLINE.md](ONLINE_OFFLINE.md) | Current network/offline distinctions, not the old native Firebase flow |
| [PRIVACY-POLICY.md](PRIVACY-POLICY.md) | Replacement privacy text covering the browser, optional usage measurement, optional crash reporting and manual backup |
| [config/security-decisions.md](config/security-decisions.md) | Recorded current browser, Crashlytics, analytics and removed-credential decisions |
| [config/posthog.md](config/posthog.md) | Consent, event taxonomy and dated SDK evidence. Use the Gradle catalog for the current version |
| [LANGUAGE_AUDIT.md](LANGUAGE_AUDIT.md), [shared corrections](config/language-audit/shared-fixes.md), locale reports under [config/language-audit](config/language-audit) | Dated content acceptances/technical receipts; earlier key counts and hashes do not establish current resource coverage |
| [config/local-backup.md](config/local-backup.md) | Backup design, version 2 attachment references and dated emulator/SAF evidence. Older schema inventory in its introduction is historical |
| [config/insights-session-budget.md](config/insights-session-budget.md), [config/annotation-page-limits.md](config/annotation-page-limits.md) | Resource-budget rationale and implementation limits |
| [config/future-sync-spec.md](config/future-sync-spec.md) | Future decision/specification boundary, not a shipped synchronization service |
| [config/ravelry-backend-progress.md](config/ravelry-backend-progress.md), [backend plan](<Ravelry Firebase Backend And Saved Patterns Plan.md>) | Historical backend design and implementation record |
| [KNITTOOLS_REMAINING_WORK_HANDOFF.md](KNITTOOLS_REMAINING_WORK_HANDOFF.md) | Sequential task coordination, dated evidence and current operational restrictions; not a blanket authorization or whole-release PASS |
| Root product/UI plans and tracked `docs/superpowers` material | Historical intent; previous typography/layout/voice proposals can be superseded or deliberately absent |
| [UI rules](AGENTS.md#ui-rules) and [visual style](KNITTOOLS-VISUAL-STYLE.md) | Design direction, shared control roles and screen layouts. The implementation and resolved theme values describe the current build |
| [KnitTools test status](KNITTOOLS_TESTAUSTILANNE.md) and [release checklist](JULKAISUTARKISTUKSET.md) | Dated evidence and the current Alpha and Production build, verification and upload procedure |
| Ignored `reports/` artifacts | Read as dated evidence tied to command/source fingerprints; availability in another checkout is not guaranteed |
| [Maestro README](.maestro/README.md) and local `reports/maestro/report.md` | Checked-in reproduction instructions and ignored November 14 execution evidence |

### Maintaining this reference

When a feature changes, update its behavior, owner links, state and data boundaries, and corresponding test coverage together. Recompute inventories after schema, resources, source-set or dependency changes. Keep dated receipts tied to the actual inputs and commands. For any external service or release claim, verify the service or artifact in the relevant task and record that result with its scope.

Use the source snapshot above when comparing this reference with a later branch. Confirm any runtime or external outcome with the receipt for that execution.
