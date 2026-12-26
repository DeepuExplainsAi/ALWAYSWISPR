// Port of Models.kt (OCR vision models removed).
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const m = (id, label, note, kind, o = {}) => ({ id, label, note, kind, preview: !!o.preview, web: !!o.web });

const ALL = [
  m("whisper-large-v3", "Whisper Large v3", "Most accurate, best for fast speech", "stt"),
  m("whisper-large-v3-turbo", "Whisper v3 Turbo", "Fastest", "stt"),
  m("qwen/qwen3.8-27b", "Qwen 3.8 27B", "Best for Hinglish, translate and chat (default)", "text", { preview: true }),
  m("openai/gpt-oss-120b", "GPT-OSS 120B", "Backup when the default hits its limit", "text"),
  m("openai/gpt-oss-20b", "GPT-OSS 20B", "Fastest replies", "text"),
  m("qwen/qwen3.6-27b", "Qwen 3.6 27B", "Strong multilingual", "text", { preview: true }),
  m("groq/compound", "Groq Compound", "Searches the web for live answers (250/day)", "text", { web: true }),
  m("groq/compound-mini", "Groq Compound Mini", "Quick web search answers (250/day)", "text", { web: true }),
];

const DEFAULT_STT = "whisper-large-v3";
const FAST_STT = "whisper-large-v3-turbo";
const DEFAULT_LLM = "qwen/qwen3.8-27b";
const BACKUP_LLM = "openai/gpt-oss-120b";

const DEAD = new Set([
  "llama-3.3-70b-versatile", "llama-3.1-8b-instant", "llama3-70b-8192", "llama3-8b-8192",
  "qwen/qwen3-32b", "meta-llama/llama-4-scout-17b-16e-instruct", "meta-llama/llama-4-maverick-17b-128e-instruct",
  "gemma2-9b-it", "mixtral-8x7b-32768", "deepseek-r1-distill-llama-70b", "moonshotai/kimi-k2-instruct",
  "moonshotai/kimi-k2-instruct-0905", "distil-whisper-large-v3-en",
]);

const find = (id) => ALL.find((x) => x.id === id) || null;

let liveIds = null;
const setLive = (ids) => { liveIds = ids && ids.size ? ids : null; };
const usable = (list) => {
  const all = [...new Set(list.filter(Boolean))];
  const live = liveIds ? all.filter((id) => liveIds.has(id)) : all;
  return live.length ? live : all;
};

const STT_RE = /whisper|transcribe|stt/i;
const sttChain = (chosen) => usable([chosen, DEFAULT_STT, FAST_STT, ...(liveIds ? [...liveIds].filter((id) => STT_RE.test(id) && !DEAD.has(id)).sort() : [])]);
const textChain = (chosen) => usable([chosen, DEFAULT_LLM, BACKUP_LLM, ...ALL.filter((x) => x.kind === "text" && !x.web).map((x) => x.id), ...(liveIds ? [...liveIds].filter((id) => !find(id) && !DEAD.has(id) && !NOT_CHAT.test(id)).sort() : [])]);

const NOT_CHAT = /guard|safeguard|orpheus|tts|whisper|transcribe|embed|moderation|playai/i;

function json(live) {
  const out = ALL.map((x) => ({ ...x, live: live ? live.has(x.id) : true }));
  if (live) {
    for (const id of [...live].sort()) {
      if (find(id) || DEAD.has(id)) continue;
      if (/whisper/i.test(id)) out.push({ id, label: id, note: "New on Groq", kind: "stt", preview: true, web: false, live: true });
      else if (!NOT_CHAT.test(id)) out.push({ id, label: id.split("/").pop(), note: "New on Groq", kind: "text", preview: true, web: false, live: true });
    }
  }
  return JSON.stringify(out);
}

// Models that browse the web with Groq's browser_search tool, cheapest first.
const SEARCH = ["openai/gpt-oss-20b", "openai/gpt-oss-120b"];

module.exports = { SEARCH, setLive, ALL, DEFAULT_STT, FAST_STT, DEFAULT_LLM, BACKUP_LLM, DEAD, find, sttChain, textChain, json };
