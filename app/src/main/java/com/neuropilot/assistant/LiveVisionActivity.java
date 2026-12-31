package com.neuropilot.assistant;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.mlkit.vision.label.ImageLabeler;
import com.neuropilot.core.VisionPolicy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Local, foreground-only image category predictions; not object locations or identification. */
public final class LiveVisionActivity extends ComponentActivity {
    private static final int CAMERA=924;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private PreviewView preview;private Button start,stop;private TextView status,labels;private boolean visible;private volatile Session session;
    private static long now(){return SystemClock.elapsedRealtime();}
    private static final class Session {
        final long started=now();long lastFrame=-1,lastResult=-1;final ExecutorService worker=Executors.newSingleThreadExecutor();
        ProcessCameraProvider provider;Preview preview;ImageAnalysis analysis;ImageLabeler labeler;
    }
    private final Runnable watchdog=new Runnable(){public void run(){Session s=session;if(s==null)return;if(!VisionPolicy.active(visible,LocalSettings.actionAllowed(LiveVisionActivity.this),s.started,now())){end("Session ended: timeout, lock or security pause.");return;}
        if(!VisionPolicy.fresh(s.lastResult,now()))labels.setText("");handler.postDelayed(this,200);}};
    @Override public void onCreate(Bundle state){AppAppearance.apply(this);super.onCreate(state);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);DashboardUi ui=new DashboardUi(this);ui.hero("Live Vision Lab","Rear camera · local image labels");
        ui.text("Tap Start to use the rear camera for up to 90 seconds. Predictions are general image categories, not object locations or identities. No recording, storage, upload or phone action.",15);
        start=ui.button("Start rear camera",this::request);stop=ui.button("Stop camera now",()->end("Stopped."));stop.setEnabled(false);
        preview=new PreviewView(this);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);ui.root.addView(preview,new LinearLayout.LayoutParams(-1,ui.dp(220)));
        status=ui.text("Camera off.",14);labels=ui.text("",18);labels.setSaveEnabled(false);
    }
    @Override protected void onResume(){super.onResume();visible=true;}
    @Override protected void onPause(){visible=false;end("Camera off when screen is inactive.");super.onPause();}
    @Override protected void onDestroy(){end("Stopped.");handler.removeCallbacksAndMessages(null);super.onDestroy();}
    private void request(){if(!visible||session!=null||!LocalSettings.actionAllowed(this))return;if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA);return;}begin();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==CAMERA){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED&&visible)begin();else status.setText("Camera permission not granted. No camera started.");}}
    private void begin(){if(!visible||session!=null||!LocalSettings.actionAllowed(this))return;Session s=new Session();session=s;start.setEnabled(false);stop.setEnabled(true);status.setText("Starting local camera…");
        try{var future=ProcessCameraProvider.getInstance(this);future.addListener(()->{if(session!=s||!visible||!LocalSettings.actionAllowed(this))return;try{
            s.provider=future.get();s.preview=new Preview.Builder().build();s.preview.setSurfaceProvider(preview.getSurfaceProvider());s.analysis=new ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).setTargetResolution(new android.util.Size(640,480)).build();s.analysis.setAnalyzer(s.worker,img->analyze(s,img));s.provider.bindToLifecycle(this,CameraSelector.DEFAULT_BACK_CAMERA,s.preview,s.analysis);status.setText("Camera active · waiting for labels.");
        }catch(Exception|LinkageError e){end("Rear camera or vision model unavailable.");}},ContextCompat.getMainExecutor(this));handler.post(watchdog);}catch(RuntimeException e){end("Camera setup failed.");}}
    private void analyze(Session s,ImageProxy image){Bitmap raw=null,rotated=null;try{
        long t=now();if(session!=s||!LocalSettings.actionAllowed(this)||!VisionPolicy.frameDue(s.lastFrame,t))return;s.lastFrame=t;
        raw=image.toBitmap();Matrix m=new Matrix();m.postRotate(image.getImageInfo().getRotationDegrees());rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),m,true);
        if(s.labeler==null)s.labeler=LocalVision.newLabeler();String text=LocalVision.labels(s.labeler,rotated);
        runOnUiThread(()->{if(session!=s||!VisionPolicy.active(visible,LocalSettings.actionAllowed(this),s.started,now())||!VisionPolicy.fresh(t,now()))return;s.lastResult=t;labels.setText(text);status.setText(text.isEmpty()?"No confident label. Try better light.":"Local predictions · verify before use.");});
    }catch(Exception|LinkageError e){runOnUiThread(()->{if(session==s)end("Local recognition failed. Check model/device compatibility.");});}finally{if(rotated!=null&&rotated!=raw)rotated.recycle();if(raw!=null)raw.recycle();image.close();}}
    private void end(String reason){Session old=session;session=null;handler.removeCallbacks(watchdog);if(old!=null){if(old.analysis!=null)old.analysis.clearAnalyzer();if(old.provider!=null){if(old.preview!=null&&old.analysis!=null)old.provider.unbind(old.preview,old.analysis);else if(old.preview!=null)old.provider.unbind(old.preview);}old.worker.execute(()->{if(old.labeler!=null)old.labeler.close();});old.worker.shutdown();}if(labels!=null)labels.setText("");if(status!=null)status.setText(reason);if(start!=null)start.setEnabled(true);if(stop!=null)stop.setEnabled(false);}
}
