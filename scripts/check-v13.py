from pathlib import Path
import xml.etree.ElementTree as ET

r = Path(__file__).resolve().parents[1]
app = r / "app/src/main"
j = app / "java/com/neuropilot/assistant"
rep = j / "repair"
kt = app / "kotlin/com/neuropilot/assistant"
read = lambda n: (j / n).read_text(encoding="utf-8")

assert "versionName '17.6.0'" in (r / "app/build.gradle").read_text(encoding="utf-8")
assert (r / "app/src/main/assets/n8n_workflows/zoya_youtube_gmail_mcp_workflow.json").is_file()
assert (j / "ZoyaDailyLearner.java").is_file() and (j / "ZoyaSocialAutoPilot.java").is_file()
assert (j / "ZoyaCreditLedger.java").is_file() and (j / "ZoyaInstantBeats.java").is_file()
for f170 in ["ZoyaHybridRouter.java","ZoyaPhoneSafetyEngine.java","ZoyaUnifiedPhoneBrain.java","ZoyaSubagentCrew.java","ZoyaMcpClient.java"]:
    assert (j / f170).is_file(), f"Missing v17.0 module: {f170}"
for f169 in ["ZoyaLoopGuard.java","ZoyaModelLimits.java","ZoyaErrorExplainer.java","ZoyaSpeechCleaner.java","ZoyaActivityFeed.java","ZoyaFocusGuardian.java","ZoyaSnoozeParser.java","ZoyaPointingMath.java"]:
    assert (j / f169).is_file(), f"Missing v16.9 module: {f169}"
assert "ZoyaScreenPointerOverlay" in read("ZoyaAccessibilityService.java")
assert "ZoyaSecondBrain" in read("AbuzarVault.java")
assert "jarvis_friendly.mp4" in read("ZoyaHoloAvatarView.java")
assert "drawCyberSentinelBust3D" in read("ZoyaJarvisHolo3DEngine.java")
assert "RuntimeShader" in read("ZoyaAgslCoreRenderer.java")
assert "gemini-live-1" in read("AbuzarVault.java")
assert "\"ultron\"" in read("ZoyaPersonaEngine.java")
assert "BIND_WALLPAPER" in (app / "AndroidManifest.xml").read_text(encoding="utf-8")
assert ".SecurePayActivity" in (app / "AndroidManifest.xml").read_text(encoding="utf-8")
assert "androidx.core.content.FileProvider" in (app / "AndroidManifest.xml").read_text(encoding="utf-8")
ET.parse(app / "res/xml/zoya_wallpaper.xml")
ET.parse(app / "res/xml/zoya_file_paths.xml")
ET.parse(app / "res/xml/zoya_accessibility_config.xml")
assert "zoya_hq_front.jpg" in read("ZoyaHologramRenderer.java")
assert "drawZoyaHairOnlyMesh(" in read("ZoyaHologramRenderer.java")
assert "renderRotatingHoloEarthAndSatellite(" in read("ZoyaHologramRenderer.java")
assert "ZoyaCompoundCommandEngine" in read("AbuzarLocalCommands.java")
assert "saveIntruderTimestampedPhoto" in read("ZoyaTouchGuardEngine.java")
assert "control_zoya_avatar" in read("AbuzarLiveSession.java")
assert "send_prompt_to_chat" in read("AbuzarLiveSession.java")
assert "currentDynamicHonorific(" in read("AbuzarBus.java")
assert "OWNER LOYALTY & PROTECTION RULE" in read("AbuzarVault.java")
assert "renderNeonSphericalJarvis(" in read("ZoyaHologramRenderer.java")
assert "requireNameWakeMode" in read("AbuzarBus.java")
assert '"Orus"' in read("ZoyaPersonaEngine.java")
assert "nextGreetingTitle()" in read("AbuzarVault.java")
assert "Double.isFinite(amount)" in read("ZoyaPaymentEngine.java")
assert "setShowWhenLocked(true)" in read("AbuzarHubActivity.java")
for kf in ["SecurePayStore.kt", "SecurePayBridge.kt", "SecurePayActivity.kt"]:
    assert (kt / kf).is_file(), f"Missing Kotlin SecurePay file: {kf}"
for rf in ["LiveEvents.java", "ScreenText.java", "LocalMusic.java", "PdfAttachment.java", "ChatStore.java"]:
    assert (rep / rf).is_file(), f"Missing Repair Android module: {rf}"
assert (r / "core/src/main/java/com/neuropilot/assistant/repair/RepairCore.java").is_file()
assert (r / "core/src/test/java/com/neuropilot/core/RepairCoreTest.java").is_file()
print("v15.2 static checks + Repair Pack + SecurePay + Hair-Only Mesh + Holo Earth PASS")
assert ".AgentHqHudActivity" in (app / "AndroidManifest.xml").read_text(encoding="utf-8")
assert "applyHairParams(" in read("ZoyaHoloAvatarView.java")
assert "showFlowingHairControlDialog(" in read("AbuzarHubActivity.java")
assert (j / "AgentHqHudActivity.java").is_file()
print("v15.5 Super-Boom Integration (Flowing Hair Controls + 30-Agent HQ + AIoT HUD) PASS")
