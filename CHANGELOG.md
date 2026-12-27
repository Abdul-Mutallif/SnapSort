# Changelog

All notable releases of **SnapSort** are documented here.

---

## [v1.3.2] - 2026-12-27

### Added
- **Folder Sort Toggle (`Most items` / `Largest size`):** Switch folder ranking inside the **Folders & Sort** header while keeping `All …` pinned first, persisted across sessions via `SwipeStateStore`.
- **Auto-Scroll to Active Selections:** Opening **Folders & Sort** or switching workspaces smoothly scrolls **Order** horizontally to the active sort chip and **Folders** vertically to your active folder.
- **README Problem -> Solution Guide:** Added a clear side-by-side comparison showing why SnapSort replaces repetitive one-by-one gallery preview-and-delete steps.

### Fixed & Improved
- **Non-Overlapping Bin Viewport:** Replaced floating translucent Bin overlays with fixed `#0A0A0F` top header and bottom CTA panels so thumbnails scroll cleanly in their own viewport without bleeding behind cards or buttons.
- **Steady `Folders & Sort` Height & Smooth Tab Transitions:** Kept the sheet height steady when viewing 1-folder or loading states instead of collapsing to one row, and added `170ms` `AutoTransition` choreography between Photos, Videos, and Documents.

---

## [v1.3.1] - 2026-12-26

### Added
- **100% Offline Crash Diagnostics & Recovery (`OfflineCrashReporter`):** Captures the last uncaught Java stack trace + device/Android info locally without adding `INTERNET` permission. Automatically redacts personal storage paths (`/storage/...`, `/sdcard/...`), media URIs, and Unicode Bidi controls before showing a **Copy & Report** recovery sheet on next launch.
- **In-App Report Bug & Diagnostics Sheet:** Open **Folders & Sort -> Report Bug** anytime to copy sanitized diagnostics and open GitHub Issues in your phone's browser.
- **GitHub Issue Templates:** Structured forms for Bug Reports, Feature/UI Suggestions, and private Security Vulnerability advisories in `.github/ISSUE_TEMPLATE/`.

### Fixed
- **Share Button Icon Fit:** Centered the **Share** icon and label inside the bottom pill of **File Details** with crisp dark ink contrast across all workspaces.

---

## [v1.3.0] - 2026-12-26

### Added
- **Material 3 Charcoal UI:** Unified `#0A0A0F` dark canvas and `#141318` cards paired with soft pastel Violet (`Photos`), Cyan (`Videos`), and Amber (`Documents`) accents across headers, pills, sheets, and folder badges.
- **Privacy Lock Shield (`FLAG_SECURE`):** Top-bar shield button blocks screenshots and hides live thumbnails in Android Recent Apps across the deck, Bin, preview, and dialogs.
- **Stay-Open `Folders & Sort` Sheet:** Switch workspaces (`Photos | Videos | Documents`), Document file types, Sort order, or folders without closing the sheet prematurely; press Back, swipe back/down, or tap outside to return to the updated deck.
- **Swipe Up -> File Details & Share:** Swipe upward on any card to inspect folder, size, added date, specs (dimensions, duration, or PDF pages/MIME), and storage path, or jump to **Preview** / **Share** via scoped `FileProvider`.
- **Lifetime Storage Freed Counter:** Tracks cumulative reclaimed gigabytes and deleted file counts locally in **Bin** and **All caught up!**.
- **Android 13+ Predictive Back & Deprecation Cleanup:** Registered native `OnBackInvokedCallback` across sheets and resolved all Java deprecation warnings.

### Changed
- **Focused Documents Workspace:** Filtered Documents Home strictly to **All**, **PDF**, **Docs & Office**, and **APKs** — removing **Archives** and **Text** chips and excluding `.txt`, `.log`, `.csv`, `.md`, `.json`, `.xml`, `.zip`, `.rar`, `.7z`, `.tar`, `.gz`, and `.bz2` clutter files.
- **Cleaner UI Polish:** Removed the white press glow on blank sheet spaces, matched active folder badge colors to workspace accents, and removed the droplet icon from **Blurry First**.

### Security Hardening
- Added `SafeSecurityHelper` for Bidi/control-character filename sanitization, path traversal rejection, and bounded `FileProvider` staging strictly scoped to `shared_preview/`.
- Added explicit `backup_rules.xml` & `data_extraction_rules.xml` alongside `android:allowBackup="false"`.

---

## [v1.2.0] - 2026-12-22

### Added
- **Three Dedicated Homes:** Photos Home, Videos Home (`TextureView` inline muted preview + **Longest** / **Short Clips** sorts), and Documents Home (Page-1 PDF preview, locked PDF badge, APK icons, **Old APKs**, and SHA-256 **Duplicates**).
- Safe permanent-delete confirmation dialogs across Photos, Videos, and Documents Bins.

---

## [v1.1.0] - 2026-12-20

### Added
- Offline **Duplicates** sort mode using 64-bit perceptual dHash + timestamp grouping in **Folders & Sort**, plus **Hold to compare** anchor toggle.

---

## [v1.0.1] - 2026-12-20

### Fixed
- Fixed Keep/Delete scaled circle icon clipping and aligned bottom dock capsule labels.

---

## [v1.0.0] - 2026-12-20

### Added
- Initial open-source offline release: 120Hz spring swipe physics (`Left = Keep`, `Right = Delete`), on-card pinch zoom, offline **Blurry First** sharpness sorting, **Bin** recovery, 100-step **Undo**, and automated GitHub release workflow.
