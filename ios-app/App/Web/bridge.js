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
})();
