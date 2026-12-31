package com.neuropilot.assistant;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.InputFilter;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.ContextPolicy;
import com.neuropilot.core.IntegrationPolicy;
import java.util.List;

/** Read-only, foreground memory retrieval. No network, no background learning or execution. */
public final class ContextActivity extends Activity {
    private final ContextPolicy.Session session=new ContextPolicy.Session();
    private MemoryStore store; private DashboardUi ui; private EditText query;
    private TextView status; private LinearLayout results;
    private Button review; private String routine="";
    @Override public void onCreate(Bundle b){
        AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        store=new MemoryStore(this);ui=new DashboardUi(this);
        ui.hero("Context intelligence","Private memory retrieval · on-device only");
        ui.text("Ask about saved preferences, routines or notes. Matches are saved text, not AI-generated facts. No memory is sent to the cloud or executed.",14);
        query=new EditText(this);query.setHint("Study / language / email");query.setSingleLine(true);query.setSaveEnabled(false);query.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(ContextPolicy.MAX_QUERY)});ui.root.addView(query);
        ui.button("Find relevant memories",()->ask(query.getText().toString()));
        ui.button("More on this topic",()->ask("same topic"));
        ui.button("Clear context",this::clear);
        status=ui.text("No active topic",14);status.setSaveEnabled(false);
        results=new LinearLayout(this);results.setOrientation(LinearLayout.VERTICAL);results.setSaveEnabled(false);ui.root.addView(results);
        review=ui.button("Review suggested routine in AI Brain",()->{String plan=IntegrationPolicy.routine(routine);if(!plan.isEmpty())startActivity(new Intent(this,BrainActivity.class).putExtra("reviewed_voice_text",plan));});review.setVisibility(View.GONE);
        ui.button("Manage saved memories",()->startActivity(new Intent(this,MemoryActivity.class)));
        query.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){invalidateResults();status.setText("Search again to review this topic.");}public void afterTextChanged(android.text.Editable e){}});
    }
    private void invalidateResults(){routine="";if(review!=null)review.setVisibility(View.GONE);if(results!=null)results.removeAllViews();}
    private void ask(String text){
        invalidateResults();try{
            ContextPolicy.Result result=session.ask(store.read(),text,SystemClock.elapsedRealtime());
            if(result.topic().isEmpty()){status.setText("No active topic. Enter a new search.");return;}
            status.setText(result.matches().isEmpty()?"No relevant saved memory. Try a different topic.":result.matches().size()+" relevant saved memories · "+(result.followUp()?"follow-up":"new topic"));
            for(ContextPolicy.Match m:result.matches()){
                var e=m.entry();ui.text(results,e.kind()+" · "+e.title(),16,ui.ink,true).setSaveEnabled(false);
                ui.text(results,"Saved by you: "+e.note(),14,ui.ink,false).setSaveEnabled(false);
            }
            routine=result.routineId();if(!routine.isEmpty()){review.setText("Review "+routine+" routine (no automatic action)");review.setVisibility(View.VISIBLE);}
        }catch(Exception ex){session.clear();status.setText("Memory unavailable. Check local storage in Personal Memory.");}
    }
    private void clear(){session.clear();query.setText("");invalidateResults();status.setText("Context cleared.");}
    @Override protected void onStop(){clear();super.onStop();}
}
