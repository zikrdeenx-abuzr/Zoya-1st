package com.neuropilot.assistant;

import android.app.*;
import android.content.*;
import android.os.Bundle;
import android.graphics.Color;
import android.view.*;
import android.widget.*;
import com.google.android.gms.auth.api.identity.*;
import com.google.android.gms.common.api.Scope;
import com.neuropilot.core.GmailPolicy;
import java.util.*;
import java.util.concurrent.*;

public final class GmailActivity extends Activity {
    private final ReplySuggestions suggestions = new ReplySuggestions(this);
    private static final int AUTH=401;
    private static final Scope READ=new Scope("https://www.googleapis.com/auth/gmail.readonly"), COMPOSE=new Scope("https://www.googleapis.com/auth/gmail.compose");
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private LinearLayout root,list;private TextView status;private CheckBox important,unread;private Button readBtn,draftBtn,refresh,disconnect;private String accountName="";private boolean busy,requestedDraft,canDraft,closed;private GmailApi api;
    private int generation;
    @Override public void onCreate(Bundle saved){AppAppearance.apply(this);super.onCreate(saved);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView scroll=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(24,32,24,32);scroll.addView(root);setContentView(scroll);
        if(android.os.Build.VERSION.SDK_INT>=30)scroll.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        label(root,"Gmail Manager · v0.4",24);label(root,"Read emails or create reviewed drafts. Nothing is sent automatically. Email data is not sent to an AI service.",15);
        status=label(root,"Not connected",16);readBtn=button(root,"Connect · read only",()->connect(false));draftBtn=button(root,"Connect · read + draft permission",()->connect(true));
        important=new CheckBox(this);important.setText("Important only");root.addView(important);unread=new CheckBox(this);unread.setText("Unread only");root.addView(unread);
        refresh=button(root,"Load latest 10 inbox emails",this::load);disconnect=button(root,"Disconnect local session",()->clear("Disconnected. To revoke Google access, use Google Account > Third-party connections."));
        list=new LinearLayout(this);list.setOrientation(LinearLayout.VERTICAL);root.addView(list);controls();
    }
    private TextView label(LinearLayout parent,String s,int size){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(AppAppearance.ink(this));t.setPadding(0,12,0,12);parent.addView(t);return t;}
    private Button button(LinearLayout p,String s,Runnable r){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setOnClickListener(v->r.run());p.addView(b);return b;}
    private void controls(){readBtn.setEnabled(!busy);draftBtn.setEnabled(!busy);refresh.setEnabled(!busy&&api!=null);disconnect.setEnabled(api!=null&&!busy);for(int i=0;i<list.getChildCount();i++)list.getChildAt(i).setEnabled(!busy);}
    private void clear(String msg){ZoyaGmailVoiceBridge.clearSession();generation++;api=null;accountName="";canDraft=false;busy=false;list.removeAllViews();status.setText(msg);controls();}
    private void connect(boolean draft){if(busy)return;if(!LocalSettings.actionAllowed(this)){clear("Security guard blocks Gmail.");return;}clear("Authorizing with Google…");requestedDraft=draft;busy=true;controls();int g=generation;
        AuthorizationRequest req=AuthorizationRequest.builder().setOptOutIncludingGrantedScopes(true).setRequestedScopes(draft?Arrays.asList(READ,COMPOSE):Collections.singletonList(READ)).build();
        Identity.getAuthorizationClient(this).authorize(req).addOnSuccessListener(this,result->{if(closed||g!=generation)return;try{if(result.hasResolution()){PendingIntent p=result.getPendingIntent();if(p==null)throw new IllegalStateException();startIntentSenderForResult(p.getIntentSender(),AUTH,null,0,0,0);}else accept(result);}catch(Exception e){clear("Google authorization could not open.");}}).addOnFailureListener(this,e->{if(g==generation&&!closed)clear("Google OAuth fail — Google Cloud Console mein com.neuropilot.assistant ka SHA-1 aur Test User add karein.");});
    }
    @Override protected void onActivityResult(int r,int code,Intent data){super.onActivityResult(r,code,data);if(r!=AUTH||!busy||closed)return;if(code!=RESULT_OK||data==null){clear("Gmail OAuth canceled/blocked — Google Cloud Console mein is APK ka SHA-1 aur aapka Gmail Test User add hona zaroori hai.");return;}try{accept(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data));}catch(Exception e){clear("Authorization failed.");}}
    private void accept(AuthorizationResult r){if(r.getAccessToken()==null||!r.getGrantedScopes().contains(READ.getScopeUri())||(requestedDraft&&!r.getGrantedScopes().contains(COMPOSE.getScopeUri()))){clear("Required permissions not granted.");return;}api=new GmailApi(r.getAccessToken());canDraft=requestedDraft;final String tok=r.getAccessToken();run("Checking connected account…",api::account,a->{accountName=a;ZoyaGmailVoiceBridge.setSession(tok,canDraft,a);status.setText("Connected: "+a+(canDraft?" · drafts enabled · Voice Ready":" · read only · Voice Ready"));});}
    interface Job<T>{T get()throws Exception;} interface Done<T>{void show(T value);}
    private <T> void run(String msg,Job<T> job,Done<T> done){if(!LocalSettings.actionAllowed(this)){clear("Security guard blocks Gmail.");return;}busy=true;status.setText(msg);controls();long fence=LocalSettings.epoch();int g=generation;worker.submit(()->{try{if(!LocalSettings.authorized(this,fence))throw new IllegalStateException();T value=job.get();runOnUiThread(()->{if(closed||g!=generation)return;if(!LocalSettings.authorized(this,fence)){clear("Security guard blocks Gmail.");return;}busy=false;controls();done.show(value);});}catch(Exception e){runOnUiThread(()->{if(closed||g!=generation)return;clear("Gmail request failed. Reconnect and check Google API setup. If creating a draft, check Gmail Drafts before retrying.");});}});}
    private void load(){if(busy||api==null)return;GmailApi a=api;boolean im=important.isChecked(),un=unread.isChecked();list.removeAllViews();run("Loading inbox…",()->a.inbox(im,un),mails->{status.setText(accountName+" · "+mails.size()+" email(s) loaded · "+(canDraft?"drafts enabled":"read only"));for(GmailApi.Mail m:mails)button(list,(m.important()?"Important · ":"")+(m.unread()?"Unread · ":"")+m.subject()+"\n"+m.from(),()->show(m));controls();});}
    private void show(GmailApi.Mail m){if(busy||api==null)return;GmailApi a=api;run("Reading email…",()->a.read(m),body->{status.setText(accountName+" · Email loaded");LinearLayout p=new LinearLayout(this);p.setOrientation(LinearLayout.VERTICAL);p.setPadding(20,12,20,12);label(p,"Account: "+accountName+"\nFrom: "+m.from()+"\nSubject: "+m.subject()+"\n\n"+body,15);
        button(p,"Create follow-up reminder in Calendar",()->{try{startActivity(new Intent(Intent.ACTION_INSERT,android.provider.CalendarContract.Events.CONTENT_URI).putExtra(android.provider.CalendarContract.Events.TITLE,"Follow up on email"));}catch(ActivityNotFoundException|SecurityException e){status.setText("Calendar app unavailable.");}});
        boolean allowed=canDraft&&m.eligible()&&!GmailPolicy.sensitive(body)&&!body.contains("[Preview truncated]")&&!body.startsWith("[Plain text unavailable");if(!allowed)label(p,"Draft unavailable: read-only mode, sensitive content or unsupported sender/header.",14);
        EditText reply=new EditText(this);reply.setHint("Write your reply");reply.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);reply.setSaveEnabled(false);
        if(allowed){p.addView(reply);
          if(com.neuropilot.core.SecretaryPolicy.risk(body)==com.neuropilot.core.SecretaryPolicy.Risk.NORMAL &&
             com.neuropilot.core.SecretaryPolicy.risk(m.subject())==com.neuropilot.core.SecretaryPolicy.Risk.NORMAL)
              button(p,"Suggest with Gemini",()->suggestions.open(reply,com.neuropilot.core.SecretaryPolicy.Channel.EMAIL));
          else label(p,"AI suggestion unavailable. Review this message manually.",14);
          button(p,"Thank you · English",()->reply.setText(GmailPolicy.template("ack",false)));button(p,"Reply later · Hindi",()->reply.setText(GmailPolicy.template("later",true)));button(p,"Ask for details",()->reply.setText(GmailPolicy.template("clarify",false)));}
        ScrollView sc=new ScrollView(this);sc.addView(p);AlertDialog.Builder dialog=new AlertDialog.Builder(this).setTitle("Email preview").setView(sc).setNegativeButton("Close",null);
        if(allowed)dialog.setPositiveButton("Review draft",(d,w)->review(m,reply.getText().toString()));dialog.show();});}
    private void review(GmailApi.Mail m,String body){if(busy||api==null||!canDraft)return;try{GmailPolicy.rawReply(m.recipient(),m.subject(),m.messageId(),body);}catch(IllegalArgumentException e){status.setText("Draft blocked: empty, too long or sensitive content.");return;}
        GmailApi a=api;int g=generation;new AlertDialog.Builder(this).setTitle("Save Gmail draft? No email will be sent.").setMessage("Account: "+accountName+"\nTo: "+m.recipient()+"\nSubject: "+m.subject()+"\n\n"+body).setNegativeButton("Cancel",null).setPositiveButton("Save draft",(d,w)->{if(busy||api!=a||generation!=g||!canDraft)return;run("Creating draft…",()->{a.draft(m,body);return true;},ok->status.setText("Draft saved. Open Gmail Drafts to review and send manually."));}).show();}
    @Override protected void onPause(){suggestions.cancel();super.onPause();}
    @Override protected void onDestroy(){suggestions.close();closed=true;generation++;api=null;worker.shutdownNow();super.onDestroy();}
}
