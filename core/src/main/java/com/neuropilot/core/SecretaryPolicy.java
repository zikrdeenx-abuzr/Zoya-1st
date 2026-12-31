package com.neuropilot.core;

import java.io.*;
import java.text.Normalizer;
import java.time.*;
import java.time.format.*;
import java.util.*;

/** Pure, bounded local task and draft policy; never sends, schedules or invokes intents. */
public final class SecretaryPolicy {
    public static final int MAX_TASKS=100, MAX_TITLE=100, MAX_NOTE=400;
    public static final long MAX_DATE=253402300799000L; // end of year 9999
    private static final int SCHEMA=0x4e505301;
    public enum Priority { HIGH, NORMAL, LOW }
    public enum State { OPEN, DONE }
    public enum Reply { ACKNOWLEDGE, REVIEW_LATER, CLARIFY }
    public enum Channel { SMS, WHATSAPP, EMAIL }
    public enum Risk { NORMAL, SENSITIVE, SUSPICIOUS, UNSUPPORTED }
    public record Task(UUID id,String title,String note,Priority priority,State state,long due,long updated) {
        public Task {
            Objects.requireNonNull(id); Objects.requireNonNull(priority); Objects.requireNonNull(state);
            title=clean(title,MAX_TITLE,false); note=clean(note,MAX_NOTE,true);
            if(due<0||due>MAX_DATE||updated<0||updated>MAX_DATE)throw new IllegalArgumentException("Invalid time");
        }
    }
    private SecretaryPolicy(){}
    private static String clean(String raw,int limit,boolean empty){
        if(raw==null||raw.length()>limit||raw.codePoints().anyMatch(c->Character.isISOControl(c)||Character.getType(c)==Character.FORMAT||Character.getType(c)==Character.SURROGATE))throw new IllegalArgumentException("Invalid text");
        String s=Normalizer.normalize(raw.trim(),Normalizer.Form.NFC);
        if(s.length()>limit||(!empty&&s.isEmpty()))throw new IllegalArgumentException("Invalid text");
        return s;
    }
    private static void validate(List<Task> tasks){
        if(tasks==null||tasks.size()>MAX_TASKS)throw new IllegalArgumentException("Invalid task list");
        Set<UUID> seen=new HashSet<>();for(Task t:tasks)if(t==null||!seen.add(t.id()))throw new IllegalArgumentException("Duplicate or missing task");
    }
    private static Comparator<Task> order(long now){
        return Comparator.comparingInt((Task t)->t.state()==State.DONE?3:t.due()>0&&t.due()<=now?0:t.due()>0?1:2)
                .thenComparing(Task::priority).thenComparingLong(t->t.due()==0?Long.MAX_VALUE:t.due())
                .thenComparing(Comparator.comparingLong(Task::updated).reversed()).thenComparing(t->t.id().toString());
    }
    public static List<Task> sorted(List<Task> tasks,long now){validate(tasks);List<Task> next=new ArrayList<>(tasks);next.sort(order(now));return List.copyOf(next);}
    public static List<Task> save(List<Task> tasks,Task task){validate(tasks);Objects.requireNonNull(task);List<Task> next=new ArrayList<>(tasks);next.removeIf(t->t.id().equals(task.id()));if(next.size()>=MAX_TASKS)throw new IllegalArgumentException("Task limit");next.add(task);return List.copyOf(next);}
    public static List<Task> delete(List<Task> tasks,UUID id){validate(tasks);Objects.requireNonNull(id);List<Task> next=new ArrayList<>(tasks);next.removeIf(t->t.id().equals(id));return List.copyOf(next);}
    public static Task state(Task task,State state,long now){return new Task(task.id(),task.title(),task.note(),task.priority(),state,task.due(),now);}
    public static boolean overdue(Task t,long now){return t.state()==State.OPEN&&t.due()>0&&t.due()<=now;}
    private static final DateTimeFormatter FORMAT=DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm",Locale.ROOT).withResolverStyle(ResolverStyle.STRICT);
    /** Reject ambiguous or nonexistent local times rather than guessing DST offset. */
    public static long parseDue(String s,ZoneId zone){
        Objects.requireNonNull(zone);if(s==null)throw new IllegalArgumentException("Missing date");if(s.trim().isEmpty())return 0;
        if(s.length()!=16)throw new IllegalArgumentException("Use yyyy-MM-dd HH:mm");
        LocalDateTime local=LocalDateTime.parse(s,FORMAT);var offsets=zone.getRules().getValidOffsets(local);
        if(offsets.size()!=1)throw new IllegalArgumentException("Ambiguous/nonexistent time");
        long millis=local.toInstant(offsets.get(0)).toEpochMilli();if(millis<=0||millis>MAX_DATE)throw new IllegalArgumentException("Invalid due date");return millis;
    }
    public static String formatDue(long due,ZoneId zone){return due==0?"":FORMAT.format(Instant.ofEpochMilli(due).atZone(zone));}
    public static boolean reminderDue(Task t,long now){return t!=null && t.state()==State.OPEN && t.due()>0 && now>=t.due() && now-t.due()<=86400000L;}
    public static boolean calendarAllowed(Task t,long now){return t!=null&&t.state()==State.OPEN&&t.due()>now&&t.due()<=MAX_DATE-900000&&risk(t.title())==Risk.NORMAL;}
    public static Risk risk(String text){
        if(text==null||text.trim().isEmpty()||text.length()>1500)return Risk.UNSUPPORTED;
        return switch(MessagePolicy.classify(text)){
            case UNSUPPORTED -> Risk.UNSUPPORTED;case SENSITIVE -> Risk.SENSITIVE;case SUSPICIOUS -> Risk.SUSPICIOUS;
            case NORMAL -> GmailPolicy.sensitive(text)?Risk.SENSITIVE:Risk.NORMAL;
        };
    }
    /** Context is only used to screen risk, never copied into the draft. No recipient inferred. */
    public static String draft(Channel channel,Reply reply,String language,String context){
        if(channel==null||reply==null||risk(context)!=Risk.NORMAL)return "";
        if(!Set.of("en","hi","ur").contains(language==null?"":language))return "";
        if(language.equals("ur"))return switch(reply){case ACKNOWLEDGE->"Thanks for your message. I received it.";case REVIEW_LATER->"Thanks. I will review this and get back to you.";case CLARIFY->"Could you please share a little more detail?";};
        if(channel!=Channel.EMAIL){
            if(language.equals("hi"))return switch(reply){case ACKNOWLEDGE->"Thanks for your message. I received it.";case REVIEW_LATER->"Thanks. I will review this and get back to you.";case CLARIFY->"Could you please share a little more detail?";};
            return switch(reply){case ACKNOWLEDGE->"Thanks for your message. I received it.";case REVIEW_LATER->"Thanks. I will review this and get back to you.";case CLARIFY->"Could you please share a little more detail?";};
        }
        return GmailPolicy.template(switch(reply){case ACKNOWLEDGE->"ack";case REVIEW_LATER->"later";case CLARIFY->"clarify";},language.equals("hi"));
    }
    public static byte[] encode(List<Task> tasks)throws IOException{
        validate(tasks);ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(bytes)){
            out.writeInt(SCHEMA);out.writeInt(tasks.size());for(Task t:tasks){out.writeLong(t.id().getMostSignificantBits());out.writeLong(t.id().getLeastSignificantBits());out.writeUTF(t.title());out.writeUTF(t.note());out.writeUTF(t.priority().name());out.writeUTF(t.state().name());out.writeLong(t.due());out.writeLong(t.updated());}}
        if(bytes.size()>MemoryPolicy.MAX_BYTES)throw new IOException("Task storage limit");return bytes.toByteArray();
    }
    public static List<Task> decode(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length>MemoryPolicy.MAX_BYTES)throw new IOException("Invalid size");
        try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){if(in.readInt()!=SCHEMA)throw new IOException("Unknown task schema");int n=in.readInt();if(n<0||n>MAX_TASKS)throw new IOException("Invalid task count");List<Task> tasks=new ArrayList<>();for(int i=0;i<n;i++)tasks.add(new Task(new UUID(in.readLong(),in.readLong()),in.readUTF(),in.readUTF(),Priority.valueOf(in.readUTF()),State.valueOf(in.readUTF()),in.readLong(),in.readLong()));if(in.read()!=-1)throw new IOException("Trailing data");validate(tasks);return List.copyOf(tasks);}catch(IllegalArgumentException|NullPointerException e){throw new IOException("Invalid tasks",e);}
    }
}
