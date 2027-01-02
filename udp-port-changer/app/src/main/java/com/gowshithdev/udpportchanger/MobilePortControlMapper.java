package com.gowshithdev.udpportchanger;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkInfo;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.net.RouteInfo;
import android.os.Build;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/** Tries PCP first and NAT-PMP second on cellular networks that expose port control. */
final class MobilePortControlMapper {
    private static final int PORT = 19130;
    private static final int CONTROL_PORT = 5351;
    private static final int LEASE_SECONDS = 86400;
    private static final String PREFS = "mobile_port_mapping";
    private static final String KEY_MODE = "mode";
    private static final String KEY_GATEWAY = "gateway";
    private static final String KEY_LOCAL = "local";
    private static final String KEY_EXTERNAL_ADDRESS = "external_address";
    private static final String KEY_EXTERNAL_PORT = "external_port";
    private static final String KEY_NONCE = "nonce";

    private MobilePortControlMapper() { }

    static boolean hasSavedMapping(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(KEY_MODE);
    }

    static UpnpPortMapper.Result start(Context context) {
        NetworkPath path = null;
        try {
            path = findMobilePath(context);
            if (path == null) {
                return new UpnpPortMapper.Result(false,
                        "4G/5G is active, but Android did not expose a gateway that can accept port-control requests.");
            }

            SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            String nonceHex = preferences.getString(KEY_GATEWAY, "").equals(path.gateway.getHostAddress())
                    ? preferences.getString(KEY_NONCE, "") : "";
            byte[] nonce = nonceHex.length() == 24 ? fromHex(nonceHex) : newNonce();

            byte[] pcp = requestPcp(path, nonce, LEASE_SECONDS);
            if (pcp != null && pcp.length >= 60 && (pcp[0] & 0xff) == 2 && (pcp[1] & 0x7f) == 1) {
                int resultCode = pcp[3] & 0xff;
                if (resultCode != 0) {
                    return new UpnpPortMapper.Result(false,
                            "The mobile network's PCP gateway rejected UDP 19130 (PCP result " + resultCode + ").");
                }
                if (!sameBytes(nonce, slice(pcp, 24, 12))) {
                    return new UpnpPortMapper.Result(false, "The PCP gateway returned a mapping with an unexpected nonce.");
                }
                int internalPort = readU16(pcp, 40);
                int externalPort = readU16(pcp, 42);
                if (internalPort != PORT || externalPort == 0) {
                    return new UpnpPortMapper.Result(false, "The PCP gateway did not assign external UDP port 19130.");
                }
                String external = addressText(slice(pcp, 44, 16));
                save(preferences, "pcp", path, externalPort, external, nonce);
                return new UpnpPortMapper.Result(true, endpointMessage("PCP", external, externalPort, path.localAddress));
            }

            byte[] natPmp = requestNatPmp(path, PORT, PORT, LEASE_SECONDS);
            if (natPmp != null && natPmp.length >= 16 && (natPmp[0] & 0xff) == 0
                    && (natPmp[1] & 0xff) == 0x81) {
                int resultCode = readU16(natPmp, 2);
                if (resultCode != 0) {
                    return new UpnpPortMapper.Result(false,
                            "The mobile network's NAT-PMP gateway rejected UDP 19130 (result " + resultCode + ").");
                }
                int externalPort = readU16(natPmp, 10);
                if (externalPort == 0) {
                    return new UpnpPortMapper.Result(false, "The NAT-PMP gateway did not assign an external UDP port.");
                }
                String external = getNatPmpExternalAddress(path);
                save(preferences, "natpmp", path, externalPort, external, new byte[0]);
                return new UpnpPortMapper.Result(true, endpointMessage("NAT-PMP", external, externalPort, path.localAddress));
            }

            return new UpnpPortMapper.Result(false,
                    "This 4G/5G network did not answer PCP or NAT-PMP. Most carriers use carrier NAT and do not allow incoming UDP port forwarding, so an app cannot open 19130 on that network.");
        } catch (Exception error) {
            String detail = error.getMessage();
            return new UpnpPortMapper.Result(false,
                    "Could not request a mobile-network mapping. "
                            + (detail == null || detail.length() == 0 ? "Check mobile data and try again." : detail)
                            + " If the carrier uses CGNAT, it must provide PCP/NAT-PMP for inbound UDP to work.");
        } finally {
            if (path != null) path.release();
        }
    }

    static UpnpPortMapper.Result stop(Context context) {
        SharedPreferences preferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String mode = preferences.getString(KEY_MODE, "");
        if (mode.length() == 0) {
            return new UpnpPortMapper.Result(true, "No mobile-network UDP 19130 mapping is recorded by this app.");
        }
        NetworkPath path = null;
        try {
            path = findMobilePath(context);
            if (path == null) {
                return new UpnpPortMapper.Result(false, "Reconnect to the same 4G/5G network used for Start, then tap Off.");
            }
            String savedGateway = preferences.getString(KEY_GATEWAY, "");
            String savedLocal = preferences.getString(KEY_LOCAL, "");
            if (!savedGateway.equals(path.gateway.getHostAddress()) || !savedLocal.equals(path.localAddress.getHostAddress())) {
                return new UpnpPortMapper.Result(false,
                        "The active mobile network changed since Start. Reconnect to the original network to remove its mapping.");
            }
            int externalPort = preferences.getInt(KEY_EXTERNAL_PORT, PORT);
            if ("pcp".equals(mode)) {
                byte[] nonce = fromHex(preferences.getString(KEY_NONCE, ""));
                byte[] response = requestPcp(path, nonce, 0);
                if (response == null || response.length < 4 || (response[0] & 0xff) != 2
                        || (response[1] & 0x7f) != 1 || (response[3] & 0xff) != 0) {
                    return new UpnpPortMapper.Result(false, "The PCP gateway did not confirm that the mapping was removed.");
                }
            } else if ("natpmp".equals(mode)) {
                byte[] response = requestNatPmp(path, PORT, externalPort, 0);
                if (response == null || response.length < 4 || (response[0] & 0xff) != 0
                        || (response[1] & 0xff) != 0x81 || readU16(response, 2) != 0) {
                    return new UpnpPortMapper.Result(false, "The NAT-PMP gateway did not confirm that the mapping was removed.");
                }
            } else {
                return new UpnpPortMapper.Result(false, "Unknown saved mobile mapping type; its mapping was left unchanged.");
            }
            preferences.edit().clear().apply();
            return new UpnpPortMapper.Result(true, "Mobile-network UDP 19130 mapping is Off.");
        } catch (Exception error) {
            String detail = error.getMessage();
            return new UpnpPortMapper.Result(false, detail == null ? "Could not remove the mobile mapping." : detail);
        } finally {
            if (path != null) path.release();
        }
    }

    private static String endpointMessage(String protocol, String external, int externalPort, InetAddress local) {
        String shownExternal = external.length() == 0 ? "external address unavailable" : external;
        return protocol + " mapping accepted: " + shownExternal + ":" + externalPort
                + " → " + local.getHostAddress() + ":" + PORT
                + ". The carrier may still block inbound traffic; start Blockman GO's server and test from another network.";
    }

    private static void save(SharedPreferences preferences, String mode, NetworkPath path,
                             int externalPort, String external, byte[] nonce) {
        preferences.edit().putString(KEY_MODE, mode)
                .putString(KEY_GATEWAY, path.gateway.getHostAddress())
                .putString(KEY_LOCAL, path.localAddress.getHostAddress())
                .putString(KEY_EXTERNAL_ADDRESS, external)
                .putInt(KEY_EXTERNAL_PORT, externalPort)
                .putString(KEY_NONCE, toHex(nonce))
                .apply();
    }

    private static NetworkPath findMobilePath(Context context) throws Exception {
        ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
        if (connectivity == null) return null;
        if (Build.VERSION.SDK_INT < 21) return findLegacyMobilePath(connectivity);

        final ConnectivityManager manager = connectivity;
        final CountDownLatch available = new CountDownLatch(1);
        final AtomicReference<Network> selected = new AtomicReference<Network>();
        final ConnectivityManager.NetworkCallback callback = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(Network network) {
                selected.set(network);
                available.countDown();
            }
            @Override public void onUnavailable() { available.countDown(); }
        };
        NetworkRequest request = new NetworkRequest.Builder()
                .addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build();
        try {
            manager.requestNetwork(request, callback);
        } catch (SecurityException denied) {
            throw new IOException("Android denied the cellular network request. Update to this app version and allow network access.", denied);
        }
        boolean signalled;
        try {
            signalled = available.await(12, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            manager.unregisterNetworkCallback(callback);
            throw new IOException("Waiting for the cellular network was interrupted.", interrupted);
        }
        Network network = selected.get();
        if (!signalled || network == null) {
            manager.unregisterNetworkCallback(callback);
            return null;
        }
        LinkProperties properties = manager.getLinkProperties(network);
        String interfaceName = properties == null ? null : properties.getInterfaceName();

        InetAddress local = findLocalAddress(interfaceName);
        InetAddress gateway = findGateway(properties, interfaceName);
        if (local == null || gateway == null) {
            manager.unregisterNetworkCallback(callback);
            return null;
        }
        return new NetworkPath(network, interfaceName, local, gateway, manager, callback);
    }

    @SuppressWarnings("deprecation")
    private static NetworkPath findLegacyMobilePath(ConnectivityManager connectivity) throws Exception {
        NetworkInfo active = connectivity.getActiveNetworkInfo();
        if (active == null || !active.isConnected() || active.getType() != ConnectivityManager.TYPE_MOBILE) return null;
        return null;
    }

    private static InetAddress findLocalAddress(String interfaceName) throws Exception {
        if (interfaceName != null) {
            NetworkInterface network = NetworkInterface.getByName(interfaceName);
            InetAddress found = addressOn(network);
            if (found != null) return found;
        }
        Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
        while (interfaces != null && interfaces.hasMoreElements()) {
            NetworkInterface network = interfaces.nextElement();
            String name = network.getName().toLowerCase(Locale.US);
            if (!(name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("pdp")
                    || name.startsWith("wwan") || name.startsWith("v4-rmnet"))) continue;
            InetAddress found = addressOn(network);
            if (found != null) return found;
        }
        return null;
    }

    private static InetAddress addressOn(NetworkInterface network) throws Exception {
        if (network == null || !network.isUp() || network.isLoopback()) return null;
        Enumeration<InetAddress> addresses = network.getInetAddresses();
        while (addresses.hasMoreElements()) {
            InetAddress address = addresses.nextElement();
            if (!address.isLoopbackAddress() && !address.isLinkLocalAddress() && !address.isAnyLocalAddress()) return address;
        }
        return null;
    }

    private static InetAddress findGateway(LinkProperties properties, String interfaceName) throws Exception {
        InetAddress ipv4Gateway = null;
        if (properties != null) {
            List<RouteInfo> routes = properties.getRoutes();
            for (RouteInfo route : routes) {
                InetAddress destination = route.getDestination().getAddress();
                if (route.getDestination().getPrefixLength() != 0) continue;
                InetAddress gateway = route.getGateway();
                if (gateway == null || gateway.isAnyLocalAddress()) continue;
                if (gateway instanceof Inet4Address) return gateway;
                if (destination instanceof Inet6Address && ipv4Gateway == null) ipv4Gateway = gateway;
            }
            if (ipv4Gateway != null) return ipv4Gateway;
        }
        if (interfaceName != null) {
            BufferedReader reader = null;
            try {
                reader = new BufferedReader(new FileReader("/proc/net/route"));
                String line;
                while ((line = reader.readLine()) != null) {
                    String[] fields = line.trim().split("\\s+");
                    if (fields.length < 4 || !interfaceName.equals(fields[0]) || !"00000000".equals(fields[1])) continue;
                    long flags = Long.parseLong(fields[3], 16);
                    long gateway = Long.parseLong(fields[2], 16);
                    if ((flags & 2) == 0 || gateway == 0) continue;
                    byte[] bytes = new byte[] { (byte) gateway, (byte) (gateway >> 8), (byte) (gateway >> 16), (byte) (gateway >> 24) };
                    return InetAddress.getByAddress(bytes);
                }
            } catch (IOException ignored) {
            } finally {
                if (reader != null) try { reader.close(); } catch (IOException ignored) { }
            }
        }
        return null;
    }

    private static byte[] requestPcp(NetworkPath path, byte[] nonce, int lifetime) throws Exception {
        byte[] request = new byte[60];
        request[0] = 2;
        request[1] = 1;
        putU32(request, 4, lifetime);
        byte[] clientAddress = path.localAddress.getAddress();
        if (clientAddress.length == 4) {
            request[18] = (byte) 0xff;
            request[19] = (byte) 0xff;
            System.arraycopy(clientAddress, 0, request, 20, 4);
        } else {
            System.arraycopy(clientAddress, 0, request, 8, 16);
        }
        System.arraycopy(nonce, 0, request, 24, 12);
        request[36] = 17;
        putU16(request, 40, PORT);
        putU16(request, 42, PORT);
        return exchange(path, request);
    }

    private static byte[] requestNatPmp(NetworkPath path, int internalPort, int externalPort, int lifetime) throws Exception {
        byte[] request = new byte[12];
        request[0] = 0;
        request[1] = 1;
        putU16(request, 4, internalPort);
        putU16(request, 6, externalPort);
        putU32(request, 8, lifetime);
        return exchange(path, request);
    }

    private static String getNatPmpExternalAddress(NetworkPath path) {
        try {
            byte[] response = exchange(path, new byte[] { 0, 0 });
            if (response == null || response.length < 12 || (response[0] & 0xff) != 0 || (response[1] & 0xff) != 0x80
                    || readU16(response, 2) != 0) return "";
            return InetAddress.getByAddress(slice(response, 8, 4)).getHostAddress();
        } catch (Exception ignored) { return ""; }
    }

    private static byte[] exchange(NetworkPath path, byte[] payload) throws Exception {
        DatagramSocket socket = new DatagramSocket();
        try {
            if (Build.VERSION.SDK_INT >= 21 && path.network != null) path.network.bindSocket(socket);
            socket.setSoTimeout(1400);
            socket.send(new DatagramPacket(payload, payload.length, path.gateway, CONTROL_PORT));
            byte[] buffer = new byte[128];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            byte[] result = new byte[response.getLength()];
            System.arraycopy(response.getData(), response.getOffset(), result, 0, response.getLength());
            return result;
        } catch (java.net.SocketTimeoutException timeout) {
            return null;
        } finally {
            socket.close();
        }
    }

    private static byte[] newNonce() {
        byte[] nonce = new byte[12];
        new SecureRandom().nextBytes(nonce);
        return nonce;
    }

    private static int readU16(byte[] bytes, int offset) {
        return ((bytes[offset] & 0xff) << 8) | (bytes[offset + 1] & 0xff);
    }

    private static void putU16(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value >> 8);
        bytes[offset + 1] = (byte) value;
    }

    private static void putU32(byte[] bytes, int offset, int value) {
        bytes[offset] = (byte) (value >> 24);
        bytes[offset + 1] = (byte) (value >> 16);
        bytes[offset + 2] = (byte) (value >> 8);
        bytes[offset + 3] = (byte) value;
    }

    private static byte[] slice(byte[] bytes, int offset, int length) {
        byte[] out = new byte[length];
        System.arraycopy(bytes, offset, out, 0, length);
        return out;
    }

    private static boolean sameBytes(byte[] a, byte[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) return false;
        return true;
    }

    private static String addressText(byte[] bytes) {
        try {
            InetAddress address = InetAddress.getByAddress(bytes);
            if (address.isAnyLocalAddress()) return "";
            String text = address.getHostAddress();
            return address instanceof Inet6Address ? "[" + text + "]" : text;
        } catch (Exception ignored) { return ""; }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder text = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) text.append(String.format(Locale.US, "%02x", value & 0xff));
        return text.toString();
    }

    private static byte[] fromHex(String hex) {
        if (hex == null || (hex.length() & 1) != 0) return new byte[0];
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        return bytes;
    }

    private static final class NetworkPath {
        final Network network;
        final String interfaceName;
        final InetAddress localAddress;
        final InetAddress gateway;
        final ConnectivityManager connectivity;
        final ConnectivityManager.NetworkCallback callback;
        NetworkPath(Network network, String interfaceName, InetAddress localAddress, InetAddress gateway,
                    ConnectivityManager connectivity, ConnectivityManager.NetworkCallback callback) {
            this.network = network;
            this.interfaceName = interfaceName;
            this.localAddress = localAddress;
            this.gateway = gateway;
            this.connectivity = connectivity;
            this.callback = callback;
        }
        void release() {
            if (connectivity != null && callback != null) {
                try { connectivity.unregisterNetworkCallback(callback); } catch (Exception ignored) { }
            }
        }
    }
}
