package com.neuropilot.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.*;

/** User-authored data only. Memory is never interpreted as a command. */
public final class MemoryPolicy {
    public static final int MAX_ENTRIES=100, MAX_TITLE=80, MAX_NOTE=500, MAX_BYTES=260000;
    public enum Kind { PREFERENCE, ROUTINE, NOTE, CONTEXT }
    public record Entry(UUID id, Kind kind, String title, String note, long updated) {
        public Entry {
            Objects.requireNonNull(id); Objects.requireNonNull(kind);
            title=clean(title,MAX_TITLE); note=clean(note,MAX_NOTE);
            if(updated<0)throw new IllegalArgumentException("Invalid timestamp");
        }
    }
    private MemoryPolicy(){}
    private static String clean(String s,int max){
        if(s==null||s.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\t'))throw new IllegalArgumentException("Invalid text");
        s=Normalizer.normalize(s.trim(),Normalizer.Form.NFC);
        if(s.isEmpty()||s.length()>max||s.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\t'))throw new IllegalArgumentException("Invalid text");
        return s;
    }
    public static List<Entry> save(List<Entry> entries, Entry entry){
        validate(entries); Objects.requireNonNull(entry);
        ArrayList<Entry> next=new ArrayList<>(entries);next.removeIf(e->e.id().equals(entry.id()));
        if(next.size()>=MAX_ENTRIES)throw new IllegalArgumentException("Memory full");
        next.add(entry);return ordered(next);
    }
    public static List<Entry> delete(List<Entry> entries,UUID id){validate(entries);ArrayList<Entry> next=new ArrayList<>(entries);next.removeIf(e->e.id().equals(id));return ordered(next);}
    public static List<Entry> search(List<Entry> entries,String query){
        validate(entries);String q=fold(query==null?"":query.trim());if(q.length()>MAX_NOTE)throw new IllegalArgumentException("Search too long");
        ArrayList<Entry> result=new ArrayList<>();for(Entry e:entries)if(fold(e.title()+" "+e.note()+" "+e.kind().name()).contains(q))result.add(e);return ordered(result);
    }
    private static String fold(String s){return Normalizer.normalize(s,Normalizer.Form.NFC).toLowerCase(Locale.ROOT);}
    private static List<Entry> ordered(List<Entry> entries){entries.sort(Comparator.comparingLong(Entry::updated).reversed().thenComparing(e->e.id().toString()));return Collections.unmodifiableList(entries);}
    private static void validate(List<Entry> entries){if(entries==null||entries.size()>MAX_ENTRIES)throw new IllegalArgumentException("Invalid memory size");Set<UUID> ids=new HashSet<>();for(Entry e:entries)if(e==null||!ids.add(e.id()))throw new IllegalArgumentException("Duplicate or missing entry");}
    public static byte[] encode(List<Entry> entries)throws IOException{
        validate(entries);ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(DataOutputStream out=new DataOutputStream(bytes)){out.writeInt(1);out.writeInt(entries.size());for(Entry e:entries){out.writeUTF(e.id().toString());out.writeUTF(e.kind().name());out.writeUTF(e.title());out.writeUTF(e.note());out.writeLong(e.updated());}}if(bytes.size()>MAX_BYTES)throw new IOException("Memory exceeds limit");return bytes.toByteArray();
    }
    public static List<Entry> decode(byte[] bytes)throws IOException{
        if(bytes==null||bytes.length>MAX_BYTES)throw new IOException("Invalid memory size");try(DataInputStream in=new DataInputStream(new ByteArrayInputStream(bytes))){if(in.readInt()!=1)throw new IOException("Unknown schema");int n=in.readInt();if(n<0||n>MAX_ENTRIES)throw new IOException("Invalid entry count");ArrayList<Entry> entries=new ArrayList<>();for(int i=0;i<n;i++)entries.add(new Entry(UUID.fromString(in.readUTF()),Kind.valueOf(in.readUTF()),in.readUTF(),in.readUTF(),in.readLong()));if(in.read()!=-1)throw new IOException("Trailing data");validate(entries);return ordered(entries);}catch(IllegalArgumentException|NullPointerException e){throw new IOException("Invalid memory",e);}
    }
}
