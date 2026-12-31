package com.neuropilot.assistant;
import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.RemotePolicy;
import org.json.JSONObject;

/** Remote requests are only proposals. No background service or unattended execution. */
public final class RemoteActivity extends Activity {
    private final Handler handler=new Handler(Looper.getMainLooper());
    private EditText endpoint,setup; private TextView status,controller,proposal;
    private Button start,check,approve,decline,stop;
    private boolean foreground,busy; private long epoch,deadline,received;
    private String origin,phone,id,action;
    private final Runnable timer=()->{if(phone!=null)end("Pairing expired.");};
    @Override public void onCreate(Bundle saved){AppAppearance.apply(this);super.onCreate(saved);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this); LinearLayout panel=new LinearLayout(this);panel.setOrientation(LinearLayout.VERTICAL);panel.setPadding(32,48,32,40);scroll.addView(panel);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.systemBars());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);return insets;});
        label(panel,"Secure Remote Control",24);
        label(panel,"Own device only. Requests require approval here. Pairing ends when you leave this screen. No screen sharing or background control.",16);
        endpoint=new EditText(this);endpoint.setHint("https://your-private-relay.example");endpoint.setSingleLine(true);endpoint.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);endpoint.setSaveEnabled(false);panel.addView(endpoint);
        setup=new EditText(this);setup.setHint("43-character relay setup key");setup.setSingleLine(true);setup.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);setup.setSaveEnabled(false);panel.addView(setup);
        start=button(panel,"Start 5-minute pairing",()->begin());
        controller=label(panel,"",16);controller.setSaveEnabled(false);controller.setTextIsSelectable(true);
        check=button(panel,"Check remote request",()->poll());
        proposal=label(panel,"No pending request",18);
        approve=button(panel,"Approve this exact action",()->resolve(true));
        decline=button(panel,"Decline",()->resolve(false));
        stop=button(panel,"Emergency disconnect",()->end("Disconnected locally. Server revocation attempted."));
        status=label(panel,"Off",15);refresh();
    }
    private TextView label(LinearLayout p,String text,int size){TextView t=new TextView(this);t.setText(text);t.setTextSize(size);p.addView(t);return t;}
    private Button button(LinearLayout p,String text,Runnable work){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->work.run());p.addView(b);return b;}
    private boolean unlocked(){KeyguardManager k=getSystemService(KeyguardManager.class);return k!=null&&LocalSettings.actionAllowed(this);}
    private boolean live(){return foreground&&unlocked()&&phone!=null&&SystemClock.elapsedRealtime()<deadline;}
    private boolean current(long e){return e==epoch&&foreground&&!isFinishing();}
    private void refresh(){if(start==null)return;start.setEnabled(foreground&&!busy&&phone==null);endpoint.setEnabled(phone==null&&!busy);setup.setEnabled(phone==null&&!busy);check.setEnabled(live()&&!busy);approve.setEnabled(live()&&!busy&&id!=null);decline.setEnabled(live()&&!busy&&id!=null);stop.setEnabled(phone!=null||busy);}
    private void clearProposal(){id=null;action=null;received=0;proposal.setText("No pending request");}
    private static void revoke(String o,String p){if(o==null||p==null)return;new Thread(()->{try{RemoteClient.request(o,p,"/remote/stop",new JSONObject());}catch(Exception ignored){}}).start();}
    private void end(String message){epoch++;String o=origin,p=phone;origin=null;phone=null;deadline=0;busy=false;handler.removeCallbacks(timer);clearProposal();controller.setText("");setup.setText("");status.setText(message);refresh();revoke(o,p);}
    private void begin(){
        if(!foreground||!unlocked()||busy||phone!=null)return;
        final String o,k=setup.getText().toString().trim();
        try{o=RemoteClient.origin(endpoint.getText().toString());if(!RemotePolicy.token(k))throw new IllegalArgumentException();}catch(Exception ex){status.setText("Enter valid HTTPS origin and setup key.");return;}
        new android.app.AlertDialog.Builder(this).setTitle("Authorize temporary pairing?").setMessage("Only use a relay you own and trust. Claim the invitation on your laptop. Compare the pairing ID on both screens. You must approve each one here.")
            .setNegativeButton("Cancel",null).setPositiveButton("Start",(d,w)->startPair(o,k)).show();
    }
    private void startPair(String o,String k){
        if(!foreground||!unlocked()||busy||phone!=null)return;
        long e=++epoch,started=SystemClock.elapsedRealtime();busy=true;setup.setText("");status.setText("Connecting…");refresh();
        new Thread(()->{try{
            JSONObject r=RemoteClient.request(o,k,"/remote/start-linked",new JSONObject());String p=r.getString("phone"),c=r.getString("invite"),label=r.getString("label");int ttl=r.getInt("ttl");
            if(!label.matches("[A-F0-9]{8}")||!RemotePolicy.token(p)||!RemotePolicy.token(c)||p.equals(c)||ttl!=300)throw new IllegalStateException();
            runOnUiThread(()->{if(!current(e)||!unlocked()||SystemClock.elapsedRealtime()>=started+300000){revoke(o,p);if(current(e))end("Pairing cancelled or expired.");return;}origin=o;phone=p;deadline=started+300000;busy=false;controller.setText("One-time invitation:\n"+c+"\nPairing ID: "+label+"\nCompare this ID on your laptop before approving.");status.setText("Paired. Check for requests manually.");handler.postDelayed(timer,Math.max(0,deadline-SystemClock.elapsedRealtime()));refresh();});
        }catch(Exception ex){runOnUiThread(()->{if(current(e)){busy=false;status.setText("Pairing failed. Check HTTPS relay and key.");refresh();}});}}).start();
    }
    private void poll(){
        if(!live()||busy)return;
        long e=epoch;String o=origin,p=phone;busy=true;clearProposal();refresh();
        new Thread(()->{try{JSONObject r=RemoteClient.request(o,p,"/remote/poll",null);JSONObject cmd=r.isNull("command")?null:r.getJSONObject("command");String i=cmd==null?null:cmd.getString("id"),a=cmd==null?null:cmd.getString("action");if(cmd!=null&&(!RemotePolicy.token(i)||!RemotePolicy.allowed(a)))throw new IllegalStateException();
            runOnUiThread(()->{if(!current(e))return;if(!live()){end("Session no longer active.");return;}busy=false;id=i;action=a;received=SystemClock.elapsedRealtime();proposal.setText(i==null?"No pending request":"Requested action: "+a);status.setText(i==null?"No request waiting.":"Review and approve or decline.");refresh();});
        }catch(Exception ex){runOnUiThread(()->{if(current(e))end("Relay unavailable or expired. Disconnected locally.");});}}).start();
    }
    private void resolve(boolean yes){
        if(!live()||busy||id==null)return;
        long age=SystemClock.elapsedRealtime()-received;
        if(!RemotePolicy.canApprove(id,action,foreground,unlocked(),age)){clearProposal();status.setText("Request too old. Check again.");refresh();return;}
        long e=epoch,at=received;String o=origin,p=phone,i=id,a=action;busy=true;clearProposal();refresh();
        new Thread(()->{try{JSONObject r=RemoteClient.request(o,p,"/remote/resolve",new JSONObject().put("id",i).put("approve",yes));String expected=yes?"approved_not_verified":"declined";if(!expected.equals(r.getString("status")))throw new IllegalStateException();
            runOnUiThread(()->{if(!current(e))return;if(!live()){end("Session stopped; no action executed.");return;}busy=false;
                if(yes&&RemotePolicy.canApprove(i,a,foreground,unlocked(),SystemClock.elapsedRealtime()-at)){boolean dispatched=BrainActions.dispatch(this,a);status.setText(dispatched?"Action requested locally; result not verified.":"Action unavailable on this phone.");}
                else status.setText(yes?"Approval expired; no action executed.":"Request declined.");refresh();});
        }catch(Exception ex){runOnUiThread(()->{if(current(e))end("Approval failed or expired. No action executed.");});}}).start();
    }
    @Override protected void onResume(){super.onResume();foreground=true;refresh();}
    @Override protected void onPause(){foreground=false;if(status!=null)end("Session ended on leaving the screen.");super.onPause();}
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);super.onDestroy();}
}
