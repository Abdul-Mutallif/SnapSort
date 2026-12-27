<div align="center">

<img src=".github/assets/banner-hero.svg" alt="SnapSort Material 3 Dark Showcase — Swipe Right to Clean, Swipe Left to Keep" width="100%" />

<br/><br/>

[![Latest Release](https://img.shields.io/github/v/release/Abdul-Mutallif/SnapSort?style=for-the-badge&color=22C57E&labelColor=0D121D)](https://github.com/Abdul-Mutallif/SnapSort/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Abdul-Mutallif/SnapSort/total?style=for-the-badge&color=38BDF8&label=Downloads&labelColor=0D121D)](https://github.com/Abdul-Mutallif/SnapSort/releases)
[![Android CI](https://img.shields.io/github/actions/workflow/status/Abdul-Mutallif/SnapSort/android.yml?style=for-the-badge&label=CI%20Build&labelColor=0D121D)](https://github.com/Abdul-Mutallif/SnapSort/actions/workflows/android.yml)
[![Offline First](https://img.shields.io/badge/Network-100%25_Offline-22C57E?style=for-the-badge&labelColor=0D121D)](#security)
[![Android](https://img.shields.io/badge/Android-8.0_–_16%2B-38BDF8?style=for-the-badge&logo=android&logoColor=white&labelColor=0D121D)](#download)
[![APK Size](https://img.shields.io/badge/APK-~268_KB-A78BFA?style=for-the-badge&labelColor=0D121D)](#download)
[![License](https://img.shields.io/badge/License-MIT-9AA3B5?style=for-the-badge&labelColor=0D121D)](LICENSE)

[**Download Latest APK**](https://github.com/Abdul-Mutallif/SnapSort/releases/latest) · [**Why SnapSort**](#why-snapsort) · [**Changelog**](CHANGELOG.md) · [**Workspaces**](#workspaces) · [**Gestures**](#gestures) · [**Privacy & Security**](#security) · [**Report Bug**](https://github.com/Abdul-Mutallif/SnapSort/issues/new/choose) · [**Build From Source**](#build)

</div>

---

<a id="why-snapsort"></a>

## 🎯 Why SnapSort Helps — Problem vs. Solution

<table>
  <tr>
    <th width="50%" align="left">😫 The Problem: Deleting One by One Wastes Time</th>
    <th width="50%" align="left">⚡ The SnapSort Solution: Swipe, Compare &amp; Clean Fast</th>
  </tr>
  <tr>
    <td valign="top">
      <ul>
        <li><b>3–4 slow taps for every single file:</b> In a standard gallery or file manager, cleaning photos means tapping to preview one picture, clicking Delete, confirming the dialog, returning to the grid, and repeating for the very next pic.</li>
        <li><b>Exhausting on real clutter:</b> Repeating that open → preview → delete loop across hundreds of burst shots, screenshots, WhatsApp forwards, short clips, or old PDFs/APKs quickly becomes tedious and error-prone.</li>
        <li><b>Hard to spot junk first:</b> Blurry shots and near-identical bursts stay mixed inside huge albums, and system trash deletes feel risky item by item.</li>
      </ul>
    </td>
    <td valign="top">
      <ul>
        <li><b>Continuous one-thumb swipe flow:</b> Every item is already previewed full-size on a 120Hz card — flick <b>Left to Keep</b> (immediately revealing the next shot) or <b>Right to Bin</b> in one effortless gesture.</li>
        <li><b>Smart cleanup shortcuts:</b> Jump straight to <b>Blurry First</b>, group <b>Duplicates</b> side-by-side, rank folders by <b>Largest size</b> or <b>Most items</b>, and sort Photos, Videos &amp; Documents in one place.</li>
        <li><b>Zero stress, single batch delete:</b> Fix mistakes anytime with <b>100-step Undo</b> or tap inside the <b>Bin</b> to restore, then erase everything staged in one confirmed batch at the end.</li>
      </ul>
    </td>
  </tr>
</table>

---

## ✨ How It Works

<div align="center">
  <img src=".github/assets/swipe-flow.svg" alt="SnapSort Two-Step Swipe Engine: Left to Keep, Right to Bin, Verified Deletion" width="100%" />
</div>

1. **Zero interruptions while sorting** — Flick right to stage clutter into the in-app **Bin**; flick left to keep memories and immediately line up the next shot for instant side-by-side comparison; swipe **up** anytime to inspect file metadata and share safely.
2. **Stay-open `Folders & Sort` + 100-step Undo** — Switch **Photos / Videos / Documents**, file type, sort order, or folder inside a steady-height sheet that auto-scrolls straight to your active sort chip and folder, toggles folders between **Most items** and **Largest size**, and never kicks you back to the deck after each tap; dismiss with **Back**, swipe back/down, or tap outside when ready.
3. **Clean Bin review & verified batch deletion** — Review staged cards inside a distraction-free Bin viewport without header/footer overlap. Nothing leaves your phone until you tap **Delete from Phone**, confirm the explicit delete alert dialog, and approve Android's native `MediaStore.createDeleteRequest` prompt (Android 11+ photos & videos). Track total space reclaimed with the local **Total freed** counter in **Bin** and **All caught up!**.

---

<a id="workspaces"></a>

## 🗂️ Three Dedicated Homes

Open **Folders & Sort** anytime to switch seamlessly between **Photos**, **Videos**, and **Documents** — each with its own independent queue, kept history, Bin, workspace accent color, and smart filters.

<div align="center">
  <img src=".github/assets/workspaces-showcase.svg" alt="Photos Home, Videos Home, and Documents Home Comparison" width="100%" />
</div>

<br/>

<table>
  <tr>
    <td width="50%" valign="top">
      <h3>📸 Photos Home <sub>(Default)</sub></h3>
      <ul>
        <li><b>120Hz Physics Stack:</b> Spring snap-back, momentum flicks, non-blocking fly-off, and ambient blurred card backgrounds with zero letterbox bars.</li>
        <li><b>Blurry First Sort:</b> Offline single-pass Laplacian sharpness &amp; dark-luma analysis surfaces blurry pocket shots first.</li>
        <li><b>Duplicates &amp; Burst Spotter:</b> On-device 64-bit perceptual dHash + timestamp window groups burst takes back-to-back.</li>
        <li><b>Pinch Zoom &amp; Flip Compare:</b> Pinch (<code>1×–4×</code>) or double-tap directly on cards, or hold <b>Hold to compare</b> to flash your last kept photo.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>🎬 Videos Home</h3>
      <ul>
        <li><b>Inline Smooth Card Preview:</b> Hardware-accelerated <code>TextureView</code> loop plays the active video right inside the swipe card (paused automatically while sheets are open).</li>
        <li><b>Smart Audio Control:</b> Muted by default so browsing stays quiet — tap the sound pill to unmute anytime.</li>
        <li><b>Space-Saving Video Sorts:</b> Sort by <b>Longest</b>, <b>Short Clips (≤ 6s)</b>, <b>Largest</b>, <b>Newest</b>, <b>Oldest</b>, or <b>Duplicates</b>.</li>
        <li><b>Full-Screen Player:</b> Tap any video card to scrub with full playback controls.</li>
      </ul>
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <h3>📄 Documents Home</h3>
      <ul>
        <li><b>Clean Offline Discovery:</b> Scans <i>Downloads</i>, <i>Documents</i>, <i>Telegram</i>, and <i>WhatsApp Docs</i>, plus optional custom SAF folders via <code>+</code>, with live filter chips for <b>All</b>, <b>PDF</b>, <b>Docs &amp; Office</b>, and <b>APKs</b> (automatically ignoring noisy <code>.txt</code>, <code>.log</code>, config, and archive files).</li>
        <li><b>Rich Previews Without External Apps:</b> Native Page-1 PDF preview &amp; multi-page zoomable viewer, password-locked PDF detection (<code>PDF · LOCKED</code>), extracted APK icons, and stylized Word/Spreadsheet/Slides cards.</li>
        <li><b>Document Cleanup Sorts:</b> Spot bloated files with <b>Largest</b>, clean stale installers with <b>Old APKs</b>, or group exact copies via streamed <b>SHA-256 Duplicates</b>.</li>
      </ul>
    </td>
    <td width="50%" valign="top">
      <h3>🎨 Material 3 Charcoal UI, Privacy &amp; Stats</h3>
      <ul>
        <li><b>Dark Charcoal Surfaces:</b> Clean <code>#0A0A0F</code> canvas and <code>#141318</code> cards with soft pastel Violet (Photos), Cyan (Videos), and Amber (Documents) accents across top pills, sheets, and folder badges.</li>
        <li><b>Privacy Lock Shield:</b> One-tap top-bar toggle enables <code>FLAG_SECURE</code> across the deck, Bin, sheets, and previews to hide content from Recent Apps thumbnails and block screenshots.</li>
        <li><b>Predictive Back &amp; Storage Freed Counter:</b> Native Android 13+ predictive back gestures plus local tracking of cumulative gigabytes and items permanently deleted.</li>
        <li><b>Phones, Foldables &amp; Tablets:</b> Adaptive deck sizing (<code>460dp–500dp</code>) and 4- to 5-column Bin grids across <code>sw600dp</code> and <code>w840dp</code> screens.</li>
      </ul>
    </td>
  </tr>
</table>

---

<a id="gestures"></a>

## 🎮 Gesture & Control Guide

| Gesture / Control | Action |
| :--- | :--- |
| **Swipe Left** / Tap **Keep** | Marks item safe, removes from queue, and sets it as your **Hold to compare** reference |
| **Swipe Right** / Tap **Delete** | Moves item into that workspace's **Bin** (zero storage erased yet) |
| **Swipe Up on Top Card** | Opens the **File Details & Share** sheet (folder, size, added date, resolution/duration/pages, path, full **Preview**, and scoped **Share**) |
| **Pinch (`1×–4×`) / Double-Tap** | Zoom directly inside a Photo card without leaving the deck |
| **Tap Top Card** | Open full-screen inspector (`ZoomImageView` · Scrubbable `VideoView` · Multi-Page `PdfRenderer` / `Open in External App`) |
| **Tap Folder Pill (`Folders & Sort`)** | Stay-open sheet: switch Workspace, File Type, Order, or Folder, toggle **Most items / Largest size**, or reset kept counts live — press **Back**, swipe back/down, or tap outside to return to the deck |
| **Tap Privacy Shield** *(Top Bar)* | Toggles **Privacy Lock** (`FLAG_SECURE`) on/off to block screenshots & Recent Apps previews |
| **Press & Hold `Hold to compare`** | Temporarily flips top card to reveal your previous kept shot or duplicate group anchor |
| **Tap Sound Pill** *(Videos)* | Toggle **Muted** / **Sound On** right on the card |
| **Tap `Undo`** | Restores your last decision onto the top of the deck (up to 100 steps) |
| **Tap `Bin` Item** | In Bin screen: **Tap** to restore back to deck · **Long-press** to preview full screen |

---

## 💬 Offline Bug Reports & Feedback

SnapSort collects **zero crash telemetry** automatically. If something goes wrong:

1. **Automatic Local Crash Saver:** If an unexpected error occurs, SnapSort saves the anonymized stack trace + Android/device info locally (automatically redacting all file paths and media URIs) and offers a **Copy & Report** sheet on next launch.
2. **Manual Diagnostics Anytime:** Open **Folders & Sort → Report Bug** to copy clean device/app diagnostics and jump straight to [GitHub Issue Templates](https://github.com/Abdul-Mutallif/SnapSort/issues/new/choose) in your phone's browser.

---

<a id="security"></a>

## 🛡️ Privacy & Zero-Telemetry Architecture

<div align="center">
  <img src=".github/assets/privacy-shield.svg" alt="SnapSort Privacy Metrics: 0 Bytes Sent, ~268 KB APK, 3 AndroidX Libraries, API 26+" width="100%" />
</div>

<br/>

| Guarantee | Details |
| :--- | :--- |
| **Zero `INTERNET` Permission** | `AndroidManifest.xml` declares neither `INTERNET` nor `ACCESS_NETWORK_STATE`. Android blocks all network traffic at the OS level. |
| **Minimal Dependencies (~268 KB)** | Built strictly with Java + 3 lightweight AndroidX artifacts (`core`, `dynamicanimation`, `recyclerview`) — zero ad SDKs, telemetry, or Kotlin stdlib bloat. |
| **Scoped On-Demand Permissions** | **Photos** requests `READ_MEDIA_IMAGES` (+ Android 14+ partial access `READ_MEDIA_VISUAL_USER_SELECTED`); **Videos** requests `READ_MEDIA_VIDEO`; **Documents** requests `MANAGE_EXTERNAL_STORAGE` only if you open Documents Home on Android 11+ (with optional extra SAF folders via `+`). |
| **Privacy Lock & Input Hardening** | Optional top-bar `FLAG_SECURE` toggle hides screenshots & Recent Apps thumbnails; `SafeSecurityHelper` strips Unicode Bidi/control chars from filenames, rejects path traversal, restricts `FileProvider` strictly to bounded `shared_preview` cache copies, and disables cloud/device backups (`allowBackup="false"`, `backup_rules.xml`, `data_extraction_rules.xml`). |

Read the full security model in [SECURITY.md](SECURITY.md).

---

<a id="download"></a>

## 📲 Download & Install

1. Download the signed **`SnapSort-v*.apk`** from [**GitHub Releases**](https://github.com/Abdul-Mutallif/SnapSort/releases/latest).
2. *(Optional auto-updates)* Add `https://github.com/Abdul-Mutallif/SnapSort` in [**Obtainium**](https://github.com/ImranR98/Obtainium) to track and verify signed GitHub releases automatically.
3. Open the downloaded `.apk` on Android and allow **Install unknown apps** when prompted.

<details>
<summary><b>🔐 Verify Official APK Signature, SHA-256 Checksum & Permissions</b></summary>

Download `SHA256SUMS.txt` alongside `SnapSort-v*.apk` from the release page and inspect locally:

```bash
sha256sum -c SHA256SUMS.txt
apksigner verify --print-certs SnapSort-v*.apk
aapt dump permissions SnapSort-v*.apk
```

Confirm `aapt dump permissions` lists **zero** `android.permission.INTERNET` entries.

</details>

---

<a id="build"></a>

## 🛠️ Build From Source

**Requirements:** JDK 17 · Android SDK (`compileSdk 34`, Build-Tools `34.0.0`)

```bash
git clone https://github.com/Abdul-Mutallif/SnapSort.git
cd SnapSort
./gradlew testDebugUnitTest lintVitalRelease assembleRelease
```

The release APK is compiled to `app/build/outputs/apk/release/app-release.apk`.

<details>
<summary><b>🔑 Release Keystore Signing Setup</b></summary>

1. Generate a private RSA 4096 keystore (kept private and gitignored):
   ```bash
   keytool -genkeypair -v -keystore release-keystore.jks -alias snapsort -keyalg RSA -keysize 4096 -validity 10000
   ```
2. Copy [`keystore.properties.example`](keystore.properties.example) to `keystore.properties` and add your credentials (or export `SNAPSORT_KEYSTORE_PATH`, `SNAPSORT_KEYSTORE_PASSWORD`, `SNAPSORT_KEY_ALIAS`, and `SNAPSORT_KEY_PASSWORD`).

</details>

<details>
<summary><b>🧩 Project Architecture & Core Modules</b></summary>

- [`MainActivity.java`](app/src/main/java/com/swipeclean/gallery/MainActivity.java) — Edge-to-edge workspace host (`Photos`, `Videos`, `Documents`), permission flows, intro shimmer animation, Privacy Lock toggle, and deck binding
- [`SwipeSession.java`](app/src/main/java/com/swipeclean/gallery/model/SwipeSession.java) — Pure Java queue state machine, sort/filter orchestration, duplicate grouping, and 100-step undo history
- [`SwipeDeckView.java`](app/src/main/java/com/swipeclean/gallery/ui/SwipeDeckView.java) & [`PhotoCardView.java`](app/src/main/java/com/swipeclean/gallery/ui/PhotoCardView.java) — 120Hz `SpringAnimation` physics deck, pinch zoom, swipe-up inspection trigger, inline `TextureView` video playback, and Page-1 PDF / file card rendering
- [`AlbumPickerDialog.java`](app/src/main/java/com/swipeclean/gallery/ui/AlbumPickerDialog.java) & [`ItemDetailsDialog.java`](app/src/main/java/com/swipeclean/gallery/ui/ItemDetailsDialog.java) — Stay-open Material 3 Charcoal **Folders & Sort** sheet and **File Details & Share** inspector with API 33+ predictive back
- [`GlassEffectHelper.java`](app/src/main/java/com/swipeclean/gallery/ui/GlassEffectHelper.java) — Material 3 Charcoal surface styling, tonal chips, `RenderEffect` backdrop blur (`API 31+`), and spring touch physics
- [`BlurDetector.java`](app/src/main/java/com/swipeclean/gallery/data/BlurDetector.java), [`DuplicateDetector.java`](app/src/main/java/com/swipeclean/gallery/data/DuplicateDetector.java) & [`DocumentDetector.java`](app/src/main/java/com/swipeclean/gallery/data/DocumentDetector.java) — Offline Laplacian sharpness, 64-bit dHash burst matching, and streamed SHA-256 document deduplication
- [`MediaRepository.java`](app/src/main/java/com/swipeclean/gallery/data/MediaRepository.java), [`BinActivity.java`](app/src/main/java/com/swipeclean/gallery/BinActivity.java) & [`SwipeStateStore.java`](app/src/main/java/com/swipeclean/gallery/data/SwipeStateStore.java) — MediaStore / SAF discovery, workspace Bins, safe deletion confirmation flows, and lifetime storage-freed tracking
- [`SafeSecurityHelper.java`](app/src/main/java/com/swipeclean/gallery/util/SafeSecurityHelper.java) & [`PhotoPreviewActivity.java`](app/src/main/java/com/swipeclean/gallery/PhotoPreviewActivity.java) — URI/path validation, Bidi filename sanitization, bounded `FileProvider` sharing, `FLAG_SECURE`, and full-screen media/PDF viewer

</details>

---

<div align="center">

<img src=".github/assets/logo.svg" width="56" height="56" alt="SnapSort App Icon" />

**SnapSort · Crafted by Abdul Mutallif**

Open source under the [MIT License](LICENSE) · Contributions welcome in [CONTRIBUTING.md](CONTRIBUTING.md)

</div>
