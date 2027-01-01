// AI providers for Ask AI: ChatGPT (signed in like OpenAI's Codex CLI), OpenRouter, any OpenAI-compatible server.
// Port of Ai.kt. Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const http = require("http");
const crypto = require("crypto");
const Groq = require("./groq");
const { SEARCH_NOTE } = require("./prompts.generated");
const { GroqError } = Groq;

const AUTH = "https://auth.openai.com/oauth/";
const CODEX = "https://chatgpt.com/backend-api/codex/";
const CLIENT = "app_EMoamEEZ73f0CkXaXp7hrann";
const OPENROUTER = "https://openrouter.ai/api/v1/";
const RETURN = "http://localhost:1455/auth/callback";
const NAMES = { gpt: "ChatGPT", or: "OpenRouter", cx: "Your provider", google: "Gemini" };

async function send(url, init) {
  let r;
  try { r = await fetch(url, { signal: AbortSignal.timeout(120000), ...init }); }
  catch { throw new GroqError("Couldn't reach the AI server. Check your internet.", true); }
  const body = await r.text();
  if (!r.ok) throw new GroqError(`Sign-in or AI error ${r.status}: ${body.slice(0, 200)}`, false, { code: r.status });
  return body;
}

const signedIn = (st) => !!st.str("gpt");
const ready = (st, id) => (id === "gpt" ? signedIn(st) : id === "or" ? !!st.str("orKey") : id === "google" ? !!st.str("gkey") : id === "cx" && !!st.str("cxUrl"));

const token = async (form) => JSON.parse(await send(AUTH + "token", { method: "POST", body: new URLSearchParams(form) }));
const save = (st, t, account, refresh) => st.put("gpt", JSON.stringify({
  access: t.access_token, refresh: t.refresh_token || refresh, account, until: Date.now() + ((t.expires_in || 3600) - 60) * 1000,
}));

let refreshing = null; // refresh tokens rotate: one at a time
async function session(st) {
  const s = JSON.parse(st.str("gpt"));
  if (Date.now() < s.until) return s;
  refreshing ||= token({ grant_type: "refresh_token", client_id: CLIENT, refresh_token: s.refresh })
    .then((t) => save(st, t, s.account, s.refresh)).finally(() => { refreshing = null; });
  await refreshing;
  return JSON.parse(st.str("gpt"));
}

async function codex(st, path, init = {}) {
  const s = await session(st);
  return send(CODEX + path, { ...init, headers: {
    Authorization: `Bearer ${s.access}`, "chatgpt-account-id": s.account, originator: "wispr",
    "OpenAI-Beta": "responses=experimental", "Content-Type": "application/json",
  } });
}

const ids = (body) => JSON.parse(body).data.map((m) => m.id.replace(/^models\//, ""))
  .filter((m) => m.startsWith("gemini") && !/tts|image|transcribe|omni|embedding|live|computer|robotics/.test(m));

async function models(st, id) {
  if (id === "groq" ? !st.apiKey : !ready(st, id) && id !== "or") return [];
  if (id === "gpt") return JSON.parse(await codex(st, "models?client_version=0.180.0")).models.filter((m) => m.visibility === "list").map((m) => m.slug);
  if (id === "groq") return [...await Groq.listModels(st.apiKey, st.str("baseUrl"))].filter((m) => !/whisper|tts|guard/.test(m)).sort();
  if (id === "google") return ids(await send(GOOGLE + "models", { headers: { Authorization: `Bearer ${st.str("gkey")}` } }));
  const url = id === "or" ? OPENROUTER + "models" : st.str("cxUrl").replace(/\/+$/, "") + "/models";
  const key = id === "cx" ? st.str("cxKey") : "";
  const all = JSON.parse(await send(url, { headers: key ? { Authorization: `Bearer ${key}` } : {} })).data;
  const paid = (m) => (id === "or" ? !(m.pricing?.prompt === "0" && m.pricing?.completion === "0") : !m.id.endsWith(":free"));
  return all.sort((a, b) => paid(a) - paid(b) || a.id.localeCompare(b.id)).map((m) => m.id); // free ones first
}

/** The text of a finished response stream. A stream that did not complete is a failure. */
function read(stream) {
  let out = "", done = false;
  for (const line of stream.split("\n")) {
    if (!line.startsWith("data:")) continue;
    let e;
    try { e = JSON.parse(line.slice(5)); } catch { continue; }
    if (e.type === "response.output_text.delta") out += e.delta;
    else if (e.type === "response.completed") done = true;
    else if (["response.failed", "response.incomplete", "error"].includes(e.type)) throw new GroqError("ChatGPT could not finish (plan limit reached?).", false);
  }
  if (!done || !out.trim()) throw new GroqError("ChatGPT sent no answer.", true);
  return out.trim();
}

/** The same messages, told to search: only for calls that really can. */
const searching = (msgs) => msgs.map((m) => (m.role === "system" ? { ...m, content: m.content + SEARCH_NOTE } : m));

const GOOGLE = "https://generativelanguage.googleapis.com/v1beta/openai/";
const GOOGLE_MODEL = "gemini-flash-lite-latest";

async function ask(st, id, msgs, search) {
  if (id === "gpt") {
    if (search) msgs = searching(msgs);
    const model = st.str("gptModel") || (await models(st, "gpt"))[0];
    return read(await codex(st, "responses", { method: "POST", body: JSON.stringify({
      model, store: false, stream: true,
      instructions: msgs.filter((m) => m.role === "system").map((m) => m.content).join("\n") || "You are a helpful assistant.",
      input: msgs.filter((m) => m.role !== "system").map((m) => ({ type: "message", role: m.role,
        content: [{ type: m.role === "assistant" ? "output_text" : "input_text", text: m.content }] })),
      ...(search ? { tools: [{ type: "web_search" }] } : {}),
    }) }));
  }
  if (id === "google") return Groq.complete(st.str("gkey"), st.str("googleModel") || GOOGLE_MODEL, msgs, 0, 4096, GOOGLE);
  const url = id === "or" ? OPENROUTER : st.str("cxUrl").replace(/\/*$/, "/");
  const key = st.str(id === "or" ? "orKey" : "cxKey");
  const picked = st.str("orModel") || "openrouter/free";
  const online = search && !/(:|\/)free$/.test(picked); // web search costs credits
  if (id === "or" && online) msgs = searching(msgs);
  const model = id === "or" ? picked + (online ? ":online" : "") : st.str("cxModel");
  const body = await send(url + "chat/completions", { method: "POST",
    headers: { "Content-Type": "application/json", ...(key ? { Authorization: `Bearer ${key}` } : {}) },
    body: JSON.stringify({ model, messages: msgs, ...(id === "or" ? { max_tokens: 4096 } : {}) }) });
  return JSON.parse(body).choices[0].message.content.trim();
}

/** The chosen provider answers first, the other set-up ones are the fallback, Groq is last. */
async function chat(st, msgs, search, groq) {
  const chosen = st.str("aiProvider");
  const ids = chosen === "groq" ? [] : [...new Set([chosen, "gpt", "google", "or", "cx"])];
  let first = null;
  for (const id of ids) {
    if (!ready(st, id)) continue;
    try { return await ask(st, id, msgs, search); } catch (e) {
      first ||= e instanceof GroqError ? e : new GroqError(`${NAMES[id]} failed.`, false);
    }
  }
  try { return await groq(); } catch (e) { throw e.retryable ? e : first || e; }
}

async function test(st, id) {
  const msgs = [{ role: "user", content: "Reply with the single word OK." }];
  if (id === "groq") return Groq.complete(st.apiKey, st.str("chatModel"), msgs, 0, 16, st.str("baseUrl"));
  if (!ready(st, id)) throw new GroqError("Not connected yet.", false);
  return ask(st, id, msgs, false);
}

/** Polish or Translate on the default AI; null when it is Groq, not set up or failing. */
async function cleanup(st, system, text) {
  const id = st.str("aiProvider");
  if (!ready(st, id)) return null;
  try { return await ask(st, id, [{ role: "system", content: system }, { role: "user", content: `<dictation>\n${text}\n</dictation>` }], false); }
  catch { return null; }
}

/** Asks Groq (one tiny request each) and OpenRouter what is left, then reports. */
async function quota(st, live) {
  let router = "";
  if (live) {
    if (st.apiKey) {
      await Groq.complete(st.apiKey, st.str("llm"), [{ role: "user", content: "OK" }], 0, 1).catch(() => {});
      await Groq.transcribe(st.apiKey, silence(), st.str("stt"), "en", null, "audio/wav").catch(() => {});
    }
    if (st.str("orKey")) try {
      const d = JSON.parse(await send(OPENROUTER + "key", { headers: { Authorization: `Bearer ${st.str("orKey")}` } })).data;
      router = `\nOpenRouter: $${d.usage_daily || 0} today, $${d.usage_weekly || 0} this week, ${d.limit_remaining == null ? "no credit limit set" : `$${d.limit_remaining} left`}`;
    } catch {}
  }
  return st.quotaText() + router;
}

/** One second of nothing as a WAV file. */
function silence() {
  const w = Buffer.alloc(32044);
  w.write("RIFF"); w.writeUInt32LE(32036, 4); w.write("WAVEfmt ", 8); w.writeUInt32LE(16, 16); w.writeUInt16LE(1, 20); w.writeUInt16LE(1, 22);
  w.writeUInt32LE(16000, 24); w.writeUInt32LE(32000, 28); w.writeUInt16LE(2, 32); w.writeUInt16LE(16, 34); w.write("data", 36); w.writeUInt32LE(32000, 40);
  return w;
}

/** Opens the sign-in page and waits up to 5 minutes for the browser to come back to this computer. */
function signIn(st, id, open) {
  const state = crypto.randomBytes(32).toString("base64url");
  const verifier = crypto.randomBytes(32).toString("base64url");
  const challenge = crypto.createHash("sha256").update(verifier).digest("base64url");
  return new Promise((resolve, reject) => {
    const end = (err) => { clearTimeout(timer); server.close(); err ? reject(err) : resolve(); };
    const server = http.createServer(async (req, res) => {
      const u = new URL(req.url, "http://localhost");
      if (!u.pathname.startsWith("/auth/callback") || !req.url.includes(state)) { res.statusCode = 404; return res.end("Not found."); }
      res.setHeader("Content-Type", "text/html; charset=utf-8");
      res.end("<p style='font:20px sans-serif;text-align:center;padding:64px'>Done. You can return to Wispr.</p>");
      try {
        const code = u.searchParams.get("code");
        if (!code) throw new GroqError(`Sign-in said: ${u.searchParams.get("error") || "not allowed"}`, false);
        const t = await token({ grant_type: "authorization_code", client_id: CLIENT, code, code_verifier: verifier, redirect_uri: RETURN });
        const claims = JSON.parse(Buffer.from(t.id_token.split(".")[1], "base64url"));
        const account = claims["https://api.openai.com/auth"]?.chatgpt_account_id;
        if (!account) throw new GroqError("ChatGPT did not return an account. Try again.", false);
        save(st, t, account);
        st.put("aiProvider", id);
        end();
      } catch (e) { end(e); }
    });
    const timer = setTimeout(() => end(new GroqError("Sign-in timed out. Try again.", false)), 300000);
    server.on("error", () => end(new GroqError("Port 1455 is busy. Close other sign-ins and try again.", false)));
    server.listen(1455, "127.0.0.1", () => open(AUTH + "authorize?" + new URLSearchParams({ response_type: "code", client_id: CLIENT, redirect_uri: RETURN,
      scope: "openid profile email offline_access", code_challenge: challenge, code_challenge_method: "S256", state,
      id_token_add_organizations: "true", codex_cli_simplified_flow: "true", originator: "wispr", prompt: "login" })));
  });
}

module.exports = { searching, signedIn, models, read, chat, cleanup, quota, test, signIn };
