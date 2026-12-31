package com.neuropilot.assistant;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.*;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.AgentPolicy;
import com.neuropilot.core.BrainPolicy;
import java.util.List;

/** Local routing preview only. Actual dispatch stays in the existing reviewed BrainActivity. */
public final class AgentActivity extends Activity {
    private EditText input; private TextView result; private Button review;
    private List<AgentPolicy.Task> plan=List.of();
    @Override public void onCreate(Bundle b){
        AppAppearance.apply(this);super.onCreate(b);getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        DashboardUi ui=new DashboardUi(this);
        ui.hero("Agent Orchestrator","Local routing · individual action approval");
        ui.text("11 specialist routes, not independent AI models. Enter up to four supported commands. No memory, email or camera data is read by the router.",14);
        input=new EditText(this);input.setHint("gmail manager and alarm 07:30");input.setSingleLine(true);input.setSaveEnabled(false);input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(BrainPolicy.MAX_INPUT)});ui.root.addView(input);
        ui.button("Create local agent plan",this::preview);
        result=ui.text("No plan",16);
        review=ui.button("Open AI Brain for individual review",()->{
            String canonical=AgentPolicy.reviewText(plan);
            if(canonical.isEmpty()||!LocalSettings.unlocked(this)){clear();return;}
            clear();startActivity(new Intent(this,BrainActivity.class).putExtra("reviewed_voice_text",canonical));
        });review.setEnabled(false);
        ui.button("Clear plan and input",()->{input.setText("");clear();});
        ui.section("Available routes");
        for(AgentPolicy.Agent a:AgentPolicy.Agent.values())ui.text(a.label+" Agent",14);
        input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){clear();}public void afterTextChanged(Editable e){}});
    }
    private void preview(){
        clear();if(!LocalSettings.unlocked(this))return;
        plan=AgentPolicy.local(input.getText().toString());
        if(plan.isEmpty()){result.setText("No supported plan. Unknown or mixed unsupported instructions are rejected.");return;}
        StringBuilder text=new StringBuilder();int n=0;
        for(AgentPolicy.Task t:plan)text.append(++n).append(". ").append(t.agent().label).append(" Agent → ").append(t.command()).append('\n');
        result.setText(text.toString());review.setEnabled(!AgentPolicy.reviewText(plan).isEmpty());
    }
    private void clear(){plan=List.of();if(result!=null)result.setText("No plan");if(review!=null)review.setEnabled(false);}
    @Override protected void onStop(){clear();if(input!=null)input.setText("");super.onStop();}
}
