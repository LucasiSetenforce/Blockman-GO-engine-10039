package com.sandboxol.blockmango;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Browsable, read-only view over Mahin's API-2020 JSON catalogs.
 * Purchases and equipping are deliberately not exposed without server-side
 * transaction endpoints and native avatar/model mapping.
 */
public class Api2020CatalogActivity extends Activity {
    private static final int PAGE_SIZE = 60;
    private static final int MAX_ICON_BYTES = 2 * 1024 * 1024;
    private static final int MAX_ICON_DIMENSION = 96;

    private static final int COLOR_CREAM = Color.rgb(255, 232, 190);
    private static final int COLOR_GREEN = Color.rgb(43, 157, 111);
    private static final int COLOR_DARK = Color.rgb(105, 56, 22);
    private static final int COLOR_TEXT = Color.rgb(112, 77, 42);

    private static final LruCache<String, Bitmap> ICON_CACHE = new LruCache<String, Bitmap>(4 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap value) {
            return value == null ? 0 : value.getByteCount();
        }
    };

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private ExecutorService imageExecutor;
    private Spinner configSpinner;
    private Button reloadButton;
    private ProgressBar progress;
    private TextView status;
    private LinearLayout itemContainer;
    private LinearLayout pagination;
    private Button previousPageButton;
    private Button nextPageButton;
    private TextView pageIndicator;
    private JSONArray currentEntries;
    private Object currentPayload;
    private String currentFilename = "";
    private int currentResponseBytes = 0;
    private int currentPage = 0;
    private String lastRequestedConfig = "";
    private int requestGeneration = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        imageExecutor = Executors.newFixedThreadPool(3);
        buildScreen();
    }

    private void buildScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(12), dp(12), dp(12), dp(10));
        root.setBackgroundColor(COLOR_CREAM);

        TextView title = new TextView(this);
        title.setText("API-2020 Skins & Items");
        title.setTextColor(COLOR_DARK);
        title.setTextSize(23);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Mahin catalog · live JSON · read-only");
        subtitle.setTextColor(COLOR_TEXT);
        subtitle.setTextSize(13);
        subtitle.setPadding(0, dp(3), 0, dp(10));
        root.addView(subtitle);

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);

        configSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(
                this, android.R.layout.simple_spinner_item, Api2020Client.getConfigNames());
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        configSpinner.setAdapter(adapter);
        controls.addView(configSpinner, new LinearLayout.LayoutParams(0, dp(48), 1f));

        reloadButton = new Button(this);
        reloadButton.setText("Reload");
        styleButton(reloadButton);
        controls.addView(reloadButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)));
        root.addView(controls);

        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        progress.setVisibility(View.GONE);
        statusRow.addView(progress, new LinearLayout.LayoutParams(dp(24), dp(24)));

        status = new TextView(this);
        status.setText("Choose a catalog to load.");
        status.setTextColor(COLOR_TEXT);
        status.setTextSize(12);
        status.setPadding(dp(7), dp(7), dp(2), dp(7));
        statusRow.addView(status, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(statusRow);

        pagination = new LinearLayout(this);
        pagination.setOrientation(LinearLayout.HORIZONTAL);
        pagination.setGravity(Gravity.CENTER_VERTICAL);
        pagination.setVisibility(View.GONE);

        previousPageButton = new Button(this);
        previousPageButton.setText("‹ Prev");
        styleButton(previousPageButton);
        pagination.addView(previousPageButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));

        pageIndicator = new TextView(this);
        pageIndicator.setTextColor(COLOR_DARK);
        pageIndicator.setTextSize(12);
        pageIndicator.setGravity(Gravity.CENTER);
        pagination.addView(pageIndicator, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        nextPageButton = new Button(this);
        nextPageButton.setText("Next ›");
        styleButton(nextPageButton);
        pagination.addView(nextPageButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        root.addView(pagination);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        itemContainer = new LinearLayout(this);
        itemContainer.setOrientation(LinearLayout.VERTICAL);
        itemContainer.setPadding(0, dp(4), 0, dp(12));
        scroll.addView(itemContainer, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView disclaimer = new TextView(this);
        disclaimer.setText("Catalog data only. Purchases, inventory ownership, equipping, and 3D clothing are not enabled by these JSON files alone.");
        disclaimer.setTextColor(COLOR_TEXT);
        disclaimer.setTextSize(11);
        disclaimer.setPadding(dp(3), dp(7), dp(3), dp(3));
        root.addView(disclaimer);

        Button back = new Button(this);
        back.setText("‹  Back to lobby");
        styleButton(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                finish();
            }
        });
        root.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);

        previousPageButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                if (currentPage > 0) {
                    currentPage--;
                    renderCurrentPage();
                }
            }
        });
        nextPageButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                int pageCount = currentEntries == null ? 0
                        : (currentEntries.length() + PAGE_SIZE - 1) / PAGE_SIZE;
                if (currentPage + 1 < pageCount) {
                    currentPage++;
                    renderCurrentPage();
                }
            }
        });

        configSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                loadSelectedConfig(false);
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        reloadButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                loadSelectedConfig(true);
            }
        });
    }

    private void loadSelectedConfig(boolean force) {
        Object selected = configSpinner == null ? null : configSpinner.getSelectedItem();
        if (selected == null) return;
        final String filename = String.valueOf(selected);
        if (!force && filename.equals(lastRequestedConfig)) return;
        lastRequestedConfig = filename;
        final int generation = ++requestGeneration;

        currentEntries = null;
        currentPayload = null;
        currentPage = 0;
        pagination.setVisibility(View.GONE);
        itemContainer.removeAllViews();
        progress.setVisibility(View.VISIBLE);
        reloadButton.setEnabled(false);
        status.setText("Loading " + filename + " from API-2020…");

        Api2020Client.fetchConfig(filename, new Api2020Client.Callback() {
            @Override
            public void onSuccess(final String responseFilename, final Object payload, final int responseBytes) {
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || generation != requestGeneration) return;
                        progress.setVisibility(View.GONE);
                        reloadButton.setEnabled(true);
                        renderPayload(responseFilename, payload, responseBytes);
                    }
                });
            }

            @Override
            public void onFailure(final String responseFilename, final String message) {
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        if (isFinishing() || generation != requestGeneration) return;
                        progress.setVisibility(View.GONE);
                        reloadButton.setEnabled(true);
                        itemContainer.removeAllViews();
                        status.setText("Could not load " + responseFilename + ": " + message);
                        addInfoCard("API-2020 unavailable",
                                "Check the configured API-2020 base URL and whether the upstream service is awake.");
                    }
                });
            }
        });
    }

    private void renderPayload(String filename, Object payload, int responseBytes) {
        currentFilename = filename;
        currentPayload = payload;
        currentResponseBytes = responseBytes;
        currentPage = 0;
        if (payload instanceof JSONArray) {
            currentEntries = (JSONArray) payload;
        } else if (payload instanceof JSONObject) {
            currentEntries = findArray((JSONObject) payload, 0);
        } else {
            currentEntries = null;
        }
        renderCurrentPage();
    }

    private void renderCurrentPage() {
        itemContainer.removeAllViews();
        if (currentEntries == null) {
            pagination.setVisibility(View.GONE);
            if (currentPayload instanceof JSONObject) {
                JSONObject object = (JSONObject) currentPayload;
                status.setText(currentFilename + " loaded (" + formatBytes(currentResponseBytes)
                        + "); no catalog array was found.");
                addInfoCard("Configuration response", truncate(object.toString(), 5000));
            } else {
                status.setText("The API returned no browsable entries for " + currentFilename + ".");
                addInfoCard("No catalog entries", "This configuration is not a list of items.");
            }
            return;
        }

        int total = currentEntries.length();
        if (total == 0) {
            pagination.setVisibility(View.GONE);
            status.setText(currentFilename + " loaded (" + formatBytes(currentResponseBytes)
                    + "), but the catalog is empty.");
            addInfoCard("Empty catalog", "The API returned an empty list for " + currentFilename + ".");
            return;
        }

        int pageCount = (total + PAGE_SIZE - 1) / PAGE_SIZE;
        currentPage = Math.max(0, Math.min(currentPage, pageCount - 1));
        int start = currentPage * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, total);
        status.setText("Loaded " + total + " entries · " + formatBytes(currentResponseBytes));
        pagination.setVisibility(pageCount > 1 ? View.VISIBLE : View.GONE);
        pageIndicator.setText("Page " + (currentPage + 1) + "/" + pageCount
                + " · " + (start + 1) + "–" + end);
        previousPageButton.setEnabled(currentPage > 0);
        nextPageButton.setEnabled(currentPage + 1 < pageCount);

        for (int index = start; index < end; index++) {
            Object value = currentEntries.opt(index);
            if (value instanceof JSONObject) {
                addCatalogItem((JSONObject) value, index);
            } else {
                addInfoCard("Entry " + (index + 1),
                        value == null ? "null" : String.valueOf(value));
            }
        }
    }

    private JSONArray findArray(JSONObject root, int depth) {
        if (root == null || depth > 3) return null;
        String[] preferredKeys = new String[] {"data", "items", "content", "list", "skins", "decorations", "result"};
        for (String key : preferredKeys) {
            Object value = root.opt(key);
            if (value instanceof JSONArray) return (JSONArray) value;
            if (value instanceof JSONObject) {
                JSONArray nested = findArray((JSONObject) value, depth + 1);
                if (nested != null) return nested;
            }
        }
        java.util.Iterator<String> keys = root.keys();
        while (keys.hasNext()) {
            Object value = root.opt(keys.next());
            if (value instanceof JSONArray && ((JSONArray) value).length() > 0) {
                return (JSONArray) value;
            }
        }
        return null;
    }

    private void addCatalogItem(JSONObject item, int index) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(9), dp(8), dp(9), dp(8));
        card.setBackground(roundedBackground(Color.rgb(255, 247, 229), Color.rgb(232, 211, 180)));
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardParams.setMargins(0, 0, 0, dp(7));
        itemContainer.addView(card, cardParams);

        ImageView icon = new ImageView(this);
        icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        icon.setBackground(roundedBackground(Color.rgb(239, 223, 195), Color.TRANSPARENT));
        icon.setImageResource(android.R.drawable.ic_menu_gallery);
        LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(dp(66), dp(66));
        iconParams.setMargins(0, 0, dp(10), 0);
        card.addView(icon, iconParams);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        card.addView(details, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String label = firstText(item, new String[] {"name", "title", "actionName", "rewardName",
                "desc", "description", "resourceId", "itemid", "id"});
        if (label.length() == 0) label = "Catalog entry " + (index + 1);

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(COLOR_DARK);
        name.setTextSize(14);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        details.addView(name);

        StringBuilder metadata = new StringBuilder();
        appendField(metadata, "ID", firstText(item, new String[] {"id", "itemid"}));
        appendField(metadata, "Resource", firstText(item, new String[] {"resourceId", "itemid"}));
        appendField(metadata, "Type", firstText(item, new String[] {"typeId", "type"}));
        appendField(metadata, "Price", firstText(item, new String[] {"discountPrice", "price", "cost"}));
        appendField(metadata, "Currency", firstText(item, new String[] {"currency", "costCurrency"}));
        if (metadata.length() == 0) metadata.append(truncate(item.toString(), 220));

        TextView summary = new TextView(this);
        summary.setText(metadata.toString());
        summary.setTextColor(COLOR_TEXT);
        summary.setTextSize(11);
        details.addView(summary);

        String iconUrl = firstText(item, new String[] {"iconUrl", "iconurl", "imageUrl", "image", "icon"});
        if (iconUrl.length() > 0) loadIcon(iconUrl, icon);
    }

    private void loadIcon(final String iconUrl, final ImageView target) {
        final String normalized = iconUrl.trim();
        if (!(normalized.startsWith("https://") || normalized.startsWith("http://"))) return;
        target.setTag(normalized);
        Bitmap cached = ICON_CACHE.get(normalized);
        if (cached != null) {
            target.setImageBitmap(cached);
            return;
        }
        if (imageExecutor == null || imageExecutor.isShutdown()) return;
        try {
            imageExecutor.execute(new Runnable() {
                @Override public void run() {
                    HttpURLConnection connection = null;
                    Bitmap bitmap = null;
                    try {
                        URL url = new URL(normalized);
                        connection = (HttpURLConnection) url.openConnection();
                        connection.setConnectTimeout(6000);
                        connection.setReadTimeout(8000);
                        connection.setInstanceFollowRedirects(true);
                        connection.setRequestProperty("Accept", "image/*");
                        connection.setUseCaches(true);
                        int statusCode = connection.getResponseCode();
                        if (statusCode < 200 || statusCode >= 300) return;
                        int contentLength = connection.getContentLength();
                        if (contentLength > MAX_ICON_BYTES) return;
                        InputStream input = connection.getInputStream();
                        byte[] bytes;
                        try {
                            bytes = readIconBytes(input, MAX_ICON_BYTES);
                        } finally {
                            input.close();
                        }
                        if (bytes == null || bytes.length == 0) return;
                        BitmapFactory.Options bounds = new BitmapFactory.Options();
                        bounds.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds);
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return;
                        BitmapFactory.Options options = new BitmapFactory.Options();
                        options.inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, MAX_ICON_DIMENSION);
                        options.inPreferredConfig = Bitmap.Config.RGB_565;
                        bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
                        if (bitmap != null) ICON_CACHE.put(normalized, bitmap);
                    } catch (Exception ignored) {
                        // Icons are optional; never fail catalog rendering because an image host is unavailable.
                    } finally {
                        if (connection != null) connection.disconnect();
                    }
                    final Bitmap loaded = bitmap;
                    if (loaded != null) {
                        mainHandler.post(new Runnable() {
                            @Override public void run() {
                                Object tag = target.getTag();
                                if (normalized.equals(tag) && !isFinishing()) target.setImageBitmap(loaded);
                            }
                        });
                    }
                }
            });
        } catch (RuntimeException ignored) {
            // The Activity may be closing while queued icon requests are cancelled.
        }
    }

    private static byte[] readIconBytes(InputStream input, int limit) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int total = 0;
        int amount;
        while ((amount = input.read(buffer)) != -1) {
            total += amount;
            if (total > limit) return null;
            output.write(buffer, 0, amount);
        }
        return output.toByteArray();
    }

    private static int sampleSize(int width, int height, int targetSize) {
        int sample = 1;
        while (width / sample > targetSize * 2 || height / sample > targetSize * 2) {
            sample *= 2;
        }
        return Math.max(1, sample);
    }

    private void addInfoCard(String titleText, String bodyText) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setBackground(roundedBackground(Color.rgb(255, 247, 229), Color.rgb(232, 211, 180)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(0, 0, 0, dp(7));
        itemContainer.addView(card, params);

        TextView heading = new TextView(this);
        heading.setText(titleText);
        heading.setTextColor(COLOR_DARK);
        heading.setTextSize(14);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        card.addView(heading);

        TextView body = new TextView(this);
        body.setText(bodyText);
        body.setTextColor(COLOR_TEXT);
        body.setTextSize(12);
        card.addView(body);
    }

    private String firstText(JSONObject object, String[] keys) {
        for (String key : keys) {
            Object value = object.opt(key);
            if (value == null || value == JSONObject.NULL) continue;
            if (value instanceof JSONObject || value instanceof JSONArray) continue;
            String text = String.valueOf(value).trim();
            if (text.length() > 0 && !"null".equalsIgnoreCase(text)) return text;
        }
        return "";
    }

    private void appendField(StringBuilder target, String label, String value) {
        if (value == null || value.length() == 0) return;
        if (target.length() > 0) target.append("  ·  ");
        target.append(label).append(": ").append(value);
    }

    private String formatBytes(int bytes) {
        if (bytes >= 1024 * 1024) return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        if (bytes >= 1024) return String.format(java.util.Locale.US, "%.0f KB", bytes / 1024.0);
        return bytes + " B";
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) return value == null ? "" : value;
        return value.substring(0, maxLength) + "…";
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(10));
        if (strokeColor != Color.TRANSPARENT) drawable.setStroke(dp(1), strokeColor);
        return drawable;
    }

    private void styleButton(Button button) {
        button.setTextColor(Color.WHITE);
        button.setAllCaps(false);
        button.setTextSize(13);
        button.setBackground(roundedBackground(COLOR_GREEN, Color.TRANSPARENT));
    }

    @Override
    protected void onDestroy() {
        requestGeneration++;
        if (imageExecutor != null) imageExecutor.shutdownNow();
        super.onDestroy();
    }
}
