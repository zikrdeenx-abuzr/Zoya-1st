package com.neuropilot.core;

import java.io.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/** Deterministic foreground routine proposals. Never executes an Android action. */
public final class AutomationPolicy {
    private AutomationPolicy() {}
    public static final int MAX_ROUTINES=24, MAX_HISTORY=100, WINDOW_MINUTES=30;
    private static final int SCHEMA=0x4e504131;
    public enum Action {
        VOLUME_DOWN("volume down"), VOLUME_UP("volume up"), SETTINGS("settings"),
        CALL_REVIEW("call manager"), MESSAGE_REVIEW("message manager"), EMAIL_REVIEW("gmail manager"),
        SECRETARY("digital secretary");
        public final String command;
        Action(String command){this.command=command;}
        @Override public String toString(){return command;}
    }
    public enum Trigger { MANUAL, DAILY, WEEKDAYS, WEEKENDS }
    public enum Condition { ANY, CHARGING }
    public enum Power { CHARGING, NOT_CHARGING, UNKNOWN }
    public enum State { READY, DISABLED, LOCKED, PAUSED, POWER_REQUIRED, WRONG_DAY, OUTSIDE_WINDOW, ALREADY_REVIEWED }
    public record Routine(UUID id,String title,Trigger trigger,int minute,Condition condition,boolean enabled,List<Action> actions,long lastDay){
        public Routine {
            Objects.requireNonNull(id); Objects.requireNonNull(trigger); Objects.requireNonNull(condition);
            if(title==null||title.trim().isEmpty()||title.length()>64||title.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT))throw new IllegalArgumentException("Invalid title");
            title=title.trim();
            if(minute<0||minute>=1440||lastDay< -1||lastDay>LocalDate.MAX.toEpochDay())throw new IllegalArgumentException("Invalid schedule");
            actions=List.copyOf(actions);
            if(actions.isEmpty()||actions.size()>BrainPolicy.MAX_STEPS||new HashSet<>(actions).size()!=actions.size())throw new IllegalArgumentException("Invalid actions");
            if(actions.contains(Action.VOLUME_UP)&&actions.contains(Action.VOLUME_DOWN))throw new IllegalArgumentException("Conflicting volume actions");
            if(!BrainPolicy.localPlan(join(actions)).equals(actions.stream().map(a->a.command).collect(Collectors.toList())))throw new IllegalArgumentException("Unsupported action plan");
        }
    }
    public record History(UUID routineId,long time,boolean scheduled){
        public History{Objects.requireNonNull(routineId);if(time<0)throw new IllegalArgumentException("Invalid history time");}
    }
    public record Vault(List<Routine> routines,List<History> history){
        public Vault{routines=List.copyOf(routines);history=List.copyOf(history);if(routines.size()>MAX_ROUTINES||history.size()>MAX_HISTORY||routines.stream().map(Routine::id).distinct().count()!=routines.size())throw new IllegalArgumentException("Invalid vault");Set<UUID> ids=new HashSet<>();for(Routine r:routines)ids.add(r.id());for(History h:history)if(!ids.contains(h.routineId()))throw new IllegalArgumentException("Orphan history");}
        public static Vault empty(){return new Vault(List.of(),List.of());}
    }
    public record Review(Vault vault,String command){}
    private static String join(List<Action> actions){return String.join("; ",actions.stream().map(a->a.command).collect(Collectors.toList()));}
    public static String command(Routine r){return join(r.actions());}
    public static State evaluate(Routine r,ZonedDateTime now,Power power,boolean unlocked,boolean paused){
        Objects.requireNonNull(r);Objects.requireNonNull(now);Objects.requireNonNull(power);
        if(!unlocked)return State.LOCKED;if(paused)return State.PAUSED;if(!r.enabled())return State.DISABLED;
        if(r.condition()==Condition.CHARGING&&power!=Power.CHARGING)return State.POWER_REQUIRED;
        if(r.trigger()==Trigger.MANUAL)return State.READY;
        boolean weekday=now.getDayOfWeek().getValue()<=5;
        if((r.trigger()==Trigger.WEEKDAYS&&!weekday)||(r.trigger()==Trigger.WEEKENDS&&weekday))return State.WRONG_DAY;
        long day=now.toLocalDate().toEpochDay();if(day<=r.lastDay())return State.ALREADY_REVIEWED;
        int minute=now.getHour()*60+now.getMinute();
        return minute>=r.minute()&&minute<Math.min(1440,r.minute()+WINDOW_MINUTES)?State.READY:State.OUTSIDE_WINDOW;
    }
    public static Routine current(Vault vault,Routine expected){return vault.routines().stream().filter(expected::equals).findFirst().orElseThrow(()->new IllegalStateException("Routine changed"));}
    public static Vault save(Vault vault,Routine r){
        List<Routine> list=new ArrayList<>(vault.routines());int i=0;while(i<list.size()&&!list.get(i).id().equals(r.id()))i++;
        if(i<list.size()){
            Routine old=list.get(i);if(r.lastDay()!=old.lastDay())throw new IllegalArgumentException("Review marker must be preserved");list.set(i,r);
        }else{if(r.lastDay()!=-1)throw new IllegalArgumentException("New routine marker");list.add(r);}
        return new Vault(list,vault.history());
    }
    public static Vault delete(Vault v,UUID id){return new Vault(v.routines().stream().filter(r->!r.id().equals(id)).collect(Collectors.toList()),v.history().stream().filter(h->!h.routineId().equals(id)).collect(Collectors.toList()));}
    public static Review request(Vault v,Routine expected,ZonedDateTime now,Power power,boolean unlocked,boolean paused){
        Routine r=current(v,expected);if(evaluate(r,now,power,unlocked,paused)!=State.READY)throw new IllegalStateException("Routine not eligible");
        boolean scheduled=r.trigger()!=Trigger.MANUAL;List<Routine> list=new ArrayList<>(v.routines());
        if(scheduled)list.set(list.indexOf(r),new Routine(r.id(),r.title(),r.trigger(),r.minute(),r.condition(),r.enabled(),r.actions(),now.toLocalDate().toEpochDay()));
        List<History> h=new ArrayList<>(v.history());h.add(new History(r.id(),now.toInstant().toEpochMilli(),scheduled));if(h.size()>MAX_HISTORY)h.remove(0);
        return new Review(new Vault(list,h),command(r));
    }
    public static byte[] encode(Vault v)throws IOException{
        ByteArrayOutputStream b=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(b)){
            out.writeInt(SCHEMA);out.writeInt(v.routines().size());for(Routine r:v.routines()){
                uuid(out,r.id());out.writeUTF(r.title());out.writeUTF(r.trigger().name());out.writeInt(r.minute());out.writeUTF(r.condition().name());out.writeBoolean(r.enabled());out.writeLong(r.lastDay());out.writeInt(r.actions().size());for(Action a:r.actions())out.writeUTF(a.name());
            }out.writeInt(v.history().size());for(History h:v.history()){uuid(out,h.routineId());out.writeLong(h.time());out.writeBoolean(h.scheduled());}
        }if(b.size()>MemoryPolicy.MAX_BYTES)throw new IOException("Vault limit");return b.toByteArray();
    }
    private static void uuid(DataOutputStream out,UUID id)throws IOException{out.writeLong(id.getMostSignificantBits());out.writeLong(id.getLeastSignificantBits());}
    private static UUID uuid(DataInputStream in)throws IOException{return new UUID(in.readLong(),in.readLong());}
    private static int count(DataInputStream in,int max)throws IOException{int n=in.readInt();if(n<0||n>max)throw new IOException("Invalid count");return n;}
    private static boolean bool(DataInputStream in)throws IOException{int b=in.readUnsignedByte();if(b>1)throw new IOException("Invalid boolean");return b==1;}
    public static Vault decode(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length>MemoryPolicy.MAX_BYTES)throw new IOException("Invalid size");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){
            if(in.readInt()!=SCHEMA)throw new IOException("Unknown schema");List<Routine> routines=new ArrayList<>();int n=count(in,MAX_ROUTINES);
            for(int i=0;i<n;i++){UUID id=uuid(in);String title=in.readUTF();Trigger t=Trigger.valueOf(in.readUTF());int minute=in.readInt();Condition c=Condition.valueOf(in.readUTF());boolean enabled=bool(in);long last=in.readLong();int k=count(in,BrainPolicy.MAX_STEPS);List<Action> actions=new ArrayList<>();for(int j=0;j<k;j++)actions.add(Action.valueOf(in.readUTF()));routines.add(new Routine(id,title,t,minute,c,enabled,actions,last));}
            List<History> history=new ArrayList<>();int m=count(in,MAX_HISTORY);for(int i=0;i<m;i++)history.add(new History(uuid(in),in.readLong(),bool(in)));
            if(in.read()!=-1)throw new IOException("Trailing data");Set<UUID> ids=new HashSet<>();for(Routine r:routines)ids.add(r.id());for(History h:history)if(!ids.contains(h.routineId()))throw new IOException("Orphan history");return new Vault(routines,history);
        }catch(IllegalArgumentException|NullPointerException e){throw new IOException("Invalid vault",e);}
    }
}
