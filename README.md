# 🎵 MyPlayer for Windows (v7.5-vc77)

<div align="center">

![Platform](https://img.shields.io/badge/Platform-Windows%2010%20%7C%2011-0078D6?style=for-the-badge&logo=windows&logoColor=white)
![Version](https://img.shields.io/badge/Version-v7.5--vc77-brightgreen?style=for-the-badge)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Compose Multiplatform](https://img.shields.io/badge/UI-Compose%20Multiplatform-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Audio Engine](https://img.shields.io/badge/Audio-JavaSound%20%2B%20VLCJ-E95420?style=for-the-badge)
![Architecture](https://img.shields.io/badge/Architecture-MVVM%20%2B%20Clean-FF6F00?style=for-the-badge)
![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)

<p align="center">
  <b>A modern, high-performance Windows desktop music player built with Compose Multiplatform. Features on-device HTDemucs ONNX 4-Stem AI separation with an interactive Manual 3D Stage & recordable gesture paths, 1-Click Automatic Browser Sign-In (+ Manual Cookie Paste) for Spotify & YouTube Music, Crimson UI & live Color Picker, Artist Hub & curated Developer Playlists, AutoSense Loudness, Floating Mini-Player widget styles, direct 48kHz PCM audio, keyboard shortcuts, synced lyrics, and DualBud mode.</b>
</p>

<p align="center">
  <a href="https://github.com/Aashutosh2021/Myplayer_Windows/releases/latest">
    <img src="https://img.shields.io/badge/Download-Windows%20(v7.5--vc77)-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Download Windows Release" />
  </a>
  <a href="https://github.com/Aashutosh2021/MyPlayer_Android">
    <img src="https://img.shields.io/badge/Android%20Mobile-MyPlayer%20v7.5%20(vc81)-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="MyPlayer for Android" />
  </a>
</p>

<p align="center">
  Looking for mobile? Check out <a href="https://github.com/Aashutosh2021/MyPlayer_Android"><b>MyPlayer for Android</b></a> (<a href="https://github.com/Aashutosh2021/MyPlayer_Android/releases/latest">Latest APK Release</a>).
</p>

</div>

---

## 📸 Screenshots

<div align="center">

### 🏠 Home Screen
<img src="docs/screenshots/Home_screen.png" alt="Home Screen" width="90%" />

<br/><br/>

### 🌙 Dark Mode / Night Theme
<img src="docs/screenshots/Darkmode_screen.png" alt="Dark Mode Screen" width="90%" />

<br/><br/>

### 🎵 Now Playing & Synchronized Lyrics
<img src="docs/screenshots/NowPlaying_screen.png" alt="Now Playing Screen" width="90%" />

<br/><br/>

<table align="center" width="100%">
  <tr>
    <td align="center" width="50%">
      <b>🔥 Trending & Hotlist</b><br/>
      <img src="docs/screenshots/Hotlist_screen.png" alt="Hotlist Screen" width="100%" />
    </td>
    <td align="center" width="50%">
      <b>📚 Library & Playlists</b><br/>
      <img src="docs/screenshots/Library_screen.png" alt="Library Screen" width="100%" />
    </td>
  </tr>
</table>

</div>

---

## 🌟 What's New in v7.5-vc77

- **✨ Complete BitChord-PC Desktop UI Redesign (`Original` Theme)**: Frameless `1280×820` window with custom drag strip and window controls, `260.dp` frosted sidebar with scrollable Playlists section, `300.dp` right-docked `Lyrics` / `Up Next` drawer (`Esc` to close), floating `668×56.dp` PlayerBar pill with AutoMix glow & hover-blur LCD scrubber, and redesigned Home, Search, Trending, Library, Playlist Detail, Downloads, and Settings pages (`640.dp` grouped cards + live search).
- **🎨 New Appearance Modes (`Dark | System | Light` & `Simple | Glassy` Player)**: Added Windows registry-backed `System` theme mode alongside `Dark` and `Light`, plus `Simple` (3-pool mesh + arch) and `Glassy` (blurred overscanned artwork) full-screen Now Playing modes with responsive fade-masked lyrics, animated quality badges, and the dual-deck `AutomixOverviewDialog`.
- **🎧 True Source-Rate Audio Matching & Bit-Perfect Bypass**: Matched audio output sample rates honestly to source streams (`activeBitDepth` reporting without synthetic upsampling), fixed equal-power crossfade handoff, added zero-mutation bit-perfect DSP bypass, and flagged DRC formats (`isDrcFormat`).
- **⚡ Faster Database, DSP & Startup Performance**: Enabled SQLite WAL/memory pragmas (`synchronous=NORMAL`, `temp_store=MEMORY`, 16 MB cache), zero-allocation DSP processing (`processReusable`), cached palette artwork thumbnails (`w120-h120`), and faster startup splash transition.

### Previous v7.5-vc76 Highlights (Retained)

- **📥 Full Spotify Playlist Import (>100 Tracks, Fixes #2)**: Removed the 100-track embed short-circuit and added paginated GraphQL/REST fetching (including anonymous TOTP tokens for public URL imports) plus pagination for Liked Songs (up to 2,000) and User Playlists (up to 500).
- **▶️ Queue & Playlist Mid-Song Pause/Skip Fix (Fixes #2)**: Prevented `autoMixProEnabled` from forcing crossfade/dual-VLC transitions when Crossfade is Off, preserved 11-char YouTube `videoId`s through playlist playback/retry/proxy renewal, blocked expired URLs from overwriting renewed ones, invalidated stale `itag`/`clen` chunk caches, and turned mid-stream proxy failures into auto-recovery instead of skipping to the next track.
- **🔊 Bundled 64-Bit Audio Engine & Sound Recovery (Fixes #4)**: Ships with a bundled 64-bit audio-only VLC runtime (no system VLC required), removes unbundled `--audio-resampler=soxr`, forwards VLC errors to `Player.Listener.onPlayerError` for auto-retry, prevents secondary crossfade failures from breaking primary audio routing, and adds `2s`-cooldown `SourceDataLine` reopen recovery when switching/unplugging audio devices.
- **⚡ Fast `VISIONOS` Streaming & Accurate Playback Timing**: Switched primary YouTube stream lookup to `VISIONOS` (`0.1`) with cached `sw.js_data` `visitorData`, aligned chunk-proxy `User-Agent` headers per client (`c=`) with failed-client exclusion on HTTP 403/410 renewal, upgraded `NewPipeExtractor` to `v0.26.5`, replaced the fake `180_000L` idle duration fallback with `0L`, and defaulted Crossfade to **Off**.
- **🎨 Mouse & Keyboard UI Switching + Live Desktop Toasts (Fixes #5)**: Added visible bottom-center in-app Toast feedback (`2.6s`), `Ctrl+Shift+U` UI theme toggle shortcut, focus rings + `Enter`/`Space` handling on sidebar & theme picker cards, clickable Player Style cards/dots with Prev/Next + `ArrowLeft`/`ArrowRight`/`Enter`, full-row clickable switches, `Escape`/`Enter` + full-size layout on the Dual UI tour dialog, and startup theme-load race protection.
- **🔄 Same-Version Build Update Detection (`vc76`, Android Parity)**: Detects newer `versionCode` builds under the same `versionName` (`v7.5-vc76`), disambiguates cached installer files (`-b76`), displays build numbers in the update dialog & notification, and snoozes per build key.

### Previous v7.4 Highlights (Retained)

- **🔐 1-Click Automatic Browser Sign-In (+ Manual Cookie Paste) for Spotify & YouTube Music**: Sign in directly via a clean Microsoft Edge / Google Chrome / Brave popup window (`DesktopBrowserCookieCapture`) that automatically captures session cookies and completes setup when login finishes, while keeping manual cookie paste (and YouTube Playlist Link import) available as fallback.
- **🌓 Dark Mode, Crimson UI & Artwork Contrast Polish**: Fixed dark-on-dark Material 3 button/control text in Dark Mode, removed unwanted neon-green default accents (auto-migrated to Pure Silver), fixed Crimson UI card shadows/contrast on Quick Picks and Home rows, and added automatic YouTube thumbnail recovery for Developer Playlist and legacy Android artwork URIs.
- **🎛️ On-Device 4-Stem AI Separation (HTDemucs ONNX)**: Separate any song locally into **Vocals, Drums, Bass, and Music & BG** with real-time per-stem volume faders, solo/mute toggles, saved track cache, and WAV export in Stem Studio.
- **🌐 Interactive Manual 3D Stem Stage & Dual Manual 8D Editor**: Position every stem in a live **3D Sims-style stage** with horizontal azimuth, elevation, and distance cues — or switch anytime to the classic **Manual 8D** radar & path editor without losing either workflow.
- **☝️ Recordable 3D Gesture Paths & Saved Custom Presets**: Teach any stem custom **Flat (L-R / Front-Back)** or **Up ↕ Down** motion, play it back in **Ping-Pong** or **Loop** mode with adjustable speed and glowing 3D motion trails, and save/load named custom 3D presets (`StemGesturePresetStore`).
- **🎨 Live Custom Color Picker & Artist Hub**: Customize accents and surfaces in real time from **Settings → Appearance** alongside **Original Smooth UI** and **Neo-Brutalist Crimson UI**, explore **Artist Detail Hub** pages from Search, and browse curated **Developer Playlists** on Home.
- **⚡ Smart Playback Essentials, AutoSense Loudness & Floating Mini-Player Styles**: Zero-Volume Auto-Pause & Auto-Resume, AutoSense dynamic loudness, upgraded Sleep Timer, and Compact Pill / Square / Wide Floating Mini-Player widget styles.
- **🛡️ Lyrics Engine v2, Atomic Telemetry, Phonk/Lofi & Spotify Hardening**: Rebuilt multi-provider lyrics matching & script conversion, lossless crash telemetry with atomic `.inflight` queue flushing, Phonk/Lofi recommendation continuity, and Spotify 429/401 & Compose key crash fixes.

### Previous v7.2 Highlights (Retained)

- **📚 MyPlayer Library UI Redesign & Replay Stats**: Matched Android's Library experience with the Listening Experience banner, 2-column Quick Shortcuts, separated Normal / YouTube Music / Spotify playlist carousels, Replay dialog, and dedicated `PlaylistsTab`.
- **🗂️ Separated Playlist Sources & YTM-Only Filter**: Added SQLite migration/backfill for `source` and `externalId` so normal playlists stay separate from synced YouTube Music and Spotify playlists, while filtering out non-music YouTube video playlists.
- **⌨️ Desktop Shortcuts, Hover Controls & Signal Path Inspector**: Full `Ctrl+Space/Arrows/M/F` + `Escape` keyboard shortcuts, mouse-wheel volume adjustment, hover states, MiniPlayer Prev/Next buttons, and an upgraded Desktop Signal Path Inspector.
- **🔄 Stream Renewal, 429 Backoff & Notifications Fix**: Automatic HTTP 403/410 stream URL renewal and 429 `Retry-After` backoff in `DesktopChunkStreamProxy`, plus ordered Firestore `:runQuery` notifications without 429 storms.

---

## 🌟 Highlights & Features

- **✨ Custom Native Branding & Squircle App Icon**:
  - Full multi-resolution Windows `.ico` asset (16x16, 24x24, 32x32, 48x48, 64x64, 128x128, 256x256) with smooth squircle alpha masking. Zero default Kotlin launcher icons.
- **🛠️ Interactive Installer with Desktop Icon Prompt**:
  - Windows `.msi` and `.exe` installers feature an interactive checkbox allowing users to choose whether to create desktop and start menu shortcuts upon installation (`--win-shortcut-prompt`).
- **🔗 Search via YouTube / YouTube Music Link**:
  - Direct URL search bar pasting: paste any YouTube or YouTube Music link to immediately resolve, stream, and match metadata.
- **🚀 "What's New in v7.5 (Build 77)" In-App Dialog**:
  - Automatic startup changelog highlighting the BitChord-PC desktop UI redesign, `Dark/System/Light` and `Simple/Glassy` player themes, source-rate audio matching, and faster SQLite/DSP startup performance.
- **☕ In-App Developer Support (UPI / Coffee)**:
  - Support ad-free open-source development directly via GPay, PhonePe, or UPI QR code.
- **🎧 Dual Bud Mode (Split Earbud Playback)**:
  - Play two separate songs simultaneously—one in your **Left earbud** and another in your **Right earbud**.
  - Independent play/pause, seek bars, and volume sliders for each channel.
  - **Instant Earbud Swap**: Reverse Left $\leftrightarrow$ Right channels on the fly without stopping playback.
  - Seamless pause/resume: retains exact audio frame timestamps without restarting from zero.
- **⚡ High-Fidelity Desktop Audio Engine**:
  - Direct hardware output via Windows `javax.sound.sampled.SourceDataLine` at 48,000 Hz, 16-bit signed little-endian PCM.
  - Built-in VLCJ (`libvlc`) background transcoding supporting MP3, FLAC, M4A, OGG, and streaming audio.
- **🖥️ Desktop-Optimized User Interface**:
  - Persistent vertical navigation bar for fluid switching between Home, Search, Hotlist, Library, and Dual Bud screens.
  - Clean Now Playing screen with focused album art, playback controls, and real-time synchronized lyrics.
- **🌓 Dark & Light Day/Night Themes**:
  - One-click toggle between sleek dark mode and crisp high-contrast light mode.
- **🌐 Hybrid Playback & Streaming**:
  - Stream music directly from online sources with fast search, autocomplete, and hotlists.
  - Play local audio files from your Windows storage.
- **📜 Synced Lyrics**:
  - Live synchronized karaoke-style lyrics with silky-smooth auto-scroll and manual line jumping.

---

## 🏗️ Architecture & Tech Stack

MyPlayer for Windows follows **Clean Architecture** and **MVVM** with strict Unidirectional Data Flow:

| Component | Technology |
| :--- | :--- |
| **Language** | [Kotlin](https://kotlinlang.org/) (Coroutines, StateFlow, Flow) |
| **UI Framework** | [Compose Multiplatform for Desktop](https://www.jetbrains.com/lp/compose-multiplatform/) (Material 3) |
| **Audio Core** | JavaSound API (`SourceDataLine`), VLCJ (`libvlc`), and AndroidX Media3 compatibility bridge |
| **Networking** | [OkHttp3](https://square.github.io/okhttp/) & [Retrofit](https://square.github.io/retrofit/) |
| **Image Loading** | [Coil 3](https://coil-kt.github.io/coil/) (Desktop JVM target with memory & disk caching) |
| **Packaging** | Compose Desktop Gradle Plugin (Standalone distributables & MSI installers) |

---

## 📁 Repository Structure

```text
MyPlayer_Windows/
├── app/
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/
│   │   │   │   ├── android/media/   # JavaSound SourceDataLine AudioTrack hardware sink
│   │   │   │   ├── androidx/        # Desktop Media3 & Room runtime shims
│   │   │   │   └── com/example/myplayer/
│   │   │   │       ├── data/        # Repositories, YouTube/Spotify APIs, auth capture & Lyrics
│   │   │   │       ├── dualbud/     # Split-earbud mixer, FIFO buffers & audio routing
│   │   │   │       ├── playback/    # Audio playback controllers & resolvers
│   │   │   │       ├── stems/       # HTDemucs ONNX 4-stem engine, 3D stage & gesture presets
│   │   │   │       └── ui/          # Compose Desktop screens, theme & navigation
│   │   │   └── resources/           # App icons, fonts, and assets
│   │   └── test/                    # Unit & integration test suite (235 tests across 41 specs)
│   └── build.gradle.kts
├── docs/
│   └── screenshots/                 # High-resolution desktop screenshots
├── gradle/                          # Gradle wrapper
└── README.md
```

---

## 🚀 Getting Started

### Prerequisites

- **Windows 10 / 11** (64-bit)
- **JDK 17** or **JDK 21**
- *(Optional)* [VLC Media Player 64-bit](https://www.videolan.org/vlc/) installed at `C:\Program Files\VideoLAN\VLC` for extended codec transcode support.

### Clone & Run

1. **Clone the repository**:
   ```bash
   git clone https://github.com/Aashutosh2021/Myplayer_Windows.git
   cd Myplayer_Windows
   ```

2. **Run in development mode**:
   ```bash
   .\gradlew.bat :app:run
   ```

3. **Run unit tests**:
   ```bash
   .\gradlew.bat test
   ```

---

## 📦 Building Distributables & Installers

- **Generate Standalone Portable App**:
  ```bash
  .\gradlew.bat :app:createDistributable
  ```
  The packaged application will be generated at:
  `app\build\compose\binaries\main\app\MyPlayer\MyPlayer.exe`

- **Build Windows MSI Installer**:
  ```bash
  .\gradlew.bat :app:packageMsi
  ```
  The installer `.msi` will be output to:
  `app\build\compose\binaries\main\msi\MyPlayer-7.5.0.msi`

- **Build Windows Executable Installer**:
  ```bash
  .\gradlew.bat :app:packageExe
  ```
  The installer `.exe` will be output to:
  `app\build\compose\binaries\main\exe\MyPlayer-7.5.0.exe`

---

## 🤝 Contributing

Contributions are welcome! Feel free to open issues or submit pull requests:

1. Fork the project.
2. Create your feature branch (`git checkout -b feature/amazing-feature`).
3. Commit your changes (`git commit -m 'Add amazing feature'`).
4. Ensure all tests pass (`.\gradlew.bat test`).
5. Push to the branch (`git push origin feature/amazing-feature`).
6. Open a Pull Request.

---

## 📄 License

This project is licensed under the [MIT License](LICENSE).
