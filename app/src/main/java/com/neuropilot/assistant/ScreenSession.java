package com.neuropilot.assistant;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.graphics.*;
import android.hardware.display.*;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.util.DisplayMetrics;
import com.neuropilot.core.SecretaryPolicy;
import java.util.concurrent.*;

/** Explicit, 30-second projection; one sampled frame, no file or network sink. */
public final class ScreenSession extends Service {
    static final String STOP="stop";
    private static String excerpt="";
    private static long stamp,epoch;
    static synchronized String take(Context c){
        String s=SystemClock.elapsedRealtime()-stamp<=60000 && LocalSettings.authorized(c,epoch)?excerpt:"";
        excerpt="";return s;
    }
    static synchronized void wipe(){excerpt="";}
    private static synchronized void publish(String value,long guard){excerpt=value;stamp=SystemClock.elapsedRealtime();epoch=guard;}
    private MediaProjection projection;private VirtualDisplay display;private ImageReader reader;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean running,busy;private long next,guard,deadline;
    private final Runnable guardCheck=new Runnable(){public void run(){
        if(!running)return;
        if(!LocalSettings.authorized(ScreenSession.this,guard)){wipe();end();return;}
        if(SystemClock.elapsedRealtime()>=deadline){end();return;}main.postDelayed(this,250);
    }};
    @Override public IBinder onBind(Intent i){return null;}
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){wipe();end();return START_NOT_STICKY;}
        if(running)return START_NOT_STICKY;
        wipe();
        try{
            if(!LocalSettings.actionAllowed(this))throw new IllegalStateException();
            guard=LocalSettings.epoch();
            NotificationManager manager=getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel("screen_ocr","Active screen reading",NotificationManager.IMPORTANCE_LOW));
            PendingIntent stop=PendingIntent.getService(this,90,new Intent(this,ScreenSession.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
            Notification note=new Notification.Builder(this,"screen_ocr").setSmallIcon(R.drawable.pilot_icon)
                .setContentTitle("NeuroPilot is reading screen text").setContentText("30-second local session").setOngoing(true)
                .addAction(new Notification.Action.Builder(null,"Stop and discard",stop).build()).build();
            startForeground(909,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            Intent grant=i.getParcelableExtra("grant");
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,grant);
            projection.registerCallback(new MediaProjection.Callback(){@Override public void onStop(){if(running){wipe();end();}}},main);
            DisplayMetrics m=getResources().getDisplayMetrics();double scale=Math.min(1,960.0/Math.max(m.widthPixels,m.heightPixels));
            int w=Math.max(1,(int)(m.widthPixels*scale)),h=Math.max(1,(int)(m.heightPixels*scale));
            reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,2);
            boolean hindi=i.getBooleanExtra("hindi",false);
            reader.setOnImageAvailableListener(r->frame(r,w,h,hindi),main);
            running=true;deadline=SystemClock.elapsedRealtime()+30000;
            display=projection.createVirtualDisplay("NeuroPilot reviewed OCR",w,h,m.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,main);
            guardCheck.run();
        }catch(RuntimeException e){wipe();end();}
        return START_NOT_STICKY;
    }
    private void frame(ImageReader r,int w,int h,boolean hindi){
        try(Image img=r.acquireLatestImage()){
            long now=SystemClock.elapsedRealtime();
            if(img==null||!running||busy||now<next||!LocalSettings.authorized(this,guard))return;
            Image.Plane p=img.getPlanes()[0];int stride=p.getRowStride()/4;
            if(p.getPixelStride()!=4||stride<w||stride>w+256)return;
            Bitmap padded=Bitmap.createBitmap(stride,h,Bitmap.Config.ARGB_8888);
            try{padded.copyPixelsFromBuffer(p.getBuffer());}catch(RuntimeException e){padded.recycle();throw e;}
            Bitmap bitmap=Bitmap.createBitmap(padded,0,0,w,h);if(bitmap!=padded)padded.recycle();
            busy=true;next=now+2400;
            worker.execute(()->{
                String clean="";
                try{String raw=LocalVision.text(bitmap,hindi);
                    if(SecretaryPolicy.risk(raw)==SecretaryPolicy.Risk.NORMAL && !raw.contains("@"))
                        clean=raw.substring(0,Math.min(raw.length(),600));
                }catch(Exception|LinkageError ignored){}finally{bitmap.recycle();}
                String text=clean;main.post(()->{busy=false;if(running&&LocalSettings.authorized(this,guard))publish(text,guard);});
            });
        }catch(RuntimeException e){wipe();end();}
    }
    private void end(){
        running=false;main.removeCallbacks(guardCheck);
        if(display!=null){display.release();display=null;}
        if(reader!=null){reader.close();reader=null;}
        if(projection!=null){projection.stop();projection=null;}
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();
    }
    @Override public void onDestroy(){end();worker.shutdown();super.onDestroy();}
}
