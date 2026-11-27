(() => {
  // -------------------------------
  // 1. Live Gemini Browser Chat
  // -------------------------------
  const apiKeyInput = document.getElementById("apiKeyInput");
  const modeSelect = document.getElementById("modeSelect");
  const modelSelect = document.getElementById("modelSelect");
  const chatForm = document.getElementById("chatForm");
  const promptInput = document.getElementById("promptInput");
  const chatLog = document.getElementById("chatLog");
  const sendBtn = document.getElementById("sendBtn");

  const modeHints = {
    CORE: "Provide clear, structured, actionable answers.",
    ARCHITECT: "Focus on clean engineering architecture, edge cases, and code.",
    STRATEGIST: "Deconstruct assumptions, evaluate trade-offs, and reason step-by-step.",
    CREATIVE: "Offer vivid creative angles, naming ideas, and variations."
  };

  function appendChatMessage(text, kind) {
    const empty = chatLog.querySelector(".chat-empty");
    if (empty) empty.remove();
    const div = document.createElement("div");
    div.className = `msg msg-${kind}`;
    div.textContent = text;
    chatLog.appendChild(div);
    chatLog.scrollTop = chatLog.scrollHeight;
    return div;
  }

  chatForm.addEventListener("submit", async (e) => {
    e.preventDefault();
    const key = apiKeyInput.value.trim();
    const prompt = promptInput.value.trim();
    if (!prompt) return;

    if (!key) {
      appendChatMessage("Enter a Gemini API key in the session field above to send live requests.", "error");
      return;
    }

    appendChatMessage(prompt, "user");
    promptInput.value = "";
    sendBtn.disabled = true;
    const pending = appendChatMessage("Thinking…", "assistant");

    try {
      const model = modelSelect.value;
      const modeHint = modeHints[modeSelect.value] || modeHints.CORE;
      const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent?key=${encodeURIComponent(key)}`;
      const res = await fetch(url, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          systemInstruction: { parts: [{ text: `You are Aether AI. ${modeHint}` }] },
          contents: [{ role: "user", parts: [{ text: prompt }] }]
        })
      });

      const data = await res.json();
      if (!res.ok) {
        throw new Error(data?.error?.message || `HTTP ${res.status}`);
      }
      const reply = data?.candidates?.[0]?.content?.parts?.map((p) => p.text || "").join("") || "";
      pending.textContent = reply.trim() || "(Empty response returned)";
    } catch (err) {
      pending.className = "msg msg-error";
      pending.textContent = `Request failed: ${err.message}`;
    } finally {
      sendBtn.disabled = false;
    }
  });

  // -------------------------------
  // 2. Interactive 3D Studio Canvas
  // -------------------------------
  const canvas3d = document.getElementById("scene3dCanvas");
  const ctx3d = canvas3d.getContext("2d");
  const presetBtns = document.querySelectorAll("[data-preset]");
  const toggleRotateBtn = document.getElementById("toggleRotateBtn");
  const toggleWireframeBtn = document.getElementById("toggleWireframeBtn");
  const reset3dBtn = document.getElementById("reset3dBtn");

  let currentPreset = "CORE";
  let autoRotate = true;
  let wireframeOnly = false;
  let yaw = 0.5;
  let pitch = 0.35;
  let camDist = 4.6;
  let dragging3d = false;
  let last3dX = 0;
  let last3dY = 0;

  presetBtns.forEach((btn) => {
    btn.addEventListener("click", () => {
      presetBtns.forEach((b) => b.classList.remove("active"));
      btn.classList.add("active");
      currentPreset = btn.dataset.preset;
    });
  });

  toggleRotateBtn.addEventListener("click", () => {
    autoRotate = !autoRotate;
    toggleRotateBtn.textContent = autoRotate ? "Pause Orbit" : "Resume Orbit";
  });

  toggleWireframeBtn.addEventListener("click", () => {
    wireframeOnly = !wireframeOnly;
    toggleWireframeBtn.textContent = wireframeOnly ? "Wireframe: On" : "Wireframe: Off";
  });

  reset3dBtn.addEventListener("click", () => {
    yaw = 0.5;
    pitch = 0.35;
    camDist = 4.6;
  });

  canvas3d.addEventListener("pointerdown", (e) => {
    dragging3d = true;
    last3dX = e.clientX;
    last3dY = e.clientY;
    canvas3d.setPointerCapture(e.pointerId);
  });

  canvas3d.addEventListener("pointermove", (e) => {
    if (!dragging3d) return;
    yaw += (e.clientX - last3dX) * 0.01;
    pitch = Math.max(-1.2, Math.min(1.2, pitch + (e.clientY - last3dY) * 0.01));
    last3dX = e.clientX;
    last3dY = e.clientY;
  });

  canvas3d.addEventListener("pointerup", () => { dragging3d = false; });
  canvas3d.addEventListener("wheel", (e) => {
    e.preventDefault();
    camDist = Math.max(2.6, Math.min(8.5, camDist + e.deltaY * 0.004));
  }, { passive: false });

  function projectPoint(x, y, z) {
    const cy = Math.cos(yaw), sy = Math.sin(yaw);
    const cp = Math.cos(pitch), sp = Math.sin(pitch);
    const x1 = x * cy - z * sy;
    const z1 = x * sy + z * cy;
    const y2 = y * cp - z1 * sp;
    const z2 = y * sp + z1 * cp + camDist;
    const scale = 340 / Math.max(0.8, z2);
    return {
      sx: canvas3d.width / 2 + x1 * scale,
      sy: canvas3d.height / 2 - y2 * scale,
      depth: z2
    };
  }

  function render3d(now) {
    const t = now * 0.001;
    if (autoRotate && !dragging3d) yaw += 0.008;

    ctx3d.fillStyle = "#040710";
    ctx3d.fillRect(0, 0, canvas3d.width, canvas3d.height);

    // Subtle floor ring
    ctx3d.strokeStyle = "rgba(56, 189, 248, 0.18)";
    ctx3d.lineWidth = 1;
    ctx3d.beginPath();
    for (let i = 0; i <= 36; i++) {
      const a = (i / 36) * Math.PI * 2;
      const p = projectPoint(Math.cos(a) * 2.1, -1.25, Math.sin(a) * 2.1);
      if (i === 0) ctx3d.moveTo(p.sx, p.sy);
      else ctx3d.lineTo(p.sx, p.sy);
    }
    ctx3d.stroke();

    const edges = [];
    const nodes = [];

    if (currentPreset === "CORE") {
      for (let ring = 0; ring < 2; ring++) {
        const radius = ring === 0 ? 1.35 : 1.7;
        const segs = 32;
        for (let i = 0; i < segs; i++) {
          const a0 = (i / segs) * Math.PI * 2;
          const a1 = ((i + 1) / segs) * Math.PI * 2;
          const tilt = ring === 0 ? t : -t * 0.7;
          const p0 = rotateTilt(Math.cos(a0) * radius, 0, Math.sin(a0) * radius, tilt, ring === 0 ? 0.6 : -0.7);
          const p1 = rotateTilt(Math.cos(a1) * radius, 0, Math.sin(a1) * radius, tilt, ring === 0 ? 0.6 : -0.7);
          edges.push([p0, p1, ring === 0 ? "#38bdf8" : "#818cf8"]);
        }
      }
      nodes.push([0, Math.sin(t * 2) * 0.1, 0, 26, "#38bdf8"]);
    } else if (currentPreset === "SATELLITE") {
      const box = [
        [-0.45, -0.55, -0.45], [0.45, -0.55, -0.45], [0.45, 0.55, -0.45], [-0.45, 0.55, -0.45],
        [-0.45, -0.55, 0.45], [0.45, -0.55, 0.45], [0.45, 0.55, 0.45], [-0.45, 0.55, 0.45]
      ];
      const idx = [[0,1],[1,2],[2,3],[3,0],[4,5],[5,6],[6,7],[7,4],[0,4],[1,5],[2,6],[3,7]];
      idx.forEach(([a, b]) => edges.push([box[a], box[b], "#e2e8f0"]));
      [-1.35, 1.35].forEach((ox) => {
        const wing = [
          [ox - 0.65, -0.05, -0.32], [ox + 0.65, -0.05, -0.32],
          [ox + 0.65, 0.05, 0.32], [ox - 0.65, 0.05, 0.32]
        ];
        [[0,1],[1,2],[2,3],[3,0]].forEach(([a, b]) => edges.push([wing[a], wing[b], "#38bdf8"]));
      });
      nodes.push([0, 0.78, 0, 12, "#f59e0b"]);
    } else {
      const sides = 6;
      for (let i = 0; i < sides; i++) {
        const a0 = (i / sides) * Math.PI * 2 + t * 0.5;
        const a1 = ((i + 1) / sides) * Math.PI * 2 + t * 0.5;
        const p0 = [Math.cos(a0) * 0.95, 0, Math.sin(a0) * 0.95];
        const p1 = [Math.cos(a1) * 0.95, 0, Math.sin(a1) * 0.95];
        edges.push([[0, 1.25, 0], p0, "#2dd4bf"]);
        edges.push([[0, -1.25, 0], p0, "#818cf8"]);
        edges.push([p0, p1, "#38bdf8"]);
      }
      for (let i = 0; i < 3; i++) {
        const ang = t * 1.4 + i * 2.094;
        nodes.push([Math.cos(ang) * 1.45, Math.sin(t + i) * 0.25, Math.sin(ang) * 1.45, 9, "#38bdf8"]);
      }
    }

    edges.forEach(([a, b, color]) => {
      const pa = projectPoint(a[0], a[1], a[2]);
      const pb = projectPoint(b[0], b[1], b[2]);
      ctx3d.strokeStyle = color;
      ctx3d.lineWidth = wireframeOnly ? 1.4 : 2.2;
      ctx3d.beginPath();
      ctx3d.moveTo(pa.sx, pa.sy);
      ctx3d.lineTo(pb.sx, pb.sy);
      ctx3d.stroke();
    });

    if (!wireframeOnly) {
      nodes.forEach(([x, y, z, r, color]) => {
        const p = projectPoint(x, y, z);
        const grad = ctx3d.createRadialGradient(p.sx, p.sy, 2, p.sx, p.sy, r);
        grad.addColorStop(0, "#ffffff");
        grad.addColorStop(0.5, color);
        grad.addColorStop(1, "transparent");
        ctx3d.fillStyle = grad;
        ctx3d.beginPath();
        ctx3d.arc(p.sx, p.sy, r, 0, Math.PI * 2);
        ctx3d.fill();
      });
    }

    requestAnimationFrame(render3d);
  }

  function rotateTilt(x, y, z, rx, rz) {
    const cy = Math.cos(rx), sy = Math.sin(rx);
    const y1 = y * cy - z * sy;
    const z1 = y * sy + z * cy;
    const cz = Math.cos(rz), sz = Math.sin(rz);
    return [x * cz - y1 * sz, x * sz + y1 * cz, z1];
  }

  requestAnimationFrame(render3d);

  // -------------------------------
  // 3. Playable Aether Pulse Arcade
  // -------------------------------
  const arcadeCanvas = document.getElementById("arcadeCanvas");
  const actx = arcadeCanvas.getContext("2d");
  const overlay = document.getElementById("arcadeOverlay");
  const overlayTitle = document.getElementById("arcadeOverlayTitle");
  const overlayDesc = document.getElementById("arcadeOverlayDesc");
  const startBtn = document.getElementById("arcadeStartBtn");
  const pulseBtn = document.getElementById("pulseBtn");
  const muteBtn = document.getElementById("muteBtn");
  const hudScore = document.getElementById("hudScore");
  const hudWave = document.getElementById("hudWave");
  const hudLives = document.getElementById("hudLives");
  const hudBest = document.getElementById("hudBest");

  let audioCtx = null;
  let muted = false;
  let playing = false;
  let score = 0;
  let best = Number(localStorage.getItem("aether_pulse_best") || 0);
  let wave = 1;
  let lives = 3;
  let pulseCharge = 1;
  let pulseRadius = -1;
  let shieldAngle = -Math.PI / 2;
  let enemies = [];
  let particles = [];
  let spawnTimer = 0.7;
  let elapsed = 0;
  let lastFrameTime = performance.now();

  hudBest.textContent = String(best);

  function beep(freqStart, freqEnd, ms) {
    if (muted) return;
    try {
      audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(freqStart, audioCtx.currentTime);
      osc.frequency.exponentialRampToValueAtTime(freqEnd, audioCtx.currentTime + ms / 1000);
      gain.gain.setValueAtTime(0.12, audioCtx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, audioCtx.currentTime + ms / 1000);
      osc.connect(gain);
      gain.connect(audioCtx.destination);
      osc.start();
      osc.stop(audioCtx.currentTime + ms / 1000);
    } catch (_) {}
  }

  function triggerPulse() {
    if (!playing || pulseCharge < 0.99) return;
    pulseCharge = 0;
    pulseRadius = 35;
    beep(240, 880, 180);
  }

  function startArcade() {
    enemies = [];
    particles = [];
    score = 0;
    wave = 1;
    lives = 3;
    pulseCharge = 1;
    pulseRadius = -1;
    elapsed = 0;
    spawnTimer = 0.5;
    playing = true;
    overlay.classList.add("hidden");
    beep(440, 760, 100);
    updateHud();
  }

  function updateHud() {
    hudScore.textContent = String(score);
    hudWave.textContent = `W${wave}`;
    hudLives.textContent = "♥".repeat(Math.max(0, lives)) || "—";
    hudBest.textContent = String(best);
    pulseBtn.disabled = !playing || pulseCharge < 0.99;
    pulseBtn.textContent = pulseCharge >= 0.99 ? "Pulse Ready (Space)" : `Charging ${Math.floor(pulseCharge * 100)}%`;
  }

  startBtn.addEventListener("click", startArcade);
  pulseBtn.addEventListener("click", triggerPulse);
  muteBtn.addEventListener("click", () => {
    muted = !muted;
    muteBtn.textContent = muted ? "SFX: Off" : "SFX: On";
  });

  window.addEventListener("keydown", (e) => {
    if (e.code === "Space" && playing) {
      e.preventDefault();
      triggerPulse();
    }
  });

  arcadeCanvas.addEventListener("pointermove", (e) => {
    if (!playing) return;
    const rect = arcadeCanvas.getBoundingClientRect();
    const x = ((e.clientX - rect.left) / rect.width) * arcadeCanvas.width;
    const y = ((e.clientY - rect.top) / rect.height) * arcadeCanvas.height;
    shieldAngle = Math.atan2(y - arcadeCanvas.height / 2, x - arcadeCanvas.width / 2);
  });

  function stepArcade(now) {
    const dt = Math.min(0.05, (now - lastFrameTime) / 1000);
    lastFrameTime = now;

    const cx = arcadeCanvas.width / 2;
    const cy = arcadeCanvas.height / 2;
    const minDim = Math.min(arcadeCanvas.width, arcadeCanvas.height);

    actx.fillStyle = "#040710";
    actx.fillRect(0, 0, arcadeCanvas.width, arcadeCanvas.height);

    [0.18, 0.34, 0.5].forEach((r) => {
      actx.strokeStyle = "rgba(56, 189, 248, 0.14)";
      actx.lineWidth = 1.5;
      actx.beginPath();
      actx.arc(cx, cy, minDim * r, 0, Math.PI * 2);
      actx.stroke();
    });

    if (playing) {
      elapsed += dt;
      wave = 1 + Math.floor(elapsed / 14);
      pulseCharge = Math.min(1, pulseCharge + dt * 0.14);

      if (pulseRadius >= 0) {
        pulseRadius += dt * 440;
        if (pulseRadius > minDim * 0.65) pulseRadius = -1;
      }

      spawnTimer -= dt;
      if (spawnTimer <= 0) {
        spawnTimer = Math.max(0.42, 1.3 - wave * 0.08);
        const ang = Math.random() * Math.PI * 2;
        const dist = minDim * 0.58;
        const speed = 78 + wave * 8;
        enemies.push({
          x: cx + Math.cos(ang) * dist,
          y: cy + Math.sin(ang) * dist,
          vx: -Math.cos(ang) * speed,
          vy: -Math.sin(ang) * speed,
          r: 10
        });
      }

      const shieldR = minDim * 0.18;
      const keep = [];

      for (const en of enemies) {
        en.x += en.vx * dt;
        en.y += en.vy * dt;
        const dx = en.x - cx;
        const dy = en.y - cy;
        const d = Math.hypot(dx, dy);

        if (pulseRadius > 0 && d <= pulseRadius + en.r) {
          score += 35 * wave;
          spawnBurst(en.x, en.y, "#38bdf8");
          continue;
        }

        if (d >= shieldR - en.r && d <= shieldR + en.r) {
          let diff = Math.atan2(dy, dx) - shieldAngle;
          while (diff > Math.PI) diff -= Math.PI * 2;
          while (diff < -Math.PI) diff += Math.PI * 2;
          if (Math.abs(diff) <= 0.62) {
            score += 20;
            pulseCharge = Math.min(1, pulseCharge + 0.12);
            beep(520, 880, 60);
            spawnBurst(en.x, en.y, "#22d3ee");
            continue;
          }
        }

        if (d <= 28 + en.r) {
          lives -= 1;
          beep(180, 80, 140);
          spawnBurst(cx, cy, "#f43f5e");
          if (lives <= 0) {
            playing = false;
            if (score > best) {
              best = score;
              localStorage.setItem("aether_pulse_best", String(best));
            }
            overlayTitle.textContent = "CORE BREACHED";
            overlayDesc.textContent = `Final Score: ${score} • Reached Wave ${wave}`;
            startBtn.textContent = "Play Again";
            overlay.classList.remove("hidden");
            break;
          }
          continue;
        }

        keep.push(en);
      }

      enemies = keep;
      updateHud();
    }

    if (pulseRadius > 0) {
      actx.strokeStyle = "rgba(56, 189, 248, 0.75)";
      actx.lineWidth = 6;
      actx.beginPath();
      actx.arc(cx, cy, pulseRadius, 0, Math.PI * 2);
      actx.stroke();
    }

    // Core
    const coreGrad = actx.createRadialGradient(cx, cy, 4, cx, cy, 32);
    coreGrad.addColorStop(0, "#ffffff");
    coreGrad.addColorStop(0.55, lives <= 1 ? "#f43f5e" : "#38bdf8");
    coreGrad.addColorStop(1, "transparent");
    actx.fillStyle = coreGrad;
    actx.beginPath();
    actx.arc(cx, cy, 32, 0, Math.PI * 2);
    actx.fill();

    // Shield Arc
    actx.strokeStyle = "#22d3ee";
    actx.lineWidth = 9;
    actx.lineCap = "round";
    actx.beginPath();
    actx.arc(cx, cy, minDim * 0.18, shieldAngle - 0.62, shieldAngle + 0.62);
    actx.stroke();

    // Enemies
    for (const en of enemies) {
      actx.fillStyle = "#fb923c";
      actx.beginPath();
      actx.arc(en.x, en.y, en.r, 0, Math.PI * 2);
      actx.fill();
    }

    // Particles
    const nextParticles = [];
    for (const p of particles) {
      p.x += p.vx * dt;
      p.y += p.vy * dt;
      p.life -= dt;
      if (p.life > 0) {
        actx.globalAlpha = p.life / 0.4;
        actx.fillStyle = p.color;
        actx.beginPath();
        actx.arc(p.x, p.y, 3.5, 0, Math.PI * 2);
        actx.fill();
        actx.globalAlpha = 1;
        nextParticles.push(p);
      }
    }
    particles = nextParticles;

    requestAnimationFrame(stepArcade);
  }

  function spawnBurst(x, y, color) {
    for (let i = 0; i < 10; i++) {
      const a = Math.random() * Math.PI * 2;
      const s = 60 + Math.random() * 140;
      particles.push({ x, y, vx: Math.cos(a) * s, vy: Math.sin(a) * s, life: 0.4, color });
    }
  }

  requestAnimationFrame(stepArcade);
})();
