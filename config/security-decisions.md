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

Decision date: 2026-09-14
Status: Approved by the user's explicit installation request

Automatic Firebase Crashlytics crash and ANR reporting is enabled for the release variant. The Crashlytics Gradle plugin uploads release R8 mapping files for readable stack traces. Debug and baseline-profile variants disable collection and mapping uploads; debug Sentry remains unchanged. Google Analytics, breadcrumbs, custom logs, user identifiers, and project metadata are not added.

The SDK uses the existing Firebase BoM and ignored `app/google-services.json` configuration. This is a narrow exception to the earlier Firebase and release crash-reporting restrictions. The in-app privacy summary discloses Crashlytics reporting.

Setup follows https://firebase.google.com/docs/crashlytics/android/get-started and https://firebase.google.com/docs/crashlytics/android/get-deobfuscated-reports. Live verification requires the real Firebase config, a release build on a test device, a controlled test crash, app restart, and confirmation of the report in Firebase Console. Do not ship a test-crash trigger. Store privacy disclosures must account for the enabled SDK before publication.

## PostHog usage analytics

Decision date: 2026-09-14
Status: Approved by the user's request for broad usage information and supplied project token

Release builds may send predefined usage events to PostHog EU after the user enables Share usage statistics in Settings. The preference defaults to false. The SDK is lazy and is not initialized before consent; debug and benchmark variants never enable the controller. Disabling the setting stops new capture and opts the SDK out. Previously received reports are not deleted by the switch.

Events contain no project IDs, names, notes, pattern URLs, PDFs, photos, search text, counter values, billing state, or account identity. Screen names come from an explicit allowlist. The SDK supplies pseudonymous installation/session identifiers and app/device context; events set `$geoip_disable` to prevent IP geolocation enrichment. Session replay, automatic screen/deep-link/lifecycle capture, push capture, error capture, person profiles, and feature flags are disabled. The SDK may fetch its remote configuration after consent; optional capture features remain disabled locally. No PostHog logger is called.

The public project token is stored in ignored local configuration or an environment variable and is embedded in the app as required by the SDK. Personal and project-secret API keys must never be embedded. This is a narrow exception to the previous analytics prohibition. See `config/posthog.md` for the event contract and verification limits.

## In-app Ravelry browser and PDF downloads

Decision date: 2026-10-09
Status: Approved by the user's explicit request to save Ravelry PDFs straight into KnitTools

Tuo Ravelrysta and Selaa Ravelrya open Ravelry in an in-app `WebView` (`RavelryBrowserScreen`) instead of a Chrome Custom Tab, because Custom Tab downloads land in the phone's Downloads folder and never reach the app. The user signs in on Ravelry's own login page inside the WebView; KnitTools never sees or stores the password. Ravelry session cookies live in the app's private WebView cookie store and are not read except to attach them to a download request the user started. No Ravelry API secrets or tokens exist in Android; the in-app browser is the only Ravelry surface, and Tools → Ravelry, Tuo Ravelrysta, shared Ravelry links, and saved Ravelry links all open it.

Mitigations:

- A shared or saved start address must be an HTTPS page on `ravelry.com` or `www.ravelry.com` and pass the purchase-link check. Other start addresses fall back to Ravelry pattern search. The navigation handler opens ordinary off-site main-frame links in the user's browser and allows HTTPS redirects and subframes on other hosts. These rules govern navigation. WebView can also make subresource requests; there is no exhaustive host allowlist for that traffic. The navigation handler blocks non-HTTPS schemes. File and content access are disabled. JavaScript and DOM storage are enabled for website compatibility.
- A download is accepted only when the user taps a download link and it is a PDF (MIME type or file name). `WebPdfDownloader` follows redirects manually, accepts only HTTPS hops, sends each hop only the cookies the WebView holds for that exact URL (Ravelry cookies are not forwarded to file hosts), and caps the size at 100 MB.
- The downloaded file goes to the app cache and is copied through `PatternDocumentStorage.copyPdfToInternal`, which validates that it is a readable PDF and enforces the storage budget; the cache copy is deleted afterwards. The same Tallenna ohje sheet is used as for PDFs opened from other apps.
- Purchased or free patterns are downloaded only through the user's own signed-in Ravelry session, exactly as in a browser; KnitTools does not bypass Ravelry access control.
- Recognized checkout and payment destinations are blocked in WebView. `isRavelryPurchaseUrl` recognizes Ravelry `checkout` and `purchase_gift` paths, a `checkout.` Ravelry host, and PayPal, Stripe, and Braintree hosts. The app opens the page where the purchase started in the user's browser or offers a link to open it. The Ravelry checkout paths were checked on a device with a real account on 2026-11-25. A purchased PDF can then be downloaded in the in-app browser.

On 2026-11-28, the project owner removed the written-permission criterion from [KnitTools release planning](../JULKAISUTARKISTUKSET.md). Google Play's WebView spam policy applies to apps whose primary purpose is to provide a WebView of a site or drive affiliate traffic. KnitTools' primary purpose is to manage craft projects. [Google Play spam policy](https://support.google.com/googleplay/android-developer/answer/9899034)
