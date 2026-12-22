# PB Cloud Sync — 0.2

Independent native Android application (Java 17, Android 11+). The Doner Flutter app is untouched.

## First pass: filesystem and background validation

- Explicit Android all-files permission; scans only shared Download recursively.
- Local inventory of ebook candidates (including FB2.ZIP), no modification or upload of files.
- Manual scan and opt-in persistent JobScheduler job with a 15-minute minimum interval.
- System battery-optimization settings shortcut, with status on screen.
- Last scan, count, up to 100 filenames and errors shown in the app.
- Version 0.2 adds opt-in HTTPS cloud login, provider selection, Android Keystore AES-GCM token storage, explicit connection check, token renewal, and local session removal. No passwords are persisted.

Android may defer scheduled jobs in Doze, under OEM restrictions or after force-stop. The user can choose unrestricted battery use in system settings where available. No always-running service or exact alarm is required.

## Build

JDK 17, Gradle 8.11.1, Android SDK platform 36. From this directory:

    gradle :app:assembleDebug

APK: app/build/outputs/apk/debug/app-debug.apk

## PocketBook Cloud integration status

API reference: https://cloud.pocketbook.com/index.html?ui=scalar

The v2 endpoint names are confirmed, but request/response schemas could not be extracted from the current documentation. The initial client uses an experimental JSON adaptation of the legacy provider login contract, not a verified implementation. It intentionally sends no borrowed OAuth client secret, does not follow redirects, and does not support 2FA yet. Test provider discovery, login and renewal against a real account; use HTTP/PB error codes for diagnostics. Endpoints to validate:
- POST /api/v2.0/auth/initiate-login
- POST /api/v2.0/auth/login/{provider}
- POST /api/v2.0/auth/renew-token
- GET /api/v2.0/books
- PUT /api/v2.0/files/{path}
- GET /api/v2.0/files/status/{path}

Android Keystore-backed encrypted token storage is implemented; do not log passwords or tokens. Before adding uploads, Confirm the selected source folder and file types before enabling uploads. Keep per-account SHA-256 upload history; reconcile with cloud status; handle incomplete downloads, filename collisions, 401, 429, quota and retryable failures. Never delete local/cloud files. Add network constraint to scheduled upload job and bounded batches, with explicit user opt-in. No credentials or account data in the repository.

## Smoke checks

1. Deny storage permission: no scan.
2. Grant it: scan Download and verify nested ebook files, ignore other extensions.
3. Enable background, close app, wait for scheduler, reopen and inspect last scan.
4. Reboot and verify persisted job; revoke permission and verify scanning stops.
5. Verify original Doner app remains unchanged.
