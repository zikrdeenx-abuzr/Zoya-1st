package com.neuropilot.assistant;
import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.*;
import android.widget.*;
import android.text.InputType;
import com.neuropilot.core.BrainPolicy;
import com.neuropilot.core.AgentPolicy;
import com.neuropilot.core.HybridPolicy;
import java.util.*;
import java.util.concurrent.*;

public final class BrainActivity extends Activity {
    private Spinner providerRoute;
    private LinearLayout root;private EditText command,endpoint,token;private TextView status,preview;private Button next,local,cloud,voice;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();private List<String> steps=List.of();private int index,generation;private boolean busy,closed;
    @Override public void onCreate(Bundle saved){AppAppearance.apply(this);super.onCreate(saved);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView sc=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(24,32,24,32);sc.addView(root);setContentView(sc);
        if(android.os.Build.VERSION.SDK_INT>=30)sc.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        label("AI Brain · v2.3",26);button("Context intelligence (local only)",()->startActivity(new Intent(this,ContextActivity.class)));button("Open personal memory (local only)",()->startActivity(new Intent(this,MemoryActivity.class)));label("Local planning first. Every step needs your approval. Nothing runs in the background.",15);
        command=field("camera kholo aur volume kam karo",false);voice=button("Speak command",this::speech);local=button("Create offline plan",this::localPlan);
        label("Optional cloud planning · only the typed command is sent. Never enter private data.",15);
        endpoint=field("https://your-private-gateway.example",false);token=field("Gateway access token (session only)",true);
        label("Routing · Auto tries a complete offline plan first. Cloud always needs review.",15);
        providerRoute=new Spinner(this);providerRoute.setSaveEnabled(false);
        ArrayAdapter<String> choices=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,HybridPolicy.labels());
        choices.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);providerRoute.setAdapter(choices);root.addView(providerRoute);
        cloud=button("Choose route / review plan",this::cloudRequest);status=label("Ready",16);preview=label("No plan",16);next=button("Review next step",this::review);button("Discard plan / stop",()->reset("Plan discarded. Previously dispatched actions are not undone."));
        button("Clear cloud credentials",()->{endpoint.setText("");token.setText("");reset("Credentials cleared.");});refresh();
        String spoken=getIntent().getStringExtra("reviewed_voice_text");
        if(BrainPolicy.validInput(spoken)) command.setText(spoken);
        command.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){reset("Command changed. Create a new plan.");}public void afterTextChanged(android.text.Editable e){}});
    }
    private TextView label(String s,int z){TextView t=new TextView(this);t.setText(s);t.setTextSize(z);t.setPadding(0,12,0,12);root.addView(t);return t;}
    private EditText field(String hint,boolean secret){EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setSaveEnabled(false);if(secret){e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);}root.addView(e);return e;}
    private Button button(String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());root.addView(b);return b;}
    private void refresh(){local.setEnabled(!busy);cloud.setEnabled(!busy);providerRoute.setEnabled(!busy);voice.setEnabled(!busy);next.setEnabled(!busy&&index<steps.size());StringBuilder b=new StringBuilder();for(int i=0;i<steps.size();i++)b.append(i<index?"Dispatched: ":i==index?"Next: ":"Pending: ").append(AgentPolicy.owner(steps.get(i)).map(a->a.label+" Agent · ").orElse("Unrouted · ")).append(steps.get(i)).append('\n');preview.setText(b.length()==0?"No plan":b.toString());}
    private void reset(String s){generation++;busy=false;steps=List.of();index=0;status.setText(s);refresh();}
    private void install(List<String> p,String source){List<AgentPolicy.Task> routed=source.equals("Cloud")?AgentPolicy.cloud(p):AgentPolicy.route(p);steps=routed.isEmpty()?List.of():List.copyOf(p);index=0;busy=false;status.setText(steps.isEmpty()?"No safe supported plan. Try simpler instructions.":source+" plan ready. Review each step.");refresh();}
    private void localPlan(){reset("Planning locally…");install(BrainPolicy.localPlan(command.getText().toString()),"Offline");}
    private void cloudRequest(){String text=command.getText().toString(),url=endpoint.getText().toString(),secret=token.getText().toString();reset("Cloud request not sent yet.");HybridPolicy.Decision decision=HybridPolicy.plan(text,HybridPolicy.modeAt(providerRoute.getSelectedItemPosition()));
        if(decision.destination()==HybridPolicy.Destination.LOCAL){install(decision.steps(),"Offline (auto)");return;}
        if(decision.destination()!=HybridPolicy.Destination.CLOUD_REVIEW||url.trim().isEmpty()||secret.trim().isEmpty()){status.setText("Blocked or missing gateway setup. Try offline planning.");return;}
        List<String> route=decision.providers();
        long fence=LocalSettings.epoch();int g=generation;new AlertDialog.Builder(this).setTitle("Approve cloud provider route?").setMessage(text+"\n\nGateway: "+url+"\nProviders (in order): "+String.join(" → ",route)+"\nThe same command may be sent to both selected services and incur charges if fallback occurs. No inbox, contacts or history are included. Do not send private data.").setNegativeButton("Cancel",null).setPositiveButton("Send command",(d,w)->{if(g!=generation||closed)return;if(!LocalSettings.authorized(this,fence)){reset("Security guard blocks request.");return;}busy=true;status.setText("Requesting proposal…");refresh();worker.submit(()->{try{if(!LocalSettings.authorized(this,fence))throw new IllegalStateException();BrainClient.Proposal p=BrainClient.plan(url,secret,text,route);runOnUiThread(()->{if(!closed&&g==generation){if(!LocalSettings.authorized(this,fence)){reset("Approval expired.");return;}install(p.steps(),"Cloud");status.append("\nProvider: "+p.provider());}});}catch(Exception e){runOnUiThread(()->{if(!closed&&g==generation)reset("Cloud request failed. Check gateway settings or use offline planning.");});}});}).show();}
    private void review(){if(busy||index>=steps.size())return;String step=steps.get(index);int g=generation,at=index;
        new AlertDialog.Builder(this).setTitle("Run this step?").setMessage(step+"\nOnly this step will be dispatched. External apps may ask for further confirmation.").setNegativeButton("Cancel",null).setPositiveButton("Run step",(d,w)->{if(closed||g!=generation||index!=at||isFinishing())return;if(BrainActions.dispatch(this,step)){index++;status.setText(index==steps.size()?"All steps dispatched; completion in other apps is not verified.":"Step dispatched. Return here to review the next step.");refresh();}else reset("Action unavailable. Remaining plan stopped.");}).show();}
    private void speech(){try{startActivityForResult(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,LocalSettings.language(this)),501);}catch(RuntimeException e){status.setText("Speech service unavailable.");}}
    @Override protected void onActivityResult(int r,int c,Intent data){super.onActivityResult(r,c,data);if(r==501&&c==RESULT_OK&&data!=null){ArrayList<String> a=data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);if(a!=null&&!a.isEmpty())command.setText(a.get(0));}}
    @Override protected void onDestroy(){closed=true;generation++;worker.shutdownNow();super.onDestroy();}
}
