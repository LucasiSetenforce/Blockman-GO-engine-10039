# Standalone HTTP API

This folder contains a small Vercel Functions API for the standalone engine. It is not a replacement for the game's RakNet/UDP transport.

## Endpoints

- `GET /api/health` — service status and capability declaration.
- `GET /api/v1/game/config` — standalone mode and local RakNet endpoint.
- `POST /api/v1/local/session` — stateless guest session for local development.

Responses use `{ "code": 1, "data": ... }` where practical to align with the server-side ManorRequest parser. The health endpoint uses `{ "ok": true, ... }`.

## API-2020 catalog proxy

The API-2020 ZIP supplied for this project contains read-only JSON catalog data (including `allskin.json`, `Decoration.json`, `skin1.json` through `skin10.json`, and event/sign-in configs). The app exposes the whitelisted files through `GET /api/api2020/config/<filename>.json`; the proxy only allows known JSON names and forwards to the upstream Render service described by that ZIP. The Android lobby includes a searchable catalog browser backed by `allskin.json`.

This is catalog access, not a complete wardrobe/economy implementation: the JSON bundle does not provide authenticated purchase mutations, inventory persistence, or a working 3D equip pipeline. Those require compatible account/economy contracts plus renderer-side equipment handling. The ZIP's broad catch-all Vercel rewrite is intentionally not copied because it would shadow this repository's existing API routes.

## Important limitations

- These routes are an initial API foundation, not a complete implementation of the original game's private backend or InnerAPI.
- The guest token is a local-development marker, not a secure account credential.
- The Vercel HTTP API cannot listen for the game's RakNet UDP packets. The actual world connection remains the in-process Android server at `127.0.0.1:19130`.
- Shop, player persistence, rankings, inventory, account login, and any native-client InnerAPI routes need explicit contracts and storage before they can be considered implemented.
- Do not point the native client at this API until its exact native URL paths and response schemas have been mapped. A successful health response alone does not establish client compatibility.
