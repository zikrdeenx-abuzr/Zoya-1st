package com.neuropilot.core;

/** Pure geometry and temporal gate. No Android privileges or external actions. */
public final class GesturePolicy {
    public enum Pose { NONE, POINT, PINCH, PALM, FIST, OTHER }
    public enum Event { NONE, SELECT, PAUSE, STOP }
    public record Point(double x,double y) {}
    public record Frame(Pose pose,double x,double y) {}
    public record Output(Event event,int tile,double x,double y,boolean visible) {}
    private long last=-1, since=-1; private Pose candidate=Pose.NONE;
    private int tile=-1; private boolean armed=false, visible=false; private double x,y;
    private static double distance(Point a,Point b,double aspect){return Math.hypot((a.x-b.x)*aspect,a.y-b.y);}
    private static boolean extended(Point[] p,int tip,double aspect){
        double a=distance(p[tip],p[0],aspect), b=distance(p[tip-2],p[0],aspect);
        return a>b*1.18 && distance(p[tip],p[tip-3],aspect)>distance(p[tip-2],p[tip-3],aspect)*1.45;
    }
    public static Frame classify(Point[] p,double aspect){
        if(p==null||p.length!=21||!Double.isFinite(aspect)||aspect<0.2||aspect>5)return new Frame(Pose.NONE,0,0);
        for(Point q:p)if(q==null||!Double.isFinite(q.x)||!Double.isFinite(q.y)||q.x<0||q.x>1||q.y<0||q.y>1)return new Frame(Pose.NONE,0,0);
        double scale=distance(p[0],p[9],aspect);
        if(scale<0.035||scale>0.8)return new Frame(Pose.NONE,0,0);
        boolean i=extended(p,8,aspect),m=extended(p,12,aspect),r=extended(p,16,aspect),l=extended(p,20,aspect);
        double pinch=distance(p[4],p[8],aspect)/scale;
        boolean thumbOpen=distance(p[4],p[5],aspect)/scale>0.55;
        Pose pose=pinch<0.25 ? Pose.PINCH :
                i&&m&&r&&l&&thumbOpen?Pose.PALM:
                !i&&!m&&!r&&!l&&pinch>0.35?Pose.FIST:
                i&&!m&&!r&&!l&&pinch>0.40?Pose.POINT:Pose.OTHER;
        return new Frame(pose,1-p[8].x,p[8].y); // mirrored front-camera cursor
    }
    public void reset(){last=-1;since=-1;candidate=Pose.NONE;tile=-1;armed=false;visible=false;x=y=0;}
    private Output idle(){return new Output(Event.NONE,-1,0,0,false);}
    public static int target(double x,double y){
        if(!Double.isFinite(x)||!Double.isFinite(y)||x<.05||x>.95||y<.08||y>.92||Math.abs(x-.5)<.04||Math.abs(y-.5)<.04)return -1;
        return (y<.5?0:2)+(x<.5?0:1);
    }
    public Output update(Frame f,long ms){
        if(ms<0||(last>=0&&ms<=last)){reset();return idle();}
        if(last>=0&&ms-last>400)reset();last=ms;
        if(f==null||f.pose==null||f.pose==Pose.NONE||!Double.isFinite(f.x)||!Double.isFinite(f.y)||f.x<0||f.x>1||f.y<0||f.y>1){reset();return idle();}
        if(!visible){x=f.x;y=f.y;visible=true;} else if(f.pose==Pose.POINT){x=.65*x+.35*f.x;y=.65*y+.35*f.y;}
        int t=target(x,y);
        if(f.pose==Pose.POINT){if(candidate!=Pose.POINT||tile!=t){since=ms;armed=false;}candidate=Pose.POINT;tile=t;if(t>=0&&ms-since>=250)armed=true;return new Output(Event.NONE,t,x,y,true);}
        if(candidate!=f.pose){candidate=f.pose;since=ms;tile=t;}
        Event e=Event.NONE;
        if(f.pose==Pose.PALM&&ms-since>=750){e=Event.STOP;armed=false;}
        else if(armed&&f.pose==Pose.PINCH&&tile>=0&&ms-since>=250){e=Event.SELECT;armed=false;}
        else if(armed&&f.pose==Pose.FIST&&ms-since>=350){e=Event.PAUSE;armed=false;}
        else if(f.pose==Pose.OTHER||f.pose==Pose.PALM)armed=false;
        if(e==Event.STOP){reset();return new Output(e,-1,0,0,false);}
        return new Output(e,tile,x,y,true);
    }
}
