# JailBreak and GCube integration

The native toolbar reads GCubes from `Wallet::getDiamonds()` and updates from the server wallet packet. The old Java-only “GCube Local Profile” overlay is not used.

The JailBreak Lua module is under `engine-res-main/Script/g1001_g1030/JailBreak/src`; shared Lua modules are under `engine-res-main/Script/Common/base`. The Android app includes the JailBreak map archive `local-maps/g1014.1706090787451.zip`. On a local JailBreak launch, the app stages the client map archive and extracts the server-side region data into `blockman-go-local-g1014` on first use.

`ScriptMain.lua` enables `JailBreakLocalMode`. Role selection uses default level-one data in memory, and DB/Redis persistence and rank requests are skipped. The local test profile initializes the GCube/gold wallet and handles shop purchases without a remote purchase API. The JailBreak cash refill is guarded by `JailBreakLocalMode`; these test balances are not a persistent or production economy.

## Direct UDP multiplayer

The native host listens on UDP port 19130. Direct host/join sends native RakNet traffic; Vercel does not relay UDP game packets. The optional UDP Port Changer requests a router/carrier mapping only when UPnP, PCP or NAT-PMP is supported. A successful mapping does not guarantee that the host is reachable.

## WebSocket prototype

`web-multiplayer/` relays JSON state messages between clients in a room, but it is not wired to the native RakNet game state and does not by itself synchronize avatars or game actions. It lacks production authentication, authorization, persistence and rate limiting; do not expose it publicly as-is.
