package com.sandboxol.blockmango;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Read-only client for Mahin's API-2020 configuration/catalog files.
 *
 * The supplied API-2020 archive exposes JSON catalogs through /config/*.json.
 * It does not define a purchase/equip transaction API, so this client never
 * mutates accounts or spends currency.
 */
public final class Api2020Client {
    private static final int CONNECT_TIMEOUT_MS = 10000;
    private static final int READ_TIMEOUT_MS = 20000;
    private static final int MAX_RESPONSE_BYTES = 16 * 1024 * 1024;

    private static final List<String> CONFIG_NAMES = Collections.unmodifiableList(Arrays.asList(
            "allskin.json",
            "Decoration.json",
            "new-skin.json",
            "skin1.json",
            "skin2.json",
            "skin3.json",
            "skin4.json",
            "skin5.json",
            "skin6.json",
            "skin7.json",
            "skin8.json",
            "skin9.json",
            "skin10.json",
            "actions.json",
            "announcement.json",
            "blockmods-v1.json",
            "halloween-info.json",
            "halloween-reward.json",
            "halloween-task.json",
            "signin.json",
            "update.json"
    ));
    private static final Set<String> ALLOWED_CONFIGS =
            Collections.unmodifiableSet(new HashSet<String>(CONFIG_NAMES));

    private Api2020Client() {
    }

    public interface Callback {
        /** Called on a worker thread. Callers must dispatch UI work to the main thread. */
        void onSuccess(String filename, Object payload, int responseBytes);
        /** Called on a worker thread. */
        void onFailure(String filename, String message);
    }

    public static List<String> getConfigNames() {
        return CONFIG_NAMES;
    }

    public static void fetchConfig(final String filename, final Callback callback) {
        if (callback == null) return;
        if (filename == null || !ALLOWED_CONFIGS.contains(filename)) {
            callback.onFailure(filename == null ? "" : filename, "That API-2020 config is not on the allowlist.");
            return;
        }

        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                HttpURLConnection connection = null;
                try {
                    String configuredBase = BuildConfig.API2020_BASE_URL;
                    String base = configuredBase == null ? "" : configuredBase.trim();
                    while (base.endsWith("/")) {
                        base = base.substring(0, base.length() - 1);
                    }
                    if (!base.toLowerCase(java.util.Locale.US).startsWith("https://")
                            || base.length() <= "https://".length()) {
                        throw new IOException("API-2020 base URL is not configured. Set BMG_API2020_BASE_URL or -Papi2020BaseUrl.");
                    }

                    URL url = new URL(base + "/config/" + filename);
                    connection = (HttpURLConnection) url.openConnection();
                    connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                    connection.setReadTimeout(READ_TIMEOUT_MS);
                    connection.setRequestMethod("GET");
                    connection.setUseCaches(false);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("Accept", "application/json");
                    connection.setRequestProperty("Cache-Control", "no-store");

                    int status = connection.getResponseCode();
                    if (status < 200 || status >= 300) {
                        throw new IOException("API-2020 returned HTTP " + status + " for " + filename + ".");
                    }

                    int declaredLength = connection.getContentLength();
                    if (declaredLength > MAX_RESPONSE_BYTES) {
                        throw new IOException("The API-2020 response is larger than the client safety limit.");
                    }

                    InputStream input = connection.getInputStream();
                    byte[] bytes;
                    try {
                        bytes = readBounded(input, MAX_RESPONSE_BYTES);
                    } finally {
                        input.close();
                    }

                    String jsonText = new String(bytes, Charset.forName("UTF-8"));
                    Object payload;
                    try {
                        payload = new JSONTokener(jsonText).nextValue();
                    } catch (JSONException error) {
                        throw new IOException("The API-2020 response was not valid JSON.");
                    }
                    if (!(payload instanceof JSONObject) && !(payload instanceof JSONArray)) {
                        throw new IOException("The API-2020 response must be a JSON object or array.");
                    }
                    callback.onSuccess(filename, payload, bytes.length);
                } catch (Exception error) {
                    String message = error.getMessage();
                    if (message == null || message.trim().length() == 0) {
                        message = "Could not load the API-2020 catalog. Check the endpoint and internet connection.";
                    }
                    callback.onFailure(filename, message);
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
        }, "Api2020-" + filename.replaceAll("[^A-Za-z0-9_-]", "_"));
        worker.setDaemon(true);
        worker.start();
    }

    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        int total = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            total += read;
            if (total > limit) {
                throw new IOException("The API-2020 response exceeded the " + (limit / (1024 * 1024)) + " MB safety limit.");
            }
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }
}
