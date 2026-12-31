package com.neuropilot.assistant;
import android.app.*;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.*;
import android.text.*;
import android.view.View;
import com.neuropilot.core.MemoryPolicy;
import java.util.*;

public final class MemoryActivity extends Activity {
    private MemoryStore store;private DashboardUi ui;private EditText query;private TextView status;private LinearLayout results;
    private List<MemoryPolicy.Entry> entries=List.of();private boolean readable;
    @Override public void onCreate(Bundle b){AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);store=new MemoryStore(this);ui=new DashboardUi(this);
        ui.hero("Personal memory","Private, user-approved memories on this phone only.");
        ui.text("Only save information you choose. Do not save passwords, OTPs or payment details. Memories are notes, not executable instructions. No cloud sync or automatic capture.",14);
        Switch learn=new Switch(this);learn.setText("Learn reply style from my offline chat requests");
        var learning=getSharedPreferences("learn_style",MODE_PRIVATE);
        learn.setChecked(learning.getBoolean("allow",false));ui.root.addView(learn);
        learn.setOnCheckedChangeListener((button,on)->learning.edit().putBoolean("allow",on).apply());
        ui.text("For example, ‘I prefer short replies’ saves only the Concise style. You can change the style in Preferences.",14);
        status=ui.text("",14);ui.button("Add memory",()->{if(readable)edit(null);else status.setText("Memory unavailable. Retry or erase.");});
        query=field("Search title, note or category",500);ui.root.addView(query);ui.button("Reload / search",this::reload);
        results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);ui.root.addView(results);
        ui.button("Erase all personal memories",()->new AlertDialog.Builder(this).setTitle("Erase all memories?").setMessage("The encryption key and stored memory file will be removed. Existing voice preferences and other app settings are not affected.").setNegativeButton("Cancel",null).setPositiveButton("Erase",(d,w)->{try{store.erase();query.setText("");reload();if(readable)status.setText("Personal memory erased.");}catch(Exception e){fail();}}).show());
        reload();
    }
    private EditText field(String hint,int max){EditText e=new EditText(this);e.setHint(hint);e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(max)});return e;}
    private void fail(){readable=false;entries=List.of();results.removeAllViews();status.setText("Memory unavailable or storage operation failed. Retry. Erase only if you accept losing saved entries.");}
    private void reload(){try{entries=store.read();readable=true;show();}catch(Exception e){fail();}}
    private void show(){results.removeAllViews();List<MemoryPolicy.Entry> found=MemoryPolicy.search(entries,query.getText().toString());status.setText(found.size()+" shown / "+entries.size()+" saved (max 100)");for(MemoryPolicy.Entry e:found){Button row=new Button(this);row.setAllCaps(false);row.setText(e.kind()+" · "+e.title());row.setOnClickListener(v->view(e));results.addView(row);}}
    private void view(MemoryPolicy.Entry e){new AlertDialog.Builder(this).setTitle(e.title()).setMessage(e.kind()+"\n\n"+e.note()).setPositiveButton("Edit",(d,w)->edit(e)).setNeutralButton("Delete",(d,w)->new AlertDialog.Builder(this).setTitle("Delete this memory?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(x,y)->{try{store.write(MemoryPolicy.delete(store.read(),e.id()));reload();}catch(Exception ex){fail();}}).show()).setNegativeButton("Close",null).show();}
    private void edit(MemoryPolicy.Entry existing){LinearLayout form=new LinearLayout(this);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(24,8,24,8);Spinner kind=new Spinner(this);ArrayAdapter<MemoryPolicy.Kind> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,MemoryPolicy.Kind.values());adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);kind.setAdapter(adapter);form.addView(kind);EditText title=field("Title",MemoryPolicy.MAX_TITLE),note=field("Memory text",MemoryPolicy.MAX_NOTE);title.setSingleLine();note.setMinLines(3);form.addView(title);form.addView(note);if(existing!=null){kind.setSelection(existing.kind().ordinal());title.setText(existing.title());note.setText(existing.note());}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(existing==null?"Save a personal memory":"Edit personal memory").setView(form).setNegativeButton("Cancel",null).setPositiveButton("Save locally",null).create();dialog.setOnShowListener(d->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{try{MemoryPolicy.Entry e=new MemoryPolicy.Entry(existing==null?UUID.randomUUID():existing.id(),(MemoryPolicy.Kind)kind.getSelectedItem(),title.getText().toString(),note.getText().toString(),System.currentTimeMillis());store.write(MemoryPolicy.save(store.read(),e));dialog.dismiss();query.setText("");reload();}catch(IllegalArgumentException ex){note.setError("Enter valid title and text; maximum 100 memories.");}catch(Exception ex){dialog.dismiss();fail();}}));dialog.show();
    }
}
