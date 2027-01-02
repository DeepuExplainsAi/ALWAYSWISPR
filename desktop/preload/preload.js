// One preload for all three windows (--wispr-kind=main|panel|bubble). It gives each page the same
// synchronous `N.xxx()` API the Android WebView bridge has, so the Android HTML runs unchanged.
// Recording happens here (MediaRecorder); audio goes straight to the main process, the page never sees it.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const { contextBridge, ipcRenderer, webFrame } = require("electron");

const kind = (process.argv.find((a) => a.startsWith("--wispr-kind=")) || "").slice("--wispr-kind=".length);
const MIN_MS = 700;
const MAX_MS = 15 * 60 * 1000;

const micError = (e) => ({
  NotAllowedError: "Microphone is blocked. Turn on microphone access for desktop apps in your system settings.",
  NotFoundError: "No microphone found. Plug one in or pick a default input device.",
  NotReadableError: "Another app is using the microphone. Close it and try again.",
}[e.name] || `Microphone error: ${e.name}: ${e.message}`);

/** Some drivers reject the tuned settings, or have a broken "default" device: try plain audio, then each input. */
async function anyMic(md, first) {
  if (first.name === "NotAllowedError") throw first;
  try { return await md.getUserMedia({ audio: true }); } catch {}
  const inputs = (await md.enumerateDevices()).filter((d) => d.kind === "audioinput");
  for (const d of inputs) {
    try { return await md.getUserMedia({ audio: { deviceId: { exact: d.deviceId } } }); } catch {}
  }
  first.detail = inputs.length
    ? `Windows listed ${inputs.length} input(s) but none would open (${first.name}). Check Sound settings > Input.`
    : "Windows gave Wispr no input device. In Sound settings > Input, enable your microphone and set it as default, then restart Wispr.";
  throw first;
}

/** Quiet speech (same rule as Android's Louder.kt): a 16 kHz WAV turned up, or null if it is loud enough. */
function amplify(pcm, always) { // always: the on-computer recogniser reads only WAV
  const peak = Float32Array.from(pcm, Math.abs).sort()[Math.floor((pcm.length - 1) * 0.995)];
  const quiet = peak > 0 && peak <= 0.25;
  if (!quiet && !always) return null;
  const gain = quiet ? Math.min(0.7 / peak, 10) : 1;
  const wav = new DataView(new ArrayBuffer(44 + pcm.length * 2));
  const tag = (at, s) => [...s].forEach((c, i) => wav.setUint8(at + i, c.charCodeAt(0)));
  tag(0, "RIFF"); tag(8, "WAVEfmt "); tag(36, "data");
  for (const [at, v] of [[4, 36 + pcm.length * 2], [16, 16], [24, 16000], [28, 32000], [40, pcm.length * 2]]) wav.setUint32(at, v, true);
  for (const [at, v] of [[20, 1], [22, 1], [32, 2], [34, 16]]) wav.setUint16(at, v, true);
  pcm.forEach((v, i) => wav.setInt16(44 + i * 2, Math.max(-32768, Math.min(32767, Math.round(v * gain * 32767))), true));
  return wav.buffer;
}

function makeRecorder() {
  let error = "", ready = null, rec = null, stream = null, ctx = null, timer = 0, maxTimer = 0, chunks = [], t0 = 0, lvl = 0, cancelled = false;

  const cleanup = () => {
    clearInterval(timer); clearTimeout(maxTimer); lvl = 0;
    stream?.getTracks().forEach((t) => t.stop());
    ctx?.close().catch(() => {});
    rec = stream = ctx = null;
  };

  // Mono 32 kHz, 64 kbps with auto gain (quiet or distant speech): call-style echo/noise filters smear fast words and make Whisper write wrong ones.
  /** Returns at once (like the Android bridge); mic problems show up in stop(). */
  function start(onMax, onReady, onFail) {
    cancelled = false; chunks = [];
    const md = navigator.mediaDevices;
    ready = md.getUserMedia({ audio: { channelCount: 1, sampleRate: 32000, echoCancellation: false, noiseSuppression: false, autoGainControl: true } })
      .catch((e) => anyMic(md, e))
      .then((s) => {
      if (cancelled) { s.getTracks().forEach((t) => t.stop()); return false; }
      stream = s;
      ctx = new AudioContext();
      const an = ctx.createAnalyser();
      an.fftSize = 512;
      ctx.createMediaStreamSource(s).connect(an);
      const buf = new Uint8Array(an.fftSize);
      timer = setInterval(() => {
        an.getByteTimeDomainData(buf);
        lvl = Math.sqrt(buf.reduce((n, v) => n + ((v - 128) / 128) ** 2, 0) / buf.length); // RMS 0..1
      }, 50);
      rec = new MediaRecorder(s, { mimeType: "audio/webm;codecs=opus", audioBitsPerSecond: 64000 });
      rec.ondataavailable = (e) => e.data.size && chunks.push(e.data);
      rec.start(250);
      t0 = Date.now();
      maxTimer = setTimeout(() => onMax?.(), MAX_MS);
      onReady?.();
      return true;
    }).catch((e) => {
      cleanup();
      error = micError(e);
      if (!cancelled) { ipcRenderer.send("mic:error", e.name, e.detail || e.message); onFail?.(error); }
      return false;
    });
  }

  /** { buf, mime } | { err } */
  async function stop() {
    if (!(await ready)) { cleanup(); return { err: error }; }
    const ms = Date.now() - t0;
    const r = rec;
    if (r.state !== "inactive") await new Promise((done) => { r.onstop = done; r.stop(); }); // it stops by itself when the mic is unplugged
    const type = r.mimeType || "audio/webm";
    cleanup();
    if (ms < MIN_MS) return { err: "Too short. Speak a little longer." };
    const buf = await new Blob(chunks, { type }).arrayBuffer();
    const asr = ipcRenderer.sendSync("asr");
    if (ms <= 5 * 60_000 || (asr && ms <= 12 * 60_000)) { // longer WAV is over the online upload limit
      try {
        // decoding into a 16 kHz context resamples; slice() because decoding empties the buffer it is given
        const loud = amplify((await new OfflineAudioContext(1, 1, 16000).decodeAudioData(buf.slice(0))).getChannelData(0), asr);
        if (loud) return { buf: loud, mime: "audio/wav" };
      } catch {} // keep the original
    }
    return { buf, mime: type.split(";")[0] };
  }

  function cancel() { cancelled = true; ready?.then(cleanup); }
  return { start, stop, cancel, level: () => lvl };
}

const run = (code) => webFrame.executeJavaScript(code).catch(() => {});
const q = JSON.stringify;

if (kind === "bubble") {
  const rec = makeRecorder();
  ipcRenderer.on("rec", async (_e, cmd) => {
    if (cmd === "start") rec.start(() => ipcRenderer.send("bubble:click", "stop"), () => ipcRenderer.send("rec:ready"), (msg) => ipcRenderer.send("rec:fail", msg));
    else if (cmd === "cancel") rec.cancel();
    else if (cmd === "stop") {
      const r = await rec.stop();
      if (r.err) ipcRenderer.send("rec:fail", r.err);
      else ipcRenderer.send("audio", "hotkey", "", r.buf, r.mime);
    }
  });
  contextBridge.exposeInMainWorld("WisprBubble", {
    level: () => rec.level(),
    click: (name) => ipcRenderer.send("bubble:click", name),
    drag: (phase, x, y) => ipcRenderer.send("bubble:drag", phase, x, y),
    on: (cb) => ipcRenderer.on("bubble", (_e, state, msg, scale) => cb(state, msg, scale)),
  });
} else {
  const rec = makeRecorder();
  const cb = (id, ok, data) => run(`window.WisprCb&&WisprCb(${q(id)},${ok},${q(String(data))})`);
  ipcRenderer.on("cb", (_e, id, ok, data) => cb(id, ok, data));
  ipcRenderer.on("status", (_e, id, msg) => run(`window.WisprStatus&&WisprStatus(${q(id)},${q(msg)})`));
  ipcRenderer.on("js", (_e, code) => run(code));

  const SYNC = {
    main: ["getSettings", "setSetting", "models", "refreshModels", "perms", "requestPerm", "notice", "getHistory", "getAudio", "clearHistory", "copy", "share",
      "removeKey", "revealKey", "updateState", "checkUpdate", "startUpdate", "cancelUpdate", "skipUpdate", "openReleasePage",
      "aiState", "aiWanted", "aiPaste", "aiLink", "aiSave", "aiForget"],
    panel: ["getSettings", "setSetting", "models", "hasTarget", "close", "keyboard", "dictate", "insert", "copy",
      "chatHistory", "chatReset", "openApp", "openSupport", "clips", "removeClip", "clearClips"],
  }[kind];
  const ASYNC = { main: ["verifyKey", "testKey", "retry", "aiConnect", "aiTest", "aiModels", "quota"], panel: ["refreshModels", "chat", "searchChat", "understand", "editText"] }[kind];

  const api = {};
  for (const n of SYNC) api[n] = (...a) => ipcRenderer.sendSync("sync", n, a);
  for (const n of ASYNC) api[n] = (...a) => ipcRenderer.send("async", n, a);

  // Recording: the page asks for the same calls as on Android.
  const send = (channel, id, r) => (r.err ? cb(id, false, r.err) : ipcRenderer.send("audio", channel, id, r.buf, r.mime));
  api.level = api.voiceLevel = () => rec.level();
  api.startRec = api.voiceStart = () => { rec.start(); return true; };
  api.cancelRec = api.voiceCancel = () => rec.cancel();
  if (kind === "main") {
    api.stopRec = async (id) => send("dictate", id, await rec.stop());
    api.teachStop = async (id) => send("voice", id, await rec.stop());
  }
  if (kind === "panel") api.voiceStop = async (id) => send("voice", id, await rec.stop());

  contextBridge.exposeInMainWorld(kind === "main" ? "WisprNative" : "WisprPanel", api);
}
