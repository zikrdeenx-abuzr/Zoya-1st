package com.neuropilot.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import com.neuropilot.core.CallFocus;
import com.neuropilot.core.CallPolicy;

final class FocusSettings {
    private FocusSettings(){}
    private static int boot(Context c){return Settings.Global.getInt(c.getContentResolver(),Settings.Global.BOOT_COUNT,-1);}
    static long remaining(Context c,SharedPreferences p){
        if(!p.contains("focusStart"))return 0;
        return CallFocus.remaining(p.getLong("focusStart",-1),p.getInt("focusMinutes",0),
                p.getInt("focusBoot",-1),boot(c),SystemClock.elapsedRealtime());
    }
    static boolean start(Context c,SharedPreferences p,CallFocus.Request r,String exception){
        int count=boot(c);
        if(count<0||!LocalSettings.actionAllowed(c))return false;
        return p.edit().putString("focusMode",r.mode().name()).putInt("focusMinutes",r.minutes())
                .putString("focusPriority",exception).putInt("focusBoot",count)
                .putLong("focusStart",SystemClock.elapsedRealtime()).commit();
    }
    static SharedPreferences.Editor clear(SharedPreferences.Editor e){
        return e.remove("focusStart").remove("focusMinutes").remove("focusMode").remove("focusBoot").remove("focusPriority");
    }
    static CallPolicy.Action decision(Context c,SharedPreferences p,String caller){
        boolean timed=remaining(c,p)>0;
        CallPolicy.Mode base=CallPolicy.Mode.valueOf(p.getString("mode","OFF"));
        CallPolicy.Mode effective=timed?CallPolicy.Mode.valueOf(p.getString("focusMode","OFF")):base;
        var priority=CallPolicy.numbers(p.getString("priority",""));
        if(timed)priority.addAll(CallPolicy.numbers(p.getString("focusPriority","")));
        return CallPolicy.decide(effective,caller,priority,CallPolicy.numbers(p.getString("blocked","")),
                base!=CallPolicy.Mode.OFF && p.getBoolean("reject",false));
    }
}
