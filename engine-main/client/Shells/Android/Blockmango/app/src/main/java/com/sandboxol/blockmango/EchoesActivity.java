package com.sandboxol.blockmango;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Message;
import android.telephony.TelephonyManager;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.text.InputType;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.sandboxol.blockmango.EchoesHelper.EchoesHelperListener;

import org.apache.http.util.EncodingUtils;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.net.Inet4Address;
import java.net.NetworkInterface;
import java.util.Enumeration;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

public class EchoesActivity extends Activity implements EchoesHelperListener {
    private static final String TAG = "EchoesActivity";

    /**
     * inner version file. used to update resource online.
     */
    public final static String VERSION_FILE_NAME = "res.version";
    /**
     * the ASSERT file name in APK/assert/ folder.
     */
    public final static String ASSETS_NAME = "resources";
    /**
     * singleton reference.
     */
    public static EchoesActivity s_mainActivity;

    private EchoesGLSurfaceView mGLSurfaceView;
    private EchoesHandler mHandler;

    private TextView mTextView;
    private TextView mVersionTextView;
    private ImageView mImageView;
    private FrameLayout mFrameLayout;

    public int m_nTotalFileCount;
    public int m_nCopyedFileCount;
    //private String m_strRootPath;
    private String mResPath;
    public String m_PhoneType;

    EchoesRenderer mRenderer;
    private boolean mRegisterMode = false;
    private String mCurrentUsername = "Player";
    private boolean mReturningToMainMenu = false;
    private volatile String mActiveOnlineRoomId = "";


    public void toggleHideBar() {
        if (getWindow() == null || getWindow().getDecorView() == null) return;
        // The reference login screen keeps Android's green status/navigation bars visible.
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
        if (Build.VERSION.SDK_INT >= 21) {
            getWindow().setStatusBarColor(Color.rgb(43, 148, 112));
            getWindow().setNavigationBarColor(Color.rgb(43, 148, 112));
        }
    }

    // ===========================================================
    // Constructors
    // ===========================================================
    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        requestPortraitOrientation();
        toggleHideBar();
        getWindow().getDecorView().setOnSystemUiVisibilityChangeListener(new View.OnSystemUiVisibilityChangeListener() {
            @Override
            public void onSystemUiVisibilityChange(int visibility) {
                if ((visibility & View.SYSTEM_UI_FLAG_FULLSCREEN) == 0) {
                    toggleHideBar();
                }
            }
        });

        StartupTrace.attach(this);
        StartupTrace.mark("activity-onCreate-after-super");

        // Required launch order: loading splash -> login/register -> lobby.
        // The splash currently uses the bundled loading artwork; it does not
        // imply that the original online services are available.
        StartupTrace.mark("show-startup-loading-screen");
        showLoadingScreen();
    }

    /** Lock app screens to portrait; gameplay explicitly switches to landscape. */
    private void requestPortraitOrientation() {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
    }

    /** Called only when the native game view is about to be initialized. */
    private void requestGameplayLandscapeOrientation() {
        setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
    }

    private int dp(float value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private GradientDrawable roundedBackground(int color, int strokeColor) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(14));
        if (strokeColor != Color.TRANSPARENT) {
            drawable.setStroke(dp(1), strokeColor);
        }
        return drawable;
    }

    private void styleActionButton(Button button) {
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setTextSize(16);
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setPadding(dp(18), dp(12), dp(18), dp(12));
        button.setBackground(roundedBackground(Color.rgb(38, 166, 91), Color.TRANSPARENT));
    }

    private TextView makeHeading(String text, int size) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Color.rgb(28, 91, 62));
        view.setTextSize(size);
        view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }

    private void showLoadingScreen() {
        requestPortraitOrientation();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.rgb(255, 232, 190));

        ImageView splash = new ImageView(this);
        splash.setImageResource(R.drawable.loading);
        splash.setScaleType(ImageView.ScaleType.CENTER_CROP);
        root.addView(splash, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        TextView title = new TextView(this);
        title.setText("BlockMan GO");
        title.setTextColor(Color.rgb(75, 55, 24));
        title.setTextSize(27);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setGravity(Gravity.CENTER);
        title.setPadding(dp(16), dp(12), dp(16), dp(4));
        root.addView(title);

        TextView message = new TextView(this);
        message.setText("Loading resources...");
        message.setTextColor(Color.rgb(153, 119, 68));
        message.setTextSize(15);
        message.setGravity(Gravity.CENTER);
        root.addView(message);

        android.widget.ProgressBar progress = new android.widget.ProgressBar(this);
        progress.setIndeterminate(true);
        LinearLayout.LayoutParams progressParams = new LinearLayout.LayoutParams(dp(54), dp(54));
        progressParams.topMargin = dp(14);
        progressParams.bottomMargin = dp(26);
        root.addView(progress, progressParams);

        setContentView(root);
        new Handler().postDelayed(new Runnable() {
            @Override public void run() {
                if (!isFinishing()) {
                    StartupTrace.mark("startup-loading-screen-complete");
                    showAuthScreen();
                }
            }
        }, 1400);
    }

    private void showAuthScreen() {
        requestPortraitOrientation();
        final int cream = Color.rgb(255, 232, 190);
        final int green = Color.rgb(30, 196, 96);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setBackgroundColor(cream);

        ImageView hero = new ImageView(this);
        hero.setImageResource(R.drawable.loading);
        hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
        page.addView(hero, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(245)));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(false);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(28), dp(22), dp(28), dp(26));
        panel.setBackground(roundedBackground(cream, Color.TRANSPARENT));

        TextView heading = new TextView(this);
        heading.setText(mRegisterMode ? "Register" : "Log in");
        heading.setTextColor(Color.rgb(37, 91, 61));
        heading.setTextSize(25);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setGravity(Gravity.CENTER);
        heading.setPadding(0, 0, 0, dp(18));
        panel.addView(heading);

        TextView userLabel = new TextView(this);
        userLabel.setText("Please enter your username/ID");
        userLabel.setTextColor(Color.rgb(174, 139, 84));
        userLabel.setTextSize(14);
        panel.addView(userLabel);

        final EditText username = new EditText(this);
        username.setSingleLine(true);
        username.setHint("Username / ID");
        username.setTextColor(Color.rgb(100, 72, 34));
        username.setHintTextColor(Color.rgb(174, 139, 84));
        username.setTextSize(17);
        username.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        username.setPadding(dp(14), dp(8), dp(14), dp(8));
        username.setBackground(roundedBackground(Color.rgb(255, 237, 204), Color.rgb(177, 146, 97)));
        panel.addView(username, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(54)));

        TextView passwordLabel = new TextView(this);
        passwordLabel.setText("Password");
        passwordLabel.setTextColor(Color.rgb(0, 112, 82));
        passwordLabel.setTextSize(15);
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = dp(14);
        panel.addView(passwordLabel, labelParams);

        final EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setHint("Password");
        password.setTextColor(Color.rgb(100, 72, 34));
        password.setHintTextColor(Color.rgb(174, 139, 84));
        password.setTextSize(17);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        password.setPadding(dp(14), dp(8), dp(14), dp(8));
        password.setBackground(roundedBackground(Color.rgb(255, 237, 204), Color.rgb(64, 190, 125)));
        panel.addView(password, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        final EditText confirmPassword = new EditText(this);
        if (mRegisterMode) {
            confirmPassword.setSingleLine(true);
            confirmPassword.setHint("Confirm password");
            confirmPassword.setTextColor(Color.rgb(100, 72, 34));
            confirmPassword.setHintTextColor(Color.rgb(174, 139, 84));
            confirmPassword.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            confirmPassword.setPadding(dp(14), dp(8), dp(14), dp(8));
            confirmPassword.setBackground(roundedBackground(Color.rgb(255, 237, 204), Color.rgb(177, 146, 97)));
            LinearLayout.LayoutParams confirmParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(54));
            confirmParams.topMargin = dp(10);
            panel.addView(confirmPassword, confirmParams);
        }

        final TextView status = new TextView(this);
        status.setTextColor(Color.rgb(178, 76, 35));
        status.setTextSize(13);
        status.setPadding(0, dp(8), 0, dp(2));
        panel.addView(status);

        final Button primary = new Button(this);
        primary.setText(mRegisterMode ? "Create account" : "Log in");
        styleActionButton(primary);
        primary.setTextSize(18);
        primary.setBackground(roundedBackground(green, Color.TRANSPARENT));
        LinearLayout.LayoutParams primaryParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58));
        primaryParams.topMargin = dp(16);
        panel.addView(primary, primaryParams);
        primary.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                final boolean registerMode = mRegisterMode;
                final String submittedName = username.getText().toString().trim();
                final String submittedPassword = password.getText().toString();
                if (registerMode && !submittedPassword.equals(confirmPassword.getText().toString())) {
                    status.setText("Passwords do not match.");
                    return;
                }

                if (OnlineAccountClient.isConfigured()) {
                    primary.setEnabled(false);
                    status.setText("Connecting to the online account service...");
                    new Thread(new Runnable() {
                        @Override public void run() {
                            final OnlineAccountClient.AuthResult online =
                                    OnlineAccountClient.authenticate(registerMode, submittedName, submittedPassword);
                            runOnUiThread(new Runnable() {
                                @Override public void run() {
                                    if (isFinishing()) return;
                                    primary.setEnabled(true);
                                    if (online.success) {
                                        OnlineSessionStore.save(EchoesActivity.this, online);
                                        mCurrentUsername = online.username;
                                        StartupTrace.mark(registerMode ? "online-account-register-success" : "online-account-login-success");
                                        showMainMenu(online.username);
                                    } else {
                                        status.setText(online.message);
                                    }
                                }
                            });
                        }
                    }, "OnlineAccountAuth").start();
                    return;
                }

                OnlineSessionStore.clear(EchoesActivity.this);
                char[] secret = submittedPassword.toCharArray();
                LocalAccountStore.Result result;
                if (registerMode) {
                    result = LocalAccountStore.register(EchoesActivity.this, submittedName, secret);
                } else {
                    result = LocalAccountStore.login(EchoesActivity.this, submittedName, secret);
                }
                if (result.success) {
                    StartupTrace.mark(registerMode ? "local-account-register-success" : "local-account-login-success");
                    showMainMenu(result.username);
                } else {
                    status.setText(result.message);
                }
            }
        });

        LinearLayout links = new LinearLayout(this);
        links.setOrientation(LinearLayout.HORIZONTAL);
        links.setGravity(Gravity.CENTER_VERTICAL);
        links.setPadding(0, dp(14), 0, dp(8));
        TextView forgot = new TextView(this);
        forgot.setText("Forgot password");
        forgot.setTextColor(Color.rgb(30, 184, 116));
        forgot.setTextSize(15);
        forgot.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        links.addView(forgot, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        forgot.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                android.widget.Toast.makeText(EchoesActivity.this,
                        OnlineAccountClient.isConfigured()
                                ? "Password recovery has not been configured for the online service."
                                : "Password recovery is not available for local profiles.",
                        android.widget.Toast.LENGTH_LONG).show();
            }
        });
        TextView switchMode = new TextView(this);
        switchMode.setText(mRegisterMode ? "Log in" : "Register");
        switchMode.setTextColor(Color.rgb(30, 184, 116));
        switchMode.setTextSize(15);
        switchMode.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        links.addView(switchMode);
        switchMode.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                mRegisterMode = !mRegisterMode;
                showAuthScreen();
            }
        });
        panel.addView(links);

        TextView localNotice = new TextView(this);
        localNotice.setText(OnlineAccountClient.isConfigured()
                ? "Online API endpoint configured. Persistent accounts and GCubes also require the documented Vercel environment variables."
                : "Device-local profile only. Deploy the API, then build with -PstandaloneApiBaseUrl=https://YOUR-PROJECT.vercel.app.");
        localNotice.setTextColor(Color.rgb(153, 119, 68));
        localNotice.setTextSize(11);
        localNotice.setGravity(Gravity.CENTER);
        localNotice.setPadding(0, dp(10), 0, dp(10));
        panel.addView(localNotice);

        scroll.addView(panel);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(page);
    }

    private void showMainMenu(final String username) {
        requestPortraitOrientation();
        mCurrentUsername = username == null || username.length() == 0 ? "Player" : username;
        final int cream = Color.rgb(244, 202, 151);
        final int green = Color.rgb(43, 157, 111);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(cream);

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18), dp(16), dp(18), dp(14));
        header.setBackgroundColor(green);
        TextView title = makeHeading("BLOCKMAN", 25);
        title.setTextColor(Color.WHITE);
        title.setGravity(Gravity.CENTER);
        header.addView(title);
        TextView welcome = new TextView(this);
        welcome.setText("Welcome, " + mCurrentUsername);
        welcome.setTextColor(Color.WHITE);
        welcome.setTextSize(13);
        welcome.setGravity(Gravity.CENTER);
        header.addView(welcome);
        TextView walletSummary = new TextView(this);
        int cachedGcubes = OnlineSessionStore.getGcubes(this);
        walletSummary.setText(OnlineSessionStore.isOnline(this) && cachedGcubes >= 0
                ? "GCubes  ·  " + cachedGcubes
                : "GCubes  ·  online wallet not connected");
        walletSummary.setTextColor(Color.WHITE);
        walletSummary.setTextSize(13);
        walletSummary.setGravity(Gravity.CENTER);
        walletSummary.setPadding(0, dp(5), 0, 0);
        header.addView(walletSummary);
        root.addView(header);

        LinearLayout quick = new LinearLayout(this);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setGravity(Gravity.CENTER);
        quick.setPadding(dp(8), dp(12), dp(8), dp(12));
        quick.setBackground(roundedBackground(Color.rgb(38, 169, 119), Color.TRANSPARENT));
        String[] quickLabels = {"Games", "Events", "VIP", "More"};
        for (String label : quickLabels) {
            final String actionLabel = label;
            TextView item = new TextView(this);
            item.setText(label);
            item.setTextColor(Color.WHITE);
            item.setTextSize(15);
            item.setGravity(Gravity.CENTER);
            item.setPadding(dp(6), dp(12), dp(6), dp(12));
            item.setFocusable(true);
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    if ("Games".equals(actionLabel)) showMainMenu(mCurrentUsername);
                    else if ("Events".equals(actionLabel)) showFeatureScreen("Events", "No live events provider is configured in this standalone build yet.");
                    else if ("VIP".equals(actionLabel)) showFeatureScreen("VIP", "VIP purchases are disabled until server-validated store products are connected to the GCubes wallet.");
                    else showProfileScreen();
                }
            });
            quick.addView(item, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        LinearLayout.LayoutParams quickParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        quickParams.setMargins(dp(10), dp(10), dp(10), dp(8));
        root.addView(quick, quickParams);

        Button skinCatalogButton = new Button(this);
        skinCatalogButton.setText("Wardrobe · API-2020 skin catalog");
        styleActionButton(skinCatalogButton);
        LinearLayout.LayoutParams skinCatalogParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        skinCatalogParams.setMargins(dp(10), dp(2), dp(10), dp(8));
        root.addView(skinCatalogButton, skinCatalogParams);
        skinCatalogButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showSkinCatalogScreen(); }
        });

        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(4), dp(12), dp(18));

        TextView recent = makeHeading("◆ Recently played", 19);
        recent.setTextColor(Color.WHITE);
        recent.setBackground(roundedBackground(Color.rgb(166, 105, 57), Color.TRANSPARENT));
        recent.setPadding(dp(10), dp(7), dp(10), dp(7));
        content.addView(recent);

        addGameCard(content, "BedWars", "Lobby + Single + Two Player + 4v4v4v4 + 10v10",
                "BedWars", "g1046", true);
        addGameCard(content, "SkyBlock", "Island world · Mining Area linked as a related mode",
                "SkyBlock", "g1048", true);
        addGameCard(content, "Jail Break", "Prison roleplay · g1014 package",
                "Jail Break", "g1014", true);
        addGameCard(content, "Egg War", "Package not supplied in this upload",
                "Egg War", "", false);
        addGameCard(content, "Sky Royale", "Package not supplied in this upload",
                "Sky Royale", "", false);
        addGameCard(content, "Sky Block: Mining Area", "Related destination for SkyBlock",
                "SkyBlock", "g1049", true);

        TextView note = new TextView(this);
        note.setText("Local standalone build. Online matchmaking/account services are not connected. Game archives need runtime compatibility validation before a mode can be called playable.");
        note.setTextColor(Color.rgb(112, 77, 42));
        note.setTextSize(12);
        note.setPadding(dp(4), dp(12), dp(4), dp(8));
        content.addView(note);

        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setGravity(Gravity.CENTER);
        nav.setBackgroundColor(Color.rgb(110, 75, 52));
        final String[] navLabels = {"⌂", "▣", "⌕", "▤", "◈"};
        final String[] navNames = {"Home", "Games", "Discover", "Inventory", "Profile"};
        for (int i = 0; i < navLabels.length; i++) {
            final int destination = i;
            TextView item = new TextView(this);
            item.setText(navLabels[i] + "\n" + navNames[i]);
            item.setTextSize(13);
            item.setTextColor(Color.rgb(174, 218, 66));
            item.setGravity(Gravity.CENTER);
            item.setContentDescription(navNames[i]);
            item.setFocusable(true);
            item.setClickable(true);
            item.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    if (destination == 0 || destination == 1) showMainMenu(mCurrentUsername);
                    else if (destination == 2) showMultiplayerScreen();
                    else if (destination == 3) showFeatureScreen("Inventory", "The world inventory is native-game state. Cloud inventory persistence has not yet been connected to this screen.");
                    else showProfileScreen();
                }
            });
            nav.addView(item, new LinearLayout.LayoutParams(0, dp(58), 1f));
        }
        root.addView(nav);
        setContentView(root);
    }


    /**
     * Read-only browser for the API-2020 catalog supplied with the integration ZIP.
     * This displays catalog metadata; it does not pretend to purchase or equip clothes.
     */
    private void showSkinCatalogScreen() {
        requestPortraitOrientation();

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(14), dp(12), dp(14), dp(12));
        root.setBackgroundColor(Color.rgb(244, 202, 151));

        Button back = new Button(this);
        back.setText("‹  Back to lobby");
        styleActionButton(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMainMenu(mCurrentUsername); }
        });
        root.addView(back);

        TextView heading = makeHeading("API-2020 Skin Catalog", 23);
        heading.setTextColor(Color.rgb(105, 56, 22));
        heading.setPadding(0, dp(12), 0, dp(4));
        root.addView(heading);

        TextView note = new TextView(this);
        note.setText("Catalog metadata from Mahin's API-2020 data. Purchases, inventory writes and equipping 3D clothes still require working authenticated backend endpoints and renderer hooks.");
        note.setTextColor(Color.rgb(112, 77, 42));
        note.setTextSize(12);
        note.setPadding(0, 0, 0, dp(8));
        root.addView(note);

        final EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Search name or resourceId");
        search.setTextColor(Color.rgb(100, 72, 34));
        search.setHintTextColor(Color.rgb(174, 139, 84));
        search.setPadding(dp(12), dp(7), dp(12), dp(7));
        search.setBackground(roundedBackground(Color.rgb(255, 237, 204), Color.rgb(177, 146, 97)));
        root.addView(search, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));

        final TextView status = new TextView(this);
        status.setText("Loading the API-2020 catalog...");
        status.setTextColor(Color.rgb(105, 56, 22));
        status.setTextSize(12);
        status.setPadding(0, dp(8), 0, dp(6));
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        final LinearLayout itemList = new LinearLayout(this);
        itemList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(itemList);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);

        final java.util.ArrayList<JSONObject> items = new java.util.ArrayList<JSONObject>();
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence value, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence value, int start, int before, int count) {
                renderSkinCatalogItems(items, value == null ? "" : value.toString(), itemList, status);
            }
            @Override public void afterTextChanged(android.text.Editable value) { }
        });

        final String baseUrl;
        String configuredBase = BuildConfig.STANDALONE_API_BASE_URL;
        if (configuredBase == null || !configuredBase.trim().toLowerCase(java.util.Locale.US).startsWith("https://")) {
            configuredBase = "https://blockman-go-engine-10039.vercel.app";
        }
        baseUrl = configuredBase.trim().replaceAll("/+$", "");
        final String endpoint = baseUrl + "/api/api2020/config/allskin.json";

        new Thread(new Runnable() {
            @Override public void run() {
                java.net.HttpURLConnection connection = null;
                try {
                    connection = (java.net.HttpURLConnection) new java.net.URL(endpoint).openConnection();
                    connection.setRequestMethod("GET");
                    connection.setConnectTimeout(15000);
                    connection.setReadTimeout(20000);
                    connection.setRequestProperty("Accept", "application/json");
                    int responseCode = connection.getResponseCode();
                    if (responseCode < 200 || responseCode >= 300) {
                        throw new java.io.IOException("API-2020 HTTP " + responseCode);
                    }

                    java.io.BufferedReader reader = new java.io.BufferedReader(
                            new java.io.InputStreamReader(connection.getInputStream(), "UTF-8"));
                    StringBuilder payloadText = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        payloadText.append(line);
                        if (payloadText.length() > 12 * 1024 * 1024) {
                            throw new java.io.IOException("Catalog response is too large.");
                        }
                    }
                    reader.close();

                    JSONObject payload = new JSONObject(payloadText.toString());
                    org.json.JSONArray data = payload.optJSONArray("data");
                    if (data == null) throw new org.json.JSONException("Missing data array.");

                    final java.util.ArrayList<JSONObject> loaded = new java.util.ArrayList<JSONObject>();
                    for (int i = 0; i < data.length(); i++) {
                        JSONObject item = data.optJSONObject(i);
                        if (item != null) loaded.add(item);
                    }

                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing()) return;
                            items.clear();
                            items.addAll(loaded);
                            renderSkinCatalogItems(items, search.getText().toString(), itemList, status);
                        }
                    });
                } catch (Exception error) {
                    runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (isFinishing()) return;
                            status.setText("Catalog unavailable. Check the Vercel deployment and the API-2020 upstream.");
                        }
                    });
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
        }, "Api2020SkinCatalog").start();
    }

    private void renderSkinCatalogItems(java.util.ArrayList<JSONObject> items, String query,
                                        LinearLayout container, TextView status) {
        if (items.isEmpty()) return;
        container.removeAllViews();
        String normalizedQuery = query == null ? "" : query.trim().toLowerCase(java.util.Locale.US);
        int matches = 0;
        int shown = 0;

        for (JSONObject item : items) {
            String name = item.optString("name", "Unnamed item");
            String resourceId = item.optString("resourceId", "");
            String searchable = (name + " " + resourceId).toLowerCase(java.util.Locale.US);
            if (normalizedQuery.length() > 0 && !searchable.contains(normalizedQuery)) continue;

            matches++;
            if (shown >= 60) continue;

            String price = item.optString("price", "0");
            String currency = item.optString("currency", "");
            String id = item.optString("id", "?");
            TextView row = new TextView(this);
            row.setText(name + "\n" + (resourceId.length() == 0 ? "Resource ID unavailable" : resourceId)
                    + "  ·  ID " + id + "  ·  " + price
                    + (currency.length() == 0 ? "" : " " + currency));
            row.setTextColor(Color.rgb(92, 63, 31));
            row.setTextSize(13);
            row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(roundedBackground(Color.rgb(255, 232, 190), Color.rgb(210, 170, 114)));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            params.topMargin = dp(6);
            container.addView(row, params);
            shown++;
        }

        status.setText("API-2020 catalog · " + items.size() + " items · " + matches
                + " matches · showing " + shown + (matches > shown ? " (first 60)" : ""));
    }


    private void showMapUrlDialog(final String gameType, String label) {
        requestPortraitOrientation();
        final EditText urlInput = new EditText(this);
        urlInput.setSingleLine(true);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setHint("https://host.example/map.zip");
        urlInput.setText(MapUrlStore.get(this, gameType));
        urlInput.setSelection(urlInput.getText().length());
        new android.app.AlertDialog.Builder(this)
                .setTitle("Native map URL · " + gameType)
                .setMessage("Use a Blockman-native map ZIP with the engine's expected layout and checksums.md5. A minigame script/resource ZIP is not automatically a world map. Clear the field to remove this URL.")
                .setView(urlInput)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Clear", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        MapUrlStore.save(EchoesActivity.this, gameType, "");
                        android.widget.Toast.makeText(EchoesActivity.this, "Map URL cleared.", android.widget.Toast.LENGTH_SHORT).show();
                    }
                })
                .setPositiveButton("Save URL", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        String error = MapUrlStore.save(EchoesActivity.this, gameType, urlInput.getText().toString());
                        if (error != null) {
                            android.widget.Toast.makeText(EchoesActivity.this, error, android.widget.Toast.LENGTH_LONG).show();
                            return;
                        }
                        android.widget.Toast.makeText(EchoesActivity.this,
                                "Map URL saved. It will be passed to the native client when this mode starts.",
                                android.widget.Toast.LENGTH_LONG).show();
                    }
                }).show();
    }


    private boolean hasOnlineLobbySession() {
        return OnlineAccountClient.isConfigured()
                && OnlineSessionStore.isOnline(this)
                && OnlineSessionStore.getToken(this).length() > 0;
    }

    private long numericOnlineUserId() {
        String userId = OnlineSessionStore.getUserId(this);
        if (userId != null && userId.length() >= 16) {
            try {
                long value = new java.math.BigInteger(userId.substring(userId.length() - 16), 16).longValue()
                        & Long.MAX_VALUE;
                if (value > 0L) return value;
            } catch (RuntimeException ignored) {
                // Use a nonzero stable fallback when an older session uses a different ID format.
            }
        }
        long fallback = Math.abs((long) OnlineSessionStore.getUsername(this).hashCode()) + 1L;
        return fallback > 0L ? fallback : 1L;
    }

    private void showMultiplayerScreen() {
        requestPortraitOrientation();
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(16));
        root.setBackgroundColor(Color.rgb(244, 202, 151));

        TextView heading = makeHeading("Multiplayer", 25);
        heading.setTextColor(Color.rgb(105, 56, 22));
        root.addView(heading);

        TextView details = new TextView(this);
        details.setText("Accounts and room listings use the configured Vercel API. Real shared gameplay connects directly to a native RakNet server; Vercel does not relay game packets. A room without a configured server is only a saved lobby record.");
        details.setTextColor(Color.rgb(112, 77, 42));
        details.setTextSize(13);
        details.setPadding(0, dp(8), 0, dp(8));
        root.addView(details);

        Button directJailBreak = new Button(this);
        directJailBreak.setText("Direct JailBreak host / join · UDP");
        styleActionButton(directJailBreak);
        directJailBreak.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                showDirectJailBreakMultiplayerScreen();
            }
        });
        root.addView(directJailBreak, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));


        final TextView status = new TextView(this);
        status.setTextColor(Color.rgb(105, 56, 22));
        status.setTextSize(14);
        status.setText(hasOnlineLobbySession()
                ? "Ready to load authenticated rooms."
                : "Sign in with an online account and configure the HTTPS API URL to use online rooms.");
        root.addView(status);

        LinearLayout createModes = new LinearLayout(this);
        createModes.setOrientation(LinearLayout.VERTICAL);
        createModes.setPadding(0, dp(10), 0, dp(10));
        root.addView(createModes);

        final LinearLayout roomList = new LinearLayout(this);
        roomList.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(roomList);
        LinearLayout.LayoutParams scrollParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f);
        root.addView(scroll, scrollParams);

        String[] modeNames = {"BedWars lobby", "SkyBlock", "Jail Break", "Local world"};
        String[] modeIds = {"g1046", "g1048", "g1014", "g_local"};
        for (int i = 0; i < modeIds.length; i++) {
            final String gameType = modeIds[i];
            Button create = new Button(this);
            create.setText("Create room · " + modeNames[i]);
            styleActionButton(create);
            create.setEnabled(hasOnlineLobbySession());
            LinearLayout.LayoutParams createParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            createParams.bottomMargin = dp(4);
            createModes.addView(create, createParams);
            create.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    createOnlineRoom(gameType, status, roomList);
                }
            });
        }

        Button refresh = new Button(this);
        refresh.setText("Refresh room list");
        styleActionButton(refresh);
        refresh.setEnabled(hasOnlineLobbySession());
        root.addView(refresh, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { refreshOnlineRooms(status, roomList); }
        });

        Button back = new Button(this);
        back.setText("Back to main menu");
        styleActionButton(back);
        root.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMainMenu(mCurrentUsername); }
        });

        setContentView(root);
        if (hasOnlineLobbySession()) refreshOnlineRooms(status, roomList);
    }

    /** Direct JailBreak hosting is separate from the authenticated online-room API. */
    private void showDirectJailBreakMultiplayerScreen() {
        requestPortraitOrientation();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(18));
        root.setBackgroundColor(Color.rgb(244, 202, 151));

        Button back = new Button(this);
        back.setText("‹  Back to multiplayer");
        styleActionButton(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMultiplayerScreen(); }
        });
        root.addView(back);

        TextView heading = makeHeading("JailBreak · Direct UDP", 23);
        heading.setTextColor(Color.rgb(105, 56, 22));
        heading.setPadding(0, dp(14), 0, dp(8));
        root.addView(heading);

        TextView help = new TextView(this);
        help.setText("Host runs JailBreak on this phone using UDP/RakNet port 19130. Friends on the same Wi-Fi enter the host's local IP. For different networks, both devices need a reachable network path (for example the same Tailscale network); a UDP port-mapping tool may help only when the router/carrier supports it. Keep the host game open while friends connect.");
        help.setTextColor(Color.rgb(112, 77, 42));
        help.setTextSize(14);
        help.setPadding(0, 0, 0, dp(14));
        root.addView(help);

        Button host = new Button(this);
        host.setText("Host JailBreak on this phone");
        styleActionButton(host);
        root.addView(host);
        host.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { startJailBreakHost(); }
        });

        Button join = new Button(this);
        join.setText("Join a host by IP and port");
        styleActionButton(join);
        LinearLayout.LayoutParams joinParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        joinParams.topMargin = dp(8);
        root.addView(join, joinParams);
        join.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showJoinAddressDialog(); }
        });

        setContentView(root);
    }

    private void startJailBreakHost() {
        final String tailscaleAddress = getTailscaleIpv4Address();
        final String localAddress = getLocalIpv4Address();
        final String primaryAddress = tailscaleAddress != null ? tailscaleAddress : localAddress;
        StringBuilder instructions = new StringBuilder();
        if (localAddress != null) {
            instructions.append("Same Wi-Fi — share this address:\\n")
                    .append(localAddress).append(":19130\\n\\n");
        }
        if (tailscaleAddress != null) {
            instructions.append("Different networks on the same Tailscale network — share this address:\\n")
                    .append(tailscaleAddress).append(":19130\\n\\n");
        } else {
            instructions.append("Tailscale is not connected. For different networks, configure a reachable UDP path first.\\n\\n");
        }
        if (primaryAddress == null) {
            instructions.append("No usable network address was detected; check this phone's network connection.\\n");
        } else {
            instructions.append("The app will copy ").append(primaryAddress)
                    .append(":19130 to the clipboard. Keep this game open for players to join.");
        }
        new android.app.AlertDialog.Builder(this)
                .setTitle("Host JailBreak")
                .setMessage(instructions.toString())
                .setNegativeButton("Back", null)
                .setPositiveButton("Copy address and host", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        if (primaryAddress != null) {
                            android.content.ClipboardManager clipboard =
                                    (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                                        "Blockman JailBreak host", primaryAddress + ":19130"));
                            }
                        }
                        EchoesGLSurfaceView.setSelectedLocalGame("g1014", "g1014", "", mCurrentUsername);
                        EchoesGLSurfaceView.setDirectServerAddress("");
                                        requestGameplayLandscapeOrientation();
                        StartupTrace.mark("multiplayer-host-jailbreak");
                        startGameInitialization();
                    }
                })
                .show();
    }

    private void showJoinAddressDialog() {
        final EditText address = new EditText(this);
        address.setSingleLine(true);
        address.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        address.setHint("192.168.1.20:19130 or 100.x.x.x:19130");
        new android.app.AlertDialog.Builder(this)
                .setTitle("Join JailBreak")
                .setMessage("Enter the host's reachable IPv4 address or hostname and optional UDP port. The default port is 19130. A room code or WebSocket URL is not a native RakNet endpoint.")
                .setView(address)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Join", new android.content.DialogInterface.OnClickListener() {
                    @Override public void onClick(android.content.DialogInterface dialog, int which) {
                        joinJailBreakHost(address.getText().toString());
                    }
                })
                .show();
    }

    private void joinJailBreakHost(String value) {
        String address = value == null ? "" : value.trim();
        if (address.length() == 0 || address.contains("/") || address.contains(" ")) {
            android.widget.Toast.makeText(this, "Enter a host IP or hostname.", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String host = address;
        int port = 19130;
        int colon = address.lastIndexOf(':');
        if (colon >= 0) {
            if (colon == 0 || colon == address.length() - 1 || address.indexOf(':') != colon) {
                android.widget.Toast.makeText(this, "Use IPv4/hostname:port, for example 100.65.2.10:19130.", android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            host = address.substring(0, colon).trim();
            try {
                port = Integer.parseInt(address.substring(colon + 1).trim());
            } catch (NumberFormatException error) {
                port = -1;
            }
        }
        if (!host.matches("[A-Za-z0-9.-]{1,253}") || port < 1 || port > 65535) {
            android.widget.Toast.makeText(this, "Enter a valid host and UDP port.", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        EchoesGLSurfaceView.setSelectedLocalGame("g1014", "g1014", "", mCurrentUsername);
        EchoesGLSurfaceView.setDirectServerAddress(host + ":" + port);
        requestGameplayLandscapeOrientation();
        StartupTrace.mark("multiplayer-join-jailbreak");
        startGameInitialization();
    }

    private String getLocalIpv4Address() {
        String fallback = null;
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                Enumeration<java.net.InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    java.net.InetAddress address = addresses.nextElement();
                    if (address instanceof Inet4Address && !address.isLoopbackAddress()) {
                        if (network.getName().toLowerCase(java.util.Locale.US).startsWith("wlan")) {
                            return address.getHostAddress();
                        }
                        if (fallback == null) fallback = address.getHostAddress();
                    }
                }
            }
        } catch (Exception error) {
            Log.w(TAG, "Could not determine the local Wi-Fi address", error);
        }
        return fallback;
    }

    /** Returns the phone's Tailscale CGNAT IPv4 address, if the VPN is connected. */
    private String getTailscaleIpv4Address() {
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface network = interfaces.nextElement();
                if (!network.isUp() || network.isLoopback()) continue;
                String interfaceName = network.getName() == null
                        ? "" : network.getName().toLowerCase(java.util.Locale.US);
                // Cellular providers also use 100.64.0.0/10 (CGNAT). Only
                // consider an apparent VPN/Tailscale interface to avoid
                // showing the mobile carrier's non-routable address as a host.
                if (!interfaceName.contains("tailscale") && !interfaceName.startsWith("tun")) continue;
                Enumeration<java.net.InetAddress> addresses = network.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    java.net.InetAddress address = addresses.nextElement();
                    if (!(address instanceof Inet4Address) || address.isLoopbackAddress()) continue;
                    byte[] bytes = address.getAddress();
                    int first = bytes[0] & 0xff;
                    int second = bytes[1] & 0xff;
                    if (first == 100 && second >= 64 && second <= 127) return address.getHostAddress();
                }
            }
        } catch (Exception error) {
            Log.w(TAG, "Could not determine the Tailscale IPv4 address", error);
        }
        return null;
    }

    private void refreshOnlineRooms(final TextView status, final LinearLayout roomList) {
        if (!hasOnlineLobbySession()) {
            status.setText("Online API or online login is missing. Device-local SQLite accounts do not create online sessions.");
            return;
        }
        status.setText("Loading rooms from the online lobby service...");
        roomList.removeAllViews();
        final String token = OnlineSessionStore.getToken(this);
        new Thread(new Runnable() {
            @Override public void run() {
                final org.json.JSONObject response = OnlineAccountClient.fetchRooms(token);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        roomList.removeAllViews();
                        if (response == null) {
                            status.setText("Could not load rooms. Check the Vercel deployment, Redis configuration, and session token.");
                            return;
                        }
                        boolean transportConfigured = response.optBoolean("transportConfigured", false);
                        status.setText(transportConfigured
                                ? "Native endpoint configured. Rooms still require a compatible running RakNet server."
                                : "Lobby service is online, but no native VPS endpoint is configured yet.");
                        org.json.JSONArray rooms = response.optJSONArray("rooms");
                        if (rooms == null || rooms.length() == 0) {
                            TextView empty = new TextView(EchoesActivity.this);
                            empty.setText("No rooms yet. Create one above.");
                            empty.setTextColor(Color.rgb(112, 77, 42));
                            empty.setPadding(0, dp(10), 0, dp(10));
                            roomList.addView(empty);
                            return;
                        }
                        for (int i = 0; i < rooms.length(); i++) {
                            final org.json.JSONObject room = rooms.optJSONObject(i);
                            if (room == null) continue;
                            final String roomId = room.optString("id", "");
                            final String gameType = room.optString("gameType", "g_local");
                            LinearLayout row = new LinearLayout(EchoesActivity.this);
                            row.setOrientation(LinearLayout.VERTICAL);
                            row.setPadding(dp(10), dp(8), dp(10), dp(8));
                            row.setBackground(roundedBackground(Color.rgb(255, 232, 190), Color.rgb(166, 105, 57)));
                            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                            rowParams.bottomMargin = dp(8);
                            roomList.addView(row, rowParams);

                            TextView summary = new TextView(EchoesActivity.this);
                            summary.setText(room.optString("gameType", "unknown") + " · "
                                    + room.optString("ownerUsername", "Player") + " · "
                                    + room.optInt("playerCount", 0) + "/" + room.optInt("maxPlayers", 0)
                                    + "\n" + room.optString("state", "unknown")
                                    + (room.optBoolean("transportReady", false) ? " · native server attached" : " · no native server"));
                            summary.setTextColor(Color.rgb(105, 56, 22));
                            summary.setTextSize(13);
                            row.addView(summary);

                            Button join = new Button(EchoesActivity.this);
                            join.setText("Join room");
                            styleActionButton(join);
                            join.setEnabled(roomId.matches("[a-fA-F0-9]{16}"));
                            row.addView(join);
                            join.setOnClickListener(new View.OnClickListener() {
                                @Override public void onClick(View view) {
                                    joinOnlineRoom(roomId, gameType, status, roomList);
                                }
                            });
                        }
                    }
                });
            }
        }, "OnlineRoomList").start();
    }

    private void createOnlineRoom(final String gameType, final TextView status,
                                  final LinearLayout roomList) {
        if (!hasOnlineLobbySession()) {
            status.setText("Use an online account session before creating an online room.");
            return;
        }
        status.setText("Creating room for " + gameType + "...");
        final String token = OnlineSessionStore.getToken(this);
        new Thread(new Runnable() {
            @Override public void run() {
                final org.json.JSONObject response = OnlineAccountClient.changeRoom(
                        token, "create", gameType, null, 8);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        org.json.JSONObject room = response == null ? null : response.optJSONObject("room");
                        org.json.JSONObject transport = response == null ? null : response.optJSONObject("transport");
                        if (room == null || transport == null) {
                            status.setText("Room creation failed. Check Redis, API secrets, and the room endpoint logs.");
                            return;
                        }
                        if (!transport.optBoolean("ready", false)) {
                            status.setText("Room record created, but no live native VPS endpoint is configured. Set BMG_RAKNET_HOST and BMG_RAKNET_PORT in Vercel.");
                            refreshOnlineRooms(status, roomList);
                            return;
                        }
                        String host = transport.optString("host", "");
                        int port = transport.optInt("port", 0);
                        if (!startRemoteRoom(gameType, host, port, room.optString("id", ""))) {
                            status.setText("Room created, but the native endpoint details were invalid.");
                        }
                    }
                });
            }
        }, "OnlineRoomCreate").start();
    }

    private void joinOnlineRoom(final String roomId, final String gameType,
                                final TextView status, final LinearLayout roomList) {
        if (!hasOnlineLobbySession()) {
            status.setText("Use an online account session before joining an online room.");
            return;
        }
        status.setText("Joining " + roomId + "...");
        final String token = OnlineSessionStore.getToken(this);
        new Thread(new Runnable() {
            @Override public void run() {
                final org.json.JSONObject response = OnlineAccountClient.changeRoom(
                        token, "join", null, roomId, 8);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        org.json.JSONObject transport = response == null ? null : response.optJSONObject("transport");
                        String joinedGameType = response == null ? gameType : response.optString("gameType", gameType);
                        if (response == null || transport == null) {
                            status.setText("Join failed. The room may be full/expired or the service is unavailable.");
                            return;
                        }
                        if (!transport.optBoolean("ready", false)) {
                            status.setText("You joined the lobby record, but no native VPS endpoint is attached. No gameplay connection was started.");
                            refreshOnlineRooms(status, roomList);
                            return;
                        }
                        String host = transport.optString("host", "");
                        int port = transport.optInt("port", 0);
                        if (!startRemoteRoom(joinedGameType, host, port, roomId)) {
                            status.setText("Joined the room but the native server endpoint could not be selected.");
                        }
                    }
                });
            }
        }, "OnlineRoomJoin").start();
    }

    private boolean startRemoteRoom(String gameType, String host, int port, String roomId) {
        String mapUrl = MapUrlStore.get(this, gameType);
        boolean selected = EchoesGLSurfaceView.setSelectedRemoteGame(
                gameType, gameType, mapUrl, mCurrentUsername, host, port,
                OnlineSessionStore.getToken(this), numericOnlineUserId());
        if (!selected) {
            android.widget.Toast.makeText(this, "Invalid native server address or online session.", android.widget.Toast.LENGTH_LONG).show();
            return false;
        }
        mActiveOnlineRoomId = roomId == null ? "" : roomId;
        android.widget.Toast.makeText(this, "Connecting directly to native server " + host + ":" + port
                + ". A compatible server and map resources must already be deployed.", android.widget.Toast.LENGTH_LONG).show();
        startGameInitialization();
        return true;
    }


    private void leaveActiveOnlineRoom() {
        final String roomId = mActiveOnlineRoomId;
        mActiveOnlineRoomId = "";
        if (roomId == null || !roomId.matches("[a-fA-F0-9]{16}")
                || !OnlineAccountClient.isConfigured()
                || !OnlineSessionStore.isOnline(this)) {
            return;
        }
        final String token = OnlineSessionStore.getToken(this);
        new Thread(new Runnable() {
            @Override public void run() {
                OnlineAccountClient.changeRoom(token, "leave", null, roomId, 8);
            }
        }, "OnlineRoomLeave").start();
    }

    private void showFeatureScreen(String title, String detail) {
        requestPortraitOrientation();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(20), dp(18), dp(20));
        root.setBackgroundColor(Color.rgb(255, 232, 190));
        TextView heading = makeHeading(title, 24);
        heading.setTextColor(Color.rgb(105, 56, 22));
        root.addView(heading);
        TextView description = new TextView(this);
        description.setText(detail);
        description.setTextColor(Color.rgb(112, 77, 42));
        description.setTextSize(15);
        description.setPadding(0, dp(14), 0, dp(18));
        root.addView(description);
        Button back = new Button(this);
        back.setText("Back to main menu");
        styleActionButton(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMainMenu(mCurrentUsername); }
        });
        root.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void showProfileScreen() {
        requestPortraitOrientation();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(18), dp(18), dp(18));
        root.setBackgroundColor(Color.rgb(255, 232, 190));
        TextView heading = makeHeading("Player Profile", 24);
        heading.setTextColor(Color.rgb(105, 56, 22));
        root.addView(heading);

        TextView identity = new TextView(this);
        identity.setText("Username: " + mCurrentUsername + "\nAccount: "
                + (OnlineSessionStore.isOnline(this) ? "Online service session" : "Device-local profile"));
        identity.setTextColor(Color.rgb(112, 77, 42));
        identity.setTextSize(15);
        identity.setPadding(0, dp(10), 0, dp(12));
        root.addView(identity);

        int balance = OnlineSessionStore.isOnline(this) ? OnlineSessionStore.getGcubes(this) : -1;
        TextView wallet = makeHeading(balance >= 0 ? "GCubes · " + balance : "GCubes · online wallet unavailable", 19);
        wallet.setTextColor(Color.rgb(43, 125, 83));
        root.addView(wallet);

        TextView avatar = makeHeading("🧍", 52);
        avatar.setTextColor(Color.rgb(105, 56, 22));
        avatar.setGravity(Gravity.CENTER);
        avatar.setPadding(0, dp(18), 0, dp(12));
        root.addView(avatar);
        TextView avatarNote = new TextView(this);
        avatarNote.setText("Character preview slot. The native 3D avatar renderer is not connected to the lobby profile yet; clothing is intentionally not exposed.");
        avatarNote.setTextColor(Color.rgb(112, 77, 42));
        avatarNote.setGravity(Gravity.CENTER);
        avatarNote.setTextSize(13);
        avatarNote.setPadding(0, 0, 0, dp(16));
        root.addView(avatarNote);

        final Button refresh = new Button(this);
        refresh.setText("Refresh cloud profile / GCubes");
        styleActionButton(refresh);
        refresh.setEnabled(OnlineSessionStore.isOnline(this) && OnlineAccountClient.isConfigured());
        refresh.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                refresh.setEnabled(false);
                new Thread(new Runnable() {
                    @Override public void run() {
                        String token = OnlineSessionStore.getToken(EchoesActivity.this);
                        org.json.JSONObject profile = OnlineAccountClient.fetchProfile(token);
                        org.json.JSONObject balanceData = OnlineAccountClient.fetchBalance(token);
                        if (profile != null) OnlineSessionStore.refreshFromProfile(EchoesActivity.this, profile);
                        if (balanceData != null) OnlineSessionStore.updateGcubes(EchoesActivity.this, balanceData.optInt("amount", -1));
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (!isFinishing()) showProfileScreen();
                            }
                        });
                    }
                }, "OnlineProfileRefresh").start();
            }
        });
        root.addView(refresh, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button back = new Button(this);
        back.setText("Back to main menu");
        styleActionButton(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMainMenu(mCurrentUsername); }
        });
        root.addView(back, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button logout = new Button(this);
        logout.setText("Log out");
        styleActionButton(logout);
        logout.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                OnlineSessionStore.clear(EchoesActivity.this);
                mCurrentUsername = "Player";
                showAuthScreen();
            }
        });
        root.addView(logout, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void addGameCard(LinearLayout parent, final String title, String subtitle,
                             final String family, final String defaultGameType, final boolean availablePackage) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13), dp(12), dp(13), dp(12));
        card.setBackground(roundedBackground(Color.rgb(255, 246, 225), Color.rgb(221, 193, 145)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(8);
        parent.addView(card, params);

        TextView name = makeHeading(title, 18);
        name.setTextColor(Color.rgb(105, 56, 22));
        card.addView(name);
        TextView desc = new TextView(this);
        desc.setText(subtitle);
        desc.setTextColor(Color.rgb(154, 111, 69));
        desc.setTextSize(12);
        desc.setPadding(0, dp(3), 0, dp(8));
        card.addView(desc);

        Button open = new Button(this);
        open.setText(availablePackage ? "Open " + title : "Package needed");
        open.setEnabled(availablePackage);
        styleActionButton(open);
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                if ("BedWars".equals(family)) {
                    showModePicker("BedWars", new String[]{"Lobby", "Single", "Two Player", "4v4v4v4", "10v10"},
                            new String[]{"g1046", "g1061", "g1062", "g1063", "g1065"});
                } else if ("SkyBlock".equals(family) && "g1048".equals(defaultGameType)) {
                    showModePicker("SkyBlock", new String[]{"SkyBlock Island", "Mining Area"},
                            new String[]{"g1048", "g1049"});
                } else {
                    launchLocalGame(defaultGameType, title);
                }
            }
        });
        card.addView(open, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

    }

    private void showModePicker(final String family, final String[] labels, final String[] gameTypes) {
        requestPortraitOrientation();
        final int cream = Color.rgb(255, 232, 190);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(18), dp(16), dp(18));
        root.setBackgroundColor(cream);

        Button back = new Button(this);
        back.setText("‹  Back to lobby");
        styleActionButton(back);
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                showMainMenu(mCurrentUsername);
            }
        });
        root.addView(back);

        TextView heading = makeHeading(family + " modes", 23);
        heading.setTextColor(Color.rgb(105, 56, 22));
        heading.setPadding(0, dp(18), 0, dp(8));
        root.addView(heading);

        TextView explanation = new TextView(this);
        explanation.setText("Choose a package ID. Launch is routed through the local native client; full minigame rules and map loading still require the matching runtime/server support.");
        explanation.setTextColor(Color.rgb(132, 101, 57));
        explanation.setTextSize(13);
        explanation.setPadding(0, 0, 0, dp(12));
        root.addView(explanation);

        for (int i = 0; i < labels.length; i++) {
            final String label = labels[i];
            final String gameType = gameTypes[i];
            LinearLayout modeRow = new LinearLayout(this);
            modeRow.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            rowParams.topMargin = dp(6);
            root.addView(modeRow, rowParams);

            Button mode = new Button(this);
            mode.setText(label + "  ·  " + gameType);
            styleActionButton(mode);
            modeRow.addView(mode, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2.3f));
            mode.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View view) {
                    launchLocalGame(gameType, family + " / " + label);
                }
            });

        }
        setContentView(root);
    }

    private void launchLocalGame(String gameType, String label) {
        if (gameType == null || gameType.length() == 0) {
            android.widget.Toast.makeText(this, "This minigame package has not been supplied.", android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        String nativeMapUrl = MapUrlStore.get(this, gameType);
        EchoesGLSurfaceView.setSelectedLocalGame(gameType, gameType, nativeMapUrl, mCurrentUsername);
        StartupTrace.mark("selected-local-game-" + gameType);
        String routeMessage = nativeMapUrl.length() > 0
                ? "Passing the configured native map ZIP URL to the client loader. Server chunk compatibility still depends on the archive format."
                : "No map URL is configured; the local server will use its generated world.";
        android.widget.Toast.makeText(this,
                "Selected " + label + " (" + gameType + "). " + routeMessage,
                android.widget.Toast.LENGTH_LONG).show();
        startGameInitialization();
    }

    private void startGameInitialization() {
        requestGameplayLandscapeOrientation();
        // singleton reference initialize.
        s_mainActivity = this;

        this.mHandler = new EchoesHandler(this);
        StartupTrace.mark("before-activity-init");
        this.init();
        StartupTrace.mark("after-activity-init");

        StartupTrace.mark("before-EchoesHelper-init");
        EchoesHelper.init(this);
        StartupTrace.mark("after-EchoesHelper-init");
        TelephonyManager mTm = (TelephonyManager) this.getSystemService(Context.TELEPHONY_SERVICE);
        String deviceModel = android.os.Build.MODEL;
        String deviceBrand = android.os.Build.BRAND;
        m_PhoneType = deviceModel + "|" + deviceBrand;
    }

    // ===========================================================
    // Methods for/from SuperClass/Interfaces
    // ===========================================================
    @Override
    protected void onResume() {
        if (mGLSurfaceView != null)
            this.mGLSurfaceView.onResume();
        super.onResume();

    }

    // Callback for configuration changes the activity handles itself
    @Override
    public void onConfigurationChanged(Configuration config) {
        Log.d(TAG, "onConfigurationChanged");
        super.onConfigurationChanged(config);
    }

    @Override
    public void onGameExit() {
        final EchoesGLSurfaceView exitingView = mGLSurfaceView;
        if (exitingView == null) {
            runOnUiThread(new Runnable() {
                @Override public void run() { returnToMainMenu(); }
            });
            return;
        }

        // Destroy native CGame on the GL thread first, then detach the view and
        // rebuild the Java main-menu hierarchy without finishing the Activity.
        exitingView.exitGame(new Runnable() {
            @Override public void run() {
                returnToMainMenu();
            }
        });
    }

    /** Called by local bootstrap when a URL/region archive is invalid or unavailable. */
    public void onLocalMapStartupFailed(final String detail) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                String message = detail == null || detail.trim().length() == 0
                        ? "The selected game could not be started." : detail;
                android.widget.Toast.makeText(EchoesActivity.this, message,
                        android.widget.Toast.LENGTH_LONG).show();
                returnToMainMenu();
            }
        });
    }

    /**
     * Leaves the native game view mounted no longer, but preserves the Android
     * Activity and the current account session. The native exit callback has
     * already requested game teardown by the time this method is invoked.
     */
    private void returnToMainMenu() {
        if (mReturningToMainMenu || isFinishing()) {
            return;
        }

        mReturningToMainMenu = true;
        try {
            leaveActiveOnlineRoom();
            EchoesGLSurfaceView oldView = mGLSurfaceView;
            if (oldView != null) {
                oldView.releaseToMainMenu();
                android.view.ViewParent parent = oldView.getParent();
                if (parent instanceof ViewGroup) {
                    ((ViewGroup) parent).removeView(oldView);
                }
            }

            mGLSurfaceView = null;
            mRenderer = null;
            mHandler = null;
            mFrameLayout = null;
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            try {
                ServerService.stopInProcess();
            } catch (Throwable error) {
                Log.w(TAG, "Could not stop the local server while returning to the lobby: " + error.getMessage());
            }
            requestPortraitOrientation();
            showMainMenu(mCurrentUsername);
        } finally {
            mReturningToMainMenu = false;
        }
    }

    @Override
    public void onLoadMapComplete() {

    }

    @Override
    public void finish() {
        if (mGLSurfaceView != null) {
            mGLSurfaceView.releaseToMainMenu();
        }
        super.finish();
    }

    // The final call you receive before your activity is destroyed.
    @Override
    protected void onDestroy() {
        Log.d(TAG, "onDestroy");
        if (mGLSurfaceView != null) {
            mGLSurfaceView.releaseToMainMenu();
        }
        // Stop the in-process game server if it was started.
        try {
            com.sandboxol.blockmango.ServerService.stopInProcess();
        } catch (Throwable t) {
            Log.w(TAG, "Failed to stop in-process server on destroy: " + t.getMessage());
        }
        //mHandler.sendEmptyMessage(EchoesHandler.HANDLER_EXIT_GAME);
        //EchoesRenderer.nativeOnDestroy();
        super.onDestroy();
        System.gc();
    }

    @Override
    protected void onPause() {
        if (mGLSurfaceView != null)
            this.mGLSurfaceView.onPause();
        super.onPause();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus)
            toggleHideBar();
    }

    // ===========================================================
    // Methods
    // ===========================================================
    public void init() {
        // FrameLayout
        ViewGroup.LayoutParams framelayout_params =
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT);

        mFrameLayout = new FrameLayout(this);
        mFrameLayout.setLayoutParams(framelayout_params);


        // EchoesGLSurfaceView
        onCreateView();
        // ...add to FrameLayout
        mFrameLayout.addView(this.mGLSurfaceView);

        // add image view
        mImageView = new ImageView(this);
        mImageView.setImageResource(R.drawable.loading);

        mImageView.setScaleType(ImageView.ScaleType.FIT_XY);

        mFrameLayout.addView(mImageView);

        mTextView = new TextView(this);
        mVersionTextView = new TextView(this);

        String tips = String.format("%s:0%%", this.getString(R.string.prepare_text));

        mTextView.setText(tips);

        mTextView.setGravity(Gravity.RIGHT | Gravity.BOTTOM);

        mFrameLayout.addView(mTextView);

        mVersionTextView.setText("");
        mFrameLayout.addView(mVersionTextView);

        // Set framelayout as the content view
        setContentView(mFrameLayout);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // get the SD-Card root path.
        mResPath = getResPath();

    }

    public void DoMainInit() {
        // -- check config folder is exist
        String configPath = getConfigPath();
        File configDir = new File(configPath);

        // if this directory does not exists, make one.
        if (!configDir.exists()) {
            configDir.mkdirs();
        }

        // ---------------check version need copy
        new ChildThread().start();
    }

    public void RemoveLoadingView() {
        if (mFrameLayout == null) return;
        if (mTextView != null) mFrameLayout.removeView(mTextView);
        if (mImageView != null) mFrameLayout.removeView(mImageView);
        if (mVersionTextView != null) mFrameLayout.removeView(mVersionTextView);
    }

    public void addLoadingView() {
        if (mFrameLayout == null || mImageView == null) return;
        mFrameLayout.addView(mImageView);
    }

    public String getRootPath() {
        return mResPath;
    }

    public void onCreateView() {
        StartupTrace.mark("before-EchoesRenderer-constructor-native-library-load");
        this.mRenderer = new EchoesRenderer(mHandler);
        StartupTrace.mark("after-EchoesRenderer-constructor-native-library-load");
        this.mGLSurfaceView = new EchoesGLSurfaceView(this);
        this.mGLSurfaceView.setEchoesRenderer(mRenderer);
        this.mGLSurfaceView.SetMainHandler(mHandler);
    }

    public void SetUpdateTips(String strText) {
        mTextView.setText(strText);
    }

    public void SetVersionText(String strLocalVersion, String strServerVersion) {
        String tips = String.format("%s %s \n%s %s",
                getString(R.string.local_version_text),
                strLocalVersion,
                getString(R.string.server_version_text),
                strServerVersion);

        mVersionTextView.setText(tips);
    }

    /**
     * if the APK is upgraded, and the sd-card assets is older version.
     * then need to copy all the APK/assert to sd-card.
     */
    public boolean checkNeedCopy() {
        File file = new File(mResPath, VERSION_FILE_NAME);

        if (file.exists()) {
            String[] oldVersionArray = new String[10];
            String[] newVersionArray = new String[10];

            // fist get the version from local file.
            try {
                FileInputStream fis = new FileInputStream(file);
                byte[] buffer = new byte[fis.available()];
                fis.read(buffer);
                fis.close();

                InputStream in = null;
                in = getAssets().open(ASSETS_NAME + "/" + VERSION_FILE_NAME);
                int n = in.available();
                byte[] newBuffer = new byte[n];
                in.read(newBuffer);
                in.close();

                String strOldJsonVersion = EncodingUtils.getString(buffer, "UTF-8");
                String strNewJsonVersion = EncodingUtils.getString(newBuffer, "UTF-8");

                JSONTokener jsonParser = new JSONTokener(strOldJsonVersion);
                JSONTokener newJsonParser = new JSONTokener(strNewJsonVersion);

                try {
                    JSONObject versionObj = (JSONObject) jsonParser.nextValue();

                    String strVersion = versionObj.getString("version");

                    oldVersionArray = strVersion.split("\\.");

                    JSONObject newVersionObj = (JSONObject) newJsonParser.nextValue();

                    strVersion = newVersionObj.getString("version");

                    newVersionArray = strVersion.split("\\.");

                    int nOldAppVersion0 = Integer.parseInt(oldVersionArray[0]);
                    int nNewAppVersion0 = Integer.parseInt(newVersionArray[0]);

                    int nOldAppVersion1 = Integer.parseInt(oldVersionArray[1]);
                    int nNewAppVersion1 = Integer.parseInt(newVersionArray[1]);


                    if (nNewAppVersion0 > nOldAppVersion0) {
                        return true;
                    } else if (nNewAppVersion0 == nOldAppVersion0) {
                        if (nNewAppVersion1 > nOldAppVersion1) {
                            return true;
                        } else {
                            return false;
                        }
                    } else {
                        return false;
                    }
                } catch (JSONException ex) {
                    return true;
                }
            } catch (FileNotFoundException e) {
                e.printStackTrace();
                return true;
            } catch (IOException e) {
                e.printStackTrace();
                return true;
            }
        } else {
            // there is no version file in sd-card. need copy first.
            return true;
        }
    }

    public String getResPath() {
        //return getSDCardPath() + "/" + ASSETS_NAME + "/";
        return getDir(ASSETS_NAME, MODE_PRIVATE).getPath() + "/";
    }

    private String getSDCardPath() {
        // Keep writable map/config data in app-private storage. This works on
        // modern Android releases without requiring broad external-storage access.
        File privateBase = getDir("BlockMan", MODE_PRIVATE);
        if (!privateBase.exists() && !privateBase.mkdirs()) {
            Log.w(TAG, "Could not create app-private BlockMan storage: " + privateBase.getPath());
        }
        return privateBase.getPath();
    }

    public String getMapPath() {
        return getSDCardPath() + "/map/";
    }

    public String getConfigPath() {
        return getSDCardPath() + "/config/";
    }

    private void CopySingleFile(String strAssetDir, String strRootPath, String strFileName) {
        try {
            File outFile = new File(strRootPath, strFileName);
            if (outFile.exists()) {
                outFile.delete();
                Log.e("CopySingleFile","outFile is exists");
            }
            InputStream in = null;
            in = getAssets().open(strAssetDir + "/" + strFileName);
            OutputStream out = new FileOutputStream(outFile, true);

            // Transfer bytes from in to out
            byte[] buf = new byte[1024 * 5];
            int len;
            while ((len = in.read(buf)) > 0) {
                out.write(buf, 0, len);
            }

            in.close();
            out.close();

            ++m_nCopyedFileCount;
        } catch (FileNotFoundException e) {
            e.printStackTrace();
        } catch (IOException e) {
            e.printStackTrace();
        }

        Message msg = new Message();
        msg.what = EchoesHandler.HANDLER_UPDATE_COPY;
        msg.obj = new EchoesHandler.CopyMessage(m_nCopyedFileCount, m_nTotalFileCount);

        mHandler.sendMessage(msg);
    }

    private int GetTotalFileCount(String strAssetDir) {
        int nFileCount = 0;

        String[] files;
        try {
            files = this.getResources().getAssets().list(strAssetDir);
        } catch (IOException e1) {
            return 0;
        }

        int nCount = files.length;

        for (int i = 0; i < nCount; i++) {
            String fileName = files[i];
            // we make sure file name not contains '.' to be a folder.
            if (!fileName.contains(".")) {
                nFileCount += GetTotalFileCount(strAssetDir + "/" + fileName);
                continue;
            } else {
                ++nFileCount;
            }
        }

        return nFileCount;
    }

    private void CopyToSDCard(String strAssetDir, String strRootDir) {
        String[] files;
        try {
            files = this.getResources().getAssets().list(strAssetDir);
        } catch (IOException e1) {
            return;
        }

        File mWorkingPath = new File(strRootDir);
        // if this directory does not exists, make one.
        if (!mWorkingPath.exists()) {
            mWorkingPath.mkdirs();
        }

        int nCount = files.length;

        for (int i = 0; i < nCount; i++) {
            String fileName = files[i];
            if (fileName.contains(".version")) {
                continue;
            }
            // we make sure file name not contains '.' to be a folder.
            if (!fileName.contains(".")) {
                // recursive call to copy folder.
                CopyToSDCard(strAssetDir + "/" + fileName, strRootDir + fileName + "/");
                continue;
            }

            CopySingleFile(strAssetDir, strRootDir, fileName);
        }
    }

    private void delFolder(String folderPath) {
        try {
            // first delete all files in this folder.
            delAllFile(folderPath);

            // second delete this folder.
            String filePath = folderPath;
            filePath = filePath.toString();
            java.io.File myFilePath = new java.io.File(filePath);
            myFilePath.delete();
        } catch (Exception e) {
            System.out.println("can not delete forlder");
            e.printStackTrace();
        }
    }

    /**
     * delete all the file and folders in path.
     *
     * @param path String
     */
    private void delAllFile(String path) {
        File file = new File(path);
        if (!file.exists()) {
            return;
        }
        if (!file.isDirectory()) {
            return;
        }

        String[] tempList = file.list();
        File temp = null;
        for (int i = 0; i < tempList.length; i++) {
            if (path.endsWith(File.separator)) {
                temp = new File(path + tempList[i]);
            } else {
                temp = new File(path + File.separator + tempList[i]);
            }
            if (temp.isFile()) {
                temp.delete();
            }
            if (temp.isDirectory()) {
                delAllFile(path + "/" + tempList[i]);// recursive call to delete the folder's files.
                delFolder(path + "/" + tempList[i]);// delete the folder.
            }
        }
    }

    @Override
    public void showDialog(final String pTitle, final String pMessage) {
        Message msg = new Message();
        msg.what = EchoesHandler.HANDLER_SHOW_DIALOG;
        msg.obj = new EchoesHandler.DialogMessage(pTitle, pMessage);
        this.mHandler.sendMessage(msg);
    }

    @Override
    public void showEditTextDialog(final String pTitle, final String pContent, final int pInputMode, final int pInputFlag, final int pReturnType, final int pMaxLength) {
        Message msg = new Message();
        msg.what = EchoesHandler.HANDLER_SHOW_EDITBOX_DIALOG;
        msg.obj = new EchoesHandler.EditBoxMessage(pTitle, pContent, pInputMode, pInputFlag, pReturnType, pMaxLength);
        this.mHandler.sendMessage(msg);
    }

    @Override
    public void runOnGLThread(final Runnable pRunnable) {
        this.mGLSurfaceView.queueEvent(pRunnable);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        return super.onTouchEvent(event);
    }

    private void doCopyResAndCheckUpdate() {
        // copy resource
        if (checkNeedCopy()) {
            //delete old res
            delFolder(mResPath);
            m_nCopyedFileCount = 0;

            //
            m_nTotalFileCount = GetTotalFileCount(ASSETS_NAME);

            CopyToSDCard(ASSETS_NAME, mResPath);

            //final version file copy
            CopySingleFile(ASSETS_NAME, mResPath, VERSION_FILE_NAME);
        }

        // currently no need to update. so send  HANDLER_COPY_COMPLETE Message.
        Message msg = new Message();
        msg.what = EchoesHandler.HANDLER_COPY_COMPLETE;
        msg.obj = new EchoesHandler.CopyComplete();
        mHandler.sendMessage(msg);

        // check version from http server
          /* 注释掉自动更新的代码。如果有需要请自行部署cdn下载服务器。
         * 并配置game.ini
		 * 最后删除上面四段代码
		 */
        /*int result = EchoesRenderer.nativeCheckVersion(m_strRootPath);

  		Message updateVersionMsg = new Message();
  		updateVersionMsg.what = EchoesHandler.HANDLER_UPDATE_VERSION_TEXT;

        mHandler.sendMessage(updateVersionMsg);

	  	switch(result)
	  	{
	  	case 0:
	  		{
	  			// no need to update
	      		Message msg = new Message();
	      		msg.what = EchoesHandler.HANDLER_COPY_COMPLETE;
	      		msg.obj = new EchoesHandler.CopyComplete();

	            mHandler.sendMessage(msg);
	  		}
	  		break;
	  	case 1:
			{
				// need to update app
				// trigger main thread pop up message box
	      		Message msg = mHandler.obtainMessage();
	      		msg.what = EchoesHandler.HANDLER_POPUP_CONFIRM_UPDATE_APP;

	            mHandler.sendMessage(msg);
			}
			break;
	  	case 2:
			{
				// trigger main thread pop up message box confirm update
	      		Message msg = mHandler.obtainMessage();
	      		msg.what = EchoesHandler.HANDLER_POPUP_CONFIRM_UPDATE_RES;

	      		mHandler.sendMessage(msg);
			}
			break;

		default:
			break;
	  	}
	  	*/
    }

    private static final String CHILD_TAG = "ChildThread";

    public Handler mChildHandler = new Handler() {
        @Override
        public void handleMessage(Message msg) {
            Log.i(CHILD_TAG, "Got an incoming message from the main thread - " + (String) msg.obj);
            switch (msg.what) {
                case EchoesHandler.HANDLER_CONFIRM_UPDATE_RES: {
                    mRenderer.setUpdatingFlag(true);
                    // need to update resource
                    int ret = EchoesRenderer.nativeUpdateFiles();
                    if (ret == 1) {
                        mRenderer.setUpdatingFlag(false);
                        Message updateComplete = new Message();
                        updateComplete.what = EchoesHandler.HANDLER_COPY_COMPLETE;
                        updateComplete.obj = new EchoesHandler.CopyComplete();
                        mHandler.sendMessage(updateComplete);
                    }
                }
                break;
            }
        }
    };

    class ChildThread extends Thread {
        public void run() {
            this.setName("ChildThread");
            Log.i(CHILD_TAG, "Child handler is bound to - " + mChildHandler.getLooper().getThread().getName());
            doCopyResAndCheckUpdate();
        }
    }

}
