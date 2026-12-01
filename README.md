# Frekans-0: Yankı

**Frekans-0: Yankı**, tamamen yerel **Kotlin + Jetpack Compose + özel OpenGL ES 3.0 motoru** ile sıfırdan geliştirilmiş, karanlık bir yeraltı karantina tesisinde geçen birinci şahıs 3B hayatta kalma-korku Android oyunudur. İstersen internetsiz tek başına hayatta kal, istersen aynı Wi-Fi/Hotspot üzerinden ya da internet aracılığıyla arkadaşlarınla gerçek zamanlı eşli (**Co-op**) ve uzamsal sesli sohbetli olarak istasyondan kaçmaya çalış.

> **Görevin:** 72 saat önce iletişimi kesilen yeraltı araştırma tesisinde **3 sigortayı** bulup Jeneratör Holü'ne tak, erişim kartlarıyla kilitli güvenlik kapılarını aç, **Ana Sunucu Terminali**ne güç ver, **4 basamaklı tahliye şifresini** çöz ve seni dinleyen varlıklara yakalanmadan **Tahliye Hangarı**ndan sağ çık.

---

## İndirme ve Kurulum (APK)

Bilgisayar veya ek araç gerekmeden doğrudan Android telefonuna kurmak için:

1. Sağdaki (veya üstteki) **[Releases](../../releases/latest)** sayfasına git.
2. **`Frekans0-Yanki.apk`** dosyasını indir.
3. İndirilen APK dosyasına dokunarak Android cihazına kur *(gerekirse ayarlar üzerinden "Bilinmeyen kaynaklara izin ver" seçeneğini onayla)*.
4. Alternatif olarak en son derlemeleri **Actions → Build Android APK → Artifacts** altından da indirebilirsin.

- **Minimum Sistem Gereksinimi:** Android 7.0 (API 24) ve üzeri, OpenGL ES 3.0 destekli cihaz.

---

## Oyun Modları ve Çok Oyunculu Mimari

### 1. Tek Oyunculu (Çevrimdışı Hikâye & Hayatta Kalma)
- İnternet bağlantısı olmadan tek başına istasyonun derinliklerine in.
- **Kayıt / Devam Etme (Checkpoint):** Oyun sırasında ilerlemeni kaydedebilir; topladığın eşyalar, taktığın sigortalar, açtığın kapılar ve şifre ipuçlarıyla kaldığın yerden devam edebilirsin.

### 2. 3D Asansör İstasyonu (DOORS Hub)
Birden fazla oyuncunun aynı 3B lobi alanında buluşup farklı kapasiteli asansörlere binebildiği etkileşimli merkez:
- **Asansör 1:** 2 Kişilik Hızlı Sefer
- **Asansör 2:** 4 Kişilik Standart Ekip
- **Asansör 3:** 8 Kişilik Taktik Ekip
- **Büyük Asansör:** 15 Kişilik Konvoy Seferi

### 3. Gerçek Zamanlı Co-op ve Uzamsal Yakınlık Sesli Sohbeti
- **İnternet Üzerinden (Online Co-op):** Oda eşleşmesi için Firebase Firestore sinyalleşmesi kullanılır; ardından cihazlar Google'ın ücretsiz **STUN sunucuları** (`stun.l.google.com:19302`) üzerinden **UDP Hole Punching** ile doğrudan telefondan telefona P2P tünel kurar.
- **Yerel Ağ (Wi-Fi / Hotspot) Co-op:** İnternet olmadan aynı ağda **UDP yayın keşfi** (port `47701`) ve güvenilir TCP paketleriyle **Hızlı Eşleşme**, **4 Haneli Oda Kur** ve **Odaya Katıl** modları çalışır.
- **Canlı Senkronizasyon:** Açılan kapılar, kullanılan anahtar kartları, sigorta yerleştirmeleri, işaret fişekleri, şok etkileri, karakter animasyonları ve yaratık konumları oyuncular arasında senkronize edilir.
- **16 kHz Uzamsal Yakınlık Sesli Sohbeti:** Takım arkadaşlarının sesi istasyon içindeki uzaklıklarına ve yönlerine göre gerçek zamanlı değişir; ancak yüksek sesle konuşmak yakındaki yaratıkları da üzerine çekebilir.

---

## İstasyondaki Tehditler (4 Ana Yaratık)

Her yaratık özel kabartmalı (**normal-mapped**) ve yontulmuş 3B modelle, özgün hareket/ses yapay zekâsıyla istasyonda devriye gezer:

| Varlık | Tür / Özellik | Hayatta Kalma İpucu |
| :--- | :--- | :--- |
| **Yankı-01** | Ses Taklitçisi Ana Avcı | Oyuncu seslerini ve telsiz çağrılarını taklit ederek tuzak kurar. Yakalandığında **kurtulma mücadelesi** tetiklenebilir. |
| **Gölge-04** | Kör Çığlıkçı | Tamamen kördür ancak ayak seslerini, koşmayı ve mikrofon gürültüsünü çok uzaktan duyar. Yakınındayken **eğil**, sus veya dolaba saklan. |
| **Sürüngen-07** | Hızlı Koridor Avcısı | Koridorlarda hızla avlanır. Yüksek ışıklı **İşaret Fişeği** atıldığında panikleyip geri püskürtülür. |
| **Nöbetçi-09** | Ağır Zırhlı Muhafız | Zırhlı gövdesiyle açık kapıları itip geçebilir. **Yüksek Voltaj Şok Cihazı (Taser)** ile geçici olarak felç edilebilir. |

---

## Hayatta Kalan Müttefik NPC'ler ve Yoldaş Sistemi

İstasyonun farklı noktalarında hayatta kalmayı başarmış 4 müttefikle konuşabilir, onlardan ekipman/ipucu alabilir ve sırtını korumaları için **yoldaş olarak yanına katabilirsin**:

- **Dr. Selin Kaya *(Baş Virolog)*:** Karantina durumu hakkında kritik bilgi ve tıbbi destek sağlar; **Biyo-İşaret Tabancası** ile yaratıkları geri püskürtür.
- **Teknisyen Kerem *(Sistem Mühendisi)*:** Yaralı hâline rağmen **İşaret Fişeği Tabancası** ile koruma sağlar; sana işaret fişeği ve yedek pil verir.
- **Şef Murat Demir *(Güvenlik Komutanı)*:** Tıbbi Laboratuvar tarafında **Taktik Karabina** ve şok mermileriyle yol açar; şok bataryası ve acil ilaç çantası sağlar.
- **Zeynep Arslan *(Veri Analisti)*:** Kurtardığı şifre bloğunu paylaşır ve **EMP Bozucu** ile yaratıkların sinir ağını kesintiye uğratır.

> Müttefiklerin cephane/şarj süreleri dolduğunda veya kaçış kritik hâle geldiğinde seni kurtarmak için **kendini feda etme sinematikleri** devreye girebilir.

---

## Tesis Haritası, Ekipmanlar ve Oynanış Mekanikleri

### İstasyon Bölgeleri
- **Ana Karantina Holü** *(Başlangıç Güvenli Alanı & Komuta Masası)*
- **Karantina Koğuşu** *(Seviye-1 Mavi Erişim Kartı bölgesi)*
- **Morg (-04°C)** *(Seviye-1 kilitli bölge & Seviye-2 Kırmızı Kart)*
- **Merkez Koridor** & **Tıbbi Laboratuvar**
- **Sunucu Salonu** *(Ana Sunucu Terminali)*
- **Jeneratör Türbin Holü** *(Seviye-2 kilitli bölge & 3 Sigorta Panosu)*
- **Güney Tahliye Koridoru** & **Tahliye Hangarı** *(4 haneli şifre terminali ve dev hava kilidi kapısı)*

### Envanter (`ÇANTA`), Nesneler ve Gizlilik
- **El Feneri & UV Fener Modülü:** Pil tüketimini yönet; UV modunu açarak duvarlardaki gizli fosforlu yazıları ve şifre/kart ipuçlarını ortaya çıkar.
- **Ekipmanlar:** Yedek Pil, Acil İlaç Çantası, Sakinleştirici Hap *(akıl sağlığını toparlar)*, İşaret Fişeği, Yüksek Voltaj Şok Cihazı *(Taser)*.
- **Metal Dolaplar:** Devriye atan yaratıklardan saklanmak için dolapların içine girip nefesini tut.
- **Kara Kutu Kayıtları & Tehdit Dosyası:** İstasyondaki 4 Kara Kutu ses kaydını topla, Çanta içinden istediğin zaman tekrar dinle ve canlı istasyon haritası üzerinden kendi konumunu, kapıları ve sigorta noktalarını takip et.
- **Zemin Akustiği & Akıl Sağlığı:** Beton, metal ızgara, hastane fayansı ve su birikintileri üzerinde yürümek farklı adım sesleri ve yankılar çıkarır; yüksek gerilim ve karanlık akıl sağlığını (**Sanity**) düşürür.

---

## Saçmalık Modu (Opsiyonel Kaos Modu)

Ayarlar menüsünden açılabilen **Saçmalık Modu**, ciddi korku atmosferini tamamen kaotik ve komik bir eğlence moduna dönüştürür:
- **11 Özel Kaos Karakteri:** *Dev Sinek*, *Öcü*, *Kongre Başkanı*, *Tung Tung Sahur*, *Lirili Larili*, *Horor Böceği*, *Doktor*, *Diva*, *Lülülü*, *SCP-096 (Utangaç Adam)* ve *SCP-001 (Kapı Bekçisi)*.
- **Etkileşimli Kaos Nesneleri:**
  - **Kongre Kürsüsü:** Oylama başlatarak yakındaki yaratıkları dondurur.
  - **Kalemlik:** Çantadan fırlatılarak yaratıkları sersemleten özel mühimmat.
  - **LGS Matematik Kitabı:** Yeni nesil soru çözerek can/akıl sağlığı ödülü ve fırlatmalık kitap kazandıran mini deneme sistemi.

---

## 3D Grafik Motoru, Ses Sistemi ve Cihaz Uyumu

### Özel OpenGL ES 3.0 Render Motoru
- **Kabartmalı (Normal-Mapped) Modeller:** Tüm ana yaratıklar, müttefik NPC'ler, co-op takım arkadaşları, birinci şahıs el/fener modeli ve Saçmalık Modu karakterleri yontulmuş 3D geometri ve prosedürel normal haritalarla çizilir.
- **Işık ve Post-Processing:** Konik el feneri, düşük pilde ışık titremesi, dinamik gölge haritaları, su birikintisi yüzey yansımaları, hacimsel ışık huzmesi (volumetric beam), HDR Bloom, kromatik sapma ve film greni.
- **7 Grafik Profili:** `PERFORMANS` (0.55x ölçek / 30 FPS çökme önleyici), `DÜŞÜK`, `ORTA`, `YÜKSEK`, `ULTRA`, `4K SİNEMATİK` (2.5x süper örnekleme, 4096px gölge, 16x anizotropik filtreleme, 120 FPS desteği) ve `ÖZEL`.

### Prosedürel Gerçek Zamanlı Ses Motoru (`NativeAudioEngine`)
- Harici ses dosyası bağımlılığı olmadan **24 kHz stereo PCM** akışı üzerinde gerçek zamanlı sentezlenmiş ses efektleri, 40 eşzamanlı 3D konumsal ses kanalı, sığınak yankısı (reverb) ve gerilime göre değişen adaptif korku müziği.
- Ayarlanabilir ses profilleri (`TAM`, `HAFİF`, `SESSİZ`), ana ses seviyesi ve titreşim (**Haptic**) yoğunluğu.

### Akıllı Sanal Yatay Mod (Sensör Koruması)
- Ekran döndürme/jiroskop sensörü arızalı veya dikey kilitli kalan telefonlarda oyun bunu otomatik algılar ve tüm arayüz ile 3D kamerayı **90° sanal yatay** olarak oynanabilir hâle getirir.
- Ayarlardan **Akıllı Otomatik**, **Sistem Yatayı** veya **Zorunlu Sanal Yatay (90°)** seçilebilir.

---

## Zorluk Seviyeleri, Başarımlar ve Hesaplar

- **4 Zorluk Seviyesi:** `KOLAY`, `NORMAL`, `ZOR` ve tek yakalanışta infaz içeren acımasız `KÂBUS` modu.
- **Kapsamlı Başarım Kataloğu:** Hızlı tahliye rekorları, gizlilik, fener/şok/fişek kullanımı ve ustalık basamaklarını kapsayan, *Sıradan*dan *Efsanevi* ve *Gizli* nadirliklere uzanan çok seviyeli başarım sistemi.
- **Hesap Seçenekleri:**
  - **Google ile Giriş** *(Jetpack Credential Manager + Firebase Auth)* — internet üzerinden çevrimiçi co-op odaları için.
  - **Yerel Hesap (Kullanıcı Adı & Şifre)** veya **Misafir Modu** — çevrimdışı ve yerel ağ modları için cihaza özel izole kayıt ve istatistik saklama.

---

## Teknoloji Altyapısı

- **Dil & Arayüz:** Kotlin, Jetpack Compose, Material 3, StateFlow / ViewModel, DataStore Preferences
- **3D Grafik Motoru:** Yerel OpenGL ES 3.0 (`GLSurfaceView`, özel GLSL shader'lar, prosedürel PBR/normal-map dokular ve yontulmuş 3D ağlar)
- **Ses & Haptic:** Android `AudioTrack` / `AudioRecord` (24 kHz prosedürel PCM mikseri + 16 kHz sesli sohbet), `Vibrator`
- **Çok Oyunculu Ağ:**
  - İnternet Co-op: Firebase Firestore sinyalleşmesi + RFC 5389 STUN + UDP Hole Punching P2P
  - Yerel Co-op: UDP Broadcast keşfi (port `47701`) + TCP senkronizasyonu
- **Kimlik Doğrulama:** Jetpack Credential Manager + Firebase Authentication + yerel SHA-256 hashli DataStore hesapları
- **Otomatik Derleme (CI/CD):** GitHub Actions (`.github/workflows/build-apk.yml`) ile her push işleminde otomatik APK derleme ve Release yayını

---

## Gizlilik ve Güvenlik

- Uygulama kaynak kodunda geliştiriciye ait hiçbir gömülü özel API anahtarı veya ücretli üçüncü parti gizli anahtarı yer almaz.
- Yerel hesap bilgileri ve tek oyunculu kayıt verileri yalnızca cihaz içinde saklanır; mikrofon yalnızca oyun içi ses algılama ve aktif co-op yakınlık sohbeti için kullanılır.
