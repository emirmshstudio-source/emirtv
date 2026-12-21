# EmirTV

[🇬🇧 English](README.md) | **🇹🇷 Türkçe**

**Android TV** (uzaktan kumanda / D-Pad odaklı) ve **Android telefonlar** için açık kaynaklı, sade ve hızlı medya oynatıcı.

Resmî web sitesi ve indirme adresi: **https://emirmahir.com**

---

## Önemli Yasal Uyarı ve İçerik Politikası

- **EmirTV tamamen boş bir medya oynatıcıdır.**
- Uygulama içerisinde herhangi bir canlı TV kanalı, film, dizi, çalma listesi (M3U / Xtream), yayın rehberi (EPG) veya üçüncü taraf eklenti deposu **yer almaz**.
- EmirTV hiçbir medya içeriği barındırmaz, sunmaz, dağıtmaz veya önermez.
- Kullanıcı, uygulamaya kendi eklediği M3U/M3U8 bağlantılarından, Xtream Codes hesaplarından, XMLTV yayın rehberlerinden ve `.cs3` uyumlu eklenti depolarından tek başına sorumludur.

---

## Temel Özellikler

- **IPTV Desteği:** Kullanıcı tanımlı M3U / M3U8 bağlantıları ve Xtream Codes (canlı TV, film, dizi) desteği.
- **Yayın Rehberi (EPG):** Kullanıcı tarafından sağlanan XMLTV kaynakları için program rehberi ve arka plan güncellemesi.
- **Telefondan QR ile Aktarım:** Aynı yerel Wi-Fi ağı üzerinden telefon kamerasıyla TV’ye hızlı liste ve depo adresi gönderme.
- **Modüler Eklenti Desteği:** Kullanıcının kendi eklediği `.cs3` uyumlu dış eklenti ve depoları yönetebileceği boş eklenti altyapısı.
- **Android TV ve Mobil Tasarım:** TV’de kumanda yön tuşları, Merkez/Seçim ve Geri tuşlarına göre tasarlanmış karanlık arayüz; Android telefonlarda dokunmatik kullanım.
- **Gelişmiş Oynatma Motoru:** AndroidX Media3 (ExoPlayer) + FFmpeg yazılım ses çözücüsü, çoklu altyazı özelleştirme, ses/altyazı senkronizasyonu ve kaldığı yerden devam etme.
- **Doğrulanmış Güncelleme Kontrolü:** SHA-256 özeti ve dijital imza doğrulaması destekli uygulama içi güncelleme akışı.

---

## İndirme ve Kurulum

Hazır kurulum paketleri **[emirmahir.com](https://emirmahir.com)** ve **[GitHub Sürümleri](https://github.com/emirmshstudio-source/emirtv/releases)** sayfasında sunulur.

- **Hangi dosyayı indirmeliyim?** Cihazınızın işlemci türünden emin değilseniz tüm Android TV ve Android telefonlarda çalışan genel **`EmirTV-v*.apk`** dosyasını indirin. İşlemciye özel daha küçük paketler (`arm64-v8a`, `armeabi-v7a`, `x86_64`, `x86`) uygulama içi hızlı güncellemeler içindir.
- **Minimum Android Sürümü:** Android 9.0 (API 28)
- **Hedef Platformlar:** Android TV, Google TV ve Android telefonlar

---

## Kaynak Koddan Derleme

Gereksinimler:
- JDK 17 veya üzeri
- Android SDK (`compileSdk` / `targetSdk` 37, `minSdk` 28)

Genel açık kaynak sürümünü derlemek için:

```bash
./gradlew :app:assemblePublicEditionDebug
```

Derlenen kurulum paketleri `app/build/outputs/apk/publicEdition/debug/` klasöründe oluşur.

---

## Üçüncü Taraf Açık Kaynak Bileşenler

EmirTV, açık kaynak ekosistemindeki güçlü bileşenlerden yararlanır. Kullanılan kütüphanelerin, gömülü ikili dosyaların (SHA-256 doğrulama özetleriyle birlikte) ve lisans bildirimlerinin tam listesi için [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) dosyasına bakın.

---

## Lisans

Bu proje **GNU General Public License v3.0 (GPL-3.0)** kapsamında lisanslanmıştır. Ayrıntılar için [LICENSE](LICENSE) dosyasına bakın.
