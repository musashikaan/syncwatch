# SyncWatch – Android uygulaması

Telefonda/tablette normal **Netflix, YouTube, Prime Video, Disney+…** uygulamalarıyla izlenir. SyncWatch arka
planda sunucuya bağlanır ve o an oynayan video uygulamasını medya kontrolüyle (kulaklık tuşlarının
kullandığı yol) durdurur/oynatır.

## 1) GitHub reposu ve imza anahtarı (bir kere)

1. GitHub'da **herkese açık (public)** bir repo aç: adı **`syncwatch`** olsun
   (uygulama güncellemeleri `musashikaan/syncwatch` reposundan arar; başka ad verirsen
   `app/src/github/.../Updater.kt` içindeki `REPO`'yu değiştir).
2. `android` klasörünün **içindekileri** (`.github` ve `.gitignore` dahil) yükle.
3. İmza anahtarı hazır: `jojo-sync/GIZLI-imza-anahtari` klasöründe. Oradaki `OKU-BENI.txt`'deki
   4 değeri repoda **Settings → Secrets and variables → Actions → New repository secret** ile ekle.
   Bu klasörü **asla** repoya yükleme ve bir yere yedekle: kaybedersen uygulama bir daha güncellenemez.

### Site (GitHub Pages)
Site `docs/` klasöründe, aynı repoyla birlikte yüklenir. Repoda **Settings → Pages → Source: Deploy from
a branch → Branch: main, klasör: /docs → Save**. Birkaç dakika sonra site
**https://musashikaan.github.io/syncwatch/** adresinde açılır; gizlilik sayfası `.../syncwatch/privacy.html`.
Mağazalarda yayınlanınca linkleri `docs/index.html`'in sonundaki `LINKS` kısmına yapıştır
(boş olanlar sitede "Yakında" görünür). Android APK butonu en son Release'e otomatik bağlı.

## 2) Yeni sürüm yayınlama (her güncellemede)

1. Kodu değiştirip repoya yükle (commit). Her push'ta **Actions → SyncWatch-test-apk** ile test APK'sı da çıkar.
2. Repoda **Releases → Draft a new release → Choose a tag** → yeni bir etiket yaz, örn. `v1.0.1`
   (her seferinde öncekinden büyük olmalı) → **Publish release**.
3. Actions ~10 dk içinde imzalı APK'yı bu Release'e ekler, Play için AAB'yi de Artifacts'a koyar.
   APK Release'te görünmüyorsa Actions'taki kırmızı adımı aç, hatanın ekran görüntüsünü bana at.
4. Uygulamayı kullanan herkes uygulamayı açtığında (en fazla 6 saatte bir kontrol) yeni APK
   **kendiliğinden indirilir** ve "Güncelleme hazır → Kur" çıkar. Android güvenlik gereği kurulum için
   tek dokunuş onayı şart; ilk seferde "bu kaynaktan yüklemeye izin ver" ayarı açılır.

**Önemli:** Otomatik güncelleme sadece Release'ten indirilen (imzalı) APK'da çalışır. Test APK'ları
farklı anahtarla imzalı; test APK'sı kuruluysa önce onu kaldırıp Release APK'sını kur.

## 3) Uygulamayı ayarla

1. **Android 13+:** dosyadan kurulan uygulamalarda bildirim erişimi kilitli gelir.
   **İzni ver** → SyncWatch'a dokun → *Ayarlar → Uygulamalar → SyncWatch → ⋮ → "Kısıtlanmış
   ayarlara izin ver"* → tekrar **İzni ver** → SyncWatch'ı aç. (Play Store'dan kurulunca bu adım gerekmez.)
2. Oda kodu (🎲 ile üretebilirsin), ad → **Bağlan**.
3. Pil tasarrufu bağlantıyı kesiyorsa: *Ayarlar → Uygulamalar → SyncWatch → Pil → Kısıtlanmamış*.

## 4) Google Play'de yayınlama

1. play.google.com/console → geliştirici hesabı (25 $, kimlik doğrulama). **Yeni kişisel
   hesaplarda yayından önce 12 test kullanıcısıyla 14 gün kapalı test zorunlu.**
2. Play'e her Release'te Actions'ın ürettiği **SyncWatch-x-play.aab** dosyası yüklenir
   (Actions → ilgili çalışma → Artifacts → SyncWatch-play-aab). Play sürümünde kendi kendini
   güncelleme kapalıdır (Play kuralı); kullanıcılara güncellemeyi Play otomatik kurar.
3. Uygulama kimliği: `com.musashikaan.syncwatch` (yüklendikten sonra değişmez).
4. Formlarda dikkat edilecekler:
   - **Veri güvenliği:** ad, oda kodu ve mesajlar iletiliyor ama saklanmıyor; şifreli (wss) aktarım.
   - **Ön plan hizmeti (specialUse):** "Kullanıcı başlattığı ortak izleme oturumunu, video uygulaması
     açıkken diğer cihazlarla senkron tutar." Kısa bir tanıtım videosu isteyebilirler.
   - **Bildirim erişimi** ve **diğer uygulamaların üstünde gösterme** izinleri inceleme konusu olabilir;
     açıklamada sadece medya kontrolü ve tepki gösterimi için kullanıldığını yaz.
   - Gizlilik politikası linki: https://musashikaan.github.io/syncwatch/privacy.html

## Bilinen sınırlar

- Sarma ve kayma düzeltme, video uygulamasının medya oturumunda konum bildirmesine bağlı (büyük uygulamaların çoğu bildiriyor). Bildirmiyorsa
  oynat/durdur ve takılınca bekleme yine çalışır.
