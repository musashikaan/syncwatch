// Sinema modu: iPhone'da videonun kendi tam ekrani sohbeti gizliyor.
// Burada videoyu sayfanin icinde tum ekrana yayiyoruz, SyncWatch paneli ustunde kaliyor.
(() => {
  if (window.__swTheater) return;
  const TR = (navigator.language || '').toLowerCase().startsWith('tr');
  const IS_NETFLIX = /(^|\.)netflix\.com$/.test(location.hostname);
  const tell = (m) => { try { webkit.messageHandlers.sw.postMessage(m); } catch (e) {} };
  const Z = 2147483000;
  let on = false, v = null, ui = null, timer = null, hideTimer = null, saved = new Map();
  let play, bar, time, dragging = false;

  // CSS kurallari yerine tek tek stil: sitelerin guvenlik politikasina (CSP) takilmaz
  function css(el, o) {
    if (!saved.has(el)) saved.set(el, el.getAttribute('style'));
    for (const k in o) if (el.style.getPropertyValue(k) !== o[k] || el.style.getPropertyPriority(k) !== 'important') el.style.setProperty(k, o[k], 'important');
  }
  const st = (el, o) => { for (const k in o) el.style.setProperty(k, o[k], 'important'); return el; };

  function find() {
    let best = null, area = 0;
    for (const x of document.querySelectorAll('video')) {
      const r = x.getBoundingClientRect(), a = r.width * r.height * (x.paused ? 1 : 2);
      if (a > area) { best = x; area = a; }
    }
    return best;
  }

  function apply() {
    if (!on) return;
    if (!v || !v.isConnected) { const n = find(); if (!n) return exit(); v = n; }
    // Sohbet yanda aciksa video onun altinda kalmasin, yanina kuculsun
    const chat = document.querySelector('#sw-chat');
    const cr = chat && chat.getBoundingClientRect();
    const side = cr && cr.width && cr.height > innerHeight * 0.8 && cr.right > innerWidth - 4 ? Math.round(cr.left) + 'px' : '100vw';
    st(ui, { width: side });
    css(v, { position: 'fixed', left: '0', top: '0', width: side, height: '100vh', 'max-width': 'none', 'max-height': 'none',
      margin: '0', transform: 'none', 'object-fit': 'contain', 'z-index': String(Z), background: '#000', opacity: '1', visibility: 'visible', 'pointer-events': 'none' });
    for (let el = v.parentElement, child = v; el && el !== document.documentElement; child = el, el = el.parentElement) {
      css(el, { transform: 'none', filter: 'none', perspective: 'none', contain: 'none', 'will-change': 'auto', 'clip-path': 'none', overflow: 'visible', opacity: '1', 'backdrop-filter': 'none' });
      for (const s of el.children) if (s !== child && s !== ui && s.id !== 'sw-box' && !/^(SCRIPT|STYLE|LINK)$/.test(s.tagName)) css(s, { visibility: 'hidden', opacity: '0', 'pointer-events': 'none' });
    }
    css(document.body, { background: '#000' });
    const box = document.querySelector('#sw-box');
    if (ui.parentElement !== document.body) document.body.append(ui);
    if (box && box.parentElement !== document.body) document.body.append(box);
    draw();
  }

  const fmt = (s) => { s = Math.max(0, Math.floor(s || 0)); const h = Math.floor(s / 3600), m = Math.floor(s / 60) % 60, x = String(s % 60).padStart(2, '0'); return h ? h + ':' + String(m).padStart(2, '0') + ':' + x : m + ':' + x; };
  function draw() {
    play.textContent = v.paused ? '▶' : '❚❚';
    play.setAttribute('aria-label', v.paused ? (TR ? 'Oynat' : 'Play') : (TR ? 'Durdur' : 'Pause'));
    if (!dragging) { bar.max = String(isFinite(v.duration) ? v.duration : 0); bar.value = String(v.currentTime); }
    time.textContent = fmt(dragging ? +bar.value : v.currentTime) + ' / ' + (isFinite(v.duration) ? fmt(v.duration) : '--');
  }
  function cmd(action, t) {
    if (IS_NETFLIX) { window.postMessage({ __sw: 'cmd', action, time: t }, '*'); return; }
    if (action === 'seek') v.currentTime = t;
    else if (action === 'play') { const p = v.play(); if (p && p.catch) p.catch(() => {}); }
    else v.pause();
  }
  // Baglanti seridi de kontrollerle birlikte gizlensin
  function strip(show) { const c = document.querySelector('#sw-conn'); if (c) { c.style.opacity = show ? '' : '0'; c.style.pointerEvents = show ? '' : 'none'; } }
  function showUI() {
    strip(true);
    for (const c of ui.children) st(c, { opacity: '1', 'pointer-events': 'auto' });
    clearTimeout(hideTimer);
    hideTimer = setTimeout(() => { if (on && !v.paused && !dragging) hideUI(); }, 3500);
  }
  function hideUI() { strip(false); for (const c of ui.children) st(c, { opacity: '0', 'pointer-events': 'none' }); }

  function build() {
    ui = document.createElement('div');
    ui.id = 'sw-theater';
    st(ui, { position: 'fixed', left: '0', top: '0', width: '100vw', height: '100vh', 'z-index': String(Z + 1), color: '#fff', font: '15px -apple-system,sans-serif', '-webkit-user-select': 'none', 'touch-action': 'manipulation' });
    const btn = (t, label, size, fn) => {
      const b = document.createElement('button');
      b.textContent = t; b.setAttribute('aria-label', label);
      st(b, { border: '0', 'border-radius': '50%', width: size + 'px', height: size + 'px', padding: '0', margin: '0', background: 'rgba(0,0,0,.55)', color: '#fff', font: '600 ' + Math.round(size / 3.2) + 'px -apple-system,sans-serif' });
      b.addEventListener('click', (e) => { e.stopPropagation(); fn(); draw(); showUI(); });
      return b;
    };
    const mid = st(document.createElement('div'), { position: 'absolute', left: '50%', top: '50%', transform: 'translate(-50%,-50%)', display: 'flex', gap: '28px', 'align-items': 'center', transition: 'opacity .25s' });
    play = btn('▶', '', 68, () => cmd(v.paused ? 'play' : 'pause'));
    mid.append(btn('−10', TR ? '10 saniye geri' : 'Back 10 seconds', 50, () => cmd('seek', Math.max(0, v.currentTime - 10))), play,
      btn('+10', TR ? '10 saniye ileri' : 'Forward 10 seconds', 50, () => cmd('seek', v.currentTime + 10)));
    const bottom = st(document.createElement('div'), { position: 'absolute', left: '16px', right: '84px', bottom: '14px', display: 'flex', gap: '12px', 'align-items': 'center', background: 'rgba(0,0,0,.55)', 'border-radius': '14px', padding: '8px 14px', transition: 'opacity .25s' });
    bar = st(document.createElement('input'), { flex: '1', 'min-width': '0', margin: '0', height: '28px', 'accent-color': '#6e5cff' });
    bar.type = 'range'; bar.min = '0'; bar.step = 'any';
    bar.addEventListener('input', () => { dragging = true; draw(); });
    bar.addEventListener('change', () => { dragging = false; cmd('seek', +bar.value); showUI(); });
    time = st(document.createElement('span'), { 'font-variant-numeric': 'tabular-nums', 'white-space': 'nowrap', 'font-size': '13px' });
    const x = btn('✕', TR ? 'Sinema modundan çık' : 'Exit theater mode', 38, exit);
    bottom.append(time, bar, x);
    ui.append(mid, bottom);
    ui.addEventListener('click', (e) => { if (e.target !== ui) return; mid.style.opacity === '0' ? showUI() : hideUI(); });
  }

  function enter() {
    v = find();
    if (!v) { tell({ type: 'theater', on: false, error: 'no-video' }); return; }
    if (!ui) build();
    on = true;
    document.body.append(ui);
    apply();
    showUI();
    timer = setInterval(apply, 400);
    tell({ type: 'theater', on: true });
  }
  function exit() {
    if (!on) return;
    on = false;
    clearInterval(timer); clearTimeout(hideTimer);
    for (const [el, s] of saved) { el.style.cssText = s || ''; if (s == null) el.removeAttribute('style'); };
    saved = new Map();
    ui.remove();
    strip(true);
    tell({ type: 'theater', on: false });
  }
  window.__swTheater = { toggle: () => (on ? exit() : enter()), exit };
})();
