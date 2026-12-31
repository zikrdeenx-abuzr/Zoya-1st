package com.neuropilot.assistant;
import com.neuropilot.core.HybridPolicy;
import com.neuropilot.core.PersonalizationPolicy;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.*;
import android.media.*;
import android.speech.*;
import android.speech.tts.*;
import android.view.*;
import android.widget.*;
import com.neuropilot.core.BrainPolicy;
import com.neuropilot.core.VoiceSession;
import java.util.*;
import java.util.concurrent.*;
import com.neuropilot.core.ConversationPolicy;

/** No background service, audio file storage, automatic action approval or hidden listening. */
public final class VoiceActivity extends Activity {
    private final VoiceSession session=new VoiceSession();
    private final Handler handler=new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private TextView status,heard,preview;
    private Spinner language,voiceStyle;
    private CheckBox offline,repeat,wake;
    private Button listen,review,handoff,chatButton;
    private EditText gateway,chatToken;
    private Spinner chatRoute, speechProvider, personality;
    private Button cloudSpeech;
    private AudioTrack cloudTrack;
    private String lastReply="";
    private boolean cloudPending;
    private CheckBox includeContext;
    private final ConversationPolicy.Session conversation=new ConversationPolicy.Session();
    private final ExecutorService chatWorker=Executors.newSingleThreadExecutor();
    private Future<?> chatTask;
    private boolean chatEligible;
    private SpeechRecognizer recognizer;
    private TextToSpeech tts;
    private AlertDialog approval;
    private boolean ready,active,closed,dialogOpen,fusion;
    private String transcript="";
    private static final int MIC=605;
    private static final String[] LANG={"hi-IN","en-IN","ur-PK"};

    @Override public void onCreate(Bundle saved){
        AppAppearance.apply(this);super.onCreate(saved);fusion=getIntent().getBooleanExtra(FusionActivity.MODE,false);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        ScrollView sc=new ScrollView(this);root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setPadding(24,24,24,32);sc.addView(root);setContentView(sc);
        if(Build.VERSION.SDK_INT>=30)sc.setOnApplyWindowInsetsListener((v,i)->{android.graphics.Insets b=i.getInsets(WindowInsets.Type.systemBars());v.setPadding(b.left,b.top,b.right,b.bottom);return i;});
        label("Voice Assistant · v2.3",26);label("Tap Listen. Voice commands stay on this screen. Every phone action needs a separate confirmation.",15);
        language=spinner(new String[]{"Hindi","English","Urdu"});
        voiceStyle=spinner(new String[]{"Natural voice","Calm / slower","Bright / faster"});
        language.setSelection(com.neuropilot.core.IntegrationPolicy.languageIndex(LocalSettings.language(this)));voiceStyle.setSelection(LocalSettings.style(this));
        offline=check("On-device speech only (Android 12+, language support required)",true);
        repeat=check("Repeat listening after a spoken response (maximum 5 turns)",false);
        wake=check("Require 'Hey NeuroPilot' prefix after tapping Listen",LocalSettings.wake(this));
        label("If you turn off on-device speech, the system speech provider may send audio over the network. No silent fallback. Voice output uses an installed offline TTS voice only.",14);
        if(!fusion && !getIntent().getBooleanExtra(CallSettingsActivity.REQUEST,false)){
            button("Live conversation",()->startActivity(new Intent(this,LiveTalkActivity.class)));
            button("Offline model",()->startActivity(new Intent(this,LocalModelActivity.class)));
        }
        listen=button("Listen / interrupt speech",this::startByUser);
        button("Stop / discard session",()->{stop("Stopped. Pending actions discarded.");if(fusion)finish();});
        status=label("Ready",16);heard=label("No transcript",16);preview=label("No plan",16);
        review=button("Review next action",this::reviewAction);
        handoff=button("Open transcript in AI Brain (review before cloud)",this::handoff);
        label("Optional AI conversation · transcript only, never raw audio. Review every cloud request. No phone actions from replies.",15);
        gateway=field("https://your-private-gateway.example",false);chatToken=field("Gateway token (session only)",true);
        label("Auto chat prefers Gemini; offline command planning is separate. Paid fallback requires server opt-in.",14);
        chatRoute=spinner(HybridPolicy.chatLabels());
        personality=spinner(PersonalizationPolicy.labels());personality.setSelection(LocalSettings.replyStyle(this).ordinal());
        label("Reply personality applies only to cloud text replies. Gacrux remains the default cloud voice.",14);
        button("Find relevant preferences / routines (local only)",this::localSuggestions);
        includeContext=check("Include up to two previously approved questions",false);
        chatButton=button("Review AI conversation request",this::requestChat);
        label("Optional high-quality replay of the last AI reply. Gemini free-tier eligible; ElevenLabs requires separate server opt-in. No automatic cloud fallback.",14);
        speechProvider=spinner(new String[]{"Gemini TTS","ElevenLabs (optional)"});
        cloudSpeech=button("Review high-quality voice replay",this::requestSpeech);
        button("Replay last AI reply offline",()->{if(!fusion&&active&&!dialogOpen&&!conversation.busy()&&session.state()==VoiceSession.State.IDLE&&ConversationPolicy.validReply(lastReply)&&LocalSettings.actionAllowed(this))respond(lastReply,false);});
        button("Clear conversation and credentials",()->{stop("Conversation cleared.");gateway.setText("");chatToken.setText("");});
        language.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){if(session.state()!=VoiceSession.State.IDLE||!transcript.isEmpty())stop("Language changed. Start a new session.");}public void onNothingSelected(AdapterView<?> p){}});
        offline.setOnCheckedChangeListener((b,c)->stop("Speech mode changed. Start a new session."));
        wake.setOnCheckedChangeListener((b,c)->stop("Wake phrase setting changed. Start a new session."));
        tts=new TextToSpeech(this,result->handler.post(()->{if(closed)return;ready=result==TextToSpeech.SUCCESS;if(ready)tts.setOnUtteranceProgressListener(new UtteranceProgressListener(){public void onStart(String id){} public void onDone(String id){handler.post(()->speechFinished(id,true));}public void onError(String id){handler.post(()->speechFinished(id,false));}});else status.setText("Text-to-speech unavailable. Text replies still work.");}));
        if(getIntent().getBooleanExtra(CallSettingsActivity.REQUEST,false)){
            offline.setChecked(true);offline.setEnabled(false);repeat.setChecked(false);repeat.setEnabled(false);
            label("Say Study mode for 30 minutes, or ek ghanta meeting mode lagao. Review the rule in Call Manager.",15);
        }
        if(fusion){offline.setChecked(true);offline.setEnabled(false);repeat.setChecked(false);repeat.setEnabled(false);label("Fusion capture only. Say one of: camera, settings, volume down, volume up. No action or cloud request will run here.",15);}
        refresh();
    }
    private TextView label(String s,int size){TextView v=new TextView(this);v.setText(s);v.setTextSize(size);v.setPadding(0,10,0,10);root.addView(v);return v;}
    private Button button(String text,Runnable action){Button b=new Button(this);b.setText(text);b.setAllCaps(false);b.setOnClickListener(v->action.run());root.addView(b);return b;}
    private CheckBox check(String s,boolean value){CheckBox c=new CheckBox(this);c.setText(s);c.setChecked(value);root.addView(c);return c;}
    private Spinner spinner(String[] items){Spinner s=new Spinner(this);ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,items);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);s.setAdapter(a);root.addView(s);return s;}
    private EditText field(String hint,boolean secret){EditText e=new EditText(this);e.setHint(hint);e.setSingleLine(true);e.setSaveEnabled(false);if(secret){e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);}root.addView(e);return e;}
    private String lang(){return LANG[language.getSelectedItemPosition()];}
    private String text(String hi,String en,String ur){return switch(language.getSelectedItemPosition()){case 1->en;case 2->ur;default->hi;};}
    private void refresh(){
        VoiceSession.State s=session.state();boolean idle=s==VoiceSession.State.IDLE;
        listen.setEnabled(active&&!dialogOpen&&(idle||s==VoiceSession.State.SPEAKING));
        review.setEnabled(!fusion&&active&&!dialogOpen&&!conversation.busy()&&s==VoiceSession.State.REVIEW);
        handoff.setEnabled(!fusion&&active&&!dialogOpen&&!conversation.busy()&&idle&&BrainPolicy.validInput(transcript));
        chatButton.setEnabled(!fusion&&active&&!dialogOpen&&!conversation.busy()&&idle&&chatEligible&&ConversationPolicy.allowed(transcript));
        cloudSpeech.setEnabled(!fusion&&active&&!dialogOpen&&!conversation.busy()&&idle&&!cloudPending&&ConversationPolicy.allowed(lastReply)&&ConversationPolicy.validReply(lastReply));
        StringBuilder p=new StringBuilder();List<String> steps=session.plan();for(int i=0;i<steps.size();i++)p.append(i<session.index()?"Dispatched: ":i==session.index()?"Next: ":"Pending: ").append(steps.get(i)).append('\n');
        preview.setText(p.length()==0?"No pending plan":p.toString());
    }
    private void releaseRecognizer(){SpeechRecognizer r=recognizer;recognizer=null;if(r!=null){try{r.cancel();}catch(RuntimeException ignored){}try{r.destroy();}catch(RuntimeException ignored){}}}
    private void stop(String reason){
        lastReply="";cloudPending=false;releaseCloudTrack();conversation.clear();if(chatTask!=null){chatTask.cancel(true);chatTask=null;}chatEligible=false;session.reset();releaseRecognizer();if(tts!=null)tts.stop();
        if(approval!=null){approval.dismiss();approval=null;}dialogOpen=false;transcript="";heard.setText("No transcript");status.setText(reason);refresh();
    }
    private void startByUser(){
        if(!active||dialogOpen)return;
        if(conversation.busy())stop("Cloud reply interrupted. New session.");
        if(session.state()==VoiceSession.State.SPEAKING){stop("Speech interrupted. New turn.");}
        if(session.state()!=VoiceSession.State.IDLE)return;
        if(session.turns()>=VoiceSession.MAX_TURNS)stop("New session.");
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},MIC);return;}
        if(!offline.isChecked()){
            dialogOpen=true;refresh();approval=new AlertDialog.Builder(this).setTitle("Use system speech provider?").setMessage("Audio may leave this device. Continue for this foreground session only?").setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->{dialogOpen=false;beginListen();}).create();approval.setOnDismissListener(d->{dialogOpen=false;approval=null;refresh();});approval.show();
        }else beginListen();
    }
    private void beginListen(){
        if(!active||conversation.busy()||session.state()!=VoiceSession.State.IDLE)return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){stop("Microphone permission required.");return;}
        if(session.turns()>=VoiceSession.MAX_TURNS){status.setText("Session limit reached. Tap Listen to start again.");return;}
        long t=session.listen();if(t<0)return;lastReply="";transcript="";chatEligible=false;heard.setText("Listening…");refresh();
        try{
            if(offline.isChecked()){
                if(Build.VERSION.SDK_INT<31||!SpeechRecognizer.isOnDeviceRecognitionAvailable(this)){recognitionFailed(t,"On-device recognition unavailable. Install a supported speech service or choose network-capable speech explicitly.");return;}
                recognizer=SpeechRecognizer.createOnDeviceSpeechRecognizer(this);
            }else{
                if(!SpeechRecognizer.isRecognitionAvailable(this)){recognitionFailed(t,"Speech recognition unavailable.");return;}
                recognizer=SpeechRecognizer.createSpeechRecognizer(this);
            }
            final boolean prefix=wake.isChecked();recognizer.setRecognitionListener(new RecognitionListener(){
                public void onReadyForSpeech(Bundle b){if(session.current(t,VoiceSession.State.LISTENING))status.setText("Listening · microphone active");}
                public void onBeginningOfSpeech(){} public void onRmsChanged(float db){}public void onBufferReceived(byte[] b){}public void onEndOfSpeech(){if(session.current(t,VoiceSession.State.LISTENING))status.setText("Recognizing…");}
                public void onError(int code){recognitionFailed(t,"Recognition stopped (code "+code+"). Try Listen again.");}
                public void onResults(Bundle b){if(!active||!session.current(t,VoiceSession.State.LISTENING))return;ArrayList<String> r=b==null?null:b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);receive(t,r==null||r.isEmpty()?null:r.get(0),prefix);}
                public void onPartialResults(Bundle b){}public void onEvent(int event,Bundle b){}
            });
            Intent i=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE,lang()).putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS,false);
            if(offline.isChecked())i.putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE,true);
            status.setText("Starting microphone…");recognizer.startListening(i);
            handler.postDelayed(()->recognitionFailed(t,"Listening timed out. Tap Listen to retry."),15000);
        }catch(RuntimeException e){recognitionFailed(t,"Speech service could not start.");}
    }
    private void recognitionFailed(long t,String reason){if(!session.current(t,VoiceSession.State.LISTENING))return;session.fail(t);releaseRecognizer();heard.setText("No transcript");status.setText(reason);refresh();}
    private void receive(long t,String raw,boolean prefix){
        VoiceSession.Result result=session.accept(t,raw,prefix);if(result==VoiceSession.Result.STALE)return;releaseRecognizer();
        if(result==VoiceSession.Result.STOP){stop("Voice session stopped.");if(fusion||getIntent().getBooleanExtra(CallSettingsActivity.REQUEST,false))finish();return;}
        if(fusion){String cmd=com.neuropilot.core.FusionPolicy.canonical(session.plan());if(result==VoiceSession.Result.PLAN&&!cmd.isEmpty()&&active&&LocalSettings.unlocked(this)){session.reset();setResult(RESULT_OK,new Intent().putExtra(FusionActivity.COMMAND,cmd));finish();}else{stop("Fusion needs one supported command. Try again.");}return;}
        boolean focusCapture=getIntent().getBooleanExtra(CallSettingsActivity.REQUEST,false);
        if(result!=VoiceSession.Result.WAKE_REQUIRED && offline.isChecked() && active && LocalSettings.actionAllowed(this)){
            String text=raw==null?"":raw.trim().replaceFirst("(?iu)^(?:hey neuro ?pilot)[, ]+",""); 
            if(com.neuropilot.core.CallFocus.parse(text)!=null){
                session.reset();
                if(focusCapture){setResult(RESULT_OK,new Intent().putExtra(CallSettingsActivity.REQUEST,text));finish();}
                else startActivity(new Intent(this,CallSettingsActivity.class).putExtra(CallSettingsActivity.REQUEST,text));
                return;
            }
        }
        if(focusCapture){stop("No focus rule captured. Use a supported mode and duration, including the wake phrase if enabled.");return;}
        chatEligible=result==VoiceSession.Result.CHAT||result==VoiceSession.Result.UNSUPPORTED;
        transcript=BrainPolicy.validInput(raw)?raw:"";heard.setText(transcript.isEmpty()?"No valid transcript":transcript);refresh();
        switch(result){
            case PLAN -> respond(text("Command understood. Review and confirm the action.","Command understood. Review and confirm the action.","Command understood. Review and confirm the action."),false);
            case CHAT -> respond(text("Hello. What can I do on your phone?","Hello. What can I do on your phone?","Hello. What can I do on your phone?"),true);
            case WAKE_REQUIRED -> {status.setText("Wake phrase missing. Tap Listen and say Hey NeuroPilot followed by a command.");refresh();}
            case UNSUPPORTED -> respond(text("That command is not supported yet.","That command is not supported yet.","That command is not supported yet."),false);
            default -> refresh();
        }
    }
    private void localSuggestions(){
        if(fusion||!active||dialogOpen||conversation.busy()||session.state()!=VoiceSession.State.IDLE||!LocalSettings.actionAllowed(this)||!com.neuropilot.core.ContextPolicy.validQuery(transcript))return;
        try{
            var matches=PersonalizationPolicy.suggestions(new MemoryStore(this).read(),transcript);
            StringBuilder message=new StringBuilder("Saved by you. Nothing is sent to AI or executed.\n\n");
            if(matches.isEmpty())message.append("No relevant preference or routine found.");
            for(var match:matches)message.append(match.entry().title()).append("\n").append(match.entry().note()).append("\n\n");
            dialogOpen=true;refresh();approval=new AlertDialog.Builder(this).setTitle("Private local suggestions").setMessage(message.toString()).setPositiveButton("Close",null).create();
            approval.setOnDismissListener(d->{dialogOpen=false;approval=null;refresh();});approval.show();
        }catch(Exception e){status.setText("Local preferences unavailable. Check Personal Memory.");}
    }
    private void requestChat(){
        if(fusion||!active||dialogOpen||conversation.busy()||session.state()!=VoiceSession.State.IDLE||!chatEligible||!ConversationPolicy.allowed(transcript))return;
        String question=transcript,url=gateway.getText().toString(),secret=chatToken.getText().toString(),locale=lang();
        if(url.trim().isEmpty()||!secret.matches("[A-Za-z0-9_-]{32,128}")){status.setText("Set your HTTPS gateway and session token first.");return;}
        HybridPolicy.Decision decision=HybridPolicy.chat(question,HybridPolicy.modeAt(chatRoute.getSelectedItemPosition()));if(decision.destination()!=HybridPolicy.Destination.CLOUD_REVIEW){status.setText("Invalid route or private question.");return;}List<String> route=decision.providers();List<String> history=conversation.context(includeContext.isChecked());PersonalizationPolicy.Style replyStyle=PersonalizationPolicy.at(personality.getSelectedItemPosition());long guard=session.ticket();
        dialogOpen=true;refresh();approval=new AlertDialog.Builder(this).setTitle("Approve AI text request?").setMessage("Gateway: "+url+"\nProviders: "+String.join(" → ",route)+"\nLanguage: "+locale+"\nReply style: "+replyStyle.label+"\nPrevious questions: "+(history.isEmpty()?"None":String.join(" | ",history))+"\nCurrent question: "+question+"\n\nText may leave the phone and incur charges. A privacy filter cannot detect all private data. No audio, saved memory or phone actions are included.").setNegativeButton("Cancel",null).setPositiveButton("Send text",(d,w)->{
            if(!active||!session.current(guard,VoiceSession.State.IDLE)||!question.equals(transcript)||!LocalSettings.actionAllowed(this))return;
            long t=conversation.begin();if(t<0)return;chatEligible=false;status.setText("Waiting for AI text reply… Tap Stop to discard.");refresh();
            long fence=LocalSettings.epoch();chatTask=chatWorker.submit(()->{try{if(!LocalSettings.authorized(this,fence))throw new IllegalStateException();ConversationClient.Reply r=ConversationClient.chat(url,secret,question,history,route,locale,replyStyle);handler.post(()->{
                if(!LocalSettings.authorized(this,fence)){stop("Approval expired.");return;}if(!active||closed||!session.current(guard,VoiceSession.State.IDLE)||!conversation.finish(t,question,r.text()))return;
                chatTask=null;if(!LocalSettings.actionAllowed(this)){stop("Security pause or lock; reply discarded.");return;}lastReply=r.text();respond(r.text(),false);status.append("\nAI provider: "+r.provider());
            });}catch(Exception e){handler.post(()->{if(active&&!closed&&conversation.current(t)){conversation.fail(t);chatTask=null;chatEligible=true;status.setText("AI reply unavailable. Check gateway or use offline commands.");refresh();}});}});
        }).create();approval.setOnDismissListener(d->{dialogOpen=false;approval=null;refresh();});approval.show();
    }
    private void releaseCloudTrack(){AudioTrack a=cloudTrack;cloudTrack=null;if(a!=null){try{a.stop();}catch(RuntimeException ignored){}try{a.release();}catch(RuntimeException ignored){}}}
    private void requestSpeech(){
        if(fusion||!active||dialogOpen||conversation.busy()||cloudPending||session.state()!=VoiceSession.State.IDLE||!ConversationPolicy.allowed(lastReply)||!ConversationPolicy.validReply(lastReply)||!LocalSettings.actionAllowed(this))return;
        String message=lastReply,url=gateway.getText().toString(),secret=chatToken.getText().toString(),locale=lang(),provider=speechProvider.getSelectedItemPosition()==0?"gemini":"elevenlabs";
        long guard=session.ticket();
        dialogOpen=true;refresh();approval=new AlertDialog.Builder(this).setTitle("Approve cloud voice synthesis?").setMessage("Provider: "+provider+"\nGateway: "+url+"\nExact text: "+message+"\n\nText leaves the phone. Quotas and charges may apply; Gemini free-tier data may be used to improve products. ElevenLabs free is non-commercial. No automatic provider fallback.").setNegativeButton("Cancel",null).setPositiveButton("Generate voice",(d,w)->{
            if(!active||!session.current(guard,VoiceSession.State.IDLE)||!message.equals(lastReply)||!LocalSettings.actionAllowed(this))return;
            long t=session.speak();if(t<0)return;cloudPending=true;continueAfterSpeech=false;status.setText("Generating approved speech… Tap Stop to discard.");refresh();
            long fence=LocalSettings.epoch();chatTask=chatWorker.submit(()->{try{if(!LocalSettings.authorized(this,fence))throw new IllegalStateException();byte[] pcm=SpeechClient.synthesize(url,secret,message,provider,locale);handler.post(()->{
                if(!active||closed||!session.current(t,VoiceSession.State.SPEAKING)||!cloudPending){Arrays.fill(pcm,(byte)0);return;}
                chatTask=null;cloudPending=false;
                if(!LocalSettings.authorized(this,fence)){Arrays.fill(pcm,(byte)0);stop("Security pause or lock; audio discarded.");return;}
                playCloud(t,pcm,provider);
            });}catch(Exception e){handler.post(()->{if(active&&!closed&&session.current(t,VoiceSession.State.SPEAKING)){chatTask=null;cloudPending=false;session.spoken(t);status.setText("Cloud speech unavailable. Text remains available; choose offline replay or retry explicitly.");refresh();}});}});
        }).create();approval.setOnDismissListener(d->{dialogOpen=false;approval=null;refresh();});approval.show();
    }
    private void playCloud(long ticket,byte[] pcm,String provider){
        try{
            cloudTrack=new AudioTrack.Builder().setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()).setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()).setBufferSizeInBytes(pcm.length).setTransferMode(AudioTrack.MODE_STATIC).build();
            int frames=pcm.length/2;if(cloudTrack.write(pcm,0,pcm.length)!=pcm.length)throw new IllegalStateException();cloudTrack.play();status.setText("Playing "+provider+" voice · Stop to interrupt");
            monitorCloud(ticket,frames,android.os.SystemClock.elapsedRealtime()+frames*1000L/24000+3000);
        }catch(RuntimeException e){releaseCloudTrack();session.spoken(ticket);status.setText("Cloud audio playback unavailable. Offline replay is available if installed.");refresh();}
        finally{Arrays.fill(pcm,(byte)0);}
    }
    private void monitorCloud(long t,int frames,long deadline){
        if(!active||closed||!session.current(t,VoiceSession.State.SPEAKING)||cloudTrack==null)return;
        if(!LocalSettings.actionAllowed(this)){stop("Security pause or lock; voice stopped.");return;}
        try{if(cloudTrack.getPlaybackHeadPosition()>=frames||android.os.SystemClock.elapsedRealtime()>=deadline){releaseCloudTrack();session.spoken(t);status.setText("Cloud voice playback ended.");refresh();return;}}catch(RuntimeException e){releaseCloudTrack();session.spoken(t);refresh();return;}
        handler.postDelayed(()->monitorCloud(t,frames,deadline),100);
    }
    private boolean configureVoice(){
        if(!ready||tts==null)return false;
        try{Locale desired=Locale.forLanguageTag(lang());Set<Voice> voices=tts.getVoices();if(voices==null)return false;
            Voice selected=voices.stream().filter(v->!v.isNetworkConnectionRequired()&&v.getLocale().getLanguage().equals(desired.getLanguage())&&!v.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)).sorted(Comparator.comparing((Voice v)->!v.getLocale().equals(desired)).thenComparing(Voice::getName)).findFirst().orElse(null);
            if(selected==null||tts.setVoice(selected)!=TextToSpeech.SUCCESS)return false;
            int style=voiceStyle.getSelectedItemPosition();tts.setSpeechRate(style==1?0.85f:style==2?1.1f:1f);tts.setPitch(style==1?0.92f:style==2?1.08f:1f);return true;
        }catch(RuntimeException e){return false;}
    }
    private boolean continueAfterSpeech;
    private void respond(String message,boolean mayRepeat){
        status.setText(message);continueAfterSpeech=mayRepeat;
        if(!configureVoice()){status.append("\nOffline voice unavailable; text reply only.");refresh();return;}
        long t=session.speak();if(t<0){refresh();return;}refresh();String id=Long.toString(t);
        try{if(tts.speak(message,TextToSpeech.QUEUE_FLUSH,null,id)!=TextToSpeech.SUCCESS){speechFinished(id,false);return;}}
        catch(RuntimeException e){speechFinished(id,false);return;}
        handler.postDelayed(()->{if(session.current(t,VoiceSession.State.SPEAKING)){tts.stop();speechFinished(id,false);}},20000);
    }
    private void speechFinished(String id,boolean success){
        if(!active||closed)return;long t;try{t=Long.parseLong(id);}catch(RuntimeException e){return;}
        if(!session.spoken(t))return;if(!success)status.append("\nVoice output stopped or unavailable.");refresh();
        // No automatic network microphone restart; on-device only, bounded, no pending plan.
        if(success&&continueAfterSpeech&&repeat.isChecked()&&offline.isChecked()&&session.state()==VoiceSession.State.IDLE&&session.turns()<VoiceSession.MAX_TURNS){long guard=session.ticket();handler.postDelayed(()->{if(active&&repeat.isChecked()&&offline.isChecked()&&!dialogOpen&&!conversation.busy()&&session.current(guard,VoiceSession.State.IDLE))beginListen();},350);}
    }
    private void reviewAction(){
        if(!active||dialogOpen||session.state()!=VoiceSession.State.REVIEW)return;long t=session.ticket();int step=session.index();String action=session.approved(t,step);if(action==null)return;
        dialogOpen=true;refresh();approval=new AlertDialog.Builder(this).setTitle("Confirm phone action").setMessage(action+"\n\nOnly this action will be dispatched. Calls open the dialer; messages open compose screens.").setNegativeButton("Cancel",(d,w)->stop("Plan cancelled.")).setPositiveButton("Confirm",(d,w)->{
            if(!active||session.approved(t,step)==null)return;boolean ok=BrainActions.dispatch(this,action);if(!session.complete(t,step,ok))return;
            status.setText(ok?"Action dispatched (completion not verified).":"Action unavailable. Plan stopped.");refresh();
            // Do not speak or start recognition after dispatching an external activity.
            if(ok&&(action.equals("volume up")||action.equals("volume down")))respond(text("Volume command dispatched.","Volume command dispatched.","Volume command dispatched."),session.state()==VoiceSession.State.IDLE);
        }).create();approval.setOnCancelListener(d->stop("Plan cancelled."));approval.setOnDismissListener(d->{dialogOpen=false;approval=null;refresh();});approval.show();
    }
    private void handoff(){if(!fusion&&active&&session.state()==VoiceSession.State.IDLE&&BrainPolicy.validInput(transcript))startActivity(new Intent(this,BrainActivity.class).putExtra("reviewed_voice_text",transcript));}
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){super.onRequestPermissionsResult(request,permissions,results);if(request==MIC){status.setText(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED?"Microphone allowed. Tap Listen to start.":"Microphone denied. No recording.");refresh();}}
    @Override protected void onResume(){super.onResume();active=true;refresh();}
    @Override protected void onPause(){active=false;stop("Paused. Microphone and pending voice actions stopped.");chatToken.setText("");super.onPause();}
    @Override protected void onDestroy(){closed=true;releaseCloudTrack();conversation.clear();if(chatTask!=null)chatTask.cancel(true);chatWorker.shutdownNow();handler.removeCallbacksAndMessages(null);releaseRecognizer();if(tts!=null){tts.stop();tts.shutdown();}super.onDestroy();}
}
