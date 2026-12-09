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
    private WindowManager wm;
    private View bubble,panel,trash;
    private WindowManager.LayoutParams bubbleParams;
    private int currentHeight=1500, maxHeight=2400;

    @Override public void onCreate(){
        super.onCreate();
        wm=(WindowManager)getSystemService(WINDOW_SERVICE);
        createChannel();
        try { maxHeight=ShizukuIpadViewBridge.getPhysicalMaxHeight(this); }
        catch(Throwable e){ maxHeight=Math.max(1300,getResources().getDisplayMetrics().heightPixels); }
    }

    @Override public int onStartCommand(Intent intent,int flags,int id){
        String action=intent==null?ACTION_SHOW:intent.getAction();
        if(ACTION_HIDE.equals(action)){
            removeViews(); stopForeground(true); stopSelf(); return START_NOT_STICKY;
        }
        if(ACTION_SHOW.equals(action)){
            currentHeight=getSharedPreferences("irkhatary_ipad_view",MODE_PRIVATE).getInt("target_height",currentHeight);
            startForeground(8271,notification());
            if(bubble==null)showBubble();
        }
        return START_STICKY;
    }

    private void createChannel(){
        if(Build.VERSION.SDK_INT>=26){
            NotificationChannel c=new NotificationChannel("ipad_float","IPad View control",NotificationManager.IMPORTANCE_LOW);
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(c);
        }
    }
    private Notification notification(){
        Intent i=new Intent(this,MainActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent p=PendingIntent.getActivity(this,8271,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,"ipad_float"):new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.irk_icon).setContentTitle("IPad View فعال است")
            .setContentText("کنترل شناور رزولوشن روشن است").setContentIntent(p).setOngoing(true).build();
    }
    private GradientDrawable bg(int color,int stroke){
        GradientDrawable d=new GradientDrawable(); d.setColor(color); d.setCornerRadius(24); d.setStroke(2,stroke); return d;
    }
    private WindowManager.LayoutParams params(int w,int h){
        int type=Build.VERSION.SDK_INT>=26?WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY:WindowManager.LayoutParams.TYPE_PHONE;
        return new WindowManager.LayoutParams(w,h,type,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
    }
    private void showBubble(){
        ImageView img=new ImageView(this);
        img.setImageResource(R.drawable.irk_icon); img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        img.setBackground(bg(0xff111a45,0xff16d9ff)); img.setPadding(4,4,4,4);
        bubble=img; bubbleParams=params(dp(58),dp(58));
        bubbleParams.gravity=Gravity.TOP|Gravity.LEFT; bubbleParams.x=dp(12); bubbleParams.y=dp(220);
        wm.addView(bubble,bubbleParams);
        bubble.setOnTouchListener(new View.OnTouchListener(){
            float downX,downY; int initialX,initialY; boolean moved;
            @Override public boolean onTouch(View v,MotionEvent e){
                if(e.getAction()==MotionEvent.ACTION_DOWN){
                    downX=e.getRawX(); downY=e.getRawY(); initialX=bubbleParams.x; initialY=bubbleParams.y; moved=false; return true;
                }
                if(e.getAction()==MotionEvent.ACTION_MOVE){
                    int dx=(int)(e.getRawX()-downX),dy=(int)(e.getRawY()-downY);
                    if(Math.abs(dx)+Math.abs(dy)>12)moved=true;
                    bubbleParams.x=initialX+dx; bubbleParams.y=initialY+dy;
                    try{wm.updateViewLayout(bubble,bubbleParams);}catch(Throwable ignored){}
                    if(e.getRawY()>getResources().getDisplayMetrics().heightPixels-dp(145))showTrash();else hideTrash();
                    return true;
                }
                if(e.getAction()==MotionEvent.ACTION_UP){
                    boolean delete=e.getRawY()>getResources().getDisplayMetrics().heightPixels-dp(130);
                    hideTrash();
                    if(delete){
                        // Removing the floating control must NOT restore or change display size.
                        removeViews(); stopForeground(true); stopSelf();
                    } else if(!moved) togglePanel();
                    return true;
                }
                return true;
            }
        });
    }

    private void togglePanel(){
        if(panel!=null){try{wm.removeView(panel);}catch(Throwable ignored){} panel=null; return;}
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(15),dp(12),dp(15),dp(12));
        box.setBackground(bg(0xee101a3c,0xff23c9ff));

        TextView title=new TextView(this);
        title.setText("IPad View · تنظیم ارتفاع"); title.setTextColor(Color.WHITE);
        title.setTextSize(15); title.setGravity(Gravity.CENTER); box.addView(title);

        final TextView value=new TextView(this);
        value.setText("1080 × "+currentHeight); value.setTextColor(0xff45e9ff);
        value.setTextSize(18); value.setGravity(Gravity.CENTER); box.addView(value);

        final int sliderMax=Math.max(0,maxHeight-1300);
        final SeekBar seek=new SeekBar(this);
        seek.setMax(sliderMax);
        seek.setProgress(Math.max(0,Math.min(sliderMax,currentHeight-1300)));
        box.addView(seek);

        TextView range=new TextView(this);
        range.setText("حداقل 1300  ·  حداکثر "+maxHeight+" px  ·  عرض ثابت 1080");
        range.setTextColor(0xffc7d7ff); range.setTextSize(10); range.setGravity(Gravity.CENTER);
        box.addView(range);

        Button refresh=new Button(this);
        refresh.setText("↻  بازگردانی رزولوشن اصلی");
        refresh.setTextSize(12); refresh.setTextColor(Color.WHITE);
        refresh.setBackground(bg(0xff24345f,0xff55dfff));
        LinearLayout.LayoutParams rp=new LinearLayout.LayoutParams(-1,dp(42));
        rp.topMargin=dp(8); box.addView(refresh,rp);
        refresh.setOnClickListener(v->{
            try{
                ShizukuIpadViewBridge.restoreGeneric(FloatingIpadViewService.this);
                currentHeight=maxHeight;
                seek.setProgress(sliderMax);
                value.setText("1080 × "+currentHeight);
                Toast.makeText(FloatingIpadViewService.this,"رزولوشن اصلی بازگردانی شد.",Toast.LENGTH_SHORT).show();
            }catch(Exception ex){
                Toast.makeText(FloatingIpadViewService.this,"بازگردانی ناموفق: "+ex.getMessage(),Toast.LENGTH_LONG).show();
            }
        });

        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            public void onProgressChanged(SeekBar s,int progress,boolean user){value.setText("1080 × "+(1300+progress));}
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){
                int h=Math.min(maxHeight,1300+s.getProgress());
                try{
                    ShizukuIpadViewBridge.changeHeight(FloatingIpadViewService.this,h);
                    currentHeight=h;
                    Toast.makeText(FloatingIpadViewService.this,"ارتفاع روی "+h+" تنظیم شد.",Toast.LENGTH_SHORT).show();
                }catch(Exception ex){
                    Toast.makeText(FloatingIpadViewService.this,ex.getMessage(),Toast.LENGTH_LONG).show();
                    currentHeight=getSharedPreferences("irkhatary_ipad_view",MODE_PRIVATE).getInt("target_height",maxHeight);
                    seek.setProgress(Math.max(0,Math.min(sliderMax,currentHeight-1300)));
                }
            }
        });

        panel=box;
        WindowManager.LayoutParams lp=params(dp(280),dp(230));
        lp.gravity=Gravity.TOP|Gravity.LEFT;
        lp.x=Math.max(dp(4),bubbleParams.x-dp(195));
        lp.y=Math.max(dp(30),bubbleParams.y-dp(210));
        wm.addView(panel,lp);
    }

    private void showTrash(){
        if(trash!=null)return;
        TextView t=new TextView(this); t.setText("🗑"); t.setTextSize(30);
        t.setGravity(Gravity.CENTER); t.setTextColor(Color.WHITE);
        t.setBackground(bg(0xff8e1835,0xffff6d8b)); trash=t;
        WindowManager.LayoutParams p=params(dp(76),dp(76));
        p.gravity=Gravity.BOTTOM|Gravity.CENTER_HORIZONTAL; p.y=dp(30); wm.addView(trash,p);
    }
    private void hideTrash(){if(trash!=null){try{wm.removeView(trash);}catch(Throwable ignored){} trash=null;}}
    private int dp(int x){return (int)(x*getResources().getDisplayMetrics().density+.5f);}
    private void removeViews(){
        hideTrash();
        if(panel!=null){try{wm.removeView(panel);}catch(Throwable ignored){} panel=null;}
        if(bubble!=null){try{wm.removeView(bubble);}catch(Throwable ignored){} bubble=null;}
    }
    @Override public void onDestroy(){removeViews();super.onDestroy();}
    @Override public IBinder onBind(Intent intent){return null;}
}