<div align="center">

<img src=".github/assets/logo.svg" width="96" height="96" alt="SnapSort Logo" />

# SnapSort

**Clean your Android photo gallery in seconds — swipe right to delete, swipe left to keep.**

[![Latest Release](https://img.shields.io/github/v/release/Abdul-Mutallif/SnapSort?style=for-the-badge&color=22C57E&labelColor=151922)](https://github.com/Abdul-Mutallif/SnapSort/releases/latest)
[![Android CI](https://img.shields.io/github/actions/workflow/status/Abdul-Mutallif/SnapSort/android.yml?style=for-the-badge&label=CI&labelColor=151922)](https://github.com/Abdul-Mutallif/SnapSort/actions/workflows/android.yml)
[![Offline](https://img.shields.io/badge/Network-100%25_Offline-22C57E?style=for-the-badge&labelColor=151922)](#why-snapsort-is-pure--secure)
[![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white&labelColor=151922)](#download--install)
[![License](https://img.shields.io/badge/License-MIT-9AA3B5?style=for-the-badge&labelColor=151922)](LICENSE)

[Download APK](https://github.com/Abdul-Mutallif/SnapSort/releases/latest) · [Features](#-features) · [Security & Privacy](#-why-snapsort-is-pure--secure) · [Build From Source](#-build-from-source)

</div>

---

## ✨ How It Works

```text
   ← Swipe Left                              Swipe Right →
  ┌──────────────┐                          ┌──────────────┐
  │   ✓  KEEP    │       [ Photo Card ]     │  🗑  DELETE  │
  │ Stays safe   │       120Hz Physics      │ Moves to Bin │
  └──────────────┘                          └──────────────┘
```

1. **Swipe effortlessly without popups** — Swiping right moves unwanted photos straight to the in-app **Bin**; swiping left keeps memories out of your review queue.
2. **Zero-regret Bin & Undo** — Tap **Undo** immediately on the deck, or open **Bin** anytime to inspect thumbnails and restore mistakes in one tap.
3. **Free storage in one confirmation** — Tap **Delete from Phone** inside the Bin to erase the batch via Android's native `MediaStore.createDeleteRequest`.

---

## 🚀 Features

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>⚡ 120Hz Physics Deck</h3>
      Spring snap-back, velocity flicks, non-blocking outgoing fly-off animations, and physical print-stack tilt with reactive edge glows.
    </td>
    <td width="50%" valign="top">
      <h3>🔍 Pinch & Double-Tap Zoom</h3>
      Pinch (<code>1×–4×</code>) or double-tap directly on any photo card to inspect sharpness and faces — or tap to open full-screen zoom.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>👀 Hold-to-Flip Compare</h3>
      Press & hold <b>Hold to compare</b> to instantly flash between the current shot and your last kept photo.
    </td>
    <td width="50%" valign="top">
      <h3>🌫️ Blurry First Sort</h3>
      Offline Laplacian-variance analysis scores image sharpness locally so blurry or out-of-focus photos surface first.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>🖼️ Blurred Ambient Cards</h3>
      Soft ambient blurred fill behind wide or portrait photos removes harsh black letterbox bars inside every card.
    </td>
    <td width="50%" valign="top">
      <h3>📂 Folder, Blur & Duplicate Sorting</h3>
      Filter by <i>All Photos</i>, <i>Camera</i>, <i>Screenshots</i>, or any folder, and sort by <b>Newest</b>, <b>Oldest</b>, <b>Largest</b>, <b>Blurry First</b>, or <b>Duplicates</b>.
    </td>
  </tr>
</table>

---

## 🔒 Why SnapSort is Pure & Secure

| Guarantee | Details |
| :--- | :--- |
| **No `INTERNET` permission** | `AndroidManifest.xml` declares zero network permissions — Android prevents any upload or telemetry at the OS level. |
| **Zero trackers or ads** | Built with only 3 standard AndroidX libraries (`core`, `dynamicanimation`, `recyclerview`) in a ~186 KB APK. |
| **Safe Scoped Storage** | Supports Android 14+ limited photo selection (`READ_MEDIA_VISUAL_USER_SELECTED`) and OS-confirmed batch deletion. |
| **Hardened & Reproducible** | `allowBackup="false"`, unexported internal screens (`exported="false"`), and `dependenciesInfo` disabled for clean APKs. |

See [SECURITY.md](SECURITY.md) for the complete security & privacy breakdown.

---

## 📲 Download & Install

1. Download **`SnapSort-v*.apk`** from [**GitHub Releases**](https://github.com/Abdul-Mutallif/SnapSort/releases/latest).
2. *(Recommended for auto-updates)* Paste `https://github.com/Abdul-Mutallif/SnapSort` into [**Obtainium**](https://github.com/ImranR98/Obtainium) to track and verify signed updates directly from GitHub.
3. Open the downloaded APK on your phone and allow **Install unknown apps** if prompted.

<details>
<summary><b>Verify APK Integrity & Permissions (Optional)</b></summary>

Download `SHA256SUMS.txt` alongside the APK and run:

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs SnapSort-v*.apk
aapt dump permissions SnapSort-v*.apk
```

</details>

---

## 🛠️ Build From Source

**Requirements:** JDK 17 · Android SDK (Platform `34`, Build-Tools `34.0.0`)

```bash
git clone https://github.com/Abdul-Mutallif/SnapSort.git
cd SnapSort
./gradlew testDebugUnitTest lintVitalRelease assembleRelease
```

The compiled APK is generated at `app/build/outputs/apk/release/app-release.apk`.

<details>
<summary><b>Release Signing Setup</b></summary>

1. Generate a private keystore (never commit `.jks` files):
   ```bash
   keytool -genkeypair -v -keystore release-keystore.jks -alias snapsort -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Copy `keystore.properties.example` to `keystore.properties` and fill in your credentials (or pass `SNAPSORT_KEYSTORE_*` environment variables).

</details>

---

<div align="center">

Made with ❤️ by **Abdul Mutallif** · Licensed under the [MIT License](LICENSE)

</div>
