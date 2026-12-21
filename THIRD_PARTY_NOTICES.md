# Üçüncü Taraf Açık Kaynak Bildirimleri (Third-Party Notices)

EmirTV, aşağıdaki açık kaynaklı proje ve kütüphaneleri kullanır. İlgili tüm bileşenler kendi lisans koşullarına tabidir ve proje bütünü [GNU General Public License v3.0 (GPL-3.0)](LICENSE) ile uyumlu biçimde dağıtılır.

---

## 1. GPL-3.0 Uyumlu Bileşenler ve Uyarlamalar

### CloudStream SDK ve Android Köprü Dosyaları
- **Kaynak proje:** [recloudstream/cloudstream](https://github.com/recloudstream/cloudstream)
- **Lisans:** GNU General Public License v3.0 (GPL-3.0)
- **Kullanım:**
  - `app/libs/cloudstream-api.jar` — `.cs3` eklenti uyumluluğu için kullanılan SDK paketi. Derleme sırasında aşağıdaki SHA-256 özeti ile doğrulanır:
    - `SHA-256`: `ac5ab006a1309ce8154edf58ec95fffc626e69d58fb43fdf3a547f2349b9429e`
  - `app/src/main/java/com/lagradost/api/ContextHelper.kt` — CloudStream v4.8.0 `ContextHelper.android.kt` (GPL-3.0) referans alınarak uyarlanmış Android bağlam köprüsü.
  - `app/src/main/java/com/lagradost/cloudstream3/network/WebViewResolver.kt` — CloudStream v4.8.0 `WebViewResolver.android.kt` (GPL-3.0) referans alınarak uyarlanmış WebView çözümleyici köprüsü.

### NewPipeExtractor
- **Paket:** `com.github.teamnewpipe:NewPipeExtractor`
- **Kaynak proje:** [TeamNewPipe/NewPipeExtractor](https://github.com/TeamNewPipe/NewPipeExtractor)
- **Lisans:** GNU General Public License v3.0 (GPL-3.0)

### TorrServer
- **Dosya:** `app/libs/torrserver-16k.aar`
  - `SHA-256`: `9065e736c4669df1153048c22258c71227dd5c4cff44620d5fbd72d45263059e`
- **Kaynak proje:** [recloudstream/torrentserver](https://github.com/recloudstream/torrentserver) ([YouROK/TorrServer](https://github.com/YouROK/TorrServer) tabanlı)
- **Lisans:** GNU General Public License v3.0 (GPL-3.0)

---

## 2. Medya, Ağ ve Altyapı Kütüphaneleri

| Bileşen | Paket / Proje | Lisans |
| --- | --- | --- |
| AndroidX Media3 (ExoPlayer, HLS, DASH, Cronet, OkHttp, UI) | `androidx.media3:*` | Apache License 2.0 |
| Jellyfin Media3 FFmpeg Decoder | `org.jellyfin.media3:media3-ffmpeg-decoder` | LGPL / GPL (FFmpeg bileşenleri dâhil) |
| Jetpack Compose, AndroidX TV, Room, WorkManager, Lifecycle | `androidx.*` | Apache License 2.0 |
| Material Components for Android | `com.google.android.material:material` | Apache License 2.0 |
| Chromium Cronet Embedded | `org.chromium.net:cronet-embedded` | BSD-3-Clause |
| OkHttp & OkHttp DNS-over-HTTPS | `com.squareup.okhttp3:*` | Apache License 2.0 |
| Coil / Coil 3 | `io.coil-kt:*`, `io.coil-kt.coil3:*` | Apache License 2.0 |
| Kotlin & Kotlinx (Serialization, DateTime, Reflect, Coroutines) | `org.jetbrains.kotlin*` | Apache License 2.0 |
| Ktor HTTP | `io.ktor:ktor-http` | Apache License 2.0 |
| ZXing Core (QR Kod üretimi) | `com.google.zxing:core` | Apache License 2.0 |
| Jsoup | `org.jsoup:jsoup` | MIT License |
| Ksoup | `com.fleeksoft.ksoup:ksoup` | MIT License |
| Jackson Kotlin Module | `com.fasterxml.jackson.module:jackson-module-kotlin` | Apache License 2.0 |
| Mozilla Rhino | `org.mozilla:rhino` | Mozilla Public License 2.0 (MPL-2.0) |
| juniversalchardet | `com.github.albfernandez:juniversalchardet` | Mozilla Public License 1.1 / GPL / LGPL |
| FuzzyWuzzy | `me.xdrop:fuzzywuzzy` | GNU General Public License v2.0 |
| cryptography-kotlin | `dev.whyoleg.cryptography:*` | Apache License 2.0 |
| iptv-org/database (yalnızca kanal adları listesi, yayın bağlantısı içermez) | `app/src/main/assets/cloud_channel_names.txt` | Unlicense (Kamuya Açık) |
| JUnit 4 (Test) | `junit:junit` | Eclipse Public License 1.0 |

---

## 3. Kaynak Koda Erişim

Bu projenin tam kaynak kodu ve derleme tanımları GPL-3.0 lisans koşulları gereği açık olarak paylaşılır. Herhangi bir lisans veya telif bildirimiyle ilgili düzeltme talebi için proje deposu veya **https://emirmahir.com** üzerinden iletişime geçilebilir.
