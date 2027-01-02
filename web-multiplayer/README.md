# Blockman Web Multiplayer Bridge (prototype)

This folder contains the requested Express + WebSocket room relay and a browser/WebView bridge prototype.

## What this does

- Express serves `client-bridge.js` and exposes `GET /health` and `GET /rooms`.
- WebSockets on the same HTTP port accept room-code joins and relay JSON `state` messages to other clients in that room.
- Disconnects remove clients; empty rooms are deleted. The prototype allows up to 16 clients per room and limits messages to 64 KiB.
- The bridge exposes `MPBridge.joinRoom(code, wsUrl)`, `MPBridge.sendState(data)`, `MPBridge.onStateReceived(callback)`, `MPBridge.onStatusChanged(callback)`, and `MPBridge.disconnect()`.
- A small floating overlay lets a browser enter the WebSocket URL and room code.

## Install and run

```sh
cd web-multiplayer
npm install
npm start
```

The service listens on port 3000 by default. Set `PORT` to change it. Check `http://127.0.0.1:3000/health`; load the bridge from `http://HOST:3000/client-bridge.js` and connect to `ws://HOST:3000/ws`.

For a private no-VPS experiment, the computer running Node and both phones must be reachable on the same Tailscale network. Use that computer's Tailscale IPv4 in the WebSocket URL, for example `ws://100.x.x.x:3000/ws`; allow inbound TCP 3000 in the host computer's firewall. This service is not exposed to the public internet by itself.

## Important integration boundary

Blockman GO's current game client and RakNet transport run in native code. This prototype only relays JSON messages between browser/WebView clients. It does **not** connect a room to the game's RakNet server, move avatars, or synchronize game actions. The current Android app has no WebView bridge hook. To make this actual game multiplayer, native client/server code must be changed to authenticate room membership and translate authoritative RakNet/game events to and from bridge state. Do not treat a WebSocket `joined` status as a successful game connection.

The service has no authentication, authorization, persistence, or rate limiting. Keep it on a trusted private network for experiments; do not expose it publicly as-is. CORS is open for prototype browser access and does not secure WebSocket connections.

## Next research

- Android WebView lifecycle and `addJavascriptInterface` security.
- Tailscale device sharing and network reachability.
- RakNet connection and packet handling in this codebase.
- Server-authoritative state, snapshots, interpolation, validation, and reconnect behavior.
- WebSocket origin checks, room authorization, rate limits, and denial-of-service protections before public hosting.
