(function () {
  function initZoyaHologram() {
    const canvas = document.getElementById("zoyaHologramCanvas");
    if (!canvas) return null;
    const gl = canvas.getContext("webgl", { alpha: false, antialias: false, powerPreference: "low-power" })
      || canvas.getContext("experimental-webgl");
    if (!gl) return null;

    const vsSource = `attribute vec2 aPos;
varying vec2 vScr;
void main(){ vScr = aPos*0.5+0.5; gl_Position = vec4(aPos,0.0,1.0); }`;
    const fsSource = `precision mediump float;
varying vec2 vScr;
uniform sampler2D uTex;
uniform sampler2D uMask;
uniform float uHasMask;
uniform vec2 uRes;
uniform vec2 uImg;
uniform float uTime;
uniform float uWind;
uniform float uGlow;
uniform vec2 uGust;
uniform float uAmp;
uniform float uSilent;

float hash(vec2 p){ p = fract(p*vec2(123.34,456.21)); p += dot(p,p+45.32); return fract(p.x*p.y); }
float vnoise(vec2 p){
  vec2 i=floor(p), f=fract(p); f=f*f*(3.0-2.0*f);
  return mix(mix(hash(i),hash(i+vec2(1.0,0.0)),f.x), mix(hash(i+vec2(0.0,1.0)),hash(i+vec2(1.0,1.0)),f.x), f.y);
}
float fbm(vec2 p){
  float a=0.52, s=0.0;
  for(int i=0;i<3;i++){ s+=a*vnoise(p); p*=2.04; a*=0.48; }
  return s;
}

void main(){
  // Cover-fit centered for 1:1 1024x1024 portrait with slight upward breathing room on tall screens
  float sc = max(uRes.x/uImg.x, uRes.y/uImg.y);
  vec2 normSpan = uRes / (uImg * sc);
  float yShift = (normSpan.y < 0.90) ? -0.02 : 0.0;
  vec2 uv = (vScr - 0.5) * normSpan + vec2(0.5, 0.5 + yShift);
  vec2 top = vec2(uv.x, 1.0 - uv.y);

  // 1-SAMPLE PRE-BAKED HAIR MASK (25x faster than 5x5 loop on mobile Adreno/Mali GPUs!)
  float hair = (uHasMask > 0.5)
    ? texture2D(uMask, clamp(uv, 0.002, 0.998)).r
    : 0.0;

  vec2 headRoot = vec2(0.61, 0.16);
  float dRoot = distance(top * vec2(1.0, 0.85), headRoot * vec2(1.0, 0.85));
  float tip = smoothstep(0.04, 0.54, dRoot);

  float t = uTime;
  float wind = 0.58 + 0.42 * uWind;
  float gust = 0.62 + 0.38 * sin(t * 0.62) * sin(t * 0.27 + 1.5) + 0.22 * sin(t * 1.35);

  // Travelling silk wave streaming left through the air
  float ph = dRoot * 9.5 - t * (1.75 + 0.85 * uWind);
  float wave = sin(ph) + 0.48 * sin(ph * 1.85 + 1.2);
  vec2 q = top * vec2(3.4, 4.4);
  float n1 = fbm(q + vec2(t * 0.52, t * 0.24)) - 0.5;
  float n2 = fbm(q * 1.18 - vec2(t * 0.38, -t * 0.30) + 7.3) - 0.5;

  vec2 dir = normalize(vec2(-1.0, 0.26));
  vec2 perp = vec2(-dir.y, dir.x);
  vec2 dHair = dir * (0.58 * wave * gust + 1.45 * n1) + perp * (1.35 * n2 + 0.42 * sin(ph * 0.72 + 1.8));

  float ampScale = 0.032 * wind * uAmp * hair * (0.35 + 0.65 * tip);
  vec2 disp = dHair * ampScale + uGust * 0.045 * uAmp * hair * tip;
  disp.y = -disp.y;

  vec2 suv = uv + disp;
  vec3 col = texture2D(uTex, clamp(suv, 0.002, 0.998)).rgb;
  if(suv.x < 0.0 || suv.x > 1.0 || suv.y < 0.0 || suv.y > 1.0) col = vec3(0.02, 0.035, 0.055);

  // Silver-ice breathing shimmer along flowing hair strands + electric cyan voice pulse
  float breathe = 0.5 + 0.5 * sin(t * 1.5 + dRoot * 6.5);
  col += vec3(0.55, 0.88, 1.0) * hair * (0.03 + 0.08 * breathe + 0.22 * uGlow) * (0.35 + 0.65 * tip);

  // Tiny stardust motes drifting in the air stream
  vec2 g = (top * vec2(420.0, 420.0)) / 19.0 + vec2(t * 0.85, -t * 0.28);
  vec2 cell = floor(g);
  float e = hash(cell);
  vec2 ctr = vec2(hash(cell + 3.1), hash(cell + 7.7)) * 0.6 + 0.2;
  float dd = length(fract(g) - ctr);
  float tw = pow(max(0.0, sin(t * 3.1 + e * 38.0)), 4.0);
  float spark = step(0.962, e) * smoothstep(0.18, 0.0, dd) * tw * hair * tip;
  col += vec3(0.75, 0.94, 1.0) * spark * 0.85;

  // Silent mode subtle crimson-obsidian tint
  if(uSilent > 0.5){
    float lum = dot(col, vec3(0.299, 0.587, 0.114));
    col = mix(col, vec3(lum * 1.15, lum * 0.22, lum * 0.30), 0.52);
  }

  gl_FragColor = vec4(col, 1.0);
}`;

    function compile(type, source) {
      const shader = gl.createShader(type);
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      return shader;
    }

    const program = gl.createProgram();
    gl.attachShader(program, compile(gl.VERTEX_SHADER, vsSource));
    gl.attachShader(program, compile(gl.FRAGMENT_SHADER, fsSource));
    gl.linkProgram(program);
    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) return null;
    gl.useProgram(program);

    const buf = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, buf);
    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
    const loc = gl.getAttribLocation(program, "aPos");
    gl.enableVertexAttribArray(loc);
    gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);

    const U = {};
    ["uTex", "uMask", "uHasMask", "uRes", "uImg", "uTime", "uWind", "uGlow", "uGust", "uAmp", "uSilent"].forEach((n) => {
      U[n] = gl.getUniformLocation(program, n);
    });

    let amp = parseFloat(localStorage.getItem("neuropilot_holo_amp_v2") || "1.0");
    let speed = parseFloat(localStorage.getItem("neuropilot_holo_spd_v2") || "1.0");
    let wind = 1.0, windTarget = 1.0, glow = 0.0, glowTarget = 0.0;
    let gx = 0.0, gy = 0.0, lastX = null, lastY = null;
    let running = true, textureReady = false, hasMask = 0.0, rafId = null;
    let elapsed = 0, lastTime = performance.now();
    let iw = 1024, ih = 1024;

    const ampInput = document.getElementById("holoAmpInput");
    const spdInput = document.getElementById("holoSpdInput");

    function pushNativeSync() {
      if (window.NeuroPilot && window.NeuroPilot.syncHologramParams) {
        try { window.NeuroPilot.syncHologramParams(amp, speed); } catch (e) {}
      }
    }

    if (ampInput) {
      ampInput.value = String(amp);
      ampInput.addEventListener("input", () => {
        amp = parseFloat(ampInput.value);
        localStorage.setItem("neuropilot_holo_amp_v2", String(amp));
        pushNativeSync();
      });
    }
    if (spdInput) {
      spdInput.value = String(speed);
      spdInput.addEventListener("input", () => {
        speed = parseFloat(spdInput.value);
        localStorage.setItem("neuropilot_holo_spd_v2", String(speed));
        pushNativeSync();
      });
    }

    canvas.addEventListener("pointermove", (e) => {
      if (lastX !== null) {
        gx = Math.max(-2, Math.min(2, (e.clientX - lastX) / 18));
        gy = Math.max(-2, Math.min(2, (e.clientY - lastY) / 18));
      }
      lastX = e.clientX; lastY = e.clientY;
    });
    canvas.addEventListener("pointerleave", () => { lastX = lastY = null; });

    function setParams(newAmp, newSpd) {
      if (Number.isFinite(newAmp)) {
        amp = Math.max(0, Math.min(2.0, newAmp));
        localStorage.setItem("neuropilot_holo_amp_v2", String(amp));
        if (ampInput) ampInput.value = String(amp);
      }
      if (Number.isFinite(newSpd)) {
        speed = Math.max(0, Math.min(3.0, newSpd));
        localStorage.setItem("neuropilot_holo_spd_v2", String(speed));
        if (spdInput) spdInput.value = String(speed);
      }
    }

    const maskTex = gl.createTexture();
    gl.activeTexture(gl.TEXTURE1);
    gl.bindTexture(gl.TEXTURE_2D, maskTex);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.LUMINANCE, 1, 1, 0, gl.LUMINANCE, gl.UNSIGNED_BYTE, new Uint8Array([0]));
    const mImg = new Image();
    mImg.onload = () => {
      gl.activeTexture(gl.TEXTURE1);
      gl.bindTexture(gl.TEXTURE_2D, maskTex);
      gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.LUMINANCE, gl.LUMINANCE, gl.UNSIGNED_BYTE, mImg);
      hasMask = 1.0;
    };
    mImg.src = window.ZOYA_HAIR_MASK_IMG || "../zoya_hair_mask.png";

    const texture = gl.createTexture();
    const img = new Image();
    img.onload = () => {
      iw = img.naturalWidth || 1024;
      ih = img.naturalHeight || 1024;
      gl.activeTexture(gl.TEXTURE0);
      gl.bindTexture(gl.TEXTURE_2D, texture);
      gl.pixelStorei(gl.UNPACK_FLIP_Y_WEBGL, true);
      gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, img);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
      textureReady = true;
      if (running) {
        lastTime = performance.now();
        rafId = requestAnimationFrame(renderFrame);
      }
    };
    img.src = window.ZOYA_LIVING_HAIR_IMG || "../zoya_hq_front.jpg";

    function renderFrame(now) {
      if (!running || !textureReady) { rafId = null; return; }
      const dt = Math.min(0.08, Math.max(0, (now - lastTime) / 1000));
      lastTime = now;
      elapsed += dt * speed;
      wind += (windTarget - wind) * 0.06;
      glow += (glowTarget - glow) * 0.06;
      gx *= 0.94; gy *= 0.94;

      gl.viewport(0, 0, canvas.width, canvas.height);
      gl.activeTexture(gl.TEXTURE0); gl.bindTexture(gl.TEXTURE_2D, texture); gl.uniform1i(U.uTex, 0);
      gl.activeTexture(gl.TEXTURE1); gl.bindTexture(gl.TEXTURE_2D, maskTex); gl.uniform1i(U.uMask, 1);
      gl.uniform1f(U.uHasMask, hasMask);
      gl.uniform2f(U.uRes, canvas.width, canvas.height);
      gl.uniform2f(U.uImg, iw, ih);
      gl.uniform1f(U.uTime, elapsed);
      gl.uniform1f(U.uWind, wind);
      gl.uniform1f(U.uGlow, glow);
      gl.uniform2f(U.uGust, gx, gy);
      gl.uniform1f(U.uAmp, amp);
      gl.uniform1f(U.uSilent, 0.0);
      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
      rafId = requestAnimationFrame(renderFrame);
    }

    function start() {
      running = true;
      if (textureReady && !rafId) { lastTime = performance.now(); rafId = requestAnimationFrame(renderFrame); }
    }
    function pause() {
      running = false;
      if (rafId) { cancelAnimationFrame(rafId); rafId = null; }
    }
    function setState(state) {
      const s = String(state || "idle").toLowerCase();
      if (s === "speaking" || s === "speak") { windTarget = 1.75; glowTarget = 0.92; }
      else if (s === "listening" || s === "listen") { windTarget = 1.22; glowTarget = 0.45; }
      else if (s === "thinking" || s === "think") { windTarget = 0.85; glowTarget = 0.35; }
      else { windTarget = 1.0; glowTarget = 0.05; }
    }

    return { start, pause, setState, setParams };
  }
  window.initZoyaHologram = initZoyaHologram;
})();
