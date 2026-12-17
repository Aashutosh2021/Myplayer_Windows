# 🎵 MyPlayer for Windows — v7.4 Release Notes

**Full Android v7.4 Feature Parity + Desktop Automatic Sign-In & UI Polish**

MyPlayer for Windows **v7.4** (`7.4.0`) brings complete feature parity with **MyPlayer for Android v7.4**, adds **1-Click Automatic Browser Sign-In** for Spotify and YouTube Music, and resolves dark-mode, Crimson UI, and artwork rendering issues for desktop release.

---

## ✨ What's New

### 🔐 1-Click Automatic Browser Sign-In (Spotify & YouTube Music)
- **Automatic Sign-In Tab**: Click **Sign In Automatically** in Settings → Connect Spotify or Connect YouTube Music to open a clean isolated popup in your installed Chromium browser (Microsoft Edge, Google Chrome, or Brave). Sign in normally (including Google/Apple/Facebook SSO) and MyPlayer automatically captures your session cookies, closes the popup, and starts syncing.
- **Manual Options Preserved**: **Paste Cookie** (and YouTube **Playlist Link** import + Brand Account Page ID / Auth User Index) remain fully available alongside Auto Sign-In.

### 🎛️ On-Device 4-Stem AI Separation & Interactive 3D Stage
- **HTDemucs ONNX 4-Stem Separation**: Locally split tracks into **Vocals, Drums, Bass, and Music & BG** with real-time per-stem volume faders, solo/mute toggles, cached separation reuse, and WAV export inside Stem Studio.
- **Manual 3D Stem Stage + Classic Manual 8D**: Position individual stems in a Sims-style interactive **3D Stage** (azimuth, elevation, and distance cues) or switch anytime to the classic **Manual 8D** radar & path editor without losing either workflow.
- **Recordable 3D Gesture Paths & Custom Presets (`StemGesturePresetStore`)**: Record custom **Flat (L–R / Front–Back)** or **Up ↕ Down** stem movement trajectories, play them back in **Ping-Pong** or **Loop** mode with adjustable speed and glowing 3D motion trails, and save/load named custom 3D presets.

### 🎨 Live Custom Color Picker, Artist Hub & Curated Playlists
- **Live Color Picker & Accent System**: Customize accents and surfaces live in **Settings → Appearance** across **Original Smooth UI** (Light & Dark) and **Neo-Brutalist Crimson UI**.
- **Artist Detail Hub & Developer Playlists**: Explore rich Artist Hub pages directly from Search and browse curated **Aashutosh's Dev Mix** / Developer Playlists on Home with refreshable tracklists and full-sheet browsing.

### ⚡ Smart Playback Essentials & Desktop Widget Polish
- **Zero-Volume Auto-Pause & Auto-Resume**: Automatically pauses playback when volume drops to `0` and resumes cleanly when raised back up.
- **AutoSense Dynamic Loudness & Upgraded Sleep Timer**: Adaptive loudness compensation and refined desktop sleep timer controls.
- **Floating Mini-Player Styles**: Choose between **Compact Pill**, **Square**, and **Wide** floating mini-player styles.

---

## 🛠️ Bug Fixes & Polish

- **Dark Mode Font Readability Fixed**: Fixed `MyPlayerNightColorScheme` where dynamic `PureWhite`/`CharcoalPrimary` tokens evaluated to dark ink on dark backgrounds in Dark Mode, making Material 3 buttons, labels, switches, and chips crisp and high-contrast again.
- **Removed Unwanted Neon-Green Default Accent**: Removed legacy `NEON_GREEN`, migrated saved preferences automatically to **Pure Silver** (`PURE_EDITORIAL`), and replaced stray neon-green text/icons on Home Daylist cards, Library Replay cards, and Signal Path dialogs with theme-aware accent colors.
- **Crimson UI Card & Shadow Contrast Fixed**: Fixed black-box row artifacts and invisible artist names in Quick Picks, Home track rows, and segmented tabs caused by applying `.brutalistShadow(...)` over transparent backgrounds — cards now render with opaque Cream/Gold surfaces and crisp ink borders.
- **Developer Playlist & Artwork Recovery**: Fixed blank dark album art tiles when `/api/developer-playlist` or cached tracks reference Android-only `file:///data/user/0/...` paths; Windows now resolves them directly to `i.ytimg.com` thumbnails with a clean icon placeholder fallback.
- **Lyrics Engine v2, Atomic Telemetry & Recommendations**: Rebuilt multi-provider lyrics matching & script conversion, added atomic `.inflight` telemetry queue flushing with email validation, improved Phonk/Lofi recommendation continuity, and hardened Spotify `429`/`401` handling plus Compose key stability.

---

## 📦 Build & Verification Summary

- **Unit & Integration Test Suite**: Verified with `.\gradlew.bat :app:test --rerun-tasks --console=plain` — **235 tests passing across 41 test specs** (`0` failures, `0` errors, `0` skipped).
- **Packaging Outputs**:
  - Windows MSI Installer: `app\build\compose\binaries\main\msi\MyPlayer-7.4.0.msi` (via `.\gradlew.bat :app:packageMsi`)
  - Windows EXE Installer: `app\build\compose\binaries\main\exe\MyPlayer-7.4.0.exe` (via `.\gradlew.bat :app:packageExe`)
  - Portable App: `app\build\compose\binaries\main\app\MyPlayer\MyPlayer.exe` (via `.\gradlew.bat :app:createDistributable`)
- **Requirements**: Windows 10 / 11 (64-bit); Auto Sign-In uses Microsoft Edge (preinstalled on Windows), Google Chrome, or Brave if present, with Manual Cookie Paste always available as fallback.
