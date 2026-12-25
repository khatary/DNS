package com.irkhatary.dns;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.content.Intent;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.Locale;
import rikka.shizuku.Shizuku;

/**
 * Game Turbo telemetry and reversible governor profile.
 * Root mode changes only supported CPU/GPU governors to "performance".
 * It never disables Android/OEM thermal protection and never writes clock limits.
 */
public final class ShizukuGameTurboBridge {
    private static final String PREFS = "irkhatary_game_turbo";
    private static final String ROOT_STATE = "original_governors";
    private ShizukuGameTurboBridge() {}

    private static boolean permitted() {
        try { return Shizuku.pingBinder() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED; }
        catch (Throwable ignored) { return false; }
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
            throw new Exception(message.isEmpty() ? "دستور سیستمی توسط رام پشتیبانی نشد." : compact(message));
        }
        return stdout.trim();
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

    private static boolean isRoot() {
        try { return "0".equals(run("id -u").trim()); } catch (Throwable ignored) { return false; }
    }

    public static JSONObject getStatus(Context context) {
        JSONObject out = new JSONObject();
        try {
            SharedPreferences p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
            out.put("active", p.getBoolean("active", false));
            out.put("shizuku", permitted());
            out.put("root", permitted() && isRoot());
            out.put("mode", p.getString("mode", "off"));
        } catch (Throwable ignored) {}
        return out;
    }

    public static String setEnabled(Context context, boolean enabled) throws Exception {
        if (!permitted()) throw new Exception("Shizuku فعال نیست یا مجوز IR_Khatary DNS داده نشده است.");
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (isRoot()) {
            if (enabled) {
                if (prefs.getBoolean("active", false) && "root-governor".equals(prefs.getString("mode", ""))) {
                    return "پروفایل Root از قبل فعال است.";
                }
                String saved = run(
                    "for p in /sys/devices/system/cpu/cpufreq/policy*; do " +
                    "[ -d \"$p\" ] || continue; g=$(cat \"$p/scaling_governor\" 2>/dev/null); a=$(cat \"$p/scaling_available_governors\" 2>/dev/null); " +
                    "case \" $a \" in *' performance '*) if echo performance > \"$p/scaling_governor\" 2>/dev/null; then echo \"CPU|$p/scaling_governor|$g\"; fi;; esac; done; " +
                    "for p in /sys/class/kgsl/kgsl-3d0/devfreq/governor /sys/class/devfreq/*kgsl*/governor; do " +
                    "[ -f \"$p\" ] || continue; g=$(cat \"$p\" 2>/dev/null); a=$(cat \"$(dirname \"$p\")/available_governors\" 2>/dev/null); " +
                    "case \" $a \" in *' performance '*) if echo performance > \"$p\" 2>/dev/null; then echo \"GPU|$p|$g\"; fi;; esac; done"
                );
                if (saved.isEmpty()) throw new Exception("روت شناسایی شد، اما کرنل این گوشی Governor نوع performance را برای CPU/GPU ارائه نکرده است.");
                prefs.edit().putString(ROOT_STATE, saved).putBoolean("active", true).putString("mode", "root-governor").apply();
                return "پروفایل Root فعال شد: Governorهای پشتیبانی‌شده روی performance قرار گرفتند. محدودیت حرارتی و سقف فرکانس‌ها دست‌نخورده باقی ماندند.";
            } else {
                String saved = prefs.getString(ROOT_STATE, "");
                if (!saved.isEmpty()) {
                    StringBuilder script = new StringBuilder();
                    for (String line : saved.split("\\r?\\n")) {
                        String[] part = line.split("\\|", 3);
                        if (part.length == 3 && (part[0].equals("CPU") || part[0].equals("GPU"))
                                && part[1].startsWith("/sys/") && part[2].matches("[A-Za-z0-9_\\-]+")) {
                            script.append("echo ").append(part[2]).append(" > ").append(part[1]).append(" 2>/dev/null; ");
                        }
                    }
                    if (script.length() > 0) run(script.toString());
                }
                prefs.edit().remove(ROOT_STATE).putBoolean("active", false).putString("mode", "off").apply();
                return "Governorهای CPU/GPU به مقادیر قبلی بازگردانده شدند.";
            }
        }
        String command = "cmd power set-fixed-performance-mode-enabled " + (enabled ? "true" : "false");
        run(command);
        prefs.edit().putBoolean("active", enabled).putString("mode", enabled ? "fixed-performance-request" : "off").apply();
        return enabled
                ? "درخواست Fixed Performance Mode به اندروید ارسال شد. این حالت فرکانس CPU/GPU را قفل نمی‌کند؛ محافظت حرارتی فعال است."
                : "درخواست بازگشت به حالت عادی ارسال شد.";
    }

    public static String getTopPackage() {
        try {
            String raw = run("dumpsys activity activities 2>/dev/null | grep -E 'mResumedActivity|topResumedActivity' | head -n 1");
            java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("(?:mResumedActivity|topResumedActivity).*?\\\\s([A-Za-z0-9_.]+)/(?:[A-Za-z0-9_.$]+)")
                .matcher(raw);
            return m.find() ? m.group(1) : "";
        } catch (Throwable ignored) { return ""; }
    }

    public static boolean isPackageRunning(String packageName) {
        if (packageName == null || !packageName.matches("[A-Za-z0-9_.]+")) return false;
        try {
            String raw = run("pidof " + packageName + " 2>/dev/null");
            if (!raw.trim().isEmpty()) return true;
        } catch (Throwable ignored) {}
        try {
            String raw = run("ps -A 2>/dev/null | grep -F '" + packageName + "' | grep -v grep | head -n 1");
            return !raw.trim().isEmpty();
        } catch (Throwable ignored) { return false; }
    }

    public static JSONObject getMetrics(Context context) throws Exception {
        JSONObject out = getStatus(context);
        if (!permitted()) {
            out.put("error", "Shizuku فعال نیست یا مجوز ندارد.");
            return out;
        }
        String command =
            "cpu=''; cpumax=''; for f in /sys/devices/system/cpu/cpufreq/policy*/scaling_cur_freq; do " +
            "[ -r \"$f\" ] && v=$(cat \"$f\" 2>/dev/null) && [ -n \"$v\" ] && cpu=\"$cpu$v,\"; done; " +
            "for f in /sys/devices/system/cpu/cpufreq/policy*/scaling_max_freq; do " +
            "[ -r \"$f\" ] && v=$(cat \"$f\" 2>/dev/null) && [ -n \"$v\" ] && cpumax=\"$cpumax$v,\"; done; " +
            "gpu=''; for f in /sys/class/kgsl/kgsl-3d0/devfreq/cur_freq /sys/class/kgsl/kgsl-3d0/gpuclk /sys/class/devfreq/*kgsl*/cur_freq; do " +
            "[ -r \"$f\" ] && gpu=$(cat \"$f\" 2>/dev/null) && [ -n \"$gpu\" ] && break; done; " +
            "thermal=''; for z in /sys/class/thermal/thermal_zone*; do [ -d \"$z\" ] || continue; " +
            "t=$(cat \"$z/temp\" 2>/dev/null); typ=$(cat \"$z/type\" 2>/dev/null); " +
            "case \"$t\" in ''|*[!0-9-]*) continue;; esac; [ -n \"$typ\" ] || typ=thermal; " +
            "if [ \"$t\" -gt 1000 ] || [ \"$t\" -lt -1000 ]; then t=$((t/1000)); fi; " +
            "thermal=\"$thermal$typ:$t,\"; done; " +
            "touch=''; for f in /sys/class/input/input*/device/report_rate /sys/class/input/input*/device/poll_rate /sys/devices/virtual/input/input*/report_rate; do " +
            "[ -r \"$f\" ] && touch=$(cat \"$f\" 2>/dev/null) && [ -n \"$touch\" ] && break; done; " +
            "soc=$(getprop ro.soc.model 2>/dev/null); [ -n \"$soc\" ] || soc=$(getprop ro.board.platform 2>/dev/null); " +
            "fps=''; layer=$(dumpsys SurfaceFlinger --list 2>/dev/null | grep -E 'com.tencent.ig|com.pubg.krmobile|com.pubg.imobile' | head -n 1); " +
            "if [ -n \"$layer\" ]; then data=$(dumpsys SurfaceFlinger --latency \"$layer\" 2>/dev/null); " +
            "fps=$(printf '%s\\n' \"$data\" | awk 'NR>1 && $2 ~ /^[0-9]+$/ && $2>0 {if(n==0) first=$2; last=$2; n++} END {if(n>1 && last>first) printf \"%.1f\", (n-1)*1000000000/(last-first)}'); fi; " +
            "printf 'CPU_CUR=%s\\nCPU_MAX=%s\\nGPU_CUR=%s\\nTHERMAL=%s\\nTOUCH=%s\\nFPS=%s\\nSOC=%s\\n' \"$cpu\" \"$cpumax\" \"$gpu\" \"$thermal\" \"$touch\" \"$fps\" \"$soc\"";
        String raw = run(command);
        String cpuCur="", cpuMax="";
        for (String line : raw.split("\\r?\\n")) {
            int at=line.indexOf('='); if(at<=0)continue;
            String key=line.substring(0,at).trim(), value=line.substring(at+1).trim();
            if("CPU_CUR".equals(key))cpuCur=value;
            else if("CPU_MAX".equals(key))cpuMax=value;
            else if("GPU_CUR".equals(key))out.put("gpuCurrent",number(value));
            else if("THERMAL".equals(key))out.put("thermal",value);
            else if("TOUCH".equals(key))out.put("touchRate",number(value));
            else if("FPS".equals(key))out.put("fps",decimal(value));
            else if("SOC".equals(key))out.put("socModel",value);
        }
        out.put("cpuCurrent",average(cpuCur));
        out.put("cpuMax",maximum(cpuMax));
        String thermal=out.optString("thermal","");
        out.put("cpuTemp",findTemp(thermal,"cpu"));
        out.put("gpuTemp",findTemp(thermal,"gpu"));
        try { android.view.Display display = ((android.view.WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).getDefaultDisplay(); out.put("displayRefresh", display == null ? 0f : display.getRefreshRate()); } catch (Throwable ignored) { out.put("displayRefresh", 0f); }
        Intent battery=context.registerReceiver(null,new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if(battery!=null)out.put("batteryTemp",battery.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0));
        return out;
    }

    private static double findTemp(String raw,String key) {
        if(raw==null)return 0;
        for(String item:raw.split(",")) {
            int at=item.indexOf(':'); if(at<0)continue;
            String name=item.substring(0,at).toLowerCase(Locale.US);
            if(name.contains(key))return decimal(item.substring(at+1));
        }
        return 0;
    }
    private static long average(String raw) {
        if(raw==null||raw.isEmpty())return 0;
        long sum=0;int n=0;
        for(String x:raw.split(",")){long v=number(x);if(v>0){sum+=v;n++;}}
        return n==0?0:sum/n;
    }
    private static long maximum(String raw) {
        long max=0;if(raw!=null)for(String x:raw.split(",")){long v=number(x);if(v>max)max=v;}return max;
    }
    private static long number(String raw) {
        try{return Long.parseLong(raw.trim());}catch(Throwable ignored){return 0;}
    }
    private static double decimal(String raw) {
        try{return Double.parseDouble(raw.trim());}catch(Throwable ignored){return 0;}
    }
    private static String compact(String raw) {
        if(raw==null)return "";
        String s=raw.replaceAll("\\s+"," ").trim();
        return s.length()>180?s.substring(0,180):s;
    }
}
