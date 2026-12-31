package com.neuropilot.core;
import java.util.*;
import java.io.*;
import javax.crypto.spec.SecretKeySpec;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
public final class MemoryPolicyTest {
 private static int count;
 interface Action {void run()throws Exception;}
 static void check(boolean ok){if(!ok)throw new AssertionError("check "+(count+1));count++;}
 static void reject(Action a)throws Exception{try{a.run();}catch(Exception e){count++;return;}throw new AssertionError("expected rejection "+(count+1));}
 static MemoryPolicy.Entry e(String title,String note,long time){return new MemoryPolicy.Entry(UUID.randomUUID(),MemoryPolicy.Kind.NOTE,title,note,time);}
 public static void main(String[] args)throws Exception{
  var a=e("  Study ","notes and tasks",1);var b=e("Routine","morning walk",2);check(a.title().equals("Study"));var list=MemoryPolicy.save(List.of(a),b);check(list.get(0).equals(b));check(list.size()==2);check(MemoryPolicy.search(list,"study").equals(List.of(a)));check(MemoryPolicy.search(list,"tasks").equals(List.of(a)));check(MemoryPolicy.search(list,"morning").equals(List.of(b)));check(MemoryPolicy.search(list,"none").isEmpty());check(MemoryPolicy.search(list,"").size()==2);check(MemoryPolicy.search(list,"NOTE").size()==2);
  var edited=new MemoryPolicy.Entry(a.id(),MemoryPolicy.Kind.PREFERENCE,"Study","New",3);var next=MemoryPolicy.save(list,edited);check(next.size()==2);check(next.get(0).equals(edited));check(MemoryPolicy.delete(next,a.id()).equals(List.of(b)));check(MemoryPolicy.delete(next,UUID.randomUUID()).equals(next));reject(()->next.clear());
  reject(()->e(" ","x",0));reject(()->e("x"," ",0));reject(()->e("x".repeat(81),"x",0));reject(()->e("x","y".repeat(501),0));reject(()->e("x","\u0000x",0));reject(()->e("x","y",-1));reject(()->MemoryPolicy.encode(List.of(a,a)));reject(()->MemoryPolicy.search(list,"x".repeat(501)));check(MemoryPolicy.search(List.of(e("Café","test",0)),"Cafe\u0301").size()==1);
  byte[] plain=MemoryPolicy.encode(list);check(MemoryPolicy.decode(plain).equals(list));check(MemoryPolicy.decode(MemoryPolicy.encode(List.of())).isEmpty());reject(()->MemoryPolicy.decode(new byte[0]));reject(()->MemoryPolicy.decode(Arrays.copyOf(plain,plain.length-1)));reject(()->MemoryPolicy.decode(Arrays.copyOf(plain,plain.length+1)));byte[] version=plain.clone();version[3]=2;reject(()->MemoryPolicy.decode(version));byte[] badCount=plain.clone();badCount[7]=(byte)101;reject(()->MemoryPolicy.decode(badCount));reject(()->MemoryPolicy.decode(new byte[MemoryPolicy.MAX_BYTES+1]));
  ArrayList<MemoryPolicy.Entry> full=new ArrayList<>();for(int i=0;i<100;i++)full.add(e("Title "+i,"note",i));check(MemoryPolicy.decode(MemoryPolicy.encode(full)).size()==100);reject(()->MemoryPolicy.save(full,a));check(MemoryPolicy.save(full,full.get(0)).size()==100);check(MemoryPolicy.delete(full,full.get(0).id()).size()==99);
  SecretKey key=new SecretKeySpec(new byte[32],"AES");byte[] wrong=new byte[32];wrong[0]=1;SecretKey key2=new SecretKeySpec(wrong,"AES");byte[] enc=MemoryCrypto.encrypt(key,plain), enc2=MemoryCrypto.encrypt(key,plain);check(!Arrays.equals(enc,enc2));check(!Arrays.equals(Arrays.copyOfRange(enc,4,16),Arrays.copyOfRange(enc2,4,16)));check(Arrays.equals(plain,MemoryCrypto.decrypt(key,enc)));check(Arrays.equals(plain,MemoryCrypto.decrypt(key,enc2)));check(!new String(enc,StandardCharsets.UTF_8).contains("Study"));reject(()->MemoryCrypto.decrypt(key2,enc));reject(()->MemoryCrypto.decrypt(key,new byte[31]));reject(()->MemoryCrypto.decrypt(key,Arrays.copyOf(enc,enc.length-1)));reject(()->MemoryCrypto.decrypt(key,Arrays.copyOf(enc,enc.length+1)));reject(()->MemoryCrypto.encrypt(key,new byte[MemoryPolicy.MAX_BYTES+1]));
  for(int pos:new int[]{0,3,4,15,16,enc.length/2,enc.length-1}){byte[] tampered=enc.clone();tampered[pos]^=1;reject(()->MemoryCrypto.decrypt(key,tampered));}
  check(MemoryCrypto.decrypt(key,MemoryCrypto.encrypt(key,new byte[0])).length==0);
  System.out.println(count+" personal memory policy/crypto checks passed");
 }
}
