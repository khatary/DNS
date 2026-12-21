package com.irkhatary.dns;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import rikka.shizuku.Shizuku;

/**
 * Requests Android's developer fixed-performance mode through Shizuku.
 * It does not write CPU/GPU sysfs nodes or disable thermal protection.
 */
public final class ShizukuGameTurboBridge {
    private static final String PREFS = "irkhatary_game_turbo";
    private ShizukuGameTurboBridge() {}

    private static boolean permitted() {
        try {
            return Shizuku.pingBinder()
                    && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED;
        } catch (Throwable ignored) { return false; }
    }

    public static JSONObject getStatus(Context context) {
        JSONObject out = new JSONObject();
        try {
            SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            out.put("active", p.getBoolean("active", false));
            out.put("shizuku", permitted());
        } catch (Throwable ignored) {}
        return out;
    }

    public static String setEnabled(Context context, boolean enabled) throws Exception {
        if (!permitted()) throw new Exception("Shizuku فعال نیست یا مجوز IR_Khatary DNS داده نشده است.");
        String command = "cmd power set-fixed-performance-mode-enabled " + (enabled ? "true" : "false");
        String output = run(command);
        String power = run("dumpsys power 2>/dev/null");
        String lower = power.toLowerCase(java.util.Locale.US);
        boolean reportsState = lower.contains("fixedperformancemode") || lower.contains("fixed performance mode");
        boolean reportsEnabled = lower.contains("fixedperformancemodeenabled=true")
                || lower.contains("fixed performance mode: true")
                || lower.contains("fixed performance mode enabled: true");
        if (reportsState && reportsEnabled != enabled) {
            throw new Exception("فرمان اجرا شد، اما وضعیت Fixed Performance Mode تأیید نشد. خروجی: " + compact(power));
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("active", enabled).apply();
        if (enabled) {
            return reportsState
                    ? "Fixed Performance Mode فعال شد و وضعیت آن از سیستم تأیید شد. محدودیت حرارتی اندروید همچنان فعال است."
                    : "فرمان Fixed Performance Mode پذیرفته شد؛ رام وضعیت آن را در dumpsys نمایش نداد. فرکانس CPU/GPU قفل نشده و محافظت حرارتی فعال است.";
        }
        return "درخواست خاموش‌کردن Fixed Performance Mode ارسال شد. حالت عملکرد به وضعیت عادی بازگشت.";
    }

    public static JSONObject getMetrics(Context context) throws Exception {
        JSONObject out = getStatus(context);
        if (!permitted()) {
            out.put("error", "Shizuku فعال نیست یا مجوز ندارد.");
            return out;
        }
        String command =
                "cpu=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_cur_freq 2>/dev/null); " +
                "cpumax=$(cat /sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq 2>/dev/null); " +
                "gpu=''; for f in /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq /sys/class/kgsl/kgsl-3d0/gpuclk /sys/class/devfreq/*kgsl*/cur_freq; do " +
                "[ -r \"$f\" ] && gpu=$(cat \"$f\" 2>/dev/null) && [ -n \"$gpu\" ] && break; done; " +
                "thermal=$(dumpsys thermalservice 2>/dev/null | grep -i -E 'mValue=|mStatus=|Thermal Status' | head -n 3 | tr '\\n' ' '); " +
                "fixed=$(dumpsys power 2>/dev/null | grep -i -E 'fixed performance|fixedperformancemode' | head -n 1); " +
                "printf 'CPU_CUR=%s\\nCPU_MAX=%s\\nGPU_CUR=%s\\nTHERMAL=%s\\nFIXED=%s\\n' \"$cpu\" \"$cpumax\" \"$gpu\" \"$thermal\" \"$fixed\"";
        String raw = run(command);
        for (String line : raw.split("\\r?\\n")) {
            int at = line.indexOf('=');
            if (at <= 0) continue;
            String key = line.substring(0, at).trim();
            String value = line.substring(at + 1).trim();
            if ("CPU_CUR".equals(key)) out.put("cpuCurrent", number(value));
            else if ("CPU_MAX".equals(key)) out.put("cpuMax", number(value));
            else if ("GPU_CUR".equals(key)) out.put("gpuCurrent", number(value));
            else if ("THERMAL".equals(key)) out.put("thermal", value);
            else if ("FIXED".equals(key)) out.put("fixedState", value);
        }
        return out;
    }

    private static long number(String value) {
        try { return Long.parseLong(value.trim()); } catch (Throwable ignored) { return 0L; }
    }

    private static String compact(String value) {
        if (value == null) return "";
        String s = value.replaceAll("\\s+", " ").trim();
        return s.length() > 180 ? s.substring(0, 180) : s;
    }

    private static String run(String command) throws Exception {
        Method method = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        method.setAccessible(true);
        Process process = (Process) method.invoke(null, new String[]{"sh", "-c", command}, null, null);
        String stdout = read(process.getInputStream());
        String stderr = read(process.getErrorStream());
        int code = process.waitFor();
        if (code != 0) {
            String message = (stderr + " " + stdout).trim();
            throw new Exception(message.isEmpty() ? "دستور سیستمی توسط رام پشتیبانی نشد." : message);
        }
        return stdout;
    }

    private static String read(InputStream input) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream in = input) {
            byte[] buffer = new byte[2048];
            int count;
            while ((count = in.read(buffer)) > 0) out.write(buffer, 0, count);
        }
        return out.toString("UTF-8");
    }
}
