// Port of Engine.kt.
// Record -> encrypt audio -> Whisper (verbose_json + hallucination filter) -> Guarded LLM cleanup + Cooldown fallback -> custom spellings.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const { randomUUID } = require("node:crypto");
const crypto = require("./crypto");
const Groq = require("./groq");
const Gemini = require("./gemini");
const { GroqError } = Groq;
const Models = require("./models");
const P = require("./prompts");
const Translit = require("./translit");
const TranscriptCore = require("./transcript_core");
const Cooldown = require("./cooldown");
const Parallel = require("./parallel");
const Points = require("./points");
const Asr = require("./asr");
const Ai = require("./ai");

const DELAYS = [1500, 3000, 6000, 10000, 15000];
const HINDI_SCRIPT = /[\u0900-\u097F]/;
const running = new Set();
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

class NoSpeech extends Error {}

/** Set by main.js so tests can run without Electron. */
const env = { online: () => true, delays: DELAYS };

const hasHindiScript = (t) => HINDI_SCRIPT.test(t) || Translit.hasArabic(t);

/** Retries network hiccups and rate limits (waits as long as provider asks, max 20 s per try). */
async function withRetry(onStatus, block) {
  const start = Date.now();
  for (let i = 0; i < env.delays.length; i++) {
    try {
      return await block();
    } catch (e) {
      if (!(e instanceof GroqError) || !e.retryable || Date.now() - start > 45000) throw e; // as on Android
      const wait = Math.max(env.delays[i], Math.min(e.retryAfterMs, 20000));
      onStatus(e.code === 429
        ? `Rate limit, waiting ${Math.round(wait / 1000)}s (${i + 1}/${env.delays.length})…`
        : `Network hiccup, retrying ${i + 1}/${env.delays.length}…`);
      await sleep(wait);
      for (let n = 0; n < 30 && !env.online(); n++) await sleep(1000);
    }
  }
  return block();
}

/** Speech model with cooldown skipping and automatic fallback. */
async function transcribeAny(st, key, audio, lang, prompt, mime) {
  const chosen = st.str("stt");
  const baseUrl = st.str("baseUrl");
  let last = null;
  const blank = new Set();
  for (const [id, m, k] of Cooldown.routes(st, key, Models.sttChain(chosen))) {
    if (blank.has(m)) continue;
    if (blank.size === 2) break; // silence: one second opinion, not the whole list
    try {
      const t = await Groq.transcribe(k, audio, m, lang, prompt, mime, baseUrl, null, st.str("speaks"));
      if (t.trim()) return t;
      blank.add(m); // one model's blank is another's sentence
    } catch (e) {
      if (e instanceof GroqError && e.code === 429) {
        Cooldown.setCooldown(id, e.retryAfterMs, e.isDailyLimit);
        last = e;
        continue;
      }
      if (!(e instanceof GroqError) || !e.modelGone) throw e;
      last = e;
    }
  }
  if (blank.size) return "";
  // Groq's limit is used up: the user's Google key, if there is one. If that fails too, report Groq's error.
  const google = st.str("gkey");
  if (last?.code === 429 && google && !baseUrl) {
    const t = await Gemini.transcribe(google, audio, mime || "audio/webm").catch(() => "");
    if (t) { st.countUse(true); return t; }
  }
  throw last || new GroqError("No speech model available.", false);
}

function whisperPrompt(st, lang) {
  // Auto and English get no example sentence: Whisper copied it into the text and stuck to one language.
  const style = { hinglish: P.HINGLISH_HINT, hi: P.HI_HINT, bho: P.BHOJPURI_HINT }[lang];
  const vocab = [...new Set([...st.vocabulary()])].slice(0, 40).join(", ");
  const p = [style, vocab && `Words: ${vocab}.`].filter(Boolean).join(" ");
  return p.slice(0, 600) || null;
}

/** Text model with CooldownManager skipping + Post-Processing Guardrails. */
async function chatAnyGuarded(st, key, system, rawText, isTranslateMode = false) {
  const chosen = st.str("llm");
  const baseUrl = st.str("baseUrl");
  let last = null;
  const vocab = st.vocabulary().slice(0, 40).join(", ");
  const enrichedSystem = vocab ? `${system}\nCustom vocabulary (preserve exact spelling when spoken): ${vocab}` : system;

  // the user's default AI first, if they asked for it here too; Groq is the backup
  if (st.bool("aiAll")) {
    // the words are already here: a slow AI gets 25 s, then we move on
    const out = await Promise.race([Ai.cleanup(st, enrichedSystem, rawText), sleep(25000)]);
    if (out) return TranscriptCore.applyPostProcessGuards(rawText, out, enrichedSystem, isTranslateMode);
  }
  if (!key) throw new GroqError("Add a Groq key, or make Gemini the default, for this mode.", false);

  for (const [id, m, k] of Cooldown.routes(st, key, Models.textChain(chosen))) {
    try {
      const llmOut = await Groq.chat(k, m, enrichedSystem, rawText, baseUrl, !isTranslateMode);
      const guarded = TranscriptCore.applyPostProcessGuards(rawText, llmOut, enrichedSystem, isTranslateMode);
      return guarded;
    } catch (e) {
      if (e instanceof GroqError && e.code === 429) {
        Cooldown.setCooldown(id, e.retryAfterMs, e.isDailyLimit);
        last = e;
        continue;
      }
      if (!(e instanceof GroqError) || !e.modelGone) throw e;
      last = e;
    }
  }
  throw last || new GroqError("No text model available.", false);
}

/** Guarantees Latin-only output: second LLM pass, then the offline converter. */
async function forceRoman(st, key, text, onStatus) {
  if (!Translit.hasNonLatinIndic(text)) return text;
  const second = await chatAnyGuarded(st, key, P.ROMAN, text).then((r) => r.text || text).catch(() => text);
  return Translit.hasNonLatinIndic(second) ? Translit.toRoman(second) : second;
}

async function shape(st, key, raw, mode, onStatus, heard = false) {
  const lang = st.str("lang");
  const deva = st.bool("deva");
  const fix = st.bool("fixWrite") || heard;
  const fixPrompt = heard ? P.REPAIR_HEARD : P.FIX_ONLY;
  const call = async (prompt, text, isTranslate = false) => {
    const system = heard && !prompt.startsWith(P.REPAIR_HEARD) ? prompt + P.HEARD_NOTE : prompt;
    const ask = () => chatAnyGuarded(st, key, system, text, isTranslate);
    const began = Date.now();
    // translate must succeed; polish gets one more go only for a dropped connection, then types the words
    const res = isTranslate ? await withRetry(onStatus, ask) : await ask().catch((e) => {
      if (!e.retryable || e.code === 429 || Date.now() - began > 4000) throw e;
      return ask();
    });
    return res.isEmptyFiller ? "" : res.text;
  };

  if (mode === "translate") {
    const target = st.str("target");
    const t = await call(P.translate(target), raw, true);
    if (!t) return "";
    return target === "hinglish" ? forceRoman(st, key, t, onStatus) : t;
  }
  if (lang === "bho") {
    let t = raw;
    try {
      if (mode === "polish") t = await call((deva ? P.POLISH_NATIVE : P.POLISH_HINGLISH) + P.BHOJPURI, raw);
      else if (fix) t = await call(fixPrompt + P.BHOJPURI, raw);
    } catch { /* typed as heard */ }
    return deva || !t ? t : forceRoman(st, key, t, onStatus);
  }
  const roman = lang === "hinglish" || ((lang === "auto" || lang === "en") && !deva);
  if (roman) {
    const auto = lang === "auto";
    const needs = auto ? hasHindiScript(raw) : Translit.hasNonLatinIndic(raw);
    const polish = lang === "hinglish" ? P.POLISH_HINGLISH : lang === "en" ? P.POLISH : P.POLISH_AUTO;
    let first = raw;
    try {
      if (mode === "polish") first = await call(polish, raw);
      else if (needs) first = await call(P.ROMAN, raw);
      else if (fix) first = await call(fixPrompt, raw);
    } catch {
      const t = Translit.toRoman(raw);
      return mode === "polish" ? Points.layout(t) : t;
    }
    if (!first) return "";
    if (auto && !hasHindiScript(first)) return first;
    return forceRoman(st, key, first, onStatus);
  }
  const native = lang === "hi" || (lang === "auto" && deva);
  let t = raw;
  try {
    if (mode !== "polish") t = fix ? await call(fixPrompt, raw) : raw;
    else t = await call(native ? P.POLISH_NATIVE : P.POLISH, raw);
  } catch { t = mode === "polish" ? Points.layout(raw) : raw; }
  if (!t) return "";
  if (native && Translit.hasArabic(t)) {
    const src = t;
    t = await call(P.TO_DEVANAGARI, src).catch(() => src);
  }
  return t;
}

const noop = () => {};

/** Edit Mode: transform selected text using a voice command. */
async function editText(st, selectedText, voiceCommand, onStatus = noop) {
  try {
    const key = st.apiKey;
    if (!key) throw new GroqError("Add your Groq / API key in Wispr first.", false, { auth: true });
    const baseUrl = st.str("baseUrl");
    const out = await withRetry(onStatus, async () => {
      let last = null;
      for (const [id, m, k] of Cooldown.routes(st, key, Models.textChain(st.str("llm")))) {
        try {
          const res = await Groq.commandTransform(k, m, selectedText, voiceCommand, P.COMMAND_MODE, baseUrl);
          return TranscriptCore.sanitizePostProcessed(res, selectedText);
        } catch (e) {
          if (e instanceof GroqError && e.code === 429) {
            Cooldown.setCooldown(id, e.retryAfterMs, e.isDailyLimit);
            last = e;
            continue;
          }
          if (!(e instanceof GroqError) || !e.modelGone) throw e;
          last = e;
        }
      }
      throw last || new GroqError("No text model available.", false);
    });
    return { ok: true, text: out || selectedText };
  } catch (e) {
    return { ok: false, text: e instanceof GroqError ? e.message : `Edit failed (${e.constructor.name}).` };
  }
}

/** Transcribe + shape one saved recording. Resolves { ok, text, id }; never throws. */
async function work(st, id, onStatus = noop) {
  if (running.has(id)) return { ok: false, text: "Already working on this one…", id };
  running.add(id);
  try {
    const key = st.apiKey;
    const lang = st.str("lang");
    const local = st.bool("asr") && Asr.available() && Asr.supports(lang);
    const google = st.bool("aiAll") && st.str("aiProvider") === "google" && !!st.str("gkey");
    if (!key && !local && !google) throw new GroqError("Add your Groq / API key in the Wispr app first.", false, { auth: true });
    const item = st.item(id);
    if (!item) throw new GroqError("That recording is gone.", false);
    st.patchItem(id, (o) => { o.status = "pending"; delete o.err; });
    const mode = item.mode || st.str("mode");
    let raw = item.raw || "";
    if (!raw) {
      const f = st.audioPath(id);
      if (!fs.existsSync(f)) throw new GroqError("Audio for this one is missing.", false);
      const audio = crypto.decrypt(fs.readFileSync(f));
      const prompt = whisperPrompt(st, lang);
      const online = async () => {
        if (google) {
          const t = await Gemini.transcribe(st.str("gkey"), audio, item.mime || "audio/webm").catch(() => "");
          if (t) { st.countUse(true); return t; }
        }
        if (!key) throw new GroqError("Couldn't recognise this one. Add a Groq key for online backup.", false, { auth: true });
        return withRetry(onStatus, () => transcribeAny(st, key, audio, lang, prompt, item.mime));
      };
      // the ASR switch: on this computer, online only if that fails. Off: online, this computer when that cannot be reached
      if (local) {
        raw = await Asr.transcribe(audio, lang);
        if (raw?.trim()) st.patchItem(id, (o) => { o.heard = true; });
        if (!raw?.trim()) { onStatus("ASR isn't ready for this one: using online…"); raw = await online(); }
      } else {
        try { raw = await online(); } catch (e) {
          if ((!e.retryable && e.code !== 429) || !Asr.supports(lang)) throw e;
          raw = await Asr.transcribe(audio, lang);
          if (!raw?.trim()) throw e;
        }
      }
      if (!raw.trim()) throw new NoSpeech();
      st.patchItem(id, (o) => { o.raw = raw; });
    }
    let shaped = await shape(st, key, raw, mode, onStatus, !!key && !!st.item(id)?.heard);
    if (mode === "polish") shaped = Parallel.layout(shaped);
    if (!shaped.trim()) throw new NoSpeech();
    const text = st.applySpell(shaped);
    st.patchItem(id, (o) => { o.status = "ok"; o.text = text; delete o.raw; });
    fs.rmSync(st.audioPath(id), { force: true });
    if (!st.bool("keepHist")) st.removeItem(id);
    return { ok: true, text, id };
  } catch (e) {
    if (e instanceof NoSpeech) {
      const msg = "Didn't catch that. Audio saved in Wispr, click Retry there.";
      st.patchItem(id, (o) => { delete o.raw; o.status = "failed"; o.err = msg; });
      return { ok: false, text: msg, id };
    }
    const base = e instanceof GroqError ? e.message : `Something went wrong (${e.constructor.name}).`;
    const msg = e instanceof GroqError && e.auth ? base : `${base} Audio saved, click Retry.`;
    st.patchItem(id, (o) => { o.status = "failed"; o.err = msg; });
    return { ok: false, text: msg, id };
  } finally {
    running.delete(id);
  }
}

async function submit(st, audio, mime, onStatus = noop) {
  const id = randomUUID();
  try {
    fs.writeFileSync(st.audioPath(id), crypto.encrypt(audio));
  } catch {
    return { ok: false, text: "Couldn't save the recording. Try again.", id: "" };
  }
  st.addItem({ id, t: Date.now(), status: "pending", mode: st.str("mode"), mime });
  return work(st, id, onStatus);
}

const retry = (st, id, onStatus = noop) => work(st, id, onStatus);

module.exports = { env, submit, retry, editText, withRetry, transcribeAny, chatAnyGuarded, forceRoman, whisperPrompt };
