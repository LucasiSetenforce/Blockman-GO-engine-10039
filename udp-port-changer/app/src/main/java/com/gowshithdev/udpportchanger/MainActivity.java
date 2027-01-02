package com.gowshithdev.udpportchanger;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Color;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextView status;
    private Button startButton;
    private Button stopButton;
    private Button networkButton;
    private TextView networkInfo;
    private boolean useMobileData;
    private boolean networkReceiverRegistered;

    private final BroadcastReceiver networkReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { refreshNetworkInfo(); }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        useMobileData = isMobileDataActive();
        buildScreen();
    }

    private void buildScreen() {
        int pad = dp(24);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(pad, pad, pad, pad);
        root.setBackgroundColor(Color.rgb(237, 245, 250));

        TextView title = new TextView(this);
        title.setText("UDP Port Changer · v1.4");
        title.setTextColor(Color.rgb(22, 55, 79));
        title.setTextSize(27);
        title.setGravity(Gravity.CENTER);
        title.setPadding(0, dp(24), 0, dp(8));
        root.addView(title, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        TextView port = new TextView(this);
        port.setText("UDP · Port 19130");
        port.setTextColor(Color.rgb(36, 127, 176));
        port.setTextSize(20);
        port.setGravity(Gravity.CENTER);
        port.setPadding(0, 0, 0, dp(24));
        root.addView(port);

        networkButton = new Button(this);
        updateNetworkButton();
        root.addView(networkButton, buttonParams());
        networkButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                useMobileData = !useMobileData;
                updateNetworkButton();
                status.setText(useMobileData
                        ? "Mobile data selected. Start will try PCP/NAT-PMP on the cellular network, even if Wi-Fi is connected."
                        : "Wi-Fi first selected. If UPnP fails and mobile data is connected, Start will try the cellular network too.");
                status.setTextColor(Color.rgb(53, 71, 82));
                refreshNetworkInfo();
            }
        });

        networkInfo = new TextView(this);
        networkInfo.setTextColor(Color.rgb(78, 91, 101));
        networkInfo.setTextSize(13);
        networkInfo.setGravity(Gravity.CENTER);
        networkInfo.setPadding(dp(8), dp(4), dp(8), dp(8));
        root.addView(networkInfo, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        refreshNetworkInfo();

        status = new TextView(this);
        status.setText("Off. Tap Start to request a port mapping on the selected network.");
        status.setTextColor(Color.rgb(53, 71, 82));
        status.setTextSize(16);
        status.setGravity(Gravity.CENTER);
        status.setPadding(dp(12), dp(18), dp(12), dp(18));
        root.addView(status, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        startButton = new Button(this);
        startButton.setText("Start");
        root.addView(startButton, buttonParams());
        startButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { changeMapping(true); }
        });

        stopButton = new Button(this);
        stopButton.setText("Off");
        root.addView(stopButton, buttonParams());
        stopButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) { changeMapping(false); }
        });

        TextView note = new TextView(this);
        note.setText("Only the player hosting the game needs Start; friends connect to the host. Wi-Fi first uses router UPnP, then tries cellular PCP/NAT-PMP if mobile data is connected. Mobile data selection forces the cellular path, even while Wi-Fi is connected. Carriers can still block inbound traffic with carrier NAT. The game server must be running.");
        note.setTextColor(Color.rgb(78, 91, 101));
        note.setTextSize(13);
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(4), dp(22), dp(4), dp(8));
        root.addView(note);

        setContentView(root);
    }

    private LinearLayout.LayoutParams buttonParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(10);
        return params;
    }

    private void changeMapping(final boolean enable) {
        startButton.setEnabled(false);
        stopButton.setEnabled(false);
        networkButton.setEnabled(false);
        status.setText(enable
                ? (useMobileData ? "Requesting UDP 19130 mapping on mobile data…" : "Requesting UDP 19130 mapping on Wi-Fi…")
                : "Removing UDP 19130 mapping…");
        worker.execute(new Runnable() {
            @Override public void run() {
                final UpnpPortMapper.Result result = enable
                        ? UpnpPortMapper.start(MainActivity.this, useMobileData)
                        : UpnpPortMapper.stop(MainActivity.this);
                mainHandler.post(new Runnable() {
                    @Override public void run() {
                        status.setText(result.message);
                        status.setTextColor(result.success
                                ? Color.rgb(24, 125, 72) : Color.rgb(171, 55, 45));
                        startButton.setEnabled(true);
                        stopButton.setEnabled(true);
                        networkButton.setEnabled(true);
                    }
                });
            }
        });
    }

    private void updateNetworkButton() {
        if (networkButton != null) {
            networkButton.setText(useMobileData
                    ? "Network: Mobile data (PCP / NAT-PMP) · tap to switch"
                    : "Network: Wi-Fi first · tap to switch");
        }
    }

    private boolean isMobileDataActive() {
        try {
            ConnectivityManager connectivity = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo active = connectivity == null ? null : connectivity.getActiveNetworkInfo();
            return active != null && active.isConnected()
                    && active.getType() == ConnectivityManager.TYPE_MOBILE;
        } catch (Exception ignored) { return false; }
    }

    private void refreshNetworkInfo() {
        if (networkInfo != null) networkInfo.setText(NetworkDiagnostics.describe(this));
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!networkReceiverRegistered) {
            registerReceiver(networkReceiver, new IntentFilter(ConnectivityManager.CONNECTIVITY_ACTION));
            networkReceiverRegistered = true;
        }
        refreshNetworkInfo();
    }

    @Override
    protected void onPause() {
        if (networkReceiverRegistered) {
            unregisterReceiver(networkReceiver);
            networkReceiverRegistered = false;
        }
        super.onPause();
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density + 0.5f);
    }

    @Override
    protected void onDestroy() {
        worker.shutdownNow();
        super.onDestroy();
    }
}
