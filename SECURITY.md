# Security & Privacy Policy

**SnapSort** is built to be auditable, offline-only, and strictly minimal.

## Privacy & Security Guarantees

1. **Zero Network Access (`No INTERNET` permission)**
   - `AndroidManifest.xml` does **not** declare `android.permission.INTERNET` or `android.permission.ACCESS_NETWORK_STATE`.
   - The Android OS prevents the app from making any network connection, uploading photos, or sending analytics/crash telemetry.

2. **Minimal Gallery Permissions**
   - **Android 14+ (API 34+)**: `READ_MEDIA_IMAGES` and `READ_MEDIA_VISUAL_USER_SELECTED` (supports partial photo selection).
   - **Android 13 (API 33)**: `READ_MEDIA_IMAGES`.
   - **Android 8–12 (API 26–32)**: `READ_EXTERNAL_STORAGE` (and `WRITE_EXTERNAL_STORAGE` capped at `maxSdkVersion="29"`).
   - No location, contacts, camera, microphone, or background services are used.

3. **Safe Scoped-Storage Deletion**
   - Swiping right moves photos into an in-app **Bin** without touching files on disk until the user explicitly taps **Delete from Phone** inside the Bin.
   - On Android 11+, deletion uses `MediaStore.createDeleteRequest`, which requires explicit OS confirmation before files are removed.

4. **Local State & Backup Hardening**
   - `android:allowBackup="false"` prevents ADB or cloud backups from extracting app preferences (`SharedPreferences` holding reviewed IDs and cached local blur scores).
   - `dependenciesInfo { includeInApk = false; includeInBundle = false }` removes Google's binary dependency block for clean, reproducible APKs.
   - All activities except the launcher `MainActivity` are marked `android:exported="false"`.

## Verifying an Official APK

Check the APK SHA-256 checksum against the release `SHA256SUMS.txt` and inspect the signing certificate and permissions:

```bash
sha256sum SnapSort.apk
apksigner verify --print-certs SnapSort.apk
aapt dump permissions SnapSort.apk
```

## Reporting a Vulnerability

If you discover a security or privacy issue, please open a private security advisory on GitHub or report it directly to **Abdul Mutallif** before public disclosure.
