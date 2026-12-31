package com.neuropilot.core;

/** Estimates a small position offset from a deliberate, stable point at the center. */
public final class HandCalibration {
    private long since=-1,last=-1;
    private double anchorX,anchorY,sumX,sumY,dx,dy;
    private int samples;

    public boolean collect(GesturePolicy.Frame frame,long now){
        if(frame==null||frame.pose()!=GesturePolicy.Pose.POINT||now<0
                ||!Double.isFinite(frame.x())||!Double.isFinite(frame.y())
                ||Math.abs(frame.x()-.5)>.22||Math.abs(frame.y()-.5)>.22){
            since=last=-1;
            return false;
        }
        if(since<0||now<=last||now-last>350||Math.hypot(frame.x()-anchorX,frame.y()-anchorY)>.035){
            since=now;anchorX=frame.x();anchorY=frame.y();sumX=sumY=0;samples=0;
        }
        last=now;sumX+=frame.x();sumY+=frame.y();samples++;
        if(samples<6||now-since<650)return false;
        dx=.5-sumX/samples;dy=.5-sumY/samples;
        return true;
    }

    public GesturePolicy.Frame apply(GesturePolicy.Frame frame){
        if(frame==null||frame.pose()!=GesturePolicy.Pose.POINT)return frame;
        return new GesturePolicy.Frame(frame.pose(),clamp(frame.x()+dx),clamp(frame.y()+dy));
    }
    private static double clamp(double value){return Math.max(0,Math.min(1,value));}
}
