package com.irkhatary.dns;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import rikka.shizuku.Shizuku;

/** Temporary display override for PUBG only; restores the user's prior wm size/density. */
public final class ShizukuIpadViewBridge {
    public interface Result { void done(boolean ok, String message, int width, int height); }
    private static final String PREFS = "irkhatary_ipad_view";
    private ShizukuIpadViewBridge() {}

    public static boolean isActive(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("active", false);
    }

    public static String targetPackage(Context context) {
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("package", "");
    }

    public static void apply(Context context, String version, int width, int height, Result callback) {
        if (!hasPermission()) { callback.done(false, "Shizuku فعال نیست یا مجوز آن در دسترس نیست.", 0, 0); return; }
        if (width < 900 || width > 2400 || height < 700 || height > 1800 || width <= height) {
            callback.done(false, "ابعاد نامعتبر است؛ عرض باید بیشتر از ارتفاع و در محدوده پشتیبانی‌شده باشد.", 0, 0); return;
        }
        final String pkg = ShizukuFpsBridge.packageForVersion(version);
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            if (prefs.getBoolean("active", false)) {
                restore(context);
                if (prefs.getBoolean("active", false)) throw new Exception("تنظیم قبلی هنوز بازیابی نشده است؛ ابتدا Shizuku را بررسی کن.");
            }
            String activity = run("pidof " + pkg + " 2>/dev/null || true").trim();
            if (!activity.isEmpty()) throw new Exception("ابتدا PUBG را کامل ببند.");
            String sizeOutput = run("wm size");
            String densityOutput = run("wm density");
            String originalSize = parseValue(sizeOutput, "Override size:");
            boolean hadSizeOverride = !originalSize.isEmpty();
            if (!hadSizeOverride) originalSize = parseValue(sizeOutput, "Physical size:");
            String originalDensity = parseValue(densityOutput, "Override density:");
            boolean hadDensityOverride = !originalDensity.isEmpty();
            if (!hadDensityOverride) originalDensity = parseValue(densityOutput, "Physical density:");
            if (!originalSize.matches("\\d+x\\d+") || !originalDensity.matches("\\d+")) {
                throw new Exception("خواندن اندازه واقعی نمایشگر ناموفق بود؛ هیچ تغییری اعمال نشد.");
            }
            prefs.edit()
                .putBoolean("active", true)
                .putString("package", pkg)
                .putString("original_size", originalSize)
                .putBoolean("had_size_override", hadSizeOverride)
                .putString("original_density", originalDensity)
                .putBoolean("had_density_override", hadDensityOverride)
                .putInt("target_width", width)
                .putInt("target_height", height)
                .apply();

            try {
                checked("wm size " + width + "x" + height);
                String after = run("wm size");
                String effective = parseValue(after, "Override size:");
                if (effective.isEmpty()) effective = parseValue(after, "Physical size:");
                if (!(width + "x" + height).equals(effective)) {
                    throw new Exception("اندازه جدید از سیستم تأیید نشد؛ مقدار خوانده‌شده: " + effective);
                }
                callback.done(true, "iPad View روی نمایشگر ثبت و از خروجی واقعی wm تأیید شد: " + effective + ". این تغییر موقت است و پس از خروج از PUBG برمی‌گردد.", width, height);
            } catch (Throwable applyError) {
                try { restore(context); } catch (Throwable ignored) {}
                throw applyError;
            }
        } catch (Throwable e) {
            callback.done(false, "اعمال iPad View ناموفق بود: " + safe(e), 0, 0);
        }
    }

    public static void restore(Context context, Result callback) {
        try {
            restore(context);
            callback.done(true, "اندازه و تراکم نمایشگر به مقادیر قبلی بازگردانده شد.", 0, 0);
        } catch (Throwable e) {
            callback.done(false, "بازگردانی نمایشگر ناموفق بود: " + safe(e), 0, 0);
        }
    }

    public static void restore(Context context) throws Exception {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!prefs.getBoolean("active", false)) return;
        if (!hasPermission()) throw new Exception("برای بازگردانی، سرویس Shizuku باید فعال و مجوز آن موجود باشد.");
        String size = prefs.getString("original_size", "");
        String density = prefs.getString("original_density", "");
        if (!size.matches("\\d+x\\d+") || !density.matches("\\d+")) {
            throw new Exception("اطلاعات اندازه قبلی ذخیره‌شده معتبر نیست؛ برای ایمنی وضعیت حفظ شد.");
        }
        String sizeCommand = prefs.getBoolean("had_size_override", false) ? "wm size " + size : "wm size reset";
        String densityCommand = prefs.getBoolean("had_density_override", false) ? "wm density " + density : "wm density reset";
        checked(sizeCommand + " && " + densityCommand);
        String now = run("wm size");
        String effective = parseValue(now, "Override size:");
        if (effective.isEmpty()) effective = parseValue(now, "Physical size:");
        if (!size.equals(effective)) throw new Exception("تأیید بازگردانی اندازه ناموفق بود؛ مقدار فعلی: " + effective);
        String densityNow = run("wm density");
        String effectiveDensity = parseValue(densityNow, "Override density:");
        if (effectiveDensity.isEmpty()) effectiveDensity = parseValue(densityNow, "Physical density:");
        if (!density.equals(effectiveDensity)) throw new Exception("تأیید بازگردانی تراکم ناموفق بود؛ مقدار فعلی: " + effectiveDensity);
        prefs.edit().putBoolean("active", false).remove("package").remove("original_size")
            .remove("original_density").remove("target_width").remove("target_height")
            .remove("had_size_override").remove("had_density_override").apply();
    }

    public static String topPackage() throws Exception {
        String output = run("dumpsys activity activities");
        String[] lines = output.split("\\r?\\n");
        Pattern p = Pattern.compile("([A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+)/");
        for (String line : lines) {
            if (line.contains("mResumedActivity") || line.contains("topResumedActivity")) {
                Matcher m = p.matcher(line);
                if (m.find()) return m.group(1);
            }
        }
        String window = run("dumpsys window");
        for (String line : window.split("\\r?\\n")) {
            if (line.contains("mCurrentFocus") || line.contains("mFocusedApp")) {
                Matcher m = p.matcher(line);
                if (m.find()) return m.group(1);
            }
        }
        return "";
    }

    private static String parseValue(String output, String label) {
        for (String line : output.split("\\r?\\n")) {
            int i = line.indexOf(label);
            if (i >= 0) return line.substring(i + label.length()).trim();
        }
        return "";
    }

    private static boolean hasPermission() {
        try { return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (Throwable ignored) { return false; }
    }

    private static void checked(String command) throws Exception {
        Process p = newProcess(command);
        String out = read(p.getInputStream());
        String err = read(p.getErrorStream());
        int code = p.waitFor();
        if (code != 0) throw new Exception((err + " " + out).trim().isEmpty() ? "دستور Shizuku ناموفق بود (exit " + code + ")." : (err + " " + out).trim());
    }

    private static String run(String command) throws Exception {
        Process p = newProcess(command);
        String out = read(p.getInputStream());
        String err = read(p.getErrorStream());
        int code = p.waitFor();
        if (code != 0 && out.trim().isEmpty()) throw new Exception(err.trim().isEmpty() ? "خواندن وضعیت نمایشگر ناموفق بود." : err.trim());
        return out;
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (InputStream input = in) {
            byte[] buffer = new byte[2048]; int n;
            while ((n = input.read(buffer)) > 0) out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
    }

    private static Process newProcess(String command) throws Exception {
        Method method = Shizuku.class.getDeclaredMethod("newProcess", String[].class, String[].class, String.class);
        method.setAccessible(true);
        return (Process) method.invoke(null, new String[]{"sh", "-c", command}, null, null);
    }

    private static String safe(Throwable e) {
        return e.getMessage() == null || e.getMessage().trim().isEmpty() ? "خطای نامشخص Shizuku" : e.getMessage();
    }
}