# Musifly

**Music isn't a subscription.** A free, open-source Android music player with a Dark Obsidian & Polished Silver design.

Musifly brings your music from every platform into one sleek, chrome-accented library. Import playlists from Spotify, YouTube Music, Apple Music, Amazon Music, or a CSV/backup file, search across multiple catalogs, and play everything in a premium dark interface built with Jetpack Compose and Media3. With automatic offline caching, a spinning vinyl Now Playing screen, smart queue tools, and Android Auto support, Musifly keeps your music yours.

---

## Screenshots

| Home | Splash Screen | Search |
| :---: | :---: | :---: |
| ![Musifly Home](screenshots/home-page.jpg) | ![Splash Screen](screenshots/opening-Screen.jpg) | ![Search](screenshots/search.jpg) |
| **Audio Lab** | **Stereo Tester & Offline Cache** | |
| ![Audio Lab](screenshots/Audio_lab.jpg) | ![Stereo Tester & Offline Cache](screenshots/Audio-Lab.jpg) | |

---

## Key Features

- **Multi-Platform Import Hub** — Import playlists from **Spotify, YouTube Music, Apple Music, and Amazon Music**, or bring your own library with **CSV / JSON / M3U** backup files.
- **Unified Multi-Track Search** — Find songs, artists, and albums across sources in one search, with live quality options and recent-search history.
- **Automatic Offline Backup** — Powered by Media3 `SimpleCache`: tracks you play are cached automatically so they keep playing when your connection drops.
- **Spinning Vinyl Now Playing UI** — A polished turntable experience with live album artwork, playback controls, queue management, and lossless / Hi-Fi quality selection.
- **Smart Repeat & Smart Shuffle** — Let Smart Repeat replay a track up to 3 times, while Smart Shuffle only reshuffles upcoming songs and never restarts the track that's already playing.
- **Swipe-to-Delete & Drag-to-Reorder `Up Next`** — Fine-tune your queue in seconds with intuitive gestures.
- **Audio Lab** — Test your headphones or speakers with the stereo **Left / Right / Both** channel tester, plus EQ presets, crossfade, karaoke vocal reduction, and a sleep timer.
- **Android Auto Ready** — Browse your library and control playback safely from your car display.
- **Dark Obsidian & Polished Silver** — A high-contrast metallic theme with Orbitron and Space Grotesk typography, built to look sharp day and night.

---

## Installation Guide (For Android Users — No Coding Needed)

Getting Musifly onto your phone takes less than a minute:

1. Go to the **Releases** section on the right side of this GitHub page and download **`app-release.apk`** onto your Android phone.
2. Open your phone's **Files / Downloads** app and tap **`app-release.apk`**.
3. If Android asks *"For your security, your phone is not allowed to install unknown apps from this source"*, tap **Settings → Allow from this source**, then tap **Install**.
4. Open **Musifly**, tap any platform icon on Home to import your playlists (or search any song directly), and enjoy!

> **Requirements:** Android 8.0 (API 26) or newer. Musifly is free and does not require an account.

---

## Build From Source (For Developers)

Musifly is built with **Kotlin**, **Jetpack Compose**, and **Android Media3**.

1. **Clone the repository** and open the project folder in **Android Studio** (Ladybug or newer recommended).
2. **Sync Gradle** and let Android Studio download the required SDKs and dependencies.
3. **Run the app** by connecting an Android device or starting an emulator and pressing **Run ▶** — or build a debug APK from the terminal:

   ```bash
   ./gradlew assembleDebug
   ```

   The APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

> On Windows, use `gradlew.bat assembleDebug` instead. Building a signed release APK requires your own keystore (`keystore.properties` and `*.jks` are git-ignored and never committed).

---

## Feedback & Bug Reports

- **Found a bug or have an idea?** Open a [Bug Report](https://github.com/vinuvinayak-BW/MusiFly/issues/new?template=bug_report.md) or browse the [issue templates](https://github.com/vinuvinayak-BW/MusiFly/issues/new/choose). You can also jump there from the app: tap your profile avatar on Home and choose **Report a Bug / Request Feature**.
- **Found a security vulnerability?** Please do **not** open a public issue. Follow the private disclosure steps in [SECURITY.md](SECURITY.md).

---

## License

Musifly is open-source software released under the [MIT License](LICENSE).

Copyright © 2026 Musifly Contributors.
