package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.MessagePolicy;
import java.util.List;

public final class MessageActivity extends Activity {
    private final ReplySuggestions suggestions = new ReplySuggestions(this);
    private SharedPreferences prefs;
    private LinearLayout content, inbox;
    private TextView status;
    private Spinner modes;
    private Switch hindi;
    private AlertDialog activeDialog;
    private static final String[] MODES={"Off","Manual reply","Suggested reply","Study draft","Meeting draft","Sleep draft"};
    @Override public void onCreate(Bundle state){AppAppearance.apply(this);super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prefs=getSharedPreferences(MessageListener.PREF,MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this);content=new LinearLayout(this);content.setOrientation(LinearLayout.VERTICAL);
        int pad=(int)(24*getResources().getDisplayMetrics().density);content.setPadding(pad,pad*2,pad,pad*2);scroll.addView(content);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        label(content,"Smart Message Manager",26);status=label(content,"",15);
        label(content,"Optional notification access. Android grants broad notification visibility; this app filters locally to supported messaging notifications only. No stored message history, no upload, no background sending.",14);
        button(content,"Manage notification access",()->new AlertDialog.Builder(this).setTitle("Notification access").setMessage("Android may expose notifications from other apps. NeuroPilot ignores unsupported apps, sensitive content and groups. You can revoke access anytime in system settings.").setNegativeButton("Cancel",null).setPositiveButton("Open settings",(d,w)->{try{startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));}catch(RuntimeException e){status.setText("Settings unavailable on this phone.");}}).show());
        modes=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,MODES);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);modes.setAdapter(a);modes.setSelection(MessageListener.mode(prefs).ordinal());content.addView(modes);
        hindi=new Switch(this);hindi.setText("Hindi reply templates");hindi.setChecked(prefs.getBoolean("hindi",true));content.addView(hindi);
        button(content,"Save mode",()->{MessagePolicy.Mode m=MessagePolicy.Mode.values()[modes.getSelectedItemPosition()];Runnable save=()->{if(LocalSettings.paused(this)&&m!=MessagePolicy.Mode.OFF){status.setText("Communication guard paused. Lift it in Security Center first.");return;}prefs.edit().putString("mode",m.name()).putBoolean("hindi",hindi.isChecked()).apply();refresh();};if(m==MessagePolicy.Mode.OFF)save.run();else new AlertDialog.Builder(this).setTitle("Enable message review?").setMessage("This mode only prepares replies. Each reply requires your review and confirmation. No unattended sending.").setNegativeButton("Cancel",null).setPositiveButton("Enable",(d,w)->save.run()).show();});
        button(content,"Stop message automation",()->{prefs.edit().putString("mode","OFF").apply();modes.setSelection(0);refresh();});
        button(content,"Refresh active messages",this::refresh);
        label(content,"Supported reply-ready messages",20);inbox=new LinearLayout(this);inbox.setOrientation(LinearLayout.VERTICAL);content.addView(inbox);
        button(content,"Reset local reply counter",()->{prefs.edit().remove("dispatch_count").apply();refresh();});
        label(content,"WhatsApp, WhatsApp Business, Google Messages and Samsung Messages only, if they expose a compatible direct reply. Not a full SMS or chat inbox. Security filtering is conservative and may miss secrets or hide normal messages. Gemini can suggest wording from a fixed reply goal.",14);
    }
    private TextView label(LinearLayout parent,String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);t.setTextColor(AppAppearance.ink(this));t.setPadding(0,8,0,8);parent.addView(t);return t;}
    private void button(LinearLayout parent,String name,Runnable action){Button b=new Button(this);b.setText(name);b.setAllCaps(false);b.setOnClickListener(v->action.run());parent.addView(b);}
    @Override protected void onResume(){super.onResume();if(inbox!=null)refresh();}
    @Override protected void onPause(){suggestions.cancel();if(activeDialog!=null)activeDialog.dismiss();activeDialog=null;if(inbox!=null)inbox.removeAllViews();super.onPause();}
    @Override protected void onDestroy(){suggestions.close();super.onDestroy();}
    private void refresh(){
        inbox.removeAllViews();MessageListener s=MessageListener.current();MessagePolicy.Mode mode=MessageListener.mode(prefs);
        status.setText((LocalSettings.paused(this)?"Guard PAUSED | ":"")+"Mode: "+mode+" | Listener: "+(s==null?"not connected":"connected")+" | Reply requests: "+prefs.getInt("dispatch_count",0));
        if(android.os.Build.VERSION.SDK_INT<30){label(inbox,"Message Manager needs Android 11 or newer. Other modules are unchanged.",14);return;}
        if(LocalSettings.paused(this)||s==null||mode==MessagePolicy.Mode.OFF){label(inbox,"Enable access and save a mode first.",14);return;}
        List<MessageListener.Item> items=s.items();
        if(items.isEmpty()){label(inbox,"No supported, safe, reply-ready active notifications. Try sending a test message from another device.",14);return;}
        for(MessageListener.Item i:items){String app=i.pkg().startsWith("com.whatsapp")?"WhatsApp":"Messages";
            label(inbox,app+" · "+i.sender()+"\n"+i.text(),16);button(inbox,"Review reply",()->review(i));}
    }
    private void review(MessageListener.Item item){
        MessageListener s=MessageListener.current();if(s==null){refresh();return;}
        if(!s.items().contains(item)){refresh();return;}
        EditText e=new EditText(this);e.setSingleLine(false);e.setSaveEnabled(false);e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);e.setHint("Write your reply");
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(500)});
        e.setText(MessagePolicy.draft(MessageListener.mode(prefs),item.text(),prefs.getBoolean("hindi",true)));
        LinearLayout form = new LinearLayout(this);
        form.setOrientation(LinearLayout.VERTICAL);
        form.addView(e);
        if (com.neuropilot.core.SecretaryPolicy.risk(item.text()) == com.neuropilot.core.SecretaryPolicy.Risk.NORMAL)
            button(form,"Suggest with Gemini",()->suggestions.open(e,item.pkg().startsWith("com.whatsapp") ?
                    com.neuropilot.core.SecretaryPolicy.Channel.WHATSAPP : com.neuropilot.core.SecretaryPolicy.Channel.SMS));
        activeDialog=new AlertDialog.Builder(this).setTitle("Reply to "+item.sender()).setMessage("Check the recipient and exact text. Sender display names are not proof of identity.").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Send confirmed reply",(d,w)->{MessageListener current=MessageListener.current();String result=current==null?"Notification access disconnected.":current.reply(item,e.getText().toString().trim());refresh();status.setText(result);}).create();
        activeDialog.show();if(activeDialog.getWindow()!=null)activeDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
}
