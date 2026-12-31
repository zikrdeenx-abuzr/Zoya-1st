package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.EyePolicy.*;
public final class EyePolicyTest {
 static int n;
 static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError("check "+n+": "+a+" != "+b);}
 static void near(double a,double b){n++;if(!Double.isFinite(a)||Math.abs(a-b)>1e-7)throw new AssertionError("check "+n+": "+a+" != "+b);}
 static Frame f(double x,double y){return new Frame(x,y,x,y,.30,.30);}
 static Frame blink(double x,double y){return new Frame(x,y,x,y,.08,.08);}
 static EyePolicy calibrated(Mode m,boolean reverse){EyePolicy g=new EyePolicy(m);double s=reverse?-1:1;eq(g.nextTarget(),Target.CENTER);eq(g.capture(f(0,0)),true);eq(g.nextTarget(),Target.LEFT);eq(g.capture(f(-.2*s,0)),true);eq(g.nextTarget(),Target.RIGHT);eq(g.capture(f(.2*s,0)),true);eq(g.nextTarget(),Target.UP);eq(g.capture(f(0,-.2*s)),true);eq(g.nextTarget(),Target.DOWN);eq(g.capture(f(0,.2*s)),true);eq(g.calibrated(),true);eq(g.nextTarget(),null);return g;}
 static long arm(EyePolicy g,Frame f,long t){Output o=null;for(int i=0;i<13;i++){o=g.update(f,t+i*100);eq(o.selected(),-1);}eq(o.armed(),true);return t+1200;}
 static long close(EyePolicy g,Frame f,long start,int duration){for(int i=0;i<=duration;i+=100)eq(g.update(f,start+i).selected(),-1);return start+duration+100;}
 public static void main(String[] args){
  EyePolicy g=new EyePolicy(Mode.EYE);eq(g.update(f(0,0),0).visible(),false);eq(g.capture(null),false);eq(g.capture(blink(0,0)),false);eq(g.capture(f(Double.NaN,0)),false);eq(g.capture(f(0,0)),true);eq(g.capture(f(.01,0)),false);eq(g.capture(f(-.2,0)),true);eq(g.capture(f(-.3,0)),false);eq(g.capture(f(.2,0)),true);eq(g.capture(f(0,-.2)),true);eq(g.capture(f(0,-.3)),false);eq(g.capture(f(0,.2)),true);eq(g.capture(f(0,0)),false);g.reset();eq(g.calibrated(),false);
  for(Mode m:Mode.values())for(boolean reverse:new boolean[]{false,true}){
   g=calibrated(m,reverse);double s=reverse?-1:1;Frame a=f(-.1*s,-.1*s),b=f(.1*s,.1*s);long t=arm(g,a,0);long end=close(g,blink(-.1*s,-.1*s),t+100,500);eq(g.update(a,end).selected(),0);
   for(int i=1;i<=10;i++)eq(g.update(a,end+i*100).selected(),-1);eq(g.update(a,end+1100).armed(),false);
   t=arm(g,b,end+1200);end=close(g,blink(.1*s,.1*s),t+100,500);eq(g.update(b,end).selected(),3);
  }
  g=calibrated(Mode.EYE,false);Frame a=f(-.1,-.1);long t=arm(g,a,0);eq(g.update(blink(-.1,-.1),t+100).selected(),-1);eq(g.update(a,t+200).selected(),-1); // natural blink
  g=calibrated(Mode.EYE,false);t=arm(g,a,0);long end=close(g,blink(-.1,-.1),t+100,1300);eq(g.update(a,end).selected(),-1);
  g=calibrated(Mode.EYE,false);t=arm(g,a,0);eq(g.update(blink(-.1,-.1),t+100).selected(),-1);eq(g.update(null,t+200).visible(),false);eq(g.update(a,t+700).selected(),-1);
  g=calibrated(Mode.EYE,false);t=arm(g,a,0);end=close(g,blink(-.1,-.1),t+100,500);eq(g.update(f(.1,.1),end).selected(),-1);
  g=calibrated(Mode.EYE,false);t=arm(g,a,0);eq(g.update(new Frame(-.1,-.1,0,0,.08,.3),t+100).selected(),-1);eq(g.update(a,t+200).selected(),-1);eq(g.update(a,t+200).visible(),false);
  g=calibrated(Mode.EYE,false);eq(g.update(blink(0,0),0).selected(),-1);eq(g.update(blink(0,0),100).selected(),-1);eq(g.update(a,200).selected(),-1);
  eq(target(.25,.25),0);eq(target(.75,.25),1);eq(target(.25,.75),2);eq(target(.75,.75),3);for(double x:new double[]{0,.5,1,Double.NaN,Double.POSITIVE_INFINITY})eq(target(x,.25),-1);eq(target(.25,.5),-1);
  eq(stableAverage(List.of(f(0,0)),Mode.EYE),null);eq(stableAverage(Arrays.asList(f(0,0),f(0,0),f(0,0),f(0,0),null),Mode.EYE),null);eq(stableAverage(List.of(f(0,0),f(0,0),f(0,0),f(0,0),f(.1,0)),Mode.EYE),null);eq(stableAverage(List.of(f(0,0),f(0,0),f(0,0),f(0,0),blink(0,0)),Mode.EYE),null);near(stableAverage(Collections.nCopies(5,f(.1,.2)),Mode.EYE).eyeX(),.1);
  eq(extract(null,1),null);eq(extract(new Point[477],1),null);Point[] p=new Point[478];Arrays.fill(p,new Point(.5,.5));eq(extract(p,1),null);
  p[33]=new Point(.2,.4);p[133]=new Point(.4,.4);p[159]=new Point(.3,.37);p[145]=new Point(.3,.43);p[468]=new Point(.3,.4);p[362]=new Point(.6,.4);p[263]=new Point(.8,.4);p[386]=new Point(.7,.37);p[374]=new Point(.7,.43);p[473]=new Point(.7,.4);p[1]=new Point(.5,.5);p[10]=new Point(.5,.2);p[152]=new Point(.5,.8);
  Frame r=extract(p,1);near(r.eyeX(),0);near(r.eyeY(),0);near(r.headX(),0);near(r.headY(),0);near(r.openL(),.3);near(r.openR(),.3);p[468]=new Point(.32,.4);p[473]=new Point(.72,.4);near(extract(p,1).eyeX(),-.1);eq(extract(p,Double.NaN),null);p[468]=new Point(2,.4);eq(extract(p,1),null);
  System.out.println(n+" eye/head policy checks passed");
 }
}
