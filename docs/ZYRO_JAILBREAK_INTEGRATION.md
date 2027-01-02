# Zyro JailBreak, GCubes and Multiplayer integration

## Scope

This integration is restricted to JailBreak (g1014), its economy/native wallet display, direct UDP host/join support and the accompanying tools. BedWars, SkyBlock, their scripts/maps, and the menu/game orientation helpers are intentionally kept on the existing implementation.

## Wallet and JailBreak money

The GCube display is the native C++ toolbar reading Wallet::getDiamonds(), not a Java overlay. The local JailBreak profile can initialize diamonds/golds and complete shop purchases without a remote purchase API. The extra JailBreak cash refill is guarded by JailBreakLocalMode; it is a local testing convenience, not a production wallet or anti-cheat. Do not deploy the local test economy as a real-money service.

## Direct native multiplayer

Use Multiplayer → Direct JailBreak host / join · UDP. The host runs its native RakNet server on UDP port 19130. Players on the same Wi-Fi can enter the host's LAN address. Players on different networks need a real reachable network path; the app does not create one by itself. The UDP Port Changer requests a router/carrier port mapping when supported, but UPnP/PCP/NAT-PMP may be unavailable and a successful mapping does not prove that the server is reachable.

The host and joining device must use compatible native game builds and map data. This route is direct RakNet traffic; Vercel does not relay UDP game packets.

## WebSocket multiplayer prototype

web-multiplayer/ is the imported Express/WebSocket JSON-state relay. It lets clients join a room and exchange JSON state messages. It is not yet connected to the native Blockman RakNet client/server, so it does not, by itself, synchronize avatars, movement, inventory or game actions. Its current prototype has no authentication, authorization, persistence or rate limiting. Do not expose it on the public internet until those controls are implemented and it is connected to authoritative native game state. It requires a long-running Node.js service; it is not automatically a Vercel serverless WebSocket deployment.

## Build and verification

The Android Build workflow is the source of truth for the APK generated from this branch. A successful compile/install test is not a guarantee that multi-device UDP reachability, map gameplay, or WebSocket-to-native state synchronization works end-to-end.
