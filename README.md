# KitapFiyat

[Türkçe](#türkçe) | [English](#english)

### Ekran Görüntüleri / Screenshots

<p align="center">
  <img src="screenshots/kutuphanede.jpg" width="180" alt="Kütüphanede sekmesi" />
  <img src="screenshots/satin-al.jpg" width="180" alt="Satın Al sekmesi" />
  <img src="screenshots/kitap-detay.jpg" width="180" alt="Kitap detayı ve fiyatlar" />
  <img src="screenshots/menu-yedekleme.jpg" width="180" alt="Yedekleme ve tamamlama menüsü" />
  <img src="screenshots/etiket-yonetimi.jpg" width="180" alt="Tür ve etiket yönetimi" />
</p>

---

## Türkçe

Kitap barkodlarını (ISBN-13) okutarak veya kitap adı yazarak kitap bilgilerini ve çevrimiçi kitapçı fiyatlarını tek yerde toplayan, **Kütüphanede** ve **Satın Al** listeleriyle kişisel kitap arşivi tutmanızı sağlayan Android uygulamasıdır.

### Kurulum

#### Gereksinimler
- **Android Studio** (güncel sürüm)
- **JDK 11** veya üzeri
- **Android 8.0 (API 26)** veya üzeri bir Android cihaz / emülatör

#### Adımlar
1. Depoyu bilgisayarınıza klonlayın:
   ```bash
   git clone https://github.com/gurkanozsoy/KitapFiyat.git
   cd KitapFiyat
   ```
2. **Android Studio** üzerinden `File → Open` diyerek `KitapFiyat` klasörünü açın ve Gradle senkronizasyonunun tamamlanmasını bekleyin.
3. Android cihazınızda **Geliştirici Seçenekleri → USB Hata Ayıklama** özelliğini açıp bilgisayara bağlayın (veya bir emülatör başlatın) ve **Run (`app`)** tuşuna basın.

Alternatif olarak terminalden doğrudan Debug APK derleyebilirsiniz:
```bash
# Windows (PowerShell / CMD)
.\gradlew.bat assembleDebug

# macOS / Linux
./gradlew assembleDebug
```
Oluşan APK dosyası `app/build/outputs/apk/debug/app-debug.apk` konumunda yer alır.

### Kullanım

- **Barkod Okutma (`+` Butonu):**
  - Kitap arkasındaki ISBN-13 barkodunu kameraya okutun; kitap bilgileri hızla listeye eklenir ve mağaza fiyatları arka planda canlı olarak güncellenir.
  - **Flaş:** Düşük ışıkta flaşı açıp kapatabilirsiniz.
  - **Seri Tarama:** Kamera kapanmadan arka arkaya birden fazla kitabı tarayıp kuyruğa alabilirsiniz.
  - **Elle ISBN:** Barkodu okunmayan veya yırtık kitaplar için ISBN-13 numarasını elle girebilirsiniz.
- **İki Sekmeli Arşiv (`Kütüphanede` / `Satın Al`):**
  - Sahip olduğunuz kitapları **Kütüphanede** sekmesinde, almayı planladığınız kitapları **Satın Al** sekmesinde takip edebilirsiniz.
  - **Satın Al** listesindeki bir kitabı aldığınızda kart üzerindeki **Alındı** tuşuyla veya detay ekranından **Kütüphaneye Taşı** diyerek tek dokunuşla aktarabilirsiniz.
- **Arama ve İnternetten Fiyatıyla Getirme:**
  - Arama kutusuna yazdığınız kitap aktif sekmenizde varsa hemen filtrelenir.
  - Kayıtlı olmayan bir kitap adı yazdığınızda **İnternette Ara (Fiyatıyla Getir)** seçeneğiyle kitabı bilgileri ve fiyatlarıyla bulup **Satın Al'a Ekle** veya **Kütüphaneye Ekle** diyebilirsiniz.
- **Kitap Detayı ve Düzenleme:**
  - Kitaba dokunarak kapak, yazar, yayınevi, mağaza fiyat linkleri ve otomatik atanan kategori etiketlerini görebilir; **Düzenle** ile bilgileri elle güncelleyebilir veya **Fiyatları Yenile** diyebilirsiniz.
- **Eksik Bilgileri Tamamla:**
  - Yazar veya yayınevi eksik kitaplar varsa üstteki **Tamamla** bandıyla veya **Diğer → Eksik Bilgileri Tamamla** menüsünden toplu olarak tamamlayabilirsiniz.
- **Excel (`.xlsx`) ve JSON Yedekleme:**
  - Üst menüdeki **Excel** tuşuyla aktif sekmedeki kitapları (`Kitap Adı`, `Yayınevi`, `Yazar`) `.xlsx` olarak kaydedebilirsiniz.
  - **Diğer → JSON Yedek Al / Yedekten Yükle** ile tüm kütüphanenizi yedekleyip başka cihaza kayıpsız aktarabilirsiniz.
- **Türkçe ve İngilizce Dil Desteği:**
  - Uygulama cihazınızın sistem dilini otomatik algılar; isterseniz **Diğer → Dil / Language** menüsünden **Sistem Dili**, **Türkçe** veya **English** arasında anında geçiş yapabilirsiniz.

#### Desteklenen Kitapçılar ve Kaynaklar
- **Fiyat Arama (Mağazalar):** Kitapyurdu, NadirKitap (Sahaf), BKM Kitap, D&R, İdefix
- **Kitap Bilgileri:** Google Books, OpenLibrary

### Lisans

Bu proje [MIT Lisansı](LICENSE) altında lisanslanmıştır.

---

## English

An Android application for scanning book barcodes (ISBN-13) or searching by book title to gather book details and bookstore prices in one place, while organizing your personal **In Library** (`Kütüphanede`) and **To Buy** (`Satın Al`) lists.

### Installation

#### Requirements
- **Android Studio** (latest version)
- **JDK 11** or higher
- An Android device or emulator running **Android 8.0 (API 26)** or higher

#### Steps
1. Clone the repository:
   ```bash
   git clone https://github.com/gurkanozsoy/KitapFiyat.git
   cd KitapFiyat
   ```
2. Open the `KitapFiyat` folder in **Android Studio** (`File → Open`) and wait for Gradle sync to finish.
3. Enable **USB Debugging** on your Android device (or start an emulator) and click **Run (`app`)**.

Alternatively, build a Debug APK from the command line:
```bash
# Windows (PowerShell / CMD)
.\gradlew.bat assembleDebug

# macOS / Linux
./gradlew assembleDebug
```
The generated APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

### Usage

- **Barcode Scanning (`+` Button):**
  - Point the camera at a book's ISBN-13 barcode; book metadata appears immediately while store prices load progressively in the background.
  - **Flash (Torch):** Toggle the camera flash in low-light environments.
  - **Batch Scan:** Keep the camera open to queue multiple books in a row.
  - **Manual ISBN:** Enter a 13-digit ISBN manually if the barcode is damaged or unreadable.
- **Two-Tab Library (`Kütüphanede` / `Satın Al`):**
  - Track owned books in **Kütüphanede** (In Library) and your wishlist in **Satın Al** (To Buy).
  - Move books between lists with one tap using **Alındı** on cards or **Kütüphaneye Taşı / Satın Al Listesine Taşı** in the detail screen.
- **Local & Online Title Search:**
  - Typing in the search bar filters your current tab immediately.
  - If a book is not saved yet, use **İnternette Ara (Fiyatıyla Getir)** to look it up online with live prices and save it directly to **Satın Al** or **Kütüphanede**.
- **Book Details & Editing:**
  - Tap any book to view its cover, author, publisher, store offer links, and auto-assigned category tags, or tap **Düzenle** to edit metadata manually and **Fiyatları Yenile** to refresh prices.
- **Auto-Fill Missing Metadata:**
  - Use the **Tamamla** banner (or **Diğer → Eksik Bilgileri Tamamla**) to fill missing author/publisher fields across existing books.
- **Excel (`.xlsx`) Export & JSON Backup:**
  - Tap **Excel** in the top bar to export the active tab (`Kitap Adı`, `Yayınevi`, `Yazar`) to an `.xlsx` spreadsheet.
  - Use **Diğer → JSON Yedek Al / Yedekten Yükle** to back up and restore your entire collection without losing existing books.
- **Turkish & English Language Support:**
  - The app automatically follows your device language, and you can switch anytime between **System Default**, **Türkçe**, and **English** via **More → Language / Dil**.

#### Supported Bookstores & Sources
- **Price Lookup (Stores):** Kitapyurdu, NadirKitap (Second-hand), BKM Kitap, D&R, İdefix
- **Book Metadata:** Google Books, OpenLibrary

### License

This project is licensed under the [MIT License](LICENSE).
