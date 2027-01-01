// Port of Store.kt: settings + history, always encrypted at rest. Shared by every window.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const path = require("node:path");
const crypto = require("./crypto");
const Models = require("./models");

const MAX = 40;
const SECRET = ["key", "key2", "gkey", "gpt", "orKey", "cxKey"]; // never sent to a page
const IS_MAC = process.platform === "darwin";

const DEF = {
  key2: "", gkey: "", usage: "", asr: false, aiAll: false, googleModel: "", qVoice: "", qText: "",
  key: "", mode: "write", lang: "auto", speaks: "", askedSpeaks: false, deva: false, target: "en",
  stt: Models.DEFAULT_STT, llm: Models.DEFAULT_LLM, chatModel: Models.BACKUP_LLM, baseUrl: "",
  hold: "panel", explainIn: "hinglish", fixWrite: false,
  autoCopy: true, keepHist: true, sounds: false, spell: "",
  dark: false, bubble: true, updates: "auto", autoUpdateTried: "",
  // desktop only
  hotkey: IS_MAC ? "Command+Shift+Space" : "Control+Shift+Space",
  panelKey: IS_MAC ? "Command+Shift+W" : "Control+Shift+W",
  pillPos: "", // where the user left the orb
  pillSize: "100", // percent, 50 to 300
  aiProvider: "gpt", gpt: "", gptModel: "", orKey: "", orModel: "", cxUrl: "", cxKey: "", cxModel: "",
  autostart: true, // a dictation tool must be there after every restart
};

class Store {
  constructor(dir) {
    this.dir = dir;
    this.audioDir = path.join(dir, "audio");
    fs.mkdirSync(this.audioDir, { recursive: true });
    this.listeners = new Set();
    this.settings = this.#read("settings.enc", {});
    this.history = this.#read("history.enc", []);
    this.#migrate();
  }

  #read(name, fallback) {
    const file = path.join(this.dir, name);
    try { return JSON.parse(crypto.decStr(fs.readFileSync(file))); } catch {
      // keep a copy of anything unreadable before it can be written over
      if (fs.existsSync(file)) fs.copyFileSync(file, file + ".bak");
      return fallback;
    }
  }
  #write(name, v) {
    const f = path.join(this.dir, name);
    fs.writeFileSync(f + ".tmp", crypto.encStr(JSON.stringify(v))); // a cut-off write must not lose the old file
    fs.renameSync(f + ".tmp", f);
  }
  #fire() { for (const l of this.listeners) l(); }

  /** Settings saved by older versions that point at models Groq has shut down. */
  #migrate() {
    let changed = false;
    for (const k of ["llm", "chatModel"]) if (Models.DEAD.has(this.settings[k])) { this.settings[k] = Models.DEFAULT_LLM; changed = true; }
    if (Models.DEAD.has(this.settings.stt)) { this.settings.stt = Models.DEFAULT_STT; changed = true; }
    // v5.7: new default text model; older versions also saved rate-limit fallbacks as the pick.
    if ((this.settings.schema ?? 0) < 5) {
      for (const k of ["llm", "chatModel"]) if (String(this.settings[k]).startsWith("openai/gpt-oss")) this.settings[k] = Models.DEFAULT_LLM;
      this.settings.schema = 5;
      changed = true;
    }
    if (this.settings.schema < 6) {
      // GPT-OSS 120B now cleans up dictation: move those still on the old default.
      if (this.settings.llm === Models.BACKUP_LLM) this.settings.llm = Models.DEFAULT_LLM;
      this.settings.schema = 6;
      changed = true;
    }
    // Owner's pick: Write is the default mode.
    if (this.settings.schema < 9) { Object.assign(this.settings, { mode: "write", schema: 9 }); changed = true; }
    // Owner's pick: Write makes no extra AI call to "fix" words.
    if (this.settings.schema < 10) { Object.assign(this.settings, { fixWrite: false, schema: 10 }); changed = true; }
    // v5.2.7: always Auto detect; the Hindi switch alone picks Devanagari or Hinglish.
    const old = this.settings.lang;
    if (old === "hi" || old === "hinglish") { Object.assign(this.settings, { lang: "auto", deva: old === "hi" }); changed = true; }
    if (changed) this.#write("settings.enc", this.settings);
  }

  get(k) { return k in this.settings ? this.settings[k] : DEF[k]; }
  str(k) { return String(this.get(k) ?? ""); }
  bool(k) { return !!this.get(k); }

  put(k, v) {
    this.settings[k] = v;
    this.#write("settings.enc", this.settings);
    this.#fire();
  }

  get apiKey() { return this.str("key"); }
  set apiKey(v) { this.put("key", v); }

  /** "day,voice,text": AI requests answered today, from this device only. */
  /** "day,voice,text;…": AI requests answered in the last 7 days, today first, from this device only. */
  usageDays() {
    const from = new Date(Date.now() - 7 * 86400_000).toLocaleDateString("en-CA");
    return this.str("usage").split(";").map((d) => d.split(",")).filter((d) => d.length === 3 && d[0] > from);
  }

  countUse(voice) {
    const day = new Date().toLocaleDateString("en-CA"), days = this.usageDays();
    const [, v, t] = days.find((d) => d[0] === day) || [day, 0, 0];
    this.put("usage", [[day, +v + (voice ? 1 : 0), +t + (voice ? 0 : 1)], ...days.filter((d) => d[0] !== day)].join(";"));
  }

  /** What is used and what is left, as the providers last reported it. */
  quotaText() {
    const days = this.usageDays(), today = days.filter((d) => d[0] === new Date().toLocaleDateString("en-CA"));
    const sum = (list, i) => list.reduce((n, d) => n + +d[i], 0);
    const left = (k, name) => { const [a, b] = this.str(k).split("/"); return b ? `Groq ${name}: ${a} of ${b} requests left today` : `Groq ${name}: not checked yet`; };
    return [`This device today: ${sum(today, 1)} voice, ${sum(today, 2)} text requests`, `Last 7 days: ${sum(days, 1)} voice, ${sum(days, 2)} text`,
      left("qVoice", "voice"), left("qText", "text"), "Google and ChatGPT don't report what is left."].join("\n");
  }

  /** What the UI may see. The API key itself is never included. */
  publicJson(extra = {}) {
    const o = {};
    for (const k of Object.keys(DEF)) if (!SECRET.includes(k)) o[k] = this.get(k);
    const key = this.apiKey;
    o.hasKey = !!key;
    o.hasBackup = !!this.str("key2");
    o.hasGoogle = !!this.str("gkey");
    o.keyHint = key.length > 8 ? "gsk_…" + key.slice(-4) : "";
    return JSON.stringify({ ...o, ...extra });
  }

  /** Whitelisted and type-checked. The UI can never write the key through this. */
  putFromUi(k, v) {
    if (SECRET.includes(k) || ["usage", "qVoice", "qText"].includes(k) || !(k in DEF)) return false;
    const def = DEF[k];
    if (typeof def === "boolean" && typeof v === "boolean") { this.put(k, v); return true; }
    if (typeof def === "string" && typeof v === "string" && v.length <= 20000) { this.put(k, v); return true; }
    return false;
  }

  /** Correct spellings ("heard = correct" -> "correct"), also used as Whisper vocabulary. */
  vocabulary() {
    const seen = new Set();
    for (const line of this.str("spell").split("\n")) {
      const i = line.indexOf("=");
      const w = (i >= 0 ? line.slice(i + 1) : line).trim();
      if (w && w.length <= 40) seen.add(w);
    }
    return [...seen];
  }

  applySpell(text) {
    let t = text;
    for (const line of this.str("spell").split("\n")) {
      const i = line.indexOf("=");
      if (i <= 0) continue;
      const a = line.slice(0, i).trim();
      const b = line.slice(i + 1).trim();
      if (!a) continue;
      // whole words only: a rule for "blity" must not rewrite "ability"
      const word = a.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
      t = t.replace(new RegExp(`(?<![\\p{L}\\p{M}\\p{N}])${word}(?![\\p{L}\\p{M}\\p{N}])`, "giu"), () => b);
    }
    return t;
  }

  // ---------- history ----------
  historyJson() {
    return JSON.stringify(this.history.map((o) => ({ id: o.id, t: o.t, text: o.text || "", status: o.status || "", err: o.err || "", mode: o.mode || "" })));
  }
  item(id) { const o = this.history.find((x) => x.id === id); return o ? { ...o } : null; }

  addItem(o) {
    this.history.unshift(o);
    while (this.history.length > MAX) {
      const last = this.history.pop();
      fs.rmSync(this.audioPath(last.id), { force: true });
    }
    this.#write("history.enc", this.history);
    this.#fire();
  }
  patchItem(id, fn) {
    const o = this.history.find((x) => x.id === id);
    if (!o) return;
    fn(o);
    this.#write("history.enc", this.history);
    this.#fire();
  }
  removeItem(id) {
    this.history = this.history.filter((x) => x.id !== id);
    this.#write("history.enc", this.history);
    fs.rmSync(this.audioPath(id), { force: true });
    this.#fire();
  }
  clearHistory() {
    this.history = [];
    this.#write("history.enc", this.history);
    for (const f of fs.readdirSync(this.audioDir)) fs.rmSync(path.join(this.audioDir, f), { force: true });
    this.#fire();
  }
  audioPath(id) { return path.join(this.audioDir, `${id}.enc`); }

  onChange(l) { this.listeners.add(l); return () => this.listeners.delete(l); }
}

module.exports = { Store, DEF, MAX };
