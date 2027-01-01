# Integration status — January 1, 2027

## Android orientation

The launcher activity starts in forced portrait mode for loading, login/register, lobby, profile, and catalog screens. The native game initialization path explicitly switches the same activity to landscape. Returning from gameplay requests portrait before rebuilding the lobby. The manifest leaves orientation unspecified so it does not contradict those per-screen requests.

## Mahin API-2020 bundle

The supplied API-2020 ZIP includes JSON catalogs such as `allskin.json`, `Decoration.json`, `skin1.json`–`skin10.json`, and sign-in/event data. This repository now provides a scoped, read-only proxy at `/api/api2020/config/<filename>.json` and a searchable in-app catalog view using `allskin.json`.

Catalog metadata is not the same as a live wardrobe. The bundle does not contain authenticated purchase operations, persistent inventory write APIs, or the renderer hooks needed to equip catalog entries as 3D clothes. The current UI deliberately labels these remaining gaps rather than treating a catalog entry as an equipped item.

## JailBreak and economy

The current repository already contains the JailBreak Lua resources and GUI integration, the native toolbar wallet display labelled GCube, and the Android GCubes HUD/account integration. The JailBreak local-mode notes document that the local role-selection mode bypasses the original DB/Redis persistence and rank services. Those files remain in place; this integration does not replace them with a partial fork snapshot.

The public Zyro branch previously inspected did not provide the JailBreak Lua script tree needed to replace this repository's scripts. The uploaded engine ZIP is a project snapshot, not an additional complete Zyro source tree, so no claim is made that absent server/gameplay logic was imported from it.

## Verification notes

The API proxy restricts requests to the known API-2020 JSON files and GET requests only. A GitHub Actions Android build should be used to compile-check the Android change; successful compilation does not by itself prove the external Render service is reachable or that 3D wardrobe/economy flows work end-to-end.
