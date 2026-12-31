package com.neuropilot.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.graphics.Color;
import android.widget.*;
import com.neuropilot.core.CallPolicy;
import java.util.TreeSet;

public final class CallSettingsActivity extends Activity {
    private final TestCallInbox inbox=new TestCallInbox(this);
    private LinearLayout content;
    static final String REQUEST="call_focus_request";
    private EditText instruction;
    private TextView temporaryContact;
    private String temporaryNumber="";
    private final android.os.Handler clock=new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable updateClock=new Runnable(){public void run(){refreshStatus();clock.postDelayed(this,15000);}};
    private Spinner modes;
    private EditText priority, blocked;
    private Switch reject;
    private TextView status;
    private SharedPreferences prefs;
    private static final String[] LABELS = {"Off — normal calls", "Personal — ring normally", "Study — silence non-priority", "Meeting — silence non-priority", "Sleep — silence non-priority"};
    @Override public void onCreate(Bundle state) {
        AppAppearance.apply(this);super.onCreate(state);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE);
        prefs=getSharedPreferences("call_policy_v2",MODE_PRIVATE);
        ScrollView scroll=new ScrollView(this); content=new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL); int pad=(int)(24*getResources().getDisplayMetrics().density);
        content.setPadding(pad,pad*2,pad,pad*2); scroll.addView(content); setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30) scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        label("Smart Call Manager",26); status=label("",15);
        button("Enable call screening",()->{
            RoleManager r=getSystemService(RoleManager.class);
            if(r==null||!r.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)){status.setText("Screening role not available on this phone.");return;}
            if(r.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)){refreshStatus();return;}
            new AlertDialog.Builder(this).setTitle("Call screening permission").setMessage("This may replace your existing screening app. Only calls supplied by Android can be managed.")
                .setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING),201)).show();
        });
        button("Optional: include saved contacts",()->{
            if(checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED){refreshStatus();return;}
            new AlertDialog.Builder(this).setTitle("Contacts permission").setMessage("Android may exclude saved contacts from screening without this permission. The optional number picker reads only your selected number locally. You can revoke it in system settings.")
                .setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->requestPermissions(new String[]{Manifest.permission.READ_CONTACTS},202)).show();
        });
        label("Timed call focus",21).setAccessibilityHeading(true);
        instruction=field("");instruction.setSaveEnabled(false);instruction.setSingleLine(true);
        instruction.setHint("Study mode for 30 minutes");
        String proposed=getIntent().getStringExtra(REQUEST);
        if(com.neuropilot.core.CallFocus.parse(proposed)!=null)instruction.setText(proposed);
        button("Speak a focus rule",()->startActivityForResult(new android.content.Intent(this,VoiceActivity.class).putExtra(REQUEST,true),204));
        temporaryContact=label("Extra priority caller for this session: none",14);
        button("Choose one priority phone number",()->{
            try{startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_PICK,
                    android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI),203);}
            catch(RuntimeException e){status.setText("Phone number picker unavailable.");}
        });
        button("Remove session priority caller",()->{temporaryNumber="";temporaryContact.setText("Extra priority caller: none");});
        button("Review timed rule",this::reviewFocus);
        button("End focus and restore saved mode",()->{FocusSettings.clear(prefs.edit()).apply();refreshStatus();});
        button("Read receptionist test notes",inbox::show);
        label("Saved call rules",21).setAccessibilityHeading(true);
        label("Choose mode",18); modes=new Spinner(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,LABELS);adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);modes.setAdapter(adapter);content.addView(modes);
        try { modes.setSelection(CallPolicy.Mode.valueOf(prefs.getString("mode","OFF")).ordinal()); } catch(RuntimeException e){modes.setSelection(0);}
        label("Priority numbers — always ring",18); priority=field(prefs.getString("priority",""));
        label("Blocked numbers — optional",18); blocked=field(prefs.getString("blocked",""));
        label("Enter one number per line, exactly as delivered by your phone (including country code if present). No fuzzy matching.",14);
        reject=new Switch(this);reject.setText("Reject exact blocked numbers (opt-in)");reject.setChecked(prefs.getBoolean("reject",false));content.addView(reject);
        button("Save and activate rules",this::save);
        button("Stop all call automation",()->{FocusSettings.clear(prefs.edit()).putString("mode","OFF").putBoolean("reject",false).apply();modes.setSelection(0);reject.setChecked(false);refreshStatus();});
        button("Clear saved numbers and stop",()->new AlertDialog.Builder(this).setTitle("Clear call rules?").setNegativeButton("Cancel",null).setPositiveButton("Clear",(d,w)->{prefs.edit().clear().apply();priority.setText("");blocked.setText("");reject.setChecked(false);modes.setSelection(0);refreshStatus();}).show());
        label("Study, Meeting and Sleep use the same silence policy in v0.2. Silence is not rejection. Calls missing caller identity and priority numbers are never rejected by this app. Network caller ID is not proof of identity. No automatic SMS, call audio or AI conversation.",14);
    }
    private EditText field(String value){EditText e=new EditText(this);e.setText(value);e.setHint("+919876543210");e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);e.setMinLines(2);content.addView(e);return e;}
    private TextView label(String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(AppAppearance.ink(this));content.addView(t);return t;}
    private void button(String s,Runnable action){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->action.run());content.addView(b);}
    private void save(){
        if(LocalSettings.paused(this)){status.setText("Communication guard paused. Lift it in Security Center first.");return;}
        try {
            String p=String.join("\n",new TreeSet<>(CallPolicy.numbers(priority.getText().toString())));
            String b=String.join("\n",new TreeSet<>(CallPolicy.numbers(blocked.getText().toString())));
            CallPolicy.Mode m=CallPolicy.Mode.values()[modes.getSelectedItemPosition()]; boolean r=reject.isChecked()&&m!=CallPolicy.Mode.OFF;
            Runnable persist=()->{if(LocalSettings.paused(this)){refreshStatus();return;}FocusSettings.clear(prefs.edit()).putString("priority",p).putString("blocked",b).putString("mode",m.name()).putBoolean("reject",r).apply();refreshStatus();};
            if(m!=CallPolicy.Mode.OFF) new AlertDialog.Builder(this).setTitle("Activate call rules?").setMessage("Selected mode: "+m+". Explicit blocked-number rejection: "+r+". Important calls may be silenced if their number is not an exact priority match. Priority wins over block list.")
                .setNegativeButton("Cancel",null).setPositiveButton("Activate",(d,w)->persist.run()).show();
            else persist.run();
        } catch(IllegalArgumentException e){status.setText("Invalid number. Use 7–15 digits, optional + and spaces. No rules saved.");}
    }
    private void reviewFocus(){
        var request=com.neuropilot.core.CallFocus.parse(instruction.getText().toString());
        if(request==null){status.setText("Try ‘Study mode for 30 minutes’ or ‘ek ghanta meeting mode lagao’. Limit: 1–720 minutes.");return;}
        RoleManager role=getSystemService(RoleManager.class);
        if(role==null||!role.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)){status.setText("Enable call screening before activation.");return;}
        String number=temporaryNumber;
        long guard=LocalSettings.epoch();
        String details=request.mode()+" · "+request.minutes()+" minutes. Saved priority numbers ring. Extra priority: "+
                (number.isEmpty()?"none":number)+". Other identified calls follow focus silence and existing explicit block rules. Hidden numbers ring. This replaces any active timer.";
        new AlertDialog.Builder(this).setTitle("Activate timed focus?").setMessage(details)
                .setNegativeButton("Cancel",null).setPositiveButton("Activate",(d,w)->{
                    if(!LocalSettings.authorized(this,guard)||!role.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                            ||!FocusSettings.start(this,prefs,request,number)){status.setText("Focus could not be activated.");return;}
                    temporaryNumber="";temporaryContact.setText("Extra priority caller: none");refreshStatus();
                }).show();
    }
    @Override protected void onResume(){super.onResume();clock.removeCallbacks(updateClock);updateClock.run();}
    @Override protected void onPause(){inbox.clear();clock.removeCallbacks(updateClock);super.onPause();}
    @Override protected void onDestroy(){inbox.close();super.onDestroy();}
    @Override protected void onActivityResult(int req,int res,android.content.Intent data){
        super.onActivityResult(req,res,data);refreshStatus();
        if(res!=RESULT_OK||data==null||!LocalSettings.actionAllowed(this))return;
        if(req==204){
            String text=data.getStringExtra(REQUEST);
            if(com.neuropilot.core.CallFocus.parse(text)!=null)instruction.setText(text);
        }else if(req==203 && data.getData()!=null){
            String column=android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER;
            try(var cursor=getContentResolver().query(data.getData(),new String[]{column},null,null,null)){
                if(cursor==null||!cursor.moveToFirst())return;
                String number=CallPolicy.number(cursor.getString(0));
                if(number.isEmpty()){status.setText("Unsupported number. Choose its full dialable form.");return;}
                temporaryNumber=number;temporaryContact.setText("Session priority: "+number);
            }catch(RuntimeException e){status.setText("Selected number unavailable.");}
        }
    }
    @Override public void onRequestPermissionsResult(int req,String[] p,int[] grants){super.onRequestPermissionsResult(req,p,grants);refreshStatus();}
    private void refreshStatus(){RoleManager r=getSystemService(RoleManager.class);boolean held=r!=null&&r.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)&&r.isRoleHeld(RoleManager.ROLE_CALL_SCREENING);
        long remaining=FocusSettings.remaining(this,prefs);
        status.setText((remaining>0?"Active focus: "+prefs.getString("focusMode","")+" · "+((remaining+59999)/60000)+" minutes left\n":"")+(LocalSettings.paused(this)?"Guard PAUSED | ":"")+"Saved mode: "+prefs.getString("mode","OFF")+" | Screening: "+(held?"enabled":"not enabled")+" | Contacts permission: "+(checkSelfPermission(Manifest.permission.READ_CONTACTS)==PackageManager.PERMISSION_GRANTED?"granted":"not granted"));}
}
