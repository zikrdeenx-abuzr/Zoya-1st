(function () {
  const MAX_LOGS = 35;
  const isNative = typeof window.NeuroPilot !== "undefined";
  let backendUrl = localStorage.getItem("neuropilot_backend_url")
    || (isNative && window.NeuroPilot.getBackendUrl ? window.NeuroPilot.getBackendUrl() : "https://192.168.1.50:8000");
  let currentJobId = null;
  let activeBlobUrl = null;
  let activeIdleSrc = localStorage.getItem("neuropilot_selected_video") || "videos/zoya_idle.mp4";
  let isCustomGalleryVideo = false;
  let currentAvatarMode = "dual";
  let hologramCtrl = null;

  const connDot = document.getElementById("connDot");
  const connText = document.getElementById("connText");
  const agentCountLabel = document.getElementById("agentCountLabel");
  const agentProgressFill = document.getElementById("agentProgressFill");
  const avatarDualStage = document.getElementById("avatarDualStage");
  const orbBtn = document.getElementById("orbBtn");
  const visualAvatarCard = document.getElementById("visualAvatarCard");
  const zoyaHologramCanvas = document.getElementById("zoyaHologramCanvas");
  const zoyaAvatarVideo = document.getElementById("zoyaAvatarVideo");
  const videoPlaceholder = document.getElementById("videoPlaceholder");
  const visualStateBadge = document.getElementById("visualStateBadge");
  const holoSlidersBar = document.getElementById("holoSlidersBar");
  const videoControlsBar = document.getElementById("videoControlsBar");
  const videoSelect = document.getElementById("videoSelect");
  const pickPhoneVideoBtn = document.getElementById("pickPhoneVideoBtn");
  const toggleVideoMuteBtn = document.getElementById("toggleVideoMuteBtn");
  const phoneVideoInput = document.getElementById("phoneVideoInput");
  const voiceWave = document.getElementById("voiceWave");
  const liveTranscript = document.getElementById("liveTranscript");
  const cmdInput = document.getElementById("cmdInput");
  const sendCmdBtn = document.getElementById("sendCmdBtn");
  const terminalLog = document.getElementById("terminalLog");
  const backendUrlInput = document.getElementById("backendUrlInput");
  const saveServerBtn = document.getElementById("saveServerBtn");
  const nicheInput = document.getElementById("nicheInput");
  const runPipelineBtn = document.getElementById("runPipelineBtn");
  const approvalMeta = document.getElementById("approvalMeta");
  const approveBtn = document.getElementById("approveBtn");
  const requestEditBtn = document.getElementById("requestEditBtn");
  const neetQuizBtn = document.getElementById("neetQuizBtn");

  backendUrlInput.value = backendUrl;

  function logLine(msg) {
    const time = new Date().toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit" });
    const row = document.createElement("div");
    row.className = "log-entry";
    row.textContent = `[${time}] ${msg}`;
    terminalLog.insertBefore(row, terminalLog.firstChild);
    while (terminalLog.childElementCount > MAX_LOGS) {
      terminalLog.removeChild(terminalLog.lastChild);
    }
  }

  function setConnectionState(online, label) {
    connDot.classList.toggle("offline", !online);
    connText.textContent = label;
  }

  function updateAgentProgress(count) {
    const clamped = Math.max(0, Math.min(30, count));
    agentCountLabel.textContent = `${clamped} / 30 AGENTS`;
    agentProgressFill.style.setProperty("--progress-scale", (clamped / 30).toFixed(3));
  }

  function markDepartment(key, statusText, summaryText) {
    const card = document.getElementById(`dept_${key}`);
    const statusEl = document.getElementById(`status_${key}`);
    const summaryEl = document.getElementById(`summary_${key}`);
    if (card) card.classList.add("active");
    if (statusEl) statusEl.textContent = statusText;
    if (summaryEl && summaryText) summaryEl.textContent = summaryText;
  }

  function resetDepartments() {
    ["trend", "rival", "script", "avatar", "edit", "publish"].forEach((k) => {
      const card = document.getElementById(`dept_${k}`);
      const statusEl = document.getElementById(`status_${k}`);
      if (card) card.classList.remove("active");
      if (statusEl) statusEl.textContent = "QUEUED";
    });
    updateAgentProgress(0);
  }

  function resumeVideoSafely() {
    if (currentAvatarMode === "video" && zoyaAvatarVideo.classList.contains("ready") && !document.hidden) {
      const p = zoyaAvatarVideo.play();
      if (p && p.catch) p.catch(() => {});
    }
  }

  function setAvatarMode(mode) {
    const valid = (mode === "orb" || mode === "hologram" || mode === "video") ? mode : "dual";
    currentAvatarMode = valid;
    avatarDualStage.classList.remove("mode-orb", "mode-hologram", "mode-video");

    if (valid === "orb") {
      avatarDualStage.classList.add("mode-orb");
      if (hologramCtrl) hologramCtrl.pause();
      zoyaAvatarVideo.pause();
      holoSlidersBar.classList.add("hidden");
      videoControlsBar.classList.add("hidden");
    } else if (valid === "video") {
      avatarDualStage.classList.add("mode-video");
      if (hologramCtrl) hologramCtrl.pause();
      zoyaHologramCanvas.classList.add("hidden");
      holoSlidersBar.classList.add("hidden");
      videoControlsBar.classList.remove("hidden");
      visualStateBadge.textContent = "VIDEO AVATAR";
      if (zoyaAvatarVideo.classList.contains("ready")) {
        videoPlaceholder.classList.add("hidden");
        resumeVideoSafely();
      } else {
        videoPlaceholder.classList.remove("hidden");
        if (!isCustomGalleryVideo) loadAvatarVideo(activeIdleSrc);
      }
    } else {
      if (valid === "hologram") avatarDualStage.classList.add("mode-hologram");
      zoyaAvatarVideo.pause();
      zoyaAvatarVideo.classList.remove("ready");
      videoPlaceholder.classList.add("hidden");
      zoyaHologramCanvas.classList.remove("hidden");
      holoSlidersBar.classList.remove("hidden");
      videoControlsBar.classList.add("hidden");
      visualStateBadge.textContent = "HOLOGRAM LIVE";
      if (hologramCtrl && !document.hidden) hologramCtrl.start();
    }

    document.querySelectorAll("[data-avatar-mode]").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.avatarMode === valid);
    });
    localStorage.setItem("neuropilot_avatar_mode", valid);
  }

  function loadAvatarVideo(src) {
    if (!src) return;
    zoyaAvatarVideo.src = src;
    zoyaAvatarVideo.load();
  }

  zoyaAvatarVideo.addEventListener("loadeddata", () => {
    if (currentAvatarMode !== "video") return;
    zoyaAvatarVideo.classList.add("ready");
    videoPlaceholder.classList.add("hidden");
    resumeVideoSafely();
  });

  zoyaAvatarVideo.addEventListener("error", () => {
    if (currentAvatarMode !== "video") return;
    zoyaAvatarVideo.classList.remove("ready");
    videoPlaceholder.classList.remove("hidden");
  });

  function populateVideoSelector(list) {
    videoSelect.innerHTML = "";
    const unique = [];
    const seen = new Set();
    (list || []).forEach((item) => {
      if (item && item.src && !seen.has(item.src)) {
        seen.add(item.src);
        unique.push(item);
      }
    });
    if (unique.length === 0) {
      unique.push({ name: "zoya_idle.mp4", label: "Phone se Video chunein", src: "" });
    }
    unique.forEach((item) => {
      const opt = document.createElement("option");
      opt.value = item.src;
      opt.textContent = item.label || item.name;
      videoSelect.appendChild(opt);
    });
    activeIdleSrc = unique[0].src;
    videoSelect.value = activeIdleSrc;
  }

  function discoverVideos() {
    let items = [];
    if (isNative && window.NeuroPilot.listAssetVideos) {
      try {
        const nativeList = JSON.parse(window.NeuroPilot.listAssetVideos());
        if (Array.isArray(nativeList)) items = nativeList;
      } catch (e) {}
    }
    populateVideoSelector(items);
  }

  function setAvatarVisualState(state) {
    visualAvatarCard.classList.toggle("listening", state === "listening");
    visualAvatarCard.classList.toggle("speaking", state === "speaking");
    if (hologramCtrl) hologramCtrl.setState(state);
    if (currentAvatarMode === "video") {
      visualStateBadge.textContent = state === "listening" ? "LISTENING" : state === "speaking" ? "SPEAKING" : "VIDEO AVATAR";
    } else {
      visualStateBadge.textContent = state === "listening" ? "LISTENING" : state === "speaking" ? "SPEAKING" : "HOLOGRAM LIVE";
    }
  }

  function renderApprovalPacket(job) {
    currentJobId = job.job_id;
    const p = job.pipeline || {};
    const hook = p.script_studio && p.script_studio.best_hook ? p.script_studio.best_hook : "Viral hook ready";
    const dur = p.edit_room && p.edit_room.final_duration_sec ? p.edit_room.final_duration_sec : 22;
    const ms = job.latency_ms !== undefined ? ` (${job.latency_ms}ms)` : "";
    approvalMeta.textContent = `Job #${job.job_id} • ${dur}s 9:16 Master Ready${ms} — Hook: "${hook}"`;
    markDepartment("trend", "COMPLETE", p.trend_scout && p.trend_scout.summary);
    markDepartment("rival", "COMPLETE", p.rival_radar && p.rival_radar.summary);
    markDepartment("script", "COMPLETE", p.script_studio && p.script_studio.summary);
    markDepartment("avatar", "COMPLETE", p.avatar_studio && p.avatar_studio.summary);
    markDepartment("edit", "COMPLETE", p.edit_room && p.edit_room.summary);
    markDepartment("publish", "AWAITING TAP");
    updateAgentProgress(30);
    logLine(`Publish Desk staged Job #${job.job_id}${ms}.`);
  }

  function syncIoTBadge(device, state) {
    const label = document.getElementById(`state_${device}`);
    const tile = document.querySelector(`[data-iot="${device}"]`);
    if (label) label.textContent = String(state).toUpperCase();
    if (tile) {
      tile.dataset.state = state;
      tile.classList.toggle("active", state === "on" || state === "locked");
    }
  }

  function handleCommandResult(d) {
    const ms = d.latency_ms !== undefined ? ` [${d.latency_ms}ms]` : "";
    logLine(`Zoya${ms}: ${d.reply || "Done"}`);
    if (d.iot) syncIoTBadge(d.iot.device, d.iot.state);
    if (d.job) renderApprovalPacket(d.job);
  }

  function sendCommand(text) {
    const clean = text.trim();
    if (!clean) return;
    logLine(`You: ${clean}`);
    cmdInput.value = "";
    liveTranscript.textContent = "";
    if (isNative) {
      window.NeuroPilot.processCommand(clean);
    } else {
      logLine("Zoya: On-device mode ready.");
    }
  }

  function triggerPipeline() {
    resetDepartments();
    const niche = nicheInput.value.trim() || "AI & Space Tech";
    logLine(`Launching 30-Agent HQ (${niche})...`);
    if (isNative && window.NeuroPilot.runAgentPipeline) {
      window.NeuroPilot.runAgentPipeline(niche);
    } else {
      renderApprovalPacket({
        job_id: "BOOM15",
        latency_ms: 2,
        pipeline: {
          script_studio: { best_hook: `${niche}: Yeh 3 galtiyan aaj hi band karo!` },
          edit_room: { final_duration_sec: 22 }
        }
      });
    }
  }

  function submitApproval(approved) {
    if (!currentJobId) {
      logLine("Pehle 30-Agent HQ run karein.");
      return;
    }
    if (isNative) {
      window.NeuroPilot.approveSocialJob(currentJobId, approved);
    }
  }

  function triggerVoiceStart() {
    if (isNative) {
      window.NeuroPilot.startVoiceCapture();
    } else {
      triggerPipeline();
    }
  }

  orbBtn.addEventListener("click", triggerVoiceStart);
  visualAvatarCard.addEventListener("click", triggerVoiceStart);

  document.querySelectorAll("[data-avatar-mode]").forEach((btn) => {
    btn.addEventListener("click", () => setAvatarMode(btn.dataset.avatarMode));
  });

  videoSelect.addEventListener("change", () => {
    isCustomGalleryVideo = false;
    activeIdleSrc = videoSelect.value;
    localStorage.setItem("neuropilot_selected_video", activeIdleSrc);
    if (currentAvatarMode === "video" && activeIdleSrc) loadAvatarVideo(activeIdleSrc);
  });

  pickPhoneVideoBtn.addEventListener("click", () => phoneVideoInput.click());

  phoneVideoInput.addEventListener("change", (evt) => {
    const file = evt.target.files && evt.target.files[0];
    if (!file) return;
    if (activeBlobUrl) URL.revokeObjectURL(activeBlobUrl);
    activeBlobUrl = URL.createObjectURL(file);
    isCustomGalleryVideo = true;
    setAvatarMode("video");
    loadAvatarVideo(activeBlobUrl);
    logLine(`Custom phone video active: ${file.name}`);
  });

  toggleVideoMuteBtn.addEventListener("click", () => {
    zoyaAvatarVideo.muted = !zoyaAvatarVideo.muted;
    toggleVideoMuteBtn.textContent = zoyaAvatarVideo.muted ? "Muted" : "Sound On";
  });

  sendCmdBtn.addEventListener("click", () => sendCommand(cmdInput.value));
  cmdInput.addEventListener("keydown", (e) => {
    if (e.key === "Enter") sendCommand(cmdInput.value);
  });

  runPipelineBtn.addEventListener("click", triggerPipeline);
  approveBtn.addEventListener("click", () => submitApproval(true));
  requestEditBtn.addEventListener("click", () => submitApproval(false));
  neetQuizBtn.addEventListener("click", () => sendCommand("NEET quiz"));

  document.querySelectorAll("[data-iot]").forEach((tile) => {
    tile.addEventListener("click", () => {
      const device = tile.dataset.iot;
      const cur = tile.dataset.state;
      const next = device === "main_door_lock" ? (cur === "locked" ? "unlocked" : "locked") : (cur === "on" ? "off" : "on");
      syncIoTBadge(device, next);
      if (isNative) window.NeuroPilot.triggerIoTDevice(device, next);
      logLine(`AIoT: ${device} -> ${next.toUpperCase()}`);
    });
  });


  const terminalControlStates = new Set([
    "verified", "failed", "permission_required", "handoff",
    "unsupported", "unavailable", "needs_selection", "needs_local_adapter", "stopped", "idle"
  ]);
  window.renderPhoneControlStatus = function (state, detail) {
    const el = document.getElementById("phone-control-status");
    if (!el) return;
    const st = String(state || "idle");
    el.dataset.state = st;
    el.textContent = st.replaceAll("_", " ") + " — " + String(detail || "");
    el.setAttribute("aria-busy", String(!terminalControlStates.has(st)));
  };

  const ytQuickQuery = document.getElementById("ytQuickQuery");
  const ytQuickSec = document.getElementById("ytQuickSec");
  const ytQuickGoBtn = document.getElementById("ytQuickGoBtn");

  function fireSingleCompound(cmdText) {
    const clean = String(cmdText || "").trim();
    if (!clean) return;
    logLine(`⚡ Single-Command: ${clean}`);
    window.renderPhoneControlStatus("running", clean);
    if (isNative && window.NeuroPilot.runSingleCompoundCommand) {
      window.NeuroPilot.runSingleCompoundCommand(clean);
    } else {
      sendCommand(clean);
    }
  }

  if (ytQuickGoBtn) {
    ytQuickGoBtn.addEventListener("click", () => {
      const q = (ytQuickQuery && ytQuickQuery.value.trim()) || "Honey Singh";
      const s = Math.max(0, parseInt((ytQuickSec && ytQuickSec.value) || "0", 10) || 0);
      const cmd = s > 0
        ? `YouTube par ${q} music play karo ${s} second ki timing par skip karo aur play karo`
        : `YouTube par ${q} music play karo`;
      fireSingleCompound(cmd);
    });
  }

  document.querySelectorAll("[data-compound]").forEach((btn) => {
    btn.addEventListener("click", () => fireSingleCompound(btn.dataset.compound));
  });

  document.querySelectorAll("[data-native]").forEach((tile) => {
    tile.addEventListener("click", () => {
      if (isNative) window.NeuroPilot.openDeviceControl(tile.dataset.native);
    });
  });

  saveServerBtn.addEventListener("click", () => {
    backendUrl = backendUrlInput.value.trim().replace(/\/$/, "");
    localStorage.setItem("neuropilot_backend_url", backendUrl);
    if (isNative && window.NeuroPilot.setBackendUrl) {
      window.NeuroPilot.setBackendUrl(backendUrl);
    }
    logLine(`Backend Hub updated: ${backendUrl}`);
  });

  function handleVisibilityChange(isVisible) {
    document.body.classList.toggle("bg-paused", !isVisible);
    if (!isVisible) {
      if (hologramCtrl) hologramCtrl.pause();
      zoyaAvatarVideo.pause();
    } else if ((currentAvatarMode === "dual" || currentAvatarMode === "hologram") && hologramCtrl) {
      hologramCtrl.start();
    } else if (currentAvatarMode === "video") {
      resumeVideoSafely();
    }
  }

  document.addEventListener("visibilitychange", () => handleVisibilityChange(!document.hidden));

  window.focusHudSection = (tab) => {
    const id = tab === "aiot" ? "section_aiot" : tab === "video" ? "section_video" : "section_hq";
    const el = document.getElementById(id);
    if (el && el.scrollIntoView) {
      el.scrollIntoView({ behavior: "smooth", block: "start" });
    }
  };

  window.onHudHydrate = (payload) => {
    try {
      const d = JSON.parse(payload);
      if (hologramCtrl) hologramCtrl.setParams(Number(d.hairAmp), Number(d.hairSpd));
      if (d.room_lights) syncIoTBadge("room_lights", d.room_lights);
      if (d.main_door_lock) syncIoTBadge("main_door_lock", d.main_door_lock);
      if (d.smart_plug_1) syncIoTBadge("smart_plug_1", d.smart_plug_1);
    } catch (e) {}
  };

  window.onAppVisibility = (payload) => {
    try { handleVisibilityChange(Boolean(JSON.parse(payload).visible)); } catch (e) {}
  };
  window.onNeuroPilotStatus = (payload) => {
    try {
      const d = JSON.parse(payload);
      setConnectionState(true, d.connected ? `Live Fast-Link (${backendUrl})` : "Integrated On-Device Super-Boom Core");
    } catch (e) {}
  };
  window.onMicState = (payload) => {
    try {
      const active = Boolean(JSON.parse(payload).listening);
      orbBtn.classList.toggle("listening", active);
      voiceWave.classList.toggle("active", active);
      setAvatarVisualState(active ? "listening" : "idle");
    } catch (e) {}
  };
  window.onTtsState = (payload) => {
    try { setAvatarVisualState(Boolean(JSON.parse(payload).speaking) ? "speaking" : "idle"); } catch (e) {}
  };
  window.onPartialSpeech = (payload) => {
    try { liveTranscript.textContent = JSON.parse(payload).text || ""; } catch (e) {}
  };
  window.onCommandResponse = (payload) => {
    try { handleCommandResult(JSON.parse(payload)); } catch (e) {}
  };
  window.onPipelineResponse = (payload) => {
    try { renderApprovalPacket(JSON.parse(payload)); } catch (e) {}
  };
  window.onIoTUpdate = (payload) => {
    try {
      const d = JSON.parse(payload);
      syncIoTBadge(d.device, d.state);
    } catch (e) {}
  };
  window.onPublishUpdate = (payload) => {
    try {
      const d = JSON.parse(payload);
      const pub = d.status === "published";
      approvalMeta.textContent = pub
        ? `Job #${d.job_id} APPROVED & QUEUED (IG, YT, FB, LinkedIn, X, Threads).`
        : `Job #${d.job_id} sent to Feedback Fixer.`;
      markDepartment("publish", pub ? "PUBLISHED" : "FIXING");
      logLine(approvalMeta.textContent);
    } catch (e) {}
  };
  window.onNeuroPilotEvent = (payload) => {
    try {
      const evt = JSON.parse(payload);
      if (evt.type === "PIPELINE_READY" && evt.data) renderApprovalPacket(evt.data);
      else if (evt.type === "IOT_UPDATE" && evt.data) syncIoTBadge(evt.data.device, evt.data.state);
    } catch (e) {}
  };
  window.onNeuroPilotError = (payload) => {
    try { logLine(`Note: ${JSON.parse(payload).message}`); } catch (e) {}
  };

  if (window.initZoyaHologram) hologramCtrl = window.initZoyaHologram();
  setAvatarMode(localStorage.getItem("neuropilot_avatar_mode") || "dual");
  discoverVideos();
  logLine("NeuroPilot Zoya v15.5 Ω Super-Boom Core ready.");
})();
