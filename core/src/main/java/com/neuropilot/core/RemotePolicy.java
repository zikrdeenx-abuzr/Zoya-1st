package com.neuropilot.core;
public final class RemotePolicy {
    private RemotePolicy(){}
    public static boolean token(String s){return s!=null&&s.matches("[A-Za-z0-9_-]{43}");}
    public static boolean allowed(String s){return "volume up".equals(s)||"volume down".equals(s)||"settings".equals(s);}
    public static boolean canApprove(String id,String action,boolean foreground,boolean unlocked,long ageMs){return token(id)&&allowed(action)&&foreground&&unlocked&&ageMs>=0&&ageMs<20_000;}
}
