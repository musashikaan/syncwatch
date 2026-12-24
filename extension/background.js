// Arac cubugundaki SyncWatch butonu: listede olmayan bir sitede (video olan herhangi bir sayfa)
// paneli o sekmeye ekler. Sadece tiklanan sekmeye erisir (activeTab).
const api = globalThis.browser || globalThis.chrome;

api.action.onClicked.addListener(async (tab) => {
  if (!tab || tab.id == null) return;
  try {
    await api.scripting.executeScript({ target: { tabId: tab.id }, files: ['content.js'] });
  } catch (e) {
    console.warn('[SyncWatch]', e);   // tarayici sayfalari (chrome://, magaza) gibi yerlerde calismaz
  }
});
