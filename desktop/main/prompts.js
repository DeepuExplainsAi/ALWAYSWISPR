// Re-exports the Android dictation prompts (prompts.generated.js) + desktop-worded assistant prompts.
// OCR / screenImage completely removed.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const G = require("./prompts.generated");

const NAMES = {
  hinglish: "Hinglish", en: "English", hi: "Hindi", bn: "Bengali", ta: "Tamil", te: "Telugu",
  bho: "Bhojpuri", mr: "Marathi", gu: "Gujarati", kn: "Kannada", ml: "Malayalam", pa: "Punjabi", or: "Odia",
  as: "Assamese", ur: "Urdu", ne: "Nepali", sd: "Sindhi", si: "Sinhala", ar: "Arabic",
  es: "Spanish", fr: "French", de: "German", pt: "Portuguese", ru: "Russian", zh: "Chinese",
  ja: "Japanese", ko: "Korean", id: "Indonesian",
};
const langName = (code) => NAMES[code] || "English";

const replyStyle = (code) => ({
  hinglish: "Reply in Hinglish (Hindi written in Roman letters, English words as normal English), unless the user clearly writes in another language.",
  hi: "Reply in Hindi (Devanagari), keeping common English words in English letters, unless the user clearly writes in another language.",
  auto: "Reply in the same language and style the user writes in (English, Hinglish, Hindi or any other).",
}[code] || `Reply in ${langName(code)}, unless the user clearly writes in another language.`);

const chatSystem = (code) =>
  `You are Wispr AI, a friendly, sharp assistant inside the desktop app "Wispr". ` +
  `The user is at their computer, often mid-task in another app. Give direct, useful answers; short by default, longer only if asked. ` +
  `Use plain text with simple lists; no tables. When asked to write something (message, email, caption), output just that text so it can be inserted. ` +
  replyStyle(code);

const translate = (code) => code === "hinglish"
  ? "Translate the dictated text into natural Hinglish. Natural and fluent, same tone." + G.TRANSLATE_RULES + G.HINGLISH_RULES + G.GUARD
  : `Translate the dictated text into ${langName(code)}. Natural and fluent, same tone. Use the native script of ${langName(code)}.` + G.TRANSLATE_RULES + G.GUARD;

module.exports = {
  ...G,
  replyStyle, chatSystem, translate, langName,
};
