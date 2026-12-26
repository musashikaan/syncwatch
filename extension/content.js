// SyncWatch - arayuz, sunucu baglantisi, video olaylari
// Netflix, YouTube ve <video> kullanan diger sitelerde calisir.
(async () => {
  // Arac cubugu butonuyla ikinci kez eklenirse sadece paneli goster
  if (window.__syncwatch) { window.__syncwatch.show(); return; }
  window.__syncwatch = { show: () => {} };

  // ---------- Site ----------
  const HOST = location.hostname;
  const IS_NETFLIX = /(^|\.)netflix\.com$/.test(HOST);
  const IS_YT = /(^|\.)youtube\.com$/.test(HOST);
  // Dokunmatik cihaz / telefon boyu ekran (iPhone, Android). iPad masaustu duzenini kullanir.
  const TOUCH = matchMedia('(pointer:coarse)').matches;
  const PHONE = TOUCH && Math.min(screen.width, screen.height) < 600;

  // ---------- Dil (TR / EN) ----------
  const TR = (navigator.language || '').toLowerCase().startsWith('tr');
  const T = TR ? {
    minimize: 'Küçült', expand: 'Genişlet', server: 'Sunucu adresi (wss://...)', room: 'Oda kodu (herkes aynı)', name: 'Adın',
    newRoom: 'Yeni oda kodu üret', connect: 'Bağlan', disconnect: 'Ayrıl', notConnected: 'Bağlı değil',
    countdown: 'Hazır mısınız? 3 · 2 · 1 geri sayım', chat: 'Sohbet', openChat: 'Sohbeti aç', closeChat: 'Sohbeti kapat',
    emojis: 'Tüm emojiler', stickers: 'Çıkartmalar', recent: 'Son kullanılanlar', all: 'Tümü',
    stickerHint: TOUCH ? 'Gönder: dokun · Sil: basılı tut' : 'Gönder: tıkla · Sil: Shift+tıkla', noStickers: '+ ile cihazından resim ekle',
    tapPlay: 'Devam etmek için dokun',
    addSticker: 'Çıkartma ekle', msg: 'Mesaj yaz...', send: 'Gönder', you: 'Sen', last: 'En son', full: 'Çıkartma alanı doldu, birkaçını sil',
    needBoth: 'Sunucu ve oda kodu gerekli', connecting: 'Bağlanıyor... (ilk seferde 1 dk sürebilir)', connected: 'Bağlı ✓',
    lost: 'Bağlantı koptu, tekrar deneniyor...', waiting: 'Diğerleri bekleniyor...', online: 'çevrimiçi', people: 'kişi',
    joined: 'katıldı', here: 'burada', left: 'ayrıldı', played: 'oynattı', paused: 'durdurdu', seeked: 'sardı',
    buffering: 'yükleniyor, bekleniyor...', roomFull: 'Oda dolu (en fazla {n} kişi)', serverFull: 'Sunucu dolu, sonra tekrar dene',
    someone: 'Biri', guest: 'Misafir', copied: 'Oda kodu kopyalandı', sticker: 'çıkartma gönderdi',
    ad: 'reklam izliyor, bekleniyor...', myAd: 'Reklam bitince devam edilecek', other: 'başka bölümde',
    epMoved: 'başka bölüme geçti', epBehind: 'henüz bu bölüme geçmedi, onu bekle', epOther: 'başka bir bölümde',
    epGo: 'Onun bölümüne geç', epNext: 'Sonraki bölüme geç', epNoNext: 'Sonraki bölüm butonu bulunamadı, elle geç',
  } : {
    minimize: 'Minimize', expand: 'Expand', server: 'Server address (wss://...)', room: 'Room code (same for everyone)', name: 'Your name',
    newRoom: 'Generate a new room code', connect: 'Connect', disconnect: 'Leave', notConnected: 'Not connected',
    countdown: 'Ready? 3 · 2 · 1 countdown', chat: 'Chat', openChat: 'Open chat', closeChat: 'Close chat',
    emojis: 'All emojis', stickers: 'Stickers', recent: 'Recently used', all: 'All',
    stickerHint: TOUCH ? 'Send: tap · Delete: long press' : 'Send: click · Delete: Shift+click', noStickers: 'Add images from your device with +',
    tapPlay: 'Tap to continue',
    addSticker: 'Add sticker', msg: 'Type a message...', send: 'Send', you: 'You', last: 'Last watched', full: 'Sticker storage is full, delete a few',
    needBoth: 'Server and room code are required', connecting: 'Connecting... (first time may take ~1 min)', connected: 'Connected ✓',
    lost: 'Connection lost, retrying...', waiting: 'Waiting for others...', online: 'online', people: 'people',
    joined: 'joined', here: 'is here', left: 'left', played: 'pressed play', paused: 'paused', seeked: 'skipped',
    buffering: 'is loading, waiting...', roomFull: 'Room is full (max {n} people)', serverFull: 'Server is full, try again later',
    someone: 'Someone', guest: 'Guest', copied: 'Room code copied', sticker: 'sent a sticker',
    ad: 'is watching an ad, waiting...', myAd: "Will continue after the ad", other: 'is on another episode',
    epMoved: 'moved to another episode', epBehind: "hasn't reached this episode yet, wait for them", epOther: 'is on another episode',
    epGo: 'Go to their episode', epNext: 'Go to next episode', epNoNext: "Couldn't find the next-episode button, switch manually",
  };

  // Yayindan once kendi sunucu adresini buraya yazarsan kullanicilar bu alani doldurmak zorunda kalmaz
  const DEFAULT_SERVER = '';

  // Ayarlar eklentinin kendi deposunda: Netflix'te girilen oda/ad YouTube'da da hazir olur
  const api = globalThis.browser || globalThis.chrome;
  let C = {};
  try { C = (await api.storage.local.get(null)) || {}; } catch (e) { console.warn('[SyncWatch]', e); }
  const get = (k, d) => (C['sw_' + k] != null && C['sw_' + k] !== '' ? String(C['sw_' + k]) : d);
  const set = (k, v) => {
    C['sw_' + k] = v;
    try {
      const r = api.storage.local.set({ ['sw_' + k]: v });
      if (r && r.catch) r.catch(() => { if (k === 'stickers') toast(T.full); });
    } catch (e) {}
  };
  const getJSON = (k, d) => { try { const v = JSON.parse(get(k, 'null')); return v == null ? d : v; } catch { return d; } };
  const setJSON = (k, v) => set(k, JSON.stringify(v));

  let ws = null;
  let video = null;
  let suppressUntil = 0;
  let iAmBuffering = false;
  const buffering = new Set();     // su an yuklenen kisiler
  let resumeAfterOthers = false;
  let reconnectTimer = null;
  let wantConnected = false;
  let myName = '';
  let people = [];                 // odadaki herkes (ben dahil)
  let adActive = false;            // YouTube reklami oynuyor mu
  const theirEp = new Map();       // farkli bolumdeki kisiler -> { vid, dur, title, changedAt }
  let lastEpKey = '', myEpChangedAt = 0;
  const titleByVid = {};

  // ---------- Arayuz ----------
  // Iki ayri pencere: baglanti paneli (sol ust, kuculur) ve sohbet kutusu (tasinir, boyutlanir, kapanir)
  const box = document.createElement('div');
  box.id = 'sw-box';
  box.innerHTML = `
    <style>
      #sw-box{position:fixed;top:0;left:0;z-index:2147483647;font:14px/1.4 system-ui,-apple-system,"Segoe UI",sans-serif;color:#fff;text-align:left}
      #sw-box *{box-sizing:border-box}
      #sw-recent{display:flex;gap:2px}
      #sw-file{display:none}
      #sw-box .sw-win{position:fixed;background:rgba(16,16,24,.93);backdrop-filter:blur(10px);border:1px solid rgba(255,255,255,.14);border-radius:14px;box-shadow:0 12px 40px rgba(0,0,0,.5)}
      #sw-box .sw-head{display:flex;align-items:center;gap:8px;padding:7px 8px 7px 12px;cursor:move;user-select:none;touch-action:none}
      #sw-box .sw-head b{font-size:14px}
      #sw-box .sw-sum{flex:1;font-size:12px;color:#a9a9bd;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}
      #sw-box .sw-ib{flex:none;background:transparent;border:0;color:#fff;min-width:30px;height:30px;padding:0 6px;border-radius:8px;cursor:pointer;font:inherit;font-size:15px;line-height:30px;margin:0}
      #sw-box .sw-ib:hover{background:rgba(255,255,255,.1)}
      #sw-box input{width:100%;margin:3px 0;padding:8px 10px;border-radius:9px;border:1px solid #3a3a48;background:#0d0d14;color:#fff;font:inherit;font-size:14px;outline:none}
      #sw-box input:focus{border-color:#6e5cff}
      #sw-box .sw-btn{width:100%;margin-top:6px;padding:9px 10px;border:0;border-radius:9px;background:#5b5bf0;color:#fff;font:inherit;font-weight:600;cursor:pointer}
      #sw-box .sw-dot{display:inline-block;flex:none;width:9px;height:9px;border-radius:50%;background:#777}
      #sw-box .sw-small{margin-top:7px;font-size:12px;color:#b9b9cc;display:flex;align-items:center;gap:7px}

      #sw-conn{width:310px}
      #sw-conn .sw-body{padding:2px 12px 12px;border-top:1px solid rgba(255,255,255,.08)}
      #sw-conn.min .sw-body{display:none}
      #sw-box .sw-roomrow{display:flex;gap:6px;align-items:center}
      #sw-box .sw-roomrow button{flex:none;width:38px;height:36px;border:0;border-radius:9px;background:#2a2a36;color:#fff;cursor:pointer;font-size:16px;margin:0}

      #sw-chat{display:flex;flex-direction:column;resize:both;overflow:hidden;min-width:250px;min-height:240px;max-width:90vw;max-height:85vh}
      #sw-chat .sw-head{border-bottom:1px solid rgba(255,255,255,.08)}
      #sw-log{flex:1;overflow-y:auto;padding:10px;display:flex;flex-direction:column;gap:6px;scrollbar-width:thin}
      #sw-box .sw-m{max-width:85%;padding:6px 10px;border-radius:12px 12px 12px 4px;background:rgba(255,255,255,.09);overflow-wrap:anywhere;align-self:flex-start}
      #sw-box .sw-m.me{align-self:flex-end;background:#5b5bf0;border-radius:12px 12px 4px 12px}
      #sw-box .sw-m .n{display:block;font-size:11px;font-weight:700;margin-bottom:1px}
      #sw-box .sw-m img{display:block;max-width:130px;max-height:130px;border-radius:8px}
      #sw-box .sw-m.pic{background:transparent;padding:0}
      #sw-box .sw-sys{align-self:center;font-size:11.5px;color:#9a9aaf;text-align:center}
      #sw-box .sw-tools{display:flex;gap:2px;align-items:center;padding:5px 6px 0;border-top:1px solid rgba(255,255,255,.08)}
      #sw-box .sw-tools .sw-ib{font-size:19px}
      #sw-box .sw-sep{width:1px;height:20px;background:rgba(255,255,255,.14);margin:0 4px}
      #sw-box .sw-inrow{display:flex;gap:6px;padding:5px 8px 9px}
      #sw-box .sw-inrow input{margin:0}
      #sw-box .sw-inrow button{flex:none;width:40px;border:0;border-radius:9px;background:#5b5bf0;color:#fff;font-size:16px;cursor:pointer;margin:0}
      #sw-box .sw-pop{position:absolute;left:8px;right:8px;bottom:94px;max-height:calc(100% - 140px);overflow-y:auto;background:#1a1a25;border:1px solid rgba(255,255,255,.14);border-radius:12px;padding:8px 8px 10px;display:none;box-shadow:0 8px 30px rgba(0,0,0,.5)}
      #sw-box .sw-pop.on{display:block}
      #sw-box .sw-sec{font-size:11.5px;color:#a9a9bd;margin:4px 2px 6px}
      #sw-box .sw-grid{display:grid;grid-template-columns:repeat(auto-fill,minmax(38px,1fr));gap:3px}
      #sw-box .sw-grid button{background:transparent;border:0;border-radius:8px;font-size:22px;height:38px;cursor:pointer;margin:0;padding:0}
      #sw-box .sw-grid button:hover{background:rgba(255,255,255,.1)}
      #sw-box .sw-sgrid{display:grid;grid-template-columns:repeat(auto-fill,minmax(64px,1fr));gap:6px;margin-bottom:8px}
      #sw-box .sw-sgrid img,#sw-box .sw-add{width:100%;aspect-ratio:1;object-fit:contain;border-radius:9px;background:rgba(255,255,255,.06);cursor:pointer}
      #sw-box .sw-sgrid img:hover{background:rgba(255,255,255,.14)}
      #sw-box .sw-add{display:flex;align-items:center;justify-content:center;font-size:28px;color:#c9c9d9}

      #sw-fab{position:fixed;width:50px;height:50px;border-radius:50%;background:#5b5bf0;display:none;align-items:center;justify-content:center;font-size:22px;cursor:pointer;box-shadow:0 8px 24px rgba(0,0,0,.45);user-select:none}
      #sw-fab .sw-badge{position:absolute;top:-4px;right:-4px;min-width:20px;height:20px;padding:0 6px;border-radius:10px;background:#e50914;font-size:11px;font-weight:700;line-height:20px;text-align:center;display:none}
      #sw-box .sw-peek{position:fixed;max-width:260px;background:rgba(0,0,0,.85);border-radius:12px;padding:7px 12px;font-size:14px;pointer-events:none;transition:opacity .4s;overflow-wrap:anywhere}

      #sw-ep{position:fixed;top:12px;left:50%;transform:translateX(-50%);display:none;align-items:center;gap:10px;max-width:92vw;background:rgba(20,20,28,.96);border:1px solid #f5a623;border-radius:12px;padding:7px 8px 7px 14px;font-size:14px;box-shadow:0 8px 30px rgba(0,0,0,.5)}
      #sw-ep #sw-eptext{overflow:hidden;text-overflow:ellipsis;white-space:nowrap}
      #sw-ep button{flex:none;border:0;border-radius:9px;padding:7px 12px;font:inherit;font-weight:600;cursor:pointer;margin:0;color:#fff;background:#f5a623}
      #sw-ep #sw-epx{background:transparent;padding:4px 8px;font-weight:400}
      #sw-toast{position:fixed;top:10%;left:50%;transform:translateX(-50%);background:rgba(0,0,0,.8);padding:8px 16px;border-radius:12px;font-size:15px;display:none;pointer-events:none;white-space:nowrap}
      #sw-box .sw-big{position:fixed;left:50%;top:50%;transform:translate(-50%,-50%) scale(.3);font-size:150px;font-weight:800;opacity:0;pointer-events:none;transition:transform .35s cubic-bezier(.2,1.6,.4,1),opacity .35s;text-shadow:0 4px 30px rgba(0,0,0,.6)}
      #sw-box .sw-big.on{transform:translate(-50%,-50%) scale(1);opacity:1}
      #sw-box .sw-emoji{position:fixed;bottom:12%;font-size:64px;pointer-events:none;text-align:center;animation:swFloat 2.2s ease-out forwards}
      #sw-box .sw-emoji small{display:block;font-size:12px;font-weight:600;background:rgba(0,0,0,.6);border-radius:8px;padding:1px 6px}
      #sw-box .sw-flypic{position:fixed;width:110px;height:110px;object-fit:contain;pointer-events:none;transform:scale(.3);opacity:0;transition:transform .4s cubic-bezier(.2,1.6,.4,1),opacity .4s}
      #sw-box .sw-flypic.on{transform:scale(1);opacity:1}
      #sw-tap{position:fixed;width:max-content;max-width:90vw;left:50%;top:50%;transform:translate(-50%,-50%);display:none;border:0;border-radius:16px;padding:16px 24px;background:#5b5bf0;color:#fff;font:inherit;font-size:18px;font-weight:700;box-shadow:0 12px 40px rgba(0,0,0,.6);cursor:pointer}
      /* Dokunmatik: 16px altindaki kutulara dokununca Safari sayfayi yakinlastiriyor */
      #sw-box.touch{-webkit-text-size-adjust:100%;touch-action:manipulation}
      #sw-box.touch input{font-size:16px}
      #sw-box.touch .sw-ib{min-width:40px;height:40px;line-height:40px}
      #sw-box.touch .sw-roomrow button,#sw-box.touch .sw-inrow button{width:44px;height:44px}
      #sw-box.touch .sw-btn{min-height:44px}
      #sw-box.touch .sw-head{-webkit-user-select:none}
      #sw-box.touch .sw-sgrid img{-webkit-touch-callout:none;-webkit-user-select:none;user-select:none}
      #sw-box.touch .sw-pop{bottom:112px;max-height:calc(100% - 165px)}
      /* Telefon: baglanti ustte serit, sohbet dikeyde alttan / yatayda sagdan panel */
      #sw-box.phone .sw-head{cursor:default}
      #sw-box.phone #sw-conn{left:calc(8px + env(safe-area-inset-left))!important;top:calc(8px + env(safe-area-inset-top))!important;width:min(340px,calc(100vw - 16px))}
      #sw-box.phone #sw-chat{resize:none;left:0!important;right:0;top:auto!important;bottom:var(--sw-kb,0px);width:100%!important;height:min(48vh,var(--sw-vh,48vh))!important;max-width:none;max-height:none;min-width:0;min-height:0;border-radius:16px 16px 0 0;padding-bottom:var(--sw-safe,env(safe-area-inset-bottom))}
      #sw-box.phone #sw-fab{left:auto!important;top:auto!important;right:calc(12px + env(safe-area-inset-right));bottom:calc(76px + env(safe-area-inset-bottom))}
      #sw-box.phone .sw-peek,#sw-box.phone .sw-flypic{left:auto!important;top:auto!important;right:calc(12px + env(safe-area-inset-right));bottom:calc(136px + env(safe-area-inset-bottom))}
      #sw-box.phone #sw-ep{top:calc(72px + env(safe-area-inset-top));width:max-content}
      #sw-box.phone #sw-toast{max-width:92vw;white-space:normal;text-align:center}
      @media (orientation:landscape){
        #sw-box.phone #sw-chat{left:auto!important;top:0!important;bottom:auto;width:min(42vw,340px)!important;height:var(--sw-full,100%)!important;border-radius:16px 0 0 16px;padding-right:env(safe-area-inset-right)}
      }
      @keyframes swFloat{0%{transform:translateY(60px) scale(.4);opacity:0}25%{transform:translateY(-30px) scale(1.15);opacity:1}100%{transform:translateY(-240px) scale(1);opacity:0}}
      @media (prefers-reduced-motion:reduce){#sw-box *{animation:none!important;transition:none!important}}
    </style>

    <div class="sw-win" id="sw-conn">
      <div class="sw-head" id="sw-connhead">
        <span class="sw-dot" id="sw-dot"></span><b>SyncWatch</b>
        <span class="sw-sum" id="sw-sum">${T.notConnected}</span>
        <button class="sw-ib" id="sw-cd" title="${T.countdown}">3·2·1</button>
        <button class="sw-ib" id="sw-chattoggle" title="${T.openChat}">💬</button>
        <button class="sw-ib" id="sw-min" title="${T.minimize}">–</button>
      </div>
      <div class="sw-body">
        <input id="sw-server" placeholder="${T.server}">
        <div class="sw-roomrow"><input id="sw-room" placeholder="${T.room}"><button id="sw-gen" title="${T.newRoom}">🎲</button></div>
        <input id="sw-name" placeholder="${T.name}">
        <button class="sw-btn" id="sw-connect">${T.connect}</button>
        <div class="sw-small"><span class="sw-dot" id="sw-dot2"></span><span id="sw-text">${T.notConnected}</span></div>
        <div class="sw-small"><span class="sw-dot" id="sw-pdot"></span><span id="sw-people">${T.notConnected}</span></div>
        <div class="sw-small" id="sw-last"></div>
      </div>
    </div>

    <div class="sw-win" id="sw-chat">
      <div class="sw-head" id="sw-chathead">
        <b>💬 ${T.chat}</b><span class="sw-sum"></span>
        <button class="sw-ib" id="sw-chatclose" title="${T.closeChat}">✕</button>
      </div>
      <div id="sw-log"></div>
      <div class="sw-pop" id="sw-emojipop"><div class="sw-grid" id="sw-emojigrid"></div></div>
      <div class="sw-pop" id="sw-stickerpop"></div>
      <div class="sw-tools">
        <span id="sw-recent"></span>
        <span class="sw-sep"></span>
        <button class="sw-ib" id="sw-emojibtn" title="${T.emojis}">😀</button>
        <button class="sw-ib" id="sw-stickerbtn" title="${T.stickers}">🖼️</button>
      </div>
      <div class="sw-inrow"><input id="sw-msg" placeholder="${T.msg}" maxlength="300"><button id="sw-send" title="${T.send}">➤</button></div>
      <input type="file" id="sw-file" accept="image/*" multiple>
    </div>

    <div id="sw-fab" title="${T.openChat}">💬<span class="sw-badge" id="sw-badge"></span></div>
    <div id="sw-toast"></div>
    <button id="sw-tap">▶ ${T.tapPlay}</button>
    <div id="sw-ep"><span id="sw-eptext"></span><button id="sw-epgo"></button><button id="sw-epx" title="✕">✕</button></div>
  `;
  box.classList.toggle('touch', TOUCH);
  box.classList.toggle('phone', PHONE);
  document.body.appendChild(box);
  // Bazi siteler sayfaya <style> eklenmesini yasaklar; o zaman ayni CSS'i yasagin kapsamadigi yoldan ver
  const css = box.querySelector('style');
  if (!css.sheet || !css.sheet.cssRules.length) {
    try {
      const sheet = new CSSStyleSheet();
      sheet.replaceSync(css.textContent);
      document.adoptedStyleSheets = [...document.adoptedStyleSheets, sheet];
    } catch {}
  }

  const $ = (id) => box.querySelector('#' + id);
  const conn = $('sw-conn');
  const chat = $('sw-chat');
  const fab = $('sw-fab');
  const log = $('sw-log');
  let peekEl = null, peekTimer;    // sohbet kapaliyken gosterilen tek onizleme
  $('sw-server').value = get('server', DEFAULT_SERVER);
  $('sw-room').value = get('room', '');
  $('sw-name').value = get('name', '');

  // ---------- Pencere konumu: tasima, ekrana sigdirma, hatirlama ----------
  function place(win, x, y) {
    if (PHONE) return;               // telefonda yerleri CSS belirler
    const w = Math.min(win.offsetWidth, innerWidth), h = win.offsetHeight;
    x = Math.max(0, Math.min(innerWidth - w, x));
    y = Math.max(0, Math.min(innerHeight - Math.min(h, 44), y));
    win.style.left = Math.round(x) + 'px';
    win.style.top = Math.round(y) + 'px';
  }
  function saveGeo(win, key) {
    if (PHONE) return;
    const r = win.getBoundingClientRect();
    const g = { x: r.left, y: r.top };
    if (win === chat) { g.w = win.offsetWidth; g.h = win.offsetHeight; }
    setJSON(key, g);
  }
  function draggable(win, handle, key) {
    handle.addEventListener('pointerdown', (e) => {
      if (PHONE || e.button !== 0 || e.target.closest('button,input')) return;
      e.preventDefault();
      const r = win.getBoundingClientRect();
      const dx = e.clientX - r.left, dy = e.clientY - r.top;
      try { handle.setPointerCapture(e.pointerId); } catch {}
      const move = (ev) => place(win, ev.clientX - dx, ev.clientY - dy);
      const up = () => {
        handle.removeEventListener('pointermove', move);
        handle.removeEventListener('pointerup', up);
        handle.removeEventListener('pointercancel', up);
        saveGeo(win, key);
      };
      handle.addEventListener('pointermove', move);
      handle.addEventListener('pointerup', up);
      handle.addEventListener('pointercancel', up);
    });
  }
  draggable(conn, $('sw-connhead'), 'connGeo');
  draggable(chat, $('sw-chathead'), 'chatGeo');

  const connGeo = getJSON('connGeo', null);
  place(conn, connGeo ? connGeo.x : 12, connGeo ? connGeo.y : 12);
  const chatGeo = getJSON('chatGeo', null);
  chat.style.width = (chatGeo && chatGeo.w ? chatGeo.w : 320) + 'px';
  chat.style.height = (chatGeo && chatGeo.h ? chatGeo.h : 400) + 'px';
  place(chat, chatGeo ? chatGeo.x : innerWidth - 340, chatGeo ? chatGeo.y : innerHeight - 490);

  // Boyut degisince kaydet (tarayicinin kendi sag-alt kose tutamaci)
  let geoTimer;
  new ResizeObserver(() => {
    if (chat.style.display === 'none') return;
    clearTimeout(geoTimer);
    geoTimer = setTimeout(() => saveGeo(chat, 'chatGeo'), 400);
  }).observe(chat);
  addEventListener('resize', () => {
    place(conn, conn.offsetLeft, conn.offsetTop);
    if (chat.style.display !== 'none') place(chat, chat.offsetLeft, chat.offsetTop);
    placeFab();
  });

  // Telefonda klavye acilinca sohbet klavyenin ustunde kalsin
  if (PHONE && window.visualViewport) {
    const vv = window.visualViewport;
    const fit = () => {
      const kb = Math.max(0, Math.round(innerHeight - vv.height - vv.offsetTop));
      const open = kb > 80;
      box.style.setProperty('--sw-kb', (open ? kb : 0) + 'px');
      box.style.setProperty('--sw-vh', Math.round(vv.height * (open ? 0.7 : 0.48)) + 'px');
      box.style.setProperty('--sw-full', Math.round(vv.height) + 'px');
      if (open) box.style.setProperty('--sw-safe', '0px'); else box.style.removeProperty('--sw-safe');
      scrollLog(true);
    };
    vv.addEventListener('resize', fit);
    vv.addEventListener('scroll', fit);
    fit();
  }

  // ---------- Baglanti paneli: kucult / genislet ----------
  function setConnMin(min) {
    conn.classList.toggle('min', min);
    $('sw-min').textContent = min ? '+' : '–';
    $('sw-min').title = min ? T.expand : T.minimize;
    set('connMin', min ? '1' : '0');
  }
  $('sw-min').onclick = () => setConnMin(!conn.classList.contains('min'));
  setConnMin(get('connMin', '0') === '1');

  // ---------- Sohbet kutusu: ac / kapat ----------
  let unread = 0;
  function placeFab() {
    const r = chat.getBoundingClientRect();
    const g = getJSON('chatGeo', null);
    const right = chat.style.display === 'none' && g ? g.x + (g.w || 320) : r.right;
    const bottom = chat.style.display === 'none' && g ? g.y + (g.h || 400) : r.bottom;
    fab.style.left = Math.max(4, Math.min(innerWidth - 54, right - 50)) + 'px';
    fab.style.top = Math.max(4, Math.min(innerHeight - 54, bottom - 50)) + 'px';
  }
  function setBadge() {
    $('sw-badge').textContent = unread > 9 ? '9+' : String(unread);
    $('sw-badge').style.display = unread ? 'block' : 'none';
  }
  function setChatOpen(open) {
    if (!open) placeFab();
    chat.style.display = open ? 'flex' : 'none';
    fab.style.display = open ? 'none' : 'flex';
    $('sw-chattoggle').style.opacity = open ? '1' : '.6';
    if (open) { unread = 0; setBadge(); scrollLog(true); if (peekEl) { peekEl.remove(); peekEl = null; } }
    closePops();
    set('chatOpen', open ? '1' : '0');
  }
  const chatOpen = () => chat.style.display !== 'none';
  $('sw-chatclose').onclick = () => setChatOpen(false);
  $('sw-chattoggle').onclick = () => setChatOpen(!chatOpen());
  fab.onclick = () => setChatOpen(true);
  setChatOpen(get('chatOpen', PHONE ? '0' : '1') === '1');

  // Arac cubugu butonuna tekrar basilinca: ikisini de ac
  window.__syncwatch.show = () => { setConnMin(false); setChatOpen(true); };

  // Tahmin edilmesi zor oda kodu: ornek "movie-7k3p9q"
  $('sw-gen').onclick = () => {
    const words = ['film', 'dizi', 'popcorn', 'cinema', 'sofa', 'movie', 'night', 'party'];
    const code = words[Math.floor(Math.random() * words.length)] + '-' +
      Array.from(crypto.getRandomValues(new Uint8Array(6)), (b) => 'abcdefghjkmnpqrstuvwxyz23456789'[b % 31]).join('');
    $('sw-room').value = code;
    try { navigator.clipboard.writeText(code); toast(T.copied, 1500); } catch {}
  };

  function status(text, color) {
    $('sw-text').textContent = text;
    $('sw-dot').style.background = color;
    $('sw-dot2').style.background = color;
  }

  // Ben haric odadakiler
  function others() {
    const list = [...people];
    const i = list.indexOf(myName);
    if (i >= 0) list.splice(i, 1);
    return list;
  }

  function updatePeople() {
    const o = others();
    const away = [...theirEp.keys()].filter((n) => o.includes(n));
    let text, color, sum;
    if (!ws || ws.readyState !== 1) { text = T.notConnected; color = '#777'; sum = T.notConnected; }
    else if (away.length) { text = '⚠ ' + away.join(', ') + ' ' + T.other; color = '#f5a623'; sum = '⚠ ' + T.other; }
    else if (o.length) { text = o.join(', ') + ' · ' + T.online; color = '#2ecc71'; sum = (o.length + 1) + ' ' + T.people; }
    else { text = T.waiting; color = '#f5a623'; sum = T.waiting; }
    $('sw-people').textContent = text;
    $('sw-pdot').style.background = color;
    $('sw-sum').textContent = sum;
  }

  let toastTimer;
  function toast(text, ms = 2500) {
    const t = $('sw-toast');
    t.textContent = text;
    t.style.display = 'block';
    clearTimeout(toastTimer);
    if (ms) toastTimer = setTimeout(() => (t.style.display = 'none'), ms);
  }
  const hideToast = () => ($('sw-toast').style.display = 'none');

  // Tepki: emoji (ve gonderenin adi) alttan suzulur; ayni anda birden cok kisi icin farkli yerlerde
  function floatEmoji(e, who) {
    const el = document.createElement('div');
    el.className = 'sw-emoji';
    el.style.left = (15 + Math.random() * 60) + '%';
    el.textContent = e;
    if (who) { const s = document.createElement('small'); s.textContent = who; el.appendChild(s); }
    box.appendChild(el);
    setTimeout(() => el.remove(), 2300);
  }

  // 3-2-1 gosterimi
  function showCountdown() {
    ['3', '2', '1', '▶'].forEach((s, i) => {
      setTimeout(() => {
        const el = document.createElement('div');
        el.className = 'sw-big';
        el.textContent = s;
        if (s === '▶') el.style.color = '#6e5cff';
        box.appendChild(el);
        requestAnimationFrame(() => el.classList.add('on'));
        setTimeout(() => { el.classList.remove('on'); setTimeout(() => el.remove(), 400); }, 650);
      }, i * 1000);
    });
  }

  // Video sitelerinin klavye kisayollari (bosluk, f, k...) yazarken tetiklenmesin
  for (const ev of ['keydown', 'keyup', 'keypress']) box.addEventListener(ev, (e) => e.stopPropagation());

  // Site oynaticinin kontrol paneli kendiliginden kapaninca odagi oynaticiya aliyor ve yazi yarida kesiliyor.
  // Kullanici baska yere tiklamadiysa (ya da Esc'e basmadiysa) odagi kutuya geri ver.
  let lastPointer = 0;
  let letGo = false;
  document.addEventListener('pointerdown', () => (lastPointer = Date.now()), true);
  for (const input of box.querySelectorAll('input:not([type=file])')) {
    input.addEventListener('keydown', (e) => { if (e.key === 'Escape') { letGo = true; input.blur(); } });
    input.addEventListener('focus', () => (letGo = false));
    input.addEventListener('blur', () => {
      const start = input.selectionStart, end = input.selectionEnd;
      setTimeout(() => {
        const userMoved = letGo || Date.now() - lastPointer < 400 || !document.hasFocus() || document.hidden;
        const hidden = !input.getClientRects().length;
        if (userMoved || hidden || document.activeElement === input) return;
        if (box.contains(document.activeElement) && document.activeElement.tagName === 'INPUT') return;
        input.focus({ preventScroll: true });
        try { input.setSelectionRange(start, end); } catch {}
      }, 0);
    });
  }

  // ---------- Sohbet gecmisi ----------
  const COLORS = ['#ffb86b', '#7ee0a1', '#8fc7ff', '#ff8fb1', '#d9a6ff', '#ffe27a', '#7fe7e7', '#ffa38f'];
  const colorOf = (n) => { let h = 0; for (const ch of n) h = (h * 31 + ch.charCodeAt(0)) >>> 0; return COLORS[h % COLORS.length]; };
  function scrollLog(force) {
    const near = log.scrollHeight - log.scrollTop - log.clientHeight < 80;
    if (force || near) requestAnimationFrame(() => (log.scrollTop = log.scrollHeight));
  }
  function addLog(el) {
    const near = log.scrollHeight - log.scrollTop - log.clientHeight < 80;
    log.appendChild(el);
    while (log.children.length > 200) log.firstChild.remove();
    if (near) log.scrollTop = log.scrollHeight;
  }
  function addSystem(text) {
    const d = document.createElement('div');
    d.className = 'sw-sys';
    d.textContent = text;
    addLog(d);
  }
  // Kapaliyken: rozet + sohbet butonunun ustunde tek bir onizleme (yeni mesaj gelince yenisiyle degisir)
  function peek(text, pic) {
    if (chatOpen()) return;
    unread++; setBadge(); placeFab();
    if (peekEl) peekEl.remove();
    const el = document.createElement(pic ? 'img' : 'div');
    if (pic) { el.className = 'sw-flypic'; el.src = pic; } else { el.className = 'sw-peek'; el.textContent = text; }
    const fx = parseFloat(fab.style.left) || innerWidth - 60, fy = parseFloat(fab.style.top) || innerHeight - 60;
    box.appendChild(el);
    peekEl = el;
    const w = el.offsetWidth || 110, h = el.offsetHeight || 110;
    el.style.left = Math.max(4, Math.min(innerWidth - w - 4, fx + 50 - w)) + 'px';
    el.style.top = Math.max(4, fy - h - 10) + 'px';
    if (pic) requestAnimationFrame(() => el.classList.add('on'));
    clearTimeout(peekTimer);
    peekTimer = setTimeout(() => {
      el.style.opacity = '0'; el.classList.remove('on');
      setTimeout(() => { el.remove(); if (peekEl === el) peekEl = null; }, 450);
    }, pic ? 2800 : 4500);
  }
  function addMessage(who, text, mine, pic) {
    const d = document.createElement('div');
    d.className = 'sw-m' + (mine ? ' me' : '') + (pic ? ' pic' : '');
    if (!mine) {
      const n = document.createElement('span');
      n.className = 'n';
      n.textContent = who;
      n.style.color = colorOf(who);
      d.appendChild(n);
    }
    if (pic) { const img = document.createElement('img'); img.src = pic; img.alt = ''; img.onload = () => scrollLog(); d.appendChild(img); }
    else d.appendChild(document.createTextNode(text));
    addLog(d);
    if (!mine) peek(pic ? who + ' ' + T.sticker : who + ': ' + text, pic);
  }

  function sendChat() {
    const t = $('sw-msg').value.trim().slice(0, 300);
    if (!t) return;
    send({ type: 'chat', text: t });
    addMessage(T.you, t, true);
    $('sw-msg').value = '';
  }
  $('sw-send').onclick = sendChat;
  $('sw-msg').addEventListener('keydown', (e) => { if (e.key === 'Enter') sendChat(); });

  // ---------- Emojiler: son kullanilan 5 kisayol + tam liste ----------
  const ALL_EMOJIS = ['😂', '🤣', '😭', '😱', '😍', '🥰', '😮', '🤯', '😡', '🤔', '😴', '👀', '👏', '🙌', '👍', '👎',
    '🔥', '💀', '❤️', '💔', '🍿', '🎉', '😬', '🫣'];
  let recentEmoji = getJSON('recentEmoji', ['😂', '😱', '🔥', '👏', '❤️']).slice(0, 5);
  function useEmoji(e) {
    send({ type: 'react', emoji: e });
    floatEmoji(e);
    recentEmoji = [e, ...recentEmoji.filter((x) => x !== e)].slice(0, 5);
    setJSON('recentEmoji', recentEmoji);
    renderRecent();
  }
  function emojiButton(e, cls) {
    const b = document.createElement('button');
    b.className = cls || '';
    b.textContent = e;
    b.onclick = () => { useEmoji(e); closePops(); };
    return b;
  }
  function renderRecent() {
    const wrap = $('sw-recent');
    wrap.innerHTML = '';
    for (const e of recentEmoji) wrap.appendChild(emojiButton(e, 'sw-ib'));
  }
  for (const e of ALL_EMOJIS) $('sw-emojigrid').appendChild(emojiButton(e));
  renderRecent();

  function closePops() { for (const p of box.querySelectorAll('.sw-pop')) p.classList.remove('on'); }
  function togglePop(id) {
    const p = $(id);
    const on = !p.classList.contains('on');
    closePops();
    if (on) { if (id === 'sw-stickerpop') renderStickers(); p.classList.add('on'); }
  }
  $('sw-emojibtn').onclick = () => togglePop('sw-emojipop');
  $('sw-stickerbtn').onclick = () => togglePop('sw-stickerpop');
  // Disari tiklayinca acik listeyi kapat
  box.addEventListener('pointerdown', (e) => {
    if (!e.target.closest('.sw-pop,#sw-emojibtn,#sw-stickerbtn')) closePops();
  });

  $('sw-cd').onclick = () => {
    send({ type: 'countdown', time: now() });
    doCountdown(null);
  };

  // ---------- Cikartmalar: butona basinca acilir, en ustte son kullanilanlar ----------
  function loadStickers() { return getJSON('stickers', []); }
  function saveStickers(list) { setJSON('stickers', list.slice(0, 60)); }
  function markRecentSticker(data) {
    const r = getJSON('recentStickers', []).filter((x) => x !== data);
    setJSON('recentStickers', [data, ...r].slice(0, 8));
  }
  function sendSticker(data) {
    send({ type: 'sticker', data });
    addMessage(T.you, '', true, data);
    markRecentSticker(data);
    closePops();
  }
  function stickerImg(data, onShiftDelete) {
    const img = document.createElement('img');
    img.src = data;
    img.alt = '';
    img.onclick = (e) => {
      if (e.shiftKey && onShiftDelete) { onShiftDelete(); return; }
      sendSticker(data);
    };
    // Dokunmatikte silme: basili tut
    if (TOUCH && onShiftDelete) {
      let t = null, held = false;
      const tap = img.onclick;
      img.addEventListener('pointerdown', () => { held = false; t = setTimeout(() => { held = true; onShiftDelete(); }, 600); });
      for (const ev of ['pointerup', 'pointercancel', 'pointerleave']) img.addEventListener(ev, () => clearTimeout(t));
      img.addEventListener('contextmenu', (e) => e.preventDefault());
      img.onclick = (e) => { if (!held) tap(e); };
    }
    return img;
  }
  function section(title) {
    const s = document.createElement('div');
    s.className = 'sw-sec';
    s.textContent = title;
    return s;
  }
  function renderStickers() {
    const pop = $('sw-stickerpop');
    pop.innerHTML = '';
    const all = loadStickers();
    const recent = getJSON('recentStickers', []).filter((d) => all.includes(d));
    if (recent.length) {
      pop.appendChild(section(T.recent));
      const g = document.createElement('div');
      g.className = 'sw-sgrid';
      for (const d of recent) g.appendChild(stickerImg(d));
      pop.appendChild(g);
    }
    pop.appendChild(section(T.all + ' · ' + T.stickerHint));
    const g = document.createElement('div');
    g.className = 'sw-sgrid';
    const add = document.createElement('div');
    add.className = 'sw-add';
    add.textContent = '+';
    add.title = T.addSticker;
    add.onclick = () => $('sw-file').click();
    g.appendChild(add);
    all.forEach((d, i) => g.appendChild(stickerImg(d, () => {
      const l = loadStickers(); l.splice(i, 1); saveStickers(l); renderStickers();
    })));
    pop.appendChild(g);
    if (!all.length) pop.appendChild(section(T.noStickers));
  }
  // Resmi 256 px webp'e kucult
  function shrink(file) {
    return new Promise((res, rej) => {
      const img = new Image();
      img.onload = () => {
        const s = Math.min(1, 256 / Math.max(img.width, img.height));
        const c = document.createElement('canvas');
        c.width = Math.max(1, Math.round(img.width * s));
        c.height = Math.max(1, Math.round(img.height * s));
        c.getContext('2d').drawImage(img, 0, 0, c.width, c.height);
        URL.revokeObjectURL(img.src);
        res(c.toDataURL('image/webp', 0.85));
      };
      img.onerror = rej;
      img.src = URL.createObjectURL(file);
    });
  }
  $('sw-file').onchange = async (e) => {
    const list = loadStickers();
    for (const f of e.target.files) { try { list.unshift(await shrink(f)); } catch {} }
    saveStickers(list);
    renderStickers();
    $('sw-stickerpop').classList.add('on');
    e.target.value = '';
  };
  function saveReceived(data) {
    const list = loadStickers();
    if (!list.includes(data)) { list.unshift(data); saveStickers(list); }
  }

  // Kaldigin yer
  function showLast() {
    const t = get('lastTitle');
    $('sw-last').textContent = t ? '🕘 ' + T.last + ': ' + t + ' · ' + fmt(+get('lastPos', 0)) : '';
  }
  function fmt(s) {
    s = Math.floor(s);
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), sec = s % 60;
    const p = (n) => String(n).padStart(2, '0');
    return h ? h + ':' + p(m) + ':' + p(sec) : p(m) + ':' + p(sec);
  }
  function saveLast() {
    if (!video || !video.currentTime) return;
    const el = IS_NETFLIX ? document.querySelector('[data-uia="video-title"]') : null;
    const title = el ? el.innerText.replace(/\s+/g, ' ').trim()
      : document.title.replace(/^\(\d+\)\s*/, '').replace(/\s+[-|–]\s+[^-|–]+$/, '').trim();
    set('lastTitle', (title || get('lastTitle', HOST)).slice(0, 80));
    set('lastPos', String(Math.floor(video.currentTime)));
    showLast();
  }
  showLast();

  // Tam ekrana gecince kutuyu tam ekran elemanin icine tasi
  document.addEventListener('fullscreenchange', () => {
    const focused = box.contains(document.activeElement) ? document.activeElement : null;
    (document.fullscreenElement || document.body).appendChild(box);
    if (focused) focused.focus({ preventScroll: true });
    setTimeout(() => {
      place(conn, conn.offsetLeft, conn.offsetTop);
      if (chatOpen()) place(chat, chat.offsetLeft, chat.offsetTop);
      placeFab();
    }, 300);
  });

  // ---------- Sunucu baglantisi ----------
  // Oynatma mesajlarina hangi videoda oldugumuzu ekle: farkli videodakiler birbirini sarmasin
  const PLAYBACK = new Set(['state', 'play', 'pause', 'seek', 'buffer', 'buffer-end', 'heartbeat', 'countdown']);
  function videoId() {
    try {
      if (IS_NETFLIX) { const m = location.pathname.match(/\/watch\/(\d+)/); return m ? 'nf:' + m[1] : ''; }
      if (IS_YT) {
        const v = new URLSearchParams(location.search).get('v');
        const m = location.pathname.match(/\/(shorts|live)\/([\w-]+)/);
        return v ? 'yt:' + v : m ? 'yt:' + m[2] : '';
      }
      return HOST + location.pathname;
    } catch { return ''; }
  }
  function send(msg) {
    // Bolum bilgisi: farkli bolumdekiler birbirini sarmasin (reklam mesajlarina eklenmez)
    if ((PLAYBACK.has(msg.type) || msg.type === 'episode') && msg.reason !== 'ad') {
      msg.vid = videoId(); msg.dur = myDur(); msg.title = currentTitle().slice(0, 80);
    }
    if (ws && ws.readyState === 1) ws.send(JSON.stringify(msg));
  }

  function setButton() {
    $('sw-connect').textContent = wantConnected ? T.disconnect : T.connect;
  }

  function disconnect() {
    wantConnected = false;
    set('auto', '0');
    clearTimeout(reconnectTimer);
    if (ws) { ws.onclose = null; ws.onmessage = null; ws.close(); ws = null; }
    people = [];
    buffering.clear();
    status(T.notConnected, '#777');
    updatePeople();
    setButton();
  }

  function connect() {
    const server = $('sw-server').value.trim();
    const room = $('sw-room').value.trim();
    const name = ($('sw-name').value.trim() || T.guest).slice(0, 20);
    if (!server || !room) { status(T.needBoth, '#f5a623'); return; }
    set('server', server); set('room', room); set('name', name); set('auto', '1');
    myName = name;
    wantConnected = true;
    setButton();
    clearTimeout(reconnectTimer);
    if (ws) { ws.onclose = null; ws.onmessage = null; ws.close(); }
    status(T.connecting, '#f5a623');
    let sock;
    try { sock = new WebSocket(server); } catch { status(T.server, '#ff5a5f'); wantConnected = false; setButton(); return; }
    ws = sock;
    sock.onopen = () => {
      retryDelay = 2000;
      send({ type: 'join', room, from: name, id: clientId });
    };
    sock.onmessage = (e) => { try { onRemote(JSON.parse(e.data)); } catch (err) { console.warn('[SyncWatch]', err); } };
    sock.onclose = () => {
      if (sock !== ws) return;          // eski baglanti
      people = [];
      updatePeople();
      if (!wantConnected) return;
      status(T.lost, '#f5a623');
      clearTimeout(reconnectTimer);
      reconnectTimer = setTimeout(connect, retryDelay);
      retryDelay = Math.min(retryDelay * 2, 30000);
    };
  }
  // Bu sekmenin kimligi: sayfa yenilense de ayni kalir, sunucu eski baglantiyi sessizce kapatir
  let retryDelay = 2000;
  const clientId = sessionStorage.getItem('sw_id') || (() => {
    const id = 'web-' + Math.random().toString(36).slice(2) + Date.now().toString(36);
    sessionStorage.setItem('sw_id', id);
    return id;
  })();
  // Internet geri gelince beklemeden baglan
  window.addEventListener('online', () => { if (wantConnected && (!ws || ws.readyState > 1)) { retryDelay = 2000; connect(); } });
  // Telefon kilitlenince / baska uygulamaya gecince iOS baglantiyi haber vermeden donduruyor: donunce yenile
  let hiddenAt = 0;
  document.addEventListener('visibilitychange', () => {
    if (document.hidden) { hiddenAt = Date.now(); return; }
    const dead = !ws || ws.readyState > 1;
    if (wantConnected && (dead || (TOUCH && hiddenAt && Date.now() - hiddenAt > 5000))) { retryDelay = 2000; connect(); }
    hiddenAt = 0;
  });
  // Duraklatilmisken de sunucu uyumasin (ucretsiz sunucular 15 dk mesaj gelmezse uyur)
  setInterval(() => send({ type: 'ping' }), 4 * 60 * 1000);
  $('sw-connect').onclick = () => (wantConnected ? disconnect() : connect());
  if (get('server') && get('room') && get('auto') !== '0') connect();

  // ---------- Oynaticiyi kontrol ----------
  // Netflix'te kendi oynatici API'si (page.js), diger sitelerde dogrudan <video>
  function cmd(action, time) {
    suppressUntil = Date.now() + 1000;
    if (IS_NETFLIX) { window.postMessage({ __sw: 'cmd', action, time }, '*'); return; }
    if (!video) return;
    try {
      if (action === 'seek') video.currentTime = time;
      else if (action === 'play') {
        const p = video.play();
        if (p && p.then) p.then(hideTap, (e) => { if (e && e.name === 'NotAllowedError') showTap(); });
      }
      else if (action === 'pause') { hideTap(); video.pause(); }
    } catch (e) { console.warn('[SyncWatch]', e); }
  }
  // iPhone/iPad: kullanici videoya hic dokunmadiysa tarayici uzaktan gelen "oynat"i engeller.
  // Tek dokunus isteriz; dokununca odanin su anki saniyesini tekrar aliriz.
  function showTap() { $('sw-tap').style.display = 'block'; }
  function hideTap() { $('sw-tap').style.display = 'none'; }
  $('sw-tap').onclick = () => { hideTap(); cmd('play'); send({ type: 'episode' }); };
  const suppressed = () => Date.now() < suppressUntil;
  const now = () => (video ? video.currentTime : 0);

  function syncTo(time) {
    if (video && typeof time === 'number' && Math.abs(video.currentTime - time) > 1) cmd('seek', time);
  }

  function doCountdown(time) {
    cmd('pause');
    syncTo(time);
    showCountdown();
    setTimeout(() => cmd('play'), 3000);
  }

  function onRemote(m) {
    const who = m.from || T.someone;
    if (Array.isArray(m.people)) people = m.people.map(String);
    if (m.type === 'peer-left') { theirEp.delete(who); refreshEpBanner(); }
    // Farkli bolumdeyse oynatma komutlarini uygulama (yoksa bolumu basa aliyordu), sadece uyar
    if ((PLAYBACK.has(m.type) || m.type === 'episode') && m.reason !== 'ad') {
      if (!sameEpisode(m)) {
        const prev = theirEp.get(who);
        const changed = m.type === 'episode' || !prev || prev.vid !== m.vid || prev.dur !== m.dur;
        theirEp.set(who, { vid: m.vid || '', dur: m.dur || 0, title: m.title || (prev && prev.title) || '',
          changedAt: m.type === 'episode' ? Date.now() : (prev ? prev.changedAt : 0) });
        if (changed) { updatePeople(); refreshEpBanner(); }
        return;
      }
      if (theirEp.delete(who)) { updatePeople(); refreshEpBanner(); }
      // Ayni bolume geldi (ya da biz geldik): konumu esitle
      if (m.type === 'episode') {
        if (video) send({ type: 'state', time: now(), paused: video.paused });
        return;
      }
    }
    // Reklam sirasinda oynatma komutlarini ertele (reklam bitince herkes bizi bekliyor olacak)
    if (adActive && PLAYBACK.has(m.type) && m.type !== 'buffer' && m.type !== 'buffer-end') return;
    switch (m.type) {
      case 'joined':
        lastEpKey = '';               // baglanmadan once hazir olan videoyu da odaya bildir
        if (PHONE) setConnMin(true);   // telefonda panel videonun ustunu kapatmasin
        status(T.connected, '#2ecc71');
        updatePeople();
        break;
      case 'error':
        wantConnected = false;
        setButton();
        status(m.code === 'room-full' ? T.roomFull.replace('{n}', m.max || 8) : T.serverFull, '#ff5a5f');
        if (ws) { ws.onclose = null; ws.close(); ws = null; }
        break;
      case 'peer-joined':
        updatePeople();
        toast(who + ' ' + T.joined);
        addSystem('👋 ' + who + ' ' + T.joined);
        if (video) send({ type: 'state', time: now(), paused: video.paused });
        break;
      case 'hello':
        updatePeople();
        break;
      case 'peer-left':
        buffering.delete(who);
        updatePeople();
        toast(who + ' ' + T.left);
        addSystem(who + ' ' + T.left);
        maybeResume(m.time);
        break;
      case 'state':
        if (!video) return;
        syncTo(m.time);
        setTimeout(() => cmd(m.paused ? 'pause' : 'play'), 400);
        break;
      case 'play':
        syncTo(m.time);
        setTimeout(() => cmd('play'), 300);
        toast('▶ ' + who + ' ' + T.played, 1500);
        break;
      case 'pause':
        cmd('pause');
        syncTo(m.time);
        toast('⏸ ' + who + ' ' + T.paused, 1500);
        break;
      case 'seek':
        if (video && typeof m.time === 'number' && Math.abs(video.currentTime - m.time) > 1) {
          cmd('seek', m.time);
          toast('⏩ ' + who + ' ' + T.seeked, 1500);
        }
        break;
      case 'buffer':
        buffering.add(who);
        if (video && !video.paused && !adActive) { resumeAfterOthers = true; cmd('pause'); }
        toast('⏳ ' + who + ' ' + (m.reason === 'ad' ? T.ad : T.buffering), 0);
        break;
      case 'buffer-end':
        buffering.delete(who);
        maybeResume(m.time);
        break;
      case 'heartbeat':
        if (video && !video.paused && !m.paused && buffering.size === 0 && typeof m.time === 'number' && m.time - video.currentTime > 2) {
          cmd('seek', m.time);
        }
        break;
      case 'react':
        if (typeof m.emoji === 'string' && m.emoji.length <= 8) floatEmoji(m.emoji, who);
        break;
      case 'countdown':
        doCountdown(m.time);
        break;
      case 'sticker':
        if (typeof m.data === 'string' && m.data.startsWith('data:image/')) {
          saveReceived(m.data);
          addMessage(who, '', false, m.data);
        }
        break;
      case 'chat':
        if (typeof m.text === 'string' && m.text) addMessage(who, m.text.slice(0, 300), false);
        break;
    }
  }

  // Yuklenen kimse kalmadiysa devam et
  function maybeResume(time) {
    if (buffering.size > 0) return;
    hideToast();
    if (resumeAfterOthers) {
      resumeAfterOthers = false;
      syncTo(time);
      setTimeout(() => cmd('play'), 300);
    }
  }

  // ---------- Video olaylari ----------
  const handlers = {
    play: () => { if (!adActive && !suppressed() && !iAmBuffering) send({ type: 'play', time: now() }); },
    pause: () => { if (adActive) return; saveLast(); if (!suppressed()) send({ type: 'pause', time: now() }); },
    seeked: () => { if (!adActive && !suppressed()) send({ type: 'seek', time: now() }); },
    waiting: () => {
      if (adActive || suppressed() || iAmBuffering) return;
      iAmBuffering = true;
      send({ type: 'buffer', time: now() });
    },
    playing: () => {
      hideTap();                      // kullanici videoyu kendi baslattiysa buton kalmasin
      if (iAmBuffering) {
        iAmBuffering = false;
        send({ type: 'buffer-end', time: now() });
      }
    },
  };

  function attach(v) {
    if (video) for (const [ev, fn] of Object.entries(handlers)) video.removeEventListener(ev, fn);
    video = v;
    if (video) for (const [ev, fn] of Object.entries(handlers)) video.addEventListener(ev, fn);
  }

  // ---------- Bolum takibi ----------
  // Ayni bolumde miyiz: iki taraf da bilgisayardaysa Netflix/YouTube kimligi, telefon/tablet varsa bolumun suresi
  function myDur() { return video && isFinite(video.duration) && video.duration > 0 ? Math.round(video.duration) : 0; }
  function currentTitle() {
    const vid = videoId();
    if (IS_NETFLIX) {
      const el = document.querySelector('[data-uia="video-title"]');
      if (el) titleByVid[vid] = el.innerText.replace(/\s+/g, ' ').trim();
      return titleByVid[vid] || '';
    }
    return document.title.replace(/^\(\d+\)\s*/, '').replace(/\s+[-|–]\s+[^-|–]+$/, '').trim();
  }
  const vidType = (v) => (/^(nf|yt):/.test(v) ? v.slice(0, 2) : 'web');
  function sameEpisode(m) {
    const vid = videoId();
    if (m.vid && vid && vidType(m.vid) === vidType(vid)) return m.vid === vid;
    const d = myDur();
    if (m.dur > 0 && d > 0) return Math.abs(m.dur - d) <= 3;
    return true;   // bilinmiyorsa ayni say
  }
  // Bolum degisti mi (Netflix otomatik sonraki bolume gecince de): odaya haber ver
  function checkEpisode() {
    const d = myDur();
    if (!video || !d || adActive) return;
    const key = videoId() + '|' + d;
    if (key === lastEpKey) return;
    myEpChangedAt = lastEpKey ? Date.now() : 0;
    lastEpKey = key;
    send({ type: 'episode' });
    // artik ayni bolumde olabiliriz: bekleyen uyarilari yeniden degerlendir
    for (const [n, e] of theirEp) if (sameEpisode(e)) theirEp.delete(n);
    updatePeople();
    refreshEpBanner();
  }
  function refreshEpBanner() {
    const el = $('sw-ep');
    let best = null;
    for (const [n, e] of theirEp) if (!best || e.changedAt > best.e.changedAt) best = { n, e };
    if (!best) { el.style.display = 'none'; return; }
    const { n, e } = best;
    const theyMoved = e.changedAt > myEpChangedAt, iMoved = myEpChangedAt > e.changedAt;
    $('sw-eptext').textContent = '⚠ ' + n + ' ' + (theyMoved ? T.epMoved : iMoved ? T.epBehind : T.epOther) + (e.title ? ' — ' + e.title : '');
    let action = null, label = '';
    if (!iMoved && IS_NETFLIX && /^nf:/.test(e.vid)) { label = T.epGo; action = () => (location.href = 'https://www.netflix.com/watch/' + e.vid.slice(3)); }
    else if (!iMoved && IS_YT && /^yt:/.test(e.vid)) { label = T.epGo; action = () => (location.href = 'https://www.youtube.com/watch?v=' + e.vid.slice(3)); }
    else if (theyMoved && IS_NETFLIX) { label = T.epNext; action = clickNetflixNext; }
    const go = $('sw-epgo');
    go.style.display = action ? '' : 'none';
    go.textContent = label;
    go.onclick = () => { if (action) action(); };
    el.style.display = 'flex';
  }
  // Netflix'in "Sonraki bolum" butonu (kontroller gizliyse once fareyi oynatarak gosteriyoruz)
  function clickNetflixNext() {
    const target = (video && video.parentElement) || document.body;
    target.dispatchEvent(new MouseEvent('mousemove', { bubbles: true, clientX: innerWidth / 2, clientY: innerHeight / 2 }));
    setTimeout(() => {
      const b = document.querySelector('[data-uia="control-next"], button[aria-label*="Sonraki"], button[aria-label*="Next episode"]');
      if (b) b.click(); else toast(T.epNoNext, 3000);
    }, 400);
  }
  $('sw-epx').onclick = () => { $('sw-ep').style.display = 'none'; };

  // Sayfadaki asil videoyu bul: en buyuk gorunen video (onizlemeler, kucuk reklamlar degil)
  function findVideo() {
    let best = null, bestArea = 0;
    for (const v of document.querySelectorAll('video')) {
      const r = v.getBoundingClientRect();
      const area = r.width * r.height;
      if (area < 120 * 70 || !(v.readyState > 0 || v.duration > 0)) continue;
      const score = area * (v.paused ? 1 : 2);
      if (score > bestArea) { best = v; bestArea = score; }
    }
    return best || (IS_NETFLIX ? document.querySelector('video') : null);
  }

  // YouTube reklami: reklam boyunca digerleri bekler, bitince birlikte devam edilir
  function isAd() {
    return IS_YT && !!document.querySelector('.html5-video-player.ad-showing');
  }
  function checkAd() {
    const ad = isAd();
    if (ad === adActive) return;
    adActive = ad;
    if (ad) {
      send({ type: 'buffer', time: 0, reason: 'ad' });
      toast('📺 ' + T.myAd, 2500);
    } else {
      suppressUntil = Date.now() + 1500;   // reklamdan videoya gecis olaylarini gonderme
      setTimeout(() => send({ type: 'buffer-end', time: now(), reason: 'ad' }), 800);
    }
  }

  setInterval(() => {
    const v = findVideo();
    if (v && v !== video) attach(v);
    checkAd();
    checkEpisode();
  }, 1000);

  setInterval(() => {
    if (video && !video.paused && !iAmBuffering && !adActive) {
      send({ type: 'heartbeat', time: now(), paused: false });
      saveLast();
    }
  }, 3000);
})();
