NOT:BU WEP TEKNOLOJİSİYLE YAPILMIŞ BİR İLK DENEME SÜRÜMÜ BİR OYUNDUR ASIL GERCEK OYUN MOTORUYLA YAPILMIŞ BİR OYUN DEĞİLDİR BU YÜZDEN BAZI AKSİLİKLER VARDIR AMA BİR KAÇ GÜN SONRA ASIL OYUN SİZLERLE

# Frekans-0: Yankı

**Frekans-0: Yankı**, karanlık bir yeraltı araştırma tesisinde geçen, hem **Tek Oyunculu (Çevrimdışı)** hem de **Eşli (Co-op)** oynanabilen birinci şahıs 3B hayatta kalma-korku Android oyunudur.

Tesisin 3 sigortasını yerleştir, kilitli güvenlik kapılarını anahtar kartlarıyla aç, 4 basamaklı tahliye şifresini çöz ve seni dinleyen varlıklara yakalanmadan istasyondan kaç.

---

## İndirme (APK)

Bilgisayar veya ek araç gerekmeden doğrudan telefonuna kurmak için:

1. Sağdaki (veya üstteki) **[Releases](../../releases/latest)** sayfasına git.
2. **`Frekans0-Yanki.apk`** dosyasını indir.
3. İndirilen APK dosyasına dokunarak Android cihazına kur *(gerekirse "Bilinmeyen kaynaklara izin ver" seçeneğini onayla)*.

---

## Öne Çıkan Özellikler

### 1. Tek Oyunculu ve Gerçek Zamanlı Co-op
- **Çevrimdışı Hikâye / Hayatta Kalma:** İnternet olmadan tek başına tesisin derinliklerinde hayatta kal.
- **Oda Kur / Katıl / Hızlı Eşleşme:** Oda kodu paylaşarak arkadaşlarınla aynı istasyonda eş zamanlı co-op oyna; kapı kilitleri, kartlar, işaret fişekleri, şok etkileri ve yaratık konumları oyuncular arasında senkronize edilir.
- **Mikrofon ve Gizlilik Mekaniği:** Ses seviyen arttıkça düşmanlar seni daha uzaktan duyabilir; eğilerek ses izini düşürebilir ve metal dolaplara saklanabilirsin.

### 2. Dört Farklı Yaratık ve Hayatta Kalan Müttefikler
- **Yankı-01:** Oyuncu seslerini ve çağrılarını taklit ederek tuzak kuran ana avcı.
- **Gölge-04:** Tamamen kördür fakat en küçük ayak sesini ve gürültüyü algılar; yakınındayken eğil ve sessiz kal.
- **Sürüngen-07:** Hızlı koridor ve duvar avcısı; yüksek ışıklı **İşaret Fişeği** ile geri püskürtülebilir.
- **Nöbetçi-09:** Ağır zırhlı tesis muhafızı; **Yüksek Voltaj Şok Cihazı** ile geçici olarak felç edilebilir.
- **Müttefik NPC'ler:** Giriş bölgesindeki **Dr. Selin Kaya** ve **Teknisyen Kerem** ile konuşarak istasyon durumu hakkında bilgi ve destek alabilirsin.

### 3. Envanter (`ÇANTA`), Harita ve Kara Kutu Dosyaları
- **Ekipman Yönetimi:** Yedek Pil, Acil İlaç Çantası, Sakinleştirici Hap, İşaret Fişeği, Yüksek Voltaj Şok Cihazı ve UV Fener Modülü.
- **Güvenlik Kapıları & Anahtar Kartları:** Seviye-1 / Seviye-2 anahtar kartları ile zırhlı menteşeli güvenlik kapılarını aç.
- **Canlı İstasyon Haritası:** Çanta içinden tesis planını, kendi konumunu, sigorta/tahliye noktalarını ve kapıları gerçek zamanlı gör.
- **Kara Kutu Kayıtları & Tehdit Dosyası:** Koridorlardan topladığın Kara Kutu kayıtlarını istediğin zaman tekrar dinle ve keşfettiğin 4 haneli şifre ipuçlarını takip et.

### 4. Üst Düzey Grafik ve Kamera Efektleri
- **5 Hazır Profil + Özel Ayarlar:** `DÜŞÜK`, `ORTA`, `YÜKSEK`, `ULTRA` ve **`4K SİNEMATİK`** (4K süper örnekleme, 4096px dinamik gölge, 16x anizotropik filtreleme, 120 FPS desteği).
- **Atmosfer:** Gerçekçi konik el feneri ışığı, düşük pilde ışık titremesi, volumetrik ışık huzmesi, PBR yüzey yansımaları, HDR Bloom, film greni, kromatik sapma, yürüme/koşma kamera sarsıntısı ve yorulma nefesi.

### 5. Akıllı Sanal Yatay Mod (Sensör Koruması)
- Telefonunun jiroskop/ekran döndürme sensörü arızalıysa veya cihaz dikeyde takılı kalıyorsa oyun bunu otomatik algılar; gerekirse cihaz dikey modda sanılırken tüm arayüzü ve 3B kamerayı **90° sanal yatay** başlatır.
- İstersen Ayarlar içinden **Akıllı Otomatik**, **Sistem Yatayı** veya **Zorunlu Sanal Yatay (90°)** modları arasında seçim yapabilirsin.

### 6. Hesap Sistemi ve Kaldığın Yerden Devam Etme
- Kullanıcı adı ve şifreyle yerel kayıt/giriş yapabilir veya misafir olarak oynayabilirsin.
- Her kullanıcı kendi istatistiklerini ve yarım kalan oyun kaydını (toplanan eşyalar, envanter, kapılar, şifre ipuçları) cihazda güvenle saklayıp kaldığı yerden devam edebilir.

---

## Teknoloji Altyapısı

- **Android Arayüz ve Mimari:** Kotlin, Jetpack Compose, Material 3, StateFlow / ViewModel, DataStore
- **3B Motor:** Three.js (gömülü çevrimdışı varlık sunumu, özel post-processing ve prosedürel dokular/ses sentezi)
- **Co-op Ağ:** WebRTC / PeerJS (eşler arası doğrudan bağlantı)
- **Otomatik Derleme:** GitHub Actions (`.github/workflows/build-apk.yml`)

---

## Gizlilik ve Güvenlik

- Uygulama içinde geliştiriciye ait hiçbir harici API anahtarı veya ücretli servis anahtarı yer almaz.
- Kullanıcı adı, şifre özeti ve kayıt verileri yalnızca cihaz içinde yerel olarak saklanır.
