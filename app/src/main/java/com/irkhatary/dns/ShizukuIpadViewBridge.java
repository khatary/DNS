package com.irkhatary.dns;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import rikka.shizuku.Shizuku;

/** Generic temporary display-size override controlled by Shizuku. */
public final class ShizukuIpadViewBridge {
    private static final String PREFS="irkhatary_ipad_view";
    private ShizukuIpadViewBridge(){}
    private static boolean permitted(){try{return Shizuku.pingBinder()&&Shizuku.checkSelfPermission()==PackageManager.PERMISSION_GRANTED;}catch(Throwable e){return false;}}
    public static void applyGeneric(Context c,int width,int height)throws Exception{
        if(!permitted())throw new Exception("Shizuku فعال نیست یا مجوز ندارد.");
        if(width!=1080||height<1300)throw new Exception("ابعاد نامعتبر است؛ عرض باید 1080 و ارتفاع حداقل 1300 باشد.");
        int maxHeight=getPhysicalMaxHeight(c);
        if(height>maxHeight)throw new Exception("حداکثر ارتفاع مجاز برای این گوشی "+maxHeight+" پیکسل است.");
        SharedPreferences p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(!p.getBoolean("active",false)){
            String so=run("wm size"),d=run("wm density");
            String os=value(so,"Override size:"),od=value(d,"Override density:");
            boolean hs=!os.isEmpty(),hd=!od.isEmpty();
            if(!hs)os=value(so,"Physical size:");
            if(!hd)od=value(d,"Physical density:");
            if(!os.matches("\\d+x\\d+")||!od.matches("\\d+"))throw new Exception("خواندن رزولوشن اصلی ناموفق بود.");
            String physical=value(so,"Physical size:");
            int physicalMaxHeight=parseMaxHeight(physical);
            if(physicalMaxHeight<1300)throw new Exception("ارتفاع فیزیکی نمایشگر این گوشی کمتر از 1300 پیکسل است.");
            p.edit().putString("original_size",os).putString("original_density",od).putInt("max_height",physicalMaxHeight)
             .putBoolean("had_size_override",hs).putBoolean("had_density_override",hd).apply();
        }
        checked("wm size "+width+"x"+height);
        String actual=value(run("wm size"),"Override size:");
        if(actual.isEmpty())actual=value(run("wm size"),"Physical size:");
        if(!(width+"x"+height).equals(actual))throw new Exception("رزولوشن جدید تأیید نشد: "+actual);
        p.edit().putBoolean("active",true).putInt("target_width",width).putInt("target_height",height).apply();
    }
    public static void changeHeight(Context c,int height)throws Exception{applyGeneric(c,1080,height);}
    public static int getPhysicalMaxHeight(Context c)throws Exception{
        SharedPreferences p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        int saved=p.getInt("max_height",0); if(saved>=1300)return saved;
        String physical=value(run("wm size"),"Physical size:");
        int max=parseMaxHeight(physical);
        if(max<1300)throw new Exception("خواندن حداکثر ارتفاع فیزیکی نمایشگر ناموفق بود.");
        return max;
    }
    private static int parseMaxHeight(String size){try{String[] a=size.trim().split("x");return Math.max(Integer.parseInt(a[0]),Integer.parseInt(a[1]));}catch(Throwable e){return 0;}}
    public static void restoreGeneric(Context c)throws Exception{
        if(!permitted())throw new Exception("Shizuku برای بازگردانی باید فعال باشد.");
        SharedPreferences p=c.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        if(!p.getBoolean("active",false))return;
        String size=p.getString("original_size",""),density=p.getString("original_density","");
        if(!size.matches("\\d+x\\d+")||!density.matches("\\d+"))throw new Exception("اطلاعات رزولوشن اصلی معتبر نیست.");
        String sc=p.getBoolean("had_size_override",false)?"wm size "+size:"wm size reset";
        String dc=p.getBoolean("had_density_override",false)?"wm density "+density:"wm density reset";
        checked(sc+" && "+dc);
        String so=run("wm size"),actual=value(so,"Override size:");if(actual.isEmpty())actual=value(so,"Physical size:");
        if(!size.equals(actual))throw new Exception("بازگردانی رزولوشن تأیید نشد: "+actual);
        p.edit().clear().apply();
    }
    public static boolean isActive(Context c){return c.getSharedPreferences(PREFS,Context.MODE_PRIVATE).getBoolean("active",false);}
    public static String targetPackage(Context c){return "";}
    public static void restore(Context c)throws Exception{restoreGeneric(c);}
    public static void restore(Context c,Result cb){try{restoreGeneric(c);cb.done(true,"رزولوشن اصلی بازگردانی شد.",0,0);}catch(Throwable e){cb.done(false,e.getMessage(),0,0);}}
    public static String topPackage(){return "";}
    public interface Result{void done(boolean ok,String message,int width,int height);}
    private static String value(String out,String label){for(String l:out.split("\\r?\\n")){int i=l.indexOf(label);if(i>=0)return l.substring(i+label.length()).trim();}return "";}
    private static void checked(String cmd)throws Exception{Process p=proc(cmd);String out=read(p.getInputStream()),err=read(p.getErrorStream());int code=p.waitFor();if(code!=0)throw new Exception((err+" "+out).trim().isEmpty()?"دستور Shizuku ناموفق بود.":(err+" "+out).trim());}
    private static String run(String cmd)throws Exception{Process p=proc(cmd);String out=read(p.getInputStream()),err=read(p.getErrorStream());int code=p.waitFor();if(code!=0&&out.trim().isEmpty())throw new Exception(err.trim().isEmpty()?"خواندن اطلاعات نمایشگر ناموفق بود.":err.trim());return out;}
    private static Process proc(String cmd)throws Exception{Method m=Shizuku.class.getDeclaredMethod("newProcess",String[].class,String[].class,String.class);m.setAccessible(true);return (Process)m.invoke(null,new String[]{"sh","-c",cmd},null,null);}
    private static String read(InputStream in)throws Exception{ByteArrayOutputStream o=new ByteArrayOutputStream();try(InputStream x=in){byte[] b=new byte[2048];int n;while((n=x.read(b))>0)o.write(b,0,n);}return o.toString("UTF-8");}
}
