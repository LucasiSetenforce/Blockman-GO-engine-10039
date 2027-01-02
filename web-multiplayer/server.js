'use strict';

const path = require('node:path');
const http = require('node:http');
const express = require('express');
const WebSocket = require('ws');

const app = express();
const server = http.createServer(app);
const wss = new WebSocket.Server({ noServer: true, maxPayload: 64 * 1024 });
const rooms = new Map();
const port = Number(process.env.PORT || 3000);

app.disable('x-powered-by');
app.use((req, res, next) => {
  // Public, unauthenticated prototype API; do not send credentials/cookies.
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET, OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
  if (req.method === 'OPTIONS') return res.sendStatus(204);
  next();
});
app.use(express.static(__dirname, { index: false, dotfiles: 'ignore' }));
app.get('/health', (_req, res) => res.json({ ok: true, rooms: rooms.size }));
app.get('/rooms', (_req, res) => {
  res.json({ rooms: [...rooms.entries()].map(([code, members]) => ({ code, players: members.size })) });
});

server.on('upgrade', (req, socket, head) => {
  const url = new URL(req.url, 'http://localhost');
  if (url.pathname !== '/ws') {
    socket.write('HTTP/1.1 404 Not Found\r\nConnection: close\r\n\r\n');
    socket.destroy();
    return;
  }
  // No cookies or cross-origin credentials are used by this prototype.
  wss.handleUpgrade(req, socket, head, (ws) => wss.emit('connection', ws, req));
});

function send(ws, value) {
  if (ws.readyState === WebSocket.OPEN) ws.send(JSON.stringify(value));
}

function leave(ws) {
  if (!ws.roomCode) return;
  const code = ws.roomCode;
  const members = rooms.get(code);
  ws.roomCode = null;
  if (!members) return;
  members.delete(ws);
  for (const peer of members) send(peer, { type: 'peer-left', players: members.size });
  if (members.size === 0) rooms.delete(code);
}

wss.on('connection', (ws) => {
  ws.on('message', (raw) => {
    let message;
    try { message = JSON.parse(raw.toString()); } catch (_) {
      send(ws, { type: 'error', error: 'Message must be valid JSON.' });
      return;
    }
    if (!message || typeof message !== 'object' || Array.isArray(message)) return;

    if (message.type === 'join') {
      const code = String(message.code || '').trim().toUpperCase();
      if (!/^[A-Z0-9]{4,10}$/.test(code)) {
        send(ws, { type: 'error', error: 'Room code must be 4–10 letters or numbers.' });
        return;
      }
      leave(ws);
      let members = rooms.get(code);
      if (!members) rooms.set(code, members = new Set());
      if (members.size >= 16) {
        send(ws, { type: 'error', error: 'Room is full (16 players maximum).' });
        return;
      }
      ws.roomCode = code;
      members.add(ws);
      send(ws, { type: 'joined', code, players: members.size });
      for (const peer of members) if (peer !== ws) send(peer, { type: 'peer-joined', players: members.size });
      return;
    }

    if (message.type === 'state') {
      if (!ws.roomCode) {
        send(ws, { type: 'error', error: 'Join a room before sending state.' });
        return;
      }
      const members = rooms.get(ws.roomCode);
      if (!members) return;
      const packet = JSON.stringify({ type: 'state', state: message.state });
      for (const peer of members) {
        if (peer !== ws && peer.readyState === WebSocket.OPEN) peer.send(packet);
      }
    }
  });
  ws.on('close', () => leave(ws));
  ws.on('error', () => leave(ws));
});

server.listen(port, '0.0.0.0', () => {
  console.log(`Blockman WebSocket prototype listening on 0.0.0.0:${port}`);
  console.log(`Health: http://127.0.0.1:${port}/health`);
});

function close() {
  for (const ws of wss.clients) ws.close(1001, 'Server shutting down');
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(1), 3000).unref();
}
process.on('SIGINT', close);
process.on('SIGTERM', close);
