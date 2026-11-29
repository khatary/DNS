package com.irkhatary.dns;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.app.NotificationCompat;
import android.content.pm.ServiceInfo;
import com.pedro.common.ConnectChecker;
import com.pedro.common.VideoCodec;
import com.pedro.encoder.input.sources.audio.AudioSource;
import com.pedro.encoder.input.sources.audio.InternalAudioSource;
import com.pedro.encoder.input.sources.audio.MicrophoneSource;
import com.pedro.encoder.input.sources.audio.MixAudioSource;
import com.pedro.encoder.input.sources.audio.NoAudioSource;
import com.pedro.encoder.input.sources.video.NoVideoSource;
import com.pedro.encoder.input.sources.video.ScreenSource;
import com.pedro.library.generic.GenericStream;
import com.pedro.library.base.recording.RecordController;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ScreenCaptureService extends Service implements ConnectChecker {
    public static final String ACTION_START = "com.irkhatary.dns.CAPTURE_START";
    public static final String ACTION_STOP = "com.irkhatary.dns.CAPTURE_STOP";
    public static final String ACTION_PAUSE = "com.irkhatary.dns.CAPTURE_PAUSE";
    public static final String ACTION_RESUME = "com.irkhatary.dns.CAPTURE_RESUME";
    public static final String ACTION_SHOW_OVERLAY = "com.irkhatary.dns.CAPTURE_SHOW_OVERLAY";
    public static final String ACTION_HIDE_OVERLAY = "com.irkhatary.dns.CAPTURE_HIDE_OVERLAY";
    public static final String EXTRA_RESULT = "projection_result";
    public static final String EXTRA_DATA = "projection_data";
    public static final String EXTRA_MODE = "capture_mode";
    public static final String EXTRA_CONFIG = "capture_config";
    private static final String CHANNEL = "irk_capture";
    private static final int NOTIFY_ID = 9184;
    private static volatile String state = "idle";
    private static volatile String lastSavedUri = "";
    public static volatile ScreenCaptureService INSTANCE;
    private GenericStream stream;
    private MediaProjection projection;
    private String mode = "record";
    private String recordPath = "";
    private WindowManager windowManager;
    private View overlayView;
    private TextView overlayBall;
    private TextView overlayTimer;
    private TextView overlayPauseButton;
    private TextView dismissTarget;
    private LinearLayout overlayMenu;
    private final Handler overlayHandler = new Handler(Looper.getMainLooper());
    private Runnable overlayTicker;
    private long overlayStartedAt;
    private long overlayPausedAt;
    private long overlayPausedTotal;
    private boolean stopped = false;
    private boolean overlayEnabled = true;

    public static String getState() { return state; }
    public static String getLastSavedUri() { return lastSavedUri; }

    @Override public void onCreate() {
        super.onCreate();
        INSTANCE = this;
        windowManager = (WindowManager)getSystemService(WINDOW_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "IR_Khatary Recorder", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Screen recording and live streaming controls");
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        String action = intent.getAction();
        if (ACTION_SHOW_OVERLAY.equals(action)) {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(NOTIFY_ID, notification("Floating recorder controls ready"),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(NOTIFY_ID, notification("Floating recorder controls ready"));
            }
            showOverlay();
            return START_STICKY;
        }
        if (ACTION_HIDE_OVERLAY.equals(action)) {
            removeOverlay();
            if (stream == null && projection == null) {
                stopForeground(true);
                stopSelf();
            }
            return START_NOT_STICKY;
        }
        if (ACTION_STOP.equals(action)) { stopCapture(); return START_NOT_STICKY; }
        if (ACTION_PAUSE.equals(action)) { pauseRecording(); return START_NOT_STICKY; }
        if (ACTION_RESUME.equals(action)) { resumeRecording(); return START_NOT_STICKY; }
        if (!ACTION_START.equals(action)) return START_NOT_STICKY;

        stopped = false;
        mode = intent.getStringExtra(EXTRA_MODE) == null ? "record" : intent.getStringExtra(EXTRA_MODE);
        state = "starting";
        String configText = intent.getStringExtra(EXTRA_CONFIG);
        int resultCode = intent.getIntExtra(EXTRA_RESULT, 0);
        Intent resultData = intent.getParcelableExtra(EXTRA_DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            if (Build.VERSION.SDK_INT >= 34) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            try {
                JSONObject cfg = new JSONObject(configText == null ? "{}" : configText);
                String audio = cfg.optString("audio", "sys");
                if (("mic".equals(audio) || "both".equals(audio)) && Build.VERSION.SDK_INT >= 30) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            } catch (Exception ignored) {}
            startForeground(NOTIFY_ID, notification("Preparing screen capture"), type);
        } else startForeground(NOTIFY_ID, notification("Preparing screen capture"));

        try {
            if (resultData == null) throw new IllegalArgumentException("Screen-capture permission data is missing");
            MediaProjectionManager manager = (MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = manager.getMediaProjection(resultCode, resultData);
            if (projection == null) throw new IllegalStateException("Android did not grant screen capture");
            JSONObject cfg = new JSONObject(configText == null ? "{}" : configText);
            overlayEnabled = cfg.optBoolean("overlay", true);
            prepare(cfg);
            if ("stream".equals(mode)) {
                String server = cfg.optString("server", "").trim();
                String key = cfg.optString("key", "").trim();
                if (server.isEmpty() || key.isEmpty()) throw new IllegalArgumentException("RTMP server and stream key are required");
                String endpoint = server.endsWith("/") ? server + key : server + "/" + key;
                stream.startStream(endpoint);
                state = "connecting";
                updateNotification("Connecting to live platform");
            } else {
                File base = getExternalFilesDir(Environment.DIRECTORY_MOVIES);
                if (base == null) throw new IllegalStateException("Movie storage is unavailable");
                File folder = new File(base, "IR_Khatary");
                if (!folder.exists() && !folder.mkdirs()) throw new IllegalStateException("Cannot create temporary recording folder");
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                recordPath = new File(folder, "IR_Khatary_" + stamp + ".mp4").getAbsolutePath();
                stream.startRecord(recordPath, "none".equals(cfg.optString("audio", "sys")) ? RecordController.RecordTracks.VIDEO : RecordController.RecordTracks.ALL, new RecordController.Listener() {
                    @Override public void onStatusChange(RecordController.Status status) {
                        if (status == RecordController.Status.RECORDING) {
                            ScreenCaptureService.state = "recording";
                            overlayStartedAt = SystemClock.elapsedRealtime();
                            overlayPausedAt = 0L;
                            overlayPausedTotal = 0L;
                            if (overlayPauseButton != null) overlayPauseButton.setText("Ⅱ");
                            updateNotification("Recording screen");
                            showOverlay();
                        }
                    }
                    @Override public void onNewBitrate(long bitrate) {}
                });
                state = "recording";
                overlayStartedAt = SystemClock.elapsedRealtime();
                overlayPausedAt = 0L;
                overlayPausedTotal = 0L;
                if (overlayPauseButton != null) overlayPauseButton.setText("Ⅱ");
                updateNotification("Recording screen");
                showOverlay();
            }
        } catch (Throwable e) {
            state = "error:" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            stopCapture();
        }
        return START_NOT_STICKY;
    }

    private void prepare(JSONObject cfg) throws Exception {
        int requestedHeight = cfg.optInt("res", 0);
        int fps = Math.max(15, Math.min(120, cfg.optInt("fps", 30)));
        int bitrateMbps = Math.max(2, Math.min(48, cfg.optInt("br", 6)));
        DisplayMetrics dm = new DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(dm);
        int sw = Math.max(2, dm.widthPixels), sh = Math.max(2, dm.heightPixels);
        String orientation = cfg.optString("ori", "auto");
        boolean portrait = "port".equals(orientation) || ("auto".equals(orientation) && sh > sw);
        if ("land".equals(orientation)) portrait = false;
        int longSide = Math.max(sw, sh), shortSide = Math.min(sw, sh);
        // For portrait phones, the selected 720p/1080p value is the short
        // edge of the encoded frame. Scale from the short edge (not the long
        // edge); the old calculation reduced 720p to roughly 324x720 on a
        // 720x1600 display. Preserve the full screen aspect ratio and never upscale.
        int targetShortSide = requestedHeight <= 0 ? shortSide :
            Math.min(shortSide, requestedHeight);
        float scale = (float) targetShortSide / (float) shortSide;
        int width = Math.max(2, ((int)Math.round(longSide * scale)) & ~1);
        int height = Math.max(2, ((int)Math.round(shortSide * scale)) & ~1);
        int rotation = portrait ? 90 : 0;
        String audio = cfg.optString("audio", "sys");
        AudioSource audioSource;
        if ("mic".equals(audio)) audioSource = new MicrophoneSource(android.media.MediaRecorder.AudioSource.DEFAULT);
        else if ("both".equals(audio) && Build.VERSION.SDK_INT >= 29) audioSource = new MixAudioSource(projection, null, android.media.MediaRecorder.AudioSource.DEFAULT);
        else audioSource = new NoAudioSource();

        // Install ScreenSource before prepareVideo. StreamBase initializes the selected
        // source inside prepareVideo; swapping it after preparation leaves it uninitialized.
        stream = new GenericStream(this, this, new NoVideoSource(), new NoAudioSource());
        stream.changeVideoSource(new ScreenSource(this, projection));
        if ("mic".equals(audio)) stream.changeAudioSource(new MicrophoneSource(android.media.MediaRecorder.AudioSource.DEFAULT));
        else if ("both".equals(audio) && Build.VERSION.SDK_INT >= 29) stream.changeAudioSource(new MixAudioSource(projection, null, android.media.MediaRecorder.AudioSource.DEFAULT));
        else if ("sys".equals(audio) && Build.VERSION.SDK_INT >= 29) stream.changeAudioSource(new InternalAudioSource(projection, new MediaProjection.Callback() {}));
        if ("hevc".equals(cfg.optString("codec", "h264"))) stream.setVideoCodec(VideoCodec.H265);
        stream.getGlInterface().setForceRender(true, fps);
        if (!stream.prepareVideo(width, height, bitrateMbps * 1000000, fps, 2, rotation))
            throw new IllegalStateException("Video encoder preparation failed; lower resolution or FPS and retry");
        if (!stream.prepareAudio(44100, true, 128000, true, true))
            throw new IllegalStateException("Audio encoder preparation failed");
    }

    private Notification notification(String text) {
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = open == null ? null : PendingIntent.getActivity(this, 0, open,
            (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0) | PendingIntent.FLAG_UPDATE_CURRENT);
        Intent pauseIntent = new Intent(this, ScreenCaptureService.class).setAction("paused".equals(state) ? ACTION_RESUME : ACTION_PAUSE);
        Intent stopIntent = new Intent(this, ScreenCaptureService.class).setAction(ACTION_STOP);
        int flags = (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0) | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pause = PendingIntent.getService(this, 9185, pauseIntent, flags);
        PendingIntent stop = PendingIntent.getService(this, 9186, stopIntent, flags);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.presence_video_online).setContentTitle("IR_Khatary Recorder")
            .setContentText(text).setOngoing(true).setOnlyAlertOnce(true).addAction(android.R.drawable.ic_media_pause, "مکث / ادامه", pause)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "توقف و ذخیره", stop);
        if (pi != null) b.setContentIntent(pi);
        return b.build();
    }

    private void updateNotification(String text) {
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID, notification(text));
    }

    private int dp(float value) {
        return (int)(value * getResources().getDisplayMetrics().density + 0.5f);
    }

    private void showOverlay() {
        if (!overlayEnabled || overlayView != null || Build.VERSION.SDK_INT < 23 || !Settings.canDrawOverlays(this)) return;
        try {
            LinearLayout root = new LinearLayout(this);
            root.setGravity(Gravity.CENTER_VERTICAL);
            root.setOrientation(LinearLayout.HORIZONTAL);
            GradientDrawable shell = new GradientDrawable();
            shell.setColor(0xee101827);
            shell.setCornerRadius(dp(28));
            shell.setStroke(dp(1), 0xff3c547a);
            root.setBackground(shell);
            root.setPadding(dp(5), dp(5), dp(8), dp(5));

            overlayBall = new TextView(this);
            overlayBall.setText("●");
            overlayBall.setTextColor(0xffffffff);
            overlayBall.setTextSize(21);
            overlayBall.setGravity(Gravity.CENTER);
            GradientDrawable ballBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xffff5577, 0xffa90e43});
            ballBg.setShape(GradientDrawable.OVAL);
            ballBg.setStroke(dp(1), 0xffffb0c2);
            overlayBall.setBackground(ballBg);
            root.addView(overlayBall, new LinearLayout.LayoutParams(dp(46), dp(46)));

            overlayMenu = new LinearLayout(this);
            overlayMenu.setGravity(Gravity.CENTER_VERTICAL);
            overlayMenu.setOrientation(LinearLayout.HORIZONTAL);
            overlayMenu.setPadding(dp(5), 0, 0, 0);

            overlayTimer = new TextView(this);
            overlayTimer.setText("00:00");
            overlayTimer.setTextColor(0xffe8f2ff);
            overlayTimer.setTextSize(12);
            overlayTimer.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
            overlayTimer.setGravity(Gravity.CENTER);
            overlayTimer.setPadding(dp(5), 0, dp(7), 0);

            overlayPauseButton = overlayButton("Ⅱ");
            TextView stop = overlayButton("■");
            TextView collapse = overlayButton("⌄");
            overlayPauseButton.setOnClickListener(v -> {
                if (stream == null) {
                    Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        launch.putExtra("open_recorder", true);
                        startActivity(launch);
                    }
                } else if ("paused".equals(state)) resumeRecording();
                else pauseRecording();
            });
            stop.setOnClickListener(v -> stopCapture());
            collapse.setOnClickListener(v -> overlayMenu.setVisibility(View.GONE));
            overlayMenu.addView(overlayTimer);
            overlayMenu.addView(overlayPauseButton);
            overlayMenu.addView(stop);
            overlayMenu.addView(collapse);
            overlayMenu.setVisibility(View.GONE);
            root.addView(overlayMenu);

            final WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            lp.x = dp(8);
            lp.y = dp(260);

            overlayBall.setOnTouchListener(new View.OnTouchListener() {
                float downX, downY;
                int startX, startY;
                boolean moved;
                @Override public boolean onTouch(View v, MotionEvent e) {
                    if (e.getAction() == MotionEvent.ACTION_DOWN) {
                        downX=e.getRawX(); downY=e.getRawY(); startX=lp.x; startY=lp.y; moved=false;
                        return true;
                    }
                    if (e.getAction() == MotionEvent.ACTION_MOVE) {
                        int dx=(int)(e.getRawX()-downX), dy=(int)(e.getRawY()-downY);
                        if (Math.abs(dx)+Math.abs(dy)>dp(7)) moved=true;
                        if (moved) {
                            showDismissTarget();
                            lp.x=Math.max(0,startX+dx);
                            lp.y=Math.max(0,startY+dy);
                            try { windowManager.updateViewLayout(root,lp); } catch (Exception ignored) {}
                        }
                        return true;
                    }
                    if (e.getAction() == MotionEvent.ACTION_UP) {
                        if (dismissTarget != null) {
                            float cx = dmWidth() / 2f, cy = dmHeight() / 2f;
                            boolean overTarget = Math.abs(e.getRawX() - cx) < dp(76) &&
                                Math.abs(e.getRawY() - cy) < dp(76);
                            removeDismissTarget();
                            if (overTarget) {
                                removeOverlay();
                                if (stream == null && projection == null) {
                                    stopForeground(true);
                                    stopSelf();
                                }
                                return true;
                            }
                        }
                        if (!moved && overlayMenu != null) {
                            overlayMenu.setVisibility(overlayMenu.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);
                        }
                        return true;
                    }
                    return true;
                }
            });
            windowManager.addView(root, lp);
            overlayView = root;
            overlayStartedAt = "recording".equals(state) || "paused".equals(state) ? SystemClock.elapsedRealtime() : 0L;
            overlayPausedAt = 0;
            overlayPausedTotal = 0;
            overlayTicker = new Runnable() {
                @Override public void run() {
                    if (overlayTimer == null || overlayView == null) return;
                    long now = SystemClock.elapsedRealtime();
                    long elapsed = overlayStartedAt == 0L ? 0L : now - overlayStartedAt - overlayPausedTotal;
                    if (overlayPausedAt > 0) elapsed -= now - overlayPausedAt;
                    long seconds = Math.max(0, elapsed / 1000);
                    overlayTimer.setText(String.format(Locale.US, "%02d:%02d", seconds / 60, seconds % 60));
                    overlayHandler.postDelayed(this, 1000);
                }
            };
            overlayHandler.post(overlayTicker);
        } catch (Throwable ignored) {
            overlayView = null;
            overlayBall = null;
            overlayMenu = null;
            overlayTimer = null;
            overlayPauseButton = null;
        }
    }

    private int dmWidth() {
        android.util.DisplayMetrics d = new android.util.DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(d);
        return d.widthPixels;
    }

    private int dmHeight() {
        android.util.DisplayMetrics d = new android.util.DisplayMetrics();
        windowManager.getDefaultDisplay().getRealMetrics(d);
        return d.heightPixels;
    }

    private void showDismissTarget() {
        if (dismissTarget != null) return;
        dismissTarget = new TextView(this);
        dismissTarget.setText("×");
        dismissTarget.setTextColor(0xffffffff);
        dismissTarget.setTextSize(36);
        dismissTarget.setGravity(Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x99000000);
        bg.setShape(GradientDrawable.OVAL);
        dismissTarget.setBackground(bg);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
            dp(76), dp(76),
            Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.CENTER;
        try { windowManager.addView(dismissTarget, p); } catch (Exception e) { dismissTarget = null; }
    }

    private void removeDismissTarget() {
        if (dismissTarget != null) {
            try { windowManager.removeView(dismissTarget); } catch (Exception ignored) {}
            dismissTarget = null;
        }
    }

    private TextView overlayButton(String text) {
        TextView v = new TextView(this);
        v.setText(text);
        v.setTextColor(0xffffffff);
        v.setTextSize(17);
        v.setGravity(Gravity.CENTER);
        v.setBackgroundColor(0x332c4770);
        v.setPadding(dp(10), dp(7), dp(10), dp(7));
        return v;
    }

    private void removeOverlay() {
        removeDismissTarget();
        if (overlayTicker != null) overlayHandler.removeCallbacks(overlayTicker);
        overlayTicker = null;
        if (overlayView != null) try { windowManager.removeView(overlayView); } catch (Exception ignored) {}
        overlayView = null;
        overlayBall = null;
        overlayMenu = null;
        overlayTimer = null;
        overlayPauseButton = null;
    }

    private void publishRecording() throws Exception {
        File source = new File(recordPath);
        if (!source.exists() || source.length() < 1024) throw new IllegalStateException("Recording file was not created or is empty");
        String name = source.getName();
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Video.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            values.put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/IR_Khatary");
            values.put(MediaStore.Video.Media.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new IllegalStateException("Could not create a Gallery video entry");
            try (FileInputStream in = new FileInputStream(source); OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new IllegalStateException("Could not open Gallery output");
                byte[] buffer = new byte[64 * 1024]; int n;
                while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
                out.flush();
            } catch (Exception e) {
                getContentResolver().delete(uri, null, null); throw e;
            }
            ContentValues ready = new ContentValues(); ready.put(MediaStore.Video.Media.IS_PENDING, 0);
            getContentResolver().update(uri, ready, null, null);
            lastSavedUri = uri.toString();
        } else {
            File publicDir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "IR_Khatary");
            if (!publicDir.exists() && !publicDir.mkdirs()) throw new IllegalStateException("Cannot create public Movies folder");
            File dest = new File(publicDir, name);
            try (FileInputStream in = new FileInputStream(source); java.io.FileOutputStream out = new java.io.FileOutputStream(dest)) {
                byte[] buffer = new byte[64 * 1024]; int n; while ((n=in.read(buffer))!=-1) out.write(buffer,0,n); out.flush();
            }
            android.media.MediaScannerConnection.scanFile(this, new String[]{dest.getAbsolutePath()}, new String[]{"video/mp4"}, null);
            lastSavedUri = Uri.fromFile(dest).toString();
        }
        source.delete();
    }

    private void stopCapture() {
        if (stopped) return;
        stopped = true;
        boolean wasRecording = stream != null && stream.isRecording();
        try {
            if (stream != null) {
                if (wasRecording) {
                    stream.stopRecord();
                    if ("record".equals(mode)) {
                        publishRecording();
                        state = "saved";
                    }
                }
                if (stream.isStreaming()) stream.stopStream();
                stream.release();
            }
        } catch (Throwable e) {
            state = "error:" + (e.getMessage() == null ? "Could not finalize recording" : e.getMessage());
        }
        stream = null;
        overlayStartedAt = 0L;
        if (overlayTimer != null) overlayTimer.setText("00:00");
        if (overlayPauseButton != null) overlayPauseButton.setText("●");
        try { if (projection != null) projection.stop(); } catch (Throwable ignored) {}
        projection = null;
        if (!state.startsWith("error:") && !"saved".equals(state)) state = "idle";
        // Keep the floating controller alive after Stop, just like dedicated recorders.
        // Android 14+ switches to the declared special-use foreground type because
        // the MediaProjection session has ended.
        if (overlayView != null && Build.VERSION.SDK_INT >= 34) {
            try {
                startForeground(NOTIFY_ID, notification("Floating recorder controls ready"),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } catch (Throwable ignored) { updateNotification("Floating recorder controls ready"); }
        } else if (overlayView != null) {
            updateNotification("Floating recorder controls ready");
        } else {
            stopForeground(true);
            stopSelf();
        }
    }

    @Override public void onDestroy() {
        if (!stopped) stopCapture();
        removeOverlay();
        INSTANCE = null;
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }

    public void pauseRecording() {
        if (stream != null && stream.isRecording()) {
            stream.pauseRecord();
            state = "paused";
            overlayPausedAt = SystemClock.elapsedRealtime();
            if (overlayPauseButton != null) overlayPauseButton.setText("▶");
            updateNotification("Recording paused");
        }
    }
    public void resumeRecording() {
        if (stream != null && stream.isRecording()) {
            stream.resumeRecord();
            if (overlayPausedAt > 0) {
                overlayPausedTotal += SystemClock.elapsedRealtime() - overlayPausedAt;
                overlayPausedAt = 0;
            }
            state = "recording";
            if (overlayPauseButton != null) overlayPauseButton.setText("Ⅱ");
            updateNotification("Recording screen");
        }
    }

    @Override public void onConnectionStarted(String url) { state = "connecting"; updateNotification("Connecting to live platform"); showOverlay(); }
    @Override public void onConnectionSuccess() { state = "live"; updateNotification("LIVE · Streaming"); showOverlay(); }
    @Override public void onConnectionFailed(String reason) { state = "error:" + reason; stopCapture(); }
    @Override public void onDisconnect() { if (!stopped) state = "idle"; }
    @Override public void onAuthError() { state = "error:Stream key rejected"; stopCapture(); }
    @Override public void onAuthSuccess() {}
    @Override public void onNewBitrate(long bitrate) {}
}
