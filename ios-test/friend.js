// Sahte arkadas: gercek oda sunucusunu ve test sayfasini calistirir, iPhone odaya girince
// oynat / sar / durdur komutlari yollar ve Safari'deki videonun gercekten uyup uymadigina bakar.
const http = require('http');
const fs = require('fs');
const path = require('path');
process.env.PORT = '8080';
require('../server/server.js');
const WebSocket = require('../server/node_modules/ws');

const APP = process.env.APP === '1';   // Safari yerine kendi uygulamamiz deneniyor
const OUT = process.env.OUT || '/tmp/swtest';
fs.mkdirSync(OUT, { recursive: true });
const VIDEO = fs.readFileSync(path.join(__dirname, 'video.mp4'));
const PAGE = `<!DOCTYPE html><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>SyncWatch test</title><body style="margin:0;background:#111;color:#888;font:16px system-ui">
<video src="/video.mp4" playsinline preload="auto" style="width:100vw;height:56vw;display:block;margin-top:80px"></video><p id="s">...</p>
<div id="k"></div><script nonce="n">
const run = window.trustedTypes ? trustedTypes.createPolicy('t', { createScript: (x) => x }) : { createScript: (x) => x };
const v = document.querySelector('video');
v.load();
if (location.pathname !== '/') { const b = document.createElement('button'); b.textContent = 'Tap to continue'; b.style.cssText = 'font-size:24px;padding:20px;margin:40px'; b.onclick = () => { v.play(); b.remove(); }; document.querySelector('#k').append(b); }
async function tick() {
  const st = { t: +v.currentTime.toFixed(2), paused: v.paused, ready: v.readyState, seeking: v.seeking, net: v.networkState, path: location.host + location.pathname, box: !!document.querySelector('#sw-box'),
    cls: (document.querySelector('#sw-box') || {}).className || '', tap: (document.querySelector('#sw-tap') || { style: {} }).style.display || '',
    people: (document.querySelector('#sw-people') || {}).textContent || '', text: (document.querySelector('#sw-text') || {}).textContent || '',
    log: (document.querySelector('#sw-log') || {}).innerText || '', ua: navigator.userAgent, world: window.__swWorld || 0, w: Math.round(v.getBoundingClientRect().width), h: Math.round(v.getBoundingClientRect().height), W: innerWidth, H: innerHeight, th: !!document.querySelector('#sw-theater'), ps: getComputedStyle(document.querySelector('#sw-conn') || document.body).position };
  document.querySelector('#s').textContent = st.t + ' ' + (st.paused ? 'paused' : 'playing');
  try { const r = await (await fetch('/report', { method: 'POST', body: JSON.stringify(st) })).json(); if (r.do) (0, eval)(run.createScript(r.do)); } catch (e) {}
  setTimeout(tick, 300);
}
tick();
</script>`;

let state = null, todo = null;
http.createServer((req, res) => {
  if (req.url === '/video.mp4') {
    const m = /bytes=(\d+)-(\d*)/.exec(req.headers.range || '');
    const a = m ? +m[1] : 0, b = m && m[2] ? Math.min(+m[2], VIDEO.length - 1) : VIDEO.length - 1;
    const h = { 'Content-Type': 'video/mp4', 'Accept-Ranges': 'bytes', 'Content-Length': b - a + 1 };
    if (m) h['Content-Range'] = `bytes ${a}-${b}/${VIDEO.length}`;
    res.writeHead(m ? 206 : 200, h);
    return res.end(VIDEO.subarray(a, b + 1));
  }
  if (req.url === '/report') {
    let d = '';
    req.on('data', (c) => (d += c)).on('end', () => {
      try { state = JSON.parse(d); } catch {}
      res.end(JSON.stringify({ do: todo })); todo = null;
    });
    return;
  }
  const head = { 'Content-Type': 'text/html; charset=utf-8' };
  // YouTube ve Netflix'teki gibi siki guvenlik kurallari: eklenti bunlara ragmen calismali
  if (APP) head['Content-Security-Policy'] = "default-src 'self'; connect-src 'self'; img-src 'self'; script-src 'nonce-n' 'unsafe-eval'; style-src 'self'; require-trusted-types-for 'script'";
  res.writeHead(200, head);
  res.end(PAGE);
}).listen(8000);
// Gercek siteler sifreli sayfadir ve sadece wss:// kabul eder: ayni sunucuyu 8443'te sifreli de sun
if (APP && fs.existsSync(OUT + '/cert.pem')) {
  const net = require('net');
  require('tls').createServer({ key: fs.readFileSync(OUT + '/key.pem'), cert: fs.readFileSync(OUT + '/cert.pem') }, (c) => {
    console.log('TLS baglanti', new Date().toISOString().slice(11, 19));
    const s = net.connect(8080, '127.0.0.1');
    c.pipe(s).pipe(c); c.on('error', () => s.destroy()); s.on('error', () => c.destroy());
  }).on('tlsClientError', (e) => console.log('TLS', e.message)).listen(8443);
}

const inbox = [];
const results = [];
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
async function until(fn, ms) { const t = Date.now(); while (Date.now() - t < ms) { if (fn()) return true; await sleep(150); } return false; }
function save(done) {
  fs.writeFileSync(path.join(OUT, 'results.json'), JSON.stringify({ done, results, state, inbox: inbox.slice(-60) }, null, 1));
}
function check(name, ok, extra) {
  results.push({ name, ok, extra: extra || '' });
  console.log((ok ? 'GECTI  ' : 'KALDI  ') + name + (extra ? '  [' + extra + ']' : ''));
  save(false);
}
const full = () => JSON.stringify({ t: state.t, paused: state.paused, ready: state.ready, seeking: state.seeking, net: state.net });
const s = () => (state ? `${state.t}sn ${state.paused ? 'duruyor' : 'oynuyor'}` : 'sayfa yok');

(async () => {
  await sleep(500);
  const ws = new WebSocket('ws://localhost:8080');
  const say = (o) => ws.send(JSON.stringify({ dur: 120, ...o }));
  ws.on('message', (d) => { const m = JSON.parse(d); inbox.push(m); });
  ws.on('open', () => ws.send(JSON.stringify({ type: 'join', room: 'test', from: 'Arkadas', id: 'friend' })));
  const got = (type) => inbox.some((m) => m.type === type && m.from === 'iPhone');

  check('Test sayfasi Safari\'de acildi', await until(() => state, 900000));
  const panel = await until(() => state && state.box, 240000);
  check('Eklenti paneli sayfaya eklendi', panel, state && state.cls);
  if (!panel) { save(true); process.exit(1); }
  check('Telefon duzeni secildi', /phone/.test(state.cls), state.cls);
  check('Siki guvenlik kurallarina ragmen panel duzgun cizildi', state.ps === 'fixed', state.ps);
  if (!APP) check('page.js sayfanin kendi dunyasinda calisiyor (Netflix icin)', await until(() => state.world === 1, 5000));
  check('iPhone odaya girdi', await until(() => got('peer-joined'), 30000));
  check('Video yuklendi', await until(() => state.ready >= 2 || state.ready >= 1, 30000), 'ready ' + state.ready);

  check('iPhone hangi videoda oldugunu bildirdi', await until(() => got('episode'), 30000));
  await sleep(500);
  say({ type: 'play', time: 10 });
  const blocked = await until(() => state.tap === 'block' || !state.paused, 8000);
  if (APP) check('Hic dokunmadan uzaktan basladi', await until(() => !state.paused && state.t > 10.2, 8000), s());
  check('Ilk uzaktan oynat: basladi ya da dokunma butonu cikti', blocked, state.tap === 'block' ? 'dokunma butonu cikti' : s());
  check('Video oynuyor (gerekirse dokunustan sonra)', await until(() => !state.paused && state.t > 10.5, 150000), s());

  say({ type: 'seek', time: 60 });
  check('Uzaktan sarma: 60. saniye', await until(() => state.t >= 59 && state.t < 66, 10000), s());
  await sleep(1500);
  say({ type: 'pause', time: 70 });
  check('Uzaktan durdurma', await until(() => state.paused, 8000), s());
  check('Durunca ayni saniyede', await until(() => Math.abs(state.t - 70) < 2, 8000), s());
  await sleep(1500);
  say({ type: 'play', time: 70 });
  const again = await until(() => !state.paused && state.t > 70.2, 15000);
  if (!again) {
    console.log('TANI   takildi ' + full());
    todo = 'v.currentTime = v.currentTime + 0.1';
    console.log('TANI   0.1 sn kaydirinca: ' + (await until(() => state.t > 71, 8000)) + ' ' + full());
  }
  check('Dokunmadan yeniden oynatma', again, s());

  await sleep(2000); inbox.length = 0;
  todo = 'v.pause()';
  check('iPhone durdurunca arkadasa haber gitti', await until(() => got('pause'), 8000));
  await sleep(1500);
  todo = 'v.play()';
  check('iPhone oynatinca arkadasa haber gitti', await until(() => got('play'), 8000));
  check('Video kendi baslayinca dokunma butonu kayboldu', await until(() => state.tap !== 'block', 5000));
  say({ type: 'chat', text: 'selam iphone' });
  check('Mesaj iPhone\'a ulasti', await until(() => /selam iphone/.test(state.log), 8000));
  // Farkli bolum: sarma uygulanmamali
  const before = state.t;
  ws.send(JSON.stringify({ type: 'seek', time: 5, dur: 300 }));
  await sleep(2500);
  check('Farkli bolumdeki sarma yok sayildi', state.t >= before, s());
  await sleep(6000);   // son ekran goruntuleri icin
  if (APP) {
    // Sinema modu: robot butona basar, video tum ekrani kaplamali ve esitleme surmeli
    results.push({ name: 'SINEMA_BEKLE', ok: true }); save(false);
    check('Sinema modu acildi, video tum ekranda', await until(() => state.th && state.w === state.W && state.h === state.H, 60000), `${state.w}x${state.h} / ${state.W}x${state.H}`);
    check('Ekran yatay dondu', await until(() => state.W > state.H, 10000), `${state.W}x${state.H}`);
    say({ type: 'pause', time: 30 });
    check('Sinemada uzaktan durdurma', await until(() => state.paused && Math.abs(state.t - 30) < 2, 10000), s());
    await sleep(1500);
    say({ type: 'play', time: 30 });
    check('Sinemada uzaktan oynatma', await until(() => !state.paused && state.t > 30.3, 15000), s());
    say({ type: 'chat', text: 'sinemadan selam' });
    check('Sinemada mesaj geldi', await until(() => /sinemadan selam/.test(state.log), 8000));
    results.push({ name: 'SOHBET_BEKLE', ok: true }); save(false);
    await sleep(9000);
    results.push({ name: 'CIKIS_BEKLE', ok: true }); save(false);
    check('Sinemadan cikinca sayfa eski haline dondu', await until(() => !state.th && state.h < state.H && state.W < state.H, 60000), `${state.w}x${state.h} / ${state.W}x${state.H}`);
    save(true);
    // Robot gercek siteleri gezerken: orada bir video acilinca uzaktan oynat, sar, durdur ve cevabi yaz
    const seen = new Set();
    const last = () => inbox.filter((m) => m.from === 'iPhone' && m.dur && !/test/i.test(m.title || '')).pop();
    for (const end = Date.now() + 400000; Date.now() < end; await sleep(500)) {
      const m = last();
      if (!m || seen.has(m.title)) continue;
      seen.add(m.title);
      const id = { vid: m.vid, dur: m.dur, title: m.title };
      const from = inbox.length, tell = (o) => ws.send(JSON.stringify({ ...o, ...id }));
      const t0 = Math.min(20, m.dur / 3);
      await sleep(3000); tell({ type: 'play', time: t0 });
      await sleep(9000); tell({ type: 'pause', time: t0 + 9 });
      await sleep(3000); tell({ type: 'play', time: t0 + 9 });
      await sleep(5000);
      console.log('GERCEK VIDEO', JSON.stringify(id), inbox.slice(from).map((x) => `${x.from}:${x.type}@${x.time == null ? '' : Number(x.time).toFixed(1)}`).join(' '));
    }
    process.exit(0);
  }
  // Karsilastirma: eklentinin izni olmayan adreste, SESLI, ayni adimlar
  const step = async (js, ok, ms = 12000) => { todo = js; const r = await until(ok, ms); console.log('TANI     ' + js + ' -> ' + r + ' ' + full()); };
  for (const [ad, sar] of [['ayni anda', "v.pause(); v.currentTime = 70"], ['beklemeli', "v.pause(); setTimeout(() => (v.currentTime = 70), 400)"], ['once sar', "v.currentTime = 70; v.addEventListener('seeked', () => v.pause(), { once: true })"]]) {
    const yol = '/k' + ad.length + ad[0];
    todo = `location.href = "http://127.0.0.1:8000${yol}"`;
    await until(() => state.path === '127.0.0.1:8000' + yol && state.ready >= 1, 40000);
    console.log('TANI   eklentisiz, sesli, ' + ad + ' (panel: ' + state.box + ')');
    console.log('TANI     dokunusla basladi: ' + (await until(() => state.t > 1, 60000)));
    await step('v.currentTime = 60', () => state.t > 60.5);
    await sleep(1000);
    await step(sar, () => state.paused && Math.abs(state.t - 70) < 1);
    await sleep(1500);
    await step('v.play()', () => state.t > 70.5);
  }
  save(true);
  process.exit(results.every((r) => r.ok) ? 0 : 1);
})();
