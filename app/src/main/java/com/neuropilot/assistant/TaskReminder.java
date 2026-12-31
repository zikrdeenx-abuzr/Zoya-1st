package com.neuropilot.assistant;

import android.app.*;
import android.content.*;
import android.os.Build;
import androidx.work.*;
import com.neuropilot.core.SecretaryPolicy;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Work carries only a task ID and deadline. Notifications reveal no task content. */
public final class TaskReminder extends Worker {
    static final String CHANNEL = "task_reminders";
    private static final Object LOCK = new Object();
    public TaskReminder(Context context, WorkerParameters params) { super(context,params); }

    static boolean available(Context c) {
        NotificationManager nm=c.getSystemService(NotificationManager.class);
        if (nm==null) return false;
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"Task reminders",NotificationManager.IMPORTANCE_DEFAULT));
        return nm.areNotificationsEnabled() && nm.getNotificationChannel(CHANNEL).getImportance()!=NotificationManager.IMPORTANCE_NONE;
    }
    private static SharedPreferences grants(Context c) { return c.getSharedPreferences("task_reminder_grants",0); }
    static Operation schedule(Context c,SecretaryPolicy.Task t,boolean charging) {
        synchronized(LOCK) {
            long delay=t.due()-System.currentTimeMillis();
            if (!LocalSettings.actionAllowed(c) || !available(c) || delay<=0 || t.state()!=SecretaryPolicy.State.OPEN)
                throw new IllegalStateException();
            String id=t.id().toString();
            OneTimeWorkRequest request=new OneTimeWorkRequest.Builder(TaskReminder.class)
                    .setConstraints(new Constraints.Builder().setRequiresCharging(charging).build())
                    .setInitialDelay(delay,TimeUnit.MILLISECONDS)
                    .setInputData(new Data.Builder().putString("id",id).putLong("due",t.due()).build()).build();
            if (!grants(c).edit().putString(id,request.getId().toString()).commit()) throw new IllegalStateException();
            return WorkManager.getInstance(c).enqueueUniqueWork("task:"+id,ExistingWorkPolicy.REPLACE,request);
        }
    }
    static void cancel(Context c,UUID task) {
        synchronized(LOCK) {
            String id=task.toString();
            if (!grants(c).edit().remove(id).commit()) throw new IllegalStateException();
            WorkManager.getInstance(c).cancelUniqueWork("task:"+id);
            c.getSystemService(NotificationManager.class).cancel(id,1);
        }
    }
    @Override public Result doWork() {
        Context c=getApplicationContext();
        String id=getInputData().getString("id");
        long due=getInputData().getLong("due",0);
        synchronized(LOCK) {
            try {
                if (id==null || isStopped() || !getId().toString().equals(grants(c).getString(id,""))) return Result.success();
                long now=System.currentTimeMillis();
                if(now<due) return Result.retry();
                boolean valid=new SecretaryStore(c).read().stream().anyMatch(t->t.id().toString().equals(id)
                        && t.due()==due && SecretaryPolicy.reminderDue(t,now));
                if(!grants(c).edit().remove(id).commit()) return Result.failure();
                if(!valid || isStopped() || LocalSettings.paused(c) || !available(c)) return Result.success();
                PendingIntent review=PendingIntent.getActivity(c,0,new Intent(c,SecretaryActivity.class),
                        PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
                Notification n=new Notification.Builder(c,CHANNEL).setSmallIcon(R.drawable.pilot_icon)
                        .setContentTitle("NeuroPilot reminder").setContentText("Open your private task desk to review.")
                        .setContentIntent(review).setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).build();
                c.getSystemService(NotificationManager.class).notify(id,1,n);
                return Result.success();
            } catch(Exception e) { return getRunAttemptCount()<3 ? Result.retry() : Result.failure(); }
        }
    }
}
