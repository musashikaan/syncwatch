// Netflix'in web oynaticisi iPhone'da olmayan MediaSource'u ariyor; iPhone'da ayni isi ManagedMediaSource yapiyor.
// Kopya korumasina dokunmaz, sadece Safari'nin yeni adini eski adiyla da gosterir. (Deneysel)
(() => {
  if (!/(^|\.)netflix\.com$/.test(location.hostname) && !window.__swForceMMS) return;
  if (window.MediaSource || !window.ManagedMediaSource) return;
  window.MediaSource = window.ManagedMediaSource;
  if (!window.SourceBuffer && window.ManagedSourceBuffer) window.SourceBuffer = window.ManagedSourceBuffer;
  // ManagedMediaSource sadece AirPlay kapaliyken acilir
  const d = Object.getOwnPropertyDescriptor(HTMLMediaElement.prototype, 'src');
  Object.defineProperty(HTMLMediaElement.prototype, 'src', { ...d, set(v) { if (String(v).startsWith('blob:')) this.disableRemotePlayback = true; d.set.call(this, v); } });
})();
