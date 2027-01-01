# API-2020, JailBreak, wallet, and orientation integration

This branch integrates the supplied Mahin API-2020 JSON catalogs into the Android lobby, ports the JailBreak wallet HUD layout from the supplied source snapshot, and adds a checksum-verified path for a bundled native JailBreak map.

## API-2020 catalogs

The Android lobby's **Shop** entry opens a read-only browser for these API-2020 files:

- **config/Decoration.json**, **config/allskin.json**, **config/new-skin.json**
- **config/skin1.json** through **config/skin10.json**
- **config/actions.json**, **config/announcement.json**, **config/blockmods-v1.json**
- **config/halloween-info.json**, **config/halloween-reward.json**, **config/halloween-task.json**
- **config/signin.json**, **config/update.json**

The browser paginates large responses, shows supported item metadata, and loads optional catalog icons. It does not fake purchases or claim to equip an avatar.

The default upstream is **https://blockmango-api-2020-bl4n.onrender.com**. To override it at build time, set **BMG_API2020_BASE_URL** or pass the property:

    gradle assembleRelease -Papi2020BaseUrl=https://your-api.example

This repository also contains a Vercel rewrite for **/api2020/:path***. To use that proxy instead of the default upstream, set the build base URL to **https://YOUR-VERCEL-DEPLOYMENT/api2020**.

**Scope boundary:** the supplied API-2020 ZIP contains static JSON catalogs and proxy configuration, not purchase/equip endpoints or an avatar-model runtime. The catalog is therefore read-only until item-ownership, transaction, and avatar-rendering contracts are connected to trusted server-side code.

## Portrait lobby and landscape gameplay

- **AndroidManifest.xml** starts **EchoesActivity** in portrait.
- Loading, login/register, lobby, profile, multiplayer, and catalog screens explicitly request portrait.
- The Activity records whether gameplay is active; entering the native game requests landscape, and returning from the game restores portrait without finishing the Activity.
- The game-exit callback returns to the lobby on the Android UI thread, not from the GL thread.

## JailBreak map path

The map asset expected by the app is **app/src/main/assets/local-maps/g1014.1706090787451.zip**. During the minigame-import workflow, **tools/import-minigame-archives.py** recognizes a g1014 archive as the native map only if it includes **checksums.md5**, the expected root-level YAML set, and root-level Anvil region files. It stages that ZIP as an Android asset while also importing ordinary game package contents.

**NativeMapPreloader.prepareBundled(...)** then:
1. copies the packaged ZIP into the client map cache;
2. safely extracts it and validates **checksums.md5**;
3. stages the verified world under the native server's **g1014** directory;
4. normalizes region files if they are nested under **region/**.

If the imported archive set does not include that complete native map, the workflow reports a warning and the app cannot start the bundled local JailBreak map. It must not silently launch a generic world and label it JailBreak. A configured HTTP(S) native map URL can still use the existing **NativeMapPreloader.prepareAndStage(...)** flow.

The multiplayer screen also exposes direct host/join controls. These send native game traffic directly to a reachable host; Vercel hosts HTTP account/room APIs and does not relay RakNet UDP. Same-Wi-Fi access depends on the native server binding to a reachable interface, and internet access requires a reachable UDP endpoint. This path still needs real-device multiplayer verification.

## Wallet and economy display

In **gui_toolBar.cpp**, the existing server-backed wallet remains the source of currency values:

- the GCube display uses **Wallet::getDiamonds()**;
- the regular money panel is shown only in **g1014** JailBreak and uses **Wallet::getCurrency()**;
- the JailBreak money panel is placed next to the GCube panel to avoid overlap.

The display is not a client-side balance generator. The existing HTTP economy routes (**balance**, **transactions**, **spend**, **award**) require the configured account secret and persistent Redis environment. The API-2020 catalog does not specify a shop purchase endpoint, so catalog prices are not yet transactional purchases, and the HTTP wallet is not automatically synchronized with the native in-game wallet by this integration.

## Verification notes

Code has been committed to the integration branch. A successful CI build, emulator run, and real-device orientation/multiplayer test must be checked separately before calling the entire game flow verified.
