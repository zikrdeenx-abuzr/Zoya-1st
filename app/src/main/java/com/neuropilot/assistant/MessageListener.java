package com.neuropilot.assistant;

import android.app.KeyguardManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Person;
import android.app.RemoteInput;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import com.neuropilot.core.MessagePolicy;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reads only active, supported messaging notifications on explicit UI refresh.
 * No message database, network calls, background reply or raw notification logs. */
public final class MessageListener extends NotificationListenerService {
    static final String PREF="message_policy_v3";
    private static volatile MessageListener connected;
    private final Set<Attempt> attempted=new HashSet<>();
    private long lastAttempt=-10000;
    private volatile AbuzarVault cachedVault;
    record Item(String key,String pkg,String sender,String text,long time,long posted) {}
    private record Candidate(Item item, Notification.Action action) {}
    private record Attempt(String key,long time) {}
    private static Attempt attempt(Item i){return new Attempt(i.key(),i.time());}
    static MessageListener current(){return connected;}
    private String lastAlertSig = "";
    private long lastAlertMs = 0L;
    private static volatile String lastCallNotifName = "";
    private static volatile long lastCallNotifMs = 0L;

    private static String appLabelForPkg(String pkg) {
        if (pkg == null) return "";
        if ("com.whatsapp".equals(pkg) || "com.whatsapp.w4b".equals(pkg)) return "WhatsApp";
        if ("org.telegram.messenger".equals(pkg)) return "Telegram";
        if ("com.instagram.android".equals(pkg)) return "Instagram";
        if (pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms")) return "Message";
        return "";
    }

    static String readActiveIncomingCallerName() {
        long now = SystemClock.elapsedRealtime();
        MessageListener cur = connected;
        if (cur != null) {
            try {
                StatusBarNotification[] active = cur.getActiveNotifications();
                if (active != null) {
                    String fallback = "";
                    for (StatusBarNotification sbn : active) {
                        String name = extractCallerNameFromSbn(sbn);
                        if (!name.isEmpty()) {
                            String pkg = sbn.getPackageName() == null ? "" : sbn.getPackageName().toLowerCase(java.util.Locale.ROOT);
                            if (pkg.contains("truecaller")) return name;
                            if (fallback.isEmpty()) fallback = name;
                        }
                    }
                    if (!fallback.isEmpty()) return fallback;
                }
            } catch (Throwable ignored) {}
        }
        if ((now - lastCallNotifMs) < 14_000L && lastCallNotifName != null && !lastCallNotifName.isEmpty()) {
            return lastCallNotifName;
        }
        return "";
    }

    private static String extractCallerNameFromSbn(StatusBarNotification sbn) {
        if (sbn == null) return "";
        Notification n = sbn.getNotification();
        if (n == null) return "";
        String pkg = sbn.getPackageName() == null ? "" : sbn.getPackageName().toLowerCase(java.util.Locale.ROOT);
        boolean isCallPkg = pkg.contains("dialer") || pkg.contains("incallui") || pkg.contains("telecom")
            || pkg.contains("truecaller") || pkg.contains("android.phone") || pkg.contains("oplus.phone") || pkg.contains("oneplus.phone");
        boolean isCallCat = Notification.CATEGORY_CALL.equals(n.category);
        if (!isCallPkg && !isCallCat) return "";
        Bundle ex = n.extras;
        if (ex == null) return "";
        String title = text(ex.getCharSequence(Notification.EXTRA_TITLE)).trim();
        String body = text(ex.getCharSequence(Notification.EXTRA_TEXT)).trim();
        String sub = text(ex.getCharSequence(Notification.EXTRA_SUB_TEXT)).trim();
        String lowB = (body + " " + sub).toLowerCase(java.util.Locale.ROOT);
        if (!isCallCat && !pkg.contains("truecaller") && !lowB.contains("incoming") && !lowB.contains("ringing") && !lowB.contains("calling")) {
            return "";
        }
        if (!isJunkCallLabel(title)) return title;
        if (!isJunkCallLabel(body)) return body;
        return "";
    }

    private static boolean isJunkCallLabel(String s) {
        if (s == null || s.isBlank()) return true;
        String low = s.trim().toLowerCase(java.util.Locale.ROOT);
        return low.length() < 2 || low.equals("phone") || low.equals("incoming call") || low.equals("incoming voice call")
            || low.equals("truecaller") || low.equals("missed call") || low.equals("ongoing call")
            || low.contains("missed call") || low.contains("voicemail") || low.startsWith("sim ");
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        super.onNotificationPosted(sbn);
        if (sbn == null || LocalSettings.paused(this)) return;
        String detectedCaller = extractCallerNameFromSbn(sbn);
        if (!detectedCaller.isEmpty()) {
            lastCallNotifName = detectedCaller;
            lastCallNotifMs = SystemClock.elapsedRealtime();
        }
        String pkg = sbn.getPackageName();
        String appName = appLabelForPkg(pkg);
        if (appName.isEmpty()) return;
        Notification n = sbn.getNotification();
        if (n == null || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        Bundle ex = n.extras;
        if (ex == null) return;
        String title = text(ex.getCharSequence(Notification.EXTRA_TITLE)).trim();
        String body = text(ex.getCharSequence(Notification.EXTRA_TEXT)).trim();
        if (title.isEmpty() || body.isEmpty()) return;
        String lowBody = body.toLowerCase(java.util.Locale.ROOT);
        if (lowBody.contains("checking for new messages") || lowBody.contains("new messages") || lowBody.contains("calling")) return;
        long now = SystemClock.elapsedRealtime();
        String sig = pkg + "|" + title + "|" + body;
        if (sig.equals(lastAlertSig) && (now - lastAlertMs) < 15000L) return;
        lastAlertSig = sig;
        lastAlertMs = now;
        ZoyaSocialAutoPilot.recordIncomingNotification(appName, title, body);
        try {
            AbuzarVault v = cachedVault;
            if (v == null) { v = new AbuzarVault(getApplicationContext()); cachedVault = v; }
            boolean earbudsOk = v.earbudsMessageReaderEnabled() && ZoyaAudioRouter.isHeadsetConnected(this);
            if (!AbuzarBus.serviceRunning || !v.autoStart() || (!v.proactiveAlerts() && !earbudsOk)) return;
            Intent i = new Intent(this, AbuzarBackgroundService.class);
            i.setAction(AbuzarBackgroundService.ACTION_INCOMING_MESSAGE);
            i.putExtra(AbuzarBackgroundService.EXTRA_TEXT, appName + "||" + title + "||" + body);
            ZoyaSafeUtil.startForegroundServiceSafe(this, i);
        } catch (RuntimeException ignored) {}
    }

    @Override public void onListenerConnected(){super.onListenerConnected();connected=this;}
    @Override public void onListenerDisconnected(){if(connected==this)connected=null;super.onListenerDisconnected();}
    @Override public void onDestroy(){if(connected==this)connected=null;super.onDestroy();}
    private SharedPreferences prefs(){return getSharedPreferences(PREF,MODE_PRIVATE);}
    static MessagePolicy.Mode mode(SharedPreferences p){try{return MessagePolicy.Mode.valueOf(p.getString("mode","OFF"));}catch(RuntimeException e){return MessagePolicy.Mode.OFF;}}
    private boolean unlocked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k!=null&&!k.isDeviceLocked()&&!k.isKeyguardLocked();}
    private boolean available(){return Build.VERSION.SDK_INT>=30&&connected==this&&com.neuropilot.core.IntegrationPolicy.communicationsAllowed(LocalSettings.paused(this),mode(prefs()).name())&&unlocked();}
    private static String text(CharSequence c){return c==null?"":c.toString();}
    private static boolean samePerson(Person a,Person b){
        if(a==null||b==null)return false;
        if(a.getKey()!=null&&b.getKey()!=null&&a.getKey().equals(b.getKey()))return true;
        if(a.getUri()!=null&&b.getUri()!=null&&a.getUri().equals(b.getUri()))return true;
        return text(a.getName()).equals(text(b.getName()));
    }
    private Candidate extract(StatusBarNotification s){
        if(s==null||!MessagePolicy.supported(s.getPackageName()))return null;
        Notification n=s.getNotification();
        if(n==null||(n.flags&Notification.FLAG_GROUP_SUMMARY)!=0||!Notification.CATEGORY_MESSAGE.equals(n.category))return null;
        if(Build.VERSION.SDK_INT<30||n.extras==null||!n.extras.containsKey(Notification.EXTRA_IS_GROUP_CONVERSATION)||n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION,true))return null;
        Person self=n.extras.getParcelable(Notification.EXTRA_MESSAGING_PERSON);
        if(self==null)return null;
        List<Notification.MessagingStyle.Message> messages=Notification.MessagingStyle.Message.getMessagesFromBundleArray(n.extras.getParcelableArray(Notification.EXTRA_MESSAGES));
        if(messages==null||messages.isEmpty())return null;
        Notification.MessagingStyle.Message m=messages.get(messages.size()-1);
        Person person=m.getSenderPerson();
        if(person==null||samePerson(person,self)||m.getDataUri()!=null)return null;
        String sender=text(person.getName()), body=text(m.getText());
        if(!MessagePolicy.eligible(mode(prefs()),s.getPackageName(),false,sender,body))return null;
        // Require a single free-form semantic reply action, from the posting app itself.
        Notification.Action found=null;
        if(n.actions!=null)for(Notification.Action a:n.actions){
            if(a==null||a.getSemanticAction()!=Notification.Action.SEMANTIC_ACTION_REPLY||a.actionIntent==null)continue;
            if(!s.getPackageName().equals(a.actionIntent.getCreatorPackage()))continue;
            if(Build.VERSION.SDK_INT>=31&&(a.isAuthenticationRequired()||a.actionIntent.isImmutable()))continue;
            RemoteInput[] inputs=a.getRemoteInputs();
            if(inputs==null||inputs.length!=1||!inputs[0].getAllowFreeFormInput())continue;
            if(found!=null)return null;
            found=a;
        }
        return new Candidate(new Item(s.getKey(),s.getPackageName(),sender,body,m.getTimestamp(),s.getPostTime()),found);
    }
    List<Item> items(){
        ArrayList<Item> out=new ArrayList<>();
        if(!available())return out;
        try{
            StatusBarNotification[] active=getActiveNotifications();
            if(active==null)return out;
            for(StatusBarNotification s:active){try{Candidate c=extract(s);if(c!=null&&c.action()!=null&&!attempted.contains(attempt(c.item())))out.add(c.item());}catch(RuntimeException ignored){}}
            out.sort((a,b)->Long.compare(b.posted(),a.posted()));
            if(out.size()>30)return new ArrayList<>(out.subList(0,30));
        }catch(RuntimeException ignored){out.clear();}
        return out;
    }
    // Only called by an explicit confirmed button action in MessageActivity, on UI thread.
    String reply(Item item,String answer){
        if(!available()||!MessagePolicy.validReply(answer))return "Blocked: disabled, locked or unsafe reply.";
        if(attempted.contains(attempt(item))||attempted.size()>=500||SystemClock.elapsedRealtime()-lastAttempt<3000)return "Blocked: repeat/rate limit. Open the original app if needed.";
        try{
            StatusBarNotification[] active=getActiveNotifications(new String[]{item.key()});
            if(active==null||active.length!=1)return "Message no longer available. Refresh.";
            Candidate c=extract(active[0]);
            if(c==null||c.action()==null||!item.equals(c.item()))return "Message changed or reply unavailable. Refresh and review again.";
            if(!available())return "Blocked: permission or mode changed.";
            RemoteInput[] inputs=c.action().getRemoteInputs();
            Intent fill=new Intent(); Bundle results=new Bundle(); results.putCharSequence(inputs[0].getResultKey(),answer);
            RemoteInput.addResultsToIntent(inputs,fill,results);
            RemoteInput.setResultsSource(fill,RemoteInput.SOURCE_FREE_FORM_INPUT);
            // Reserve before sending; failure is not automatically retried.
            attempted.add(attempt(item));lastAttempt=SystemClock.elapsedRealtime();
            c.action().actionIntent.send(this,0,fill);
            prefs().edit().putInt("dispatch_count",Math.min(1000000,prefs().getInt("dispatch_count",0)+1)).apply();
            return "Reply request sent to original app. Delivery is not verified.";
        }catch(PendingIntent.CanceledException|RuntimeException e){return "Reply could not be confirmed. Check original app; no automatic retry.";}
    }
}
