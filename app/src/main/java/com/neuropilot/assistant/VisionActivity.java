package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.FusionPolicy;
import com.neuropilot.core.VisionPolicy;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Explicitly selected image only; local recognition and display, not a phone command source. */
public final class VisionActivity extends Activity {
    private static final int PICK=901;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TextView output,status;private Spinner script;private Button pick;private int epoch;private boolean closed,busy,choosing,visible,fusion;private int mode;
    @Override public void onCreate(Bundle b){AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);fusion=getIntent().getBooleanExtra(FusionActivity.MODE,false);
        DashboardUi ui=new DashboardUi(this);ui.hero("Advanced Vision","Local image and screen-text intelligence");
        ui.text("Select an image or screenshot yourself. Results are estimates, not verified facts. No image or OCR text is saved or sent to cloud AI by this module.",15);
        script=ui.spinner(fusion?new String[]{"Latin / English","Devanagari / Hindi","Combined OCR"}:new String[]{"Latin / English","Devanagari / Hindi","Combined OCR","Image labels"});
        pick=ui.button("Choose screenshot or image",this::choose);ui.button("Clear / cancel result",this::clear);
        if(!fusion)ui.button("Open live rear-camera label lab",()->{if(LocalSettings.actionAllowed(this)&&visible&&!busy&&!choosing)startActivity(new Intent(this,LiveVisionActivity.class));});
        if(!fusion){
            ui.button("Read a shared screen for 30 seconds",()->{
                if(!visible||!LocalSettings.actionAllowed(this))return;
                new AlertDialog.Builder(this).setTitle("Read screen text locally?")
                    .setMessage("Select a non-sensitive app in the system chooser where available. The most recent filtered excerpt stays in memory for review. Choose Latin or Hindi OCR above.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Choose screen",(d,w)->{
                        if(!visible||!LocalSettings.actionAllowed(this))return;
                        try{startActivityForResult(getSystemService(android.media.projection.MediaProjectionManager.class).createScreenCaptureIntent(),913);}
                        catch(RuntimeException e){status.setText("Screen capture unavailable.");}
                    }).show();
            });
            ui.button("Review latest screen excerpt",()->{
                String excerpt=ScreenSession.take(this);stopService(new Intent(this,ScreenSession.class));
                output.setText(excerpt);status.setText(excerpt.isBlank()?"No eligible recent excerpt.":"Review this text before asking the local model.");
            });
            ui.button("Ask or translate with offline model",()->{
                String text=output.getText().toString();
                if(!LocalSettings.actionAllowed(this)||text.isBlank()||com.neuropilot.core.SecretaryPolicy.risk(text)!=com.neuropilot.core.SecretaryPolicy.Risk.NORMAL)return;
                startActivity(new Intent(this,LocalModelActivity.class).putExtra("excerpt",text.substring(0,Math.min(text.length(),600))));
            });
            ui.button("Stop and discard screen session",()->{stopService(new Intent(this,ScreenSession.class));ScreenSession.wipe();clear();});
        }
        status=ui.text("No image selected.",14);output=ui.text("",16);output.setSaveEnabled(false);output.setTextIsSelectable(false);
        if(fusion)ui.button("Use visible excerpt as local context",()->{if(busy||!visible||!LocalSettings.actionAllowed(this))return;String text=FusionPolicy.context(output.getText().toString());if(text.isEmpty())return;
            new AlertDialog.Builder(this).setTitle("Use this display-only context?").setMessage(text).setNegativeButton("Cancel",null).setPositiveButton("Use excerpt",(d,w)->{if(!visible||!LocalSettings.actionAllowed(this)||!text.equals(FusionPolicy.context(output.getText().toString())))return;setResult(RESULT_OK,new Intent().putExtra(FusionActivity.CONTEXT,text));clear();finish();}).show();});
    }
    @Override protected void onResume(){super.onResume();visible=true;}
    private void choose(){if(!visible||busy||choosing||!LocalSettings.actionAllowed(this)){status.setText("Vision unavailable while locked, paused or busy.");return;}clear();mode=script.getSelectedItemPosition();choosing=true;pick.setEnabled(false);
        try{startActivityForResult(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(Intent.CATEGORY_OPENABLE),PICK);}catch(RuntimeException e){choosing=false;pick.setEnabled(true);status.setText("Image picker unavailable.");}}
    @Override protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(r==913){
            if(result==RESULT_OK&&data!=null&&LocalSettings.actionAllowed(this)){
                try{startForegroundService(new Intent(this,ScreenSession.class).putExtra("grant",data).putExtra("hindi",script.getSelectedItemPosition()==1));}
                catch(RuntimeException e){status.setText("Screen session could not start.");}
            }return;
        }if(r!=PICK)return;choosing=false;pick.setEnabled(!busy);if(result!=RESULT_OK||data==null||data.getData()==null||closed||!LocalSettings.actionAllowed(this))return;
        Uri uri=data.getData();if(!"content".equals(uri.getScheme())){status.setText("Unsupported image source.");return;}int selected=mode,g=++epoch;busy=true;pick.setEnabled(false);status.setText("Analyzing image locally…");worker.execute(()->read(uri,selected,g));}
    private void read(Uri uri,int selected,int g){Bitmap bitmap=null;try{
        bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(getContentResolver(),uri),(decoder,info,source)->{var size=VisionPolicy.decodeSize(info.getSize().getWidth(),info.getSize().getHeight());decoder.setTargetSize(size.width(),size.height());decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
        String text;switch(selected){case 0:text=VisionPolicy.cleanText(LocalVision.text(bitmap,false));break;case 1:text=VisionPolicy.cleanText(LocalVision.text(bitmap,true));break;case 2:text=VisionPolicy.combined(LocalVision.text(bitmap,false),LocalVision.text(bitmap,true));break;case 3:var labeler=LocalVision.newLabeler();try{text=LocalVision.labels(labeler,bitmap);}finally{labeler.close();}break;default:throw new IllegalArgumentException("Unknown mode");}
        finish(g,text,null);
    }catch(Exception|LinkageError e){finish(g,"","Analysis failed. Check image size and model compatibility.");}finally{if(bitmap!=null)bitmap.recycle();}}
    private void finish(int g,String text,String error){runOnUiThread(()->{if(closed)return;busy=false;pick.setEnabled(!choosing);if(g!=epoch||!visible||!LocalSettings.actionAllowed(this))return;output.setText(text);status.setText(error!=null?error:text.isEmpty()?"No confident result found.":"Local preview only. Verify recognition errors.");});}
    private void clear(){epoch++;pick.setEnabled(!busy&&!choosing);output.setText("");status.setText("Cleared. No image or text retained by this screen.");}
    @Override protected void onPause(){visible=false;if(output!=null)clear();super.onPause();}
    @Override protected void onDestroy(){closed=true;epoch++;worker.shutdown();super.onDestroy();}
}
