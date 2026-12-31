package com.neuropilot.assistant;

import android.Manifest;
import android.content.pm.PackageManager;
import android.graphics.*;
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
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker;
import com.neuropilot.core.EyePolicy;
import java.util.ArrayList;
import java.util.concurrent.*;

/** Explicit, foreground-only local face tracking; no recording, upload, or external app actions. */
public final class EyeActivity extends ComponentActivity {
    private static final int CAMERA_REQUEST=821;
    private static final String MODEL="face_landmarker.task";
    private String[] TILES={"Previous page","Next page","Count −","Count +"};
    private final Handler handler=new Handler(Looper.getMainLooper());
    private PreviewView preview; private Board board; private TextView status,values; private Button start,stop,capture; private Spinner mode;
    private LiveFusion live;
    private boolean fusion;private volatile Session session; private boolean resumed; private int page=1,count=0;
    private final Runnable watchdog=new Runnable(){public void run(){Session s=session;if(s==null)return;if(!LocalSettings.actionAllowed(EyeActivity.this)){end("Security guard: camera stopped.");return;}long now=SystemClock.elapsedRealtime();if(now-s.started>180_000){end("Session expired. Camera off.");return;}if(now-s.lastUi>750){s.gate.update(null,now);s.samples.clear();s.collecting=false;board.show(null,s.gate.nextTarget());capture.setEnabled(!s.gate.calibrated());status.setText("No recent face frame. Wait for tracking to resume.");}handler.postDelayed(this,200);}};
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle b){AppAppearance.apply(this);super.onCreate(b);fusion=getIntent().getBooleanExtra(FusionActivity.MODE,false);if(fusion)TILES=com.neuropilot.core.FusionPolicy.TILES.toArray(new String[0]);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(18),dp(20),dp(18),dp(20));scroll.addView(root);setContentView(scroll);
        if(Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets a=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(a.left,a.top,a.right,a.bottom);return i;});
        TextView title=new TextView(this);title.setText("Eye & Head Lab · v0.8");title.setTextSize(25);root.addView(title);
        TextView help=new TextView(this);help.setText("Experimental cursor. Set phone upright on a stand. Choose eye/head mode, calibrate, then hold at a tile until armed. Close both eyes for about 0.5–1 second and reopen at the same tile. Practice only; touch Stop anytime. No recording or cloud upload.");root.addView(help);if(fusion)help.setText("Fusion mode: calibrate eye or head direction, hold on the same command and deliberately blink. No phone action runs here. Touch Stop to cancel.");
        mode=new Spinner(this);mode.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,new String[]{"Eye direction","Head direction"}));root.addView(mode);
        start=new Button(this);start.setText("Start front camera");root.addView(start);start.setOnClickListener(v->requestStart());
        stop=new Button(this);stop.setText("Stop camera now");stop.setEnabled(false);root.addView(stop);stop.setOnClickListener(v->{end("Stopped. Calibration cleared.");if(fusion)finish();});
        status=new TextView(this);status.setText("Camera off. Tap Start to opt in.");root.addView(status);
        capture=new Button(this);capture.setText("Capture calibration point");capture.setEnabled(false);root.addView(capture);capture.setOnClickListener(v->{Session s=session;if(s==null||s.gate.calibrated()||s.collecting)return;s.samples.clear();s.collecting=true;s.sampleStart=SystemClock.elapsedRealtime()+450;capture.setEnabled(false);status.setText("Hold the indicated direction with eyes open…");});
        if (getIntent().getBooleanExtra(LiveFusion.MODE,false)) live = new LiveFusion(this,root,com.neuropilot.core.FusionWindow.Source.EYE, () -> resumed && session != null && session.analysis != null && session.gate.calibrated());
        preview=new PreviewView(this);preview.setImplementationMode(PreviewView.ImplementationMode.COMPATIBLE);preview.setScaleType(PreviewView.ScaleType.FIT_CENTER);
        values=new TextView(this);refresh();root.addView(values);board=new Board();root.addView(board,new LinearLayout.LayoutParams(-1,dp(225)));root.addView(preview,new LinearLayout.LayoutParams(-1,dp(120)));
    }
    @Override protected void onResume(){super.onResume();resumed=true;}
    @Override protected void onPause(){resumed=false;end("Camera off while screen is inactive.");super.onPause();}
    @Override protected void onDestroy(){end("Stopped.");handler.removeCallbacksAndMessages(null);super.onDestroy();}
    private void requestStart(){if(!resumed||session!=null||!LocalSettings.actionAllowed(this))return;if(checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.CAMERA},CAMERA_REQUEST);return;}begin();}
    @Override public void onRequestPermissionsResult(int r,String[] p,int[] g){super.onRequestPermissionsResult(r,p,g);if(r==CAMERA_REQUEST){if(g.length>0&&g[0]==PackageManager.PERMISSION_GRANTED&&resumed)begin();else status.setText("Camera permission is required; no tracking started.");}}
    private void begin(){if(!resumed||session!=null||!LocalSettings.actionAllowed(this))return;
        try(java.io.InputStream ignored=getAssets().open(MODEL)){}catch(java.io.IOException e){status.setText("Face model missing. Follow EYE_SETUP.md and rebuild.");return;}
        Session s=new Session(mode.getSelectedItemPosition()==0?EyePolicy.Mode.EYE:EyePolicy.Mode.HEAD);session=s;start.setEnabled(false);stop.setEnabled(true);mode.setEnabled(false);board.show(null,s.gate.nextTarget());status.setText("Starting local face model…");
        var future=ProcessCameraProvider.getInstance(this);future.addListener(()->{if(session!=s||!resumed||!LocalSettings.actionAllowed(this))return;try{
            s.provider=future.get();Preview p=new Preview.Builder().build();p.setSurfaceProvider(preview.getSurfaceProvider());s.analysis=new ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build();s.analysis.setAnalyzer(s.worker,img->analyze(s,img));s.provider.bindToLifecycle(this,CameraSelector.DEFAULT_FRONT_CAMERA,p,s.analysis);status.setText("Look at CENTER and tap Capture.");capture.setEnabled(true);
        }catch(Exception|LinkageError ex){end("Front camera unavailable or setup failed.");}},ContextCompat.getMainExecutor(this));handler.post(watchdog);
    }
    private static final class Session {
        final ExecutorService worker=Executors.newSingleThreadExecutor();final EyePolicy.Mode mode;final EyePolicy gate;final ArrayList<EyePolicy.Frame> samples=new ArrayList<>();
        final long started=SystemClock.elapsedRealtime();long lastUi=started,lastFrame=-1,sampleStart;boolean collecting;FaceLandmarker model;ProcessCameraProvider provider;ImageAnalysis analysis;
        Session(EyePolicy.Mode m){mode=m;gate=new EyePolicy(m);}
    }
    private void analyze(Session s,ImageProxy img){Bitmap raw=null,rotated=null;MPImage mp=null;
        try{if(session!=s||!LocalSettings.actionAllowed(this))return;long now=SystemClock.elapsedRealtime();if(s.lastFrame>=0&&now-s.lastFrame<80)return;s.lastFrame=now;
            if(s.model==null)s.model=FaceLandmarker.createFromOptions(this,FaceLandmarker.FaceLandmarkerOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).build()).setRunningMode(RunningMode.VIDEO).setNumFaces(2).setMinFaceDetectionConfidence(.65f).setMinFacePresenceConfidence(.65f).setMinTrackingConfidence(.65f).build());
            raw=img.toBitmap();Matrix matrix=new Matrix();matrix.postRotate(img.getImageInfo().getRotationDegrees());rotated=Bitmap.createBitmap(raw,0,0,raw.getWidth(),raw.getHeight(),matrix,true);mp=new BitmapImageBuilder(rotated).build();var result=s.model.detectForVideo(mp,now);EyePolicy.Frame frame=null;
            if(result.faceLandmarks().size()==1){var landmarks=result.faceLandmarks().get(0);if(landmarks.size()>=478){var points=new EyePolicy.Point[478];for(int i=0;i<478;i++)points[i]=new EyePolicy.Point(landmarks.get(i).x(),landmarks.get(i).y());frame=EyePolicy.extract(points,(double)rotated.getWidth()/rotated.getHeight());}}
            EyePolicy.Frame f=frame;runOnUiThread(()->onFrame(s,f,now));
        }catch(RuntimeException|LinkageError ex){runOnUiThread(()->{if(session==s)end("Face tracking failed. Check model/device compatibility.");});}
        finally{if(mp!=null)mp.close();if(rotated!=null&&rotated!=raw)rotated.recycle();if(raw!=null)raw.recycle();img.close();}
    }
    private void onFrame(Session s,EyePolicy.Frame f,long now){if(session!=s||!resumed||!LocalSettings.actionAllowed(this)||SystemClock.elapsedRealtime()-now>500)return;s.lastUi=SystemClock.elapsedRealtime();
        if(!s.gate.calibrated()){
            if(s.collecting){if(now<s.sampleStart)return;if(f==null){s.samples.clear();}else s.samples.add(f);
                if(now-s.sampleStart>=700&&s.samples.size()>=5){boolean accepted=s.gate.capture(EyePolicy.stableAverage(s.samples,s.mode));s.collecting=false;s.samples.clear();capture.setEnabled(!s.gate.calibrated());status.setText(accepted?(s.gate.calibrated()?"Calibrated. Look at a tile, then deliberately blink.":"Look at "+s.gate.nextTarget()+" and tap Capture."):"Point rejected. Hold steady, eyes open; move further in the indicated direction and retry.");}
                else if(now-s.sampleStart>2200){s.collecting=false;s.samples.clear();capture.setEnabled(true);status.setText("Not enough stable frames. Retry calibration point.");}}
            board.show(null,s.gate.nextTarget());return;
        }
        EyePolicy.Output out=s.gate.update(f,now);board.show(out,null);
        if(out.selected()>=0){if(live!=null){live.select(out.selected(),now);return;}if(fusion){if(out.selected()<4&&resumed&&LocalSettings.actionAllowed(this)){int tile=out.selected();end("Selection captured; camera off.");setResult(RESULT_OK,new android.content.Intent().putExtra(FusionActivity.TILE,tile));finish();}return;}switch(out.selected()){case 0->page=Math.max(1,page-1);case 1->page=Math.min(5,page+1);case 2->count=Math.max(0,count-1);case 3->count=Math.min(99,count+1);}refresh();status.setText("Selected: "+TILES[out.selected()]+". Move away before selecting again.");}
        else status.setText(f==null?"Show exactly one face with both eyes visible.":out.armed()?"Armed. Deliberate blink selects this practice tile.":"Tracking. Hold at one tile to arm.");
    }
    private void refresh(){if(values!=null)values.setText("Practice page "+page+" / 5    ·    Count "+count);}
    private void end(String message){if(live!=null)live.stop();Session old=session;session=null;handler.removeCallbacks(watchdog);if(old!=null){if(old.analysis!=null)old.analysis.clearAnalyzer();if(old.provider!=null)old.provider.unbindAll();old.worker.execute(()->{if(old.model!=null)old.model.close();});old.worker.shutdown();old.samples.clear();old.gate.reset();}if(board!=null)board.show(null,null);if(status!=null)status.setText(message);if(start!=null)start.setEnabled(true);if(stop!=null)stop.setEnabled(false);if(capture!=null)capture.setEnabled(false);if(mode!=null)mode.setEnabled(true);}
    private final class Board extends View {
        private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);private EyePolicy.Output out;private EyePolicy.Target target;
        Board(){super(EyeActivity.this);setContentDescription("Local calibration and practice board. No system cursor or external actions.");}
        void show(EyePolicy.Output x,EyePolicy.Target t){out=x;target=t;invalidate();}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();paint.setColor(Color.rgb(232,243,237));c.drawRoundRect(0,0,w,h,dp(12),dp(12),paint);
            if(target!=null){float x=w*(target==EyePolicy.Target.LEFT?.08f:target==EyePolicy.Target.RIGHT?.92f:.5f),y=h*(target==EyePolicy.Target.UP?.08f:target==EyePolicy.Target.DOWN?.92f:.5f);paint.setColor(Color.rgb(14,89,68));c.drawCircle(x,y,dp(9),paint);return;}
            for(int i=0;i<4;i++){float left=w*(i%2==0?.06f:.58f),top=h*(i<2?.06f:.58f),right=w*(i%2==0?.42f:.94f),bottom=h*(i<2?.42f:.94f);paint.setColor(out!=null&&out.tile()==i&&out.armed()?Color.rgb(215,182,87):Color.rgb(15,82,64));c.drawRoundRect(left,top,right,bottom,dp(8),dp(8),paint);paint.setColor(Color.WHITE);paint.setTextSize(dp(12));paint.setTextAlign(Paint.Align.CENTER);c.drawText(TILES[i],(left+right)/2,(top+bottom)/2+dp(4),paint);}
            if(out!=null&&out.visible()){paint.setColor(Color.rgb(190,110,20));c.drawCircle((float)out.x()*w,(float)out.y()*h,dp(9),paint);paint.setColor(Color.WHITE);c.drawCircle((float)out.x()*w,(float)out.y()*h,dp(4),paint);}
        }
    }
}
