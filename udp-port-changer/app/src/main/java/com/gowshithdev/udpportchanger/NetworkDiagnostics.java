package com.gowshithdev.udpportchanger;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkInfo;
import android.os.Build;

import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;

/** Read-only network detection used to explain which paths Start can use. */
final class NetworkDiagnostics {
    private NetworkDiagnostics() { }

    static String describe(Context context) {
        try {
            ConnectivityManager connectivity = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (connectivity == null) return "Network detection unavailable.";

            Set<String> detected = new LinkedHashSet<String>();
            NetworkInfo active = connectivity.getActiveNetworkInfo();
            String activeName = "none";
            if (Build.VERSION.SDK_INT >= 21) {
                for (Network network : connectivity.getAllNetworks()) {
                    NetworkInfo info = connectivity.getNetworkInfo(network);
                    if (info == null || !info.isConnected()) continue;
                    addNetwork(detected, info);
                    if (active != null && info.getType() == active.getType()) activeName = shortName(info);
                }
            } else if (active != null && active.isConnected()) {
                addNetwork(detected, active);
                activeName = shortName(active);
            }

            if (detected.isEmpty()) return "Detected networks: none connected.";
            StringBuilder result = new StringBuilder("Detected: ");
            boolean first = true;
            for (String name : detected) {
                if (!first) result.append(" + ");
                result.append(name);
                first = false;
            }
            result.append(" · Android default: ").append(activeName).append('.');
            return result.toString();
        } catch (Exception error) {
            return "Network detection failed: " + (error.getMessage() == null ? "unknown error" : error.getMessage());
        }
    }

    private static void addNetwork(Set<String> detected, NetworkInfo info) {
        if (info.getType() == ConnectivityManager.TYPE_WIFI) detected.add("Wi-Fi connected");
        else if (info.getType() == ConnectivityManager.TYPE_MOBILE) detected.add("Mobile data " + mobileGeneration(info));
        else if (info.getTypeName() != null) detected.add(info.getTypeName());
    }

    private static String shortName(NetworkInfo info) {
        if (info.getType() == ConnectivityManager.TYPE_WIFI) return "Wi-Fi";
        if (info.getType() == ConnectivityManager.TYPE_MOBILE) return "mobile " + mobileGeneration(info);
        String name = info.getTypeName();
        return name == null ? "network" : name.toLowerCase(Locale.US);
    }

    private static String mobileGeneration(NetworkInfo info) {
        String subtype = info.getSubtypeName();
        String upper = subtype == null ? "" : subtype.toUpperCase(Locale.US);
        if (upper.contains("NR") || upper.contains("5G") || info.getSubtype() == 20) return "(5G) connected";
        if (upper.contains("LTE") || upper.contains("HSPA") || upper.contains("EVDO")
                || info.getSubtype() == 13 || info.getSubtype() == 19) return "(4G) connected";
        return "connected";
    }
}
