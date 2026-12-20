<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher_round.png" width="112" alt="Media Pluse App Icon" />

# Media Pluse

**YouTube Audio/Video Streamer & Downloader, TikTok Downloader & Offline Media Player for Android**

Built with **Kotlin**, **Jetpack Compose**, **Material 3 Expressive**, and **AndroidX Media3**

![Platform](https://img.shields.io/badge/Platform-Android%20(Min%20SDK%2024%20%7C%20Target%20SDK%2036)-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Language](https://img.shields.io/badge/Language-Kotlin%202.4-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2B%20Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Package](https://img.shields.io/badge/Package-com.gifted.mediapulse-0A0D14?style=for-the-badge)

</div>

---

## Download

**[Download Media Pluse (latest APK)](https://github.com/mauricegift/media-pulse/releases/latest/download/app-release.apk)**

Or browse all versions on the [Releases page](https://github.com/mauricegift/media-pulse/releases/latest).

Install: download `app-release.apk`, open it on your Android phone (Android 7 or newer), and allow installation when prompted. Future updates can be installed over the existing app.

---

## Overview

**Media Pluse** (`com.gifted.mediapulse`) is an all-in-one Android media app: search YouTube and stream or download **audio and video** at the quality you choose, save **TikTok** videos, photo slideshows, and extracted audio, then play everything — downloads and the audio/video files already on your device — in one unified **offline media player**. Designed with a **Material 3 Expressive** interface, layered tonal surfaces, floating alert banners, and rich media/transfer notifications, Media Pluse gives you full playback controls both online and offline.

---

## Screenshots

<p align="center">
  <table>
    <tr>
      <td align="center">
        <img src="public/assets/youtube_hub.jpg" width="240" alt="YouTube Hub (Dark Theme)" /><br />
        <sub><b>YouTube Hub</b></sub>
      </td>
      <td align="center">
        <img src="public/assets/tiktok_saver.jpg" width="240" alt="TikTok Saver (Dark Theme)" /><br />
        <sub><b>TikTok Saver</b></sub>
      </td>
      <td align="center">
        <img src="public/assets/media_library.jpg" width="240" alt="Media Library (Dark Theme)" /><br />
        <sub><b>Media Library</b></sub>
      </td>
    </tr>
    <tr>
      <td align="center">
        <img src="public/assets/now_playing.jpg" width="240" alt="Now Playing Player (Light Theme)" /><br />
        <sub><b>Now Playing Sheet</b></sub>
      </td>
      <td align="center">
        <img src="public/assets/up_next_queue.jpg" width="240" alt="Up Next Queue (Light Theme)" /><br />
        <sub><b>Up Next Queue</b></sub>
      </td>
      <td align="center">
        <img src="public/assets/settings.jpg" width="240" alt="Settings & Updates (Light Theme)" /><br />
        <sub><b>Settings & Updates</b></sub>
      </td>
    </tr>
  </table>
</p>

---

## Features

### Unified Home Hub (`YouTube` & `TikTok` Tabs)
- **YouTube Tab (Default):**
  - Search by keyword or paste any YouTube URL directly (`youtube.com/watch?v=...`, `youtu.be/...`, `youtube.com/shorts/...`, `music.youtube.com`, `youtube.com/live/...`, `yt.shorts/...`).
  - Tap a result and choose **Stream audio** or **Stream video**; the download button likewise offers **Download audio** or **Download video**.
  - Choosing video opens a quality screen listing the qualities **actually available for that video** (720p preselected when available, otherwise the best available), for both streaming and downloading.
  - Switch streaming quality **inside the video player** without losing your playback position.
  - Audio streaming/downloading uses a primary source with **automatic fallback**, so playback keeps working if one source fails.
  - Automatic URL regex detection and canonical resolution with **5x automatic retry & backoff**.
  - Quick discovery chips and persisted recent search history.
- **TikTok Tab:**
  - Watermark-free HD/SD **Video streaming preview** before downloading using an inline Media3 `ExoPlayer` player.
  - **Photo Slideshow viewer** with full-screen swipeable `HorizontalPager`, single photo save, and multi-select batch saving to `Pictures/Media Pluse`.
  - **Extracted Audio** live streaming or one-tap offline download into the Library.

### Playback, Pro Video Player & Media Library
- **Background `MediaSessionService`:** Lock-screen artwork, notification transport controls, seek bar, queue navigation, `-10s` / `+10s` skip, playback speed (`0.75x`–`2.0x`), shuffle, repeat modes, and sleep timer.
- **Expandable Mini-Player & Now Playing Sheet:** Expand-up / contract-down controls and swipeable full-screen sheet with live `Song | Up Next` queue management.
- **Pro Fullscreen Video Player:** Media3 video playback with **Screen Fit** modes (`Fit`, `Crop`, `Stretch`), left-half vertical swipe for **Brightness**, right-half vertical swipe for **Volume**, double-tap `±10s` seek, playback speed, screen lock, orientation toggle, and automatic **resume playback** tracking (`% played`).
- **Unified Media Library & Folder Browser:** Separate **Audio** and **Video** tabs (Audio by default), each split into **All**, **Downloaded**, **Device**, and **Folder** — covering in-app downloads, every audio/video file on the device, and selected/opened folders with SAF drill-down browsing, video thumbnails with `% played` indicators, search in every tab, play-all/shuffle for audio, and exact-filename audio sharing. Downloaded and device media play fully offline.
- **Live Download Notifications:** Foreground/status progress notifications with real-time percentage, retry state, completion alerts, and one-tap **Cancel** action.
- **Theme Switcher:** Defaults to **Device (System)** theme with instant switching to **Light** or **Dark** themes in Settings.

---

## Powered By

Media Pluse's online features are backed by these services:

- **YouTube search & audio — [mcow API](https://mcow.gifted.eu.cc)** (our own service): powers YouTube search and is the primary source for audio streaming and downloading.
- **YouTube video & audio fallback — [yt-dl](https://github.com/mauricegift/yt-dl)** (our own open-source project, live at [yt.gifted.co.ke](https://yt.gifted.co.ke)): powers YouTube video streaming/downloading, the available-quality selection, in-player quality switching, and automatic audio fallback when the primary source fails. Building from source? You can self-host yt-dl and point the app's `YtGiftedApiClient` base URL at your own instance.
- **TikTok downloading — [TikWM API](https://www.tikwm.com)** (third-party): powers watermark-free TikTok video, photo slideshow, and audio downloads.

The offline library and player work entirely on-device and need none of these services.

---

## Languages & Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Primary Language** | Kotlin (100% Kotlin app source & Gradle Kotlin DSL `.kts`) |
| **Build & Config** | Gradle Kotlin DSL (`build.gradle.kts`, `libs.versions.toml`), XML (Manifest, Resources) |
| **UI & Styling** | Jetpack Compose (BOM `2024.09.00`), Material Design 3 Expressive, Navigation Compose, Space Grotesk / Plus Jakarta Sans / JetBrains Mono fonts |
| **Media Engine** | AndroidX Media3 (`media3-exoplayer`, `media3-session`, `media3-ui`, `media3-common`) |
| **Networking & Parsing** | OkHttp 4, Retrofit 2, Moshi Kotlin, `org.json` |
| **Local Persistence** | Room Database (KSP, schema migrations), Jetpack DataStore Preferences |
| **Image Loading** | Coil Compose |
| **Testing** | JUnit 4, Kotlin Coroutines Test, Robolectric |

---

## Project Architecture

```text
app/src/main/java/com/gifted/mediapulse/
├── MainActivity.kt                  # Edge-to-edge host, bottom NavigationBar, floating alerts
├── PulseWaveApp.kt                  # Application class & manual DI AppContainer
├── data/
│   ├── download/                    # AudioDownloadManager, TikTokMediaDownloader, DownloadNotificationHelper
│   ├── local/                       # Room DAO/DB, DataStore Preferences, DeviceAudioScanner
│   ├── model/                       # AudioTrack, ActiveDownloadState, TikTokPost models
│   ├── network/                     # McowAudioApiClient (URL regex & 5x retry), YtGiftedApiClient (YouTube audio/video + available qualities), TikWmApiClient, AppUpdateChecker
│   └── repository/                  # AudioRepository (offline-first URI & metadata resolution)
├── playback/                        # PulsePlaybackService (MediaSessionService), PlaybackControllerManager
└── ui/
    ├── components/                  # MiniPlayerBar, NowPlayingSheet, ProVideoPlayerOverlay, MediaChoiceDialogs, TrackListItem
    ├── screens/                     # HomeScreen, DiscoverScreen, TikTokScreen, LibraryScreen + LibraryMediaTabs, SettingsScreen
    ├── theme/                       # Material 3 Dark/Light ColorScheme, Shapes, Typography
    └── viewmodel/                   # MainViewModel & StateFlow UI state holders
```

---

## Prerequisites & Local Setup

- **Android Studio:** Meerkat / Ladybug or newer (AGP `9.1.1`)
- **JDK:** Java 11 or higher (configured for JVM target `11`)
- **Android SDK:** Compile SDK `36`, Min SDK `24`, Target SDK `36`

### 1. Clone the Repository
```bash
git clone https://github.com/mauricegift/media-pulse.git
cd media-pulse
```

### 2. Configure Environment Template
Inspect `.env.example` and optionally copy it to `.env` if enabling Gradle Secrets entries:
```bash
cp .env.example .env
```
> **Security Note:** `.env` and keystore files (`*.jks`, `*.keystore`) are ignored by `.gitignore`. Never commit credentials or signing keys to version control.

### 3. Build & Run Unit Tests
```bash
# Compile debug build
./gradlew assembleDebug

# Run JVM unit tests (YouTube URL regex, TikTok API parsing, client endpoints)
./gradlew :app:testDebugUnitTest --tests "com.gifted.mediapulse.McowAudioApiClientTest" --tests "com.gifted.mediapulse.TikWmApiClientTest"
```

---

## Signing, Keystore Setup & Release Deployment (APK / AAB)

Media Pluse **v1.0.0** is the first signed release. Release builds are signed with the project's own keystore (`media-pulse-release.jks`, alias `mediapulse`), supplied through environment variables — the keystore and its password are never committed to this repository.

`app/build.gradle.kts` is pre-configured with both `debugConfig` and `release` signing configurations:

```kotlin
signingConfigs {
  create("release") {
    val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/media-pulse-release.jks"
    storeFile = file(keystorePath)
    storePassword = System.getenv("STORE_PASSWORD")
    keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
    keyPassword = System.getenv("KEY_PASSWORD")
  }
}
```

### Step 1: Generate an Upload Keystore (First Time Only)
Run `keytool` from your JDK to generate `media-pulse-release.jks` with alias `mediapulse`:
```bash
keytool -genkey -v \
  -keystore media-pulse-release.jks \
  -alias mediapulse \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```
**Back up the `.jks` file and its password privately in at least two safe places (e.g. a password manager + an offline drive) and never commit them to GitHub.** Every future release must be signed with this same keystore; if you lose it or its password, updates can no longer be signed as the same app.

### Step 2: Export Signing Environment Variables
Never hardcode passwords in `build.gradle.kts`. Export them in your shell or CI runner:
```bash
export KEYSTORE_PATH="$(pwd)/media-pulse-release.jks"
export STORE_PASSWORD="your_keystore_password"
export KEY_PASSWORD="your_key_password"
export KEY_ALIAS=mediapulse
```

### Step 3: Build Release APK (Direct Sideload / GitHub Releases)
```bash
./gradlew assembleRelease
```
Output path:
```text
app/build/outputs/apk/release/app-release.apk
```

### Step 4: Build Signed Android App Bundle (`.aab` for Google Play Console)
```bash
./gradlew bundleRelease
```
Output path:
```text
app/build/outputs/bundle/release/app-release.aab
```

### Step 5: Verify Signature & Inspect Output
Verify the signed APK/AAB using `apksigner` or `jarsigner`:
```bash
jarsigner -verify -verbose -certs app/build/outputs/bundle/release/app-release.aab
```

### Step 6: Deploy to GitHub Releases or Google Play Console
- **GitHub Releases:** Attach `app-release.apk` (and checksums `sha256sum app-release.apk`) to a tagged GitHub release (`v1.0.0`).
- **Google Play Console:** Create an app with package ID `com.gifted.mediapulse`, enroll in **Play App Signing**, and upload `app-release.aab` to Internal Testing, Closed Testing, or Production tracks.
- **Version Bumps:** Increment `versionCode` and `versionName` in `app/build.gradle.kts` before every new release.

---

## Developer Contact

- **Developer:** Maurice Gift (Gifted Tech)
- **GitHub:** [https://github.com/mauricegift](https://github.com/mauricegift)

---

## License

This project is open-source and available under the [MIT License](LICENSE).
