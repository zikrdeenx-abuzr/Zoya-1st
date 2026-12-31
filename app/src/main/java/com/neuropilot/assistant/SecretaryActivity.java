package com.neuropilot.assistant;

import android.app.*;
import android.content.Intent;
import android.os.Bundle;
import android.provider.CalendarContract;
import android.text.InputFilter;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.SecretaryPolicy;
import com.neuropilot.core.SecretaryPolicy.*;
import java.time.ZoneId;
import java.util.*;

/** User-reviewed local workbench; no network, background jobs, direct send or recipient inference. */
public final class SecretaryActivity extends Activity {
    private DashboardUi ui;
    private SecretaryStore store;
    private TextView status,draft;
    private LinearLayout rows;
    private EditText context;
    private boolean readable;
    private List<Task> tasks=List.of();
    @Override public void onCreate(Bundle b){
        AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store=new SecretaryStore(this);ui=new DashboardUi(this);
        ui.hero("Digital secretary","Private task desk · reviewed communication · calendar drafts");
        ui.text("No automatic messages, calls or emails. Tasks are encrypted locally; do not save passwords or financial secrets. Calendar drafts must be saved in your calendar app.",14);
        status=ui.text("",14);
        ui.button("Add task",()->{if(readable&&unlocked())edit(null);});
        ui.button("Refresh deadlines",this::reload);
        rows=new LinearLayout(this);rows.setOrientation(LinearLayout.VERTICAL);ui.root.addView(rows);
        ui.button("Erase all secretary tasks",()->new AlertDialog.Builder(this).setTitle("Erase all secretary tasks?").setMessage("Removes the task encryption key and local file. Personal memory and calendar events are not affected.").setNegativeButton("Cancel",null).setPositiveButton("Erase",(d,w)->{if(!unlocked())return;try{for(Task t:tasks)TaskReminder.cancel(this,t.id());store.erase();reload();}catch(Exception e){fail();}}).show());
        ui.section("Private reply suggestions");
        ui.text("Paste only a non-sensitive message. This local rule-based helper does not guarantee scam detection or send replies.",14);
        context=field("Message or email text (not saved)",1500);context.setMinLines(3);ui.root.addView(context);
        Spinner channel=ui.spinner(new String[]{"SMS","WHATSAPP","EMAIL"});
        Spinner tone=ui.spinner(new String[]{"ACKNOWLEDGE","REVIEW_LATER","CLARIFY"});
        Spinner language=ui.spinner(new String[]{"English","Hindi","Urdu"});
        draft=ui.text("",16);draft.setTextIsSelectable(true);draft.setSaveEnabled(false);
        ui.button("Check risk and prepare reply",()->{
            draft.setText("");if(!unlocked()||LocalSettings.paused(this)){draft.setText("Communication paused or device locked.");return;}
            String input=context.getText().toString();Risk risk=SecretaryPolicy.risk(input);
            String result=SecretaryPolicy.draft(Channel.values()[channel.getSelectedItemPosition()],Reply.values()[tone.getSelectedItemPosition()],new String[]{"en","hi","ur"}[language.getSelectedItemPosition()],input);
            draft.setText(result.isEmpty()?"No draft: "+risk+". Review manually.":result);
        });
        ui.button("Clear private text",this::clearText);
        ui.section("Existing reviewed communication managers");
        ui.button("Call screening settings",()->open(CallSettingsActivity.class));
        ui.button("Message review",()->open(MessageActivity.class));
        ui.button("Gmail review and drafts",()->open(GmailActivity.class));
        ui.button("Security center",()->startActivity(new Intent(this,SecurityActivity.class)));
        reload();
    }
    private boolean unlocked(){if(LocalSettings.unlocked(this))return true;status.setText("Unlock the device to continue.");return false;}
    private void open(Class<?> cls){if(unlocked()&&!LocalSettings.paused(this))startActivity(new Intent(this,cls));else status.setText("Communication is paused or device locked.");}
    private EditText field(String hint,int max){EditText e=new EditText(this);e.setHint(hint);e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});return e;}
    private void clearText(){if(context!=null)context.setText("");if(draft!=null)draft.setText("");}
    @Override protected void onPause(){clearText();super.onPause();}
    @Override protected void onResume(){super.onResume();if(rows!=null)reload();}
    private void fail(){readable=false;tasks=List.of();rows.removeAllViews();status.setText("Task storage unavailable. Retry; erase only if you accept losing your tasks.");}
    private void reload(){if(!unlocked()){readable=false;tasks=List.of();rows.removeAllViews();return;}try{tasks=SecretaryPolicy.sorted(store.read(),System.currentTimeMillis());readable=true;render();}catch(Exception e){fail();}}
    private void render(){rows.removeAllViews();long now=System.currentTimeMillis();long overdue=tasks.stream().filter(t->SecretaryPolicy.overdue(t,now)).count();status.setText(tasks.size()+" saved · "+overdue+" overdue · maximum "+SecretaryPolicy.MAX_TASKS);
        for(Task t:tasks){Button b=new Button(this);b.setAllCaps(false);b.setText((SecretaryPolicy.overdue(t,now)?"OVERDUE · ":"")+t.state()+" · "+t.priority()+" · "+t.title()+"\n"+(t.due()==0?"No deadline":SecretaryPolicy.formatDue(t.due(),ZoneId.systemDefault())));rows.addView(b);b.setOnClickListener(v->detail(t));}}
    private void detail(Task task){if(!unlocked())return;String[] options={"Edit task",task.state()==State.OPEN?"Mark done":"Reopen","Open reviewed calendar draft","Delete task","Schedule a background reminder","Cancel reminder"};new AlertDialog.Builder(this).setTitle(task.title()).setItems(options,(d,i)->{if(!unlocked())return;switch(i){case 0->edit(task);case 1->change(task,task.state()==State.OPEN?State.DONE:State.OPEN);case 2->calendar(task);case 4->reminder(task);case 5->{try{TaskReminder.cancel(this,task.id());status.setText("Reminder cancelled.");}catch(Exception e){status.setText("Cancellation could not be confirmed.");}}case 3->new AlertDialog.Builder(this).setTitle("Delete this task?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(x,y)->{if(!unlocked())return;try{List<Task> all=store.read();current(task,all);TaskReminder.cancel(this,task.id());store.write(SecretaryPolicy.delete(all,task.id()));reload();}catch(Exception e){fail();}}).show();}}).setNegativeButton("Close",null).show();}
    private Task current(Task task,List<Task> all){return all.stream().filter(t->t.id().equals(task.id())&&t.equals(task)).findFirst().orElseThrow(()->new IllegalStateException("Task changed"));}
    private void change(Task task,State state){try{List<Task> all=store.read();TaskReminder.cancel(this,task.id());store.write(SecretaryPolicy.save(all,SecretaryPolicy.state(current(task,all),state,System.currentTimeMillis())));reload();}catch(Exception e){fail();}}
    private void edit(Task existing){
        ZoneId editZone=ZoneId.systemDefault();
        LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(ui.dp(18),ui.dp(8),ui.dp(18),ui.dp(8));
        EditText title=field("Task title",SecretaryPolicy.MAX_TITLE),note=field("Optional private note",SecretaryPolicy.MAX_NOTE),due=field("Deadline yyyy-MM-dd HH:mm (optional)",16);title.setSingleLine();note.setSingleLine();due.setSingleLine();
        Spinner p=new Spinner(this);ArrayAdapter<Priority> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,Priority.values());adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);p.setAdapter(adapter);p.setSelection(Priority.NORMAL.ordinal());
        TextView zone=new TextView(this);zone.setText("Deadline time zone · "+editZone.getId());form.addView(zone);
        form.addView(title);form.addView(note);form.addView(due);form.addView(p);
        if(existing!=null){title.setText(existing.title());note.setText(existing.note());due.setText(SecretaryPolicy.formatDue(existing.due(),editZone));p.setSelection(existing.priority().ordinal());}
        AlertDialog dlg=new AlertDialog.Builder(this).setTitle(existing==null?"New private task":"Edit task").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Save locally",null).create();
        dlg.setOnShowListener(v->dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(w->{if(!unlocked()){dlg.dismiss();return;}try{long when=SecretaryPolicy.parseDue(due.getText().toString(),editZone);Task t=new Task(existing==null?UUID.randomUUID():existing.id(),title.getText().toString(),note.getText().toString(),(Priority)p.getSelectedItem(),existing==null?State.OPEN:existing.state(),when,System.currentTimeMillis());List<Task> all=store.read();if(existing!=null){current(existing,all);TaskReminder.cancel(this,existing.id());}store.write(SecretaryPolicy.save(all,t));dlg.dismiss();reload();}catch(IllegalArgumentException|java.time.DateTimeException e){due.setError("Check title, text, date/time and task limit.");}catch(Exception e){dlg.dismiss();fail();}}));dlg.show();
    }
    private void reminder(Task task) {
        if(!LocalSettings.actionAllowed(this) || task.state()!=State.OPEN || task.due()<=System.currentTimeMillis()){
            status.setText("An open task with a future deadline is required.");return;
        }
        if(android.os.Build.VERSION.SDK_INT>=33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},270);return;
        }
        if(!TaskReminder.available(this)){status.setText("Enable task notifications in Android settings.");return;}
        CheckBox charging=new CheckBox(this);charging.setText("Wait until charging");
        ZoneId zone=ZoneId.systemDefault();
        new AlertDialog.Builder(this).setTitle("Schedule one reminder?").setMessage(task.title()+"\n"+SecretaryPolicy.formatDue(task.due(),zone)+" "+zone.getId()+"\nAndroid may deliver later. Editing the task cancels this reminder.")
            .setView(charging).setNegativeButton("Cancel",null).setPositiveButton("Schedule",(d,w)->{
                try {
                    var result=TaskReminder.schedule(this,current(task,store.read()),charging.isChecked()).getResult();
                    result.addListener(()->{if(isDestroyed()||isFinishing())return;try{result.get();status.setText("Reminder scheduled.");}
                        catch(Exception e){status.setText("Scheduling failed. Review and retry.");}},getMainExecutor());
                }catch(Exception e){status.setText("Reminder unavailable. Check task and permissions.");}
            }).show();
    }
    @Override public void onRequestPermissionsResult(int r,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(r,permissions,grants);
        if(r==270)status.setText(grants.length>0 && grants[0]==0 ? "Permission granted. Select the task and schedule to confirm." : "Permission denied. No reminder scheduled.");
    }
    private void calendar(Task task){
        if(!SecretaryPolicy.calendarAllowed(task,System.currentTimeMillis())){status.setText("Calendar draft requires a future deadline and non-sensitive title.");return;}
        new AlertDialog.Builder(this).setTitle("Share title and time with calendar app?").setMessage(task.title()+"\n"+SecretaryPolicy.formatDue(task.due(),ZoneId.systemDefault())+" "+ZoneId.systemDefault().getId()+"\n15-minute event. Private notes are not shared. Save and set reminders in your calendar app.").setNegativeButton("Cancel",null).setPositiveButton("Open calendar",(d,w)->{
            if(!LocalSettings.actionAllowed(this))return;try{Task t=current(task,store.read());if(!SecretaryPolicy.calendarAllowed(t,System.currentTimeMillis()))return;Intent i=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE,t.title()).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,t.due()).putExtra(CalendarContract.EXTRA_EVENT_END_TIME,t.due()+900000L);startActivity(i);status.setText("Calendar editor opened; event not verified as saved.");}catch(android.content.ActivityNotFoundException e){status.setText("No compatible calendar app.");}catch(Exception e){status.setText("Calendar draft unavailable. Refresh tasks.");}
        }).show();
    }
}
