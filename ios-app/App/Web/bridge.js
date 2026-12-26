// iPhone uygulamasi: tarayici eklentisinin depo API'sini uygulamanin kendi deposuna baglar.
// Boylece extension/content.js hic degismeden uygulamanin icinde de calisir.
(() => {
  if (globalThis.__swBridge) return;
  globalThis.__swBridge = true;
  const call = (m) => webkit.messageHandlers.store.postMessage(m);
  const local = {
    get: () => call({ op: 'get' }).then((s) => JSON.parse(s)),
    set: (o) => call({ op: 'set', data: JSON.stringify(o) }),
  };
  globalThis.browser = { storage: { local } };

  // Oda baglantisini sayfa degil uygulama kurar: sitelerin guvenlik kurallari (CSP) baglantiyi engelleyemez.
  // Disaridan normal WebSocket gibi gorunur.
  const page = Math.random().toString(36).slice(2);
  const all = new Map();
  let n = 0;
  class NativeSocket {
    static CONNECTING = 0; static OPEN = 1; static CLOSING = 2; static CLOSED = 3;
    readyState = 0; onopen = null; onmessage = null; onclose = null; onerror = null;
    constructor(url) {
      if (!/^wss?:\/\/[^/\s]+/i.test(url)) throw new SyntaxError('bad url');
      this.url = url;
      this.id = page + '-' + (++n);
      all.set(this.id, this);
      call({ op: 'wsOpen', id: this.id, url }).catch(() => this.got('close'));
    }
    send(data) { if (this.readyState === 1) call({ op: 'wsSend', id: this.id, data: String(data) }).catch(() => {}); }
    close() { if (this.readyState < 2) { this.readyState = 2; call({ op: 'wsClose', id: this.id }).catch(() => {}); this.got('close'); } }
    got(what, data) {
      if (this.readyState === 3) return;
      if (what === 'open') { this.readyState = 1; this.onopen?.({}); }
      if (what === 'message' && this.readyState === 1) this.onmessage?.({ data });
      if (what === 'close') { this.readyState = 3; all.delete(this.id); this.onclose?.({}); }
    }
  }
  globalThis.WebSocket = NativeSocket;
  globalThis.__swSocket = (id, what, data) => { all.get(id)?.got(what, data); };
  // Geri tusuyla donulen sayfa bellekten gelir, eski baglantisi kapanmistir: yeniden baglansin
  addEventListener('pageshow', (e) => { if (e.persisted) for (const s of [...all.values()]) s.got('close'); });
})();
