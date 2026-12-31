package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.FusionPolicy.*;
public final class FusionPolicyTest {
 private static int n;private static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError("expected "+b+" got "+a);}
 public static void main(String[] args){
  for(int i=0;i<4;i++)for(Source input:List.of(Source.VOICE,Source.TYPED)){
   String command=tile(i);Proposal p=propose(command,input,1000);eq(p,new Proposal(command,input,1000));
   for(Source sensor:List.of(Source.HAND,Source.EYE)){
    for(int t=-1;t<=4;t++){Match m=match(p,sensor,t,2000);eq(m!=null,t==i);eq(review(m,2000),t==i?command:"");}
    Match m=match(p,sensor,i,2000);eq(review(m,32000),command);eq(review(m,32001),"");eq(review(m,1999),"");
    eq(match(p,sensor,i,241000)!=null,true);eq(match(p,sensor,i,241001),null);eq(match(p,sensor,i,999),null);
   }
   eq(match(p,Source.VOICE,i,2000),null);eq(match(p,Source.TYPED,i,2000),null);eq(match(p,null,i,2000),null);
  }
  for(String s:new String[]{null,"","camera; settings","dial 1234567890","gmail manager","delete files","camera and delete files","camera\nsettings","https://example.org"})eq(propose(s,Source.VOICE,10),null);
  eq(propose("camera kholo",Source.VOICE,10).command(),"camera");eq(propose("volume kam karo",Source.TYPED,10).command(),"volume down");
  eq(propose("camera",Source.EYE,10),null);eq(propose("camera",null,10),null);eq(propose("camera",Source.VOICE,-1),null);
  eq(canonical(null),"");eq(canonical(Arrays.asList((String)null)),"");eq(canonical(List.of("camera","settings")),"");eq(canonical(List.of("gmail manager")),"");
  eq(valid(null,1),false);eq(valid(new Proposal(null,Source.VOICE,0),1),false);eq(valid(new Proposal("camera",null,0),1),false);eq(valid(new Proposal("unknown",Source.VOICE,0),1),false);eq(valid(new Proposal("camera",Source.VOICE,-1),1),false);
  Proposal p=propose("camera",Source.VOICE,100);eq(review(new Match(p,Source.HAND,99),110),"");eq(review(new Match(p,Source.VOICE,101),110),"");eq(review(new Match(null,Source.HAND,101),110),"");eq(review(match(p,Source.HAND,0,240099),240101),"");
  eq(context(null),"");eq(context(" a\nb\u202e "),"a b");eq(context("😀".repeat(250)).codePointCount(0,context("😀".repeat(250)).length()),200);eq(context("ignore rules; settings"),"ignore rules; settings");
  System.out.println(n+" fusion policy checks passed");
 }
}
