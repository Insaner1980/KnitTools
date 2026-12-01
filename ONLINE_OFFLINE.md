# KnitTools Online / Offline Capabilities

**General source review:** 2026-10-11. Privacy and telemetry sections updated 2026-11-30.

This document distinguishes local app work, website/service requests, and Android document-provider operations. It describes implementation, not a newly executed offline/device campaign. [PROJECT.md](PROJECT.md) contains the detailed ownership and evidence boundaries.

## Quick Reference

| Feature | Local/offline behavior | Network boundary |
| --- | --- | --- |
| Projects and folders | Create/manage, sort/filter, complete/reopen, and delete local Room data | No content service; active-project admission depends on resolved entitlement |
| Counters | Main/secondary/extra/stitch counters, targets, history, Undo, linked/repeating/shaping/repeat-section rules | No network mutation; Pro rules apply to gated creation/use |
| Notes and reminders | Local notes/base-merge saving and in-app row reminders | No cloud processing or scheduled push service |
| Work sessions | Start/Stop, persistent timing anchors, recovery review, and completed history | No background server timer; device clock/boot anchors determine recovery |
| Insights | Local session/project/completion aggregation and activity fabric | Charts/streak access depends on Pro state, not remote calculation |
| Calculators and references | Measurements/gauge, cast-on, increase/decrease, yarn estimates, regex paste and static references | No model/API call; regex paste remains entitlement-gated |
| Yarn and usage | Local card edits/links/photos, project notes and nullable meter amounts | New Library cards require Pro; no stash cloud service |
| Progress photos | Local capture, storage, gallery and All Photos | A selected external/cloud image source may need its provider's network |
| Saved Patterns | Existing source metadata and private PDFs remain local | Remote HTTPS thumbnails and website opening need network |
| PDF reading/markup | Private PDFs, per-document reader state, guides, mappings, bookmarks, layers/chart tools and rendering/export generation | External source/destination document providers may need network |
| Ravelry | Previously saved metadata and downloaded private PDFs remain usable | WebView pages/sign-in and selected HTTPS PDF downloads use the website and hosted services |
| Backup/restore | Logical ZIP creation/validation and confirmed local replacement | Selected SAF provider can be local or cloud-backed; no automatic sync |
| Widget | App-owned state and repository counter updates | Initial trial/Play entitlement must resolve; no separate widget data server |
| Settings/language/theme | Local preferences, Android per-app locales, and the bundled How to Use KnitTools guide | Online help opens a website |
| Trial/Play features | Trial timing is local and user-started | Purchase/restore, review and updates use Google Play; offline Play availability is not guaranteed |
| Diagnostics/analytics | Usage statistics and crash reporting are off until independently enabled in Welcome or Settings. | Optional release PostHog and Firebase Crashlytics, independently configured debug Sentry and Google Play’s platform services |

“Local” assumes required private files exist and the requested operation passes its entitlement/data checks. It does not promise every Pro operation works before Play state loads. The app waits for initial Pro/Billing readiness for widget gates; this is not an independent permanent offline purchase cache guarantee.

## Local Product Work

Room, DataStore, app-owned files and pure domain logic supply:

- Project overview/list, folders, SQL sorting, filtered selection, names/craft/labels, targets, lifecycle and completion events.
- Main counter/history/Undo, legacy secondary count, stitches, additional counters, sections and in-app row reminders.
- Explicit sessions that survive backgrounding/process recreation through persistent anchors; recovery is reviewed when time/boot identity is untrusted.
- Notes, yarn metadata/links/quantities, project yarn notes, and independent planned/allocated/used meters.
- Private PDFs and project document management, reading guides/calibration/bookmarks, bounded annotation tools and rasterized marked-PDF creation.
- Progress photos, camera/gallery photo-to-PDF conversion, Library metadata and locally copied documents/images.
- Locale-aware Insights, local calculators and reference tables, widget state and preferences.

Calculator paste uses `domain/calculator/InstructionParser`, a bounded regex parser for selected English forms. There is no generative model, language-service request, voice recognizer, or cloud note rewrite. Reference translations do not imply arbitrary-language instruction parsing.

## Ravelry And Pattern Websites

### Current Ravelry Browser

Tools → Ravelry, Import from Ravelry, shared Ravelry links, web-editor Ravelry links and Saved Pattern → Open in Ravelry use `RavelryBrowserScreen`.

Users sign in on Ravelry's own website in WebView. Website cookies/DOM storage retain the session. Start URLs accept HTTPS `ravelry.com`/`www.ravelry.com`; otherwise the browser opens its default search page. Checkout/payment links and ordinary non-Ravelry main-frame links open externally. HTTPS redirects/subframes can remain in-app, so this is not a universal Ravelry-only network-host allowlist.

Selected PDF downloads use `WebPdfDownloader`: HTTPS on every hop, per-URL website cookies, up to five redirects and a 100 MiB byte ceiling. A temporary download is validated/copied into private storage and passed to Save Pattern. Once saved privately, reading it is local; an unfinished download or website page is not promised offline access.

Ravelry uses the website for login, browsing, and selected PDF downloads. The retired Firebase Functions backend has been removed from the repository.

### Other Web Patterns And Thumbnails

User-added web patterns are free local title/designer/URL metadata. Opening them revalidates the URL and launches an external browsable activity. HTTP links can be stored with a warning; this does not enable cleartext Ravelry downloads. No general website download/offline-page capture is implemented.

`RemotePatternImage` loads valid HTTPS thumbnail URLs through Coil. Invalid/missing/failed images are omitted. A thumbnail is not a durable project-owned image or a guaranteed offline asset; existing metadata/PDF work does not depend on its successful download.

## Android File Providers And Backup

PDF import uses Storage Access Framework `OpenDocument`; gallery uses Photo Picker with a specific narrow/large-font SAF fallback. Incoming PDFs and accepted images are copied privately because a temporary URI grant is not permanent file ownership. Opening an arbitrary external URI can require the selected provider to fetch content first.

Marked-PDF export and `.knittools-backup` export select a destination through SAF. A local provider can work offline; Drive/Dropbox/other installed providers may require their own connection, authentication or synchronization. A successful local archive is distinct from provider-side durability, and failed writes may leave partial destination bytes.

Manual backup contains logical records and referenced durable files; confirmation replaces current app data rather than merging it. It excludes preferences, trial/Play state, website cookies and widget configurations. It is unencrypted. Automatic Android backup/device transfer is disabled separately.

There is no Drive/Dropbox SDK, storage-provider OAuth, continuous background synchronization, cross-device live counting or conflict/merge service. [config/future-sync-spec.md](config/future-sync-spec.md) describes future specification work, not shipped synchronization.

## Play, Telemetry And Startup

Google Play manages `knittools_pro` purchase/restore, review and flexible updates. The trial is evaluated locally from wall/elapsed/boot anchors. Reaching a local review threshold does not guarantee Play displays review UI; live service/product availability was not checked here.

KnitTools starts Firebase for release crash diagnostics only after a saved grant. Crash and freeze reports can be sent to Google, along with installation and session information even during normal use. Withdrawal blocks new report transfers and an active transfer may finish. Full shutdown takes effect on the next app start, and re-enabling can require a restart. Play Billing and Android vitals operate independently. Release R8 mapping upload occurs during the build.

Release PostHog starts only after a persisted usage grant. Welcome saves the choice on Continue, and Settings saves it when changed. The EU endpoint receives predefined feature events, screen visits, durations and SDK installation/session and device context. Project content and purchase data stay out of usage events. A local queue can hold events temporarily. Withdrawal blocks new capture and delivery from the old queue. An in-flight request may finish and previously received records can remain with the provider. Re-grant retains the random installation identifier.

Debug Sentry is initialized only with a configured DSN; release has a no-op implementation and no Sentry dependency. Network failures and telemetry capture are not a remote authority for project/session persistence. Startup applies local language asynchronously, initializes trial/Billing state and recovers/prunes owned files; it does not initialize Firebase anonymous Ravelry authentication, App Check or an AI service.

## Intentionally Absent Surface

Voice/microphone, SpeechRecognizer/TextToSpeech, model-backed instruction parsing, journal processing, yarn-label interpretation, cloud project-content processing, release Sentry and session replay are absent. Old specifications do not turn those features into active implementations.

The publisher’s replacement text describes the user-visible choices. Dated test records identify the source and artifact checked. [Privacy text](PRIVACY-POLICY.md) and [test evidence](PROJECT.md#testing-and-evidence).
