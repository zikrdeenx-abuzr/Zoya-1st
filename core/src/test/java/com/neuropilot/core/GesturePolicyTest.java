package com.neuropilot.core;
import java.util.*;
import static com.neuropilot.core.GesturePolicy.*;
public final class GesturePolicyTest {
 static int n; static void eq(Object a,Object b){n++;if(!Objects.equals(a,b))throw new AssertionError(a+" != "+b);}
 static Frame f(Pose p){return new Frame(p,.25,.25);}
 static void arm(GesturePolicy g,long t){eq(g.update(f(Pose.POINT),t).event(),Event.NONE);eq(g.update(f(Pose.POINT),t+250).event(),Event.NONE);}
 public static void main(String[] args){
  GesturePolicy g=new GesturePolicy();
  for(double x:new double[]{.25,.75})for(double y:new double[]{.25,.75})eq(target(x,y),(y<.5?0:2)+(x<.5?0:1));
  for(double x:new double[]{0,1,.49,.51,Double.NaN,Double.POSITIVE_INFINITY})eq(target(x,.25),-1);
  eq(target(.25,.5),-1);eq(target(.25,.95),-1);
  eq(classify(null,1).pose(),Pose.NONE);eq(classify(new Point[21],1).pose(),Pose.NONE);
  Point[] p=new Point[21];Arrays.fill(p,new Point(.5,.5));eq(classify(p,1).pose(),Pose.NONE);
  p[0]=new Point(.5,.75);p[9]=new Point(.5,.55);p[5]=new Point(.4,.55);p[4]=new Point(.3,.55);
  p[6]=new Point(.4,.47);p[8]=new Point(.4,.28);p[12]=p[16]=p[20]=new Point(.5,.62);
  eq(classify(p,1).pose(),Pose.POINT);eq(classify(p,1).x(),.6);
  p[4]=new Point(.41,.29);eq(classify(p,1).pose(),Pose.PINCH);
  p[4]=new Point(.3,.55);p[8]=new Point(.4,.62);eq(classify(p,1).pose(),Pose.FIST);
  p[8]=new Point(.4,.28);p[4]=new Point(.25,.55);for(int tip:new int[]{12,16,20}){p[tip-3]=new Point(.5,.55);p[tip-2]=new Point(.5,.45);p[tip]=new Point(.5,.25);}eq(classify(p,1).pose(),Pose.PALM);
  eq(classify(p,Double.NaN).pose(),Pose.NONE);p[1]=new Point(2,0);eq(classify(p,1).pose(),Pose.NONE);
  eq(g.update(f(Pose.PINCH),0).event(),Event.NONE);eq(g.update(f(Pose.PINCH),250).event(),Event.NONE);
  g.reset();arm(g,0);eq(g.update(f(Pose.PINCH),300).event(),Event.NONE);eq(g.update(f(Pose.PINCH),549).event(),Event.NONE);Output o=g.update(f(Pose.PINCH),550);eq(o.event(),Event.SELECT);eq(o.tile(),0);eq(g.update(f(Pose.PINCH),800).event(),Event.NONE);
  arm(g,900);eq(g.update(f(Pose.FIST),1200).event(),Event.NONE);eq(g.update(f(Pose.FIST),1550).event(),Event.PAUSE);eq(g.update(f(Pose.FIST),1600).event(),Event.NONE);
  g.reset();eq(g.update(f(Pose.PALM),0).event(),Event.NONE);eq(g.update(f(Pose.PALM),400).event(),Event.NONE);eq(g.update(f(Pose.PALM),749).event(),Event.NONE);eq(g.update(f(Pose.PALM),750).event(),Event.STOP);
  g.reset();arm(g,0);eq(g.update(null,300).visible(),false);eq(g.update(f(Pose.PINCH),400).event(),Event.NONE);eq(g.update(f(Pose.PINCH),650).event(),Event.NONE);
  g.reset();arm(g,0);eq(g.update(f(Pose.PINCH),800).event(),Event.NONE);eq(g.update(f(Pose.PINCH),1050).event(),Event.NONE);
  g.reset();arm(g,0);eq(g.update(f(Pose.PINCH),250).visible(),false);eq(g.update(f(Pose.PINCH),500).event(),Event.NONE);
  g.reset();eq(g.update(new Frame(Pose.POINT,Double.NaN,.2),0).visible(),false);eq(g.update(f(Pose.POINT),-1).visible(),false);
  g.reset();eq(g.update(new Frame(Pose.POINT,.5,.5),0).tile(),-1);eq(g.update(new Frame(Pose.POINT,.5,.5),250).event(),Event.NONE);eq(g.update(f(Pose.PINCH),300).event(),Event.NONE);eq(g.update(f(Pose.PINCH),550).event(),Event.NONE);
  HandCalibration calibration=new HandCalibration();
  Frame center=new Frame(Pose.POINT,.62,.43);
  for(int i=0;i<6;i++)eq(calibration.collect(center,i*110L),false);
  eq(calibration.collect(center,660),true);
  Frame aligned=calibration.apply(center);
  eq(Math.abs(aligned.x()-.5)<1e-8,true);eq(Math.abs(aligned.y()-.5)<1e-8,true);
  eq(calibration.apply(f(Pose.PINCH)),f(Pose.PINCH));
  eq(calibration.collect(new Frame(Pose.POINT,.9,.5),700),false);
  eq(calibration.collect(center,1400),false);
  eq(calibration.collect(center,2000),false);
  eq(calibration.collect(new Frame(Pose.POINT,Double.NaN,.5),2100),false);
  System.out.println(n+" gesture policy checks passed");
 }
}
