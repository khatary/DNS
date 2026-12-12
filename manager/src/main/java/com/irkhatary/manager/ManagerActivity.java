package com.irkhatary.manager;

import android.app.*;
import android.os.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.*;

public class ManagerActivity extends Activity {
 private static final String API="https://ir-khatary-analytics.samibamry93.workers.dev";
 private String token="";
 private LinearLayout root, content;
 private TextView status;
 private final android.os.Handler handler=new android.os.Handler();
 private final Runnable refresh=()->{ if(!token.isEmpty()) loadDashboard(); };
 private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
 private GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 private TextView text(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(dp(4),dp(5),dp(4),dp(5));return t;}
 private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 private void base(String title){
  root=column();root.setBackgroundColor(Color.rgb(10,14,28));root.setPadding(dp(18),dp(18),dp(18),dp(18));
  TextView h=text(title,23,Color.WHITE,true);root.addView(h);
  status=text("IR_Khatary • پنل مدیریت مستقل",12,0xff9aa9c9,false);root.addView(status);
  ScrollView scroll=new ScrollView(this);content=column();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  setContentView(root);
 }
 private EditText field(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setHintTextColor(0xff8894ad);e.setTextColor(Color.WHITE);e.setPadding(dp(12),dp(8),dp(12),dp(8));e.setBackground(bg(0xff1b2540,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(52));p.bottomMargin=dp(10);content.addView(e,p);return e;}
 private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextColor(Color.WHITE);b.setAllCaps(false);b.setBackground(bg(0xff315bdb,14));b.setOnClickListener(v->action.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50));p.bottomMargin=dp(10);content.addView(b,p);return b;}
 private void login(){
  handler.removeCallbacks(refresh);
  base("IR_Khatary Manager");content.addView(text("ورود مدیر",19,Color.WHITE,true));
  content.addView(text("با ایمیل مدیر و رمز عبور وارد شوید.",13,0xffaebbd4,false));
  EditText email=field("ایمیل مدیر");email.setInputType(33);
  EditText password=field("رمز عبور");password.setInputType(129);
  button("ورود امن",()->{
   String em=email.getText().toString().trim(), pw=password.getText().toString();
   if(em.isEmpty()||pw.isEmpty()){toast("ایمیل و رمز عبور را وارد کنید");return;}
   try{
    JSONObject body=new JSONObject();body.put("email",em);body.put("password",pw);
    request("POST","/auth/login",body,(data,error)->runOnUiThread(()->{
     if(error!=null){token="";toast("ورود ناموفق: "+error);return;}
     token=data.optString("session_token","");
     if(token.isEmpty()){toast("پاسخ ورود نامعتبر است");return;}
     loadDashboard();
    }));
   }catch(Exception ex){toast("خطا در اطلاعات ورود");}
  });
 }
 private void dashboard(JSONObject stats){
  base("داشبورد مدیریت");
  LinearLayout cards=row();
  addMetric(cards,"کل نصب‌ها",stats.optInt("total_installs"));
  addMetric(cards,"نصب جدید ۲۴ ساعت",stats.optInt("new_24h"));
  content.addView(cards);
  LinearLayout cards2=row();addMetric(cards2,"فعال در ۳۰ روز",stats.optInt("active_30d"));content.addView(cards2);
  JSONArray versions=stats.optJSONArray("versions");
  if(versions!=null && versions.length()>0){JSONObject latest=versions.optJSONObject(0);content.addView(text("آخرین نسخه ثبت‌شده: "+latest.optString("version_name")+"  •  "+latest.optInt("installs")+" دستگاه",16,0xff55e6a5,true));}
  content.addView(text("نسخه‌های نصب‌شده",17,Color.WHITE,true));
  if(versions!=null)for(int i=0;i<versions.length();i++){JSONObject v=versions.optJSONObject(i);content.addView(text("نسخه "+v.optString("version_name")+"  •  "+v.optInt("installs")+" نصب",14,0xffd5def2,false));}
  content.addView(text("آخرین فعالیت‌ها",17,Color.WHITE,true));
  JSONArray recent=stats.optJSONArray("recent");if(recent!=null)for(int i=0;i<recent.length();i++){JSONObject v=recent.optJSONObject(i);content.addView(text(v.optString("app_id")+"  |  "+v.optString("version_name")+"\n"+v.optString("last_seen"),12,0xffb7c4df,false));}
  button("مدیریت تبلیغات",()->loadAds());
  button("به‌روزرسانی آمار",()->loadDashboard());
  button("خروج از حساب",()->{token="";login();});
  status.setText("اتصال امن برقرار شد • به‌روزرسانی خودکار هر ۱۰ ثانیه");
  handler.removeCallbacks(refresh);handler.postDelayed(refresh,10000);
 }
 private void addMetric(LinearLayout parent,String label,int value){LinearLayout c=column();c.setPadding(dp(10),dp(10),dp(10),dp(10));c.setBackground(bg(0xff1b2540,14));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(94),1);p.setMargins(dp(3),dp(8),dp(3),dp(8));parent.addView(c,p);c.addView(text(label,11,0xffaebbd4,false));c.addView(text(String.valueOf(value),24,Color.WHITE,true));}
 private void loadDashboard(){request("GET","/admin/stats",null,(d,e)->runOnUiThread(()->{if(e==null)dashboard(d);else toast(e);}));}
 private void loadAds(){request("GET","/admin/ads",null,(d,e)->runOnUiThread(()->{if(e!=null){toast(e);return;}showAds(d);}));}
 private void showAds(JSONObject data){
  handler.removeCallbacks(refresh);base("مدیریت تبلیغات");
  button("+ ایجاد تبلیغ جدید",()->newAd());
  JSONArray ads=data.optJSONArray("ads");
  if(ads==null||ads.length()==0)content.addView(text("هنوز تبلیغی ثبت نشده است.",14,0xffaebbd4,false));
  else for(int i=0;i<ads.length();i++){JSONObject ad=ads.optJSONObject(i);final String id=ad.optString("id"),st=ad.optString("status");
   LinearLayout card=column();card.setPadding(dp(12),dp(8),dp(12),dp(8));card.setBackground(bg(0xff1b2540,12));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(10);content.addView(card,cp);
   card.addView(text(ad.optString("title"),16,Color.WHITE,true));
   card.addView(text(ad.optString("placement")+" • "+st+" • نمایش "+ad.optInt("impressions")+" • کلیک "+ad.optInt("clicks"),12,0xffb7c4df,false));
   Button toggle=new Button(this);toggle.setAllCaps(false);toggle.setText(st.equals("active")?"توقف تبلیغ":"فعال‌سازی");toggle.setOnClickListener(v->request("PATCH","/admin/ads/"+id,new JSONObjectMap().put("status",st.equals("active")?"paused":"active"),(x,e)->runOnUiThread(()->{if(e==null)loadAds();else toast(e);})));card.addView(toggle);
   Button del=new Button(this);del.setAllCaps(false);del.setText("حذف");del.setOnClickListener(v->new AlertDialog.Builder(this).setMessage("این تبلیغ حذف شود؟").setNegativeButton("لغو",null).setPositiveButton("حذف",(a,b)->request("DELETE","/admin/ads/"+id,null,(x,e)->runOnUiThread(()->loadAds()))).show());card.addView(del);
  }
  button("بازگشت به داشبورد",()->loadDashboard());
 }
 private void newAd(){
  LinearLayout box=column();box.setPadding(dp(12),dp(4),dp(12),dp(4));
  EditText title=new EditText(this);title.setHint("عنوان تبلیغ");box.addView(title);
  EditText body=new EditText(this);body.setHint("متن تبلیغ");box.addView(body);
  EditText url=new EditText(this);url.setHint("لینک مقصد https://");box.addView(url);
  EditText image=new EditText(this);image.setHint("لینک تصویر (اختیاری)");box.addView(image);
  EditText placement=new EditText(this);placement.setHint("محل نمایش: home");placement.setText("home");box.addView(placement);
  EditText end=new EditText(this);end.setHint("تاریخ پایان ISO مثل 2027-01-01T00:00:00.000Z");box.addView(end);
  new AlertDialog.Builder(this).setTitle("تبلیغ جدید").setView(box).setNegativeButton("لغو",null).setPositiveButton("ثبت",(d,w)->{
   try{JSONObject j=new JSONObject();j.put("title",title.getText().toString());j.put("body",body.getText().toString());j.put("target_url",url.getText().toString());j.put("image_url",image.getText().toString());j.put("placement",placement.getText().toString());j.put("end_at",end.getText().toString());j.put("start_at",new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US).format(new Date()));request("POST","/admin/ads",j,(x,e)->runOnUiThread(()->{if(e!=null)toast("خطا: "+e);else{toast("تبلیغ ثبت شد");loadAds();}}));}catch(Exception ex){toast("اطلاعات نامعتبر است");}
  }).show();
 }
 interface Callback{void done(JSONObject data,String error);}
 private void request(String method,String path,JSONObject body,Callback cb){
  new Thread(()->{HttpURLConnection c=null;try{c=(HttpURLConnection)new URL(API+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(12000);c.setReadTimeout(12000);if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}int code=c.getResponseCode();InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);JSONObject data=new JSONObject(out.toString("UTF-8"));if(code<200||code>=300)cb.done(data,data.optString("error","HTTP "+code));else cb.done(data,null);}catch(Exception e){cb.done(null,e.getMessage()==null?"network_error":e.getMessage());}finally{if(c!=null)c.disconnect();}}).start();
 }
 static class JSONObjectMap extends JSONObject { JSONObjectMap put(String k,String v){try{super.put(k,v);}catch(Exception ignored){}return this;} }
 private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 @Override public void onCreate(Bundle b){super.onCreate(b);login();}
 @Override protected void onDestroy(){handler.removeCallbacks(refresh);super.onDestroy();}
}
