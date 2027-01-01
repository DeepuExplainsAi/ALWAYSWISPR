// Transcript post-processing and hallucination filter (mirrors TranscriptCore.kt).
// Wispr by Deepu Gupta. SPDX-License-Identifier: Apache-2.0

const Translit = require("./translit");
const Prompts = require("./prompts.generated");
const { langName } = require("./prompts");

const HALLUCINATION_NO_SPEECH_THRESHOLD = 0.1;
const MIN_CHARS_TO_DISTRUST_EMPTY = 12;

const HALLUCINATION_PHRASES = new Set([
  "thank you",
  "thank you for watching",
  "thank you very much",
  "thank you so much",
  "thanks for watching",
  "please subscribe",
  "like and subscribe",
  "subtitles by",
  "subtitles by the amara.org community",
  "you",
]);

const KNOWN_SUBTITLE_CREDITS = [
  "Subtitles by the Amara.org community",
  "Subtitles made by the community of Amara.org",
  "Subtitles created by the Amara.org community",
  "Untertitel im Auftrag des ZDF",
  "Untertitel im Auftrag des ZDF für funk",
  "Untertitelung im Auftrag des ZDF",
  "Untertitelung im Auftrag des ZDF für funk",
  "Untertitelung des ZDF",
  "Untertitelung des ZDF für funk",
  "Untertitel der Amara.org-Community",
  "Untertitelung aufgrund der Amara.org-Community",
  "Sous-titres réalisés par la communauté d'Amara.org",
  "Sous-titres réalisés para la communauté d'Amara.org",
  "Sous-titrage Société Radio-Canada",
  "Sous-titrage ST' 501",
  "Subtítulos realizados por la comunidad de Amara.org",
  "Subtítulos por la comunidad de Amara.org",
  "Subtitulado por la comunidad de Amara.org",
  "Sottotitoli creati dalla comunità Amara.org",
  "Sottotitoli e revisione a cura di QTSS",
  "Sottotitoli a cura di QTSS",
  "Legendas pela comunidade Amara.org",
  "Ondertitels ingediend door de Amara.org gemeenschap",
  "Ondertiteld door de Amara.org gemeenschap",
  "Ondertiteling door de Amara.org gemeenschap",
  "Napisy stworzone przez społeczność Amara.org",
  "Napisy wykonane przez społeczność Amara.org",
  "Undertekster av Ai-Media",
  "Undertekster af Ai-Media",
  "Altyazı M.K.",
  "Субтитры сделал DimaTorzok",
  "Субтитры создавал DimaTorzok",
  "Субтитры подготовлены сообществом Amara.org",
  "Редактор субтитров А.Синецкая Корректор А.Егорова",
  "字幕by索兰娅",
  "字幕由Amara.org社区提供",
  "字幕志愿者 杨茜茜",
  "ترجمة نانسي قنقر",
];

function normalizeCredit(text) {
  const folded = String(text || "")
    .normalize("NFKD")
    .replace(/\p{M}+/gu, "")
    .toLowerCase();
  let result = "";
  let pendingSpace = false;
  for (const ch of folded) {
    if (/[\p{L}\p{N}]/u.test(ch)) {
      if (pendingSpace && result.length > 0) result += " ";
      pendingSpace = false;
      result += ch;
    } else {
      pendingSpace = true;
    }
  }
  return result;
}

const NORMALIZED_CREDITS = new Set(KNOWN_SUBTITLE_CREDITS.map(normalizeCredit));

const INSTRUCTION_MARKERS = new Set([
  "ask", "answer", "compose", "create", "draft", "email", "generate", "make",
  "message", "prompt", "reply", "respond", "response", "summarize", "tell",
  "translate", "write", "claude", "chatgpt", "ai", "llm",
  "likho", "banao", "bhejo", "batao",
]);

const STOP_WORDS = new Set([
  "a", "an", "and", "are", "as", "at", "be", "but", "by", "can", "could",
  "for", "from", "had", "has", "have", "he", "her", "him", "his", "i", "if",
  "in", "into", "is", "it", "its", "just", "me", "my", "of", "on", "or", "our",
  "please", "she", "so", "that", "the", "their", "them", "then", "there", "this",
  "to", "um", "uh", "was", "we", "were", "what", "when", "where", "who", "with",
  "would", "you", "your",
]);

const ASSISTANT_PREAMBLE = /^\s*(sure|certainly|absolutely|here(?:'s| is)|i(?:'d| would) be happy to|i can)\b/i;

const MODELS_SUPPORTING_VERBOSE_JSON = new Set([
  "whisper-1",
  "whisper-large-v3",
  "whisper-large-v3-turbo",
]);

function responseFormat(model) {
  return MODELS_SUPPORTING_VERBOSE_JSON.has(String(model || "").trim().toLowerCase()) ? "verbose_json" : "json";
}

function isSubtitleCredit(text) {
  const norm = normalizeCredit(text);
  if (!norm) return false;
  if (NORMALIZED_CREDITS.has(norm)) return true;
  const lastSpace = norm.lastIndexOf(" ");
  if (lastSpace <= 0) return false;
  const tail = norm.slice(lastSpace + 1);
  if (tail.length === 4 && /^[0-9]{4}$/.test(tail) && (tail.startsWith("19") || tail.startsWith("20"))) {
    return NORMALIZED_CREDITS.has(norm.slice(0, lastSpace));
  }
  return false;
}

function isHallucination(text, segments) {
  const normalized = String(text || "")
    .toLowerCase()
    .replace(/^[^\p{L}\p{N}]+|[^\p{L}\p{N}]+$/gu, "");
  const matchesKnown = HALLUCINATION_PHRASES.has(normalized) || isSubtitleCredit(text);
  if (!matchesKnown) return false;

  if (Array.isArray(segments) && segments.length > 0) {
    return segments.every((seg) => {
      if (!seg || typeof seg.no_speech_prob !== "number" || !Number.isFinite(seg.no_speech_prob)) {
        return false;
      }
      return seg.no_speech_prob >= HALLUCINATION_NO_SPEECH_THRESHOLD && seg.no_speech_prob <= 1.0;
    });
  }

  return isSubtitleCredit(text) || [
    "thanks for watching", "thank you for watching", "please subscribe", "like and subscribe",
  ].includes(normalized);
}

/** Whisper's own signs of a bad segment: unsure non-speech, or a repetition loop. */
const isJunkSegment = (s) => (s.no_speech_prob > 0.6 && s.avg_logprob < -1) || s.compression_ratio > 2.4;

/** On unclear audio Whisper writes back the style hint it was given. */
function isHintEcho(text, hint, segments) {
  const n = normalizeCredit(text);
  return n.split(" ").length >= 3 && ` ${normalizeCredit(hint)} `.includes(` ${n} `) &&
    (segments || []).some((s) => s.text?.trim() !== "" && s.no_speech_prob >= HALLUCINATION_NO_SPEECH_THRESHOLD);
}

/** The language to force when the user picked English/Hindi/Hinglish but Whisper heard something else; else null. */
function retryLanguage(body, lang, speaks = "") {
  let heard = "";
  try { heard = String(JSON.parse(body).language || "").toLowerCase(); } catch {}
  // Auto: Whisper often takes Hindi for Punjabi, or writes it in Urdu script. Ask again as Hindi.
  // A language outside the ones the user speaks is a wrong guess too (Hindi once came out as Vietnamese).
  if (lang === "auto") {
    const mine = speaks.split(",").filter(Boolean).map((c) => (c === "bho" || c === "hinglish" ? "hi" : c));
    if (!heard || mine.some((c) => heard === c || heard === langName(c).toLowerCase())) return null;
    if (mine.length) return mine.includes("hi") ? "hi" : mine.find((c) => c !== "en") || "en";
    return ["punjabi", "pa", "urdu", "ur"].includes(heard) ? "hi" : null;
  }
  if (!["en", "hi", "hinglish"].includes(lang)) return null;
  if (!heard || ["english", "hindi", "urdu", "en", "hi", "ur"].includes(heard)) return null;
  return lang === "en" ? "en" : "hi";
}

function parseTranscriptionResponse(body, hint = "") {
  try {
    const json = JSON.parse(body);
    if (json && typeof json === "object" && typeof json.text === "string") {
      let text = json.text.trim();
      const segments = Array.isArray(json.segments) ? json.segments : [];
      const good = segments.filter((s) => !isJunkSegment(s));
      if (good.length < segments.length) text = good.map((s) => String(s.text || "").trim()).join(" ").trim();
      if (!text || isHallucination(text, good) || isHintEcho(text, hint, good)) return "";
      return text;
    }
  } catch {
    // Plain text fallback
  }
  return String(body || "").split(/\r?\n/).join(" ").trim();
}

function sanitizePostProcessed(value, rawTranscript = "") {
  let result = String(value || "").replace(/<\/?dictation>/g, "").trim();
  if (!result) return "";
  const q = (c) => c === '"' || c === "“";
  const qe = (c) => c === '"' || c === "”";
  if (result.length > 1 && q(result[0]) && qe(result.at(-1)) && !q(String(rawTranscript)[0])) {
    result = result.slice(1, -1).trim();
  }
  if (result === "EMPTY") return "";
  return result;
}

function shouldDistrustEmptyCleanup(rawTranscript) {
  const matches = String(rawTranscript || "").match(/[\p{L}\p{N}]/gu);
  return (matches ? matches.length : 0) >= MIN_CHARS_TO_DISTRUST_EMPTY;
}

function echoesPrompt(output, rawTranscript, promptParts) {
  const passages = (val) => {
    const tokens = String(val || "").toLowerCase().split(/\s+/).filter(Boolean);
    const width = 12;
    if (tokens.length < width) return new Set();
    const out = new Set();
    for (let i = 0; i <= tokens.length - width; i++) {
      out.add(tokens.slice(i, i + width).join(" "));
    }
    return out;
  };
  const rawSet = passages(rawTranscript);
  const unspoken = new Set([...passages(output)].filter((p) => !rawSet.has(p)));
  if (unspoken.size === 0) return false;
  return (promptParts || []).some((part) => {
    const pSet = passages(part);
    for (const u of unspoken) if (pSet.has(u)) return true;
    return false;
  });
}

function significantTokens(text) {
  const parts = String(text || "").toLowerCase().split(/[^\p{L}\p{N}]+/u);
  return new Set(parts.filter((t) => t.length > 1 && !STOP_WORDS.has(t)));
}

function appearsToHaveExecutedInstruction(rawTranscript, cleanedTranscript, isTranslateMode = false) {
  if (isTranslateMode) return false;
  const rawTokens = significantTokens(rawTranscript);
  const cleanedTokens = significantTokens(cleanedTranscript);
  if (rawTokens.size === 0 || cleanedTokens.size === 0) return false;

  const rawMarkers = [...rawTokens].filter((t) => INSTRUCTION_MARKERS.has(t));
  if (rawMarkers.length === 0) return false;

  const preservedMarkers = rawMarkers.filter((t) => cleanedTokens.has(t));
  const overlap = [...rawTokens].filter((t) => cleanedTokens.has(t));
  const overlapRatio = overlap.length / Math.max(rawTokens.size, 1);

  const cleanedHasPreamble = ASSISTANT_PREAMBLE.test(cleanedTranscript);
  const rawHasPreamble = ASSISTANT_PREAMBLE.test(rawTranscript);

  return (cleanedHasPreamble && !rawHasPreamble) ||
    (preservedMarkers.length === 0 && overlapRatio < 0.35);
}

/** Rough sound of each word, so "मीटिंग" / "miting" / "meeting" compare equal. */
const sounds = (text) => Translit.toRoman(String(text || "")).toLowerCase().replace(/ph/g, "f").replace(/w/g, "v")
  .split(/[^\p{L}\p{M}\p{N}]+/u).filter(Boolean).map((w) => w[0] + w.slice(1).replace(/[aeiouy]/g, "").replace(/(.)\1+/g, "$1"));

const CORRECTION = /\b(?:sorry|no actually|i mean|wait|rather|scratch|never mind|cut|delete|nahi nahi|matlab|balki|jagah|kaat|hata|chhodo|chodo|rehne do|leave him)\b|सॉरी|मतलब|नहीं नहीं|काट|हटा|छोड़ो|रहने दो/i;

const HINDI_WORDS = new Set("hai hain nahi nahin mein hun vahan mujhe mera meri aur bhi kya lekin wahan yahan aap tum raha rahi tha thi hoga liye ka ki ke ko se karna jana jaana lana chalna".split(" "));
const hindiWords = (t) => Translit.toRoman(t).toLowerCase().split(/[^a-z]+/).filter((w) => HINDI_WORDS.has(w)).length;

/** Spoken Hindi came back as English. */
function translated(raw, out) {
  const said = hindiWords(raw.split(new RegExp(CORRECTION.source, "i")).pop()); // taken-back words do not count
  return said >= 3 && !Translit.hasNonLatinIndic(out) && hindiWords(out) < said * 0.4;
}

// Cleanup may fix words and drop fillers or taken-back words, never write its own text: at least half
// must survive, and new words stay a small part. Across scripts sounds can't be compared, so only length holds.
function rewritten(raw, out) {
  const said = sounds(stripFillers(raw)), written = sounds(out.replace(/^\s*(?:\d+[.)]|-) /gm, ""));
  // a list drops the counting words, and a correction drops what was taken back
  const shorter = CORRECTION.test(raw) || /^\s*(?:\d+[.)]|-) /m.test(out);
  if (said.length >= 4 && written.length * (shorter ? 4 : 2) < said.length) return true;
  if (Translit.hasNonLatinIndic(raw)) return false;
  const left = new Map();
  for (const w of said) left.set(w, (left.get(w) || 0) + 1);
  let added = 0;
  for (const w of written) { const n = left.get(w) || 0; if (n) left.set(w, n - 1); else added++; }
  return added > Math.max(1, Math.floor(written.length / 3));
}

const SPOKEN_MARK = /\b(?:comma|full stop|question mark|new line|next line|new paragraph)\b/g;
const words = (text) => stripFillers(text).toLowerCase().replace(SPOKEN_MARK, " ").replace(/(?<=\d),(?=\d)|['’]/g, "")
  .split(/[^\p{L}\p{M}\p{N}]+/u).filter((w) => w && !["um", "uh", "hmm"].includes(w));
const SCRIPTS = [/^\p{Script=Latin}/u, /^\p{Script=Devanagari}/u, /^\p{Script=Arabic}/u, /^\p{Script=Gurmukhi}/u];
const script = (word) => SCRIPTS.findIndex((r) => r.test(word));

// Cleanup may only punctuate, capitalise and change script: every spoken word stays, in its place.
// A word in another script can't be compared, so only the count holds it.
function changedWhatWasSaid(raw, out) {
  const said = words(raw), written = words(out);
  return said.length !== written.length || said.some((w, i) => w !== written[i] && script(w) === script(written[i]));
}

function applyPostProcessGuards(...args) {
  const r = guard(...args);
  return { ...r, text: stripFillers(r.text) };
}

/** Pure hesitation sounds; plain "um" is a real word in German and Portuguese, so it is left to the cleanup model. */
const SOUND = "(?<![\\p{L}\\p{M}-])(?:u+m{2,}|u{2,}m+|u+h+m*|h+m{2,}|e+r+m+|अं+|उम्+)(?![\\p{L}\\p{M}-])";
const HESITATION = new RegExp(`,? *${SOUND}(?= *(?:[.?!]|$))|${SOUND}[,…]* *`, "giu");
const stripFillers = (text) => String(text).replace(HESITATION, "").trim();

function guard(rawTranscript, llmOutput, systemPrompt, isTranslateMode = false) {
  const cleaned = sanitizePostProcessed(llmOutput, rawTranscript);
  if (!cleaned) {
    if (shouldDistrustEmptyCleanup(rawTranscript)) {
      return { text: rawTranscript, isEmptyFiller: false, rejectedReason: "distrusted_empty" };
    }
    return { text: "", isEmptyFiller: true, rejectedReason: null };
  }
  if (echoesPrompt(cleaned, rawTranscript, [systemPrompt])) {
    return { text: rawTranscript, isEmptyFiller: false, rejectedReason: "prompt_echo" };
  }
  if (appearsToHaveExecutedInstruction(rawTranscript, cleaned, isTranslateMode)) {
    return { text: rawTranscript, isEmptyFiller: false, rejectedReason: "instruction_execution" };
  }
  if (!isTranslateMode && translated(rawTranscript, cleaned)) {
    return { text: rawTranscript, rejectedReason: "translated" };
  }
  // Romanising may split or join words, so a change of script is held by length only
  const typing = !Translit.hasNonLatinIndic(rawTranscript) && [Prompts.FIX_ONLY, Prompts.ROMAN, Prompts.TO_DEVANAGARI].some((p) => systemPrompt.startsWith(p));
  if (typing && changedWhatWasSaid(rawTranscript, cleaned)) {
    return { text: rawTranscript, isEmptyFiller: false, rejectedReason: "changed_meaning" };
  }
  if (!isTranslateMode && !typing && rewritten(rawTranscript, cleaned)) {
    return { text: rawTranscript, isEmptyFiller: false, rejectedReason: "rewritten" };
  }
  return { text: cleaned, isEmptyFiller: false, rejectedReason: null };
}

module.exports = {
  MIN_CHARS_TO_DISTRUST_EMPTY,
  responseFormat,
  normalizeCredit,
  isSubtitleCredit,
  isHallucination,
  parseTranscriptionResponse,
  retryLanguage,
  sanitizePostProcessed,
  shouldDistrustEmptyCleanup,
  echoesPrompt,
  appearsToHaveExecutedInstruction,
  applyPostProcessGuards,
};
