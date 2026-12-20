# SnapSort

**Clean your Android gallery with zero clutter — swipe right to delete, swipe left to keep.**

Crafted by **Abdul Mutallif** · Pure offline & open source.

---

## Why SnapSort is Pure & Secure

- **100% Offline (No `INTERNET` permission):** Physically impossible to upload your photos, metadata, or usage data anywhere.
- **Zero Trackers, Zero Ads, Zero Analytics:** Uses only 3 standard AndroidX libraries (`core`, `dynamicanimation`, `recyclerview`).
- **Safe Non-Destructive Swiping:** Swiping right moves photos to an in-app **Bin** where you can restore any accidental swipe with one tap before confirming permanent device deletion (`MediaStore.createDeleteRequest` on Android 11+).
- **Hardened & Auditable:** `android:allowBackup="false"`, non-launcher activities unexported (`exported="false"`), and `dependenciesInfo` disabled for reproducible open-source APKs.

---

## Features

- **Swipe Right → Delete (Bin) · Swipe Left → Keep** with 60/120fps physics, spring snap-back, and tactile haptics.
- **Instant Undo & Bin Restore:** Undo immediately on the deck or open **Bin** anytime to inspect and restore photos.
- **Hold-to-Flip Compare:** Press & hold **Hold to compare** to flash between the current photo and your previous kept photo.
- **Direct On-Card Pinch & Double-Tap Zoom:** Inspect faces and focus right on the card (`1×–4×`), plus full-screen preview on tap.
- **Blurred Ambient Card Fill:** Smooth blurred backdrop inside each card removes flat black letterbox bars.
- **On-Device Blurry-First Sorting:** Sorts photos locally by Laplacian sharpness, plus **Newest**, **Oldest**, **Largest**, and folder filtering.
- **Android 8–16 Ready:** Edge-to-edge layout, Android 14+ limited-access support (`READ_MEDIA_VISUAL_USER_SELECTED`), and Material You monochrome launcher icon.

---

## Download & Verify on Your Phone

1. Download the signed `SnapSort-v*.apk` and `SHA256SUMS.txt` from [GitHub Releases](https://github.com/Abdul-Mutallif/SnapSort/releases/latest) (or install and auto-update via **Obtainium** using `https://github.com/Abdul-Mutallif/SnapSort`).
2. *(Optional)* Verify integrity before installing:
   ```bash
   sha256sum -c SHA256SUMS.txt
   apksigner verify --print-certs SnapSort.apk
   ```
3. Open the APK on your Android phone and allow **Install unknown apps** if prompted.

---

## Build From Source

### Requirements
- JDK 17
- Android SDK (Platform 34, Build-Tools 34.0.0)

### 1. Create a Release Signing Key (One-Time, Private!)
Never share or commit your keystore file or passwords:

```bash
keytool -genkeypair -v \
  -keystore release-keystore.jks \
  -alias snapsort \
  -keyalg RSA -keysize 4096 -validity 10000
```

Copy `keystore.properties.example` to `keystore.properties` and fill in your values (already gitignored).

### 2. Run Tests & Build Release APK

```bash
./gradlew testDebugUnitTest lintVitalRelease assembleRelease
```

The output APK is generated at:
`app/build/outputs/apk/release/app-release.apk`

---

## License

MIT License — see [LICENSE](LICENSE).
