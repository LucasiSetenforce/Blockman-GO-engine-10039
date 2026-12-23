# BMG package audit

The supplied ZIP passed integrity validation and contains 21,589 entries.

- `assets/`: 16,824 files, about 740 MB uncompressed.
- `res/`: 4,064 files, about 14 MB uncompressed.
- `lib/arm64-v8a/`: 12 native `.so` libraries, about 79.5 MB uncompressed.
- Useful engine UI paths include `assets/resources/Media/GUI/UI/Main.json`, `LoadingPage.json`, and `Menu.json`.
- `assets/game_list.json` exists. No folder literally named `minigame` was found; presence of game scripts/resources does not prove all modes run offline.
- Discord paths identified: `assets/bm/discord_logo.png`, `res/mipmap-xhdpi-v4/ic_help_discord.png`, and `res/mipmap-xhdpi-v4/ic_share_discord.png`.

ARM64 libraries include `libBlockMan.so`, `libBlockManv2.so`, `libBlockManv3.so`, `libClothesPreview.so`, `libRongIMLib.so`, `libc++_shared.so`, `libfmod.so`, `libpush.so`, `libsqlite.so`, `libtencentloc.so`, `libtersafe2.so`, and `libtprt.so`.

Use `tools/import-bmg-packages.ps1` from the repository root with the ZIP path. It copies assets to the Android app assets folder, Android resources to `res/`, and native libraries to `libs/`, excluding any path containing `discord`. It only copies locally; it does not commit or publish the extracted files.

**Important:** this repository is public. Do not commit or publish proprietary assets/libraries extracted from a third-party game unless you have permission to redistribute them.