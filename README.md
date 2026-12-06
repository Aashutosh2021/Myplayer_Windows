# 🎵 MyPlayer for Windows (v7.2)

<div align="center">

![Platform](https://img.shields.io/badge/Platform-Windows%2010%20%7C%2011-0078D6?style=for-the-badge&logo=windows&logoColor=white)
![Version](https://img.shields.io/badge/Version-v7.2-brightgreen?style=for-the-badge)
![Kotlin](https://img.shields.io/badge/Kotlin-100%25-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Compose Multiplatform](https://img.shields.io/badge/UI-Compose%20Multiplatform-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Audio Engine](https://img.shields.io/badge/Audio-JavaSound%20%2B%20VLCJ-E95420?style=for-the-badge)
![Architecture](https://img.shields.io/badge/Architecture-MVVM%20%2B%20Clean-FF6F00?style=for-the-badge)
![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)

<p align="center">
  <b>A modern, high-performance Windows desktop music player built with Compose Multiplatform. Features a redesigned MyPlayer Library UI, separated Normal / YouTube / Spotify playlists, direct hardware-accelerated 48kHz PCM audio, keyboard shortcuts, synced lyrics, dark/light themes, and DualBud mode for split-earbud playback.</b>
</p>

<p align="center">
  <a href="https://github.com/Aashutosh2021/Myplayer_Windows/releases/latest">
    <img src="https://img.shields.io/badge/Download-Windows%20(v7.2)-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Download Windows Release" />
  </a>
  <a href="https://github.com/Aashutosh2021/MyPlayer_Android">
    <img src="https://img.shields.io/badge/Android%20Mobile-MyPlayer%20v7.2-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="MyPlayer for Android" />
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

## 🌟 What's New in v7.2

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
- **🚀 "What's New in v7.2" In-App Dialog**:
  - Automatic startup changelog highlighting the MyPlayer Library redesign, separated playlist sources, desktop shortcuts, stream renewal, and notifications fix.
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
│   │   │   │       ├── data/        # Repositories, YouTube Music & Lyrics APIs
│   │   │   │       ├── dualbud/     # Split-earbud mixer, FIFO buffers & audio routing
│   │   │   │       ├── playback/    # Audio playback controllers & resolvers
│   │   │   │       └── ui/          # Compose Desktop screens, theme & navigation
│   │   │   └── resources/           # App icons, fonts, and assets
│   │   └── test/                    # Split-channel playback unit tests (20 specs)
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
   git clone https://github.com/Aashutosh2021/MyPlayer_Windows.git
   cd MyPlayer_Windows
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
  `app\build\compose\binaries\main\msi\MyPlayer-7.2.0.msi`

- **Build Windows Executable Installer**:
  ```bash
  .\gradlew.bat :app:packageExe
  ```
  The installer `.exe` will be output to:
  `app\build\compose\binaries\main\exe\MyPlayer-7.2.0.exe`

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
