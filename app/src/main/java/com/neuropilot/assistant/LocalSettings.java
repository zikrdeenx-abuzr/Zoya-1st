package com.neuropilot.assistant;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import com.neuropilot.core.IntegrationPolicy;
/** Non-sensitive explicit settings only; no transcripts, contact data, or credentials. */
final class LocalSettings {
 private static final java.util.concurrent.atomic.AtomicLong EPOCH=new java.util.concurrent.atomic.AtomicLong();
 static long epoch(){return EPOCH.get();}
 static boolean authorized(Context c,long ticket){return ticket==epoch() && actionAllowed(c);}
 private LocalSettings(){}
 private static SharedPreferences prefs(Context c){return c.getSharedPreferences("local_preferences_v1",Context.MODE_PRIVATE);}
 static String language(Context c){try{return IntegrationPolicy.language(prefs(c).getString("language","en-IN"));}catch(RuntimeException e){return "en-IN";}}
 static int style(Context c){try{return IntegrationPolicy.style(prefs(c).getInt("style",0));}catch(RuntimeException e){return 0;}}
 static boolean wake(Context c){try{return prefs(c).getBoolean("wake",false);}catch(RuntimeException e){return false;}}
 static boolean save(Context c,String lang,int style,boolean wake,com.neuropilot.core.PersonalizationPolicy.Style replyStyle){return prefs(c).edit().putString("language",IntegrationPolicy.language(lang)).putInt("style",IntegrationPolicy.style(style)).putBoolean("wake",wake).putString("reply_style",replyStyle.id).commit();}
 static com.neuropilot.core.PersonalizationPolicy.Style replyStyle(Context c){try{return com.neuropilot.core.PersonalizationPolicy.parse(prefs(c).getString("reply_style","balanced"));}catch(RuntimeException e){return com.neuropilot.core.PersonalizationPolicy.Style.BALANCED;}}
 static boolean clear(Context c){return prefs(c).edit().clear().commit();}
 static boolean unlocked(Context c){KeyguardManager k=c.getSystemService(KeyguardManager.class);return k!=null&&!k.isDeviceLocked()&&!k.isKeyguardLocked();}
 static boolean actionAllowed(Context c){return com.neuropilot.core.HealthPolicy.actionAllowed(paused(c),unlocked(c));}
 private static SharedPreferences security(Context c){return c.getSharedPreferences("communication_guard_v1",Context.MODE_PRIVATE);}
 static boolean paused(Context c){try{return security(c).getBoolean("paused",false);}catch(RuntimeException e){return true;}}
 static boolean pause(Context c){EPOCH.incrementAndGet();boolean guard=security(c).edit().putBoolean("paused",true).commit();boolean call=FocusSettings.clear(c.getSharedPreferences("call_policy_v2",0).edit()).putString("mode","OFF").putBoolean("reject",false).commit();boolean msg=c.getSharedPreferences(MessageListener.PREF,0).edit().putString("mode","OFF").commit();return guard&&call&&msg;}
 // Clear both policies before lifting the guard. Resuming never restores active rules.
 static boolean resume(Context c){if(!pause(c))return false;return security(c).edit().putBoolean("paused",false).commit();}
}
