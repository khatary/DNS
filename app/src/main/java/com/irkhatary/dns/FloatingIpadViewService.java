package com.irkhatary.dns;

import android.app.*;
import android.content.*;
import android.graphics.PixelFormat;
import android.os.*;
import android.view.*;
import android.widget.*;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;

public class FloatingIpadViewService extends Service {
    public static final String ACTION_SHOW="com.irkhatary.dns.IPAD_SHOW";
    public static final String ACTION_HIDE="com.irkhatary.dns.IPAD_HIDE";
    private WindowManager wm; private View bubble,panel,trash; private boolean panelOpen=false;
    private int startX,startY,initialX,initialY; private WindowManager.LayoutParams bubbleParams;
    private int currentHeight=1500;
    @Override public void onCreate(){super.onCreate();wm=(WindowManager)getSystemService(WINDOW_SERVICE);createChannel();}
    @Override public int onStartCommand(Intent intent,int flags,int id){
        String a=intent==null?ACTION_SHOW:intent.getAction();
        if(ACTION_HIDE.equals(a)){removeViews();stopForeground(true);stopSelf();return START_NOT_STICKY;}
        currentHeight=getSharedPreferences("irkhatary_ipad_view",MODE_PRIVATE).getInt("target_height",currentHeight);
        startForeground(8271,notification());
        if(bubble==null)showBubble();
        return START_STICKY;
    }
    private void createChannel(){if(Build.VERSION.SDK_INT>=26){NotificationChannel c=new NotificationChannel("ipad_float","IPad View control",NotificationManager.IMPORTANCE_LOW);((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);}}
    private Notification notification(){Intent i=new Intent(this,MainActivity.class);PendingIntent p=PendingIntent.getActivity(this,8271,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"ipad_float"):new Notification.Builder(this);return b.setSmallIcon(R.drawable.irk_icon).setContentTitle("IPad View فعال است").setContentText("کنترل شناور رزولوشن روشن است").setContentIntent(p).setOngoing(true).build();}
    private GradientDrawable bg(int color,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(28);d.setStroke(2,stroke);return d;}
    private WindowManager.LayoutParams params(int w,int h,int type){return new WindowManager.LayoutParams(w,h,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);}
    private int overlayType(){return Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;}
    private void showBubble(){
        ImageView img=new ImageView(this);img.setImageResource(R.drawable.irk_icon);img.setScaleType(ImageView.ScaleType.CENTER_CROP);img.setBackground(bg(0xff111a45,0xff16d9ff));img.setPadding(4,4,4,4);
        bubble=img;bubbleParams=params(dp(58),dp(58),overlayType());bubbleParams.gravity=Gravity.TOP|Gravity.LEFT;bubbleParams.x=dp(12);bubbleParams.y=dp(220);wm.addView(bubble,bubbleParams);
        bubble.setOnTouchListener(new View.OnTouchListener(){float downX,downY;boolean moved;
            public boolean onTouch(View v,android.view.MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){downX=e.getRawX();downY=e.getRawY();initialX=bubbleParams.x;initialY=bubbleParams.y;moved=false;return true;}
                if(e.getAction()==MotionEvent.ACTION_MOVE){int dx=(int)(e.getRawX()-downX),dy=(int)(e.getRawY()-downY);if(Math.abs(dx)+Math.abs(dy)>12)moved=true;bubbleParams.x=initialX+dx;bubbleParams.y=initialY+dy;wm.updateViewLayout(bubble,bubbleParams);if(e.getRawY()>getResources().getDisplayMetrics().heightPixels-dp(145))showTrash();else hideTrash();return true;}
                if(e.getAction()==MotionEvent.ACTION_UP){boolean delete=e.getRawY()>getResources().getDisplayMetrics().heightPixels-dp(130);hideTrash();if(delete){try{ShizukuIpadViewBridge.restoreGeneric(FloatingIpadViewService.this);removeViews();stopForeground(true);stopSelf();}catch(Exception ex){Toast.makeText(FloatingIpadViewService.this,"بازگردانی انجام نشد: "+ex.getMessage(),Toast.LENGTH_LONG).show();}}else if(!moved)togglePanel();return true;}return true;
            }});
    }
    private void togglePanel(){if(panel!=null){wm.removeView(panel);panel=null;panelOpen=false;return;}
        LinearLayout box=new LinearLayout(this);box.setOrientation(LinearLayout.VERTICAL);box.setPadding(dp(16),dp(14),dp(16),dp(14));box.setBackground(bg(0xee101a3c,0xff23c9ff));
        TextView title=new TextView(this);title.setText("IPad View · ارتفاع");title.setTextColor(Color.WHITE);title.setTextSize(15);title.setGravity(Gravity.CENTER);box.addView(title);
        TextView value=new TextView(this);value.setText("1080 × "+currentHeight);value.setTextColor(0xff45e9ff);value.setTextSize(18);value.setGravity(Gravity.CENTER);box.addView(value);
        SeekBar seek=new SeekBar(this);seek.setMax(1700);seek.setProgress(Math.max(0,Math.min(1700,currentHeight-1300)));box.addView(seek);
        TextView hint=new TextView(this);hint.setText("ارتفاع را بکش؛ عرض 1080 ثابت است");hint.setTextColor(0xffc7d7ff);hint.setTextSize(11);hint.setGravity(Gravity.CENTER);box.addView(hint);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){public void onProgressChanged(SeekBar s,int p,boolean u){value.setText("1080 × "+(1300+p));}public void onStartTrackingTouch(SeekBar s){}public void onStopTrackingTouch(SeekBar s){int h=1300+s.getProgress();try{ShizukuIpadViewBridge.changeHeight(FloatingIpadViewService.this,h);currentHeight=h;}catch(Exception ex){Toast.makeText(FloatingIpadViewService.this,ex.getMessage(),Toast.LENGTH_LONG).show();}}});
        panel=box;WindowManager.LayoutParams lp=params(dp(260),dp(170),overlayType());lp.gravity=Gravity.TOP|Gravity.LEFT;lp.x=Math.max(dp(4),bubbleParams.x-dp(180));lp.y=Math.max(dp(30),bubbleParams.y-dp(180));wm.addView(panel,lp);panelOpen=true;
    }
    private void showTrash(){if(trash!=null)return;TextView t=new TextView(this);t.setText("🗑");t.setTextSize(30);t.setGravity(Gravity.CENTER);t.setTextColor(Color.WHITE);t.setBackground(bg(0xff8e1835,0xffff6d8b));trash=t;WindowManager.LayoutParams p=params(dp(76),dp(76),overlayType());p.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL;p.y=dp(30);wm.addView(trash,p);}
    private void hideTrash(){if(trash!=null){wm.removeView(trash);trash=null;}}
    private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private void removeViews(){try{hideTrash();if(panel!=null){wm.removeView(panel);panel=null;}if(bubble!=null){wm.removeView(bubble);bubble=null;}}catch(Exception ignored){}}
    @Override public void onDestroy(){removeViews();super.onDestroy();}
    @Override public android.os.IBinder onBind(Intent i){return null;}
}
