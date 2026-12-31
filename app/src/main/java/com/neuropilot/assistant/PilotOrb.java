package com.neuropilot.assistant;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.view.View;

/** Decorative, lifecycle-bound animation; not a microphone indicator. */
final class PilotOrb extends View {
    private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
    private ValueAnimator animator; private float phase;
    PilotOrb(Context c){super(c);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
    void start(){if(animator!=null||!ValueAnimator.areAnimatorsEnabled())return;animator=ValueAnimator.ofFloat(0f,1f);animator.setDuration(2400);animator.setRepeatCount(ValueAnimator.INFINITE);animator.setRepeatMode(ValueAnimator.REVERSE);animator.addUpdateListener(a->{phase=(float)a.getAnimatedValue();invalidate();});animator.start();}
    void stop(){if(animator!=null){animator.cancel();animator=null;}phase=0;invalidate();}
    @Override protected void onDetachedFromWindow(){stop();super.onDetachedFromWindow();}
    @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f,y=getHeight()/2f,r=Math.min(x,y)*.65f;if(r<=0)return;
        p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,r*1.5f,new int[]{0xff33bda5,0xff155b50,0x000b2425},null,Shader.TileMode.CLAMP));c.drawCircle(x,y,r*1.5f,p);p.setShader(null);
        p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,r*.018f));p.setColor(0xff77d9c0);c.drawCircle(x,y,r*(1+.13f*phase),p);p.setColor(0xffe8ce8d);c.drawCircle(x,y,r*.82f,p);
        p.setStyle(Paint.Style.FILL);p.setColor(0xffe8ce8d);for(int i=-3;i<=3;i++){float h=r*(.22f+(.37f+.1f*phase)*(1-Math.abs(i)/4f));float bx=x+i*r*.17f;c.drawRoundRect(bx-r*.035f,y-h,bx+r*.035f,y+h,r*.035f,r*.035f,p);}
    }
}
