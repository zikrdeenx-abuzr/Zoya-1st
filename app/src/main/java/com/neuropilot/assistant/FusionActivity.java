package com.neuropilot.assistant;
import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.FusionPolicy;
/** Foreground, sequential sensor handoff. All actions still go through AI Brain review. */
public final class FusionActivity extends Activity {
 static final String MODE="fusion_mode", COMMAND="fusion_command", TILE="fusion_tile", CONTEXT="fusion_context";
 private static final int VOICE=1601,HAND=1602,EYE=1603,VISION=1604,LIVE_HAND=1605,LIVE_EYE=1606;
 private FusionPolicy.Proposal proposal;private FusionPolicy.Match match;private int pending;
 private TextView status,context;private EditText typed;private Button hand,eye,review,voice,enter,image;private boolean active;
 private final android.os.Handler timer=new android.os.Handler(android.os.Looper.getMainLooper());
 private final Runnable tick=new Runnable(){public void run(){if(active){refresh();timer.postDelayed(this,500);}}};
 private long now(){return SystemClock.elapsedRealtime();}
 @Override public void onCreate(Bundle b){AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);DashboardUi ui=new DashboardUi(this);ui.hero("Multimodal Fusion","Voice + hand or eye · local review");
  ui.text("Sequential prototype: propose one action, choose the same action with hand or eye/head, then review in AI Brain. For overlapping inputs use the live lab buttons below. Supported: camera, settings, volume down, volume up.",15);
  typed=new EditText(this);typed.setHint("camera kholo");typed.setSingleLine(true);typed.setSaveEnabled(false);typed.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)});ui.root.addView(typed);
  enter=ui.button("Propose typed command",()->{if(active&&pending==0){proposal=FusionPolicy.propose(typed.getText().toString(),FusionPolicy.Source.TYPED,now());match=null;refresh();}});
  voice=ui.button("Capture voice proposal",()->launch(VOICE,VoiceActivity.class));
  hand=ui.button("Corroborate with hand",()->launch(HAND,GestureActivity.class));eye=ui.button("Corroborate with eye / head",()->launch(EYE,EyeActivity.class));
  ui.button("Live voice + hand",()->launch(LIVE_HAND,GestureActivity.class));
  ui.button("Live voice + eye / head",()->launch(LIVE_EYE,EyeActivity.class));
  image=ui.button("Optional screenshot context (local OCR)",()->launch(VISION,VisionActivity.class));context=ui.text("No OCR context. Display only.",14);context.setSaveEnabled(false);
  status=ui.text("No proposal",16);status.setSaveEnabled(false);review=ui.button("Open matched action in AI Brain",this::review);
  ui.button("Stop / clear fusion session",()->{clear();typed.setText("");refresh();});refresh();
 }
 private void clear(){proposal=null;match=null;pending=0;if(context!=null)context.setText("No OCR context. Display only.");}
 private void refresh(){if(!LocalSettings.actionAllowed(this))clear();long t=now();if(proposal!=null&&!FusionPolicy.valid(proposal,t)){proposal=null;match=null;}if(match!=null&&FusionPolicy.review(match,t).isEmpty())match=null;
  boolean free=active&&pending==0&&LocalSettings.actionAllowed(this);enter.setEnabled(free);voice.setEnabled(free);image.setEnabled(free);hand.setEnabled(free&&proposal!=null);eye.setEnabled(free&&proposal!=null);review.setEnabled(free&&match!=null);
  status.setText(proposal==null?"No valid proposal. Choose one supported action.":"Proposal: "+proposal.command()+" ("+proposal.source()+")\n"+(match==null?"Select the same action in the sensor lab.":"Matched by "+match.source()+". Review within 30 seconds."));}
 private void launch(int code,Class<?> cls){if(!active||pending!=0||!LocalSettings.actionAllowed(this))return;if((code==HAND||code==EYE)&&!FusionPolicy.valid(proposal,now())){refresh();return;}
  match=null;if(code==VOICE||code==LIVE_HAND||code==LIVE_EYE)proposal=null;pending=code;try{startActivityForResult(new Intent(this,cls).putExtra(MODE,true).putExtra(LiveFusion.MODE,code==LIVE_HAND||code==LIVE_EYE),code);}catch(RuntimeException e){clear();refresh();}}
 @Override protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(r!=pending||pending==0)return;pending=0;
  if(result!=RESULT_OK||data==null||!LocalSettings.actionAllowed(this)){clear();refresh();return;}
  if(r==VOICE)proposal=FusionPolicy.propose(data.getStringExtra(COMMAND),FusionPolicy.Source.VOICE,now());
  else if(r==HAND||r==EYE){match=FusionPolicy.match(proposal,r==HAND?FusionPolicy.Source.HAND:FusionPolicy.Source.EYE,data.getIntExtra(TILE,-1),now());if(match==null)proposal=null;}
  else if(r==LIVE_HAND||r==LIVE_EYE){
   int tile=data.getIntExtra(TILE,-1);
   long at=data.getLongExtra(LiveFusion.AT,-1);
   proposal=FusionPolicy.propose(FusionPolicy.tile(tile),FusionPolicy.Source.VOICE,at);
   match=FusionPolicy.match(proposal,r==LIVE_HAND?FusionPolicy.Source.HAND:FusionPolicy.Source.EYE,tile,at);
   if(FusionPolicy.review(match,now()).isEmpty())clear();
  }
  else if(r==VISION){String text=FusionPolicy.context(data.getStringExtra(CONTEXT));context.setText(text.isEmpty()?"No OCR context.":"OCR context (untrusted, display only):\n"+text);}
  refresh();
 }
 private void review(){String command=FusionPolicy.review(match,now());if(!active||pending!=0||!LocalSettings.actionAllowed(this)||command.isEmpty()){clear();refresh();return;}clear();typed.setText("");refresh();startActivity(new Intent(this,BrainActivity.class).putExtra("reviewed_voice_text",command));}
 @Override protected void onResume(){super.onResume();active=true;if(!LocalSettings.actionAllowed(this))clear();timer.removeCallbacks(tick);tick.run();}
 @Override protected void onPause(){active=false;timer.removeCallbacks(tick);if(pending==0)clear();super.onPause();}
 @Override protected void onDestroy(){timer.removeCallbacksAndMessages(null);clear();super.onDestroy();}
}
