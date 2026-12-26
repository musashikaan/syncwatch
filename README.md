# SyncWatch

Watch Netflix, YouTube and more in sync with friends. · Netflix, YouTube ve daha fazlasını arkadaşlarınla senkron izle.

Site: https://musashikaan.github.io/syncwatch/

## Türkçe

Herkes videoyu **kendi hesabı ve interneti** ile izler; SyncWatch sadece oynat / durdur / sar /
takılma bilgisini odadakilere iletir. Video hiçbir yere aktarılmaz.

- Odada en fazla 8 kişi (sunucuda `MAX_PEOPLE` ile değişir).
- Biri durdurunca, oynatınca ya da sarınca herkeste aynısı olur.
- Birinin interneti takılırsa diğerleri bekler, hepsi hazır olunca birlikte devam eder.
- Geride kalan otomatik öne alınır; sonradan katılan, odanın olduğu saniyeye atlar.
- Tepkiler, çıkartmalar, altyazı gibi mesajlar ve "3-2-1" geri sayımı.
- Arayüz cihaz/tarayıcı diline göre Türkçe ya da İngilizce.

## Desteklenen platformlar

- **Eklenti, otomatik açılır:** Netflix, YouTube (tam destek: YouTube reklamında diğerleri bekler),
  Prime Video, Disney+, HBO Max, Apple TV+, Twitch, Vimeo, Dailymotion, MUBI, Exxen, Gain, tabii, puhutv.
- **Başka bir site:** araç çubuğundaki SyncWatch butonuna bas, panel o sayfaya eklenir
  (`<video>` kullanan hemen her sitede çalışır; bazı oynatıcılar sarmaya izin vermeyebilir).
- **iPhone / iPad (deneme):** uygulamanın kendi içindeki tarayıcıda çalışır, başka uygulamaları kontrol edemez. Kurulum: [ios-app/KURULUM-iPhone.md](ios-app/KURULUM-iPhone.md)
- **Android:** o an video oynatan uygulamayı (Netflix, YouTube, Prime Video, Disney+…) kendisi bulur;
  müzik uygulamalarını yok sayar.
- Herkes farklı video açmışsa kimse sarılmaz, SyncWatch sadece uyarır.
- Liste `extension/manifest.json` → `content_scripts[1].matches` içinde; site eklemek için oraya ekle.
  Netflix dışında site eklemek, eklentinin genel çalışma şeklini değiştirmez.

Klasörler: `app/` (Android uygulaması), `extension/` (Chrome / Edge / Firefox eklentisi),
`server/` (oda sunucusu), `docs/` (tanıtım sitesi, GitHub Pages).

## 1) Sunucuyu yayına al

1. `server` klasörünü GitHub'a yükle, render.com → **New → Web Service** → repoyu seç.
2. Build `npm install`, Start `npm start`. Adres: `wss://ADIN.onrender.com`.
3. Herkese açık kullanım için ücretsiz plan yetmeyebilir (15 dk boşta kalınca uyur, ilk bağlanış ~1 dk).
   Kullanıcı artınca ücretli plana ya da Fly.io / Railway gibi bir yere geç.
4. **Yayından önce** bu adresi `extension/content.js` ve
   `app/.../MainActivity.kt` içindeki `DEFAULT_SERVER` sabitine yaz. Böylece kullanıcılar
   sunucu adresiyle uğraşmaz, sadece oda kodu girer.

## 2) Kullanım

1. Biri 🎲 ile oda kodu üretir (otomatik kopyalanır) ve diğerlerine gönderir.
2. Herkes aynı bölümü açar, aynı oda kodu ve kendi adıyla **Bağlan**'a basar.
3. Sorun olursa sayfayı yenile (F5); tarayıcı konsolunda `[SyncWatch]` yazan hatalara bak.

## 3) Mağazalarda yayınlama

**Chrome Web Store** (tek seferlik 5 $ geliştirici ücreti)
1. `extension` klasörünün **içindekileri** zip'le (manifest.json zip'in kökünde olmalı).
2. chrome.google.com/webstore/devconsole → **New item** → zip'i yükle.
3. Gerekenler: `store-icon-512.png`'den 128 px ikon (zaten `extension/icons` içinde), en az 1 ekran
   görüntüsü (1280×800), kısa açıklama, gizlilik politikası linki: https://musashikaan.github.io/syncwatch/privacy.html.
4. "Single purpose": *Video oynatmasını odadaki kişilerle senkronlamak.* Uzaktan kod kullanılmıyor.
   İzin gerekçeleri: `activeTab` + `scripting` (sadece kullanıcı butona basınca o sekmeye panel eklemek), `storage` (ayarlar ve çıkartmalar).
5. Microsoft Edge Add-ons'a aynı zip ücretsiz yüklenebilir.

**Firefox (AMO)** – ücretsiz
1. addons.mozilla.org/developers → **Submit a New Add-on** → bu sefer **"On this site"** (listelensin).
2. Aynı zip. Manifestte veri toplama alanı `personalCommunications` olarak işaretli (sohbet mesajları
   sunucudan geçtiği için); formda da aynısını seç.
3. Firefox kimliği `syncwatch@musashikaan.github.io` — ilk yüklemeden sonra değiştirilemez, istersen şimdi değiştir.

**Google Play** (tek seferlik 25 $) – `KURULUM.md`'ye bak.

## Güncellemeler

- **Eklenti:** Chrome Web Store, Edge ve Firefox mağazaları kullanıcılara yeni sürümü kendileri otomatik
  kurar. Yeni sürüm için `manifest.json`'daki `version`'ı artırıp zip'i mağazaya tekrar yükle.
- **Android (GitHub'dan kurulan):** uygulama açılınca yeni Release'i kendisi indirir, "Kur" der.
  Sürüm yayınlama adımları `KURULUM.md`'de.
- **Android (Play Store):** güncellemeyi Play otomatik yapar.

## Dikkat

- Mağaza adında ve ikonda **Netflix / YouTube** adı ya da logosu kullanma; açıklamada "Netflix ve YouTube ile çalışır" demek serbest.
- Netflix oynatıcısını değiştirirse `extension/page.js`, YouTube reklam algılamasını değiştirirse `content.js`'teki `isAd()` güncellenmeli.
