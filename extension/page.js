// Netflix sayfasinin icinde calisir: Netflix'in kendi oynatici API'sini kullanir.
// (video.currentTime'i direkt degistirmek Netflix'te hata verdirir, seek bu yuzden buradan yapilir.)
(() => {
  function getPlayer() {
    try {
      const vp = window.netflix.appContext.state.playerApp.getAPI().videoPlayer;
      const ids = vp.getAllPlayerSessionIds();
      const id = ids.find((i) => i.startsWith('watch')) || ids[0];
      return id ? vp.getVideoPlayerBySessionId(id) : null;
    } catch (e) {
      return null;
    }
  }

  window.addEventListener('message', (e) => {
    if (e.source !== window || !e.data || e.data.__sw !== 'cmd') return;
    const { action, time } = e.data;
    const p = getPlayer();
    const v = document.querySelector('video');
    try {
      if (action === 'seek') {
        if (p) p.seek(Math.round(time * 1000));
        else if (v) v.currentTime = time;
      } else if (action === 'play') {
        if (p) p.play(); else if (v) v.play();
      } else if (action === 'pause') {
        if (p) p.pause(); else if (v) v.pause();
      }
    } catch (err) {
      console.warn('[SyncWatch]', err);
    }
  });
})();
