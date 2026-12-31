package com.neuropilot.assistant;

import android.Manifest;
import android.app.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.*;
import android.media.audiofx.*;
import android.os.*;
import android.view.WindowManager;
import android.widget.*;
import okhttp3.*;
import okio.ByteString;
import java.io.IOException;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Foreground microphone owner. Each tap creates one bounded, non-resumable session. */
public final class LiveTalkActivity extends Activity {
    private final Handler main=new Handler(Looper.getMainLooper());
    private final OkHttpClient client=new OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
            .connectTimeout(8,TimeUnit.SECONDS).build();
    private EditText origin,token;
    private TextView status;
    private volatile Session current;
    private boolean visible;
    private final Runnable watchdog=new Runnable(){public void run(){
        Session s=current;if(s==null)return;
        if(!LocalSettings.authorized(LiveTalkActivity.this,s.guard)||SystemClock.elapsedRealtime()-s.start>=60000){
            stop("Session ended. Microphone off.");return;
        }
        main.postDelayed(this,200);
    }};
    private static final class Session {
        final long guard=LocalSettings.epoch(),start=SystemClock.elapsedRealtime();
        volatile WebSocket socket;
        final AtomicInteger sequence=new AtomicInteger();
        final ArrayBlockingQueue<Chunk> output=new ArrayBlockingQueue<>(10);
        volatile boolean started;
    }
    private record Chunk(int generation,byte[] pcm){}
    @Override public void onCreate(Bundle b){
        AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        DashboardUi ui=new DashboardUi(this);ui.hero("Live conversation","Speak naturally. Tap Stop to close the microphone.");
        origin=new EditText(this);origin.setHint("Private HTTPS gateway origin");origin.setSingleLine();origin.setSaveEnabled(false);ui.root.addView(origin);
        token=new EditText(this);token.setHint("Private gateway token");token.setSaveEnabled(false);token.setInputType(129);ui.root.addView(token);
        status=ui.text("Microphone off",16);
        ui.button("Start a one-minute conversation",this::confirm);
        ui.button("Stop microphone",()->stop("Microphone off."));
        ui.button("Open offline conversation",()->{stop("Microphone off.");startActivity(new Intent(this,LocalModelActivity.class));});
    }
    private void confirm(){
        if(!visible||current!=null||!LocalSettings.actionAllowed(this))return;
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},821);return;
        }
        new AlertDialog.Builder(this).setTitle("Share live microphone audio with Gemini?")
                .setMessage("For up to one minute your private gateway streams nearby speech to Google. Use non-sensitive audio. Provider quota may apply.")
                .setNegativeButton("Cancel",null).setPositiveButton("Start",(d,w)->begin()).show();
    }
    private void begin(){
        if(!visible||current!=null||!LocalSettings.actionAllowed(this))return;
        try{
            String url=RemoteClient.origin(origin.getText().toString());
            String key=token.getText().toString();
            if(!key.matches("[A-Za-z0-9_-]{32,128}"))throw new IllegalArgumentException();
            Request req=new Request.Builder().url(url+"v1/live").header("Authorization","Bearer "+key).build();
            Session s=new Session();current=s;status.setText("Connecting. Microphone off.");
            s.socket=client.newWebSocket(req,new WebSocketListener(){
                public void onMessage(WebSocket ws,String msg){
                    if(current!=s)return;
                    if("ready".equals(msg)&&!s.started){s.started=true;main.post(()->{
                        if(current!=s)return;
                        status.setText("Live · microphone active");
                        new Thread(()->capture(s),"live-input").start();new Thread(()->play(s),"live-output").start();
                    });}
                    else if("interrupt".equals(msg)){s.sequence.incrementAndGet();s.output.clear();}
                }
                public void onMessage(WebSocket ws,ByteString bytes){
                    if(current!=s||!s.started)return;
                    if(bytes.size()>3840||bytes.size()%2!=0||!s.output.offer(new Chunk(s.sequence.get(),bytes.toByteArray())))
                        failed(s);
                }
                public void onFailure(WebSocket ws,Throwable t,Response r){failed(s);}
                public void onClosing(WebSocket ws,int code,String reason){ws.close(1000,null);failed(s);}
            });
            watchdog.run();
        }catch(RuntimeException e){stop("Check the private HTTPS origin and token.");}
    }
    private void failed(Session s){main.post(()->{if(current==s){stop("Connection ended. Offline conversation available.");
        if(visible&&LocalSettings.actionAllowed(this)&&LocalModelActivity.installed(this))
            startActivity(new Intent(this,LocalModelActivity.class));}});}
    private void capture(Session s){
        AudioRecord record=null;NoiseSuppressor ns=null;AcousticEchoCanceler echo=null;
        try{
            int n=AudioRecord.getMinBufferSize(16000,AudioFormat.CHANNEL_IN_MONO,AudioFormat.ENCODING_PCM_16BIT);
            if(n<=0||current!=s)return;
            record=new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION,16000,AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,Math.max(n,5120));
            if(NoiseSuppressor.isAvailable()){ns=NoiseSuppressor.create(record.getAudioSessionId());if(ns!=null)ns.setEnabled(true);}
            if(AcousticEchoCanceler.isAvailable()){echo=AcousticEchoCanceler.create(record.getAudioSessionId());if(echo!=null)echo.setEnabled(true);}
            if(current!=s)return;
            record.startRecording();byte[] frame=new byte[1280];int filled=0;
            while(current==s){
                int count=record.read(frame,filled,frame.length-filled);
                if(count<=0)break;filled+=count;
                if(filled==frame.length){
                    if(current!=s||!LocalSettings.authorized(this,s.guard)||s.socket.queueSize()>12800||!s.socket.send(ByteString.of(frame)))break;
                    filled=0;
                }
            }
        }catch(RuntimeException ignored){}finally{
            if(ns!=null)ns.release();if(echo!=null)echo.release();
            if(record!=null)record.release();failed(s);
        }
    }
    private void play(Session s){
        AudioTrack track=null;
        try{
            int n=AudioTrack.getMinBufferSize(24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT);
            track=new AudioTrack(AudioManager.STREAM_MUSIC,24000,AudioFormat.CHANNEL_OUT_MONO,AudioFormat.ENCODING_PCM_16BIT,
                    Math.max(3840,n),AudioTrack.MODE_STREAM);int seen=s.sequence.get();track.play();
            while(current==s){
                Chunk chunk=s.output.poll(25,TimeUnit.MILLISECONDS);
                int gen=s.sequence.get();
                if(seen!=gen){track.pause();track.flush();track.play();seen=gen;}
                if(current==s&&chunk!=null&&gen==chunk.generation && track.write(chunk.pcm,0,chunk.pcm.length)<0)break;
            }
        }catch(Exception ignored){}finally{if(track!=null)track.release();failed(s);}
    }
    private void stop(String message){
        Session s=current;current=null;main.removeCallbacks(watchdog);
        if(s!=null){s.output.clear();if(s.socket!=null)s.socket.cancel();}
        status.setText(message);
    }
    @Override protected void onResume(){super.onResume();visible=true;}
    @Override protected void onPause(){visible=false;stop("Microphone off.");token.setText("");super.onPause();}
}
