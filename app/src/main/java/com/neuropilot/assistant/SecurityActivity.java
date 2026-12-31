package com.neuropilot.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.app.role.RoleManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.TextView;
import com.neuropilot.core.AuditPolicy;
import java.text.DateFormat;
import java.util.Date;

/** System credential confirmation; no app-owned PIN or biometric data. */
public final class SecurityActivity extends Activity {
    private static final int CONFIRM_RESUME=713;
    private android.os.CancellationSignal biometric;
    private TextView status;
    private boolean awaitingCredential;
    @Override public void onCreate(Bundle b){
        AppAppearance.apply(this);super.onCreate(b);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        DashboardUi ui=new DashboardUi(this);
        ui.hero("Security center","Pause guarded actions and review permissions.");status=ui.text("",15);
        ui.button("Emergency pause",()->{cancelBiometric();awaitingCredential=false;boolean ok=LocalSettings.pause(this);AuditStore.record(this,ok?AuditPolicy.Event.PAUSE_SAVED:AuditPolicy.Event.PAUSE_UNCONFIRMED);refresh();if(!ok)warn("Could not confirm durable pause. Revoke screening and notification access in Android Settings.");});
        ui.button("Resume guarded actions (communication rules stay OFF)",this::confirmResume);
        if(android.os.Build.VERSION.SDK_INT>=30)ui.button("Resume with biometric or screen lock",this::biometricResume);
        ui.section("Local action history");
        ui.button("View recent security events",this::showHistory);
        ui.button("Clear local event history",()->new AlertDialog.Builder(this).setTitle("Clear local event history?").setMessage("This does not change security settings.").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->warn(AuditStore.clear(this)?"History cleared.":"Could not confirm clear.")).show());
        ui.text("Up to 64 events. Records selected guard changes and Brain dispatch attempts, not actual completion or a complete security log. No command content. Encrypted locally with an Android Keystore key. Older entries migrate on first access.",13);
        ui.section("System permissions");
        ui.button("App permissions in Android settings",()->settings(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName()))));
        ui.button("Notification access settings",()->settings(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        ui.button("Choose NeuroPilot as default assistant",()->{
            RoleManager roles=getSystemService(RoleManager.class);
            if(roles==null||!roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT)){warn("Assistant role unavailable on this phone.");return;}
            if(roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)){warn("NeuroPilot already holds the assistant role.");return;}
            try{startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT),814);}
            catch(RuntimeException e){warn("System assistant chooser unavailable.");}
        });
        ui.button("Default app settings",()->settings(new Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)));
        ui.button("System diagnostics",()->startActivity(new Intent(this,DiagnosticsActivity.class)));
        ui.text("Pause blocks newly guarded requests. It cannot undo dispatched actions, cancel every in-flight network request, or revoke Google OAuth grants. Camera and microphone labs retain their independent stop controls.",14);
    }
    private void cancelBiometric(){var previous=biometric;biometric=null;if(previous!=null)previous.cancel();}
    @android.annotation.TargetApi(30)
    private void biometricResume(){
        if(biometric!=null||awaitingCredential||!LocalSettings.paused(this))return;
        int methods=android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG |
                android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL;
        long ticket=LocalSettings.epoch();
        var pending=new android.os.CancellationSignal();
        biometric=pending;
        try{
            var prompt=new android.hardware.biometrics.BiometricPrompt.Builder(this)
                    .setTitle("Resume guarded actions").setAllowedAuthenticators(methods).build();
            prompt.authenticate(pending,getMainExecutor(),new android.hardware.biometrics.BiometricPrompt.AuthenticationCallback(){
                @Override public void onAuthenticationSucceeded(android.hardware.biometrics.BiometricPrompt.AuthenticationResult result){
                    if(biometric!=pending)return;
                    biometric=null;
                    if(ticket!=LocalSettings.epoch()||!LocalSettings.unlocked(SecurityActivity.this)||!LocalSettings.paused(SecurityActivity.this))return;
                    boolean ok=LocalSettings.resume(SecurityActivity.this);
                    AuditStore.record(SecurityActivity.this,ok?AuditPolicy.Event.RESUME_SAVED:AuditPolicy.Event.RESUME_UNCONFIRMED);
                    refresh();
                }
                @Override public void onAuthenticationError(int code,CharSequence message){
                    if(biometric==pending){biometric=null;refresh();}
                }
            });
        }catch(RuntimeException e){cancelBiometric();warn("Use the device credential option.");}
    }
    @Override protected void onStop(){cancelBiometric();super.onStop();}
    private void warn(String message){new AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK",null).show();}
    @SuppressWarnings("deprecation") private void confirmResume(){
        if(awaitingCredential||!LocalSettings.paused(this))return;
        KeyguardManager k=getSystemService(KeyguardManager.class);
        if(k==null||!k.isDeviceSecure()){warn("Set a secure Android screen lock before resuming.");return;}
        try{Intent i=k.createConfirmDeviceCredentialIntent("Resume NeuroPilot","Confirm your device credential. Call and message policies remain OFF.");
            if(i==null){warn("Credential confirmation unavailable. Guard stays paused.");return;}
            awaitingCredential=true;startActivityForResult(i,CONFIRM_RESUME);
        }catch(RuntimeException e){awaitingCredential=false;warn("Credential confirmation unavailable. Guard stays paused.");}
    }
    @Override protected void onActivityResult(int r,int code,Intent data){super.onActivityResult(r,code,data);if(r!=CONFIRM_RESUME)return;boolean expected=awaitingCredential;awaitingCredential=false;
        if(expected&&code==RESULT_OK&&LocalSettings.unlocked(this)&&LocalSettings.paused(this)){boolean ok=LocalSettings.resume(this);AuditStore.record(this,ok?AuditPolicy.Event.RESUME_SAVED:AuditPolicy.Event.RESUME_UNCONFIRMED);if(!ok)warn("Could not confirm resume. Check guard status.");}else if(expected)AuditStore.record(this,AuditPolicy.Event.CREDENTIAL_NOT_CONFIRMED);refresh();}
    private void showHistory(){
        try{var events=AuditStore.read(this);StringBuilder b=new StringBuilder();DateFormat f=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM);
            for(int i=events.size()-1;i>=0;i--){var e=events.get(i);b.append(f.format(new Date(e.time()))).append(" · ").append(e.event().name().replace('_',' ')).append('\n');}
            new AlertDialog.Builder(this).setTitle("Local action history").setMessage(b.length()==0?"No recorded events.":b.toString()).setPositiveButton("Close",null).show();
        }catch(RuntimeException ex){warn("History unavailable or invalid. You can clear it manually.");}
    }
    private void settings(Intent i){try{startActivity(i);}catch(RuntimeException e){warn("Settings unavailable.");}}
    private String permission(String p){return checkSelfPermission(p)==PackageManager.PERMISSION_GRANTED?"granted":"not granted";}
    private void refresh(){RoleManager r=getSystemService(RoleManager.class);boolean call=r!=null&&r.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)&&r.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);status.setText("Action guard: "+(LocalSettings.paused(this)?"PAUSED":"not paused")+"\nAssistant role: "+(r!=null&&r.isRoleAvailable(RoleManager.ROLE_ASSISTANT)&&r.isRoleHeld(RoleManager.ROLE_ASSISTANT)?"held":"not held")+"\nCall screening role: "+(call?"held":"not held")+"\nNotification listener: "+(MessageListener.current()!=null?"connected":"not connected")+"\nCamera: "+permission(Manifest.permission.CAMERA)+"\nMicrophone: "+permission(Manifest.permission.RECORD_AUDIO)+"\nContacts: "+permission(Manifest.permission.READ_CONTACTS));}
    @Override protected void onResume(){super.onResume();if(status!=null)refresh();}
}
