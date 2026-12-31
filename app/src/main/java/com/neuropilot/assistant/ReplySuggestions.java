package com.neuropilot.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.text.InputType;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import com.neuropilot.core.*;
import java.util.List;
import java.util.concurrent.*;

/** Foreground, purpose-only Gemini drafts. The host owns recipient and send/save review. */
final class ReplySuggestions {
    private final Activity host;
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
            new SynchronousQueue<>(),Executors.defaultThreadFactory());
    private AlertDialog dialog;
    private long generation;

    ReplySuggestions(Activity host) { this.host = host; }
    void cancel() {
        generation++;
        if (dialog != null) dialog.dismiss();
        dialog = null;
    }
    void close() { cancel(); worker.shutdownNow(); }

    private Spinner choices(LinearLayout form,String... options) {
        Spinner s = new Spinner(host);
        s.setAdapter(new ArrayAdapter<>(host,android.R.layout.simple_spinner_dropdown_item,options));
        form.addView(s);
        return s;
    }
    void open(EditText editor, SecretaryPolicy.Channel channel) {
        cancel();
        if (!LocalSettings.actionAllowed(host) || !editor.isAttachedToWindow()) return;
        LinearLayout form = new LinearLayout(host);
        form.setOrientation(LinearLayout.VERTICAL);
        Spinner goal = choices(form,"Acknowledge receipt","Review later","Ask for details");
        Spinner language = choices(form,"English","Hindi","Urdu");
        String preferred = LocalSettings.language(host);
        language.setSelection(preferred.startsWith("hi") ? 1 : preferred.startsWith("ur") ? 2 : 0);
        EditText origin = new EditText(host);
        origin.setSingleLine(); origin.setSaveEnabled(false); origin.setHint("Private HTTPS gateway origin");
        EditText token = new EditText(host);
        token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        token.setSingleLine(); token.setSaveEnabled(false); token.setHint("Private gateway token");
        token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(origin); form.addView(token);
        TextView preview = new TextView(host);
        form.addView(preview);
        long ticket = generation;
        long fence = LocalSettings.epoch();
        AlertDialog box = new AlertDialog.Builder(host).setTitle("Review Gemini draft request")
                .setMessage("Only the fixed instruction below, language and reply style go to the gateway. The token authenticates your gateway. Incoming text and recipient stay on this device.")
                .setView(form).setNegativeButton("Cancel",null).setPositiveButton("Request draft",null).create();
        dialog = box;
        var style = LocalSettings.replyStyle(host);
        Runnable update = () -> preview.setText(ReplyBrief.prompt(channel,SecretaryPolicy.Reply.values()[goal.getSelectedItemPosition()])
                + "\n" + language.getSelectedItem() + " · " + style.label);
        AdapterView.OnItemSelectedListener listener = new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent,View v,int pos,long id) { update.run(); }
            public void onNothingSelected(AdapterView<?> parent) {}
        };
        goal.setOnItemSelectedListener(listener); language.setOnItemSelectedListener(listener);
        box.setOnDismissListener(d -> { token.setText(""); if (dialog == box) { generation++; dialog = null; } });
        box.show();
        box.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        update.run();
        box.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (generation != ticket || !editor.isAttachedToWindow() || !LocalSettings.authorized(host,fence)) { cancel(); return; }
            String prompt = ReplyBrief.prompt(channel,SecretaryPolicy.Reply.values()[goal.getSelectedItemPosition()]);
            String locale = List.of("en-IN","hi-IN","ur-PK").get(language.getSelectedItemPosition());
            String url = origin.getText().toString(), key = token.getText().toString();
            box.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            goal.setEnabled(false); language.setEnabled(false); origin.setEnabled(false); token.setEnabled(false);
            preview.setText("Waiting for Gemini…");
            try {
                worker.execute(() -> {
                    String reply = null;
                    try {
                        if (LocalSettings.authorized(host,fence))
                            reply = ConversationClient.chat(url,key,prompt,List.of(),List.of("gemini"),locale,style).text();
                    } catch (Exception ignored) { /* Keep private request details out of logs. */ }
                    String result = reply;
                    host.runOnUiThread(() -> {
                        if (generation != ticket || dialog != box) return;
                        if (!editor.isAttachedToWindow() || !LocalSettings.authorized(host,fence)) { cancel(); return; }
                        if (!ReplyBrief.acceptable(result)) {
                            preview.setText("No usable draft. Close and check the gateway, or write a reply.");
                            return;
                        }
                        editor.setText(result); cancel();
                    });
                });
            } catch (RejectedExecutionException e) { preview.setText("Previous request is finishing. Close and retry."); }
        });
    }
}
