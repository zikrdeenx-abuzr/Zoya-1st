package com.neuropilot.assistant;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.media.AudioManager;
import android.os.*;
import android.view.*;
import android.widget.*;
import androidx.activity.ComponentActivity;
import androidx.camera.core.*;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;
import com.google.mediapipe.framework.image.BitmapImageBuilder;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.tasks.core.BaseOptions;
import com.google.mediapipe.tasks.vision.core.RunningMode;
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker;
import com.neuropilot.core.GesturePolicy;
import java.util.concurrent.*;

/** Visible, opt-in gesture lab; no accessibility service, overlays or arbitrary touch injection. */
public final class GestureActivity extends ComponentActivity {
    private static final int CAMERA_REQUEST=720;
    private static final String MODEL="hand_landmarker.task";
    private String[] TILES={"Previous page","Next page","Volume −","Volume +"};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private PreviewView preview; private Board board; private TextView status,pageLabel; private Button start,stop;
    private LiveFusion live;
    private ScrollView practiceScroll;
    private boolean scrollTiles;
    private boolean fusion;private volatile Session session; private boolean resumed; private int page=1;
    private final Runnable watchdog=new Runnable(){public void run(){Session s=session;if(s==null)return;if(!LocalSettings.actionAllowed(GestureActivity.this)){end("Security guard: camera stopped.");return;}long now=SystemClock.elapsedRealtime();if(now-s.started>90_000){end("Session timeout. Tap Start to continue.");return;}if(now-s.lastUi>750)board.show(null);handler.postDelayed(this,200);}};
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){AppAppearance.apply(this);super.onCreate(b);fusion=getIntent().getBooleanExtra(FusionActivity.MODE,false);if(fusion)TILES=com.neuropilot.core.FusionPolicy.TILES.toArray(new String[0]);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);practiceScroll=scroll;LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(24),dp(18),dp(24));scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
        TextView title=new TextView(this);title.setText("Gesture Lab");title.setTextSize(26);root.addView(title);
        TextView help=new TextView(this);help.setText("Point with one index finger to move the cursor. Hold on a tile, then pinch to select. Fist pauses after pointing; open palm held for a moment stops. Volume changes require a touch confirmation. One hand only. No camera recording.");root.addView(help);if(fusion)help.setText("Fusion mode: point, hold and pinch to select the same command. No phone action runs here. Palm or fist cancels.");
        start=new Button(this);start.setText("Start front camera");root.addView(start);start.setOnClickListener(v->requestStart());
        stop=new Button(this);stop.setText("Stop camera now");stop.setEnabled(false);root.addView(stop);stop.setOnClickListener(v->{end("Stopped.");if(fusion)finish();});
        if(!fusion){
            Switch scrolling=new Switch(this);scrolling.setText("Use lower tiles to scroll instead of changing volume");root.addView(scrolling);
            scrolling.setOnCheckedChangeListener((button,on)->{
                if(session!=null)end("Mapping changed. Start the camera again.");
                scrollTiles=on;TILES[2]=on?"Scroll up":"Volume −";TILES[3]=on?"Scroll down":"Volume +";
                if(board!=null)board.invalidate();
            });
            Button calibrate=new Button(this);calibrate.setText("Calibrate cursor center");root.addView(calibrate);
            calibrate.setOnClickListener(v->{
                Session active=session;if(active==null||!LocalSettings.actionAllowed(this))return;
                active.calibrating=true;active.calibrationRequested=true;
                if(board!=null)board.show(null);
                status.setText("Point steadily at the center for about one second.");
            });
        }
        status=new TextView(this);status.setText("Camera off. Tap Start to opt in.");root.addView(status);
        if (getIntent().getBooleanExtra(LiveFusion.MODE,false)) live = new LiveFusion(this,root,com.neuropilot.core.FusionWindow.Source.HAND, () -> resumed && session != null && session.analysis != null);
        preview=new PreviewView(this);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);root.addView(preview,new LinearLayout.LayoutParams(-1,dp(190)));
        pageLabel=new TextView(this);pageLabel.setText("Practice page 1 / 5");root.addView(pageLabel);
        board=new Board();root.addView(board,new LinearLayout.LayoutParams(-1,dp(230)));
    }
    @Override protected void onResume(){super.onResume();resumed=true;}
    @Override protected void onPause(){resumed=false;end("Camera off when screen is inactive.");super.onPause();}
    @Override protected void onDestroy(){end("Stopped.");handler.removeCallbacksAndMessages(null);super.onDestroy();}
    private void requestStart(){if(!resumed||session!=null||!LocalSettings.actionAllowed(this))return;if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_REQUEST);return;}begin();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==CAMERA_REQUEST){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED&&resumed)begin();else status.setText("Camera permission is required; no tracking started.");}}
    private void begin(){if(!resumed||session!=null||!LocalSettings.actionAllowed(this))return;
        try(java.io.InputStream ignored=getAssets().open(MODEL)){}catch(java.io.IOException e){status.setText("Hand model missing. Follow GESTURE_SETUP.md and rebuild.");return;}
        Session s=new Session();session=s;start.setEnabled(false);stop.setEnabled(true);status.setText("Starting local camera and hand model…");
        var future=ProcessCameraProvider.getInstance(this);
        future.addListener(()->{if(session!=s||!resumed||!LocalSettings.actionAllowed(this))return;try{
            s.provider=future.get();Preview p=new Preview.Builder().build();p.setSurfaceProvider(preview.getSurfaceProvider());
            s.analysis=new ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();
            s.analysis.setAnalyzer(s.worker,img->analyze(s,img));
            s.provider.bindToLifecycle(this,CameraSelector.DEFAULT_FRONT_CAMERA,p,s.analysis);
            status.setText("Camera active. Point at a practice tile.");
        }catch(Exception|LinkageError ex){end("Front camera unavailable or setup failed.");}},ContextCompat.getMainExecutor(this));
        handler.post(watchdog);
    }
    private static final class Session {
        final ExecutorService worker=Executors.newSingleThreadExecutor(); final GesturePolicy gate=new GesturePolicy();
        final long started=SystemClock.elapsedRealtime(); long lastUi=started,lastFrame=-1;
        volatile boolean calibrationRequested,calibrating;
        com.neuropilot.core.HandCalibration calibration=new com.neuropilot.core.HandCalibration();
        com.neuropilot.core.HandCalibration pendingCalibration;
        HandLandmarker model; ProcessCameraProvider provider; ImageAnalysis analysis;
    }
    private void analyze(Session s,ImageProxy img){Bitmap raw=null,rotated=null;MPImage mp=null;
        try{if(session!=s||!LocalSettings.actionAllowed(this))return;long now=SystemClock.elapsedRealtime();if(s.lastFrame>=0&&now-s.lastFrame<80)return;s.lastFrame=now;
            if(s.model==null)s.model=HandLandmarker.createFromOptions(this,HandLandmarker.HandLandmarkerOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build()).setRunningMode(RunningMode.VIDEO).setNumHands(2).setMinHandDetectionConfidence(.65f).setMinHandPresenceConfidence(.65f).setMinTrackingConfidence(.65f).build());
            raw=img.toBitmap();Matrix matrix=new Matrix();matrix.postRotate(img.getImageInfo().getRotationDegrees());rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),matrix,true);
            mp=new BitmapImageBuilder(rotated).build();var result=s.model.detectForVideo(mp,now);GesturePolicy.Frame frame=null;
            if(result.landmarks().size()==1){var landmarks=result.landmarks().get(0);if(landmarks.size()==21){var points=new GesturePolicy.Point[21];for(int i=0;i<21;i++)points[i]=new GesturePolicy.Point(landmarks.get(i).x(),landmarks.get(i).y());frame=GesturePolicy.classify(points,(double)rotated.getWidth()/rotated.getHeight());}}
            if(s.calibrationRequested){
                s.calibrationRequested=false;
                s.pendingCalibration=new com.neuropilot.core.HandCalibration();
                s.gate.reset();
            }
            if(s.pendingCalibration!=null){
                if(frame!=null&&frame.pose()==GesturePolicy.Pose.PALM){
                    if(s.gate.update(frame,now).event()==GesturePolicy.Event.STOP){
                        runOnUiThread(()->{if(session==s)end("Palm stop. Camera off.");});
                    }
                }else s.gate.reset();
                if(s.pendingCalibration.collect(frame,now)){
                    s.calibration=s.pendingCalibration;s.pendingCalibration=null;
                    runOnUiThread(()->{if(session==s&&!s.calibrationRequested){s.calibrating=false;status.setText("Center calibrated. Point again before selecting.");}});
                }
                return;
            }
            var out=s.gate.update(s.calibration.apply(frame),now);final String pose=frame==null?"Show exactly one hand":frame.pose().name();
            runOnUiThread(()->{if(session!=s||!resumed||!LocalSettings.actionAllowed(this)||SystemClock.elapsedRealtime()-now>500)return;s.lastUi=SystemClock.elapsedRealtime();if(s.calibrating)return;board.show(out);status.setText("Camera active · "+pose);if(out.event()==GesturePolicy.Event.STOP||out.event()==GesturePolicy.Event.PAUSE){end(out.event()==GesturePolicy.Event.STOP?"Palm stop. Camera off.":"Fist pause. Camera off; tap Start to resume.");if(fusion)finish();}else if(out.event()==GesturePolicy.Event.SELECT&&!s.calibrationRequested)select(out.tile(),now);});
        }catch(RuntimeException|LinkageError ex){runOnUiThread(()->{if(session==s)end("Hand tracking failed. Check model/device compatibility.");});}
        finally{if(mp!=null)mp.close();if(rotated!=null&&rotated!=raw)rotated.recycle();if(raw!=null)raw.recycle();img.close();}
    }
    private void select(int tile,long at){if(live!=null){live.select(tile,at);return;}if(fusion){if(tile>=0&&tile<4&&resumed&&LocalSettings.actionAllowed(this)){end("Selection captured; camera off.");setResult(RESULT_OK,new android.content.Intent().putExtra(FusionActivity.TILE,tile));finish();}return;}if(tile==0||tile==1){page=Math.max(1,Math.min(5,page+(tile==0?-1:1)));pageLabel.setText("Practice page "+page+" / 5");return;}if(tile!=2&&tile!=3)return;
        if(scrollTiles){practiceScroll.smoothScrollBy(0,dp(tile==2?-140:140));return;}
        end("Camera off while reviewing volume action.");new AlertDialog.Builder(this).setTitle(TILES[tile]).setMessage("Confirm this media-volume change?").setNegativeButton("Cancel",null).setPositiveButton("Confirm",(d,w)->{if(!resumed||!LocalSettings.actionAllowed(this))return;try{AudioManager a=getSystemService(AudioManager.class);a.adjustStreamVolume(AudioManager.STREAM_MUSIC,tile==2?AudioManager.ADJUST_LOWER:AudioManager.ADJUST_RAISE,AudioManager.FLAG_SHOW_UI);status.setText("Volume change requested. Camera remains off.");}catch(RuntimeException ex){status.setText("Volume action unavailable.");}}).show();
    }
    private void end(String message){if(live!=null)live.stop();Session old=session;session=null;handler.removeCallbacks(watchdog);if(old!=null){if(old.analysis!=null)old.analysis.clearAnalyzer();if(old.provider!=null)old.provider.unbindAll();old.worker.execute(()->{if(old.model!=null)old.model.close();});old.worker.shutdown();}if(board!=null)board.show(null);if(status!=null)status.setText(message);if(start!=null)start.setEnabled(true);if(stop!=null)stop.setEnabled(false);}
    private final class Board extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private GesturePolicy.Output out;
        Board(){super(GestureActivity.this);setContentDescription("Gesture practice board: previous, next, volume down, volume up. Pointer moves on this board only.");}
        void show(GesturePolicy.Output x){out=x;invalidate();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();paint.setColor(Color.rgb(230,242,235));c.drawRoundRect(0,0,w,h,dp(12),dp(12),paint);
            for(int i=0;i<4;i++){float left=(i%2==0?.05f:.54f)*w, right=(i%2==0?.46f:.95f)*w,top=(i<2?.08f:.54f)*h,bottom=(i<2?.46f:.92f)*h;paint.setColor(out!=null&&out.tile()==i?Color.rgb(200,177,110):Color.rgb(21,78,62));c.drawRoundRect(left,top,right,bottom,dp(10),dp(10),paint);paint.setColor(out!=null&&out.tile()==i?Color.BLACK:Color.WHITE);paint.setTextAlign(Paint.Align.CENTER);paint.setTextSize(dp(14));c.drawText(TILES[i],(left+right)/2,(top+bottom)/2+dp(5),paint);}
            if(out!=null&&out.visible()){paint.setColor(Color.WHITE);c.drawCircle((float)out.x()*w,(float)out.y()*h,dp(10),paint);paint.setColor(Color.rgb(180,110,20));c.drawCircle((float)out.x()*w,(float)out.y()*h,dp(6),paint);}
        }
    }
}
