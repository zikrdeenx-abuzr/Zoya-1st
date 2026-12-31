package com.neuropilot.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.KeyguardManager;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.StatFs;
import android.provider.Settings;
import android.speech.SpeechRecognizer;
import android.widget.TextView;
import com.neuropilot.core.HealthPolicy;
import com.neuropilot.core.HealthPolicy.Signal;
import java.io.InputStream;
import java.util.function.BooleanSupplier;

/** On-demand read-only probes, no network traffic, no permission requests. */
public final class DiagnosticsActivity extends Activity {
    private TextView status;
    @Override public void onCreate(Bundle saved) {
        AppAppearance.apply(this);super.onCreate(saved);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        DashboardUi ui=new DashboardUi(this);
        ui.hero("System diagnostics","Local readiness checks. No personal data or network tests.");
        status=ui.text("",15);
        ui.button("Refresh checks",this::refresh);
        ui.button("Open app permission settings",()->open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
        ui.button("Open Security Center",()->open(new Intent(this,SecurityActivity.class)));
        ui.text("A ready result only means the particular prerequisite was observed, not that the module works. Missing optional permissions do not mean the app is broken.",14);
    }
    private void open(Intent i){try{startActivity(i);}catch(RuntimeException e){status.append("\nRequested settings unavailable.");}}
    private Signal probe(BooleanSupplier p){try{return p.getAsBoolean()?Signal.YES:Signal.NO;}catch(RuntimeException e){return Signal.UNKNOWN;}}
    private Signal asset(String name){try(InputStream in=getAssets().open(name)){return in.read()>=0?Signal.YES:Signal.NO;}catch(java.io.FileNotFoundException e){return Signal.NO;}catch(java.io.IOException|RuntimeException e){return Signal.UNKNOWN;}}
    private Signal lowMemory(){try{ActivityManager am=getSystemService(ActivityManager.class);if(am==null)return Signal.UNKNOWN;ActivityManager.MemoryInfo i=new ActivityManager.MemoryInfo();am.getMemoryInfo(i);return i.lowMemory?Signal.YES:Signal.NO;}catch(RuntimeException e){return Signal.UNKNOWN;}}
    private long space(){try{return new StatFs(getFilesDir().getAbsolutePath()).getAvailableBytes();}catch(RuntimeException e){return -1;}}
    private void refresh(){
        HealthPolicy.Snapshot s=new HealthPolicy.Snapshot(probe(()->LocalSettings.paused(this)),probe(()->LocalSettings.unlocked(this)),
            probe(()->getSystemService(KeyguardManager.class).isDeviceSecure()),
            probe(()->checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED),
            probe(()->checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED),
            asset("hand_landmarker.task"),asset("face_landmarker.task"),probe(()->SpeechRecognizer.isRecognitionAvailable(this)),
            probe(()->{RoleManager r=getSystemService(RoleManager.class);return r.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)&&r.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);}),
            probe(()->MessageListener.current()!=null),space(),lowMemory());
        long heapMiB=(Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())/(1024*1024);
        long cpuMillis=android.os.Process.getElapsedCpuTime();
        status.setText(HealthPolicy.report(s)+"\nJava heap in use: "+heapMiB+" MiB\nProcess CPU time since start: "+cpuMillis+" ms");
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }
    @Override protected void onResume(){super.onResume();if(status!=null)refresh();}
}
