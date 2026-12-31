package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;
import java.util.concurrent.*;
import org.json.JSONArray;

/** Owner-initiated, read-only fetch. Returned notes have no command or link handlers. */
final class TestCallInbox {
    private final Activity host;
    private AlertDialog dialog;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private boolean pending;
    TestCallInbox(Activity host){this.host=host;}
    void clear(){if(dialog!=null)dialog.dismiss();dialog=null;}
    void close(){clear();worker.shutdownNow();}
    void show(){
        if(pending || !LocalSettings.actionAllowed(host))return;
        clear();
        LinearLayout form=new LinearLayout(host);form.setOrientation(LinearLayout.VERTICAL);
        EditText url=new EditText(host);url.setHint("Private gateway HTTPS origin");url.setSingleLine();url.setSaveEnabled(false);
        EditText key=new EditText(host);key.setHint("Private gateway token");key.setSingleLine();key.setSaveEnabled(false);
        key.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        TextView output=new TextView(host);form.addView(url);form.addView(key);form.addView(output);
        ScrollView scroll=new ScrollView(host);scroll.addView(form);
        AlertDialog box=new AlertDialog.Builder(host).setTitle("Test caller notes").setView(scroll)
                .setNegativeButton("Close",null).setPositiveButton("Load notes",null).create();
        dialog=box;box.setOnDismissListener(d->{key.setText("");output.setText("");if(dialog==box)dialog=null;});
        box.show();box.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        box.getButton(-1).setOnClickListener(v->{
            if(pending||!LocalSettings.actionAllowed(host))return;
            long guard=LocalSettings.epoch();String origin=url.getText().toString(), token=key.getText().toString();
            key.setText("");pending=true;box.getButton(-1).setEnabled(false);output.setText("Loading private test notes…");
            worker.execute(()->{
                String result;
                try {
                    if(!LocalSettings.authorized(host,guard))throw new IllegalStateException();
                    JSONArray notes=RemoteClient.callNotes(origin,token).getJSONArray("notes");
                    if(notes.length()>20)throw new IllegalArgumentException();
                    StringBuilder text=new StringBuilder();
                    for(int i=0;i<notes.length();i++){
                        String line=notes.getString(i);if(line.length()>500)throw new IllegalArgumentException();
                        if(i>0)text.append("\n\n");
                        if(line.startsWith("Caller said: ")){
                            var risk=com.neuropilot.core.SecretaryPolicy.risk(line.substring(13));
                            if(risk==com.neuropilot.core.SecretaryPolicy.Risk.SUSPICIOUS)
                                text.append("Review carefully · possible scam cues\n");
                            if(risk==com.neuropilot.core.SecretaryPolicy.Risk.SENSITIVE){
                                text.append("Caller note hidden · potentially sensitive content");
                                continue;
                            }
                        }
                        text.append(line);
                    }
                    result=text.length()==0?"No test notes available.":text.toString();
                }catch(Exception e){result="Test inbox unavailable. Check the private gateway and test-line setup.";}
                String message=result;
                host.runOnUiThread(()->{pending=false;if(dialog!=box)return;
                    if(!LocalSettings.authorized(host,guard)){clear();return;}output.setText(message);});
            });
        });
    }
}
