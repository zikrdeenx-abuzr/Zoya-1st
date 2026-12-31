(function(){
  var state = null;
  var toastTimer = null;
  var fieldsInitialized = false;

  function showToast(msg){
    var t = document.getElementById('toast');
    if(!t) return;
    t.textContent = msg;
    t.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function(){ t.classList.remove('show'); }, 3200);
  }

  function esc(s){
    return String(s || '').replace(/&/g,'&amp;').replace(/</g,'&lt;').replace(/>/g,'&gt;').replace(/"/g,'&quot;');
  }

  function render(){
    if(!state) return;
    var dot = document.getElementById('statusDot');
    var sub = document.getElementById('topSub');
    if(dot){
      dot.className = 'pulse-dot ' + (state.totalCount > 0 ? 'alert' : (state.armed ? 'armed' : ''));
    }
    if(sub){
      sub.textContent = (state.armed ? 'SLEEP GUARD ARMED ✓' : 'STANDBY') + ' · ' + (state.stealthMode ? 'Stealth Silent' : 'Loud Siren') + ' · ' + String(state.cameraMode || 'both').toUpperCase();
    }

    var av = document.getElementById('ownerAvatar');
    if(av){
      av.innerHTML = state.ownerThumb
        ? '<img class="owner-avatar" src="' + state.ownerThumb + '" alt="Owner"/>'
        : '<div class="owner-avatar">👤</div>';
    }
    var onm = document.getElementById('ownerName');
    if(onm) onm.textContent = (state.ownerName || 'Boss') + ' — Owner Face Biometric';

    var ob = document.getElementById('ownerBadge');
    if(ob){
      if(state.ownerEnrolled){
        ob.className = 'badge ok';
        ob.textContent = '✓ ENROLLED (' + (state.ownerSamples || 1) + ' sample' + ((state.ownerSamples || 1) > 1 ? 's' : '') + ')';
      } else {
        ob.className = 'badge warn';
        ob.textContent = '⚠ NOT ENROLLED YET — Enroll Photo/Camera';
      }
    }

    var armBtn = document.getElementById('btnArm');
    if(armBtn){
      armBtn.textContent = state.armed ? '🛡️ Sleep Guard ARMED (Tap to Disarm)' : '🛡️ Arm Owner-Aware Guard (4s)';
      armBtn.className = 'btn full ' + (state.armed ? 'arm-on' : 'primary');
    }

    var stBtn = document.getElementById('btnStealth');
    if(stBtn){
      stBtn.textContent = state.stealthMode ? '🤫 Mode: Stealth Silent ✓' : '🚨 Mode: Loud Siren + HUD';
    }

    ['both','front','back'].forEach(function(m){
      var el = document.getElementById('cam_' + m);
      if(el) el.classList.toggle('active', state.cameraMode === m);
    });

    // Telegram & WhatsApp chips
    var cTg = document.getElementById('chipTg');
    if(cTg){
      cTg.className = 'chip ' + (state.tgConfigured && state.tgAuto ? 'ok' : '');
      cTg.textContent = state.tgConfigured ? (state.tgAuto ? '✈️ Telegram: READY ✓' : '✈️ Telegram: Paused') : '✈️ Telegram: Not Set';
    }
    var cWa = document.getElementById('chipWa');
    if(cWa){
      var waReady = state.waCloudConfigured || (state.waContact && state.waContact.length > 0);
      cWa.className = 'chip ' + (waReady && state.waAuto ? 'ok' : '');
      cWa.textContent = state.waCloudConfigured
        ? '💬 WA Cloud: LOCKED-MODE ✓'
        : (state.waContact ? ('💬 WA: ' + state.waContact + (state.waAuto ? ' ✓' : ' (Off)')) : '💬 WhatsApp: Not Set');
    }
    var cQ = document.getElementById('chipQueue');
    if(cQ){
      if((state.waPendingQueue || 0) > 0){
        cQ.style.display = 'inline-block';
        cQ.textContent = '⏳ WA Queued: ' + state.waPendingQueue;
      } else {
        cQ.style.display = 'none';
      }
    }
    var btnWaT = document.getElementById('btnWaToggle');
    if(btnWaT) btnWaT.textContent = state.waAuto ? '💬 WA Auto: ON ✓' : '💬 WA Auto: OFF';

    if(!fieldsInitialized){
      fieldsInitialized = true;
      var iTc = document.getElementById('inpTgChat'); if(iTc && state.tgChatId) iTc.value = state.tgChatId;
      var iTt = document.getElementById('inpTgToken'); if(iTt && state.tgTokenSet) iTt.placeholder = '•••••••• (Saved — leave blank to keep)';
      var iWc = document.getElementById('inpWaContact'); if(iWc && state.waContact) iWc.value = state.waContact;
      var iWp = document.getElementById('inpWaPid'); if(iWp && state.waCloudPhoneId) iWp.value = state.waCloudPhoneId;
      var iWn = document.getElementById('inpWaNum'); if(iWn && state.waCloudTarget) iWn.value = state.waCloudTarget;
      var iWt = document.getElementById('inpWaToken'); if(iWt && state.waCloudConfigured) iWt.placeholder = '•••••••• (Saved — leave blank to keep)';
    }

    var cntEl = document.getElementById('incCount');
    if(cntEl) cntEl.textContent = 'INTRUDER EVIDENCE LOG (' + (state.totalCount || 0) + ')';

    var listEl = document.getElementById('incList');
    if(!listEl) return;
    var arr = state.incidents || [];
    if(!arr.length){
      listEl.innerHTML = '<div class="empty-box">✅ Abhi koi unauthorized touch record nahi hai.<br/>Test karne ke liye upar <b>"🧪 Test Capture + Send"</b> dabayein ya Guard Arm karke phone hilayein!</div>';
      return;
    }
    var html = '';
    for(var i=0; i<arr.length; i++){
      var inc = arr[i];
      html += '<div class="incident-card">';
      html += '<div class="inc-head"><div class="inc-time">🚨 ' + esc(inc.timeLabel) + '</div>';
      html += '<span class="badge danger">' + esc(inc.faceStatus) + ' · ' + (inc.faceMatchPct || 0) + '%</span></div>';
      html += '<div class="inc-reason">' + esc(inc.triggerReason) + '</div>';
      if(inc.tgStatus || inc.waStatus){
        html += '<div class="status-row">';
        if(inc.tgStatus) html += '<span class="chip ok">✈️ ' + esc(inc.tgStatus) + '</span>';
        if(inc.waStatus) html += '<span class="chip ok">💬 ' + esc(inc.waStatus) + '</span>';
        html += '</div>';
      }
      html += '<div class="photo-pair">';
      html += '<div class="photo-slot"><span class="cam-tag">FRONT CAM</span>'
            + (inc.frontImg ? ('<img src="' + inc.frontImg + '" alt="Front"/>') : '<div class="photo-empty">Front photo N/A</div>')
            + '</div>';
      html += '<div class="photo-slot"><span class="cam-tag">BACK CAM</span>'
            + (inc.backImg ? ('<img src="' + inc.backImg + '" alt="Back"/>') : '<div class="photo-empty">Back photo N/A</div>')
            + '</div>';
      html += '</div>';
      html += '<div class="inc-actions">';
      html += '<div class="mini-btn" onclick="window._sendIncTg(\'' + esc(inc.id) + '\')">✈️ Send TG</div>';
      html += '<div class="mini-btn" onclick="window._sendIncWa(\'' + esc(inc.id) + '\')">💬 Send WA</div>';
      if(inc.frontPath) html += '<div class="mini-btn" onclick="window._saveGal(\'' + esc(inc.frontPath) + '\')">💾 Save</div>';
      html += '<div class="mini-btn" onclick="window._delInc(\'' + esc(inc.id) + '\')">🗑️</div>';
      html += '</div></div>';
    }
    listEl.innerHTML = html;
  }

  window.refreshVault = function(){
    if(window.ZoyaVaultBridge && window.ZoyaVaultBridge.getVaultJson){
      try {
        state = JSON.parse(window.ZoyaVaultBridge.getVaultJson());
        render();
      } catch(e){}
    }
  };
  window.onVaultMessage = function(msg){
    if(msg) showToast(msg);
    window.refreshVault();
  };
  window._armToggle = function(){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.toggleGuard(); };
  window._stealthToggle = function(){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.toggleStealth(); };
  window._setCam = function(m){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.setCameraMode(m); };
  window._enrollLive = function(){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.enrollOwnerLive(); };
  window._enrollGallery = function(){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.enrollOwnerGallery(); };
  window._testCapture = function(){
    showToast('📸 Dual-Camera Capture + Telegram/WhatsApp Test chal raha hai… (4s)');
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.testCaptureNow();
  };
  window._saveTelegram = function(){
    var tok = (document.getElementById('inpTgToken') || {}).value || '';
    var cid = (document.getElementById('inpTgChat') || {}).value || '';
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.saveTelegramConfig(tok.trim(), cid.trim());
  };
  window._testTelegram = function(){
    showToast('✈️ Telegram test bhej rahi hoon…');
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.testTelegramNow();
  };
  window._saveWhatsApp = function(){
    var ct = (document.getElementById('inpWaContact') || {}).value || '';
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.saveWhatsAppContact(ct.trim());
  };
  window._toggleWaAuto = function(){
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.toggleWhatsAppAuto();
  };
  window._saveWaCloud = function(){
    var pid = (document.getElementById('inpWaPid') || {}).value || '';
    var tok = (document.getElementById('inpWaToken') || {}).value || '';
    var num = (document.getElementById('inpWaNum') || {}).value || '';
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.saveWhatsAppCloudConfig(pid.trim(), tok.trim(), num.trim());
  };
  window._sendIncTg = function(id){
    showToast('✈️ Telegram par photos bhej rahi hoon…');
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.sendIncidentTelegram(id);
  };
  window._sendIncWa = function(id){
    showToast('💬 WhatsApp par Front + Back photos bhej rahi hoon…');
    if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.sendIncidentWhatsApp(id);
  };
  window._saveGal = function(p){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.savePhotoToGallery(p); };
  window._delInc = function(id){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.deleteIncident(id); };
  window._clearAll = function(){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.clearAllIncidents(); };
  window._closeVault = function(){ if(window.ZoyaVaultBridge) window.ZoyaVaultBridge.closeVault(); };

  document.addEventListener('DOMContentLoaded', function(){ window.refreshVault(); });
})();
