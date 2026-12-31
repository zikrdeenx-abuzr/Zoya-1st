package com.neuropilot.assistant;
import android.app.Activity;
import android.content.Intent;
import android.media.AudioManager;
import android.net.Uri;
import android.provider.AlarmClock;
import android.provider.MediaStore;
import android.provider.Settings;
import com.neuropilot.core.BrainPolicy;
import com.neuropilot.core.Commands;

/** Only called from a user-confirmed foreground UI action. */
final class BrainActions {
    private BrainActions(){}
    static boolean dispatch(Activity a,String step){
        boolean dispatched=dispatchReviewed(a,step);
        AuditStore.record(a,dispatched?com.neuropilot.core.AuditPolicy.Event.BRAIN_DISPATCHED:com.neuropilot.core.AuditPolicy.Event.BRAIN_NOT_DISPATCHED);
        return dispatched;
    }
    private static boolean dispatchReviewed(Activity a,String step){
        if(!BrainPolicy.validStep(step)||!LocalSettings.actionAllowed(a))return false;
        try{
            switch(step){
                case "call manager": a.startActivity(new Intent(a,CallSettingsActivity.class));return true;
                case "message manager": a.startActivity(new Intent(a,MessageActivity.class));return true;
                case "gmail manager": a.startActivity(new Intent(a,GmailActivity.class));return true;
                case "voice assistant": a.startActivity(new Intent(a,VoiceActivity.class));return true;
                case "gesture lab": a.startActivity(new Intent(a,GestureActivity.class));return true;
                case "eye lab": a.startActivity(new Intent(a,EyeActivity.class));return true;
                case "remote control": a.startActivity(new Intent(a,RemoteActivity.class));return true;
                case "security center": a.startActivity(new Intent(a,SecurityActivity.class));return true;
                case "screen vision": a.startActivity(new Intent(a,VisionActivity.class));return true;
                case "personal memory": a.startActivity(new Intent(a,MemoryActivity.class));return true;
                case "context intelligence": a.startActivity(new Intent(a,ContextActivity.class));return true;
                case "digital secretary": a.startActivity(new Intent(a,SecretaryActivity.class));return true;
                case "preferences": a.startActivity(new Intent(a,PreferencesActivity.class));return true;
            }
            Commands.Command c=Commands.parse(step);
            switch(c.kind()){
                case CAMERA -> a.startActivity(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA));
                case SETTINGS -> a.startActivity(new Intent(Settings.ACTION_SETTINGS));
                case VOLUME_UP,VOLUME_DOWN -> {AudioManager m=a.getSystemService(AudioManager.class);if(m==null)return false;m.adjustStreamVolume(AudioManager.STREAM_MUSIC,c.kind()==Commands.Kind.VOLUME_UP?AudioManager.ADJUST_RAISE:AudioManager.ADJUST_LOWER,AudioManager.FLAG_SHOW_UI);}
                case DIAL -> a.startActivity(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",c.argument(),null)));
                case SMS_DRAFT -> a.startActivity(new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:")));
                case EMAIL_DRAFT -> a.startActivity(new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:")));
                case ALARM -> a.startActivity(new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR,c.hour()).putExtra(AlarmClock.EXTRA_MINUTES,c.minute()).putExtra(AlarmClock.EXTRA_SKIP_UI,false));
                default -> {return false;}
            }
            return true;
        }catch(RuntimeException e){return false;}
    }
}
