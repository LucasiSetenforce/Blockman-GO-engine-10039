# UDP Port Changer

Standalone Android utility for requesting a UDP `19130` mapping on the phone's active network.

- **Start** requests external UDP `19130` → this phone's UDP `19130` through UPnP on Wi-Fi, or PCP/NAT-PMP on mobile data when the carrier exposes a port-control gateway.
- Use the network selector to choose Wi-Fi first or Mobile data. Wi-Fi first automatically tries cellular port control if UPnP fails and 4G/5G is connected. Mobile data selection binds the request to the cellular network even when Wi-Fi is connected.
- The app detects Wi-Fi, mobile data, and Android's default route, refreshes the status when connectivity changes, and binds Wi-Fi UPnP discovery and router requests to the Wi-Fi network.
- The app detects Wi-Fi, mobile data, and Android's default route, refreshes the status when connectivity changes, and binds Wi-Fi UPnP discovery and router requests to the Wi-Fi network.
- **Off** removes the mapping only when it can confirm the mapping targets this phone and was created by UDP Port Changer.
- The app never binds UDP port `19130` locally, so it does not prevent Blockman GO from using that socket.

Only the player hosting a game needs to start this mapping; other players connect to that host. The Wi-Fi router must have UPnP enabled. On 4G/5G, the carrier must support and allow PCP or NAT-PMP; most cellular providers do not expose this, and carrier-grade NAT/firewalls cannot be changed by an Android app. Mobile port-control attempts require Android 5.0 or newer. The requested mobile mapping lease is 24 hours, but the carrier can shorten or reject it. A successful mapping request does not guarantee external reachability. The Blockman GO server must also be running on this phone. This is network port mapping, not a firewall bypass or a server/lobby.

## Build

Use the repository's legacy Android toolchain: JDK 8, Android SDK 26, Android Gradle Plugin 3.2.1, Gradle 4.10.2. Build with `gradle assembleRelease` from this folder. Sideload signing is supplied with `ANDROID_TEST_KEYSTORE` and `ANDROID_TEST_STORE_PASSWORD`; do not commit signing keys.
