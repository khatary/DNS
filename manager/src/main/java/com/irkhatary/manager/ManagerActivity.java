package com.irkhatary.manager;

import android.app.*;
import android.os.*;
import androidx.biometric.BiometricPrompt;
import androidx.fragment.app.FragmentActivity;
import androidx.biometric.BiometricManager;
import androidx.core.content.ContextCompat;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import java.security.KeyStore;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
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

public class ManagerActivity extends FragmentActivity {
 private static final String API="https://ir-khatary-analytics.samibamry93.workers.dev";
 private String token="";
 private static final String BIO_PREF="manager_biometric", BIO_KEY="irkhatary_manager_bio";
 private LinearLayout root, content;
 private ScrollView pageScroll;
 private int dashboardScrollY=0;
 private TextView status;
 private boolean dashboardLoading=false, hasDashboard=false;
  private String activePage="dashboard";
  private boolean isEnglish(){return "en".equals(getPreferences(MODE_PRIVATE).getString("manager_language","fa"));}
  private String tr(String fa,String en){return isEnglish()?en:fa;}
  private void refreshActivePage(){switch(activePage){case "ads":loadAds();break;case "users":loadUsers("");break;case "vip":loadVip();break;case "updates":loadUpdates();break;case "live":showLive();break;case "support":loadSupport();break;case "announcements":loadAnnouncements();break;default:loadDashboard();}}
 private final android.os.Handler handler=new android.os.Handler();
 private final Runnable refresh=()->{ if(!token.isEmpty()) loadDashboard(); };
 private int dp(float v){return (int)(v*getResources().getDisplayMetrics().density+.5f);}
 private GradientDrawable bg(int color,int radius){if(!getPreferences(MODE_PRIVATE).getBoolean("manager_dark",true)){if(color==0xff1b2540||color==0xff182844||color==0xff172747)color=0xffe6edfa;else if(color==0xff26365d||color==0xff294b7b)color=0xffd2def3;}GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 private TextView text(String s,int size,int color,boolean bold){if(!getPreferences(MODE_PRIVATE).getBoolean("manager_dark",true)){if(color==Color.WHITE||color==0xffd5def2||color==0xffb7c4df||color==0xffaebbd4||color==0xffc2d3f4)color=0xff263650;else if(color==0xff8495b8||color==0xff9aa9c9)color=0xff536783;}TextView t=new TextView(this);t.setHapticFeedbackEnabled(false);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(dp(4),dp(5),dp(4),dp(5));return t;}
 private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);return l;}
 private LinearLayout row(){LinearLayout l=new LinearLayout(this);l.setOrientation(0);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
 private void base(String title){
  root=column();boolean darkTheme=getPreferences(MODE_PRIVATE).getBoolean("manager_dark",true);root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,darkTheme?new int[]{0xff0a1024,0xff101b35,0xff080d1b}:new int[]{0xffedf3ff,0xffdce7f8,0xfff7f9ff}));root.setPadding(dp(16),dp(14),dp(16),dp(18));root.setHapticFeedbackEnabled(false);
  LinearLayout header=row();
  if(!token.isEmpty()){Button gear=new Button(this);gear.setText("⚙");gear.setTextSize(18);gear.setTextColor(Color.WHITE);gear.setAllCaps(false);gear.setBackground(bg(0xff26365d,12));gear.setOnClickListener(v->showAppSettings());
  gear.setHapticFeedbackEnabled(false);header.addView(gear,new LinearLayout.LayoutParams(dp(48),dp(46)));}
  TextView h=text(title,22,Color.WHITE,true);LinearLayout.LayoutParams hp=new LinearLayout.LayoutParams(0,-2,1);hp.leftMargin=dp(10);header.addView(h,hp);
  root.addView(header);
  status=text("IR_Khatary • پنل مدیریت مستقل",12,0xff9aa9c9,false);root.addView(status);
  ScrollView scroll=new ScrollView(this);content=column();scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
  if(!token.isEmpty()) addNavigation();
  setContentView(root);
 }
 private EditText field(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setHintTextColor(0xff8894ad);e.setTextColor(getPreferences(MODE_PRIVATE).getBoolean("manager_dark",true)?Color.WHITE:0xff17233b);e.setPadding(dp(12),dp(8),dp(12),dp(8));e.setBackground(bg(0xff1b2540,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(52));p.bottomMargin=dp(10);content.addView(e,p);return e;}
 private Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextColor(Color.WHITE);b.setAllCaps(false);b.setHapticFeedbackEnabled(false);b.setBackground(new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,new int[]{0xff2864e8,0xff6547d9}));b.setElevation(dp(3));b.setOnClickListener(v->action.run());LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(50));p.bottomMargin=dp(10);content.addView(b,p);return b;}
 private void login(){
  handler.removeCallbacks(refresh);
  base("IR_Khatary Manager");content.addView(text(tr("ورود مدیر","Administrator sign in"),19,Color.WHITE,true));
  content.addView(text(tr("با ایمیل مدیر و رمز عبور وارد شوید.","Sign in with your administrator email and password."),13,0xffaebbd4,false));
  EditText email=field(tr("ایمیل مدیر","Administrator email"));email.setInputType(33);
  EditText password=field(tr("رمز عبور","Password"));password.setInputType(129);
  button(tr("ورود امن","Secure sign in"),()->{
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
  hasDashboard=true;
  base(tr("داشبورد مدیریت","Admin dashboard"));
  LinearLayout cards=row();
  addMetric(cards,tr("کل نصب‌ها","Total installs"),stats.optInt("total_installs"));
  addMetric(cards,tr("نصب جدید ۲۴ ساعت","New installs (24h)"),stats.optInt("new_24h"));
  content.addView(cards);
  LinearLayout cards2=row();addMetric(cards2,tr("فعال در ۳۰ روز","Active (30 days)"),stats.optInt("active_30d"));content.addView(cards2);
  if(stats.has("new_7d")||stats.has("active_7d")){
   LinearLayout cards3=row();addMetric(cards3,tr("نصب جدید ۷ روز","New installs (7 days)"),stats.optInt("new_7d"));addMetric(cards3,tr("فعال در ۷ روز","Active (7 days)"),stats.optInt("active_7d"));content.addView(cards3);
  }
  if(stats.has("inactive_30d")){
   LinearLayout cards4=row();addMetric(cards4,tr("غیرفعال در ۳۰ روز","Inactive (30 days)"),stats.optInt("inactive_30d"));content.addView(cards4);
  }
  JSONArray versions=stats.optJSONArray("versions");
  if(versions!=null && versions.length()>0){JSONObject latest=versions.optJSONObject(0);content.addView(text(tr("آخرین نسخه ثبت‌شده: ","Latest reported version: ")+latest.optString("version_name")+"  •  "+latest.optInt("installs")+" "+tr("دستگاه","devices"),16,0xff55e6a5,true));}
  content.addView(sectionTitle(tr("نسخه‌های نصب‌شده","Installed versions"),tr("توزیع نسخه‌ها میان دستگاه‌های ثبت‌شده","Version distribution across registered devices")));
  if(versions!=null)for(int i=0;i<versions.length();i++){JSONObject v=versions.optJSONObject(i);if(v!=null)content.addView(text(tr("نسخه ","Version ")+v.optString("version_name")+"  •  "+v.optInt("installs")+" "+tr("نصب","installs"),14,0xffd5def2,false));}
  content.addView(sectionTitle(tr("فعالیت‌های اخیر","Recent activity"),tr("آخرین دستگاه‌های گزارش‌دهنده به سرور","Latest devices reporting to the server")));
  JSONArray recent=stats.optJSONArray("recent");
  if(recent==null||recent.length()==0)content.addView(text(tr("هنوز اطلاعاتی ثبت نشده است.","No activity has been recorded yet."),13,0xffaebbd4,false));
  else for(int i=0;i<recent.length();i++){
   JSONObject item=recent.optJSONObject(i);if(item==null)continue;
   String when=item.optString("last_seen","").replace("T"," ").replace("Z","");
   if(when.length()>16)when=when.substring(0,16);
   content.addView(text((i+1)+". "+item.optString("app_id","—")+" • نسخه "+item.optString("version_name","—")+"\nآخرین فعالیت: "+when,13,0xffd5def2,false));
  }
  button(tr("به‌روزرسانی آمار","Refresh statistics"),()->loadDashboard(true));
  button(tr("خروج از حساب","Sign out"),()->{token="";login();});
  status.setText(tr("اتصال امن برقرار شد • به‌روزرسانی خودکار هر ۶۰ ثانیه","Secure connection • automatic refresh every 60 seconds"));
  handler.removeCallbacks(refresh);
 }
 private LinearLayout sectionTitle(String title,String subtitle){LinearLayout wrap=column();wrap.setPadding(dp(3),dp(16),dp(3),dp(4));wrap.addView(text(title,17,Color.WHITE,true));wrap.addView(text(subtitle,11,0xff8495b8,false));return wrap;}
 private void addMetric(LinearLayout parent,String label,int value){boolean dark=getPreferences(MODE_PRIVATE).getBoolean("manager_dark",true);LinearLayout c=column();c.setGravity(Gravity.CENTER_VERTICAL);c.setPadding(dp(12),dp(10),dp(12),dp(10));int[] palette=dark?(label.contains("نصب")?new int[]{0xff173b68,0xff1d2852}:label.contains("فعال")?new int[]{0xff124c4a,0xff173c50}:new int[]{0xff3d2c68,0xff252b54}):(label.contains("نصب")?new int[]{0xffc7dcff,0xffdce7ff}:label.contains("فعال")?new int[]{0xffc5eee2,0xffd9f5ed}:new int[]{0xffe4d7ff,0xffeee7ff});c.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR,palette));c.setElevation(dp(2));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(104),1);p.setMargins(dp(4),dp(7),dp(4),dp(7));parent.addView(c,p);c.addView(text(label,11,dark?0xffc2d3f4:0xff273b5d,true));TextView number=text(String.valueOf(value),27,dark?Color.WHITE:0xff17233b,true);number.setPadding(dp(3),dp(4),dp(3),0);c.addView(number);}
 private void loadDashboard(){loadDashboard(false);}
 private void loadDashboard(boolean manual){
  if(token.isEmpty()){login();return;}
  if(dashboardLoading)return;
  dashboardLoading=true;
  request("GET","/admin/stats",null,(d,e)->runOnUiThread(()->{
   dashboardLoading=false;
   if(e==null){dashboard(d);return;}
   String message=e;
   if(d!=null && "unauthorized".equalsIgnoreCase(d.optString("error"))){
    token="";hasDashboard=false;login();toast("نشست مدیر منقضی شده است؛ دوباره وارد شوید");return;
   }
   if(hasDashboard){
    if(status!=null)status.setText(tr("ارتباط با سرور موقتاً قطع شد • آمار قبلی حفظ شده است","Server temporarily unavailable • previous statistics retained"));
    if(manual)toast("به‌روزرسانی انجام نشد: "+message);
    handler.removeCallbacks(refresh);handler.postDelayed(refresh,30000);
   }else{
    showDashboardError(message);
   }
  }));
 }
 private void showDashboardError(String message){
  handler.removeCallbacks(refresh);
  base("IR_Khatary Manager");
  content.addView(text("اتصال به سرور برقرار نشد",19,Color.WHITE,true));
  content.addView(text(tr("اطلاعات پنل دریافت نشد. نشست مدیر حفظ شده است؛ اتصال را دوباره امتحان کنید.","Dashboard data could not be loaded. Your admin session is preserved; try again."),14,0xffaebbd4,false));
  content.addView(text("جزئیات خطا: "+message,12,0xffffb36b,false));
  button(tr("تلاش دوباره","Try again"),()->loadDashboard());
  button(tr("خروج از حساب","Sign out"),()->{token="";hasDashboard=false;login();});
 }
 private void loadAds(){request("GET","/admin/ads",null,(d,e)->runOnUiThread(()->{if(e!=null){toast(e);return;}showAds(d);}));}
 private void showAds(JSONObject data){
  handler.removeCallbacks(refresh);base(tr("مدیریت تبلیغات","Ad management"));
  button("+ ایجاد تبلیغ جدید",()->newAd());
  JSONArray ads=data.optJSONArray("ads");
  if(ads==null||ads.length()==0)content.addView(text("هنوز تبلیغی ثبت نشده است.",14,0xffaebbd4,false));
  else for(int i=0;i<ads.length();i++){JSONObject ad=ads.optJSONObject(i);final String id=ad.optString("id"),st=ad.optString("status");
   LinearLayout card=column();card.setPadding(dp(12),dp(8),dp(12),dp(8));card.setBackground(bg(0xff1b2540,12));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(10);content.addView(card,cp);
   card.addView(text(ad.optString("title"),16,Color.WHITE,true));
   card.addView(text(ad.optString("placement")+" • "+ad.optString("media_type","image")+" • "+st+" • نمایش "+ad.optInt("impressions")+" • کلیک "+ad.optInt("clicks"),12,0xffb7c4df,false));
   Button toggle=new Button(this);toggle.setAllCaps(false);toggle.setText(st.equals("active")?tr("توقف تبلیغ","Pause ad"):tr("فعال‌سازی","Enable"));toggle.setOnClickListener(v->request("PATCH","/admin/ads/"+id,new JSONObjectMap().put("status",st.equals("active")?"paused":"active"),(x,e)->runOnUiThread(()->{if(e==null)loadAds();else toast(e);})));card.addView(toggle);
   Button del=new Button(this);del.setAllCaps(false);del.setText(tr("حذف","Delete"));del.setOnClickListener(v->new AlertDialog.Builder(this).setMessage(tr("این تبلیغ حذف شود؟","Delete this advertisement?")).setNegativeButton(tr("لغو","Cancel"),null).setPositiveButton(tr("حذف","Delete"),(a,b)->request("DELETE","/admin/ads/"+id,null,(x,e)->runOnUiThread(()->loadAds()))).show());card.addView(del);
  }
  button(tr("بازگشت به داشبورد","Back to dashboard"),()->loadDashboard());
 }
 private void newAd(){
  LinearLayout box=column();box.setPadding(dp(12),dp(4),dp(12),dp(4));
  EditText title=new EditText(this);title.setHint(tr(tr("عنوان تبلیغ","Ad title"),"Ad title"));box.addView(title);
  EditText body=new EditText(this);body.setHint(tr(tr("متن تبلیغ","Ad text"),"Ad text"));box.addView(body);
  EditText url=new EditText(this);url.setHint(tr("لینک مقصد https://","Destination URL (https://)"));box.addView(url);
  EditText image=new EditText(this);image.setHint(tr("لینک تصویر HTTPS (تبلیغ تصویری)","Image URL (HTTPS)"));box.addView(image);
  EditText video=new EditText(this);video.setHint(tr("لینک ویدیو HTTPS (اختیاری)","Video URL (optional, HTTPS)"));box.addView(video);
  EditText mediaType=new EditText(this);mediaType.setHint(tr("نوع: image یا video","Type: image or video"));mediaType.setText("image");box.addView(mediaType);
  EditText placement=new EditText(this);placement.setHint(tr("محل نمایش","Placement"));placement.setText("ipv6");box.addView(placement);
  EditText end=new EditText(this);end.setHint(tr("تاریخ پایان ISO مثل 2027-01-01T00:00:00.000Z","End date (ISO 8601), e.g. 2027-01-01T00:00:00.000Z"));box.addView(end);
  new AlertDialog.Builder(this).setTitle(tr("تبلیغ جدید","New advertisement")).setView(box).setNegativeButton(tr("لغو","Cancel"),null).setPositiveButton(tr("ثبت","Save"),(d,w)->{
   try{JSONObject j=new JSONObject();j.put("title",title.getText().toString());j.put("body",body.getText().toString());j.put("target_url",url.getText().toString());j.put("image_url",image.getText().toString());j.put("video_url",video.getText().toString());j.put("media_type",mediaType.getText().toString().trim().toLowerCase(Locale.US));j.put("placement",placement.getText().toString());j.put("end_at",end.getText().toString());j.put("start_at",new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",Locale.US).format(new Date()));request("POST","/admin/ads",j,(x,e)->runOnUiThread(()->{if(e!=null)toast("خطا: "+e);else{toast("تبلیغ ثبت شد");loadAds();}}));}catch(Exception ex){toast("اطلاعات نامعتبر است");}
  }).show();
 }

 private void addNavigation(){
  HorizontalScrollView navScroll=new HorizontalScrollView(this);navScroll.setHorizontalScrollBarEnabled(false);
  LinearLayout nav=row();nav.setPadding(dp(2),dp(5),dp(2),dp(5));
  String[][] items={{tr("آمار","Stats"),"▦"},{tr("تبلیغات","Ads"),"▣"},{tr("اخبار","News"),"◉"},{tr("کاربران","Users"),"♙"},{"VIP","★"},{tr("آپدیت","Updates"),"⇧"},{tr("زنده","Live"),"●"},{tr("چت پشتیبانی","Support chat"),"✉"}};
  Runnable[] actions={()->loadDashboard(),()->loadAds(),()->loadAnnouncements(),()->loadUsers(""),()->loadVip(),()->loadUpdates(),()->showLive(),()->loadSupport()};
  for(int i=0;i<items.length;i++){final Runnable action=actions[i];LinearLayout cell=column();cell.setGravity(Gravity.CENTER);cell.setPadding(dp(8),dp(5),dp(8),dp(5));cell.setBackground(bg(0xff172747,10));TextView icon=text(items[i][1],18,i==3?0xffffcf69:0xff69b8ff,true);icon.setGravity(Gravity.CENTER);cell.addView(icon);TextView label=text(items[i][0],10,Color.WHITE,true);label.setGravity(Gravity.CENTER);cell.addView(label);LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(58),1);p.setMargins(dp(2),0,dp(2),0);nav.addView(cell,p);cell.setOnClickListener(v->action.run());}
  navScroll.addView(nav);root.addView(navScroll,new LinearLayout.LayoutParams(-1,dp(66)));
 }
 private void loadAnnouncements(){activePage="announcements";handler.removeCallbacks(refresh);request("GET","/admin/announcements",null,(d,e)->runOnUiThread(()->{if(e!=null){toast("اخبار: "+e);return;}showAnnouncements(d);}));}
 private void showAnnouncements(JSONObject data){
  activePage="announcements";handler.removeCallbacks(refresh);base(tr("مدیریت اخبار برنامه","App announcements"));
  content.addView(text(tr("هر خبر برای هر نصب فقط یک بار نمایش داده می‌شود. خبرهای جدید برای همه کاربران ارسال می‌شوند.","Each announcement is shown once per installation. New announcements are sent to all users."),12,0xffaebbd4,false));
  button(tr("+ ارسال خبر جدید","+ Send announcement"),()->newAnnouncement());
  button(tr("به‌روزرسانی فهرست","Refresh list"),()->loadAnnouncements());
  JSONArray rows=data.optJSONArray("announcements");
  if(rows==null||rows.length()==0){content.addView(text(tr("هنوز خبری ارسال نشده است.","No announcements sent yet."),14,0xffaebbd4,false));return;}
  for(int i=0;i<rows.length();i++){
   JSONObject item=rows.optJSONObject(i);if(item==null)continue;
   String id=item.optString("id");boolean active=item.optInt("active",1)==1;
   LinearLayout card=column();card.setPadding(dp(13),dp(10),dp(13),dp(10));card.setBackground(bg(0xff1b2540,12));
   LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(10);content.addView(card,cp);
   card.addView(text(item.optString("title"),16,Color.WHITE,true));
   TextView message=text(item.optString("message"),13,0xffd5def2,false);message.setMaxLines(5);card.addView(message);
   card.addView(text(tr("نمایش ثبت‌شده: ","Delivered: ")+item.optInt("delivered")+" • "+(active?tr("فعال","Active"):tr("متوقف","Paused")),11,active?0xff55e6a5:0xffffb36b,false));
   Button toggle=new Button(this);toggle.setAllCaps(false);toggle.setText(active?tr("توقف ارسال خبر","Pause announcement"):tr("فعال‌سازی خبر","Activate announcement"));
   toggle.setOnClickListener(v->request("PATCH","/admin/announcements/"+id,new JSONObjectMap().put("active",active?"false":"true"),(x,e)->runOnUiThread(()->{if(e!=null)toast(e);else loadAnnouncements();})));
   // PATCH expects a JSON boolean; send it with JSONObject rather than a string.
   toggle.setOnClickListener(v->{try{JSONObject body=new JSONObject();body.put("active",!active);request("PATCH","/admin/announcements/"+id,body,(x,e)->runOnUiThread(()->{if(e!=null)toast(e);else loadAnnouncements();}));}catch(Exception ex){toast(ex.getMessage());}});
   card.addView(toggle);
  }
  button(tr("بازگشت به داشبورد","Back to dashboard"),()->loadDashboard());
 }
 private void newAnnouncement(){
  LinearLayout box=column();box.setPadding(dp(10),dp(4),dp(10),dp(4));
  EditText title=new EditText(this);title.setHint(tr("عنوان خبر","Announcement title"));box.addView(title);
  EditText message=new EditText(this);message.setHint(tr("متن خبر","Announcement message"));message.setMinLines(4);message.setGravity(Gravity.TOP);box.addView(message);
  new AlertDialog.Builder(this).setTitle(tr("ارسال خبر به کاربران","Send news to users")).setView(box).setNegativeButton(tr("لغو","Cancel"),null).setPositiveButton(tr("ارسال","Send"),(d,w)->{
   try{JSONObject body=new JSONObject();body.put("title",title.getText().toString().trim());body.put("message",message.getText().toString().trim());request("POST","/admin/announcements",body,(x,e)->runOnUiThread(()->{if(e!=null)toast("ارسال خبر ناموفق: "+e);else{toast(tr("خبر ثبت شد و برای کاربران ارسال می‌شود.","Announcement published and will be delivered to users."));loadAnnouncements();}}));}
   catch(Exception ex){toast(tr("ثبت خبر ناموفق بود.","Could not publish announcement."));}
  }).show();
 }
 private void loadSupport(){activePage="support";handler.removeCallbacks(refresh);request("GET","/admin/support/tickets?status=all",null,(d,e)->runOnUiThread(()->{if(e!=null){toast("پشتیبانی: "+e);return;}showSupport(d);}));}
 private void showSupport(JSONObject data){
  activePage="support";handler.removeCallbacks(refresh);base(tr("چت پشتیبانی","Support chat"));
  button(tr("به‌روزرسانی گفتگوها","Refresh conversations"),()->loadSupport());
  JSONArray rows=data.optJSONArray("tickets");
  if(rows==null||rows.length()==0){TextView empty=text(tr("هنوز پیامی از کاربران دریافت نشده است.","No user messages yet."),14,0xffaebbd4,false);empty.setGravity(Gravity.CENTER);content.addView(empty);return;}
  for(int i=0;i<rows.length();i++){JSONObject t=rows.optJSONObject(i);if(t==null)continue;String id=t.optString("id"),state=t.optString("status"),sender=t.optString("install_id");
   LinearLayout card=column();card.setPadding(dp(13),dp(12),dp(13),dp(12));card.setBackground(bg(0xff142440,16));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(10);content.addView(card,cp);
   LinearLayout top=row();TextView icon=text("●",12,state.equals("answered")?0xff55e6a5:state.equals("closed")?0xff8a94ad:0xffffc45c,true);top.addView(icon);TextView label=text(state.equals("answered")?tr("پاسخ داده شده","Replied"):state.equals("closed")?tr("بسته شده","Closed"):tr("پیام جدید","New message"),11,state.equals("answered")?0xff55e6a5:state.equals("closed")?0xff9aa7c2:0xffffc45c,true);LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);top.addView(label,lp);card.addView(top);
   TextView idView=text(sender,13,0xff7ddcff,true);idView.setTextIsSelectable(true);idView.setPadding(0,dp(8),0,dp(5));card.addView(idView);
   TextView last=text(t.optString("last_message"),13,0xffe0e9fb,false);last.setMaxLines(2);last.setPadding(0,dp(2),0,dp(7));card.addView(last);
   TextView date=text(t.optString("updated_at"),10,0xff8799bd,false);card.addView(date);
   buttonIn(card,tr("باز کردن گفتگو و پاسخ","Open conversation and reply"),()->openSupportTicket(id));
  }
 }
 private void openSupportTicket(String id){
  request("GET","/admin/support/tickets/"+id,null,(d,e)->runOnUiThread(()->{
   if(e!=null){toast(e);return;}JSONObject t=d.optJSONObject("ticket");JSONArray msgs=d.optJSONArray("messages");
   boolean dark=getPreferences(MODE_PRIVATE).getBoolean("manager_dark",true);int textColor=dark?Color.WHITE:0xff17233b;
   LinearLayout rootChat=column();rootChat.setPadding(dp(10),dp(8),dp(10),dp(8));
   if(t!=null){TextView sender=text(tr("شناسه کاربر: ","User ID: ")+t.optString("install_id"),12,0xff28bde8,true);sender.setTextIsSelectable(true);rootChat.addView(sender);rootChat.addView(text(tr("گفتگوی خصوصی با پشتیبانی IR_Khatary","Private chat with IR_Khatary support"),13,textColor,true));}
   ScrollView history=new ScrollView(this);LinearLayout bubbles=column();bubbles.setPadding(dp(4),dp(10),dp(4),dp(10));
   if(msgs!=null)for(int i=0;i<msgs.length();i++){JSONObject x=msgs.optJSONObject(i);if(x==null)continue;boolean fromAdmin=x.optString("sender_type").equals("admin");
    LinearLayout line=row();line.setGravity(fromAdmin?Gravity.RIGHT:Gravity.LEFT);
    LinearLayout bubble=column();bubble.setPadding(dp(11),dp(8),dp(11),dp(7));GradientDrawable shape=new GradientDrawable();shape.setColor(fromAdmin?0xff10483f:0xff1a2c50);shape.setCornerRadius(dp(15));shape.setStroke(dp(1),fromAdmin?0xff168d78:0xff34558c);bubble.setBackground(shape);
    TextView message=text(x.optString("message"),13,0xfff0f5ff,false);message.setMaxWidth(dp(270));message.setTextIsSelectable(true);bubble.addView(message);
    TextView stamp=text(x.optString("created_at"),9,0xff9eb4d5,false);stamp.setGravity(Gravity.RIGHT);stamp.setPadding(0,dp(4),0,0);bubble.addView(stamp);
    LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.setMargins(dp(2),dp(4),dp(2),dp(4));line.addView(bubble,bp);bubbles.addView(line,new LinearLayout.LayoutParams(-1,-2));
   }
   history.addView(bubbles);rootChat.addView(history,new LinearLayout.LayoutParams(-1,dp(350)));
   EditText reply=new EditText(this);reply.setHint(tr("پیام خود را بنویسید...","Write a message..."));reply.setTextColor(textColor);reply.setHintTextColor(0xff8998b6);reply.setMinLines(1);reply.setMaxLines(4);reply.setPadding(dp(12),dp(9),dp(12),dp(9));reply.setBackground(bg(dark?0xff101d36:0xffe5ecf8,12));LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,-2);rp.topMargin=dp(9);rootChat.addView(reply,rp);
   AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tr("گفتگوی پشتیبانی","Support conversation")).setView(rootChat).setNegativeButton(tr("بازگشت","Back"),null).create();
   dialog.setOnShowListener(v->{Button send=dialog.getButton(AlertDialog.BUTTON_POSITIVE);});
   dialog.setButton(AlertDialog.BUTTON_POSITIVE,tr("ارسال پیام","Send message"),(di,which)->{});
   dialog.show();
   Button send=dialog.getButton(AlertDialog.BUTTON_POSITIVE);send.setOnClickListener(v->{String msg=reply.getText().toString().trim();if(msg.isEmpty()){toast(tr("متن پیام خالی است","Message is empty"));return;}send.setEnabled(false);request("POST","/admin/support/tickets/"+id,new JSONObjectMap().put("message",msg),(x,err)->runOnUiThread(()->{if(err!=null){send.setEnabled(true);toast(tr("ارسال پیام ناموفق: ","Message failed: ")+err);}else{toast(tr("پیام ارسال شد","Message sent"));dialog.dismiss();loadSupport();openSupportTicket(id);}}));});
  }));
 }
 private void loadUsers(String query){
  try{String encoded=java.net.URLEncoder.encode(query,"UTF-8");request("GET","/admin/users?q="+encoded,null,(d,e)->runOnUiThread(()->{if(e!=null){toast("خطا: "+e);return;}showUsers(d,query);}));}catch(Exception e){toast("جستجو ناموفق بود");}
 }
 private void showUsers(JSONObject data,String query){
  handler.removeCallbacks(refresh);base(tr("شناسه کاربران","User IDs"));
  EditText search=field(tr("جستجو با شناسه IRK-...","Search by IRK user ID..."));
  search.setText(query);
  button(tr("جستجوی شناسه","Search user ID"),()->loadUsers(search.getText().toString().trim()));
  JSONArray users=data.optJSONArray("users");
  if(users==null||users.length()==0)content.addView(text(tr("کاربری با این شناسه پیدا نشد.","No user found with this ID."),14,0xffaebbd4,false));
  else for(int i=0;i<users.length();i++){JSONObject u=users.optJSONObject(i);if(u==null)continue;String id=u.optString("install_id"),blocked=u.optInt("blocked")==1?"1":"0";
   LinearLayout card=column();card.setPadding(dp(12),dp(10),dp(12),dp(10));card.setBackground(bg(0xff182844,12));LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,-2);cp.bottomMargin=dp(9);content.addView(card,cp);
   card.addView(text(id,14,0xff7ddcff,true));card.addView(text(tr("نسخه ","Version ")+u.optString("version_name")+" • "+tr("آخرین فعالیت: ","Last activity: ")+u.optString("last_seen"),12,0xffb7c4df,false));
   card.addView(text(blocked.equals("1")?tr(tr("وضعیت: مسدود","Status: Blocked"),"Status: Blocked"):tr(tr("وضعیت: مجاز","Status: Allowed"),"Status: Allowed"),13,blocked.equals("1")?0xffff7777:0xff55e6a5,true));
   buttonIn(card,blocked.equals("1")?tr("رفع مسدودی","Unblock user"):tr("مسدودسازی","Block user"),()->{String endpoint="/admin/users/"+id+(blocked.equals("1")?"/unblock":"/block");JSONObject b=new JSONObjectMap().put("reason",tr("مدیریت توسط مدیر","Set by administrator"));request("POST",endpoint,b,(x,e)->runOnUiThread(()->{if(e!=null)toast("خطا: "+e);else loadUsers(query);}));});
   buttonIn(card,tr("صدور اشتراک VIP","Issue VIP subscription"),()->vipDialog(id));
  }
 }
 private void buttonIn(LinearLayout parent,String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextColor(Color.WHITE);b.setHapticFeedbackEnabled(false);b.setBackground(bg(0xff294b7b,10));b.setOnClickListener(v->action.run());parent.addView(b,new LinearLayout.LayoutParams(-1,dp(44)));}
 private void loadVip(){request("GET","/admin/vip",null,(d,e)->runOnUiThread(()->{if(e!=null){toast(e);return;}showVip(d);}));}
 private void showVip(JSONObject data){activePage="vip";handler.removeCallbacks(refresh);base(tr("اشتراک‌های VIP","VIP subscriptions"));button(tr("صدور اشتراک جدید","Issue new subscription"),()->vipDialog(""));JSONArray rows=data.optJSONArray("subscriptions");if(rows==null||rows.length()==0)content.addView(text(tr("هنوز اشتراکی صادر نشده است.","No subscriptions have been issued yet."),14,0xffaebbd4,false));else for(int i=0;i<rows.length();i++){JSONObject v=rows.optJSONObject(i);if(v==null)continue;content.addView(text(v.optString("install_id")+"\nشروع: "+v.optString("starts_at")+"\nپایان: "+v.optString("ends_at")+"\nوضعیت: "+v.optString("status"),13,Color.WHITE,false));}}
 private void vipDialog(String preset){
  LinearLayout box=column();box.setPadding(dp(10),dp(4),dp(10),dp(4));
  EditText id=new EditText(this);id.setSingleLine(true);id.setHint(tr("شناسه IRK-...","IRK user ID..."));id.setText(preset);box.addView(id);
  EditText start=new EditText(this);start.setSingleLine(true);start.setHint(tr("شروع ISO: 2026-12-15T12:00:00Z","Start (ISO 8601): 2026-12-15T12:00:00Z"));start.setText(new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'",Locale.US).format(new Date()));box.addView(start);
  EditText end=new EditText(this);end.setSingleLine(true);end.setHint(tr("پایان ISO: 2027-01-15T12:00:00Z","End (ISO 8601): 2027-01-15T12:00:00Z"));box.addView(end);
  EditText note=new EditText(this);note.setSingleLine(true);note.setHint(tr("یادداشت اختیاری","Optional note"));box.addView(note);
  new AlertDialog.Builder(this).setTitle(tr("صدور اشتراک VIP","Issue VIP subscription")).setView(box).setNegativeButton(tr("لغو","Cancel"),null).setPositiveButton("صدور",(d,w)->{try{JSONObject b=new JSONObject();b.put("install_id",id.getText().toString().trim());b.put("starts_at",start.getText().toString().trim());b.put("ends_at",end.getText().toString().trim());b.put("note",note.getText().toString());request("POST","/admin/vip",b,(x,e)->runOnUiThread(()->{if(e!=null)toast("صدور ناموفق: "+e);else{toast("اشتراک ثبت شد");loadVip();}}));}catch(Exception e){toast("اطلاعات نامعتبر است");}}).show();
 }
 private void loadUpdates(){request("GET","/admin/updates",null,(d,e)->runOnUiThread(()->{if(e!=null){toast(e);return;}showUpdates(d);}));}
 private void showUpdates(JSONObject data){activePage="updates";handler.removeCallbacks(refresh);base(tr("به‌روزرسانی برنامه","App updates"));button(tr("ثبت نسخه جدید","Publish new version"),()->updateDialog());JSONArray rows=data.optJSONArray("updates");if(rows==null||rows.length()==0)content.addView(text(tr("نسخه‌ای برای انتشار ثبت نشده است.","No app releases have been published yet."),14,0xffaebbd4,false));else for(int i=0;i<rows.length();i++){JSONObject u=rows.optJSONObject(i);if(u!=null)content.addView(text(tr("نسخه ","Version ")+u.optString("version_name")+" • "+tr("کد ","Code ")+u.optInt("version_code")+"\n"+u.optString("apk_url")+"\n"+u.optString("notes"),13,Color.WHITE,false));}}
 private void updateDialog(){LinearLayout box=column();box.setPadding(dp(10),dp(4),dp(10),dp(4));EditText name=new EditText(this);name.setHint(tr("نام نسخه، مثال 4.8.0","Version name, e.g. 4.8.0"));box.addView(name);EditText code=new EditText(this);code.setInputType(2);code.setHint("Version code");box.addView(code);EditText url=new EditText(this);url.setHint(tr("لینک مستقیم APK با HTTPS","Direct APK URL (HTTPS)"));box.addView(url);EditText notes=new EditText(this);notes.setHint(tr("توضیحات تغییرات","Release notes"));box.addView(notes);CheckBox force=new CheckBox(this);force.setText(tr("به‌روزرسانی اجباری","Force update"));force.setTextColor(Color.WHITE);box.addView(force);new AlertDialog.Builder(this).setTitle("انتشار نسخه جدید").setView(box).setNegativeButton(tr("لغو","Cancel"),null).setPositiveButton("انتشار",(d,w)->{try{JSONObject b=new JSONObject();b.put("version_name",name.getText().toString().trim());b.put("version_code",Integer.parseInt(code.getText().toString()));b.put("apk_url",url.getText().toString().trim());b.put("notes",notes.getText().toString());b.put("force_update",force.isChecked());request("POST","/admin/updates",b,(x,e)->runOnUiThread(()->{if(e!=null)toast("انتشار ناموفق: "+e);else{toast("نسخه در سرور ثبت شد");loadUpdates();}}));}catch(Exception e){toast("کد نسخه نامعتبر است");}}).show();}
 private boolean liveMonitoring=false; private final Runnable livePoll=new Runnable(){@Override public void run(){if(!liveMonitoring||token.isEmpty())return;request("GET","/admin/live",null,(d,e)->runOnUiThread(()->{if(e==null&&liveMonitoring)renderLiveCounts(d);handler.postDelayed(this,5000);}));}};
 private void showLive(){activePage="live";handler.removeCallbacks(refresh);base(tr("کاربران زنده","Live users"));content.addView(text(tr("فقط نشست‌هایی که در ۴۵ ثانیه اخیر heartbeat داده‌اند محاسبه می‌شوند.","Only sessions reporting a heartbeat within the last 45 seconds are counted."),12,0xffaebbd4,false));button(liveMonitoring?tr("توقف پایش","Stop monitoring"):"START • شروع پایش زنده",()->{liveMonitoring=!liveMonitoring;handler.removeCallbacks(livePoll);if(liveMonitoring){toast(tr("پایش زنده شروع شد","Live monitoring started"));handler.post(livePoll);}else{toast(tr("پایش زنده متوقف شد","Live monitoring stopped"));showLive();}});button("STOP • توقف پایش",()->{liveMonitoring=false;handler.removeCallbacks(livePoll);showLive();});request("GET","/admin/live",null,(d,e)->runOnUiThread(()->{if(e!=null)content.addView(text(tr("آمار زنده در دسترس نیست: ","Live statistics unavailable: ")+e,13,0xffffb36b,false));else renderLiveCounts(d);}));}
 private void renderLiveCounts(JSONObject d){if(content==null)return;content.removeAllViews();content.addView(text(liveMonitoring?tr("پایش زنده فعال است","Live monitoring is active"):tr("پایش متوقف است","Monitoring stopped"),14,liveMonitoring?0xff55e6a5:0xffffb36b,true));metricLine(tr("برنامه در پیش‌زمینه","App in foreground"),d.optInt("foreground_users"),0xff2864e8);metricLine(tr("DNS متصل و فعال","DNS connected"),d.optInt("dns_connected_users"),0xff087d65);content.addView(text(tr("آخرین بررسی: ","Last checked: ")+d.optString("checked_at"),11,0xffaebbd4,false));button("STOP / START",()->{liveMonitoring=!liveMonitoring;handler.removeCallbacks(livePoll);if(liveMonitoring)handler.post(livePoll);else showLive();});}
 private void metricLine(String label,int value,int color){LinearLayout c=column();c.setPadding(dp(14),dp(10),dp(14),dp(10));c.setBackground(bg(color,12));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,dp(90));p.bottomMargin=dp(10);content.addView(c,p);c.addView(text(label,13,Color.WHITE,true));c.addView(text(String.valueOf(value),27,Color.WHITE,true));}
 private void showAppSettings(){String[] choices={tr("زبان: فارسی","Language: Persian"),"Language: English",tr("تم: تیره","Theme: Dark"),"Theme: Light",tr("امنیت: ورود با اثر انگشت","Security: Biometric sign-in")};new AlertDialog.Builder(this).setTitle(tr("تنظیمات پنل","Panel settings")).setItems(choices,(d,which)->{if(which==0||which==1){getPreferences(MODE_PRIVATE).edit().putString("manager_language",which==0?"fa":"en").apply();toast(which==0?"زبان فارسی ذخیره شد":"English language saved");refreshActivePage();}else if(which==2||which==3){getPreferences(MODE_PRIVATE).edit().putBoolean("manager_dark",which==2).apply();toast(which==2?"تم تیره فعال شد":"Light theme enabled");refreshActivePage();}else showSecuritySettings();}).show();}

 interface Callback{void done(JSONObject data,String error);}
 private void request(String method,String path,JSONObject body,Callback cb){
  new Thread(()->{HttpURLConnection c=null;try{c=(HttpURLConnection)new URL(API+path).openConnection();c.setRequestMethod(method);c.setConnectTimeout(15000);c.setReadTimeout(25000);if(!token.isEmpty())c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");if(body!=null){c.setDoOutput(true);try(OutputStream o=c.getOutputStream()){o.write(body.toString().getBytes(StandardCharsets.UTF_8));}}int code=c.getResponseCode();InputStream in=code>=200&&code<300?c.getInputStream():c.getErrorStream();ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);JSONObject data=new JSONObject(out.toString("UTF-8"));if(code<200||code>=300)cb.done(data,data.optString("error","HTTP "+code));else cb.done(data,null);}catch(Exception e){cb.done(null,e.getMessage()==null?"network_error":e.getMessage());}finally{if(c!=null)c.disconnect();}}).start();
 }
 static class JSONObjectMap extends JSONObject { JSONObjectMap put(String k,String v){try{super.put(k,v);}catch(Exception ignored){}return this;} }
 private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 private void showSecuritySettings(){
  CheckBox enabled=new CheckBox(this);enabled.setText(tr("فعال‌سازی ورود با اثر انگشت","Enable biometric sign-in"));enabled.setTextColor(Color.WHITE);enabled.setButtonTintList(android.content.res.ColorStateList.valueOf(0xff45e6c1));enabled.setChecked(getPreferences(MODE_PRIVATE).getBoolean(BIO_PREF,false));
  new AlertDialog.Builder(this).setTitle(tr("تنظیمات امنیت","Security settings")).setView(enabled).setNegativeButton(tr("لغو","Cancel"),null).setPositiveButton("ذخیره",(d,w)->{
   if(!enabled.isChecked()){getPreferences(MODE_PRIVATE).edit().putBoolean(BIO_PREF,false).remove("bio_token").remove("bio_iv").apply();deleteBioKey();toast("ورود با اثر انگشت غیرفعال شد");return;}
   if(token.isEmpty()){toast("ابتدا یک‌بار با ایمیل و رمز عبور وارد شوید");return;}
   if(BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)!=BiometricManager.BIOMETRIC_SUCCESS){toast("اثر انگشت در دستگاه تنظیم یا در دسترس نیست");return;}
   encryptTokenWithBiometric();
  }).show();
 }
 private javax.crypto.SecretKey getBioKey() throws Exception {
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);
  if(ks.containsAlias(BIO_KEY))return (SecretKey)ks.getKey(BIO_KEY,null);
  KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  kg.init(new KeyGenParameterSpec.Builder(BIO_KEY,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
   .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
   .setUserAuthenticationRequired(true).setUserAuthenticationValidityDurationSeconds(-1)
   .setInvalidatedByBiometricEnrollment(true).build());
  return kg.generateKey();
 }
 private Cipher newBioCipher(boolean encrypt,byte[] iv) throws Exception {
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
  if(encrypt)cipher.init(Cipher.ENCRYPT_MODE,getBioKey());
  else cipher.init(Cipher.DECRYPT_MODE,getBioKey(),new GCMParameterSpec(128,iv));
  return cipher;
 }
 private void encryptTokenWithBiometric(){
  try{
   Cipher cipher=newBioCipher(true,null);
   BiometricPrompt prompt=new BiometricPrompt(this,ContextCompat.getMainExecutor(this),new BiometricPrompt.AuthenticationCallback(){
    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){try{
     Cipher authenticated=result.getCryptoObject().getCipher();byte[] encrypted=authenticated.doFinal(token.getBytes(StandardCharsets.UTF_8));
     getPreferences(MODE_PRIVATE).edit().putString("bio_token",Base64.encodeToString(encrypted,Base64.NO_WRAP)).putString("bio_iv",Base64.encodeToString(authenticated.getIV(),Base64.NO_WRAP)).putBoolean(BIO_PREF,true).apply();
     toast("ورود با اثر انگشت فعال شد");
    }catch(Exception e){toast("ذخیره امن ناموفق بود");}}
   });
   prompt.authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle(tr("فعال‌سازی ورود با اثر انگشت","Enable biometric sign-in")).setSubtitle("برای ذخیره امن نشست مدیر، اثر انگشت را تأیید کن").setNegativeButtonText(tr("لغو","Cancel")).setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build(),new BiometricPrompt.CryptoObject(cipher));
  }catch(Exception e){toast("آماده‌سازی اثر انگشت ناموفق بود: "+e.getMessage());}
 }
 private void biometricLogin(){
  base("IR_Khatary Manager");content.addView(text("در حال آماده‌سازی ورود امن...",15,0xffaebbd4,false));
  String encrypted=getPreferences(MODE_PRIVATE).getString("bio_token",""),iv=getPreferences(MODE_PRIVATE).getString("bio_iv","");
  if(encrypted.isEmpty()||iv.isEmpty()){getPreferences(MODE_PRIVATE).edit().putBoolean(BIO_PREF,false).apply();login();return;}
  try{
   Cipher cipher=newBioCipher(false,Base64.decode(iv,Base64.NO_WRAP));
   BiometricPrompt prompt=new BiometricPrompt(this,ContextCompat.getMainExecutor(this),new BiometricPrompt.AuthenticationCallback(){
    @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result){try{
     token=new String(result.getCryptoObject().getCipher().doFinal(Base64.decode(encrypted,Base64.NO_WRAP)),StandardCharsets.UTF_8);
     loadDashboard();
    }catch(Exception e){token="";toast("نشست ذخیره‌شده قابل بازگشایی نیست؛ دوباره وارد شوید");login();}}
    @Override public void onAuthenticationError(int code,CharSequence msg){login();if(code!=BiometricPrompt.ERROR_NEGATIVE_BUTTON)toast("ورود با اثر انگشت انجام نشد: "+msg);}
   });
   prompt.authenticate(new BiometricPrompt.PromptInfo.Builder().setTitle("ورود به IR_Khatary Manager").setSubtitle("برای ورود، اثر انگشت را تأیید کن").setNegativeButtonText("ورود با ایمیل و رمز").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG).build(),new BiometricPrompt.CryptoObject(cipher));
  }catch(Exception e){getPreferences(MODE_PRIVATE).edit().putBoolean(BIO_PREF,false).apply();login();}
 }
 private void deleteBioKey(){try{KeyStore ks=KeyStore.getInstance("AndroidKeyStore");ks.load(null);if(ks.containsAlias(BIO_KEY))ks.deleteEntry(BIO_KEY);}catch(Exception ignored){}}
 @Override public void onCreate(Bundle b){super.onCreate(b);if(getPreferences(MODE_PRIVATE).getBoolean(BIO_PREF,false))biometricLogin();else login();}
 @Override protected void onDestroy(){handler.removeCallbacks(refresh);handler.removeCallbacks(livePoll);super.onDestroy();}
}
