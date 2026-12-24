// SyncWatch - oda sunucusu (room server)
const http = require('http');
const { WebSocketServer } = require('ws');

const MAX_PEOPLE = Number(process.env.MAX_PEOPLE) || 8;   // bir odada en fazla kac kisi
const MAX_ROOMS = Number(process.env.MAX_ROOMS) || 2000;  // sunucuyu korumak icin

const server = http.createServer((req, res) => {
  if (req.url === '/health') { res.writeHead(200); return res.end('ok'); }
  res.writeHead(200, { 'Content-Type': 'text/plain; charset=utf-8' });
  res.end('SyncWatch server is running');
});

// Cikartmalar icin 1 MB yeter; daha buyuk mesajlar reddedilir
const wss = new WebSocketServer({ server, maxPayload: 1024 * 1024 });
const rooms = new Map();

const ALLOWED = new Set([
  'hello', 'state', 'play', 'pause', 'seek', 'buffer', 'buffer-end',
  'heartbeat', 'react', 'countdown', 'sticker', 'chat', 'episode',
]);

function names(set) {
  return [...set].map((c) => c.name);
}

function broadcast(sender, msg) {
  const set = rooms.get(sender.room);
  if (!set) return;
  const data = JSON.stringify(msg);
  for (const c of set) if (c !== sender && c.readyState === 1) c.send(data);
}

function leave(ws) {
  if (!ws.room) return;
  const set = rooms.get(ws.room);
  if (set) {
    set.delete(ws);
    // Ayni cihaz yeniden baglandiysa "ayrildi" deme
    const stillHere = [...set].some((c) => c.clientId === ws.clientId);
    if (!ws.replaced && !stillHere) {
      broadcast(ws, { type: 'peer-left', from: ws.name, count: set.size, people: names(set) });
    }
    if (set.size === 0) rooms.delete(ws.room);
  }
  ws.room = null;
}

// Basit hiz siniri: saniyede en fazla 20 mesaj
function tooFast(ws) {
  const now = Date.now();
  if (now - ws.windowStart > 1000) { ws.windowStart = now; ws.msgCount = 0; }
  return ++ws.msgCount > 20;
}

wss.on('connection', (ws) => {
  ws.isAlive = true;
  ws.windowStart = Date.now();
  ws.msgCount = 0;
  ws.on('pong', () => (ws.isAlive = true));

  ws.on('message', (raw) => {
    ws.isAlive = true;
    if (tooFast(ws)) return;
    let m;
    try { m = JSON.parse(raw); } catch { return; }
    if (!m || typeof m.type !== 'string') return;

    // Canli tutma mesaji: kimseye iletilmez
    if (m.type === 'ping') return;

    if (m.type === 'join') {
      leave(ws);
      const room = String(m.room || '').trim().toLowerCase().slice(0, 32);
      if (!room) return;
      ws.name = String(m.from || 'Guest').trim().slice(0, 20) || 'Guest';
      ws.clientId = String(m.id || Math.random()).slice(0, 64);

      let set = rooms.get(room);
      if (!set) {
        if (rooms.size >= MAX_ROOMS) { ws.send(JSON.stringify({ type: 'error', code: 'server-full' })); return; }
        set = new Set();
        rooms.set(room, set);
      }

      // Ayni cihazin kopmus eski baglantisini sessizce kapat
      for (const c of set) {
        if (c.clientId === ws.clientId) {
          c.replaced = true;
          set.delete(c);
          try { c.terminate(); } catch {}
        }
      }

      if (set.size >= MAX_PEOPLE) {
        if (set.size === 0) rooms.delete(room);
        ws.send(JSON.stringify({ type: 'error', code: 'room-full', max: MAX_PEOPLE }));
        return;
      }

      ws.room = room;
      set.add(ws);
      ws.send(JSON.stringify({ type: 'joined', count: set.size, people: names(set), max: MAX_PEOPLE }));
      broadcast(ws, { type: 'peer-joined', from: ws.name, count: set.size, people: names(set) });
      return;
    }

    if (!ws.room || !ALLOWED.has(m.type)) return;
    m.from = ws.name;
    broadcast(ws, m);
  });

  ws.on('close', () => leave(ws));
  ws.on('error', () => {});
});

// Kopan baglantilari temizle
setInterval(() => {
  for (const ws of wss.clients) {
    if (!ws.isAlive) { ws.terminate(); continue; }
    ws.isAlive = false;
    ws.ping();
  }
}, 25000);

const PORT = process.env.PORT || 8080;
server.listen(PORT, () => console.log('SyncWatch server on port ' + PORT));
