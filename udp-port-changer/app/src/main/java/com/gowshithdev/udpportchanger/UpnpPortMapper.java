package com.gowshithdev.udpportchanger;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.Charset;
import java.util.Enumeration;
import java.util.Locale;
import javax.xml.parsers.DocumentBuilderFactory;

/** Requests and removes a router UPnP IGD mapping. It never binds UDP 19130 locally. */
final class UpnpPortMapper {
    private static final int PORT = 19130;
    private static final String DESCRIPTION = "UDP Port Changer";
    private static final String SSDP_ADDRESS = "239.255.255.250";
    private static final int SSDP_PORT = 1900;
    private static final Charset UTF8 = Charset.forName("UTF-8");

    private UpnpPortMapper() { }

    static final class Result {
        final boolean success;
        final String message;

        Result(boolean success, String message) {
            this.success = success;
            this.message = message;
        }
    }

    static Result start(Context context) {
        return start(context, isMobileDataActive(context));
    }

    static Result start(Context context, boolean forceMobileData) {
        if (forceMobileData) {
            if (Build.VERSION.SDK_INT < 21) {
                return new Result(false, "Mobile port-control needs Android 5.0 or newer. Wi-Fi router forwarding still works on this device.");
            }
            return MobilePortControlMapper.start(context);
        }
        Result wifiResult = startWifi(context);
        if (wifiResult.success || Build.VERSION.SDK_INT < 21 || !isMobileNetworkConnected(context)) return wifiResult;
        Result mobileResult = MobilePortControlMapper.start(context);
        if (mobileResult.success) return mobileResult;
        return new Result(false, "Wi-Fi UPnP: " + wifiResult.message + " Mobile data: " + mobileResult.message);
    }

    private static Result startWifi(Context context) {
        WifiManager.MulticastLock lock = null;
        try {
            final String phoneIp = getWifiIpv4(context);
            if (phoneIp == null) {
                return new Result(false, "Connect this phone to Wi-Fi first. Mobile networks do not provide a router mapping the app can change.");
            }

            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                lock = wifi.createMulticastLock("udp-port-changer-ssdp");
                lock.setReferenceCounted(false);
                lock.acquire();
            }

            Gateway gateway = discoverGateway(findConnectedWifiNetwork(context));
            String existing = trySoap(gateway, "GetSpecificPortMappingEntry",
                    "<NewRemoteHost></NewRemoteHost><NewExternalPort>19130</NewExternalPort><NewProtocol>UDP</NewProtocol>");
            if (existing != null) {
                String mappedIp = elementText(existing, "NewInternalClient");
                String existingDescription = elementText(existing, "NewPortMappingDescription");
                if (phoneIp.equals(mappedIp)) {
                    if (DESCRIPTION.equals(existingDescription)) {
                        return new Result(true, "UDP 19130 is already mapped to this phone (" + phoneIp + "). Start the game server now.");
                    }
                    return new Result(true, "UDP 19130 already forwards to this phone. The existing router mapping was left unchanged.");
                }
                return new Result(false, "UDP 19130 is already mapped to another device (" + mappedIp + "). Nothing was changed.");
            }

            String body = "<NewRemoteHost></NewRemoteHost>"
                    + "<NewExternalPort>19130</NewExternalPort>"
                    + "<NewProtocol>UDP</NewProtocol>"
                    + "<NewInternalPort>19130</NewInternalPort>"
                    + "<NewInternalClient>" + phoneIp + "</NewInternalClient>"
                    + "<NewEnabled>1</NewEnabled>"
                    + "<NewPortMappingDescription>" + DESCRIPTION + "</NewPortMappingDescription>"
                    + "<NewLeaseDuration>0</NewLeaseDuration>";
            soap(gateway, "AddPortMapping", body);

            String publicIp = "";
            try {
                String response = soap(gateway, "GetExternalIPAddress", "");
                publicIp = elementText(response, "NewExternalIPAddress");
            } catch (Exception ignored) { }
            String endpoint = publicIp.length() > 0 ? publicIp + ":19130" : "UDP 19130";
            return new Result(true, "Router mapping started: " + endpoint + " → " + phoneIp + ":19130. Start Blockman GO's game server before friends connect.");
        } catch (Exception error) {
            return new Result(false, userMessage(error));
        } finally {
            if (lock != null && lock.isHeld()) lock.release();
        }
    }

    static Result stop(Context context) {
        boolean mobileActive = isMobileDataActive(context);
        if (Build.VERSION.SDK_INT >= 21
                && (MobilePortControlMapper.hasSavedMapping(context) || mobileActive)) {
            return MobilePortControlMapper.stop(context);
        }
        if (mobileActive) return new Result(false, "Mobile port-control needs Android 5.0 or newer.");
        WifiManager.MulticastLock lock = null;
        try {
            final String phoneIp = getWifiIpv4(context);
            if (phoneIp == null) {
                return new Result(false, "Connect to the same Wi-Fi router used for Start, then tap Off.");
            }
            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                lock = wifi.createMulticastLock("udp-port-changer-ssdp");
                lock.setReferenceCounted(false);
                lock.acquire();
            }
            Gateway gateway = discoverGateway(findConnectedWifiNetwork(context));
            String existing = trySoap(gateway, "GetSpecificPortMappingEntry",
                    "<NewRemoteHost></NewRemoteHost><NewExternalPort>19130</NewExternalPort><NewProtocol>UDP</NewProtocol>");
            if (existing == null) return new Result(true, "No UDP 19130 mapping was found on this router.");

            String mappedIp = elementText(existing, "NewInternalClient");
            String description = elementText(existing, "NewPortMappingDescription");
            if (!phoneIp.equals(mappedIp) || !DESCRIPTION.equals(description)) {
                return new Result(false, "This UDP 19130 mapping is not owned by UDP Port Changer. It was left unchanged.");
            }
            soap(gateway, "DeletePortMapping",
                    "<NewRemoteHost></NewRemoteHost><NewExternalPort>19130</NewExternalPort><NewProtocol>UDP</NewProtocol>");
            return new Result(true, "UDP 19130 mapping is Off. The router will no longer forward this port to this phone.");
        } catch (Exception error) {
            return new Result(false, userMessage(error));
        } finally {
            if (lock != null && lock.isHeld()) lock.release();
        }
    }

    private static boolean isMobileDataActive(Context context) {
        try {
            ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo active = connectivity == null ? null : connectivity.getActiveNetworkInfo();
            return active != null && active.isConnected() && active.getType() == ConnectivityManager.TYPE_MOBILE;
        } catch (Exception ignored) { return false; }
    }

    private static boolean isMobileNetworkConnected(Context context) {
        try {
            ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (connectivity == null) return false;
            if (Build.VERSION.SDK_INT >= 21) {
                android.net.Network[] networks = connectivity.getAllNetworks();
                for (android.net.Network network : networks) {
                    NetworkInfo info = connectivity.getNetworkInfo(network);
                    if (info != null && info.isConnected()
                            && info.getType() == ConnectivityManager.TYPE_MOBILE) return true;
                }
            }
            NetworkInfo active = connectivity.getActiveNetworkInfo();
            return active != null && active.isConnected()
                    && active.getType() == ConnectivityManager.TYPE_MOBILE;
        } catch (Exception ignored) { return false; }
    }

    private static android.net.Network findConnectedWifiNetwork(Context context) {
        if (Build.VERSION.SDK_INT < 21) return null;
        try {
            ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (connectivity == null) return null;
            android.net.Network[] networks = connectivity.getAllNetworks();
            for (android.net.Network network : networks) {
                NetworkInfo info = connectivity.getNetworkInfo(network);
                if (info != null && info.isConnected() && info.getType() == ConnectivityManager.TYPE_WIFI) return network;
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static String getWifiIpv4(Context context) {
        try {
            WifiManager wifi = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wifi != null) {
                WifiInfo info = wifi.getConnectionInfo();
                int ip = info == null ? 0 : info.getIpAddress();
                if (ip != 0) {
                    return String.format(Locale.US, "%d.%d.%d.%d",
                            ip & 0xff, (ip >> 8) & 0xff, (ip >> 16) & 0xff, (ip >> 24) & 0xff);
                }
            }
        } catch (Exception ignored) { }
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()
                        || !network.getName().toLowerCase(Locale.US).startsWith("wlan")) continue;
                Enumeration<InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) return address.getHostAddress();
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static Gateway discoverGateway(android.net.Network network) throws Exception {
        String request = "M-SEARCH * HTTP/1.1\r\n"
                + "HOST: 239.255.255.250:1900\r\n"
                + "MAN: \"ssdp:discover\"\r\n"
                + "MX: 2\r\n"
                + "ST: urn:schemas-upnp-org:device:InternetGatewayDevice:1\r\n\r\n";
        byte[] bytes = request.getBytes(UTF8);
        long deadline = System.currentTimeMillis() + 4500L;
        DatagramSocket socket = new DatagramSocket();
        try {
            if (Build.VERSION.SDK_INT >= 21 && network != null) network.bindSocket(socket);
            socket.setSoTimeout(400);
            InetAddress multicast = InetAddress.getByName(SSDP_ADDRESS);
            socket.send(new DatagramPacket(bytes, bytes.length, multicast, SSDP_PORT));
            while (System.currentTimeMillis() < deadline) {
                byte[] buffer = new byte[4096];
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                try {
                    socket.receive(packet);
                    String response = new String(packet.getData(), packet.getOffset(), packet.getLength(), UTF8);
                    String location = header(response, "location");
                    if (location != null) {
                        Gateway gateway = readGateway(location, network);
                        if (gateway != null) return gateway;
                    }
                } catch (java.net.SocketTimeoutException timeout) { }
            }
        } finally {
            socket.close();
        }
        throw new java.io.IOException("No UPnP router replied. Enable UPnP on the Wi-Fi router, or use a network that supports UPnP.");
    }

    private static Gateway readGateway(String location, android.net.Network network) throws Exception {
        URL descriptionUrl = new URL(location);
        HttpURLConnection connection = (HttpURLConnection) (Build.VERSION.SDK_INT >= 21 && network != null
                ? network.openConnection(descriptionUrl) : descriptionUrl.openConnection());
        connection.setConnectTimeout(2500);
        connection.setReadTimeout(2500);
        connection.setRequestMethod("GET");
        try {
            int code = connection.getResponseCode();
            if (code < 200 || code >= 300) return null;
            String xml = readAll(connection.getInputStream());
            Document doc = parseXml(xml);
            NodeList services = doc.getElementsByTagName("service");
            for (int i = 0; i < services.getLength(); i++) {
                Node node = services.item(i);
                String serviceType = childText(node, "serviceType");
                String control = childText(node, "controlURL");
                if (serviceType != null && control != null
                        && (serviceType.contains("WANIPConnection") || serviceType.contains("WANPPPConnection"))) {
                    return new Gateway(new URL(new URL(location), control).toString(), serviceType, network);
                }
            }
            return null;
        } finally {
            connection.disconnect();
        }
    }

    private static String trySoap(Gateway gateway, String action, String body) throws Exception {
        try {
            return soap(gateway, action, body);
        } catch (Exception error) {
            String message = error.getMessage() == null ? "" : error.getMessage();
            if (message.contains("714") || message.toLowerCase(Locale.US).contains("no such entry")) return null;
            throw error;
        }
    }

    private static String soap(Gateway gateway, String action, String body) throws Exception {
        String xml = "<?xml version=\"1.0\"?>"
                + "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
                + "<s:Body><u:" + action + " xmlns:u=\"" + gateway.serviceType + "\">"
                + body + "</u:" + action + "></s:Body></s:Envelope>";
        byte[] payload = xml.getBytes(UTF8);
        URL controlUrl = new URL(gateway.controlUrl);
        HttpURLConnection connection = (HttpURLConnection) (Build.VERSION.SDK_INT >= 21 && gateway.network != null
                ? gateway.network.openConnection(controlUrl) : controlUrl.openConnection());
        connection.setConnectTimeout(3000);
        connection.setReadTimeout(3000);
        connection.setRequestMethod("POST");
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"");
        connection.setRequestProperty("SOAPAction", "\"" + gateway.serviceType + "#" + action + "\"");
        connection.setFixedLengthStreamingMode(payload.length);
        try {
            OutputStream output = connection.getOutputStream();
            try { output.write(payload); } finally { output.close(); }
            int code = connection.getResponseCode();
            InputStream input = code >= 400 ? connection.getErrorStream() : connection.getInputStream();
            String response = input == null ? "" : readAllAndClose(input);
            if (code < 200 || code >= 300) {
                String description = elementText(response, "errorDescription");
                String errorCode = elementText(response, "errorCode");
                throw new java.io.IOException("Router rejected " + action + (errorCode.length() == 0 ? "" : " (UPnP " + errorCode + ")")
                        + (description.length() == 0 ? ". Check router UPnP settings." : ": " + description));
            }
            return response;
        } finally {
            connection.disconnect();
        }
    }

    private static String header(String response, String wanted) {
        String[] lines = response.split("\\r?\\n");
        for (String line : lines) {
            int colon = line.indexOf(':');
            if (colon > 0 && wanted.equalsIgnoreCase(line.substring(0, colon).trim())) {
                return line.substring(colon + 1).trim();
            }
        }
        return null;
    }

    private static String childText(Node parent, String name) {
        NodeList children = parent.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (name.equals(child.getNodeName())) return child.getTextContent().trim();
        }
        return null;
    }

    private static String elementText(String xml, String name) {
        if (xml == null || xml.length() == 0) return "";
        try {
            Document doc = parseXml(xml);
            NodeList nodes = doc.getElementsByTagName(name);
            return nodes.getLength() == 0 ? "" : nodes.item(0).getTextContent().trim();
        } catch (Exception ignored) { return ""; }
    }

    private static Document parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        factory.setExpandEntityReferences(false);
        try { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (Exception ignored) { }
        try { factory.setFeature("http://xml.org/sax/features/external-general-entities", false); } catch (Exception ignored) { }
        try { factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false); } catch (Exception ignored) { }
        return factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml.getBytes(UTF8)));
    }

    private static String readAll(InputStream input) throws Exception {
        try { return readAllAndClose(input); } finally { input.close(); }
    }

    private static String readAllAndClose(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        try {
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
        } finally { input.close(); }
        return new String(output.toByteArray(), UTF8);
    }

    private static String userMessage(Exception error) {
        String message = error.getMessage();
        if (message == null || message.length() == 0) return "Could not change the router mapping. Check Wi-Fi and UPnP settings.";
        return message;
    }

    private static final class Gateway {
        final String controlUrl;
        final String serviceType;
        final android.net.Network network;
        Gateway(String controlUrl, String serviceType, android.net.Network network) {
            this.controlUrl = controlUrl;
            this.serviceType = serviceType;
            this.network = network;
        }
    }
}
