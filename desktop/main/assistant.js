// Port of Assistant.kt (OCR removed).
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const Groq = require("./groq");
const { GroqError } = Groq;
const Models = require("./models");
const P = require("./prompts");
const Engine = require("./engine");
const Ai = require("./ai");
const Cooldown = require("./cooldown");

const MAX_CHARS = 9000;
const MAX_TURNS = 24;
const turns = [];

const historyJson = () => JSON.stringify(turns);
const reset = () => { turns.length = 0; };
const style = (st) => st.str("explainIn") || ({ hi: "hi", hinglish: "hinglish" }[st.str("lang")] || "en");

function trimmed() {
  const out = []; let total = 0;
  for (let i = turns.length - 1; i >= 0; i--) {
    total += turns[i].text.length;
    if (total > MAX_CHARS) break;
    out.unshift(turns[i]);
  }
  return out;
}

async function run(st, block) {
  try {
    const key = st.apiKey;
    if (!key) throw new GroqError("Add your Groq / API key in the Wispr app first.", false, { auth: true });
    return { ok: true, text: await block(key) };
  } catch (e) {
    return { ok: false, text: e instanceof GroqError ? e.message : `Something went wrong (${e.constructor.name}).` };
  }
}

async function completeAny(st, key, pref, chain, msgs, maxTokens) {
  const baseUrl = st.str("baseUrl");
  let last = null;
  let gone = false; // only a removed model replaces the saved choice
  for (const [id, m, k] of Cooldown.routes(st, key, chain)) {
    try {
      const out = await Groq.complete(k, m, msgs, 0.4, maxTokens, baseUrl);
      if (gone && m !== st.str(pref) && !baseUrl) st.put(pref, m);
      return out;
    } catch (e) {
      if (e instanceof GroqError && e.code === 429) {
        Cooldown.setCooldown(id, e.retryAfterMs, e.isDailyLimit);
        last = e;
        continue;
      }
      if (!(e instanceof GroqError) || !e.modelGone) throw e;
      if (m === st.str(pref)) gone = true;
      last = e;
    }
  }
  throw last || new GroqError("No model available.", false);
}

/** The Search button: only models that can really browse, so an answer from memory never passes as a search. */
async function searchAny(st, key, msgs) {
  let last = null;
  for (const [id, m, k] of Cooldown.routes(st, key, Models.SEARCH)) {
    try {
      return await Groq.search(k, m, msgs, st.str("baseUrl"));
    } catch (e) {
      if (!(e instanceof GroqError)) throw e;
      if (e.code === 429) Cooldown.setCooldown(id, e.retryAfterMs, e.isDailyLimit);
      else if (!e.modelGone) throw e;
      last = e;
    }
  }
  throw last || new GroqError("Web search isn't available for this key.", false);
}

async function chat(st, userText, onStatus, search = false) {
  const q = String(userText || "").trim().slice(0, 6000);
  if (!q) return { ok: false, text: "Type or say something first." };
  return run(st, async (key) => {
    const msgs = [
      { role: "system", content: P.chatSystem(style(st)) + ` Today is ${new Date().toDateString()}.` },
      ...trimmed().map((t) => ({ role: t.role, content: t.text })),
      { role: "user", content: q },
    ];
    const answer = await Ai.chat(st, msgs, search, () => Engine.withRetry(onStatus, async () => {
      // a key or server without web search still gets an answer
      if (search) try { return await searchAny(st, key, Ai.searching(msgs)); } catch (e) { if (e.retryable) throw e; }
      return completeAny(st, key, "chatModel", Models.textChain(st.str("chatModel")), msgs, 2048);
    }));
    turns.push({ role: "user", text: q }, { role: "assistant", text: answer });
    while (turns.length > MAX_TURNS) turns.shift();
    return answer;
  });
}

/** Voice -> text for the chat box (uses verbose_json hallucination filter). */
const transcribe = (st, audio, mime, onStatus) => run(st, async (key) => {
  const lang = st.str("lang");
  const raw = await Engine.withRetry(onStatus, () => Engine.transcribeAny(st, key, audio, lang, Engine.whisperPrompt(st, lang), mime));
  if (!raw.trim()) throw new GroqError("Didn't catch that. Try again.", false);
  const roman = lang === "hinglish" || ((lang === "auto" || lang === "en") && !st.bool("deva"));
  const t = roman ? await Engine.forceRoman(st, key, raw, onStatus) : raw;
  return st.applySpell(t);
});

module.exports = { historyJson, reset, chat, transcribe };
