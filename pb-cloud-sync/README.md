# BookFerry 0.4.1

Native Android 11+ Java 17 utility; Doner Flutter sources are untouched.

## What it does
- Explicit all-files permission; selects one or more shared storage folders (Download by default), recursively scans the selected folders, and only sends the formats selected in settings (all 21 by default): FB2, FB2.ZIP, EPUB, EPUB3, PDF, DJVU, DJV, MOBI, AZW, AZW3, PRC, PDB, CHM, CBZ, CBR, RTF, TXT, DOC, DOCX, HTML, HTM. Unrelated extensions and incomplete downloads (e.g. .part) are excluded; the cloud may reject individual unsupported or invalid files. Never deletes or modifies books.
- PocketBook shop selection (public API listing/search), login by shop, and optional registered app credentials for account-provider lookup/2FA. No borrowed client secrets. Passwords and client keys are not persisted; OAuth tokens are encrypted in Android Keystore.
- Manual local scan, explicit manual upload, opt-in background uploads (JobScheduler, ~15 min minimum, subject to OS deferral), default unmetered network constraint with switch.
- Computes SHA-256 for per-account local upload history and full-file MD5 for cloud duplicate checks, loads current cloud library, checks status, never requests overwrite, uses separate names for collisions. Skips unstable/recent files; processes the entire eligible queue without a file-count cap. If Android stops a job, the next sync checks the local ledger and remote status before uploading again.
- Binary upload with server-assigned fast_hash for whole books, base64-encoded client checksums, 5 MiB chunks for larger files, retries a documented PB 336 rejection once in whole-file mode without optional client checksum when necessary, verifies returned checksum/size and offsets, handles 401 refresh once and distinguishes pending remote processing, duplicate, quota and API errors. No credentials or personal data are logged. Does not delete cloud items. Local history prevents automatic re-upload of books intentionally deleted remotely if they were previously confirmed.
- User-facing dashboard: account status, folders/formats, local scan preview, manual sync, last-run counters, automatic mode and network settings. The advanced API-key login is collapsed by default. Folder selection uses a shared-storage browser with internal and accessible removable volumes; external-storage permission is still required.

## API
Official schema https://cloud.pocketbook.com/index.html?ui=scalar (OpenAPI 2.1.0, embedded swagger-data), inspected December 23, 2026. Public shops list and empty login request were checked without account data. Live account login and upload still need a device smoke test. API client keys are not required for the documented login-by-shop route; if the account's provider requires 2FA or direct provider lookup, supply your own registered client ID and secret. No 2FA bypass.

## Build/test
JDK 17, Gradle 8.11.1, Android SDK platform 36; `gradle :app:testDebugUnitTest :app:assembleDebug`.
APK: `app/build/outputs/apk/debug/app-debug.apk`.

Suggested device checks: deny/grant file permission, scan one ebook, choose the correct store and sign in, test manual sync using a single non-sensitive book, verify cloud display, synchronize again and verify no duplicate, then enable background syncing. Check nested files, both network settings, and revocation. Android may defer jobs in Doze and after force-stop. Do not enable automatic uploading if the selected folders contain private PDF, DOC/DOCX, TXT or HTML documents you do not intend to send to your own PocketBook account.
