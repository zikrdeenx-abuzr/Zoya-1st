package com.neuropilot.core;
public final class RemotePolicyTest {
    static int count;
    static void check(boolean x){count++;if(!x)throw new AssertionError("remote check "+count);}
    public static void main(String[] args){
        String good="a".repeat(43);
        for(String x:new String[]{null,"","a".repeat(42),"a".repeat(44),"!".repeat(43),good+"\n"})check(!RemotePolicy.token(x));
        check(RemotePolicy.token(good));check(RemotePolicy.token("_-"+"A".repeat(41)));
        String[] actions={"volume up","volume down","settings",null,"camera","dial","send sms","gmail manager","volume up; settings","Volume Up"," settings"};
        for(int a=0;a<actions.length;a++){check(RemotePolicy.allowed(actions[a])==(a<3));for(boolean fg:new boolean[]{false,true})for(boolean unlocked:new boolean[]{false,true})for(long age:new long[]{-1,0,19999,20000,99999})check(RemotePolicy.canApprove(good,actions[a],fg,unlocked,age)==(a<3&&fg&&unlocked&&age>=0&&age<20000));}
        check(!RemotePolicy.canApprove("bad","settings",true,true,0));
        System.out.println(count+" remote policy checks passed");
    }
}
