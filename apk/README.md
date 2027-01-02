# APK artifacts from Zyro's `codex/gcube-hud-jailbreak-local` branch

## Historical Blockman app builds (kept in the private source fork)

- [Blockman GO 0.2.16 — arm64-v8a release APK](https://github.com/LucasiSetenforce/Blockman-GO-engine-10039-private/blob/codex/gcube-hud-jailbreak-local/apk/BlockmanGO-0.2.16-arm64-v8a-Release-sideload.apk)
- [Blockman GO 0.2.17 — arm64-v8a release APK](https://github.com/LucasiSetenforce/Blockman-GO-engine-10039-private/blob/codex/gcube-hud-jailbreak-local/apk/BlockmanGO-0.2.17-arm64-v8a-Release-sideload.apk)

These two large prebuilt APKs are **not stored in this repository**; the GitHub connector cannot copy their 70 MB blobs directly into this repo. They are historical snapshots and do not contain this PR's final integration. For an APK matching the integrated source, use the Android Build workflow artifact linked from the current branch's Actions runs.

## UDP Port Changer — imported builds

- `UDP-Port-Changer-1.0-Release.apk`
- `UDP-Port-Changer-1.1-Release.apk`
- `UDP-Port-Changer-1.2-Release.apk`
- `UDP-Port-Changer-1.4-Release.apk`
- `UDP-Port-Changer-1.5-Release.apk` (newest included utility build)

The app source is in `udp-port-changer/`. It requests UPnP or PCP/NAT-PMP mappings where supported; it cannot bypass carrier-grade NAT or guarantee external reachability. Hosting still requires a running game server and a reachable UDP port.
