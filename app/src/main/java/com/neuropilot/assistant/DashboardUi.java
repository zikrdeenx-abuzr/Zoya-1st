package com.neuropilot.assistant;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.*;
import android.widget.*;
final class DashboardUi {
 final int ink,surface;
 static final int GREEN=Color.rgb(0,75,57), CREAM=Color.rgb(248,249,246), GOLD=Color.rgb(232,206,141);
 final Activity a; final LinearLayout root;
 DashboardUi(Activity a){this.a=a;boolean dark=AppAppearance.dark(a);ink=AppAppearance.ink(a);surface=dark?0xff1b3035:Color.WHITE;ScrollView sc=new ScrollView(a);sc.setFillViewport(true);sc.setBackgroundColor(dark?0xff101c20:CREAM);root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(dp(20),dp(20),dp(20),dp(24));sc.addView(root);a.setContentView(sc);if(android.os.Build.VERSION.SDK_INT>=30)sc.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});}
 int dp(int n){return Math.round(n*a.getResources().getDisplayMetrics().density);}
 GradientDrawable bg(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
 TextView text(LinearLayout parent,String value,int size,int color,boolean bold){TextView t=new TextView(a);t.setText(value);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(6),0,dp(6));parent.addView(t);return t;}
 TextView text(String value,int size){return text(root,value,size,ink,false);}
 void hero(String title,String subtitle){LinearLayout h=new LinearLayout(a);h.setOrientation(LinearLayout.VERTICAL);h.setBackground(bg(GREEN,20));h.setPadding(dp(20),dp(18),dp(20),dp(18));root.addView(h);text(h,"NEUROPILOT AI  /  "+BuildConfig.VERSION_NAME,12,GOLD,true);text(h,title,28,Color.WHITE,true).setAccessibilityHeading(true);text(h,subtitle,15,Color.WHITE,false);}
 void section(String name){TextView t=text(root,name,19,ink,true);t.setAccessibilityHeading(true);t.setPadding(0,dp(19),0,dp(5));}
 Button button(String title,Runnable r){Button b=new Button(a);b.setAllCaps(false);b.setText(title);b.setTextColor(ink);b.setTextSize(15);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setPadding(dp(16),dp(10),dp(16),dp(10));b.setMinHeight(dp(52));b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x4480aa99),bg(surface,12),null));LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(5);p.bottomMargin=dp(5);root.addView(b,p);b.setOnClickListener(v->r.run());return b;}
 Spinner spinner(String[] choices){Spinner s=new Spinner(a);ArrayAdapter<String> ad=new ArrayAdapter<>(a,android.R.layout.simple_spinner_item,choices);ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setMinimumHeight(dp(48));s.setAdapter(ad);root.addView(s);return s;}
}
