package com.neuropilot.core;
import com.neuropilot.core.AutomationPolicy.*;
import java.time.*;
import java.util.*;
import java.io.*;
import javax.crypto.KeyGenerator;

public final class AutomationPolicyTest {
    private static int checks;
    private static void check(boolean ok){checks++;if(!ok)throw new AssertionError("Check "+checks);}
    interface Attempt{void run()throws Exception;}
    private static void reject(Attempt a){try{a.run();throw new AssertionError("Expected rejection: "+(checks+1));}catch(Exception e){checks++;}}
    private static final ZonedDateTime MON=ZonedDateTime.of(2026,11,23,9,0,0,0,ZoneId.of("Asia/Kolkata"));
    private static Routine make(Trigger t,Condition c,boolean enabled,int minute,long day,List<Action> actions){return new Routine(UUID.randomUUID(),"Study",t,minute,c,enabled,actions,day);}
    private static Routine normal(Trigger t){return make(t,Condition.ANY,true,540,-1,List.of(Action.VOLUME_DOWN,Action.CALL_REVIEW));}
    private static State state(Routine r,ZonedDateTime time){return AutomationPolicy.evaluate(r,time,Power.UNKNOWN,true,false);}
    public static void main(String[] args)throws Exception{
        for(Action a:Action.values()){Routine r=make(Trigger.MANUAL,Condition.ANY,true,0,-1,List.of(a));check(AutomationPolicy.command(r).equals(a.command));check(AgentPolicy.local(a.command).size()==1);}
        for(Trigger t:Trigger.values())for(int i=0;i<7;i++)for(int offset:new int[]{-1,0,15,29,30}){
            Routine r=normal(t);ZonedDateTime day=MON.plusDays(i).plusMinutes(offset);State expected=t==Trigger.MANUAL?State.READY:((t==Trigger.WEEKDAYS&&i>=5)||(t==Trigger.WEEKENDS&&i<5))?State.WRONG_DAY:offset>=0&&offset<30?State.READY:State.OUTSIDE_WINDOW;check(state(r,day)==expected);
        }
        for(Condition c:Condition.values())for(Power p:Power.values())for(boolean locked:new boolean[]{false,true})for(boolean paused:new boolean[]{false,true})for(boolean enabled:new boolean[]{false,true}){
            Routine r=make(Trigger.MANUAL,c,enabled,0,-1,List.of(Action.SETTINGS));State expected=locked?State.LOCKED:paused?State.PAUSED:!enabled?State.DISABLED:c==Condition.CHARGING&&p!=Power.CHARGING?State.POWER_REQUIRED:State.READY;check(AutomationPolicy.evaluate(r,MON,p,!locked,paused)==expected);
        }
        Routine daily=normal(Trigger.DAILY);Vault v=AutomationPolicy.save(Vault.empty(),daily);check(v.routines().size()==1);check(v.history().isEmpty());
        Review review=AutomationPolicy.request(v,daily,MON,Power.UNKNOWN,true,false);Vault reviewed=review.vault();Routine marked=reviewed.routines().get(0);check(review.command().equals("volume down; call manager"));check(marked.lastDay()==MON.toLocalDate().toEpochDay());check(reviewed.history().size()==1);check(reviewed.history().get(0).scheduled());check(state(marked,MON.plusMinutes(5))==State.ALREADY_REVIEWED);check(state(marked,MON.minusDays(1))==State.ALREADY_REVIEWED);check(state(marked,MON.plusDays(1))==State.READY);
        reject(()->AutomationPolicy.request(reviewed,daily,MON,Power.UNKNOWN,true,false));reject(()->AutomationPolicy.request(reviewed,marked,MON,Power.UNKNOWN,true,false));reject(()->AutomationPolicy.save(reviewed,daily));reject(()->AutomationPolicy.request(v,daily,MON,Power.UNKNOWN,false,false));reject(()->AutomationPolicy.request(v,daily,MON,Power.UNKNOWN,true,true));reject(()->AutomationPolicy.request(v,daily,MON.plusHours(1),Power.UNKNOWN,true,false));
        Routine changed=new Routine(marked.id(),"Changed",Trigger.DAILY,550,Condition.ANY,true,List.of(Action.SETTINGS),marked.lastDay());Vault edited=AutomationPolicy.save(reviewed,changed);check(edited.routines().get(0).equals(changed));check(state(changed,MON.plusMinutes(10))==State.ALREADY_REVIEWED);reject(()->AutomationPolicy.current(edited,marked));
        Vault deleted=AutomationPolicy.delete(edited,changed.id());check(deleted.equals(Vault.empty()));
        Routine manual=normal(Trigger.MANUAL);Vault mv=AutomationPolicy.save(Vault.empty(),manual);for(int i=0;i<105;i++)mv=AutomationPolicy.request(mv,manual,MON.plusSeconds(i),Power.UNKNOWN,true,false).vault();check(mv.history().size()==100);check(mv.history().get(0).time()==MON.plusSeconds(5).toInstant().toEpochMilli());check(!mv.history().get(99).scheduled());check(mv.routines().get(0).lastDay()==-1);
        Routine late=make(Trigger.DAILY,Condition.ANY,true,1435,-1,List.of(Action.SETTINGS));check(state(late,MON.withHour(23).withMinute(59))==State.READY);check(state(late,MON.plusDays(1).withHour(0).withMinute(0))==State.OUTSIDE_WINDOW);
        for(String title:new String[]{"", "  ","a\nb","a\u202eb","x".repeat(65)})reject(()->new Routine(UUID.randomUUID(),title,Trigger.MANUAL,0,Condition.ANY,true,List.of(Action.SETTINGS),-1));
        for(int m:new int[]{-1,1440,Integer.MAX_VALUE})reject(()->make(Trigger.DAILY,Condition.ANY,true,m,-1,List.of(Action.SETTINGS)));
        for(List<Action> actions:List.of(List.<Action>of(),List.of(Action.SETTINGS,Action.SETTINGS),List.of(Action.VOLUME_UP,Action.VOLUME_DOWN),List.of(Action.SETTINGS,Action.VOLUME_UP,Action.CALL_REVIEW,Action.MESSAGE_REVIEW,Action.EMAIL_REVIEW)))reject(()->make(Trigger.MANUAL,Condition.ANY,true,0,-1,actions));
        List<Action> mutable=new ArrayList<>(List.of(Action.SETTINGS));Routine frozen=make(Trigger.MANUAL,Condition.ANY,true,0,-1,mutable);mutable.clear();check(frozen.actions().size()==1);reject(()->frozen.actions().clear());
        Vault full=Vault.empty();for(int i=0;i<AutomationPolicy.MAX_ROUTINES;i++)full=AutomationPolicy.save(full,normal(Trigger.MANUAL));Vault limit=full;reject(()->AutomationPolicy.save(limit,normal(Trigger.MANUAL)));reject(()->new Vault(List.of(daily,daily),List.of()));reject(()->new Vault(List.of(),reviewed.history()));
        for(Vault sample:List.of(Vault.empty(),v,reviewed,edited,mv,full))check(AutomationPolicy.decode(AutomationPolicy.encode(sample)).equals(sample));
        byte[] valid=AutomationPolicy.encode(reviewed);for(int n=0;n<valid.length;n++){byte[] trunc=Arrays.copyOf(valid,n);reject(()->AutomationPolicy.decode(trunc));}byte[] bad=valid.clone();bad[0]^=1;reject(()->AutomationPolicy.decode(bad));reject(()->AutomationPolicy.decode(Arrays.copyOf(valid,valid.length+1)));reject(()->AutomationPolicy.decode(null));
        var gen=KeyGenerator.getInstance("AES");gen.init(256);var key=gen.generateKey();byte[] enc=MemoryCrypto.encrypt(key,valid);check(AutomationPolicy.decode(MemoryCrypto.decrypt(key,enc)).equals(reviewed));check(!Arrays.equals(enc,MemoryCrypto.encrypt(key,valid)));enc[enc.length-1]^=1;reject(()->MemoryCrypto.decrypt(key,enc));
        System.out.println("AutomationPolicy: "+checks+" checks passed");
    }
}
