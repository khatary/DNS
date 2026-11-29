package com.irkhatary.dns;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Environment;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.WindowManager;
import androidx.core.app.NotificationCompat;
import android.content.pm.ServiceInfo;
import com.pedro.common.ConnectChecker;
import com.pedro.common.VideoCodec;
import com.pedro.encoder.input.sources.audio.AudioSource;
import com.pedro.encoder.input.sources.audio.InternalAudioSource;
import com.pedro.encoder.input.sources.audio.MicrophoneSource;
import com.pedro.encoder.input.sources.audio.MixAudioSource;
import com.pedro.encoder.input.sources.audio.NoAudioSource;
import com.pedro.encoder.input.sources.video.ScreenSource;
import com.pedro.library.generic.GenericStream;
import com.pedro.library.base.recording.RecordController;
import org.json.JSONObject;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class ScreenCaptureService extends Service implements ConnectChecker {
    public static final String ACTION_START = "com.irkhatary.dns.CAPTURE_START";
    public static final String ACTION_STOP = "com.irkhatary.dns.CAPTURE_STOP";
    public static final String EXTRA_RESULT = "projection_result";
    public static final String EXTRA_DATA = "projection_data";
    public static final String EXTRA_MODE = "capture_mode";
    public static final String EXTRA_CONFIG = "capture_config";
    private static final String CHANNEL = "irk_capture";
    private static final int NOTIFY_ID = 9184;
    private static volatile String state = "idle";
    public static volatile ScreenCaptureService INSTANCE;
    private GenericStream stream;
    private MediaProjection projection;
    private String mode = "record";
    private String recordPath = "";

    public static String getState() { return state; }

    @Override public void onCreate() {
        super.onCreate();
        INSTANCE = this;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "IR_Khatary Capture", NotificationManager.IMPORTANCE_LOW);
            channel.setDescription("Screen recording and live streaming status");
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(channel);
        }
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || ACTION_STOP.equals(intent.getAction())) {
            stopCapture();
            return START_NOT_STICKY;
        }
        if (!ACTION_START.equals(intent.getAction())) return START_NOT_STICKY;
        mode = intent.getStringExtra(EXTRA_MODE) == null ? "record" : intent.getStringExtra(EXTRA_MODE);
        state = "starting";
        String configText = intent.getStringExtra(EXTRA_CONFIG);
        int resultCode = intent.getIntExtra(EXTRA_RESULT, 0);
        Intent resultData = intent.getParcelableExtra(EXTRA_DATA);
        if (Build.VERSION.SDK_INT >= 29) {
            int type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            try {
                JSONObject cfg = new JSONObject(configText == null ? "{}" : configText);
                String audio = cfg.optString("audio", "sys");
                if (("mic".equals(audio) || "both".equals(audio)) && Build.VERSION.SDK_INT >= 30) {
                    type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
                }
            } catch (Exception ignored) {}
            startForeground(NOTIFY_ID, notification("Preparing capture"), type);
        } else {
            startForeground(NOTIFY_ID, notification("Preparing capture"));
        }
        try {
            if (resultData == null) throw new IllegalArgumentException("Screen-capture permission data is missing");
            MediaProjectionManager manager = (MediaProjectionManager)getSystemService(MEDIA_PROJECTION_SERVICE);
            projection = manager.getMediaProjection(resultCode, resultData);
            if (projection == null) throw new IllegalStateException("Android did not grant screen capture");
            JSONObject cfg = new JSONObject(configText == null ? "{}" : configText);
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
                File folder = new File(getExternalFilesDir(Environment.DIRECTORY_MOVIES), "IR_Khatary");
                if (!folder.exists() && !folder.mkdirs()) throw new IllegalStateException("Cannot create recording folder");
                String stamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
                recordPath = new File(folder, "IR_Khatary_" + stamp + ".mp4").getAbsolutePath();
                stream.startRecord(recordPath, "none".equals(cfg.optString("audio", "sys")) ? RecordController.RecordTracks.VIDEO : RecordController.RecordTracks.ALL, new RecordController.Listener() {
                    @Override public void onStatusChange(RecordController.Status status) {
                        if (status == RecordController.Status.RECORDING) {
                            ScreenCaptureService.state = "recording";
                            updateNotification("Screen recording is active");
                        }
                    }
                    @Override public void onNewBitrate(long bitrate) {}
                });
                state = "recording";
                updateNotification("Screen recording is active");
            }
        } catch (Throwable e) {
            state = "error:" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
            stopCapture();
        }
        return START_NOT_STICKY;
    }

    private void prepare(JSONObject cfg) throws Exception {
        int requestedHeight = cfg.optInt("res", 720);
        if (requestedHeight <= 0) requestedHeight = 720;
        int fps = Math.max(15, Math.min(60, cfg.optInt("fps", 30)));
        int bitrateMbps = Math.max(2, Math.min(20, cfg.optInt("br", 6)));
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager)getSystemService(WINDOW_SERVICE);
        wm.getDefaultDisplay().getRealMetrics(dm);
        int sw = Math.max(2, dm.widthPixels);
        int sh = Math.max(2, dm.heightPixels);
        String orientation = cfg.optString("ori", "auto");
        boolean portrait = "port".equals(orientation) || ("auto".equals(orientation) && sh > sw);
        if ("land".equals(orientation)) portrait = false;
        int longSide = Math.max(sw, sh);
        int shortSide = Math.min(sw, sh);
        float scale = Math.min(1f, (float)requestedHeight / longSide);
        int width = Math.max(2, ((int)(longSide * scale)) & ~1);
        int height = Math.max(2, ((int)(shortSide * scale)) & ~1);
        int rotation = portrait ? 90 : 0;
        String audio = cfg.optString("audio", "sys");
        AudioSource audioSource;
        if ("mic".equals(audio)) audioSource = new MicrophoneSource(android.media.MediaRecorder.AudioSource.DEFAULT);
        else if ("both".equals(audio) && Build.VERSION.SDK_INT >= 29) audioSource = new MixAudioSource(projection, null, android.media.MediaRecorder.AudioSource.DEFAULT);
        else if ("sys".equals(audio) && Build.VERSION.SDK_INT >= 29) audioSource = new InternalAudioSource(projection, null);
        else if ("none".equals(audio)) audioSource = new NoAudioSource();
        else audioSource = new NoAudioSource();
        stream = new GenericStream(this, this, new ScreenSource(this, projection), audioSource);
        if ("hevc".equals(cfg.optString("codec", "h264"))) stream.setVideoCodec(VideoCodec.H265);
        stream.getGlInterface().setForceRender(true, fps);
        if (!stream.prepareVideo(width, height, bitrateMbps * 1000000, fps, 2, rotation)) {
            throw new IllegalStateException("This device cannot prepare the selected video encoder settings");
        }
        if (!stream.prepareAudio(44100, true, 128000, true, true)) {
            throw new IllegalStateException("Audio encoder could not be prepared");
        }
    }

    private Notification notification(String text) {
        Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName());
        PendingIntent pi = open == null ? null : PendingIntent.getActivity(this, 0, open,
            (Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0) | PendingIntent.FLAG_UPDATE_CURRENT);
        NotificationCompat.Builder b = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.presence_video_online).setContentTitle("IR_Khatary")
            .setContentText(text).setOngoing(true).setOnlyAlertOnce(true);
        if (pi != null) b.setContentIntent(pi);
        return b.build();
    }

    private void updateNotification(String text) {
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(NOTIFY_ID, notification(text));
    }

    private void stopCapture() {
        try { if (stream != null) { if (stream.isStreaming()) stream.stopStream(); if (stream.isRecording()) stream.stopRecord(); stream.release(); } } catch (Throwable ignored) {}
        stream = null;
        try { if (projection != null) projection.stop(); } catch (Throwable ignored) {}
        projection = null;
        if (!state.startsWith("error:")) state = "idle";
        stopForeground(true);
        stopSelf();
    }

    @Override public void onDestroy() { stopCapture(); INSTANCE = null; super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }

    public void pauseRecording() { if (stream != null && stream.isRecording()) { stream.pauseRecord(); state = "paused"; updateNotification("Recording paused"); } }
    public void resumeRecording() { if (stream != null && stream.isRecording()) { stream.resumeRecord(); state = "recording"; updateNotification("Screen recording is active"); } }

    @Override public void onConnectionStarted(String url) { state = "connecting"; updateNotification("Connecting to live platform"); }
    @Override public void onConnectionSuccess() { state = "live"; updateNotification("LIVE · Streaming"); }
    @Override public void onConnectionFailed(String reason) { state = "error:" + reason; stopCapture(); }
    @Override public void onDisconnect() { state = "idle"; }
    @Override public void onAuthError() { state = "error:Stream key rejected"; stopCapture(); }
    @Override public void onAuthSuccess() {}
    @Override public void onNewBitrate(long bitrate) {}
}
