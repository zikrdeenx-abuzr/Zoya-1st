from pathlib import Path
import xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
app=root/'app/src/main'
ns='{http://schemas.android.com/apk/res/android}'
manifest=ET.parse(app/'AndroidManifest.xml').getroot()
activity={e.get(ns+'name'):e for e in manifest.findall('application/activity')}
java=app/'java/com/neuropilot/assistant'
expected=['MainActivity','BrainActivity','VoiceActivity','CallSettingsActivity','MessageActivity','GmailActivity','GestureActivity','EyeActivity','RemoteActivity','PreferencesActivity','SecurityActivity','VisionActivity','MemoryActivity','ContextActivity','AgentActivity','FusionActivity','SecretaryActivity','AutomationActivity','DiagnosticsActivity']
for name in expected:
    assert (java/(name+'.java')).is_file(), name
    assert '.'+name in activity, name
    assert activity['.'+name].get(ns+'exported')==('true' if name=='MainActivity' else 'false'), name
    if name!='MainActivity': assert name+'.class' in (java/'MainActivity.java').read_text(), name
assert manifest.find('application').get(ns+'allowBackup')=='false'
assert manifest.find('application').get(ns+'usesCleartextTraffic')=='false'
allowed={'INTERNET','ACCESS_NETWORK_STATE','MODIFY_AUDIO_SETTINGS','READ_CONTACTS','RECORD_AUDIO','CAMERA','POST_NOTIFICATIONS','USE_BIOMETRIC','FOREGROUND_SERVICE','FOREGROUND_SERVICE_MEDIA_PROJECTION','FOREGROUND_SERVICE_MICROPHONE','FOREGROUND_SERVICE_CAMERA','SYSTEM_ALERT_WINDOW','WAKE_LOCK','RECEIVE_BOOT_COMPLETED','REQUEST_IGNORE_BATTERY_OPTIMIZATIONS','VIBRATE','ANSWER_PHONE_CALLS','READ_PHONE_STATE','ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION','FOREGROUND_SERVICE_LOCATION','CALL_PHONE','SEND_SMS','READ_CALENDAR','WRITE_CALENDAR','TRANSMIT_IR','READ_MEDIA_AUDIO','READ_MEDIA_IMAGES','READ_MEDIA_VIDEO','READ_EXTERNAL_STORAGE'}
assert {e.get(ns+'name') for e in manifest.findall('uses-permission')}=={'android.permission.'+n for n in allowed}|{'com.android.alarm.permission.SET_ALARM'}
assert 'LocalSettings.paused(this)' in (java/'PilotCallService.java').read_text()
assert 'LocalSettings.paused(this)' in (java/'MessageListener.java').read_text()
assert 'versionName \'17.6.0\'' in (root/'app/build.gradle').read_text()
assert 'AgentPolicy.local(' in (java/'AgentActivity.java').read_text()
assert 'BrainActions.dispatch' not in (java/'AgentActivity.java').read_text()
assert 'AgentPolicy.cloud(p)' in (java/'BrainActivity.java').read_text()
assert 'AgentPolicy.route(p)' in (java/'BrainActivity.java').read_text()
assert 'case "personal memory"' in (java/'BrainActions.java').read_text()
assert 'case "context intelligence"' in (java/'BrainActions.java').read_text()
print('Integration wiring static check passed (19 activity declarations, permission allowlist, guard references and version). Not Android compilation.')

assert 'BrainClient.plan(url,secret,text,route)' in (java/'BrainActivity.java').read_text()
assert 'X-Pilot-Provider' in (java/'BrainClient.java').read_text()
assert 'Approve cloud provider route?' in (java/'BrainActivity.java').read_text()
print('Hybrid route wiring static checks passed.')
voice=(java/'VoiceActivity.java').read_text()
assert 'ConversationClient.chat(url,secret,question,history,route,locale,replyStyle)' in voice
assert 'conversation.finish(t,question,r.text())' in voice
assert 'respond(r.text(),false)' in voice
assert 'Approve AI text request?' in voice
assert 'conversation.clear()' in voice
assert 'BrainActions.dispatch' not in (java/'ConversationClient.java').read_text()
print('Conversation wiring static checks passed (not Android compilation).')

fusion=(java/'FusionActivity.java').read_text()
assert 'FusionPolicy.match(proposal' in fusion and 'FusionPolicy.review(match,now())' in fusion
assert 'BrainActions.dispatch' not in fusion and 'ConversationClient' not in fusion and 'BrainClient' not in fusion
assert 'FusionActivity.COMMAND' in voice and 'if(fusion){String cmd=' in voice
for lab in ['GestureActivity','EyeActivity']:
    assert 'putExtra(FusionActivity.TILE,tile)' in (java/(lab+'.java')).read_text()
assert 'putExtra(FusionActivity.CONTEXT,text)' in (java/'VisionActivity.java').read_text()
print('Fusion result handoff static checks passed (not Android compilation).')

secretary=(java/'SecretaryActivity.java').read_text()
assert 'SecretaryPolicy.calendarAllowed' in secretary and 'Intent.ACTION_INSERT' in secretary
assert 'LocalSettings.paused(this)' in secretary and 'FLAG_SECURE' in secretary
assert 'ConversationClient' not in secretary and 'BrainClient' not in secretary and 'ACTION_SEND' not in secretary
assert 'neuropilot.secretary.tasks.v1' in (java/'SecretaryStore.java').read_text()
assert 'case "digital secretary"' in (java/'BrainActions.java').read_text()
print('Secretary static wiring passed (no Android compilation).')

automation=(java/'AutomationActivity.java').read_text()
assert 'AutomationPolicy.request(' in automation and 'store.write(review.vault())' in automation
assert 'reviewed_voice_text' in automation and 'BrainActions.dispatch' not in automation
assert 'LocalSettings.paused(this)' in automation and 'handler.removeCallbacks(refresh)' in automation
assert 'neuropilot.automation.v1' in (java/'AutomationStore.java').read_text()
print('Automation static wiring passed (no Android compilation).')

assert "LocalSettings.actionAllowed(a)" in (java/"BrainActions.java").read_text()
assert "HealthPolicy.report(s)" in (java/"DiagnosticsActivity.java").read_text()
print("Health and security wiring static checks passed.")

home=(java/'MainActivity.java').read_text()
assert 'DashboardPolicy.search(q)' in home and 'BrainActions.dispatch' not in home
assert 'orb.stop()' in home and 'ValueAnimator.areAnimatorsEnabled()' in (java/'PilotOrb.java').read_text()
assert 'PilotHomeDark' in home and 'PilotHomeLight' in home
assert 'AuditStore.record(a,' in (java/'BrainActions.java').read_text()
assert 'AuditStore.clear(this)' in (java/'SecurityActivity.java').read_text()
assert manifest.find('application').get(ns+'icon')=='@drawable/pilot_icon'
ET.parse(app/'res/drawable/pilot_icon.xml');ET.parse(app/'res/values/styles.xml')
print('Dashboard and bounded security history static wiring passed (not Android compilation).')

assert 'SpeechClient.synthesize' in voice and 'releaseCloudTrack()' in voice and 'Approve cloud voice synthesis?' in voice
print('Cloud speech wiring static checks passed (not Android compilation).')

assert 'HybridPolicy.plan(text,' in (java/'BrainActivity.java').read_text()
assert 'HybridPolicy.chat(question,' in voice
assert 'decision.providers()' in voice
print('Auto routing wiring passed (not Android compilation).')

assert 'PersonalizationPolicy.suggestions(new MemoryStore(this).read(),transcript)' in voice
assert 'Reply style: "+replyStyle.label' in voice
assert '.put("style",style.id)' in (java/'ConversationClient.java').read_text()
assert 'MemoryStore' not in (java/'ConversationClient.java').read_text()
assert 'LocalSettings.save(this,langs' in (java/'PreferencesActivity.java').read_text()
assert '.putString("reply_style",replyStyle.id).commit()' in (java/'LocalSettings.java').read_text()
print('Personalization and local-only memory wiring static checks passed (not Android compilation).')

live=(java/'LiveVisionActivity.java').read_text()
vision=(java/'VisionActivity.java').read_text()
assert activity['.LiveVisionActivity'].get(ns+'exported')=='false'
assert 'LiveVisionActivity.class' in vision and 'VisionPolicy.combined(' in vision
assert 'VisionPolicy.decodeSize(' in vision and 'LocalVision.labels(' in vision
assert 'LocalSettings.actionAllowed(this)' in vision and 'FLAG_SECURE' in vision
assert 'STRATEGY_KEEP_ONLY_LATEST' in live and 'DEFAULT_BACK_CAMERA' in live and 'VisionPolicy.frameDue(' in live
assert 'VisionPolicy.active(' in live and 'VisionPolicy.fresh(' in live and 'FLAG_SECURE' in live
for name in ['GestureActivity','EyeActivity']:
    assert 'LocalSettings.actionAllowed(this)' in (java/(name+'.java')).read_text()
for source in [vision,live,(java/'LocalVision.java').read_text()]:
    assert 'BrainActions.dispatch' not in source and 'ConversationClient' not in source and 'BrainClient' not in source
assert 'com.google.mlkit:image-labeling:17.0.9' in (root/'app/build.gradle').read_text()
print('Advanced vision wiring passed (20 activity declarations, no Android compilation).')

reply=(java/'ReplySuggestions.java').read_text()
assert 'ConversationClient.chat(url,key,prompt,List.of(),List.of("gemini"),locale,style)' in reply
assert 'generation != ticket' in reply and 'ReplyBrief.acceptable(result)' in reply
assert 'editor.setText(result)' in reply and 'editor.getText(' not in reply
for host in ['GmailActivity','MessageActivity']:
    source=(java/(host+'.java')).read_text()
    assert 'suggestions.open(' in source and 'onPause(){suggestions.cancel()' in source
assert 'a.draft(m,body)' in (java/'GmailActivity.java').read_text()
print('Reviewed draft wiring passed (source inspection only).')

for activity_file in java.glob('*Activity.java'):
    if activity_file.name!='MainActivity.java':
        assert activity_file.read_text().index('AppAppearance.apply(this)')<activity_file.read_text().index('super.onCreate')
worker=(java/'TaskReminder.java').read_text()
assert 'enqueueUniqueWork' in worker and 'SecretaryPolicy.reminderDue' in worker and 'FLAG_IMMUTABLE' in worker
assert not any(k in worker for k in ['BrainActions','ConversationClient','task.title()'])
assert 'android.intent.action.ASSIST' in (app/'AndroidManifest.xml').read_text()
assert 'VaultKey.get(ALIAS,false)' in (java/'AuditStore.java').read_text()
print('Reminder, theme, assistant entry and encrypted history wiring passed.')
