# Security Decisions

## Ravelry embedded credentials

Status: Removed from Android; superseded historical accepted risk

Decision date: 2026-05-15
Superseded date: 2026-06-11
Android removal date: 2026-06-11
Release-surface hardening date: 2026-06-12
Android API client removal date: 2026-10-09

KnitTools historically used a Firebase Functions backend for Ravelry OAuth and metadata. The native OAuth flow, API client, and embedded credentials were removed from Android. On 2026-10-09 the app moved to Ravelry's own login in the in-app browser. The retired backend source and its deployment configuration have been removed from the repository. See the historical [backend plan](../Ravelry%20Firebase%20Backend%20And%20Saved%20Patterns%20Plan.md) for the earlier design.

Mitigations:

- Android Firebase integration is limited to Crashlytics. Release-capable `app/google-services.json` stays ignored and must be provided locally or generated in CI from `KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64`; local debug builds may generate ignored `app/src/debug/google-services.json` placeholder config when no real Firebase project config is available.
- New Ravelry work must not add fresh Android secret surfaces; secrets and token exchange belong server-side.
- Android has no Ravelry API client, OAuth callback, Ravelry access token, or refresh token. Reintroducing Ravelry API access requires a new explicit decision and must keep secrets and token exchange server-side.
- Release-surface hardening allows only the Firebase BoM, Crashlytics, and the Google Services plugin/config path; Firebase Auth and Functions dependencies fail the check. `tools/release-surface.ps1` still forbids Firebase AI, ML Kit, Gemini/Google Generative AI, voice/speech dependencies, release-path Sentry, and broad FileProvider roots.
- `app/google-services.json` and generated `app/src/debug/google-services.json` may exist only as ignored local or CI-generated files; tracking either one in git fails the release-surface check.
- The Firebase Android `current_key` value is a public client identifier, not an authorization secret. The project key is restricted to Firebase APIs and does not allow Generative Language API; this restriction was reconfirmed on 2026-09-15. Exact scanner exceptions may cover only the `current_key` field in ignored `app/google-services.json`, and a verified Gemini finding must remain blocking.
- `tools/release-surface.ps1` scans source, resources, generated constants, Gradle files, manifests, tests, APKs, and AABs for locally or environment-provided known Ravelry secret values. The scan reports only file locations and never prints the secret value.
- Semgrep and DeepSec now treat the old Android Ravelry BuildConfig/Gradle secret surfaces as removed-risk regressions, not accepted risk.

## Firebase Crashlytics

The 2026-11-30 decision replaces the previous automatic-reporting configuration with independent opt-in release Crashlytics. Unknown and declined keep Firebase uninitialized. The merged manifest excludes `FirebaseInitProvider` and defaults collection to false. Application-owned initialization starts only after a committed grant loads. Firebase Installations and Sessions can also run with permission, including during normal app use.

An upgrade can leave local session files, finalized reports or work already handed to Google DataTransport. The app clears prior Crashlytics sessions before a new consent period and checks queued diagnostic records at the shared CCT backend. Transport health metrics stay blocked. Other traffic, including Play Billing, continues through the delegate. Withdrawal blocks new report transfers. Transfers already in progress may finish, the SDK shuts down fully at the next app start, and re-enabling can require a restart. Reports already received remain with Google.

Release R8 mapping upload remains a build operation for deobfuscation. Debug and benchmark mapping uploads stay disabled. The existing Firebase BoM and Google Services configuration remain for the build. Debug-only Sentry retains its separate configuration. No Google Analytics, custom logs, project content or user identifiers have been added to diagnostics.

The 2026-12-12 camera diagnostic uses the same crash grant on Android 11 and later. An opaque, consent-specific process marker covers waiting for the camera and handling the returned project or pattern photo. At startup a matching previous process exit can generate a non-fatal Crashlytics report with only the camera phase and Android reason code as added data. This can include a system termination followed by successful recovery. Android may throttle marker updates. A failed update or unavailable exit history must leave camera operations and normal crash collection running. The marker, consent token, photos, file paths and project details are never added to the report.

## PostHog usage analytics

Decision date: 2026-09-14
Status: Approved by the user's request for broad usage information and supplied project token

Release builds may send predefined usage events to PostHog EU after a committed grant. Continue on Welcome saves the draft decision and Settings saves individual usage changes. A missing decision is off. An existing explicit grant or withdrawal retains its meaning. Debug and benchmark builds disable collection. Withdrawal blocks new capture and delivery from the old queue. An in-flight transfer can complete, and already received events remain subject to provider handling. The SDK retains its pseudonymous installation identity across withdrawal and re-grant.

Events contain no project IDs, names, notes, pattern URLs, PDFs, photos, search text, counter values, billing state, or account identity. Screen names come from an explicit allowlist. The SDK supplies pseudonymous installation/session identifiers and app/device context; events set `$geoip_disable` to prevent IP geolocation enrichment. Session replay, automatic screen/deep-link/lifecycle capture, push capture, error capture, person profiles, and feature flags are disabled. The SDK may fetch its remote configuration after consent; optional capture features remain disabled locally. No PostHog logger is called.

The public project token is stored in ignored local configuration or an environment variable and is embedded in the app as required by the SDK. Personal and project-secret API keys must never be embedded. This is a narrow exception to the previous analytics prohibition. See `config/posthog.md` for the event contract and verification limits.

### Publisher handoff for the policy and Google Play

The publisher’s KnitTools privacy section returned HTTP 200 with its anchor on 2026-11-30. It still described Ravelry OAuth through Firebase Auth/Functions and omitted PostHog. It listed contact@finnvek.com. The repository policy text covers opt-in crash reports and usage statistics. Verify the actual Store policy URL, responsible controller and contact authority, processor arrangements, retention, onward transfers and workable request/deletion channels with the publisher before adding assurances about them. [Public policy](https://finnvek.com/privacy#knittools) and [replacement text](../PRIVACY-POLICY.md).

| Play Data safety field | Change for this Android artifact |
| --- | --- |
| App activity → App interactions | Declare optional collection for analytics through PostHog. Examples include onboarding steps, feature actions, app sessions, screen visits and durations. A fresh install can continue with usage sharing off. App activity collected independently by any other SDK must be reflected in the final category answer. |
| Device or other IDs | Include PostHog’s pseudonymous installation ID and session linkage for analytics, and Firebase installation identifiers for optional crash diagnostics. Check Play SDKs and other recipients before choosing optional for the whole category. |
| App info and performance → Crash logs | Include Crashlytics reports sent after opt-in for app stability. Compare this with older distributed builds and any other included SDK that collects crash logs. |
| App info and performance → Diagnostics / Other app performance data | Include optional Firebase crash, freeze and session diagnostics. Review the remaining independent Google Play Billing diagnostics and SDK metadata used for troubleshooting, including bounded PostHog SDK diagnostics where applicable. |
| Session activity | Include PostHog session-linked visits and associated pseudonymous IDs. Firebase quality sessions can include normal launches after a separate crash-report grant. Android vitals operates separately. |
| Collection, sharing and security practices | Compare all versions currently distributed on the Play tracks covered by the form. If users cannot avoid a category on a covered version or through another integration, keep that category required. Classify sharing using actual service-provider agreements and onward uses. Verify all relevant transfers before selecting encryption in transit, and verify the real deletion process and URL before promising deletion. Keep independent Play purchase/restore, update/review and web flows in the existing inventory. |

Play’s instructions explain collection through libraries, the service-provider exception for sharing and how versions are combined. Review the final signed artifact and covered distribution before submitting. [Play Data safety form](https://support.google.com/googleplay/android-developer/answer/10787469?hl=en), [Android data-use guidance](https://developer.android.com/privacy-and-security/declare-data-use), [Firebase Android disclosure](https://firebase.google.com/docs/android/play-data-disclosure) and [Android vitals](https://developer.android.com/google/play/vitals).

## In-app Ravelry browser and PDF downloads

Decision date: 2026-10-09
Status: Approved by the user's explicit request to save Ravelry PDFs straight into KnitTools

Tuo Ravelrysta and Selaa Ravelrya open Ravelry in an in-app `WebView` (`RavelryBrowserScreen`) instead of a Chrome Custom Tab, because Custom Tab downloads land in the phone's Downloads folder and never reach the app. The user signs in on Ravelry's own login page inside the WebView; KnitTools never sees or stores the password. Ravelry session cookies live in the app's private WebView cookie store and are not read except to attach them to a download request the user started. No Ravelry API secrets or tokens exist in Android; the in-app browser is the only Ravelry surface, and Tools → Ravelry, Tuo Ravelrysta, shared Ravelry links, and saved Ravelry links all open it.

Mitigations:

- A shared or saved start address must be an HTTPS page on `ravelry.com` or `www.ravelry.com` and pass the purchase-link check. Other start addresses fall back to Ravelry pattern search. The navigation handler opens ordinary off-site main-frame links in the user's browser and allows HTTPS redirects and subframes on other hosts. These rules govern navigation. WebView can also make subresource requests; there is no exhaustive host allowlist for that traffic. The navigation handler blocks non-HTTPS schemes. File and content access are disabled. JavaScript and DOM storage are enabled for website compatibility.
- A download is accepted only when the user taps a download link and it is a PDF (MIME type or file name). `WebPdfDownloader` follows redirects manually, accepts only HTTPS hops, sends each hop only the cookies the WebView holds for that exact URL (Ravelry cookies are not forwarded to file hosts), and caps the size at 100 MB.
- The downloaded file goes to the app cache and is copied through `PatternDocumentStorage.copyPdfToInternal`, which validates that it is a readable PDF and enforces the storage budget; the cache copy is deleted afterwards. The same Tallenna ohje sheet is used as for PDFs opened from other apps.
- Purchased or free patterns are downloaded only through the user's own signed-in Ravelry session, exactly as in a browser; KnitTools does not bypass Ravelry access control.
- WebView rejects intercepted requests to recognized checkout and payment destinations. `isRavelryPurchaseUrl` recognizes Ravelry `checkout` and `purchase_gift` paths, a `checkout.` Ravelry host, and PayPal, Stripe, and Braintree hosts. A 307 or 308 redirect can reach its destination before WebView reports the resulting document. The additional frame guard requires document-start script support. When checkout starts from the current main page, the app opens the last eligible Ravelry page in the user's browser. The Ravelry checkout paths were checked on a device with a real account on 2026-11-25. A purchased PDF can then be downloaded in the in-app browser.

On 2026-11-28, the project owner removed the written-permission criterion from [KnitTools release planning](../JULKAISUTARKISTUKSET.md). Google Play's WebView spam policy applies to apps whose primary purpose is to provide a WebView of a site or drive affiliate traffic. KnitTools' primary purpose is to manage craft projects. [Google Play spam policy](https://support.google.com/googleplay/android-developer/answer/9899034)
