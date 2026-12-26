// Netflix'e masaustu sayfasi istiyoruz; telefon ekranina sigsin
(() => {
  if (!/(^|\.)netflix\.com$/.test(location.hostname)) return;
  let m = document.querySelector('meta[name=viewport]');
  if (!m) { m = document.createElement('meta'); m.name = 'viewport'; document.head.append(m); }
  m.content = 'width=device-width, initial-scale=1';
})();
