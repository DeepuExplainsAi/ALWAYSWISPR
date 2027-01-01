// Port of Groq.kt.
// Supports Groq (default) or any OpenAI-compatible provider (OpenAI, Ollama, LM Studio).
// Uses verbose_json + TranscriptCore hallucination filtering and CooldownManager rate-limit header parsing.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const TranscriptCore = require("./transcript_core");
const Cooldown = require("./cooldown");

const DEFAULT_BASE = "https://api.groq.com/openai/v1/";

function resolveBase(customBase) {
  const envBase = process.env.WISPR_GROQ_BASE;
  if (envBase) return envBase.endsWith("/") ? envBase : envBase + "/";
  const t = String(customBase || "").trim();
  if (!t) return DEFAULT_BASE;
  return t.endsWith("/") ? t : t + "/";
}

class GroqError extends Error {
  /** o: auth, modelGone, badParam, code, retryAfterMs, isDailyLimit */
  constructor(message, retryable, o = {}) {
    super(message);
    this.retryable = retryable;
    this.auth = !!o.auth;
    this.modelGone = !!o.modelGone;
    this.badParam = !!o.badParam;
    this.code = o.code || 0;
    this.retryAfterMs = o.retryAfterMs || 0;
    this.isDailyLimit = !!o.isDailyLimit;
  }
}

/** Cleans whatever the user pasted: spaces, zero-width chars, quotes, a leading "Bearer ", markdown-escaped "gsk\_". */
function cleanKey(input) {
  let k = String(input).replaceAll("\\_", "_").replace(/[\s\u200B-\u200F\u2060\uFEFF\u00A0"'`“”‘’<>]/g, "");
  if (/^bearer/i.test(k)) k = k.slice(6);
  const i = k.indexOf("gsk_");
  if (i > 0) k = k.slice(i);
  return [...k].filter((c) => c.charCodeAt(0) >= 33 && c.charCodeAt(0) <= 126).join("");
}

/** "2", "1.5", "7m2.5s", "300ms" -> milliseconds (Groq uses all of these). */
function parseWait(v) {
  return Cooldown.parseDurationMs(v) || 0;
}

const usage = { on: () => {}, left: () => {} }; // the app counts answered requests

async function exec(path, init, customBase, ms = 180000) {
  let res, body;
  try {
    res = await fetch(resolveBase(customBase) + path, { ...init, signal: AbortSignal.timeout(ms) });
    body = await res.text();
  } catch {
    throw new GroqError("Couldn't reach AI provider. Check your internet.", true);
  }
  const left = res.headers?.get("x-ratelimit-remaining-requests"), limit = res.headers?.get("x-ratelimit-limit-requests");
  if (left && limit) usage.left(path.endsWith("transcriptions"), `${left}/${limit}`);
  if (res.ok) {
    if (path.endsWith("transcriptions")) usage.on(true); else if (path.endsWith("completions")) usage.on(false);
    return body;
  }
  const code = res.status;
  let wait = 0;
  let isDaily = false;
  if (code === 429) {
    const rl = Cooldown.parseRateLimit(res.headers);
    wait = rl.ms;
    isDaily = rl.isDaily;
  }
  let err = null;
  try { err = JSON.parse(body).error; } catch { /* not json */ }
  const apiMsg = err?.message || "";
  const apiCode = String(err?.code || "");
  const low = apiMsg.toLowerCase();
  const modelIssue = apiCode.includes("model") || (low.includes("model") &&
    ["decommission", "does not exist", "not found", "no longer", "not have access", "not supported"].some((s) => low.includes(s)));
  const dailyFlag = isDaily || low.includes("per day") || low.includes("tpd") || low.includes("rpd");

  if (code === 401) throw new GroqError(`Provider didn't accept this key (401). ${apiMsg || "It may be deleted or mistyped."}`, false, { auth: true, code });
  if (code === 403) throw new GroqError(`Provider blocked the request (403). ${apiMsg || "Your account or network may be restricted."} Turn off VPN / try another network.`, false, { auth: true, code });
  if (code === 429 && dailyFlag)
    throw new GroqError(`Daily free limit used up.${wait > 60000 ? ` Try again in ${Math.floor(wait / 3600000)}h ${Math.floor(wait / 60000) % 60}m.` : ""}`, false, { code, retryAfterMs: wait, isDailyLimit: true });
  if (code === 429) throw new GroqError("Free-plan rate limit hit, cooling down…", true, { code, retryAfterMs: wait, isDailyLimit: false });
  if (code === 413) throw new GroqError("Too big for provider. Try a shorter recording / smaller text.", false, { code });
  if (code === 408 || (code >= 500 && code <= 599)) throw new GroqError("Provider is busy right now.", true, { code });
  if ((code === 404 || code === 400) && modelIssue) throw new GroqError(apiMsg || "Model not available.", false, { modelGone: true, code });
  if (code === 400 && ["reasoning", "property", "unsupported", "unknown"].some((s) => low.includes(s)))
    throw new GroqError(apiMsg || "Provider rejected an option.", false, { badParam: true, code });
  throw new GroqError(apiMsg || `Provider error ${code}`, false, { code });
}

const auth = (key) => ({ Authorization: `Bearer ${key}` });
const get = (key, path, customBase) => exec(path, { method: "GET", headers: auth(key) }, customBase);
const postJson = (key, path, body, customBase, ms) => exec(path, { method: "POST", headers: { ...auth(key), "Content-Type": "application/json" }, body: JSON.stringify(body) }, customBase, ms);

const verify = (key, customBase) => get(key, "models", customBase);

async function listModels(key, customBase) {
  let data;
  try { data = JSON.parse(await get(key, "models", customBase)).data; } catch (e) {
    if (e instanceof GroqError) throw e;
    throw new GroqError("Provider sent a bad model list.", true);
  }
  return new Set((data || []).filter((o) => o.active !== false && o.id).map((o) => o.id));
}

async function transcribe(key, audio, model, lang, prompt, mime = "audio/webm", customBase, force = null, speaks = "") {
  const f = new FormData();
  f.append("file", new Blob([audio], { type: mime }), `speech.${mime.includes("mp4") ? "m4a" : mime.includes("wav") ? "wav" : "webm"}`);
  f.append("model", model);
  f.append("response_format", TranscriptCore.responseFormat(model));
  f.append("temperature", "0");
  const wl = force || (lang === "bho" ? "hi" : ["auto", "or", "en", "hi", "hinglish"].includes(lang) ? null : lang);
  if (wl) f.append("language", wl);
  if (prompt && prompt.trim()) f.append("prompt", prompt);
  const body = await exec("audio/transcriptions", { method: "POST", headers: auth(key), body: f }, customBase, Math.min(180000, 20000 + Math.ceil(audio.length / 8))); // allows an 8 KB/s uplink
  const again = !force && TranscriptCore.retryLanguage(body, lang, speaks);
  if (again) return transcribe(key, audio, model, lang, prompt, mime, customBase, again);
  try {
    return TranscriptCore.parseTranscriptionResponse(body, prompt);
  } catch {
    throw new GroqError("Provider sent a bad transcription reply.", true);
  }
}

async function complete(key, model, messages, temperature, maxTokens, customBase, ms) {
  try {
    return await completeOnce(key, model, messages, temperature, maxTokens, true, customBase, ms);
  } catch (e) {
    if (e instanceof GroqError && e.badParam) return completeOnce(key, model, messages, temperature, maxTokens, false, customBase, ms);
    throw e;
  }
}

/** A chat answer that looks things up on the web first. */
async function search(key, model, messages, customBase) {
  const ask = async (tool_choice) => {
    const p = { model, messages, reasoning_effort: "low", max_completion_tokens: 900, tool_choice, tools: [{ type: "browser_search" }] };
    return reply(await postJson(key, "chat/completions", p, customBase)).replace(/【[^】]*】|\*\*/g, "");
  };
  // "required" is refused when there is nothing to look up (a song, a message).
  try { return await ask("required"); }
  catch (e) { if (String(e.message).includes("did not call a tool")) return ask("auto"); throw e; }
}

async function completeOnce(key, model, messages, temperature, maxTokens, extras, customBase, ms) {
  const p = { model, messages, temperature, max_completion_tokens: maxTokens };
  if (extras) {
    if (model.startsWith("openai/gpt-oss")) p.reasoning_effort = model.endsWith("120b") ? "medium" : "low";
    if (model.startsWith("qwen/")) p.reasoning_format = "hidden";
  }
  return reply(await postJson(key, "chat/completions", p, customBase, ms));
}

function reply(body) {
  let out;
  try { out = JSON.parse(body).choices[0].message.content ?? ""; } catch { throw new GroqError("Provider sent a bad reply.", true); }
  const clean = out.replace(/<think>[\s\S]*?<\/think>/g, "").trim();
  if (!clean) throw new GroqError("Provider sent an empty reply.", true);
  return clean;
}

/** Dictation clean-up / translation: one system prompt + the dictated text. */
async function chat(key, model, system, text, customBase, quick) {
  const msgs = [
    { role: "system", content: system },
    { role: "user", content: `<dictation>\n${text}\n</dictation>` },
  ];
  const maxOut = Math.min(4096, text.length * 2 + 1536);
  const ms = quick ? Math.min(25000, 12000 + text.length * 5) : 45000;
  return complete(key, model, msgs, 0.1, maxOut, customBase, ms);
}

/** Edit Mode: transform selected text according to a voice command. */
async function commandTransform(key, model, selectedText, voiceCommand, commandPrompt, customBase) {
  const msgs = [
    { role: "system", content: commandPrompt },
    { role: "user", content: `SELECTED_TEXT:\n${selectedText}\n\nVOICE_COMMAND:\n${voiceCommand}` },
  ];
  const maxOut = Math.min(4096, Math.max(512, selectedText.length * 2 + 768));
  return complete(key, model, msgs, 0.2, maxOut, customBase);
}

module.exports = { usage, search,
  DEFAULT_BASE,
  resolveBase,
  GroqError,
  cleanKey,
  parseWait,
  verify,
  listModels,
  transcribe,
  complete,
  chat,
  commandTransform,
};
