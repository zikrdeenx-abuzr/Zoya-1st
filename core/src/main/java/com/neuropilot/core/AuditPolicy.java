package com.neuropilot.core;

import java.util.*;

/** A bounded diagnostic history, not a tamper-proof or complete security log. No free text. */
public final class AuditPolicy {
    private AuditPolicy(){}
    public static final int LIMIT=64;
    public enum Event { PAUSE_SAVED, PAUSE_UNCONFIRMED, RESUME_SAVED, RESUME_UNCONFIRMED, CREDENTIAL_NOT_CONFIRMED, BRAIN_DISPATCHED, BRAIN_NOT_DISPATCHED }
    public record Entry(long time,Event event){public Entry{if(time<=0||event==null)throw new IllegalArgumentException("Invalid audit event");}}
    public static List<Entry> append(List<Entry> old,Entry entry){
        Objects.requireNonNull(old);Objects.requireNonNull(entry);
        List<Entry> result=new ArrayList<>(old.subList(Math.max(0,old.size()-LIMIT+1),old.size()));result.add(entry);return List.copyOf(result);
    }
    public static String encode(List<Entry> entries){
        if(entries==null||entries.size()>LIMIT)throw new IllegalArgumentException("Invalid audit size");
        StringBuilder b=new StringBuilder("v1\n");for(Entry e:entries)b.append(e.time()).append(',').append(e.event().name()).append('\n');return b.toString();
    }
    public static List<Entry> decode(String raw){
        if(raw==null||raw.length()>8192||!raw.startsWith("v1\n")||!raw.endsWith("\n"))throw new IllegalArgumentException("Invalid audit format");
        String[] lines=raw.split("\n",-1);if(lines.length-2>LIMIT)throw new IllegalArgumentException("Too many entries");
        List<Entry> entries=new ArrayList<>();for(int i=1;i<lines.length-1;i++){
            String[] parts=lines[i].split(",",-1);if(parts.length!=2||!parts[0].matches("[0-9]{1,19}"))throw new IllegalArgumentException("Invalid audit entry");
            entries.add(new Entry(Long.parseLong(parts[0]),Event.valueOf(parts[1])));
        }return List.copyOf(entries);
    }
}
