package com.irkhatary.dns;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.VpnService;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.content.pm.PackageManager;
import android.Manifest;
import android.view.WindowManager;
import android.view.View;
import android.view.Gravity;
import android.widget.TextView;
import android.webkit.WebChromeClient;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Toast;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.OutputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class MainActivity extends Activity {
    private static final int VPN_REQUEST = 701;
    private WebView web;
    private boolean pageLoaded = false;
    private final ExecutorService scanner = Executors.newFixedThreadPool(8);
    private final ExecutorService gameTurboExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService analyticsExecutor = Executors.newSingleThreadExecutor();
    private final ExecutorService speedTestExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean speedTestCancelled = false;
    private volatile boolean speedTestRunning = false;
    private volatile HttpURLConnection activeSpeedTestConnection = null;
    private static final String ANALYTICS_URL = "https://ir-khatary-analytics.samibamry93.workers.dev/api/v1/heartbeat";
    private static final long ANALYTICS_INTERVAL_MS = 15L * 1000L;
    private volatile boolean appForeground = false;
    private final Handler liveHandler = new Handler(Looper.getMainLooper());
    private final Runnable liveHeartbeat = new Runnable() { @Override public void run() { if (appForeground) { sendAnalyticsHeartbeat(); liveHandler.postDelayed(this, ANALYTICS_INTERVAL_MS); } } };
    private String pendingPrimary = "1.1.1.1";
    private String pendingSecondary = "1.0.0.1";
    private boolean pendingDoh = false;
    private String pendingDohUrl = "https://ir-khatary-dns.samibamry93.workers.dev/dns-query";
    private static final String CHANNEL_ID = "irkhatary_dns_status";
    private static final int NOTIFICATION_ID = 8152;
    private static final int FIRST_NOTIFICATION_PERMISSION_REQUEST = 703;
    private static final int SHIZUKU_REQUEST_CODE = 1200;
    private final java.util.concurrent.ExecutorService gfxExecutor = Executors.newSingleThreadExecutor();
    private final java.util.concurrent.ExecutorService ipadExecutor = Executors.newSingleThreadExecutor();
    private final Handler ipadHandler = new Handler(Looper.getMainLooper());
    private final Handler gameTurboHandler = new Handler(Looper.getMainLooper());
    private Runnable gameTurboMonitorTask;
    private boolean gameTurboMonitorBusy = false, gameTurboGameSeen = false, gameTurboApplied = false, gameTurboWasForeground = false;
    private int gameTurboMissingChecks = 0;
    private TextView gameTurboOverlay;
    private final Runnable hideGameTurboOverlay = new Runnable() { @Override public void run() { removeGameTurboOverlay(); } };
    private Runnable ipadMonitorTask;
    private boolean ipadMonitorBusy = false, ipadRestoring = false, ipadGameSeen = false;
    private int ipadAwayChecks = 0;
    private long ipadMonitorStartedAt = 0L;
    private final rikka.shizuku.Shizuku.OnRequestPermissionResultListener shizukuPermissionListener =
        new rikka.shizuku.Shizuku.OnRequestPermissionResultListener() {
            @Override public void onRequestPermissionResult(int requestCode, int grantResult) {
                if (requestCode != SHIZUKU_REQUEST_CODE) return;
                final boolean granted = grantResult == PackageManager.PERMISSION_GRANTED;
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (web != null) web.evaluateJavascript("window.onShizukuPermissionResult(" + granted + ")", null);
                }});
            }
        };
    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (web != null) {
                boolean isConnected = intent.getBooleanExtra("connected", false);
                String js = "window.setVpnState(" + isConnected + "," + intent.getLongExtra("elapsed", 0L) + ")";
                String error = intent.getStringExtra("error");
                if (!isConnected && error != null && !error.isEmpty()) {
                    boolean internet = hasValidatedInternet();
                    js += ";window.showConnectionError(" + JSONObjectQuote(error) + "," + internet + ")";
                }
                if (Build.VERSION.SDK_INT >= 19) web.evaluateJavascript(js, null);
                else web.loadUrl("javascript:" + js);
                if (getPreferences(MODE_PRIVATE).getBoolean("notifications_enabled", false)) showStatusNotification(isConnected);
            }
        }
    };

    @Override public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        rikka.shizuku.Shizuku.addRequestPermissionResultListener(shizukuPermissionListener);
        web = new WebView(this);
        web.setBackgroundColor(0xff050817);
        web.getSettings().setJavaScriptEnabled(true);
        // Keep file access enabled only because the UI is bundled in android_asset;
        // no untrusted remote pages are loaded in this WebView.
        web.getSettings().setDomStorageEnabled(true);
        web.setLongClickable(false);
        web.setHapticFeedbackEnabled(false);
        getWindow().getDecorView().setHapticFeedbackEnabled(false);
        web.setOnLongClickListener(new View.OnLongClickListener() { @Override public boolean onLongClick(View v) { return true; } });
        web.setWebChromeClient(new WebChromeClient());
        web.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                pageLoaded = true;
                view.evaluateJavascript("if(window.syncVpnState){window.syncVpnState();}", null);
            }
        });
        web.addJavascriptInterface(new Bridge(), "AndroidApp");
        setContentView(web);
        requestNotificationPermissionOnFirstLaunch();
        web.loadUrl("file:///android_asset/index.html");
        sendAnalyticsHeartbeat();
        IntentFilter filter = new IntentFilter(DnsVpnService.ACTION_STATE);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(stateReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(stateReceiver, filter);
    }


    // Android ID is app-signing-key scoped on Android 8+ and survives uninstall/reinstall
    // when the app is reinstalled with the same signing key. Hash it so the raw Android ID
    // is never sent to the analytics endpoint or exposed in the UI.
    private String getStableDeviceId() {
        try {
            String androidId = android.provider.Settings.Secure.getString(
                getContentResolver(), android.provider.Settings.Secure.ANDROID_ID);
            if (androidId == null || androidId.isEmpty()) return null;
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256")
                .digest(("IR_Khatary_DNS_device_v1:" + androidId).getBytes("UTF-8"));
            StringBuilder out = new StringBuilder("IRK-");
            for (int i = 0; i < 12; i++) out.append(String.format(java.util.Locale.US, "%02x", digest[i]));
            return out.toString();
        } catch (Exception ignored) {
            return null;
        }
    }

    private void sendAnalyticsHeartbeat() {
        final android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        final long lastSent = prefs.getLong("analytics_last_success", 0L);
        final long currentVersionCode;
        final String currentVersionName;
        try {
            android.content.pm.PackageInfo currentInfo = getPackageManager().getPackageInfo(getPackageName(), 0);
            currentVersionName = currentInfo.versionName == null ? "unknown" : currentInfo.versionName;
            currentVersionCode = Build.VERSION.SDK_INT >= 28
                ? currentInfo.getLongVersionCode() : currentInfo.versionCode;
        } catch (Exception ignored) { return; }
        long lastReportedVersion = prefs.getLong("analytics_last_version_code", -1L);
        if (System.currentTimeMillis() - lastSent < ANALYTICS_INTERVAL_MS
                && currentVersionCode == lastReportedVersion) return;

        final String stableInstallId = getStableDeviceId();
        if (stableInstallId == null || stableInstallId.isEmpty()) return;

        analyticsExecutor.execute(new Runnable() {
            @Override public void run() {
                HttpURLConnection connection = null;
                try {
                    org.json.JSONObject payload = new org.json.JSONObject();
                    payload.put("install_id", stableInstallId);
                    payload.put("app_id", getPackageName());
                    payload.put("version_name", currentVersionName);
                    payload.put("version_code", currentVersionCode);
                    payload.put("app_foreground", appForeground);
                    payload.put("vpn_connected", DnsVpnService.tunnelActive);

                    connection = (HttpURLConnection) new URL(ANALYTICS_URL).openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(10000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    byte[] body = payload.toString().getBytes("UTF-8");
                    connection.setFixedLengthStreamingMode(body.length);
                    OutputStream output = connection.getOutputStream();
                    try {
                        output.write(body);
                        output.flush();
                    } finally {
                        output.close();
                    }

                    int status = connection.getResponseCode();
                    if (status >= 200 && status < 300) {
                        java.io.InputStream responseStream = connection.getInputStream();
                        java.io.ByteArrayOutputStream responseBytes = new java.io.ByteArrayOutputStream();
                        byte[] responseBuffer = new byte[1024]; int responseCount;
                        while ((responseCount = responseStream.read(responseBuffer)) != -1) responseBytes.write(responseBuffer, 0, responseCount);
                        responseStream.close();
                        org.json.JSONObject response = new org.json.JSONObject(responseBytes.toString("UTF-8"));
                        if (response.optBoolean("blocked", false)) {
                            Intent stop = new Intent(MainActivity.this, DnsVpnService.class); stop.setAction(DnsVpnService.ACTION_STOP);
                            if (Build.VERSION.SDK_INT >= 26) startForegroundService(stop); else startService(stop);
                            runOnUiThread(() -> Toast.makeText(MainActivity.this, "دسترسی این شناسه به دلیل مسدودی متوقف شده است", Toast.LENGTH_LONG).show());
                        }
                        org.json.JSONObject availableUpdate = response.optJSONObject("update");
                        if (availableUpdate != null && availableUpdate.optInt("version_code") > currentVersionCode) {
                            final String updateUrl = availableUpdate.optString("apk_url", "");
                            final String updateName = availableUpdate.optString("version_name", "");
                            final String updateNotes = availableUpdate.optString("notes", "");
                            final boolean forceUpdate = availableUpdate.optBoolean("force_update", false);
                            final long updateCode = availableUpdate.optLong("version_code");
                            if (!updateUrl.isEmpty() && prefs.getLong("update_prompted_code", -1L) != updateCode) {
                                prefs.edit().putLong("update_prompted_code", updateCode).apply();
                                runOnUiThread(() -> {
                                    android.app.AlertDialog.Builder dialog = new android.app.AlertDialog.Builder(MainActivity.this)
                                        .setTitle("نسخه جدید IR_Khatary DNS • " + updateName)
                                        .setMessage(updateNotes.isEmpty() ? "نسخه جدید برنامه آماده دریافت است." : updateNotes)
                                        .setPositiveButton("دریافت به‌روزرسانی", (d, which) -> {
                                            try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(updateUrl))); }
                                            catch (Exception ex) { Toast.makeText(MainActivity.this, "لینک به‌روزرسانی باز نشد", Toast.LENGTH_LONG).show(); }
                                        });
                                    if (!forceUpdate) dialog.setNegativeButton("بعداً", null);
                                    dialog.setCancelable(!forceUpdate).show();
                                });
                            }
                        }
                        org.json.JSONObject announcement = response.optJSONObject("announcement");
                        if (announcement != null) {
                            final String announcementId = announcement.optString("id", "");
                            final String announcementTitle = announcement.optString("title", "خبر جدید IR_Khatary");
                            final String announcementMessage = announcement.optString("message", "");
                            if (!announcementId.isEmpty() && !announcementMessage.isEmpty()) {
                                if (prefs.getBoolean("announcement_shown_" + announcementId, false)) {
                                    acknowledgeAnnouncement(announcementId, stableInstallId);
                                } else if (appForeground) {
                                    runOnUiThread(() -> {
                                        if (isFinishing() || isDestroyed()) return;
                                        new android.app.AlertDialog.Builder(MainActivity.this)
                                            .setTitle(announcementTitle)
                                            .setMessage(announcementMessage)
                                            .setPositiveButton("متوجه شدم", (dialog, which) -> dialog.dismiss())
                                            .setCancelable(false)
                                            .show();
                                        prefs.edit().putBoolean("announcement_shown_" + announcementId, true).apply();
                                        acknowledgeAnnouncement(announcementId, stableInstallId);
                                    });
                                }
                            }
                        }
                        prefs.edit().putLong("analytics_last_success", System.currentTimeMillis())
                            .putLong("analytics_last_version_code", currentVersionCode).apply();
                    }
                } catch (Exception ignored) {
                    // Retry on a later app launch; analytics must never interrupt app use.
                } finally {
                    if (connection != null) connection.disconnect();
                }
            }
        });
    }

    private void acknowledgeAnnouncement(String announcementId, String installId) {
        new Thread(() -> {
            HttpURLConnection ack = null;
            try {
                URL url = new URL("https://ir-khatary-analytics.samibamry93.workers.dev/api/v1/announcements/" + announcementId + "/ack");
                ack = (HttpURLConnection) url.openConnection();
                ack.setRequestMethod("POST");
                ack.setConnectTimeout(8000);
                ack.setReadTimeout(8000);
                ack.setDoOutput(true);
                ack.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                org.json.JSONObject body = new org.json.JSONObject();
                body.put("install_id", installId);
                byte[] bytes = body.toString().getBytes("UTF-8");
                ack.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream output = ack.getOutputStream()) {
                    output.write(bytes);
                    output.flush();
                }
                ack.getResponseCode();
            } catch (Exception ignored) {
                // The next heartbeat retries the idempotent acknowledgement.
            } finally {
                if (ack != null) ack.disconnect();
            }
        }).start();
    }

    private void requestNotificationPermissionOnFirstLaunch() {
        if (Build.VERSION.SDK_INT < 33) return;
        android.content.SharedPreferences prefs = getPreferences(MODE_PRIVATE);
        if (prefs.getBoolean("first_notification_permission_prompted", false)) return;
        prefs.edit().putBoolean("first_notification_permission_prompted", true).apply();
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, FIRST_NOTIFICATION_PERMISSION_REQUEST);
        } else {
            prefs.edit().putBoolean("notifications_enabled", true).apply();
        }
    }


    private void speedTestUpdate(final String stage, final String value) {
        runOnUiThread(new Runnable() { @Override public void run() {
            if (web != null) web.evaluateJavascript("window.onSpeedTestUpdate(" +
                org.json.JSONObject.quote(stage) + "," + org.json.JSONObject.quote(value) + ")", null);
        }});
    }

    private void speedTestFinish(final boolean success, final String message) {
        runOnUiThread(new Runnable() { @Override public void run() {
            if (web != null) web.evaluateJavascript("window.onSpeedTestFinished(" +
                success + "," + org.json.JSONObject.quote(message == null ? "" : message) + ")", null);
        }});
    }

    private void checkSpeedTestCancelled() throws InterruptedException {
        if (speedTestCancelled || Thread.currentThread().isInterrupted()) throw new InterruptedException("Speed test cancelled");
    }

    private HttpURLConnection speedTestConnection(String address) throws Exception {
        checkSpeedTestCancelled();
        HttpURLConnection c = (HttpURLConnection) new URL(address).openConnection();
        c.setConnectTimeout(12000);
        c.setReadTimeout(15000);
        c.setUseCaches(false);
        c.setRequestProperty("Cache-Control", "no-cache, no-store");
        c.setRequestProperty("Pragma", "no-cache");
        activeSpeedTestConnection = c;
        return c;
    }

    private long measureCloudflareLatency() throws Exception {
        HttpURLConnection c = null;
        long start = System.nanoTime();
        try {
            c = speedTestConnection("https://speed.cloudflare.com/__down?bytes=0&cachebust=" + System.nanoTime());
            c.setRequestMethod("GET");
            int status = c.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new java.io.IOException("HTTP " + status);
            java.io.InputStream in = c.getInputStream();
            try { byte[] buffer = new byte[256]; while (in.read(buffer) != -1) checkSpeedTestCancelled(); }
            finally { in.close(); }
            return Math.max(1L, (System.nanoTime() - start) / 1000000L);
        } finally {
            if (c != null) c.disconnect();
            activeSpeedTestConnection = null;
        }
    }

    private double measureCloudflareDownload() throws Exception {
        final int requestedBytes = 10 * 1024 * 1024;
        HttpURLConnection c = null;
        long received = 0L;
        long start = System.nanoTime();
        try {
            c = speedTestConnection("https://speed.cloudflare.com/__down?bytes=" + requestedBytes + "&cachebust=" + System.nanoTime());
            c.setRequestMethod("GET");
            int status = c.getResponseCode();
            if (status != HttpURLConnection.HTTP_OK) throw new java.io.IOException("HTTP " + status);
            java.io.InputStream in = c.getInputStream();
            try {
                byte[] buffer = new byte[32768];
                int n;
                while ((n = in.read(buffer)) != -1) {
                    checkSpeedTestCancelled();
                    received += n;
                }
            } finally { in.close(); }
            long elapsed = Math.max(1L, System.nanoTime() - start);
            if (received <= 0L) throw new java.io.IOException("Empty download response");
            return (received * 8.0d * 1000.0d) / elapsed / 1000000.0d;
        } finally {
            if (c != null) c.disconnect();
            activeSpeedTestConnection = null;
        }
    }

    private double measureCloudflareUpload() throws Exception {
        final int uploadBytes = 5 * 1024 * 1024;
        final byte[] payload = new byte[uploadBytes];
        HttpURLConnection c = null;
        long start = System.nanoTime();
        try {
            c = speedTestConnection("https://speed.cloudflare.com/__up");
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/octet-stream");
            c.setFixedLengthStreamingMode(uploadBytes);
            java.io.OutputStream out = c.getOutputStream();
            try {
                int offset = 0;
                while (offset < payload.length) {
                    checkSpeedTestCancelled();
                    int count = Math.min(32768, payload.length - offset);
                    out.write(payload, offset, count);
                    offset += count;
                }
                out.flush();
            } finally { out.close(); }
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) throw new java.io.IOException("HTTP " + status);
            java.io.InputStream in = c.getInputStream();
            try { byte[] buffer = new byte[256]; while (in.read(buffer) != -1) checkSpeedTestCancelled(); }
            finally { in.close(); }
            long elapsed = Math.max(1L, System.nanoTime() - start);
            return (uploadBytes * 8.0d * 1000.0d) / elapsed / 1000000.0d;
        } finally {
            if (c != null) c.disconnect();
            activeSpeedTestConnection = null;
        }
    }

    private void runCloudflareSpeedTest() {
        speedTestCancelled = false;
        speedTestRunning = true;
        speedTestExecutor.execute(new Runnable() { @Override public void run() {
            try {
                speedTestUpdate("status", "در حال اندازه‌گیری پینگ سرور…");
                long[] samples = new long[5];
                for (int i = 0; i < samples.length; i++) {
                    checkSpeedTestCancelled();
                    samples[i] = measureCloudflareLatency();
                }
                java.util.Arrays.sort(samples);
                speedTestUpdate("ping", String.valueOf(samples[samples.length / 2]));

                checkSpeedTestCancelled();
                speedTestUpdate("status", "در حال اندازه‌گیری سرعت دانلود…");
                double download = measureCloudflareDownload();
                speedTestUpdate("download", String.format(java.util.Locale.US, "%.2f", download));

                checkSpeedTestCancelled();
                speedTestUpdate("status", "در حال اندازه‌گیری سرعت آپلود…");
                double upload = measureCloudflareUpload();
                speedTestUpdate("upload", String.format(java.util.Locale.US, "%.2f", upload));

                speedTestUpdate("status", "آزمایش با موفقیت تمام شد");
                speedTestFinish(true, "");
            } catch (InterruptedException cancelled) {
                speedTestFinish(false, "آزمایش لغو شد");
            } catch (final Exception error) {
                final String message = speedTestCancelled ? "آزمایش لغو شد" :
                    "اتصال به سرور تست ناموفق بود؛ اینترنت را بررسی و دوباره تلاش کن.";
                speedTestFinish(false, message);
            } finally {
                speedTestRunning = false;
                activeSpeedTestConnection = null;
            }
        }});
    }

    public class Bridge {
        @android.webkit.JavascriptInterface public void startSpeedTest() {
            if (speedTestRunning) return;
            runCloudflareSpeedTest();
        }
        @android.webkit.JavascriptInterface public void cancelSpeedTest() {
            speedTestCancelled = true;
            HttpURLConnection current = activeSpeedTestConnection;
            if (current != null) current.disconnect();
        }
        @android.webkit.JavascriptInterface public String getInstallId() {
            String id = getStableDeviceId();
            return id == null ? "شناسه در دسترس نیست" : id;
        }
        @android.webkit.JavascriptInterface public String shizukuServiceStatus() {
            try { return rikka.shizuku.Shizuku.pingBinder() ? "connected" : "disconnected"; }
            catch (Throwable e) { return "disconnected"; }
        }
        @android.webkit.JavascriptInterface public String getHomeHardwareMetrics() {
            try {
                org.json.JSONObject info = new org.json.JSONObject();
                android.app.ActivityManager am = (android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                if (am != null) am.getMemoryInfo(mi);
                info.put("deviceModel", Build.MODEL == null ? "Android device" : Build.MODEL);
                info.put("manufacturer", Build.MANUFACTURER == null ? "" : Build.MANUFACTURER);
                info.put("ramTotal", mi.totalMem);
                info.put("ramAvailable", mi.availMem);
                android.os.StatFs fs = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
                long block = fs.getBlockSizeLong();
                info.put("storageTotal", fs.getBlockCountLong() * block);
                info.put("storageAvailable", fs.getAvailableBlocksLong() * block);
                android.view.Display display = ((android.view.WindowManager)getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
                info.put("refreshRate", display == null ? 0f : display.getRefreshRate());
                if (Build.VERSION.SDK_INT >= 31) {
                    info.put("socModel", Build.SOC_MODEL == null ? "" : Build.SOC_MODEL);
                    info.put("socManufacturer", Build.SOC_MANUFACTURER == null ? "" : Build.SOC_MANUFACTURER);
                } else {
                    info.put("socModel", Build.HARDWARE == null ? "" : Build.HARDWARE);
                }
                android.content.Intent battery = registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                if (battery != null) info.put("batteryTemp", battery.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0));
                return info.toString();
            } catch (Throwable e) { return ""; }
        }
        @android.webkit.JavascriptInterface public String getDeviceInfo() {
            try {
                org.json.JSONObject info = new org.json.JSONObject();
                info.put("model", Build.MODEL == null ? "Android device" : Build.MODEL);
                info.put("manufacturer", Build.MANUFACTURER == null ? "" : Build.MANUFACTURER);
                android.app.ActivityManager am = (android.app.ActivityManager)getSystemService(ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                if (am != null) am.getMemoryInfo(mi);
                info.put("ramTotal", mi.totalMem);
                info.put("ramAvailable", mi.availMem);
                android.os.StatFs fs = new android.os.StatFs(android.os.Environment.getDataDirectory().getPath());
                long block = fs.getBlockSizeLong();
                info.put("storageTotal", fs.getBlockCountLong() * block);
                info.put("storageAvailable", fs.getAvailableBlocksLong() * block);
                return info.toString();
            } catch (Throwable e) { return ""; }
        }
        @android.webkit.JavascriptInterface public String shizukuStatus() {
            try {
                if (!rikka.shizuku.Shizuku.pingBinder()) return "unavailable";
                return rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? "granted" : "denied";
            } catch (Throwable e) { return "unavailable"; }
        }
        @android.webkit.JavascriptInterface public void requestShizuku() {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    if (!rikka.shizuku.Shizuku.pingBinder()) {
                        Intent shizuku = getPackageManager().getLaunchIntentForPackage("moe.shizuku.privileged.api");
                        if (shizuku != null) startActivity(shizuku);
                        else startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://shizuku.rikka.app/")));
                        if (web != null) web.evaluateJavascript("window.onShizukuPermissionResult(false,'unavailable')", null);
                        return;
                    }
                    if (rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                        if (web != null) web.evaluateJavascript("window.onShizukuPermissionResult(true)", null);
                    } else {
                        rikka.shizuku.Shizuku.requestPermission(SHIZUKU_REQUEST_CODE);
                    }
                } catch (Throwable e) {
                    if (web != null) web.evaluateJavascript("window.onShizukuPermissionResult(false)", null);
                    Toast.makeText(MainActivity.this, "درخواست مجوز Shizuku ناموفق بود", Toast.LENGTH_LONG).show();
                }
            }});
        }
        @android.webkit.JavascriptInterface public String applyPubgFps(final int level) { return applyPubgFps(level, "global"); }
        @android.webkit.JavascriptInterface public String applyPubgFps(final int level, final String version) {
            if (level < 1 || level > 7) return "مقدار FPS نامعتبر است";
            if (shizukuStatus().equals("denied")) return "ابتدا مجوز Shizuku را بده";
            if (!shizukuStatus().equals("granted")) return "Shizuku فعال نیست";
            gfxExecutor.execute(new Runnable() { @Override public void run() {
                ShizukuFpsBridge.apply(level, version, new ShizukuFpsBridge.Result() {
                    @Override public void done(final boolean ok, final String message) {
                        runOnUiThread(new Runnable() { @Override public void run() {
                            if (web != null) web.evaluateJavascript("window.onFpsResult(" + ok + "," + org.json.JSONObject.quote(message) + ")", null);
                        }});
                    }
                });
            }});
            return "pending";
        }
        private byte[] loadQualityProfile(String quality) throws Exception {
            String file;
            if ("flash".equalsIgnoreCase(quality)) file = "ActiveFLASH.sav";
            else if ("super_smooth".equalsIgnoreCase(quality)) file = "ActiveSuper Smooth.sav";
            else if ("smooth".equalsIgnoreCase(quality)) file = "ActiveSmooth.sav";
            else if ("balanced".equalsIgnoreCase(quality)) file = "ActiveBALANCED.sav";
            else if ("hd".equalsIgnoreCase(quality)) file = "ActiveHD.sav";
            else if ("hdr".equalsIgnoreCase(quality)) file = "ActiveHDR.sav";
            else if ("ultra".equalsIgnoreCase(quality)) file = "ActiveUltra HD.sav";
            else throw new IllegalArgumentException("کیفیت انتخاب‌شده معتبر نیست");
            java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(getAssets().open("PUBG_ActiveSAV_profiles(1).zip"));
            try {
                java.util.zip.ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (("profiles/" + file).equals(entry.getName())) {
                        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
                        byte[] buffer = new byte[8192]; int n;
                        while ((n = zip.read(buffer)) != -1) out.write(buffer, 0, n);
                        zip.closeEntry();
                        return out.toByteArray();
                    }
                    zip.closeEntry();
                }
                throw new java.io.FileNotFoundException("profiles/" + file + " در profiles.zip نیست");
            } finally { zip.close(); }
        }
        @android.webkit.JavascriptInterface public String applyPubgRenderQuality(final String version, final String quality) {
            if (shizukuStatus().equals("denied")) return "ابتدا مجوز Shizuku را بده";
            if (!shizukuStatus().equals("granted")) return "Shizuku فعال نیست";
            gfxExecutor.execute(new Runnable() { @Override public void run() {
                try {
                    final byte[] profile = loadQualityProfile(quality);
                    ShizukuFpsBridge.applyRenderQuality(version, quality, profile, new ShizukuFpsBridge.Result() {
                        @Override public void done(final boolean ok, final String message) {
                            runOnUiThread(new Runnable() { @Override public void run() {
                                if (web != null) web.evaluateJavascript("window.onRenderQualityResult(" + ok + "," + org.json.JSONObject.quote(message) + ")", null);
                            }});
                        }
                    });
                } catch (Throwable e) {
                    final String message = "پروفایل کیفیت در برنامه پیدا نشد یا خواندن آن ناموفق بود: " + e.getMessage();
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (web != null) web.evaluateJavascript("window.onRenderQualityResult(false," + org.json.JSONObject.quote(message) + ")", null);
                    }});
                }
            }});
            return "pending";
        }
        @android.webkit.JavascriptInterface public String applyPubgAudioQuality(String version, String quality) {
            return "این نسخه از Active.sav مقدار قابل‌تأییدی برای کیفیت صدای LOW/MEDIUM/HIGH ندارد؛ برای جلوگیری از خرابی فایل هیچ تغییری انجام نشد.";
        }
        @android.webkit.JavascriptInterface public String applyPubgFlashQuality() { return applyPubgFlashQuality("global"); }
        @android.webkit.JavascriptInterface public String applyPubgFlashQuality(final String version) {
            if (shizukuStatus().equals("denied")) return "ابتدا مجوز Shizuku را بده";
            if (!shizukuStatus().equals("granted")) return "Shizuku فعال نیست";
            gfxExecutor.execute(new Runnable() { @Override public void run() {
                try {
                    final byte[] profile = loadQualityProfile("flash");
                    ShizukuFpsBridge.applyRenderQuality(version, "flash", profile, new ShizukuFpsBridge.Result() {
                        @Override public void done(final boolean ok, final String message) {
                            runOnUiThread(new Runnable() { @Override public void run() {
                                if (web != null) web.evaluateJavascript("window.onFlashQualityResult(" + ok + "," + org.json.JSONObject.quote(message) + ")", null);
                            }});
                        }
                    });
                } catch (Throwable e) {
                    final String message = "پروفایل FLASH در برنامه پیدا نشد یا خواندن آن ناموفق بود: " + e.getMessage();
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (web != null) web.evaluateJavascript("window.onFlashQualityResult(false," + org.json.JSONObject.quote(message) + ")", null);
                    }});
                }
            }});
            return "pending";
        }
        @android.webkit.JavascriptInterface public boolean pubgInstalled() { return pubgInstalled("global"); }
        @android.webkit.JavascriptInterface public boolean pubgInstalled(final String version) {
            try { getPackageManager().getPackageInfo(ShizukuFpsBridge.packageForVersion(version), 0); return true; }
            catch (PackageManager.NameNotFoundException e) { return false; }
        }
        @android.webkit.JavascriptInterface public String checkPubgSave() { return checkPubgSave("global"); }
        @android.webkit.JavascriptInterface public String checkPubgSave(final String version) {
            if (!shizukuStatus().equals("granted")) return "ابتدا Shizuku را اجرا و مجوز آن را بده.";
            gfxExecutor.execute(new Runnable() { @Override public void run() {
                ShizukuFpsBridge.checkFile(version, new ShizukuFpsBridge.Result() {
                    @Override public void done(final boolean ok, final String message) {
                        runOnUiThread(new Runnable() { @Override public void run() {
                            if (web != null) web.evaluateJavascript("window.onFpsFileCheck(" + ok + "," + org.json.JSONObject.quote(message) + ")", null);
                        }});
                    }
                });
            }});
            return "pending";
        }
        @android.webkit.JavascriptInterface public String getDisplayInfo() {
            try {
                org.json.JSONObject o=new org.json.JSONObject();
                android.view.Display d=((android.view.WindowManager)getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
                android.util.DisplayMetrics dm=new android.util.DisplayMetrics(); d.getRealMetrics(dm);
                o.put("model", Build.MODEL==null?"Android":Build.MODEL);
                int displayWidth=dm.widthPixels, displayHeight=dm.heightPixels;
                float hz=0f;
                if(Build.VERSION.SDK_INT>=23){
                    android.view.Display.Mode mode=d.getMode();
                    if(mode!=null){
                        displayWidth=Math.min(mode.getPhysicalWidth(),mode.getPhysicalHeight());
                        displayHeight=Math.max(mode.getPhysicalWidth(),mode.getPhysicalHeight());
                        hz=mode.getRefreshRate();
                    }
                }
                o.put("width",displayWidth); o.put("height",displayHeight);
                if(hz<=0f)hz=d.getRefreshRate();
                o.put("refreshRate",hz);
                return o.toString();
            } catch(Throwable e){return "";}
        }
        @android.webkit.JavascriptInterface public boolean canDrawIpadOverlay() {
            return Build.VERSION.SDK_INT<23 || android.provider.Settings.canDrawOverlays(MainActivity.this);
        }
        @android.webkit.JavascriptInterface public void requestIpadOverlayPermission() {
            runOnUiThread(new Runnable(){@Override public void run(){
                if(Build.VERSION.SDK_INT>=23 && !android.provider.Settings.canDrawOverlays(MainActivity.this)){
                    Intent i=new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:"+getPackageName()));
                    startActivity(i);
                }
            }});
        }
        @android.webkit.JavascriptInterface public int getIpadMaxHeight() {
            try { return ShizukuIpadViewBridge.getPhysicalMaxHeight(MainActivity.this); }
            catch (Throwable e) {
                android.view.Display d=((android.view.WindowManager)getSystemService(WINDOW_SERVICE)).getDefaultDisplay();
                android.util.DisplayMetrics dm=new android.util.DisplayMetrics(); d.getRealMetrics(dm);
                return Math.max(dm.widthPixels,dm.heightPixels);
            }
        }
        @android.webkit.JavascriptInterface public String getIpadViewStatus() {
            android.content.SharedPreferences p=getSharedPreferences("irkhatary_ipad_view",MODE_PRIVATE);
            if(!p.getBoolean("active",false))return "inactive";
            return "active|"+p.getInt("target_width",1080)+"|"+p.getInt("target_height",getIpadMaxHeight());
        }
        @android.webkit.JavascriptInterface public String enableIpadView(final int height) {
            if(!shizukuStatus().equals("granted"))return "ابتدا Shizuku را اجرا و مجوز را بده.";
            if(Build.VERSION.SDK_INT>=23&&!android.provider.Settings.canDrawOverlays(MainActivity.this))return "مجوز نمایش روی برنامه‌های دیگر فعال نیست.";
            int deviceMax=getIpadMaxHeight();
            if(height<1300||height>deviceMax)return "ارتفاع باید بین 1300 تا "+deviceMax+" پیکسل باشد.";
            ipadExecutor.execute(new Runnable(){@Override public void run(){
                try{
                    ShizukuIpadViewBridge.applyGeneric(MainActivity.this,1080,height);
                    Intent service=new Intent(MainActivity.this,FloatingIpadViewService.class);
                    service.setAction(FloatingIpadViewService.ACTION_SHOW);
                    if(Build.VERSION.SDK_INT>=26)startForegroundService(service);else startService(service);
                    runOnUiThread(new Runnable(){@Override public void run(){
                        if(web!=null)web.evaluateJavascript("window.onIpadViewResult(true,'رزولوشن 1080 × "+height+" اعمال شد؛ لوگوی شناور فعال است.',1080,"+height+")",null);
                    }});
                }catch(final Throwable e){
                    runOnUiThread(new Runnable(){@Override public void run(){
                        if(web!=null)web.evaluateJavascript("window.onIpadViewResult(false,"+org.json.JSONObject.quote(e.getMessage()==null?"خطای اعمال رزولوشن":e.getMessage())+",0,0)",null);
                    }});
                }
            }});
            return "pending";
        }
        @android.webkit.JavascriptInterface public String disableIpadView() {
            if(!shizukuStatus().equals("granted"))return "برای بازگردانی، Shizuku را فعال و مجوز آن را برقرار کن.";
            ipadExecutor.execute(new Runnable(){@Override public void run(){
                try{
                    ShizukuIpadViewBridge.restoreGeneric(MainActivity.this);
                    Intent service=new Intent(MainActivity.this,FloatingIpadViewService.class);
                    service.setAction(FloatingIpadViewService.ACTION_HIDE);startService(service);
                    runOnUiThread(new Runnable(){@Override public void run(){
                        if(web!=null)web.evaluateJavascript("window.onIpadViewRestoreResult(true,'رزولوشن اصلی بازگردانی شد.')",null);
                    }});
                }catch(final Throwable e){
                    runOnUiThread(new Runnable(){@Override public void run(){
                        if(web!=null)web.evaluateJavascript("window.onIpadViewRestoreResult(false,"+org.json.JSONObject.quote(e.getMessage()==null?"بازگردانی ناموفق بود":e.getMessage())+")",null);
                    }});
                }
            }});
            return "pending";
        }

        @android.webkit.JavascriptInterface public String getGameTurboStatus() {
            return ShizukuGameTurboBridge.getStatus(MainActivity.this).toString();
        }
        @android.webkit.JavascriptInterface public String setGameTurboEnabled(final boolean enabled) {
            if (!shizukuStatus().equals("granted")) return "ابتدا Shizuku را اجرا و مجوز آن را بده.";
            gameTurboExecutor.execute(new Runnable() { @Override public void run() {
                try {
                    final String message = ShizukuGameTurboBridge.setEnabled(MainActivity.this, enabled);
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (web != null) web.evaluateJavascript("window.onGameTurboResult(true," + org.json.JSONObject.quote(message) + ")", null);
                    }});
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (web != null) web.evaluateJavascript("window.onGameTurboResult(false," + org.json.JSONObject.quote(e.getMessage()==null?"اعمال حالت عملکرد ناموفق بود":e.getMessage()) + ")", null);
                    }});
                }
            }});
            return "pending";
        }
        @android.webkit.JavascriptInterface public String refreshGameTurbo() {
            if (!shizukuStatus().equals("granted")) return "Shizuku فعال نیست یا مجوز ندارد.";
            gameTurboExecutor.execute(new Runnable() { @Override public void run() {
                try {
                    final String metrics = ShizukuGameTurboBridge.getMetrics(MainActivity.this).toString();
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (web != null) web.evaluateJavascript("window.onGameTurboMetrics(" + metrics + ")", null);
                    }});
                } catch (final Throwable e) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        if (web != null) web.evaluateJavascript("window.onGameTurboResult(false," + org.json.JSONObject.quote(e.getMessage()==null?"خواندن وضعیت سخت‌افزار ناموفق بود":e.getMessage()) + ")", null);
                    }});
                }
            }});
            return "pending";
        }

        @android.webkit.JavascriptInterface public boolean getGameTurboAutoEnabled() {
            return getPreferences(MODE_PRIVATE).getBoolean("game_turbo_auto", false);
        }
        @android.webkit.JavascriptInterface public String setGameTurboAutoEnabled(final boolean enabled) {
            if (enabled && !shizukuStatus().equals("granted")) return "ابتدا Shizuku را اجرا و مجوز آن را بده.";
            getPreferences(MODE_PRIVATE).edit().putBoolean("game_turbo_auto", enabled).apply();
            if (enabled) {
                if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(MainActivity.this)) {
                    runOnUiThread(new Runnable() { @Override public void run() {
                        try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + getPackageName()))); } catch (Throwable ignored) {}
                    }});
                }
                startGameTurboWatchdog();
            } else {
                stopGameTurboWatchdog();
                if (gameTurboApplied) restoreGameTurboAfterGame();
            }
            return "ok";
        }

        @android.webkit.JavascriptInterface public String getVpnState() {
            boolean active = DnsVpnService.tunnelActive;
            long elapsed = active ? Math.max(0L, System.currentTimeMillis() - DnsVpnService.tunnelStartedAt) : 0L;
            return active + "|" + elapsed + "|" + DnsVpnService.tunnelDns1 + "|" + DnsVpnService.tunnelDns2;
        }
        @android.webkit.JavascriptInterface public void setGameOptimization(final boolean enabled) {
            runOnUiThread(new Runnable() { @Override public void run() {
                getPreferences(MODE_PRIVATE).edit().putBoolean("game_optimization", enabled).apply();
                if (enabled) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            }});
        }
        @android.webkit.JavascriptInterface public boolean getNotificationsEnabled() {
            return getPreferences(MODE_PRIVATE).getBoolean("notifications_enabled", false);
        }
        @android.webkit.JavascriptInterface public void setNotificationsEnabled(final boolean enabled) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("notifications_enabled", enabled).apply();
            if (enabled && Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                runOnUiThread(new Runnable() { @Override public void run() {
                    requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 702);
                }});
            }
            if (!enabled) {
                NotificationManager nm = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
                if (nm != null) nm.cancel(NOTIFICATION_ID);
            }
        }
        @android.webkit.JavascriptInterface public void connect(final String primary, final String secondary) {
            runOnUiThread(new Runnable() { @Override public void run() {
                Intent prep = VpnService.prepare(MainActivity.this);
                pendingPrimary = primary; pendingSecondary = secondary; pendingDoh = false;
                if (prep != null) startActivityForResult(prep, VPN_REQUEST);
                else startVpn(primary, secondary, false);
            }});
        }
        @android.webkit.JavascriptInterface public void connectDoH(final String workerUrl) {
            runOnUiThread(new Runnable() { @Override public void run() {
                if (!isAllowedDohUrl(workerUrl)) { Toast.makeText(MainActivity.this, "سرور DoH انتخاب‌شده معتبر نیست", Toast.LENGTH_LONG).show(); return; }
                pendingDohUrl = workerUrl;
                Intent prep = VpnService.prepare(MainActivity.this);
                pendingPrimary = "10.7.0.1"; pendingSecondary = "10.7.0.1"; pendingDoh = true;
                if (prep != null) startActivityForResult(prep, VPN_REQUEST);
                else startVpn(pendingPrimary, pendingSecondary, true);
            }});
        }
        private boolean isAllowedDohUrl(String value) {
            return "https://ir-khatary-dns.samibamry93.workers.dev/dns-query".equals(value)
                || "https://ir-khatary-dns2.sjadbamry424.workers.dev/dns-query".equals(value)
                || "https://ir-khatary-dns3.usdt1-000-000-000.workers.dev/dns-query".equals(value)
                || "https://ir-khatary-dns4.amirbamry138800.workers.dev/dns-query".equals(value)
                || "https://ir-khatary-dns5.jhfbhhghhfhh.workers.dev/dns-query".equals(value)
                || "https://ir-khatary-dns6.sajadbamry1382.workers.dev/dns-query".equals(value)
                || "https://ir-khatary-dns7.khatary-ir.workers.dev/dns-query".equals(value);
        }
        @android.webkit.JavascriptInterface public void disconnect() {
            runOnUiThread(new Runnable() { @Override public void run() {
                Intent i = new Intent(MainActivity.this, DnsVpnService.class);
                i.setAction(DnsVpnService.ACTION_STOP);
                startService(i);
            }});
        }
        @android.webkit.JavascriptInterface public void openFreeVpn() {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    Intent app = getPackageManager().getLaunchIntentForPackage("ch.protonvpn.android");
                    if (app != null) {
                        startActivity(app);
                    } else {
                        Intent webIntent = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://protonvpn.com/free-vpn"));
                        startActivity(webIntent);
                    }
                } catch (Exception e) {
                    Toast.makeText(MainActivity.this, "برای VPN رایگان، Proton VPN را از وب‌سایت رسمی نصب کن", Toast.LENGTH_LONG).show();
                }
            }});
        }
        @android.webkit.JavascriptInterface public String getPubgIcon() {
            try {
                android.graphics.drawable.Drawable d = getPackageManager().getApplicationIcon("com.tencent.ig");
                int size = 144;
                android.graphics.Bitmap bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
                android.graphics.Canvas canvas = new android.graphics.Canvas(bitmap);
                d.setBounds(0, 0, size, size);
                d.draw(canvas);
                java.io.ByteArrayOutputStream stream = new java.io.ByteArrayOutputStream();
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream);
                bitmap.recycle();
                return android.util.Base64.encodeToString(stream.toByteArray(), android.util.Base64.NO_WRAP);
            } catch (Exception e) { return ""; }
        }
        @android.webkit.JavascriptInterface public void launchPubg() { launchPubg("global"); }
        @android.webkit.JavascriptInterface public void launchPubg(final String version) {
            runOnUiThread(new Runnable() { @Override public void run() {
                final String packageName = ShizukuFpsBridge.packageForVersion(version);
                try {
                    Intent launch = getPackageManager().getLaunchIntentForPackage(packageName);
                    if (launch != null) startActivity(launch);
                    else {
                        Intent market = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=" + packageName));
                        try { startActivity(market); }
                        catch (Exception noStore) { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + packageName))); }
                    }
                } catch (Exception ignored) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=" + packageName))); }
                    catch (Exception ignoredAgain) {}
                }
            }});
        }
        @android.webkit.JavascriptInterface public void scanDns(final String address) {
            scanner.execute(new Runnable() { @Override public void run() {
                long start = android.os.SystemClock.elapsedRealtime();
                boolean ok = false;
                int latency = -1;
                DatagramSocket socket = null;
                try {
                    InetAddress server = InetAddress.getByName(address);
                    java.io.ByteArrayOutputStream queryOut = new java.io.ByteArrayOutputStream();
                    queryOut.write(0x49); queryOut.write(0x52);
                    queryOut.write(0x01); queryOut.write(0x00);
                    queryOut.write(0x00); queryOut.write(0x01);
                    queryOut.write(new byte[] {0,0,0,0,0,0});
                    String[] labels = "pubgmobile.com".split("\\.");
                    for (String label : labels) {
                        byte[] part = label.getBytes("US-ASCII");
                        queryOut.write(part.length);
                        queryOut.write(part, 0, part.length);
                    }
                    queryOut.write(0);
                    queryOut.write(0); queryOut.write(1);
                    queryOut.write(0); queryOut.write(1);
                    byte[] q = queryOut.toByteArray();
                    socket = new DatagramSocket();
                    socket.setSoTimeout(1800);
                    socket.connect(server, 53);
                    socket.send(new DatagramPacket(q, q.length));
                    byte[] answer = new byte[2048];
                    DatagramPacket reply = new DatagramPacket(answer, answer.length);
                    socket.receive(reply);
                    if (reply.getLength() >= 12 && reply.getPort() == 53
                            && answer[0] == 0x49 && answer[1] == 0x52
                            && (answer[2] & 0x80) != 0
                            && (answer[3] & 0x0f) == 0
                            && (((answer[6] & 0xff) << 8) | (answer[7] & 0xff)) > 0) {
                        ok = true;
                        latency = (int)(android.os.SystemClock.elapsedRealtime() - start);
                    }
                } catch (Exception ignored) {
                    ok = false;
                } finally { if (socket != null) socket.close(); }
                final boolean result = ok;
                final int ms = latency;
                final String addr = address;
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (web != null) web.evaluateJavascript("window.onDnsScanResult(" + JSONObjectQuote(addr) + "," + result + "," + ms + ")", null);
                }});
            }});
        }

        @android.webkit.JavascriptInterface public void scanCloudflareDoh(final String workerUrl) {
            if (!isAllowedDohUrl(workerUrl)) { runOnUiThread(() -> { if (web != null) web.evaluateJavascript("window.onDohPingResult(false,-1)", null); }); return; }
            scanner.execute(new Runnable() { @Override public void run() {
                long start = android.os.SystemClock.elapsedRealtime();
                boolean ok = false;
                int latency = -1;
                HttpURLConnection connection = null;
                try {
                    byte[] query = new byte[] {0x12,0x34,0x01,0x00,0x00,0x01,0x00,0x00,0x00,0x00,0x00,0x00,0x07,0x65,0x78,0x61,0x6d,0x70,0x6c,0x65,0x03,0x63,0x6f,0x6d,0x00,0x00,0x01,0x00,0x01};
                    connection = (HttpURLConnection) new URL(workerUrl).openConnection();
                    connection.setRequestMethod("POST");
                    connection.setConnectTimeout(8000);
                    connection.setReadTimeout(8000);
                    connection.setDoOutput(true);
                    connection.setRequestProperty("Content-Type", "application/dns-message");
                    connection.setRequestProperty("Accept", "application/dns-message");
                    connection.setFixedLengthStreamingMode(query.length);
                    try (OutputStream output = connection.getOutputStream()) { output.write(query); output.flush(); }
                    if (connection.getResponseCode() == 200) {
                        String type = connection.getContentType();
                        if (type != null && type.toLowerCase(java.util.Locale.US).contains("application/dns-message")) {
                            try (java.io.InputStream input = connection.getInputStream(); java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
                                byte[] buffer = new byte[512]; int n;
                                while ((n = input.read(buffer)) != -1 && output.size() <= 4096) output.write(buffer, 0, n);
                                byte[] answer = output.toByteArray();
                                if (answer.length >= 12 && answer[0] == query[0] && answer[1] == query[1] && (answer[2] & 0x80) != 0) {
                                    ok = true;
                                    latency = (int)(android.os.SystemClock.elapsedRealtime() - start);
                                }
                            }
                        }
                    }
                } catch (Exception ignored) { ok = false; }
                finally { if (connection != null) connection.disconnect(); }
                final boolean result = ok; final int ms = latency;
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (web != null) web.evaluateJavascript("window.onDohPingResult(" + result + "," + ms + ")", null);
                }});
            }});
        }
        @android.webkit.JavascriptInterface public String appVersion() { return "2.1"; }
        @android.webkit.JavascriptInterface public void openTelegram() { runOnUiThread(new Runnable() { @Override public void run() { try { startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://t.me/IR_Khatary_DNS"))); } catch (Exception ignored) {} }}); }
        @android.webkit.JavascriptInterface public void openAdUrl(final String url) {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    android.net.Uri uri = android.net.Uri.parse(url);
                    if ("https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null) {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    }
                } catch (Exception ignored) {}
            }});
        }
        @android.webkit.JavascriptInterface public void openUrl(final String url) {
            runOnUiThread(new Runnable() { @Override public void run() {
                try {
                    android.net.Uri uri = android.net.Uri.parse(url);
                    String host = uri.getHost();
                    if ("https".equalsIgnoreCase(uri.getScheme()) && host != null && (host.equals("instagram.com") || host.equals("www.instagram.com") || host.equals("t.me") || host.equals("rubika.ir") || host.equals("www.rubika.ir") || host.equals("ir-khatary.pages.dev"))) {
                        startActivity(new Intent(Intent.ACTION_VIEW, uri));
                    }
                } catch (Exception ignored) {}
            }});
        }
    }

    private void showStatusNotification(boolean connected) {
        // The foreground DNS service already shows the useful gaming-optimizer notification.
        // Suppress the duplicate generic “DNS connected/disconnected” status notification.
        NotificationManager nm = (NotificationManager)getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == FIRST_NOTIFICATION_PERMISSION_REQUEST) {
            boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
            getPreferences(MODE_PRIVATE).edit().putBoolean("notifications_enabled", granted).apply();
            if (web != null && Build.VERSION.SDK_INT >= 19) web.evaluateJavascript("document.getElementById(\'notifications\').checked=" + granted + ";localStorage.setItem(\'irk_notifications\',\'" + (granted ? "1" : "0") + "\');", null);
        }
        if (requestCode == 702 && grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            if (getPreferences(MODE_PRIVATE).getBoolean("notifications_enabled", false)) showStatusNotification(false);
        }
    }

    private String JSONObjectQuote(String value) { return "\"" + value.replace("\\\\", "\\\\\\\\").replace("\"", "\\\\\"") + "\""; }

    private void startVpn(String primary, String secondary, boolean doh) {
        Intent i = new Intent(this, DnsVpnService.class);
        i.setAction(DnsVpnService.ACTION_START);
        i.putExtra(DnsVpnService.EXTRA_DNS1, primary);
        i.putExtra(DnsVpnService.EXTRA_DNS2, secondary);
        i.putExtra(DnsVpnService.EXTRA_DOH, doh);
        i.putExtra(DnsVpnService.EXTRA_DOH_URL, pendingDohUrl);
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == VPN_REQUEST) {
            if (resultCode == RESULT_OK) startVpn(pendingPrimary, pendingSecondary, pendingDoh);
            else Toast.makeText(this, "برای اتصال باید مجوز VPN را تأیید کنید", Toast.LENGTH_LONG).show();
        }
    }
    private boolean hasValidatedInternet() {
        try {
            ConnectivityManager cm = (ConnectivityManager)getSystemService(CONNECTIVITY_SERVICE);
            if (cm == null) return false;
            if (Build.VERSION.SDK_INT >= 23) {
                Network n = cm.getActiveNetwork();
                NetworkCapabilities caps = n == null ? null : cm.getNetworkCapabilities(n);
                return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
            }
            android.net.NetworkInfo info = cm.getActiveNetworkInfo();
            return info != null && info.isConnected();
        } catch (Throwable ignored) { return false; }
    }

    private void startGameTurboWatchdog() {
        if (gameTurboMonitorTask != null) return;
        try { gameTurboApplied = ShizukuGameTurboBridge.getStatus(this).optBoolean("active", false); } catch (Throwable ignored) {}
        gameTurboGameSeen = false; gameTurboWasForeground = false; gameTurboMissingChecks = 0;
        gameTurboMonitorTask = new Runnable() {
            @Override public void run() {
                if (!getPreferences(MODE_PRIVATE).getBoolean("game_turbo_auto", false)) { stopGameTurboWatchdog(); return; }
                if (!"granted".equals(shizukuStatusSafe()) || gameTurboMonitorBusy) {
                    gameTurboHandler.postDelayed(this, 3000L); return;
                }
                gameTurboMonitorBusy = true;
                gameTurboExecutor.execute(new Runnable() { @Override public void run() {
                    String top = ""; boolean running = false;
                    try {
                        top = ShizukuGameTurboBridge.getTopPackage();
                        String[] packages = {"com.tencent.ig","com.pubg.krmobile","com.pubg.imobile","com.vng.pubgmobile"};
                        for (String pkg : packages) if (ShizukuGameTurboBridge.isPackageRunning(pkg)) { running = true; break; }
                    } catch (Throwable ignored) {}
                    final String foreground = top; final boolean gameRunning = running;
                    runOnUiThread(new Runnable() { @Override public void run() {
                        gameTurboMonitorBusy = false;
                        if (!getPreferences(MODE_PRIVATE).getBoolean("game_turbo_auto", false)) return;
                        boolean gameForeground = foreground != null && (
                            foreground.equals("com.tencent.ig") || foreground.startsWith("com.tencent.ig:")
                            || foreground.equals("com.pubg.krmobile") || foreground.equals("com.pubg.imobile")
                            || foreground.equals("com.vng.pubgmobile"));
                        if (gameForeground) {
                            boolean newGameEntry = !gameTurboWasForeground;
                            gameTurboWasForeground = true;
                            gameTurboGameSeen = true; gameTurboMissingChecks = 0;
                            if (newGameEntry && gameTurboApplied) showGameTurboOverlay();
                            if (!gameTurboApplied) applyGameTurboForGame();
                        } else {
                            gameTurboWasForeground = false;
                            if ((gameTurboGameSeen || gameTurboApplied) && !gameRunning) {
                            gameTurboMissingChecks++;
                            if (gameTurboMissingChecks >= 3) {
                                gameTurboGameSeen = false; gameTurboMissingChecks = 0;
                                if (gameTurboApplied) restoreGameTurboAfterGame();
                            }
                            } else if (gameRunning) gameTurboMissingChecks = 0;
                        }
                        if (gameTurboMonitorTask != null) gameTurboHandler.postDelayed(gameTurboMonitorTask, 3000L);
                    }});
                }});
            }
        };
        gameTurboHandler.postDelayed(gameTurboMonitorTask, 1800L);
    }

    private String shizukuStatusSafe() {
        try {
            if (!rikka.shizuku.Shizuku.pingBinder()) return "unavailable";
            return rikka.shizuku.Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED ? "granted" : "denied";
        } catch (Throwable ignored) { return "unavailable"; }
    }

    private void stopGameTurboWatchdog() {
        if (gameTurboMonitorTask != null) gameTurboHandler.removeCallbacks(gameTurboMonitorTask);
        gameTurboMonitorTask = null; gameTurboMonitorBusy = false;
        gameTurboGameSeen = false; gameTurboWasForeground = false; gameTurboMissingChecks = 0;
    }

    private void applyGameTurboForGame() {
        if (gameTurboApplied) return;
        gameTurboExecutor.execute(new Runnable() { @Override public void run() {
            try {
                ShizukuGameTurboBridge.setEnabled(MainActivity.this, true);
                gameTurboApplied = true;
                runOnUiThread(new Runnable() { @Override public void run() {
                    showGameTurboOverlay();
                    if (web != null) web.evaluateJavascript("if(window.onAutoGameTurboChanged){window.onAutoGameTurboChanged(true)}", null);
                }});
            } catch (Throwable e) {
                final String message = e.getMessage() == null ? "اعمال توربو ناموفق بود" : e.getMessage();
                runOnUiThread(new Runnable() { @Override public void run() {
                    if (web != null) web.evaluateJavascript("if(window.onAutoGameTurboError){window.onAutoGameTurboError(" + JSONObjectQuote(message) + ")}", null);
                }});
            }
        }});
    }

    private void restoreGameTurboAfterGame() {
        if (!gameTurboApplied) return;
        gameTurboExecutor.execute(new Runnable() { @Override public void run() {
            try {
                ShizukuGameTurboBridge.setEnabled(MainActivity.this, false);
                gameTurboApplied = false;
                runOnUiThread(new Runnable() { @Override public void run() {
                    removeGameTurboOverlay();
                    if (web != null) web.evaluateJavascript("if(window.onAutoGameTurboChanged){window.onAutoGameTurboChanged(false)}", null);
                }});
            } catch (Throwable e) { gameTurboApplied = false; android.util.Log.e("IR_Khatary", "Game Turbo restore failed", e); }
        }});
    }

    private void showGameTurboOverlay() {
        if (Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.canDrawOverlays(this)) return;
        runOnUiThread(new Runnable() { @Override public void run() {
            try {
                removeGameTurboOverlay();
                TextView label = new TextView(MainActivity.this);
                label.setText("توربو گیم فعال شد\\n(حداکثر CPU)");
                label.setTextColor(Color.WHITE); label.setTextSize(12f);
                label.setTypeface(Typeface.DEFAULT, Typeface.BOLD); label.setGravity(Gravity.CENTER);
                label.setPadding(8, 4, 8, 4);
                GradientDrawable bg = new GradientDrawable(); bg.setColor(0xe9101b3d);
                bg.setCornerRadius(14f); bg.setStroke(2, 0xff00cfff); label.setBackground(bg); label.setElevation(12f);
                int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                    WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.RIGHT; lp.x = 12; lp.y = 96;
                lp.width = dp(116); lp.height = dp(58);
                WindowManager wm = (WindowManager)getSystemService(WINDOW_SERVICE);
                if (wm != null) { wm.addView(label, lp); gameTurboOverlay = label; }
                gameTurboHandler.removeCallbacks(hideGameTurboOverlay);
                gameTurboHandler.postDelayed(hideGameTurboOverlay, 4500L);
            } catch (Throwable ignored) {}
        }});
    }

    private int dp(float value) { return (int)(value * getResources().getDisplayMetrics().density + 0.5f); }

    private void removeGameTurboOverlay() {
        try {
            if (gameTurboOverlay != null) {
                WindowManager wm = (WindowManager)getSystemService(WINDOW_SERVICE);
                if (wm != null) wm.removeView(gameTurboOverlay);
            }
        } catch (Throwable ignored) {}
        gameTurboOverlay = null;
    }

    private void startIpadWatchdog(final String targetPackage) {
        if (ipadMonitorTask != null) return;
        ipadMonitorStartedAt = android.os.SystemClock.elapsedRealtime();
        ipadGameSeen = false;
        ipadAwayChecks = 0;
        ipadMonitorTask = new Runnable() {
            @Override public void run() {
                if (!ShizukuIpadViewBridge.isActive(MainActivity.this)) { stopIpadWatchdog(); return; }
                if (ipadMonitorBusy || !rikka.shizuku.Shizuku.pingBinder()
                        || rikka.shizuku.Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                    ipadHandler.postDelayed(this, 2500L);
                    return;
                }
                ipadMonitorBusy = true;
                ipadExecutor.execute(new Runnable() { @Override public void run() {
                    String top = "";
                    try { top = ShizukuIpadViewBridge.topPackage(); } catch (Throwable ignored) {}
                    final String foreground = top;
                    runOnUiThread(new Runnable() { @Override public void run() {
                        ipadMonitorBusy = false;
                        if (!ShizukuIpadViewBridge.isActive(MainActivity.this)) { stopIpadWatchdog(); return; }
                        if (targetPackage.equals(foreground)) {
                            ipadGameSeen = true;
                            ipadAwayChecks = 0;
                        } else if (!foreground.isEmpty()) {
                            long elapsed = android.os.SystemClock.elapsedRealtime() - ipadMonitorStartedAt;
                            if (ipadGameSeen || (getPackageName().equals(foreground) && elapsed > 10000L)) ipadAwayChecks++;
                            if (ipadAwayChecks >= 2) {
                                restoreIpadAutomatically();
                                return;
                            }
                        }
                        ipadHandler.postDelayed(ipadMonitorTask, 2500L);
                    }});
                }});
            }
        };
        ipadHandler.postDelayed(ipadMonitorTask, 2500L);
    }

    private void restoreIpadAutomatically() {
        if (ipadRestoring) return;
        ipadRestoring = true;
        ipadExecutor.execute(new Runnable() { @Override public void run() {
            try {
                ShizukuIpadViewBridge.restore(MainActivity.this);
                runOnUiThread(new Runnable() { @Override public void run() {
                    ipadRestoring = false;
                    stopIpadWatchdog();
                    if (web != null) web.evaluateJavascript("if(window.onIpadViewAutoRestored){window.onIpadViewAutoRestored();}", null);
                }});
            } catch (Throwable e) {
                runOnUiThread(new Runnable() { @Override public void run() {
                    ipadRestoring = false;
                    if (ipadMonitorTask != null) ipadHandler.postDelayed(ipadMonitorTask, 3500L);
                }});
            }
        }});
    }

    private void stopIpadWatchdog() {
        if (ipadMonitorTask != null) ipadHandler.removeCallbacks(ipadMonitorTask);
        ipadMonitorTask = null;
        ipadMonitorBusy = false;
        ipadRestoring = false;
    }

    @Override public void onConfigurationChanged(android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // Keep the existing WebView instance and its JavaScript state when wm size changes.
        if (web != null && pageLoaded) {
            web.evaluateJavascript("if(window.ipadRefresh){window.ipadRefresh();}", null);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        appForeground = true;
        if (getPreferences(MODE_PRIVATE).getBoolean("game_turbo_auto", false)) startGameTurboWatchdog();
        liveHandler.removeCallbacks(liveHeartbeat);
        if (pageLoaded && web != null) {
            web.evaluateJavascript("if(window.syncVpnState){window.syncVpnState();}if(window.gfxRefresh){window.gfxRefresh();}if(window.ipadRefresh){window.ipadRefresh();}", null);
        }
        sendAnalyticsHeartbeat();
        liveHandler.postDelayed(liveHeartbeat, ANALYTICS_INTERVAL_MS);
        // Global iPad View remains active while the floating controller is enabled.
        // Do not restore it merely because the user returns to this app.
    }

    @Override protected void onPause() {
        appForeground = false;
        liveHandler.removeCallbacks(liveHeartbeat);
        getPreferences(MODE_PRIVATE).edit().putLong("analytics_last_success", 0L).apply();
        sendAnalyticsHeartbeat();
        super.onPause();
    }

    @Override protected void onDestroy() {
        liveHandler.removeCallbacks(liveHeartbeat);
        gameTurboHandler.removeCallbacks(hideGameTurboOverlay);
        removeGameTurboOverlay();
        stopGameTurboWatchdog();
        try { rikka.shizuku.Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener); } catch (Exception ignored) {}
        gfxExecutor.shutdownNow();
        analyticsExecutor.shutdown();
        try { unregisterReceiver(stateReceiver); } catch (Exception ignored) {}
        if (web != null) web.destroy();
        super.onDestroy();
    }
}
