# Security & Privacy Policy

**SnapSort** is built to be auditable, offline-only, and strictly minimal across its **Photos**, **Videos**, and **Documents** workspaces.

## Privacy & Security Guarantees

1. **Zero Network Access (`No INTERNET` permission)**
   - `AndroidManifest.xml` does **not** declare `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`.
   - The Android OS prevents the app from making any network connection, uploading files, or sending analytics/crash telemetry.

2. **On-Demand Workspace Permissions**
   Permissions are requested **only** for the workspace you open (cold launch opens **Photos Home** by default):
   - **Photos Home (Default):**
     - Android 14+ (API 34+): `READ_MEDIA_IMAGES` and `READ_MEDIA_VISUAL_USER_SELECTED` (supports partial photo selection).
     - Android 13 (API 33): `READ_MEDIA_IMAGES`.
     - Android 8–12 (API 26–32): `READ_EXTERNAL_STORAGE` (and `WRITE_EXTERNAL_STORAGE` capped at `maxSdkVersion="29"`).
   - **Videos Home:**
     - Android 14+ (API 34+): `READ_MEDIA_VIDEO` and `READ_MEDIA_VISUAL_USER_SELECTED`.
     - Android 13 (API 33): `READ_MEDIA_VIDEO`.
     - Android 8–12 (API 26–32): `READ_EXTERNAL_STORAGE`.
   - **Documents Home:**
     - Android 11+ (API 30+): `MANAGE_EXTERNAL_STORAGE` (`All files access`) requested only when opening Documents Home so offline scanners can discover PDFs, Office files, and APKs across Downloads, Documents, Telegram, and WhatsApp Docs (plus optional SAF folders).
     - Android 8–10 (API 26–29): `READ_EXTERNAL_STORAGE` (and `WRITE_EXTERNAL_STORAGE` capped at `maxSdkVersion="29"`).
   - No location, contacts, camera, microphone, or background services are used.

3. **Safe Bin Staging & Explicit Deletion Confirmation**
   - Swiping right stages Photos, Videos, or Documents inside that workspace's in-app **Bin** without modifying or erasing files on storage.
   - Tapping **Delete from Phone** inside any Bin first presents an explicit confirmation prompt (**Delete Permanently** warning dialog), and on Android 11+ Photos & Videos additionally invoke `MediaStore.createDeleteRequest` for OS-level confirmation.

4. **Local State, Crash Sanitization & Build Hardening**
   - `android:allowBackup="false"` (alongside `backup_rules.xml` & `data_extraction_rules.xml`) prevents ADB or cloud backups from extracting app preferences.
   - `OfflineCrashReporter` persists only the latest crash stack trace locally (`swipeclean_crash_report_v1`) with regex + Bidi sanitization stripping any file paths, filenames, or media URIs, and opens GitHub Issues only when the user explicitly taps to launch their system browser.
   - `dependenciesInfo { includeInApk = false; includeInBundle = false }` strips Google's encrypted dependency block for clean, reproducible APKs.
   - All internal activities (`BinActivity`, `PhotoPreviewActivity`) and the `FileProvider` are marked `android:exported="false"`.

## Verifying an Official APK

Check the APK SHA-256 checksum against the release `SHA256SUMS.txt` and inspect the signing certificate and declared permissions:

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs SnapSort-v*.apk
aapt dump permissions SnapSort-v*.apk
```

## Reporting a Vulnerability

If you discover a security or privacy issue, please open a private security advisory on GitHub or report it directly to **Abdul Mutallif** before public disclosure.
