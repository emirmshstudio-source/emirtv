# EmirTV

**English** | [🇹🇷 Türkçe](README.tr.md)

Open-source, fast, and clean media & IPTV player designed for **Android TV** (remote / D-Pad focused) and **Android phones**.

Official website & downloads: **https://emirmahir.com**

---

## Important Legal Disclaimer & Content Policy

- **EmirTV is a completely empty media player.**
- The application does **not** include any live TV channels, movies, series, playlists (M3U / Xtream), TV guides (EPG), or third-party plugin repositories.
- EmirTV does **not** host, provide, stream, distribute, or endorse any media content.
- Users are solely responsible for any M3U/M3U8 playlists, Xtream Codes accounts, XMLTV guides, or `.cs3`-compatible plugin repositories they choose to add.

---

## Key Features

- **IPTV Support:** Add your own M3U / M3U8 playlists and Xtream Codes accounts (live TV, movies, and series).
- **TV Guide (EPG):** Program guide support for user-provided XMLTV sources with background refresh.
- **Phone-to-TV Wi-Fi QR Transfer:** Quickly send playlist or repository URLs from a phone camera to your TV over the same local Wi-Fi network.
- **Modular Plugin Framework:** Empty `.cs3`-compatible plugin architecture for managing user-added extensions and repositories.
- **Android TV & Mobile Design:** Dark interface built for D-Pad remote navigation (directional keys, OK/Select, Back) with clear focus states, plus touch support on Android phones.
- **Playback Engine:** AndroidX Media3 (ExoPlayer) + FFmpeg software audio decoder, customizable subtitles, audio/subtitle sync, and resume playback.
- **Verified In-App Updates:** Built-in update check with SHA-256 checksum and signing-certificate verification.

---

## Download & Installation

Ready-to-install APK packages are available at **[emirmahir.com](https://emirmahir.com)** and on the **[GitHub Releases](https://github.com/emirmshstudio-source/emirtv/releases)** page.

- **Which APK should I install?** If you are unsure about your device's processor type, download the universal **`EmirTV-v*.apk`** file (works on all supported Android TV and Android phone devices). The smaller ABI-specific APKs (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) are used automatically for faster in-app updates.
- **Minimum Android Version:** Android 9.0 (API 28)
- **Target Platforms:** Android TV, Google TV, and Android phones

---

## Building from Source

Requirements:
- JDK 17 or newer
- Android SDK (`compileSdk` / `targetSdk` 37, `minSdk` 28)

To build the public open-source edition:

```bash
./gradlew :app:assemblePublicEditionDebug
```

Built APKs are placed under `app/build/outputs/apk/publicEdition/debug/`.

---

## Third-Party Open-Source Components

EmirTV uses several open-source libraries and components. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) for the complete list of third-party libraries, bundled binaries (with SHA-256 checksums), and license notices.

---

## License

This project is licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE) for full license text.
