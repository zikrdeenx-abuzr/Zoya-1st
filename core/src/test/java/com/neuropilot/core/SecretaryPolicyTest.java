package com.neuropilot.core;
import java.util.*;
import java.time.*;
import javax.crypto.KeyGenerator;
import static com.neuropilot.core.SecretaryPolicy.*;
public final class SecretaryPolicyTest {
    private static int n;
    private interface Checked{void run()throws Exception;}
    private static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError("Expected "+b+" got "+a);}
    private static void rejects(Checked r){n++;try{r.run();}catch(Exception e){return;}throw new AssertionError("Expected rejection");}
    private static Task task(String title,Priority p,State s,long due){return new Task(UUID.randomUUID(),title,"note",p,s,due,10);}
    public static void main(String[] args)throws Exception{
        long now=1000000;Task late=task("Late",Priority.LOW,State.OPEN,now-1), urgent=task("Urgent",Priority.HIGH,State.OPEN,now+100),normal=task("Normal",Priority.NORMAL,State.OPEN,now+1),free=task("No date",Priority.HIGH,State.OPEN,0),done=task("Done",Priority.HIGH,State.DONE,now-1);
        List<Task> list=List.of(done,free,normal,urgent,late);
        eq(sorted(list,now),List.of(late,urgent,normal,free,done));
        eq(overdue(late,now),true);eq(overdue(done,now),false);eq(overdue(free,now),false);eq(overdue(urgent,now),false);
        eq(overdue(normal,now+1),true);eq(calendarAllowed(normal,now),true);eq(calendarAllowed(normal,now+1),false);eq(calendarAllowed(done,now),false);eq(calendarAllowed(free,now),false);eq(calendarAllowed(null,now),false);
        eq(calendarAllowed(task("OTP",Priority.HIGH,State.OPEN,now+1),now),false);
        eq(calendarAllowed(task("Test",Priority.HIGH,State.OPEN,MAX_DATE),now),false);
        Task changed=state(late,State.DONE,now);eq(changed.id(),late.id());eq(changed.state(),State.DONE);eq(changed.updated(),now);eq(save(list,changed).size(),5);eq(delete(list,late.id()).size(),4);eq(delete(list,UUID.randomUUID()).size(),5);
        eq(decode(encode(list)),list);eq(decode(encode(List.of())),List.of());
        for(String title:Arrays.asList(null,""," ","x".repeat(101),"a\n","a\u202e","a\u0000"))rejects(()->task(title,Priority.NORMAL,State.OPEN,0));
        rejects(()->task("x",Priority.NORMAL,State.OPEN,-1));rejects(()->task("x",Priority.NORMAL,State.OPEN,MAX_DATE+1));rejects(()->task("x",null,State.OPEN,0));rejects(()->task("x",Priority.NORMAL,null,0));
        eq(new Task(UUID.randomUUID(),"  study  ","",Priority.NORMAL,State.OPEN,0,0).title(),"study");
        rejects(()->new Task(UUID.randomUUID(),"x","a".repeat(401),Priority.NORMAL,State.OPEN,0,0));
        rejects(()->encode(List.of(late,late)));rejects(()->sorted(null,now));rejects(()->delete(list,null));
        List<Task> full=new ArrayList<>();for(int i=0;i<MAX_TASKS;i++)full.add(task("Task "+i,Priority.NORMAL,State.OPEN,0));eq(decode(encode(full)),full);rejects(()->save(full,late));eq(save(full,state(full.get(0),State.DONE,now)).size(),MAX_TASKS);
        byte[] valid=encode(list);for(int i=0;i<valid.length;i+=7){byte[] truncated=Arrays.copyOf(valid,i);rejects(()->decode(truncated));}
        byte[] trailing=Arrays.copyOf(valid,valid.length+1);rejects(()->decode(trailing));byte[] corrupt=valid.clone();corrupt[0]=0;rejects(()->decode(corrupt));rejects(()->decode(null));
        var generator=KeyGenerator.getInstance("AES");generator.init(256);var key=generator.generateKey();byte[] encrypted=MemoryCrypto.encrypt(key,valid);eq(decode(MemoryCrypto.decrypt(key,encrypted)),list);byte[] altered=encrypted.clone();altered[altered.length-1]^=1;rejects(()->MemoryCrypto.decrypt(key,altered));rejects(()->MemoryCrypto.decrypt(generator.generateKey(),encrypted));eq(Arrays.equals(encrypted,MemoryCrypto.encrypt(key,valid)),false);
        ZoneId india=ZoneId.of("Asia/Kolkata"),ny=ZoneId.of("America/New_York");long due=parseDue("2028-02-29 10:30",india);eq(formatDue(due,india),"2028-02-29 10:30");eq(parseDue("",india),0L);eq(formatDue(0,india),"");
        for(String s:Arrays.asList(null,"2027-02-29 10:30","2028-13-01 10:30","2028-01-01 24:00","2028-01-01 1:30","1970-01-01 00:00","2028-01-01 10:30 extra"))rejects(()->parseDue(s,india));
        rejects(()->parseDue("2027-03-14 02:30",ny));rejects(()->parseDue("2027-11-07 01:30",ny));
        eq(risk("Can we meet tomorrow?"),Risk.NORMAL);eq(risk("API key"),Risk.SENSITIVE);eq(risk("OTP 1234"),Risk.SENSITIVE);eq(risk("https://example.org"),Risk.SUSPICIOUS);eq(risk(""),Risk.UNSUPPORTED);
        for(Channel c:Channel.values())for(Reply r:Reply.values())for(String lang:List.of("en","hi","ur")){
            String reply=draft(c,r,lang,"Can we meet tomorrow?");eq(reply.isEmpty(),false);eq(reply.contains("Can we meet"),false);
            for(String bad:Arrays.asList(null,"","OTP 1234","urgent payment","API key","a".repeat(1501)))eq(draft(c,r,lang,bad),"");
        }
        eq(draft(null,Reply.CLARIFY,"en","hello"),"");eq(draft(Channel.SMS,null,"en","hello"),"");eq(draft(Channel.SMS,Reply.CLARIFY,"xx","hello"),"");eq(draft(Channel.SMS,Reply.CLARIFY,null,"hello"),"");
        for(String alias:List.of("digital secretary","open digital secretary","secretary kholo"))eq(AgentPolicy.local(alias),List.of(new AgentPolicy.Task(AgentPolicy.Agent.PLANNING,"digital secretary")));
        eq(AgentPolicy.cloud(List.of("digital secretary")),List.of());eq(AgentPolicy.local("digital secretary and send money"),List.of());
        for(Channel channel:Channel.values()) for(Reply goal:Reply.values())
            eq(ConversationPolicy.allowed(ReplyBrief.prompt(channel,goal)),true);
        for(String unsafe:Arrays.asList(null,"","OTP 1234","a@b.test","https://example.org",
                "<send>","x".repeat(501)))
            eq(ReplyBrief.acceptable(unsafe),false);
        for(String safe:List.of("Thank you.","Message received."))
            eq(ReplyBrief.acceptable(safe),true);
        Task timed=new Task(UUID.randomUUID(),"Review notes","",Priority.NORMAL,State.OPEN,1000,100);
        eq(reminderDue(timed,999),false);eq(reminderDue(timed,1000),true);
        eq(reminderDue(timed,86401001),false);eq(reminderDue(state(timed,State.DONE,200),2000),false);
        System.out.println(n+" secretary task, privacy and routing checks passed");
    }
}
