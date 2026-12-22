package com.sandboxol.blockmango;

import android.app.Activity;
import android.content.Context;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.sandboxol.blockmango.EchoesHelper.EchoesHelperListener;

import org.apache.http.util.EncodingUtils;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.File;
import java.io.FileInputStream;
import java.io.BufferedReader;
import java.io.FileReader;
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


    public void toggleHideBar() {
        if (getWindow() == null || getWindow().getDecorView() == null) {
            return;
        }

        if (Build.VERSION.SDK_INT > 18) {
            int newUiOptions = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                    | View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;

            getWindow().getDecorView().setSystemUiVisibility(newUiOptions);
        }

    }

    // ===========================================================
    // Constructors
    // ===========================================================
    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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

        // Standalone builds use a device-local SQLite account before entering diagnostics/gameplay.
        showAuthScreen();
    }

    private void showAuthScreen() {
        final LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(28, 22, 28, 22);
        root.setBackgroundColor(Color.rgb(18, 18, 22));

        TextView title = new TextView(this);
        title.setText("BLOCKMAN GO — STANDALONE");
        title.setTextColor(Color.WHITE);
        title.setTextSize(23);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView subtitle = new TextView(this);
        subtitle.setText("Local account • stored only on this device");
        subtitle.setTextColor(Color.LTGRAY);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, 8, 0, 20);
        root.addView(subtitle, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final EditText username = new EditText(this);
        username.setSingleLine(true);
        username.setHint("Username (3–24 letters, numbers, _)");
        username.setTextColor(Color.WHITE);
        username.setHintTextColor(Color.GRAY);
        username.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        root.addView(username, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final EditText password = new EditText(this);
        password.setSingleLine(true);
        password.setHint("Password (8+ characters)");
        password.setTextColor(Color.WHITE);
        password.setHintTextColor(Color.GRAY);
        password.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(password, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView note = new TextView(this);
        note.setText("This is a local profile, not an online account. It does not sync to other devices.");
        note.setTextColor(Color.LTGRAY);
        note.setTextSize(12);
        note.setPadding(0, 10, 0, 14);
        root.addView(note, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final TextView status = new TextView(this);
        status.setTextColor(Color.rgb(255, 190, 110));
        status.setPadding(0, 4, 0, 8);
        root.addView(status, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button loginButton = new Button(this);
        loginButton.setText("LOG IN");
        loginButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                char[] secret = password.getText().toString().toCharArray();
                LocalAccountStore.Result result = LocalAccountStore.login(
                        EchoesActivity.this, username.getText().toString(), secret);
                if (result.success) {
                    status.setText("Welcome back, " + result.username + "!");
                    StartupTrace.mark("local-account-login-success");
                    showMainMenu(result.username);
                } else {
                    status.setText(result.message);
                }
            }
        });
        root.addView(loginButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button registerButton = new Button(this);
        registerButton.setText("CREATE ACCOUNT");
        registerButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                char[] secret = password.getText().toString().toCharArray();
                LocalAccountStore.Result result = LocalAccountStore.register(
                        EchoesActivity.this, username.getText().toString(), secret);
                if (result.success) {
                    status.setText("Account created. Welcome, " + result.username + "!");
                    StartupTrace.mark("local-account-register-success");
                    showMainMenu(result.username);
                } else {
                    status.setText(result.message);
                }
            }
        });
        root.addView(registerButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private void showMainMenu(final String username) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(28, 22, 28, 22);
        root.setBackgroundColor(Color.rgb(18, 18, 22));

        TextView title = new TextView(this);
        title.setText("BLOCKMAN GO");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        title.setGravity(Gravity.CENTER);
        root.addView(title, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView welcome = new TextView(this);
        welcome.setText("Welcome, " + username + "  •  Standalone");
        welcome.setTextColor(Color.LTGRAY);
        welcome.setGravity(Gravity.CENTER);
        welcome.setPadding(0, 8, 0, 22);
        root.addView(welcome, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button play = new Button(this);
        play.setText("PLAY LOCAL WORLD");
        play.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                StartupTrace.mark("main-menu-play-local-selected");
                showDiagnosticScreen();
            }
        });
        root.addView(play, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button games = new Button(this);
        games.setText("MINI GAMES");
        games.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMiniGamesScreen(username); }
        });
        root.addView(games, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView language = new TextView(this);
        language.setText("Language: English (standalone UI)");
        language.setTextColor(Color.LTGRAY);
        language.setGravity(Gravity.CENTER);
        language.setPadding(0, 18, 0, 0);
        root.addView(language, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView info = new TextView(this);
        info.setText("Local accounts and menu are prototype features. Online services and additional minigames are not connected yet.");
        info.setTextColor(Color.GRAY);
        info.setTextSize(12);
        info.setGravity(Gravity.CENTER);
        info.setPadding(0, 12, 0, 0);
        root.addView(info, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void showMiniGamesScreen(final String username) {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 20, 24, 20);
        root.setBackgroundColor(Color.rgb(18, 18, 22));

        TextView title = new TextView(this);
        title.setText("MINI GAMES");
        title.setTextColor(Color.WHITE);
        title.setTextSize(24);
        root.addView(title);

        TextView description = new TextView(this);
        description.setText("Choose a mode. Only Local World is currently wired to the in-process game engine.");
        description.setTextColor(Color.LTGRAY);
        description.setPadding(0, 8, 0, 16);
        root.addView(description);

        Button local = new Button(this);
        local.setText("LOCAL WORLD — AVAILABLE");
        local.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showDiagnosticScreen(); }
        });
        root.addView(local, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button skyWars = new Button(this);
        skyWars.setText("SKY WARS — NOT CONNECTED");
        skyWars.setEnabled(false);
        root.addView(skyWars, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button bedWars = new Button(this);
        bedWars.setText("BED WARS — NOT CONNECTED");
        bedWars.setEnabled(false);
        root.addView(bedWars, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button back = new Button(this);
        back.setText("BACK TO MENU");
        back.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { showMainMenu(username); }
        });
        root.addView(back, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);
    }

    private void showDiagnosticScreen() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(20, 12, 20, 12);
        root.setBackgroundColor(Color.rgb(18, 18, 22));

        TextView heading = new TextView(this);
        heading.setText("Blockman GO — startup diagnostics");
        heading.setTextColor(Color.WHITE);
        heading.setTextSize(20);
        root.addView(heading, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView help = new TextView(this);
        help.setText("The log below is from this app's private storage. Copy it after a failed launch, then send it in ChatGPT.");
        help.setTextColor(Color.LTGRAY);
        help.setPadding(0, 8, 0, 8);
        root.addView(help, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        ScrollView scroll = new ScrollView(this);
        TextView logText = new TextView(this);
        logText.setTextColor(Color.rgb(145, 255, 160));
        logText.setTextSize(12);
        logText.setTextIsSelectable(true);
        logText.setText(readStartupTrace());
        scroll.addView(logText);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f));

        Button copyButton = new Button(this);
        copyButton.setText("Copy startup log");
        copyButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                String report = readStartupTrace();
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (clipboard != null) {
                    clipboard.setPrimaryClip(ClipData.newPlainText("Blockman startup log", report));
                    Toast.makeText(EchoesActivity.this, "Startup log copied", Toast.LENGTH_SHORT).show();
                } else {
                    Toast.makeText(EchoesActivity.this, "Clipboard unavailable", Toast.LENGTH_LONG).show();
                }
            }
        });
        root.addView(copyButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        Button startButton = new Button(this);
        startButton.setText("Start game");
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                StartupTrace.mark("diagnostic-start-button-pressed");
                startGameInitialization();
            }
        });
        root.addView(startButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private String readStartupTrace() {
        File traceFile = new File(getFilesDir(), "startup-trace.txt");
        StringBuilder report = new StringBuilder();
        report.append("Package: ").append(getPackageName()).append("\n");
        report.append("Device: ").append(Build.MANUFACTURER).append(" ")
                .append(Build.MODEL).append(" / Android ").append(Build.VERSION.RELEASE).append("\n");
        report.append("Trace file: ").append(traceFile.getAbsolutePath()).append("\n\n");

        if (traceFile.isFile()) {
            BufferedReader reader = null;
            try {
                reader = new BufferedReader(new FileReader(traceFile));
                String line;
                while ((line = reader.readLine()) != null) {
                    report.append(line).append('\n');
                }
            } catch (IOException error) {
                report.append("Could not read trace: ").append(error.toString()).append('\n');
            } finally {
                if (reader != null) {
                    try { reader.close(); } catch (IOException ignored) {}
                }
            }
        } else {
            report.append("No trace file exists yet. The app may be crashing before Activity.onCreate.\n");
        }

        File crashDir = new File(getFilesDir(), "crashes");
        File[] crashFiles = crashDir.listFiles();
        if (crashFiles != null && crashFiles.length > 0) {
            java.util.Arrays.sort(crashFiles, new java.util.Comparator<File>() {
                @Override
                public int compare(File left, File right) {
                    return Long.compare(right.lastModified(), left.lastModified());
                }
            });
            File latest = crashFiles[0];
            report.append("\n--- Latest Java crash report: ").append(latest.getName()).append(" ---\n");
            BufferedReader crashReader = null;
            try {
                crashReader = new BufferedReader(new FileReader(latest));
                String line;
                while ((line = crashReader.readLine()) != null) {
                    report.append(line).append('\n');
                }
            } catch (IOException error) {
                report.append("Could not read Java crash report: ").append(error.toString()).append('\n');
            } finally {
                if (crashReader != null) {
                    try { crashReader.close(); } catch (IOException ignored) {}
                }
            }
        }
        return report.toString();
    }

    private void startGameInitialization() {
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
        finish();
    }

    @Override
    public void onLoadMapComplete() {

    }

    @Override
    public void finish() {
        if (mGLSurfaceView != null) {
            mGLSurfaceView.onDestroy();
        }
        super.finish();
    }

    // The final call you receive before your activity is destroyed.
    @Override
    protected void onDestroy() {
        Log.d(TAG, "onDestroy");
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
        android.os.Process.killProcess(android.os.Process.myPid());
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
        ;
        mFrameLayout.addView(mVersionTextView);

        // Set framelayout as the content view
        setContentView(mFrameLayout);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        // get the SD-Card root path.
        mResPath = getResPath();
        Button btn = new Button(this);
        RelativeLayout.LayoutParams btnParams = new RelativeLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,  ViewGroup.LayoutParams.WRAP_CONTENT);
        btnParams.setMargins(0,100,0,0);
        btn.setLayoutParams(btnParams);
        btn.setText("Reset");
        btn.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                EchoesGLSurfaceView.getInstance().resetGame();
            }
        });
        mFrameLayout.addView(btn);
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
        mFrameLayout.removeView(mTextView);
        mFrameLayout.removeView(mImageView);
        mFrameLayout.removeView(mVersionTextView);
    }

    public void addLoadingView() {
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
        boolean sdCardExist = Environment.getExternalStorageState().equals(android.os.Environment.MEDIA_MOUNTED);
        return (sdCardExist ? new File(Environment.getExternalStorageDirectory(), "SandBoxOL/BlockMan").getPath() : getDir("BlockMan", MODE_PRIVATE).getPath());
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
