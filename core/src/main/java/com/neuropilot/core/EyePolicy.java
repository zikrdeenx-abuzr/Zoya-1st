package com.neuropilot.core;

/** Local, experimental gaze/head cursor. All events are limited to practice tiles. */
public final class EyePolicy {
    public enum Mode { EYE, HEAD }
    public enum Target { CENTER, LEFT, RIGHT, UP, DOWN }
    public record Point(double x,double y) {}
    public record Frame(double eyeX,double eyeY,double headX,double headY,double openL,double openR) {
        boolean valid(){return finite(eyeX,eyeY,headX,headY,openL,openR)&&Math.abs(eyeX)<2&&Math.abs(eyeY)<2&&Math.abs(headX)<2&&Math.abs(headY)<2&&openL>=0&&openR>=0&&openL<1&&openR<1;}
        double x(Mode m){return m==Mode.EYE?eyeX:headX;} double y(Mode m){return m==Mode.EYE?eyeY:headY;}
    }
    public record Output(boolean visible,double x,double y,int tile,boolean armed,int selected) {}
    private static final Output HIDDEN=new Output(false,.5,.5,-1,false,-1);
    private static boolean finite(double... a){for(double v:a)if(!Double.isFinite(v))return false;return true;}
    private static double dist(Point a,Point b,double aspect){return Math.hypot((a.x-b.x)*aspect,a.y-b.y);}
    private record Eye(double x,double y,double openness) {}
    private static Eye eye(Point[] p,int a,int b,int top,int bottom,int iris,double aspect){
        Point l=p[a],r=p[b],i=p[iris];double dx=(r.x-l.x)*aspect,dy=r.y-l.y,w=Math.hypot(dx,dy);
        if(w<.018)return null;
        if(dx<0){dx=-dx;dy=-dy;Point tmp=l;l=r;r=tmp;}
        double ix=(i.x-(l.x+r.x)/2)*aspect,iy=i.y-(l.y+r.y)/2;
        return new Eye((ix*dx+iy*dy)/(w*w),(-ix*dy+iy*dx)/(w*w),dist(p[top],p[bottom],aspect)/w);
    }
    /** Normalized iris displacement and nose-offset proxies, not a calibrated physical gaze/pose angle. */
    public static Frame extract(Point[] p,double aspect){
        if(p==null||p.length<478||!finite(aspect)||aspect<.3||aspect>4)return null;
        int[] indices={33,133,159,145,468,362,263,386,374,473,1,10,152};
        for(int i:indices){Point q=p[i];if(q==null||!finite(q.x,q.y)||q.x<0||q.x>1||q.y<0||q.y>1)return null;}
        Eye a=eye(p,33,133,159,145,468,aspect),b=eye(p,362,263,386,374,473,aspect);
        if(a==null||b==null)return null;
        double width=dist(p[33],p[263],aspect),height=dist(p[10],p[152],aspect);
        if(width<.08||height<.12)return null;
        Frame f=new Frame(-(a.x+b.x)/2,(a.y+b.y)/2,-(p[1].x-(p[33].x+p[263].x)/2)*aspect/width,(p[1].y-(p[10].y+p[152].y)/2)/height,a.openness,b.openness);
        return f.valid()?f:null;
    }
    private final Mode mode; private final Frame[] points=new Frame[5]; private int step;
    private long last=-1, since=-1, closedAt=-1; private int tile=-1; private boolean armed,locked; private double sx=.5,sy=.5;
    public EyePolicy(Mode mode){this.mode=java.util.Objects.requireNonNull(mode);}
    public Target nextTarget(){return step==5?null:Target.values()[step];}
    public boolean calibrated(){return step==5;}
    public void reset(){java.util.Arrays.fill(points,null);step=0;clear();last=-1;locked=false;}
    /** UI collects stable frames separately; rejects bad baselines and insufficient directional spread. */
    public boolean capture(Frame f){
        if(calibrated()||f==null||!f.valid()||f.openL<.10||f.openR<.10)return false;
        if(step>0){Frame c=points[0];if(f.openL<c.openL*.7||f.openR<c.openR*.7)return false;}
        if(step>0){Frame c=points[0];double delta=(step<=2?f.x(mode)-c.x(mode):f.y(mode)-c.y(mode));if(Math.abs(delta)<.025)return false;
            if(step==2&&(points[1].x(mode)-c.x(mode))*delta>=0)return false;
            if(step==4&&(points[3].y(mode)-c.y(mode))*delta>=0)return false;}
        points[step++]=f;clear();return true;
    }
    public static Frame stableAverage(java.util.List<Frame> frames,Mode mode){
        if(frames==null||frames.size()<5)return null;double[] sum=new double[6];double minX=2,maxX=-2,minY=2,maxY=-2,minL=1,maxL=0,minR=1,maxR=0;
        for(Frame f:frames){if(f==null||!f.valid()||f.openL<.10||f.openR<.10)return null;minX=Math.min(minX,f.x(mode));maxX=Math.max(maxX,f.x(mode));minY=Math.min(minY,f.y(mode));maxY=Math.max(maxY,f.y(mode));minL=Math.min(minL,f.openL);maxL=Math.max(maxL,f.openL);minR=Math.min(minR,f.openR);maxR=Math.max(maxR,f.openR);double[] a={f.eyeX,f.eyeY,f.headX,f.headY,f.openL,f.openR};for(int i=0;i<6;i++)sum[i]+=a[i];}
        if(maxX-minX>.045||maxY-minY>.045||maxL-minL>.07||maxR-minR>.07)return null;for(int i=0;i<6;i++)sum[i]/=frames.size();return new Frame(sum[0],sum[1],sum[2],sum[3],sum[4],sum[5]);
    }
    private static double axis(double v,double c,double neg,double pos){double d=v-c;double ratio=d*(pos-c)>=0?d/(pos-c):-d/(neg-c);return Math.max(0,Math.min(1,.5+.45*ratio));}
    public static int target(double x,double y){if(!finite(x,y)||x<.06||x>.94||y<.06||y>.94||Math.abs(x-.5)<.08||Math.abs(y-.5)<.08)return -1;return (y<.5?0:2)+(x<.5?0:1);}
    private void clear(){tile=-1;armed=false;since=-1;closedAt=-1;sx=sy=.5;}
    public Output update(Frame f,long now){
        if(now<0||now<=last){clear();return HIDDEN;}if(last>=0&&now-last>350)clear();last=now;
        if(!calibrated()||f==null||!f.valid()){clear();return HIDDEN;}
        Frame c=points[0];boolean shut=f.openL<=c.openL*.55&&f.openR<=c.openR*.55;boolean open=f.openL>=c.openL*.75&&f.openR>=c.openR*.75;
        if(shut){if(!armed||locked){clear();return HIDDEN;}if(closedAt<0)closedAt=now;if(now-closedAt>1200){clear();return HIDDEN;}return new Output(false,sx,sy,tile,true,-1);}
        if(!open){if(closedAt>=0&&now-closedAt<=1200)return HIDDEN;clear();return HIDDEN;}
        double x=axis(f.x(mode),c.x(mode),points[1].x(mode),points[2].x(mode));double y=axis(f.y(mode),c.y(mode),points[3].y(mode),points[4].y(mode));
        sx=.45*x+.55*sx;sy=.45*y+.55*sy;int t=target(sx,sy);int raw=target(x,y);int selected=-1;
        if(closedAt>=0){long duration=now-closedAt;if(armed&&!locked&&duration>=450&&duration<=1200&&t==tile&&raw==tile){selected=tile;locked=true;}closedAt=-1;armed=false;since=now;}
        if(t!=tile||raw!=t||t<0){if(t!=tile||t<0)locked=false;tile=t;since=now;armed=false;}else if(!locked&&since>=0&&now-since>=650)armed=true;
        return new Output(true,sx,sy,t,armed,selected);
    }
}
