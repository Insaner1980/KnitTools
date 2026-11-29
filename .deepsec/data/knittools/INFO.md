# KnitTools security context

KnitTools is an Android/Kotlin app for knitting projects, counters, pattern documents, photos, Ravelry integration, billing, and home-screen widgets.

High-value user data:
- Project names, row/stitch counters, progress notes, pattern instructions, and imported pattern documents.
- Ravelry browser session cookies and downloaded pattern PDFs.
- Local files exposed through the app FileProvider.
- Billing/Pro entitlement state and widget actions that can mutate counters.

Important trust boundaries:
- `MainActivity` is exported for the launcher, shared plain text, and opening or sharing PDFs. Treat intent data, shared text, and PDF URIs as untrusted.
- `CounterWidgetReceiver` is exported for AppWidget updates with `android.permission.BIND_APPWIDGET`; `CounterWidgetActions` should remain non-exported.
- File sharing must use narrow FileProvider paths, temporary URI grants, and ClipData when sending content URIs to other apps.
- Model-backed parsing, AI help, OCR, voice, and microphone commands are intentionally absent; do not reintroduce them without a new product/security decision.
- Ravelry handles sign-in on its website in the in-app browser. Check navigation and download destinations before passing session cookies. The native OAuth flow and Firebase Functions backend were retired.

Security expectations:
- `android:allowBackup` and `android:usesCleartextTraffic` should stay false unless there is a documented, narrow exception.
- Exported components need explicit caller/input validation and should not perform privileged mutations from untrusted intents.
- Logs must not include user project data, counters, pattern text, billing details, Ravelry tokens, OAuth codes, or credentials.
- FileProvider XML must not expose broad roots such as `root-path`, generic external storage, or `path="."`.
- Dependency CVE findings are handled by OWASP Dependency-Check, not Deepsec.
