package com.neuropilot.assistant;
import android.app.Activity;
import android.os.Bundle;
import android.widget.*;
import com.neuropilot.core.IntegrationPolicy;
import com.neuropilot.core.PersonalizationPolicy;
public final class PreferencesActivity extends Activity {
 @Override public void onCreate(Bundle b){AppAppearance.apply(this);super.onCreate(b);DashboardUi ui=new DashboardUi(this);ui.hero("Your preferences","Explicit choices stored on this device only.");
  ui.section("Speech language");String[] langs={"hi-IN","en-IN","ur-PK"};Spinner lang=ui.spinner(new String[]{"Hindi","English","Urdu"});lang.setSelection(IntegrationPolicy.languageIndex(LocalSettings.language(this)));
  ui.section("Voice style");Spinner style=ui.spinner(new String[]{"Natural","Calm / slower","Bright / faster"});style.setSelection(LocalSettings.style(this));
  ui.section("AI reply personality");Spinner personality=ui.spinner(PersonalizationPolicy.labels());personality.setSelection(LocalSettings.replyStyle(this).ordinal());
  ui.text("Only the chosen preset is sent with an approved cloud conversation. Saved memories stay local.",14);
  CheckBox wake=new CheckBox(this);wake.setText("Require wake phrase after tapping Listen");wake.setChecked(LocalSettings.wake(this));ui.root.addView(wake);TextView status=ui.text("No transcripts or personal message history are saved here.",14);
  ui.button("Save preferences",()->status.setText(LocalSettings.save(this,langs[lang.getSelectedItemPosition()],style.getSelectedItemPosition(),wake.isChecked(),PersonalizationPolicy.at(personality.getSelectedItemPosition()))?"Saved. Applies next time Voice or Brain opens.":"Could not confirm saved settings."));
  ui.button("Reset preferences",()->{boolean ok=LocalSettings.clear(this);lang.setSelection(0);style.setSelection(0);personality.setSelection(0);wake.setChecked(false);status.setText(ok?"Preferences reset.":"Reset could not be confirmed.");});
 }
}
