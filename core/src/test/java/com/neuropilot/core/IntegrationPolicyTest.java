package com.neuropilot.core;
import java.util.*;
public class IntegrationPolicyTest {
 private static int n;
 static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError("Expected "+b+" got "+a);}
 public static void main(String[] args){
  for(String s:new String[]{null,"","xx","HI-IN","hi-IN\n"})eq(IntegrationPolicy.language(s),"en-IN");
  eq(IntegrationPolicy.languageIndex("hi-IN"),0);eq(IntegrationPolicy.languageIndex("en-IN"),1);eq(IntegrationPolicy.languageIndex("ur-PK"),2);
  for(int i=-10;i<10;i++)eq(IntegrationPolicy.style(i),i>=0&&i<=2?i:0);
  for(String s:List.of("voice assistant","gesture lab","eye lab","remote control","security center","screen vision","preferences")){
   eq(IntegrationPolicy.localModule(s),true);eq(BrainPolicy.localPlan(s),List.of(s));eq(BrainPolicy.validStep(s),true);eq(BrainPolicy.validateCloud(List.of(s)),List.of());
  }
  for(String s:new String[]{null,"","camera","remote control now","REMOTE CONTROL","delete files"})eq(IntegrationPolicy.localModule(s),false);
  for(String s:List.of("study","communication","device")){eq(BrainPolicy.localPlan(IntegrationPolicy.routine(s)).size(),2);}
  for(String s:new String[]{null,"","unknown","study;call"})eq(IntegrationPolicy.routine(s),"");
  for(String s:new String[]{null,"OFF","STUDY","MANUAL"}){eq(IntegrationPolicy.communicationsAllowed(true,s),false);eq(IntegrationPolicy.communicationsAllowed(false,s),s!=null&&!s.equals("OFF"));}
  for(int[] p:new int[][]{{0,1},{1,0},{-1,500},{12001,1},{12000,12000},{Integer.MAX_VALUE,Integer.MAX_VALUE}})eq(IntegrationPolicy.validImageSize(p[0],p[1]),false);
  for(int[] p:new int[][]{{1,1},{1080,2400},{8000,6000},{12000,1000}})eq(IntegrationPolicy.validImageSize(p[0],p[1]),true);
  eq(BrainPolicy.localPlan("voice assistant and screen vision"),List.of("voice assistant","screen vision"));
  eq(BrainPolicy.localPlan("camera and remote control and delete files"),List.of());
  System.out.println(n+" integration policy checks passed");
 }
}
