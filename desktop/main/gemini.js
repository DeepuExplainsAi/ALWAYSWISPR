// Google's speech model, the last voice backup when Groq's limit is used up. Free tier: 30 a minute, 300 a day.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const { GroqError } = require("./groq");

const BASE = "https://generativelanguage.googleapis.com/v1beta/models";

async function call(url, key, init = {}, ms = 90000) {
  let r;
  try {
    r = await fetch(url, { ...init, headers: { "x-goog-api-key": key, "content-type": "application/json" }, signal: AbortSignal.timeout(ms) });
  } catch {
    throw new GroqError("Couldn't reach Google.", true);
  }
  if (!r.ok) throw new GroqError(r.status === 429 ? "Google's free limit is used up." : `Google refused the request (${r.status}). Check the key.`, r.status === 429 || r.status >= 500);
  return r.json();
}

const verify = (key) => call(BASE, key);

async function transcribe(key, audio, mime) {
  const mimeType = mime.includes("mp4") ? "audio/m4a" : mime.split(";")[0];
  const body = { contents: [{ parts: [{ inlineData: { mimeType, data: Buffer.from(audio).toString("base64") } }] }] };
  const out = await call(`${BASE}/gemini-transcribe-1:generateContent`, key, { method: "POST", body: JSON.stringify(body) }, Math.min(90000, 20000 + Math.ceil(audio.length / 8)));
  return (out.candidates?.[0]?.content?.parts || []).map((p) => p.audioTranscription?.text ?? p.text ?? "").join(" ").trim();
}

module.exports = { verify, transcribe };
