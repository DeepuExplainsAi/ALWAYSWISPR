// Wispr for PC (Electron main process). Three windows share the Android HTML through one bridge:
//   main  = full app (index.html)      panel = mini window (panel.html)      bubble = floating pill while dictating
// A global shortcut starts/stops dictation; the result is pasted into whatever app had focus.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const { app, BrowserWindow, Notification, Tray, Menu, ipcMain, globalShortcut, clipboard, shell, screen, systemPreferences, nativeImage, session, powerMonitor } = require("electron");
const path = require("node:path");
const fs = require("node:fs");
const crypto = require("./crypto");
const { Store } = require("./store");
const Engine = require("./engine");
const Assistant = require("./assistant");
const Ai = require("./ai");
const Groq = require("./groq");
const Asr = require("./asr");
const Gemini = require("./gemini");
const { GroqError } = Groq;
const Models = require("./models");
const Updater = require("./updater");
const { paste } = require("./paste");
const Hook = require("./hook");
const MacUpdate = require("./macupdate");

const ROOT = path.join(__dirname, "..");
const KEY_RE = /^gsk_[A-Za-z0-9_-]{20,200}$/;
const NOTICE = "Copyright © 2026 Deepu Gupta · Licensed under the Apache License 2.0";
const MAC = process.platform === "darwin";
const VERSION = require("../package.json").version;

// Wayland has no global shortcuts unless they go through the desktop portal.
if (process.platform === "linux") app.commandLine.appendSwitch("enable-features", "GlobalShortcutsPortal");

// the name from before the rename: same data folder and keychain entry, so keys, settings and history stay
app.setName("Wispr");
const gotLock = app.requestSingleInstanceLock();
if (!gotLock) app.quit();

let st, tray, mainWin, panelWin, bubbleWin;
let phase = "idle"; // idle | rec | work  (hotkey dictation)
let live = null;    // model ids Groq says this key can use
let upd = { state: "idle", lastCheck: 0 };
let quitting = false;
let hideTimer;

// ---------- windows ----------
function make(kind, file, opts) {
  const w = new BrowserWindow({
    show: false, icon: path.join(ROOT, "build/icon.png"), ...opts,
    webPreferences: { preload: path.join(ROOT, "preload/preload.js"), additionalArguments: [`--wispr-kind=${kind}`], contextIsolation: true, sandbox: false, nodeIntegration: false, backgroundThrottling: false },
  });
  w.kind = kind;
  // a crashed or failed page (GPU reset, sleep/resume, restart) reloads itself instead of staying blank
  w.webContents.on("render-process-gone", () => { if (!w.isDestroyed()) setTimeout(() => !w.isDestroyed() && w.reload(), 300); });
  w.webContents.on("did-fail-load", (_e, code, _d, _u, isMainFrame) => isMainFrame && code !== -3 && setTimeout(() => !w.isDestroyed() && w.loadFile(path.join(ROOT, "renderer", file)), 500));
  w.loadFile(path.join(ROOT, "renderer", file));
  w.webContents.setWindowOpenHandler(({ url }) => { if (/^https:/.test(url)) shell.openExternal(url); return { action: "deny" }; });
  w.webContents.on("will-navigate", (e) => e.preventDefault());
  return w;
}

function showMain() {
  if (!mainWin || mainWin.isDestroyed()) {
    mainWin = make("main", "index.html", { width: 1180, height: 780, minWidth: 900, minHeight: 600, autoHideMenuBar: true, title: "Always Wispr" });
    mainWin.on("close", (e) => { if (!quitting) { e.preventDefault(); mainWin.hide(); mainWin.webContents.executeJavaScript("window.WisprHidden&&WisprHidden()").catch(() => {}); } });
  }
  mainWin.show(); mainWin.focus();
}

function togglePanel() {
  if (panelWin?.isVisible()) return panelWin.hide();
  if (!panelWin || panelWin.isDestroyed()) {
    panelWin = make("panel", "panel.html", { width: 440, height: 660, frame: false, transparent: true, alwaysOnTop: true, resizable: true, skipTaskbar: true, hasShadow: true });
    panelWin.on("hide", () => panelWin.webContents.executeJavaScript("window.WisprPanelTab&&WisprPanelTab('home')").catch(() => {})); // stops its mic
    panelWin.on("blur", () => { if (!panelWin.webContents.isDevToolsOpened() && !panelWin.busy) panelWin.hide(); });
  }
  const d = screen.getDisplayNearestPoint(screen.getCursorScreenPoint()).workArea;
  panelWin.setPosition(Math.round(d.x + (d.width - 440) / 2), Math.round(d.y + Math.max(20, (d.height - 660) / 2)));
  panelWin.show(); panelWin.focus();
}

function makeBubble() {
  bubbleWin = make("bubble", "bubble.html", { width: 120, height: 32, backgroundColor: "#00000000", frame: false, transparent: true, focusable: false, alwaysOnTop: true, skipTaskbar: true, resizable: false, hasShadow: false });
  bubbleWin.setAlwaysOnTop(true, "screen-saver");
  if (MAC) bubbleWin.setVisibleOnAllWorkspaces(true, { visibleOnFullScreen: true });
  bubbleWin.setIgnoreMouseEvents(false);
  watchPillMoves(bubbleWin);
  return bubbleWin;
}

const liveBubble = () => (bubbleWin && !bubbleWin.isDestroyed() ? bubbleWin : makeBubble());

/** Sends to the pill page, waiting for it to finish loading (right after launch or a reload). */
function toBubble(...args) {
  const wc = liveBubble().webContents;
  if (wc.isLoading()) wc.once("did-finish-load", () => wc.send(...args));
  else wc.send(...args);
}

// The orb can be dragged anywhere (up, down, sideways); the place is remembered. The tray menu puts it back.
let programmatic = 0, moveTimer, dragFrom = null, pillBox = { width: 120, height: 32 }; // the size last asked for
const pillScale = () => Math.min(3, Math.max(0.5, (Number(st.str("pillSize")) || 100) / 100));
const pillH = () => Math.round(32 * pillScale());

function pillHome() {
  let saved = null;
  try { saved = JSON.parse(st.str("pillPos")); } catch {}
  if (saved && screen.getAllDisplays().some((d) => saved.cx >= d.workArea.x && saved.cx <= d.workArea.x + d.workArea.width && saved.y >= d.workArea.y && saved.y <= d.workArea.y + d.workArea.height)) return saved;
  const d = screen.getDisplayNearestPoint(screen.getCursorScreenPoint()).workArea;
  return { cx: Math.round(d.x + d.width / 2), y: Math.round(d.y + d.height - pillH() - 36) };
}

function watchPillMoves(w) {
  w.on("move", () => {
    clearTimeout(moveTimer);
    moveTimer = setTimeout(() => {
      if (Date.now() - programmatic < 600 || w.isDestroyed() || !w.isVisible()) return;
      const b = w.getBounds();
      st.put("pillPos", JSON.stringify({ cx: Math.round(b.x + b.width / 2), y: b.y }));
    }, 300);
  });
}

function bubble(state, msg) {
  if (!st.bool("bubble")) return;
  clearTimeout(hideTimer);
  if (state === "hide") {
    toBubble("bubble", "hide");
    hideTimer = setTimeout(() => bubbleWin && !bubbleWin.isDestroyed() && bubbleWin.hide(), 180); // after the fade-out
    return;
  }
  dragFrom = null; // layout changes: end any drag in progress
  const w = Math.round(pillScale() * (state === "rec" || state === "start" ? 120 : Math.min(380, Math.max(150, 90 + String(msg || "").length * 7))));
  const home = pillHome();
  programmatic = Date.now();
  const area = screen.getDisplayNearestPoint({ x: home.cx, y: home.y }).workArea; // a bigger pill must not hang off the screen
  const next = { x: Math.round(home.cx - w / 2), y: Math.min(home.y, area.y + area.height - pillH()), width: w, height: pillH() };
  pillBox = { width: next.width, height: next.height };
  const cur = liveBubble().getBounds();
  if (cur.x !== next.x || cur.y !== next.y || cur.width !== next.width || cur.height !== next.height) bubbleWin.setBounds(next); // same size: no resize, no flicker
  toBubble("bubble", state, msg, pillScale());
  if (!bubbleWin.isVisible()) bubbleWin.showInactive();
  bubbleWin.setAlwaysOnTop(true, "screen-saver"); // some OS / full-screen apps drop the flag when the window is re-shown
  bubbleWin.moveTop();
}

// ---------- dictation by shortcut ----------
function setPhase(p) {
  phase = p;
  // while recording: Esc cancels, Enter stops and types (the pill never takes focus, so these are global)
  if (p === "rec") {
    globalShortcut.register("Escape", act.cancel);
    globalShortcut.register("Return", act.stop);
  } else {
    globalShortcut.unregister("Escape");
    globalShortcut.unregister("Return");
  }
}

let job = 0, stopped = 0;

function toggleDictation() {
  if (phase === "idle") {
    if (!st.apiKey && !(st.bool("asr") && Asr.available())) { showMain(); return; }
    setPhase("rec");
    toBubble("rec", "start");
    bubble("start", "Starting mic…"); // switches to the recording pill once the mic is really open ("rec:ready"), so no first words are lost
  } else if (phase === "rec") {
    stopped = ++job;
    setPhase("work");
    toBubble("rec", "stop");
    bubble("work", "Working…");
  } else if (phase === "work") {
    job++; // a slow or stuck request: the second press gives up waiting, the text still lands in History
    endDictation("Stopped waiting. The text will be copied.", true);
  }
}

function cancelDictation() {
  if (phase !== "rec") return;
  toBubble("rec", "cancel");
  setPhase("idle");
  bubble("hide");
}

function endDictation(msg, err) {
  setPhase("idle");
  if (!msg) return bubble("hide");
  if (err && !st.bool("bubble")) new Notification({ title: "Always Wispr", body: msg }).show(); // no pill to show it on
  bubble(err ? "err" : "work", msg);
  setTimeout(() => { if (phase === "idle") bubble("hide"); }, err ? 4500 : 1400);
}

async function finishDictation(buf, mime) {
  const mine = stopped;
  const r = await Engine.submit(st, Buffer.from(buf), mime, (m) => mine === job && bubble("work", m));
  if (mine !== job) return void (r.ok && clipboard.writeText(r.text)); // given up: keep it, don't paste
  if (!r.ok) return endDictation(r.text, true);
  // a click on the pill can pull the focus to Wispr (macOS, some Linux desktops): hand it back to the app the user was typing in
  if (MAC && bubbleWin && !bubbleWin.isDestroyed() && bubbleWin.isFocused()) { app.hide(); await new Promise((r) => setTimeout(r, 150)); }
  const sent = await paste(r.text, { keepClipboard: st.bool("autoCopy") });
  if (!sent && MAC && !perms().paste) requestPerm("paste");
  endDictation(sent ? "" : MAC && !perms().paste ? "Copied. Allow Accessibility for Always Wispr, then it types by itself." : "Copied. Press Ctrl+V to paste.", !sent);
}

// ---------- shortcuts ----------
// Every shortcut can arrive twice (OS shortcut + system-wide key listener): an action runs once per 350 ms.
const once = (fn) => { let t = 0; return () => { const n = Date.now(); if (n - t > 350) { t = n; fn(); } }; };
const act = { hotkey: once(() => toggleDictation()), panelKey: once(() => togglePanel()), cancel: once(() => cancelDictation()), stop: once(() => phase === "rec" && toggleDictation()) };

function register(acc, fn) {
  try { return globalShortcut.register(acc, fn); } catch { return false; }
}

function bindKeys() {
  globalShortcut.unregister(st.str("hotkey"));
  globalShortcut.unregister(st.str("panelKey"));
  const a = register(st.str("hotkey"), act.hotkey);
  const b = register(st.str("panelKey"), act.panelKey);
  return a && b;
}

/** The OS may not be ready right after login, or may drop shortcuts on wake: keep trying, then tell the user. */
function bindWithRetry(n = 0) {
  if (bindKeys()) return;
  if (n < 10) return void setTimeout(() => bindWithRetry(n + 1), 3000);
  new Notification({ title: "Always Wispr", body: "An Always Wispr shortcut is used by another app. Change it in Settings." }).show();
  showMain();
}

/** Backup path for the shortcuts, active in every app. Needs Accessibility on macOS, X11 on Linux (not Wayland). */
function startKeyListener() {
  const wayland = process.platform === "linux" && !process.env.DISPLAY;
  if (wayland || (MAC && !systemPreferences.isTrustedAccessibilityClient(false))) return;
  Hook.start(
    () => ({ hotkey: st.str("hotkey"), panelKey: st.str("panelKey"), ...(phase === "rec" ? { cancel: "Escape" } : {}) }),
    (name) => act[name](),
  );
}

function rebind() {
  globalShortcut.unregisterAll();
  bindWithRetry();
  startKeyListener();
  setPhase(phase);
}

/** Saves a new shortcut only if the OS lets us take it. */
function setShortcut(key, acc) {
  const old = st.str(key);
  if (acc === old) return true;
  if (acc === st.str(key === "hotkey" ? "panelKey" : "hotkey")) return false;
  globalShortcut.unregister(old);
  if (!register(acc, act[key])) {
    register(old, act[key]);
    return false;
  }
  st.put(key, acc);
  return true;
}

// ---------- start with the computer ----------
function applyAutostart(on) {
  if (!app.isPackaged) return;
  if (process.platform === "linux") {
    const f = path.join(app.getPath("appData"), "autostart", "wispr.desktop");
    try {
      if (!on) return fs.rmSync(f, { force: true });
      fs.mkdirSync(path.dirname(f), { recursive: true });
      const exe = process.env.APPIMAGE || process.execPath;
      fs.writeFileSync(f, `[Desktop Entry]\nType=Application\nName=Always Wispr\nExec="${exe}" --hidden\nIcon=wispr\nTerminal=false\nX-GNOME-Autostart-enabled=true\n`);
    } catch {}
    return;
  }
  const exe = process.env.PORTABLE_EXECUTABLE_FILE; // Windows portable build runs from a temp folder
  app.setLoginItemSettings({ openAtLogin: on, args: ["--hidden"], ...(exe ? { path: exe } : {}) });
}

// ---------- permissions ----------
// Windows reports "not-determined"/"unknown" for desktop apps that can record fine: only an explicit block counts there.
const media = (t) => MAC ? systemPreferences.getMediaAccessStatus(t) === "granted" : process.platform !== "win32" || !["denied", "restricted"].includes(systemPreferences.getMediaAccessStatus(t));
const perms = () => ({ mic: media("microphone"), paste: MAC ? systemPreferences.isTrustedAccessibilityClient(false) : true });

function requestPerm(name) {
  if (name === "mic" && MAC) systemPreferences.askForMediaAccess("microphone");
  else if (name === "paste" && MAC) systemPreferences.isTrustedAccessibilityClient(true);
  const pane = { mic: "Privacy_Microphone", paste: "Privacy_Accessibility" }[name];
  if (MAC && pane) shell.openExternal(`x-apple.systempreferences:com.apple.preference.security?${pane}`);
  else if (process.platform === "win32" && name === "mic") shell.openExternal("ms-settings:privacy-microphone");
}

// ---------- Edit Mode ----------
async function editText(wc, selected, cmd, id) {
  const say = (m) => wc.send("status", id, m);
  const done = (ok, t) => wc.send("cb", id, ok, t);
  say("Transforming text…");
  const r = await Engine.editText(st, selected, cmd, say);
  done(r.ok, r.text);
}

// ---------- updates ----------
// Windows installer and Linux AppImage update inside the app (download, verify, restart into the new version).
// macOS (not code-signed, so electron-updater cannot be used) swaps the .app itself, see macupdate.js.
// Only .deb and the Windows portable exe have no way to replace themselves: those open the release page.
const canSelfUpdate = () => app.isPackaged && ((process.platform === "win32" && !process.env.PORTABLE_EXECUTABLE_FILE) || (process.platform === "linux" && !!process.env.APPIMAGE) || (MAC && !!MacUpdate.appBundle()));
let macApp = "";
let updater;

function pushUpdate() {
  const o = { configured: true, current: VERSION, mode: st.str("updates"), skipped: st.str("skippedUpdate"), page: upd.page || `https://github.com/${Updater.REPO}/releases`, ...upd };
  mainWin?.webContents.send("js", `window.WisprUpdate&&WisprUpdate(${JSON.stringify(JSON.stringify(o))})`);
  return JSON.stringify(o);
}

const setUpd = (patch) => { upd = { ...upd, ...patch }; pushUpdate(); };

/** Lazy: electron-updater is only loaded when an update is really going to be installed. */
function selfUpdater() {
  if (updater) return updater;
  updater = require("electron-updater").autoUpdater;
  updater.autoDownload = false;
  updater.autoInstallOnAppQuit = true; // downloaded but not yet installed: the next normal quit installs it
  updater.on("download-progress", (p) => setUpd({ state: "downloading", progress: Math.round(p.percent || 0) }));
  updater.on("update-downloaded", () => setUpd({ state: "ready", progress: 100 }));
  return updater;
}

/** Download the found release (checksum + size are verified by electron-updater against latest.yml). */
async function downloadUpdate() {
  if (!upd.tag || ["downloading", "ready"].includes(upd.state)) return;
  setUpd({ state: "downloading", progress: 0 });
  const base = `https://github.com/${Updater.REPO}/releases/download/${upd.tag}/`;
  if (MAC) {
    try {
      macApp = await MacUpdate.download(base, (p) => p !== upd.progress && setUpd({ state: "downloading", progress: p }));
      return setUpd({ state: "ready", progress: 100 });
    } catch (e) {
      return setUpd({ state: "error", msg: `Couldn't download the update (${e.message || "network"}). Try again.` });
    }
  }
  try {
    const u = selfUpdater();
    // Pin to the release the check found, so a newer APK-only release can never hide the installer.
    u.setFeedURL({ provider: "generic", url: base });
    const r = await u.checkForUpdates();
    if (!r?.updateInfo || !Updater.newer(r.updateInfo.version, VERSION)) return setUpd({ state: "error", msg: "This release has no installer for your system yet. Try again in a few minutes." });
    await u.downloadUpdate();
  } catch (e) {
    setUpd({ state: "error", msg: `Couldn't download the update (${e.message || "network"}). Try again.` });
  }
}

function installUpdate() {
  setUpd({ state: "installing" });
  quitting = true; // let the hidden windows close
  if (MAC) {
    try { MacUpdate.install(macApp); } catch (e) { quitting = false; return setUpd({ state: "error", msg: `Couldn't install the update (${e.message}).` }); }
    return void setTimeout(() => app.quit(), 300);
  }
  setTimeout(() => { try { selfUpdater().quitAndInstall(true, true); } catch (e) { quitting = false; setUpd({ state: "error", msg: "Couldn't start the installer." }); } }, 400);
}

function startUpdate() {
  if (!canSelfUpdate()) return void shell.openExternal(upd.page || `https://github.com/${Updater.REPO}/releases`);
  if (upd.state === "ready") installUpdate();
  else downloadUpdate();
}

/** The user just opened Wispr: install a ready update, once per version. */
function autoInstall() {
  if (upd.state !== "ready" || phase !== "idle" || st.str("skippedUpdate") === upd.latest || st.str("autoUpdateTried") === upd.latest) return;
  st.put("autoUpdateTried", upd.latest);
  installUpdate();
}

async function checkUpdate(manual, atLaunch) {
  if (!manual && st.str("updates") === "off") return;
  if (["downloading", "ready", "installing"].includes(upd.state)) return pushUpdate();
  setUpd({ state: "checking" });
  try {
    const r = await Updater.check(VERSION);
    if (!r) return setUpd({ state: "uptodate", lastCheck: Date.now() });
    upd = { state: "available", latest: r.version, tag: r.tag, notes: r.notes, page: r.page, size: r.size, lastCheck: Date.now() };
    pushUpdate();
    if (!manual && !mainWin?.isVisible()) new Notification({ title: "Always Wispr", body: `Version ${r.version} is ready. Open Always Wispr to update.` }).on("click", showMain).show();
    if (!manual && st.str("updates") === "auto" && canSelfUpdate()) await downloadUpdate();
    // Just opened and not dictating: install now, once per version. Otherwise it waits for the card button or the next quit.
    if (atLaunch && process.uptime() < 120 && !process.argv.includes("--hidden")) autoInstall();
  } catch (e) {
    setUpd({ state: "error", msg: e.message || "Couldn't check", lastCheck: Date.now() });
  }
}

// ---------- Groq models: follow what Groq serves right now ----------
/** Asks Groq which models this key can use and lets every call, picker and fallback chain follow that list. */
async function syncModels() {
  if (!st.apiKey) return null;
  try {
    live = await Groq.listModels(st.apiKey, st.str("baseUrl"));
    Models.setLive(live);
    // a saved pick that Groq no longer serves moves to the default of its kind
    const fix = (k, def) => { const v = st.str(k); if (live.size && !live.has(v) && live.has(def)) st.put(k, def); };
    fix("stt", Models.DEFAULT_STT); fix("llm", Models.DEFAULT_LLM); fix("chatModel", Models.DEFAULT_LLM); 
    for (const w of [mainWin, panelWin]) w?.webContents.send("js", "window.WisprModelsChanged&&WisprModelsChanged()");
  } catch {}
  return live;
}

// ---------- bridge (same method names as the Android WebView bridges) ----------
const publicSettings = () => st.publicJson({ version: VERSION, owner: "Deepu Gupta", asrOk: Asr.available() });
const reply = (wc, id) => (ok, text) => { if (!wc.isDestroyed()) wc.send("cb", id, ok, text); };
const status = (wc, id) => (m) => { if (!wc.isDestroyed()) wc.send("status", id, m); };

const common = {
  getSettings: publicSettings,
  setSetting(k, v) {
    let value;
    try { value = JSON.parse(v); } catch { return false; }
    if (k === "hotkey" || k === "panelKey") return typeof value === "string" && setShortcut(k, value);
    const ok = st.putFromUi(k, value);
    if (ok && k === "pillSize" && phase === "idle") { // preview
      bubble("work", `Pill size ${Math.round(pillScale() * 100)}%`);
      clearTimeout(hideTimer);
      hideTimer = setTimeout(() => bubble("hide"), 1500);
    }
    if (ok && (k === "asr" || k === "lang") && st.bool("asr")) Asr.warm(st.str("lang"));
    if (ok && k === "autostart") applyAutostart(!!value);
    return ok;
  },
  models: () => Models.json(live),
  copy(text) { clipboard.writeText(String(text)); return true; },
};

const aiState = (note, ok) => JSON.stringify({
  provider: st.str("aiProvider"), gpt: Ai.signedIn(st), or: !!st.str("orKey"), cx: !!st.str("cxUrl"), groq: !!st.apiKey,
  google: !!st.str("gkey"), googleModel: st.str("googleModel"), aiAll: st.bool("aiAll"),
  groqModel: st.str("chatModel"), gptModel: st.str("gptModel"), orModel: st.str("orModel"), cxUrl: st.str("cxUrl"), cxModel: st.str("cxModel"), note, ok,
});
const toPage = (wc, code) => { if (!wc.isDestroyed()) wc.send("js", code); };
const aiJob = async (wc, done, work) => {
  let note = done, ok = true;
  try { await work(); } catch (e) { note = e.message || "Failed"; ok = false; }
  toPage(wc, `window.WisprAi&&WisprAi(${JSON.stringify(aiState(note, ok))})`);
};
const aiBridge = {
  aiState: () => aiState(),
  aiWanted: () => false,
  aiPaste: () => clipboard.readText(),
  aiLink: (url) => { if (String(url).startsWith("https://")) shell.openExternal(url); },
  aiSave(key, value) {
    const v = String(value).trim();
    if (key === "groq") { if (v) st.apiKey = v; }
    else if (key === "groq2") st.put("key2", v);
    else if (key === "google") st.put("gkey", v);
    else if (key === "aiAll") st.put("aiAll", v === "1");
    else if (key === "orKey" || key === "cxKey") { if (v) st.put(key, v); }
    else if (key === "groqModel") { if (v) st.put("chatModel", v); }
    else if (["aiProvider", "googleModel", "gptModel", "orModel", "cxUrl", "cxModel"].includes(key)) st.put(key, v);
  },
  aiForget(id) { for (const k of { gpt: ["gpt"], google: ["gkey"], or: ["orKey"], cx: ["cxUrl", "cxKey", "cxModel"] }[id] || []) st.put(k, ""); },
  aiConnect: (id, wc) => aiJob(wc, "Connected ✓", () => Ai.signIn(st, id, (url) => shell.openExternal(url))),
  aiTest: (id, wc) => aiJob(wc, "Working ✓ the model replied", () => Ai.test(st, id)),
  async quota(id, live, wc) { reply(wc, id)(true, await Ai.quota(st, live)); },
  async aiModels(id, wc) {
    const list = await Ai.models(st, id).catch(() => []);
    toPage(wc, `window.WisprModelList&&WisprModelList(${JSON.stringify(id)},${JSON.stringify(list)})`);
  },
};

let clips;
const bridge = {
  main: {
    ...common,
    ...aiBridge,
    perms: () => JSON.stringify(perms()),
    requestPerm: requestPerm,
    notice: () => NOTICE,
    getHistory: () => st.historyJson(),
    getAudio: (id) => { try { return crypto.decrypt(fs.readFileSync(st.audioPath(id))).toString("base64"); } catch { return ""; } },
    clearHistory: () => st.clearHistory(),
    share: (text) => { clipboard.writeText(String(text)); },
    removeKey: () => { st.apiKey = ""; },
    revealKey: () => st.apiKey,
    updateState: pushUpdate,
    checkUpdate: () => { checkUpdate(true); },
    startUpdate,
    cancelUpdate: () => { try { updater?.cancellationToken?.cancel(); } catch {} if (upd.state !== "ready") setUpd({ state: "available", progress: 0 }); },
    skipUpdate: (v) => { st.put("skippedUpdate", String(v).slice(0, 40)); },
    openReleasePage: () => { shell.openExternal(upd.page || `https://github.com/${Updater.REPO}/releases`); },
    async verifyKey(k, id, wc) {
      const done = reply(wc, id);
      const key = Groq.cleanKey(k);
      if (!key.startsWith("gsk_")) return done(false, "That doesn't look like a Groq key. It should start with gsk_");
      if (!KEY_RE.test(key)) return done(false, `This key looks cut off or has extra characters (${key.length} chars). Copy it again from console.groq.com/keys.`);
      try {
        await Groq.verify(key);
        st.apiKey = key; done(true, "ok"); syncModels();
      } catch (e) {
        if (e instanceof GroqError && e.retryable) { st.apiKey = key; done(true, "saved-unverified"); } // offline / Groq busy: first dictation re-checks
        else done(false, e.message || "Couldn't verify the key");
      }
    },
    async testKey(id, which, wc) {
      const done = reply(wc, id);
      try { await (which === "gkey" ? Gemini.verify(st.str(which)) : Groq.verify(which ? st.str(which) : st.apiKey, st.str("baseUrl") || undefined)); done(true, "ok"); }
      catch (e) { e instanceof GroqError && e.retryable ? done(true, "unreachable") : done(false, e.message || "Couldn't verify the key"); }
    },
    async retry(itemId, id, wc) {
      const r = await Engine.retry(st, itemId, status(wc, id));
      reply(wc, id)(r.ok, r.text);
    },
    refreshModels: () => { syncModels(); },
  },
  panel: {
    ...common,
    hasTarget: () => true,
    close: () => panelWin.hide(),
    keyboard: () => {},
    chatHistory: () => Assistant.historyJson(),
    chatReset: () => Assistant.reset(),
    openApp: () => { panelWin.hide(); showMain(); },
    openSupport: () => {
      panelWin.hide(); showMain();
      const wc = mainWin.webContents, go = () => wc.send("js", "window.WisprSupport&&WisprSupport()");
      wc.isLoading() ? wc.once("did-finish-load", go) : go();
    },
    dictate() { panelWin.hide(); setTimeout(() => phase === "idle" && toggleDictation(), 250); },
    insert(text) { panelWin.hide(); setTimeout(() => paste(String(text), { keepClipboard: st.bool("autoCopy") }), 350); },
    async refreshModels(id, wc) {
      const done = reply(wc, id);
      if (!st.apiKey) return done(false, "Add your Groq key in the Always Wispr app first.");
      try { live = await Groq.listModels(st.apiKey, st.str("baseUrl")); Models.setLive(live); done(true, Models.json(live)); } catch (e) { done(false, e.message || "Couldn't load models"); }
    },
    async chat(text, id, wc) {
      const r = await Assistant.chat(st, text, status(wc, id));
      reply(wc, id)(r.ok, r.text);
    },
    async searchChat(text, id, wc) {
      const r = await Assistant.chat(st, text, status(wc, id), true);
      reply(wc, id)(r.ok, r.text);
    },
    clips: () => JSON.stringify(clips.list()),
    removeClip: (text) => clips.remove(text),
    clearClips: () => clips.clear(),
    understand: (mode, id, wc) => understand(wc, id),
    editText: (sel, cmd, id, wc) => editText(wc, sel, cmd, id),
  },
};

const kindOf = (e) => BrowserWindow.fromWebContents(e.sender)?.kind;

ipcMain.on("asr", (e) => { e.returnValue = st.bool("asr"); });

ipcMain.on("sync", (e, name, args) => {
  const fn = bridge[kindOf(e)]?.[name];
  try { e.returnValue = fn ? fn(...args) : null; } catch { e.returnValue = null; }
});

ipcMain.on("async", (e, name, args) => {
  const fn = bridge[kindOf(e)]?.[name];
  if (fn) Promise.resolve(fn(...args, e.sender)).catch(() => {});
});

ipcMain.on("audio", async (e, channel, id, buf, mime) => {
  const audio = Buffer.from(buf);
  if (channel === "hotkey") return finishDictation(audio, mime);
  const wc = e.sender;
  if (channel === "dictate") {
    const r = await Engine.submit(st, audio, mime, status(wc, id));
    reply(wc, id)(r.ok, r.text);
  } else if (channel === "voice") {
    const r = await Assistant.transcribe(st, audio, mime, status(wc, id));
    reply(wc, id)(r.ok, r.text);
  }
});

ipcMain.on("bubble:click", (_e, what) => (what === "stop" ? toggleDictation() : cancelDictation()));
ipcMain.on("rec:ready", () => { if (phase === "rec") bubble("rec"); });
ipcMain.on("bubble:drag", (_e, ph, x, y) => {
  if (!bubbleWin || bubbleWin.isDestroyed()) return;
  if (ph === "start") dragFrom = { x, y, b: bubbleWin.getBounds() };
  else if (ph === "end") dragFrom = null;
  // setBounds with the starting size: setPosition alone grows the window on scaled Windows displays
  else if (dragFrom) bubbleWin.setBounds({ ...pillBox, x: Math.round(dragFrom.b.x + x - dragFrom.x), y: Math.round(dragFrom.b.y + y - dragFrom.y) });
});
ipcMain.on("mic:error", (_e, name, detail) => {
  if (name === "NotAllowedError") return requestPerm("mic");
  if (name !== "NotFoundError") return;
  new Notification({ title: "Always Wispr can't find a microphone", body: detail }).show();
  if (process.platform === "win32") shell.openExternal("ms-settings:sound");
});
ipcMain.on("rec:fail", (_e, msg) => endDictation(msg, true));

// ---------- start ----------
function makeTray() {
  tray = new Tray(nativeImage.createFromPath(path.join(ROOT, "build/tray.png")));
  tray.setToolTip("Always Wispr");
  tray.setContextMenu(Menu.buildFromTemplate([
    { label: "Dictate", click: toggleDictation },
    { label: "Mini window", click: togglePanel },
    { label: "Open Always Wispr", click: showMain },
    { label: "Reset orb position", click: () => st.put("pillPos", "") },
    { type: "separator" },
    { label: "Quit", click: () => app.quit() },
  ]));
  tray.on("click", showMain);
}

global.wispr = { togglePanel, toggleDictation }; // used by scripts/smoke.js
app.on("second-instance", () => { showMain(); autoInstall(); });
app.on("before-quit", () => { quitting = true; });
app.on("will-quit", () => globalShortcut.unregisterAll());
app.on("window-all-closed", () => {}); // lives in the tray

if (gotLock) app.whenReady().then(() => {
  crypto.init(app.getPath("userData"), require("electron").safeStorage);
  st = new Store(app.getPath("userData"));
  Groq.usage.on = (voice) => st.countUse(voice);
  Groq.usage.left = (voice, left) => st.put(voice ? "qVoice" : "qText", left);
  Asr.init(app.getPath("userData"));
  if (st.bool("asr")) Asr.warm(st.str("lang"));
  clips = require("./clips").make(app.getPath("userData"), clipboard);
  setInterval(() => clips.poll(), 1000); // desktop systems have no "clipboard changed" event
  Engine.env.online = () => require("electron").net.isOnline();
  st.onChange(() => mainWin?.webContents.send("js", "window.WisprHistoryChanged&&WisprHistoryChanged()"));

  const allow = new Set(["media", "display-capture"]);
  session.defaultSession.setPermissionRequestHandler((_wc, p, cb) => cb(allow.has(p)));
  session.defaultSession.setPermissionCheckHandler((_wc, p) => allow.has(p));

  makeBubble();
  applyAutostart(st.bool("autostart")); // keeps the entry valid after updates / moving the app
  bindWithRetry();
  startKeyListener();
  try { makeTray(); } catch {} // no tray (some Linux desktops, missing icon) must never take the shortcut and pill down
  if (!process.argv.includes("--hidden") || !st.apiKey) showMain();
  for (const ev of ["resume", "unlock-screen"]) powerMonitor.on(ev, () => setTimeout(rebind, 1500));
  screen.on("display-added", () => bubbleWin?.hide());
  syncModels();
  setInterval(syncModels, 6 * 3600 * 1000);
  setTimeout(() => checkUpdate(false, true), 3000);
  setInterval(() => checkUpdate(false), 6 * 3600 * 1000);
  powerMonitor.on("resume", () => { syncModels(); setTimeout(() => checkUpdate(false), 5000); });
});
