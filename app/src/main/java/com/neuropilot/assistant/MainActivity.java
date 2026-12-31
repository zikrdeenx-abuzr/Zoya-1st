package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.*;
import android.widget.*;
import com.neuropilot.core.BrainPolicy;
import com.neuropilot.core.IntegrationPolicy;
import com.neuropilot.core.DashboardPolicy;
import com.neuropilot.core.DashboardPolicy.Module;

/** Home navigation only. External actions still require independent Brain approval. */
public final class MainActivity extends Activity {
    private TextView status,notice; private EditText command,search; private LinearLayout root,modules; private PilotOrb orb;
    private int bg,surface,ink,muted,accent; private DashboardPolicy.Theme theme;
    @Override public void onCreate(Bundle state){
        theme=DashboardPolicy.theme(getPreferences(MODE_PRIVATE).getString("home_theme","SYSTEM"));
        boolean dark=DashboardPolicy.dark(theme,(getResources().getConfiguration().uiMode&Configuration.UI_MODE_NIGHT_MASK)==Configuration.UI_MODE_NIGHT_YES);
        setTheme(dark?R.style.PilotHomeDark:R.style.PilotHomeLight);super.onCreate(state);
        ZoyaHealthGuard.install(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        bg=dark?0xff101c20:0xfff2f7f5;surface=dark?0xff1b3035:Color.WHITE;ink=dark?0xffedf8f5:0xff14332f;muted=dark?0xffb1c9c5:0xff49665f;accent=dark?0xff8ae0c8:0xff006851;
        ScrollView sc=new ScrollView(this);sc.setFillViewport(true);sc.setBackgroundColor(bg);root=column();root.setPadding(dp(20),dp(18),dp(20),dp(26));sc.addView(root);FrameLayout splashHost=new FrameLayout(this);splashHost.addView(sc,new FrameLayout.LayoutParams(-1,-1));setContentView(splashHost);if(state==null)ZoyaLaunchSplashView.attachIfColdStart(this,splashHost);
        if(android.os.Build.VERSION.SDK_INT>=30)sc.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});sc.requestApplyInsets();
        LinearLayout header=column();header.setPadding(dp(20),dp(14),dp(20),dp(18));header.setBackground(round(0xff0b2425,24));root.addView(header,params(0));
        text(header,"NEUROPILOT  /  AI     •     "+BuildConfig.VERSION_NAME,13,0xffe8ce8d,true);
        orb=new PilotOrb(this);header.addView(orb,new LinearLayout.LayoutParams(-1,dp(120)));
        text(header,"Your personal pilot",28,Color.WHITE,true);text(header,"Voice · Vision · Intelligence",15,0xffb1d8cf,false);
        status=text(header,"Checking action guard…",14,0xffb1d8cf,false);
        button(root,"✨ NeuroPilot Zoya v17.6 Unified Zoya+JARVIS OS · Super-Boom Hub (Zoya · JARVIS · ULTRON GPU Core)",()->startActivity(new Intent(this,AbuzarHubActivity.class)),true);
        String savedCrash=ZoyaHealthGuard.readFullCrashTrace(this);
        if(savedCrash!=null&&!savedCrash.isBlank()){
            button(root,"🩺 Copy Last Crash Report (Send to Fix)",()->{
                android.content.ClipboardManager cm=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
                if(cm!=null){cm.setPrimaryClip(android.content.ClipData.newPlainText("Zoya Crash Trace",savedCrash));Toast.makeText(this,"Crash trace copied!",Toast.LENGTH_LONG).show();}
            },false);
        }
        button(root,"Appearance  ·  "+theme.name(),this::chooseTheme,false);
        section(root,"Ask or command");command=field("Camera kholo aur volume kam karo",300);root.addView(command,params(4));
        button(root,"Review command in AI Brain",()->{String s=command.getText().toString();if(BrainPolicy.validInput(s))plan(s);else notice.setText("Enter a supported command first.");},true);
        notice=text(root,"No actions run directly from this dashboard.",13,muted,false);
        section(root,"Quick routines");button(root,"Study · lower volume / review call mode",()->plan(IntegrationPolicy.routine("study")),false);button(root,"Communication · message / Gmail",()->plan(IntegrationPolicy.routine("communication")),false);button(root,"Device · settings / lower volume",()->plan(IntegrationPolicy.routine("device")),false);
        Switch remember=new Switch(this);remember.setText("Learn frequent modules on this device");
        remember.setMinHeight(dp(48));remember.setChecked(usage().getBoolean("enabled",false));root.addView(remember);
        frequent=column();root.addView(frequent);
        remember.setOnCheckedChangeListener((view,on)->{var edit=usage().edit();if(!on)edit.clear();edit.putBoolean("enabled",on).apply();frequentModules();});
        frequentModules();
        section(root,"Explore modules");search=field("Search 18 modules",100);root.addView(search,params(4));modules=column();root.addView(modules);renderModules("");
        search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int before,int count){searchHandler.removeCallbacks(updateSearch);searchHandler.postDelayed(updateSearch,120);}public void afterTextChanged(Editable e){}});
        
    }
    private final android.os.Handler searchHandler=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable updateSearch=()->renderModules(search.getText().toString());
    private LinearLayout frequent;
    private android.content.SharedPreferences usage(){return getSharedPreferences("module_usage",MODE_PRIVATE);}
    private void frequentModules(){
        frequent.removeAllViews();
        if(!usage().getBoolean("enabled",false))return;
        var list=new java.util.ArrayList<Module>();
        for(Module m:Module.values())if(usage().getInt(m.name(),0)>0)list.add(m);
        list.sort(java.util.Comparator.comparingInt((Module m)->usage().getInt(m.name(),0)).reversed());
        if(!list.isEmpty())section(frequent,"Frequently opened");
        for(int i=0;i<Math.min(3,list.size());i++){Module m=list.get(i);button(frequent,m.title(),()->openModule(m),false);}
    }
    @Override protected void onDestroy(){searchHandler.removeCallbacks(updateSearch);super.onDestroy();}
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout.LayoutParams params(int top){LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);return p;}
    private GradientDrawable round(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(LinearLayout l,String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(null,Typeface.BOLD);t.setPadding(0,dp(5),0,dp(5));l.addView(t,params(0));return t;}
    private void section(LinearLayout l,String name){TextView t=text(l,name,19,ink,true);t.setPadding(0,dp(18),0,dp(5));t.setAccessibilityHeading(true);}
    private EditText field(String hint,int max){EditText e=new EditText(this);e.setHint(hint);e.setTextColor(ink);e.setHintTextColor(muted);e.setSingleLine(true);e.setSaveEnabled(false);e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)});return e;}
    private void button(LinearLayout l,String title,Runnable onClick,boolean primary){Button b=new Button(this);b.setAllCaps(false);b.setText(title);b.setTextColor(primary?bg:ink);b.setTextSize(15);b.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);b.setMinHeight(dp(52));b.setPadding(dp(16),dp(8),dp(16),dp(8));b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x2288aa99),round(primary?accent:surface,14),null));l.addView(b,params(6));b.setOnClickListener(v->onClick.run());}
    private void renderModules(String q){modules.removeAllViews();var result=DashboardPolicy.search(q);if(result.isEmpty()){text(modules,"No matching modules. Try voice, Gmail or security.",15,muted,false);return;}
        for(var group:DashboardPolicy.Group.values()){boolean first=true;for(Module m:result){if(m.group()!=group)continue;if(first){section(modules,switch(group){case INTELLIGENCE->"Intelligence";case COMMUNICATION->"Communication";case VISION->"Vision & devices";case AUTOMATION->"Automation";case PRIVACY->"Privacy & settings";});first=false;}
            button(modules,m.title()+"\n"+m.description()+"   ›",()->openModule(m),false);}}
    }
    private void chooseTheme(){String[] labels={"Follow system","Light","Dark"};new AlertDialog.Builder(this).setTitle("Appearance · clears unsent input").setSingleChoiceItems(labels,theme.ordinal(),(d,w)->{d.dismiss();var selected=DashboardPolicy.Theme.values()[w];if(selected==theme)return;if(getPreferences(MODE_PRIVATE).edit().putString("home_theme",selected.name()).commit())recreate();else notice.setText("Could not save theme.");}).setNegativeButton("Cancel",null).show();}
    private void openModule(Module m){Class<?> target=switch(m){case BRAIN->BrainActivity.class;case VOICE->VoiceActivity.class;case AGENTS->AgentActivity.class;case CONTEXT->ContextActivity.class;case SECRETARY->SecretaryActivity.class;case CALLS->CallSettingsActivity.class;case MESSAGES->MessageActivity.class;case GMAIL->GmailActivity.class;case FUSION->FusionActivity.class;case HAND->GestureActivity.class;case EYE->EyeActivity.class;case SCREEN->VisionActivity.class;case REMOTE->RemoteActivity.class;case ROUTINES->AutomationActivity.class;case MEMORY->MemoryActivity.class;case PREFERENCES->PreferencesActivity.class;case SECURITY->SecurityActivity.class;case DIAGNOSTICS->DiagnosticsActivity.class;};startActivity(new Intent(this,target));
        if(usage().getBoolean("enabled",false)){usage().edit().putInt(m.name(),Math.min(10000,usage().getInt(m.name(),0)+1)).apply();frequentModules();}
    }
    private void plan(String s){startActivity(new Intent(this,BrainActivity.class).putExtra("reviewed_voice_text",s));}
    @Override protected void onResume(){super.onResume();if(status!=null)status.setText("Action guard: "+(LocalSettings.paused(this)?"PAUSED":LocalSettings.unlocked(this)?"not paused":"device locked")+" · "+LocalSettings.language(this));if(orb!=null)orb.start();}
    @Override protected void onPause(){if(orb!=null)orb.stop();super.onPause();}
}
