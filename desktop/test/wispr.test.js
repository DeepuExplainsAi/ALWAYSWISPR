// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const test = require("node:test");
const assert = require("node:assert");
const http = require("node:http");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { execFileSync } = require("node:child_process");

let hits = [];
let script = () => ({ code: 200, body: {} });
const server = http.createServer((req, res) => {
  let b = ""; req.on("data", (c) => (b += c));
  req.on("end", () => {
    hits.push(req.url);
    const { code, body, headers } = script(req.url, hits.length);
    res.writeHead(code, { "Content-Type": "application/json", ...headers });
    res.end(JSON.stringify(body));
  });
});
test.before(() => new Promise((r) => server.listen(0, () => { process.env.WISPR_GROQ_BASE = `http://127.0.0.1:${server.address().port}/`; r(); })));
test.after(() => server.close());

const Groq = require("../main/groq");
const Engine = require("../main/engine");
const crypto = require("../main/crypto");
const { Store } = require("../main/store");
const Translit = require("../main/translit");
const Updater = require("../main/updater");

function newStore() {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "wispr-"));
  crypto.init(dir, null);
  const s = new Store(dir);
  s.apiKey = "gsk_" + "a".repeat(30);
  return s;
}

test("spelling rules replace whole words only", () => {
  const Store = require("../main/store").Store;
  const rules = { str: () => "blity = accessibility\nget hub = GitHub" };
  assert.equal(Store.prototype.applySpell.call(rules, "Blity on, ability off, get hub."), "accessibility on, ability off, GitHub.");
});

test("prompts are in sync with Prompts.kt", () => {
  execFileSync("node", [path.join(__dirname, "../scripts/port-prompts.js"), "--check"]);
});

test("UI patches still match the Android HTML", () => {
  require("../scripts/build-ui").build();
  const h = fs.readFileSync(path.join(__dirname, "../renderer/index.html"), "utf8");
  assert.ok(h.includes("hotkeyIn") && !h.includes("Keystore encryption on this phone"));
});

test("cleanKey strips junk", () => {
  assert.strictEqual(Groq.cleanKey(' "Bearer gsk\\_abc123" \u200B'), "gsk_abc123");
});

test("parseWait understands Groq formats", () => {
  assert.strictEqual(Groq.parseWait("1.5"), 1500);
  assert.strictEqual(Groq.parseWait("300ms"), 300);
  assert.strictEqual(Groq.parseWait("7m2.5s"), 422500);
});

test("Devanagari becomes Roman", () => {
  assert.match(Translit.toRoman("कल मीटिंग है"), /kal/i);
});

test("verify maps 401 to an auth error", async () => {
  script = () => ({ code: 401, body: { error: { message: "bad" } } });
  await assert.rejects(Groq.verify("gsk_x"), (e) => e instanceof Groq.GroqError && e.auth && !e.retryable);
});

test("store never exposes or accepts the key from the UI", () => {
  const s = newStore();
  assert.ok(!s.publicJson().includes("gsk_aaaa"));
  assert.strictEqual(s.putFromUi("key", "gsk_evil"), false);
  assert.strictEqual(s.putFromUi("nope", "x"), false);
});

test("dictation: audio -> text, with a 429 retry", async () => {
  Engine.env.delays = [1, 1, 1, 1, 1];
  const s = newStore();
  s.put("mode", "write"); s.put("lang", "en");
  script = (url, n) => {
    if (url.includes("transcriptions")) return n === 1 ? { code: 429, body: { error: { message: "slow down" } }, headers: { "retry-after": "0" } } : { code: 200, body: { text: "hello world" } };
    return { code: 200, body: { choices: [{ message: { content: "Hello world." } }] } };
  };
  hits = [];
  const r = await Engine.submit(s, Buffer.from("fake-audio"), "audio/webm");
  assert.ok(r.ok, r.text);
  assert.match(r.text, /hello world/i);
  assert.ok(hits.filter((u) => u.includes("transcriptions")).length >= 2);
});

test("dictation: silence is reported, not pasted", async () => {
  Engine.env.delays = [1, 1, 1, 1, 1];
  const s = newStore();
  script = () => ({ code: 200, body: { text: "  " } });
  const r = await Engine.submit(s, Buffer.from("x"), "audio/webm");
  assert.strictEqual(r.ok, false);
});

test("updater only offers releases that carry a desktop installer", async () => {
  const rel = (tag, names, extra = {}) => ({ tag_name: tag, html_url: "u/" + tag, body: "", assets: names.map((name) => ({ name })), ...extra });
  const fakeFetch = async () => ({ ok: true, json: async () => [rel("v9.0.0", ["x.apk"]), rel("v4.2.0", ["x.apk", "Wispr-4.2.0-win-x64.exe"]), rel("v4.1.4", ["Wispr-4.1.4-mac-arm64.dmg"]), rel("v9.9.9", ["a.exe"], { draft: true })] });
  assert.strictEqual((await Updater.check("4.1.4", fakeFetch)).version, "4.2.0");
  assert.strictEqual(await Updater.check("4.2.0", fakeFetch), null);
});

test("no key handler returns false (that silently blocks typing and Ctrl+V)", () => {
  require("../scripts/build-ui").build();
  for (const f of ["index.html", "panel.html"]) {
    const h = fs.readFileSync(path.join(__dirname, "../renderer", f), "utf8");
    assert.ok(!/onkey(down|up|press)\s*=\s*e\s*=>\s*e\.key\s*===[^;{]*&&/.test(h), `${f}: key handler can return false`);
  }
});

test("key listener: chords fire once per press, extra modifiers and repeats do not", () => {
  const Hook = require("../main/hook");
  const K = { Space: 57, W: 17, Escape: 1 };
  const fired = [];
  const m = Hook.matcher(() => ({ hotkey: "Control+Shift+Space", panelKey: "Command+Shift+W" }), K, (n) => fired.push(n));
  const tap = (...c) => { c.forEach((k) => m.key(k, true)); [...c].reverse().forEach((k) => m.key(k, false)); };
  tap(29, 42, 57);                       // Ctrl+Shift+Space
  assert.deepStrictEqual(fired, ["hotkey"]);
  m.key(29, true); m.key(42, true); m.key(57, true); m.key(57, true); m.key(57, true); // key repeat
  assert.deepStrictEqual(fired, ["hotkey", "hotkey"]);
  m.reset();
  tap(29, 42, 56, 57);                   // + Alt: a different chord
  tap(57);                               // bare Space
  assert.strictEqual(fired.length, 2);
  tap(3675, 42, 17);                     // Cmd+Shift+W
  assert.strictEqual(fired[2], "panelKey");
  assert.deepStrictEqual(Hook.parse("Control+Shift+Space", { Space: 57 }), { mods: ["ctrl", "shift"], code: 57 });
  assert.strictEqual(Hook.parse("Control+Shift+Bogus", { Space: 57 }), null);
});

test("Hindi, Hinglish and English are never forced on Whisper (mixed speech must be written as spoken)", async () => {
  let form;
  const orig = globalThis.fetch;
  globalThis.fetch = async (_u, o) => { form = o.body; return { ok: true, status: 200, text: async () => JSON.stringify({ text: "ok" }) }; };
  try {
    await Groq.transcribe("gsk_" + "a".repeat(30), Buffer.from("x"), "whisper-large-v3", "en", "", "audio/webm");
    assert.strictEqual(form.get("language"), null);
    for (const l of ["hinglish", "hi", "auto"]) {
      await Groq.transcribe("gsk_" + "a".repeat(30), Buffer.from("x"), "whisper-large-v3", l, "", "audio/webm");
      assert.strictEqual(form.get("language"), null, l);
    }
    await Groq.transcribe("gsk_" + "a".repeat(30), Buffer.from("x"), "whisper-large-v3", "ta", "", "audio/webm");
    assert.strictEqual(form.get("language"), "ta");
  } finally { globalThis.fetch = orig; }
});

test("model chains follow Groq's live list and fall back when a pick is gone", () => {
  const Models = require("../main/models");
  Models.setLive(new Set(["whisper-large-v3-turbo", "openai/gpt-oss-20b", "whisper-large-v4"]));
  assert.deepStrictEqual(Models.sttChain("whisper-large-v3"), ["whisper-large-v3-turbo", "whisper-large-v4"]);
  assert.deepStrictEqual(Models.textChain("openai/gpt-oss-120b"), ["openai/gpt-oss-20b"]);
  const list = JSON.parse(Models.json(new Set(["whisper-large-v4", "newco/chat-1", "some-guard"])));
  assert.ok(list.find((m) => m.id === "whisper-large-v4" && m.kind === "stt"));
  assert.ok(list.find((m) => m.id === "newco/chat-1" && m.kind === "text"));
  assert.ok(!list.find((m) => m.id === "some-guard"));
  Models.setLive(new Set(["unrelated"]));            // nothing matches: keep the full chain instead of an empty one
  assert.ok(Models.sttChain("whisper-large-v3").length >= 2);
  Models.setLive(null);
});

test("mac updater picks the zip for this CPU from latest-mac.yml", () => {
  const { pickZip } = require("../main/macupdate");
  const yml = "version: 4.1.8\nfiles:\n  - url: Wispr-4.1.8-mac-x64.zip\n    sha512: AAA\n    size: 10\n  - url: Wispr-4.1.8-mac-arm64.zip\n    sha512: BBB\n    size: 20\n  - url: Wispr-4.1.8-mac-arm64.dmg\n    sha512: CCC\n    size: 30\npath: x.zip\nsha512: AAA\n";
  assert.deepStrictEqual(pickZip(yml, "arm64"), { url: "Wispr-4.1.8-mac-arm64.zip", sha512: "BBB", size: 20 });
  assert.strictEqual(pickZip(yml, "x64").sha512, "AAA");
  assert.strictEqual(pickZip("files: []", "arm64"), null);
});

const TranscriptCore = require("../main/transcript_core");
const Cooldown = require("../main/cooldown");

test("TranscriptCore: verbose_json hallucination filter preserves genuine speech and drops silence hallucinations", () => {
  // Genuine short "Thank you." (low no_speech_prob) must be kept
  const realSpeech = JSON.stringify({ text: "Thank you.", segments: [{ no_speech_prob: 0.02 }] });
  assert.strictEqual(TranscriptCore.parseTranscriptionResponse(realSpeech), "Thank you.");

  // Silence hallucination "Thank you." (no_speech_prob >= 0.1) must be dropped
  const fakeSilence = JSON.stringify({ text: "Thank you.", segments: [{ no_speech_prob: 0.45 }] });
  assert.strictEqual(TranscriptCore.parseTranscriptionResponse(fakeSilence), "");

  // Multilingual subtitle credit with trailing year must be dropped
  const zdfCredit = JSON.stringify({ text: "Untertitel im Auftrag des ZDF, 2017", segments: [{ no_speech_prob: 0.8 }] });
  assert.strictEqual(TranscriptCore.parseTranscriptionResponse(zdfCredit), "");
});

test("TranscriptCore: EMPTY sentinel, Distrust-EMPTY guard, Prompt-Echo guard, and Instruction-Execution guard", () => {
  // Short filler-only -> EMPTY sentinel triggers emptyFiller
  const filler = TranscriptCore.applyPostProcessGuards("um uh so yeah", "EMPTY", "system prompt");
  assert.strictEqual(filler.isEmptyFiller, true);
  assert.strictEqual(filler.text, "");

  // Long real speech (>= 60 alnum chars) returning EMPTY -> distrusted, falls back to raw
  const longSpeech = "We should definitely move the deployment deadline to next Friday afternoon after QA finishes testing.";
  const distrusted = TranscriptCore.applyPostProcessGuards(longSpeech, "EMPTY", "system prompt");
  assert.strictEqual(distrusted.isEmptyFiller, false);
  assert.strictEqual(distrusted.rejectedReason, "distrusted_empty");
  assert.strictEqual(distrusted.text, longSpeech);

  // Prompt-echo guard catches 12+ word leaked system prompt
  const sys = "You are a literal dictation cleanup layer make the minimum edits needed for clean ready to type text";
  const echoed = TranscriptCore.applyPostProcessGuards("hello world", "You are a literal dictation cleanup layer make the minimum edits needed for clean ready to type text", sys);
  assert.strictEqual(echoed.rejectedReason, "prompt_echo");
  assert.strictEqual(echoed.text, "hello world");

  // Instruction-execution guard catches LLM answering a dictated instruction instead of cleaning it
  const execGuard = TranscriptCore.applyPostProcessGuards(
    "write a poem about the moon",
    "Sure, here is a poem about the glowing silver moon in the quiet night sky.",
    sys
  );
  assert.strictEqual(execGuard.rejectedReason, "instruction_execution");
  assert.strictEqual(execGuard.text, "write a poem about the moon");
});

test("CooldownManager: parses RPD/TPM headers and skips cooled-down models", () => {
  Cooldown.clear();
  const rlDaily = Cooldown.parseRateLimit({
    "x-ratelimit-remaining-requests": "0",
    "x-ratelimit-reset-requests": "2h30m",
    "retry-after": "5",
  });
  assert.strictEqual(rlDaily.isDaily, true);
  assert.strictEqual(rlDaily.ms, 2 * 3600000 + 30 * 60000);

  Cooldown.setCooldown("openai/gpt-oss-120b", 60000, false, 1000);
  const healthy = Cooldown.preferHealthy(["openai/gpt-oss-120b", "openai/gpt-oss-20b"], 2000);
  assert.deepStrictEqual(healthy, ["openai/gpt-oss-20b"]);
  Cooldown.clear();
});

test("Edit Mode: Engine.editText transforms selected text with voice command", async () => {
  Engine.env.delays = [1, 1, 1, 1, 1];
  const s = newStore();
  script = () => ({ code: 200, body: { choices: [{ message: { content: "Short and crisp." } }] } });
  const r = await Engine.editText(s, "This is a very long and wordy sentence that needs to be much shorter.", "make this shorter");
  assert.strictEqual(r.ok, true);
  assert.strictEqual(r.text, "Short and crisp.");
});

test("OpenAI-compatible custom baseUrl works when WISPR_GROQ_BASE is unset", () => {
  const prev = process.env.WISPR_GROQ_BASE;
  delete process.env.WISPR_GROQ_BASE;
  try {
    assert.strictEqual(Groq.resolveBase(""), "https://api.groq.com/openai/v1/");
    assert.strictEqual(Groq.resolveBase("http://localhost:11434/v1"), "http://localhost:11434/v1/");
  } finally {
    if (prev !== undefined) process.env.WISPR_GROQ_BASE = prev;
  }
});

test("junk segments and echoed style hints are not typed", () => {
  const parse = (segments, hint) => TranscriptCore.parseTranscriptionResponse(JSON.stringify({ text: segments.map((s) => s.text).join(" "), segments }), hint);
  const seg = (text, no_speech_prob = 0, avg_logprob = -0.2, compression_ratio = 1.2) => ({ text, no_speech_prob, avg_logprob, compression_ratio });
  const hint = "Haan bhai, kal ki meeting ke liye presentation ready hai.";
  assert.strictEqual(parse([seg("Send the file."), seg("bla bla", 0.9, -1.5)]), "Send the file.");
  assert.strictEqual(parse([seg("ok ok ok ok", 0, -0.3, 3.5)]), "");
  assert.strictEqual(parse([seg("Kal ki meeting ke liye presentation ready hai.", 0.4)], hint), "");
  assert.strictEqual(parse([seg("Kal ki meeting ke liye presentation ready hai.", 0.01)], hint), "Kal ki meeting ke liye presentation ready hai.");
});

test("cleanup may not reply to the speaker or cut what was said", () => {
  const run = (raw, out) => TranscriptCore.applyPostProcessGuards(raw, out, "sys").text;
  const praise = "are yaar tumne bahut accha kiya";
  assert.strictEqual(run(praise, "Thank you!"), praise);
  assert.strictEqual(run(praise, "Are yaar, tumne bahut accha kiya."), "Are yaar, tumne bahut accha kiya.");
  assert.strictEqual(run("tum kahan ho?", "Main ghar par hoon."), "tum kahan ho?");
  assert.strictEqual(run("कल मीटिंग है", "Kal meeting hai."), "Kal meeting hai.");
  assert.strictEqual(run("meet at five no actually eight", "Meet at 8."), "Meet at 8.");
  assert.strictEqual(run("अरे यार तुमने बहुत अच्छा किया", "Thank you!"), "अरे यार तुमने बहुत अच्छा किया");
  assert.strictEqual(run("क्वेश्चन नंबर फाइव", "Question number 5."), "Question number 5.");
  assert.strictEqual(run("आई एम गोइंग टू द ऑफिस", "I am going to the office."), "I am going to the office.");
  assert.strictEqual(run("நாளைக்கு meeting இருக்கு", "naalaikku meeting irukku"), "naalaikku meeting irukku");
  const long = "first we will check the build then we will test the app on phone and after that we will publish the release page today";
  assert.strictEqual(run(long, "First we will check the build."), long);
});

test("fillers go; a small fix is kept, a rewrite is not", () => {
  const run = (raw, out) => TranscriptCore.applyPostProcessGuards(raw, out, "sys").text;
  assert.strictEqual(run("umm send uh the file", "umm send uh the file"), "send the file");
  assert.strictEqual(run("अं कल आना", "अं कल आना"), "कल आना");
  assert.strictEqual(run("hum umbrella lao", "Hum umbrella lao."), "Hum umbrella lao.");
  for (const same of ["Wir treffen uns um 8 Uhr.", "I work at HM.", "uh-huh"]) assert.strictEqual(run(same, same), same);
  assert.strictEqual(run("Is it ready, umm?", "Is it ready, umm?"), "Is it ready?");
  assert.strictEqual(run("matlab wo wali file bhejo", "Wo wali file bhejo."), "Wo wali file bhejo.");
  assert.strictEqual(run("is keybord ki speling sahi karo", "Is keyboard ki spelling sahi karo."), "Is keyboard ki spelling sahi karo.");
});

test("lists and corrections may be much shorter", () => {
  const run = (raw, out) => TranscriptCore.applyPostProcessGuards(raw, out, "sys").text;
  for (const [raw, out] of [["pehli baat fees doosri baat time teesri baat jagah", "1. Fees\n2. Time\n3. Jagah"],
    ["i will come at five no sorry i will come at six", "I will come at 6."]]) assert.strictEqual(run(raw, out), out);
});

test("romanising may split or join words", () => {
  const P = require("../main/prompts.generated");
  const out = "Mere application ka size bahut chhota hai, OpenRouter ki language.";
  const raw = "मेरे एप्लिकेशन का साइज बहुत छोटा है ओपन राउटर की लैंग्वेज";
  assert.strictEqual(TranscriptCore.applyPostProcessGuards(raw, out, P.ROMAN).text, out);
});

test("a wrongly detected language is heard again in the chosen one", () => {
  const mine = (language) => TranscriptCore.retryLanguage(JSON.stringify({ language }), "auto", "en,hi");
  assert.deepStrictEqual(["Vietnamese", "Urdu", "Hindi", "English"].map(mine), ["hi", "hi", null, null]);
  const retry = (language, lang) => TranscriptCore.retryLanguage(JSON.stringify({ text: "x", language }), lang);
  assert.strictEqual(retry("korean", "hinglish"), "hi");
  assert.strictEqual(retry("spanish", "en"), "en");
  assert.strictEqual(retry("english", "hinglish"), null);
  assert.strictEqual(retry("urdu", "hi"), null);
  assert.strictEqual(retry("korean", "auto"), null);
});

test("old Hindi/Hinglish settings move to Auto, keeping the script choice", () => {
  const { Store } = require("../main/store");
  for (const [lang, deva] of [["hi", true], ["hinglish", false]]) {
    const dir = fs.mkdtempSync(path.join(os.tmpdir(), "w-"));
    new Store(dir).put("lang", lang);
    const s = new Store(dir);
    assert.strictEqual(s.str("lang"), "auto");
    assert.strictEqual(s.bool("deva"), deva);
  }
  assert.strictEqual(new Store(fs.mkdtempSync(path.join(os.tmpdir(), "w-"))).str("lang"), "auto");
});

test("Hindi translated to English is rejected", () => {
  const core = require("../main/transcript_core");
  const raw = "I think people recognize it quickly. लेकिन मुझे कल बैंक जाना है और वहाँ से दूध लाना है।";
  const why = (out) => core.applyPostProcessGuards(raw, out, "sys").rejectedReason;
  assert.equal(why("I think people recognize it quickly. But I have to go to the bank tomorrow and bring milk from there."), "translated");
  assert.ok(!why("I think people recognize it quickly. Lekin mujhe kal bank jaana hai aur wahan se doodh lana hai."));
});

test("stutters and taken-back Hindi are not treated as translation", () => {
  const core = require("../main/transcript_core");
  const why = (raw, out) => core.applyPostProcessGuards(raw, out, "sys").rejectedReason;
  assert.ok(!why("The men, men, men arrived at noon.", "The men, men, men arrived at noon."));
  assert.notEqual(why("mujhe bank jana hai nahi nahi send the file", "Send the file."), "translated");
});

test("the backup key gets its own turn and cooldown for each model", () => {
  const Cooldown = require("../main/cooldown");
  const st = (v) => ({ str: (k) => v[k] || "" });
  assert.deepStrictEqual(Cooldown.routes(st({ key2: "b" }), "a", ["m"]).map((r) => r.slice(1)), [["m", "a"], ["m", "b"]]);
  assert.strictEqual(Cooldown.routes(st({ key2: "b", baseUrl: "http://x" }), "a", ["m"]).length, 1);
  Cooldown.setCooldown("m", 60000);
  assert.deepStrictEqual(Cooldown.routes(st({ key2: "b" }), "a", ["m"]).map((r) => r[2]), ["b"]);
  Cooldown.clear?.();
});

test("a used-up Groq limit falls back to the Google key", async () => {
  const Engine = require("../main/engine");
  const real = global.fetch;
  global.fetch = async (url) => String(url).includes("googleapis")
    ? new Response(JSON.stringify({ candidates: [{ content: { parts: [{ audioTranscription: { text: "namaste" } }] } }] }))
    : new Response("{}", { status: 429 });
  const v = { gkey: "g" };
  let used = 0;
  try {
    assert.strictEqual(await Engine.transcribeAny({ str: (k) => v[k] || "", countUse: () => used++ }, "a", Buffer.from("x"), "auto", "", "audio/webm"), "namaste");
    assert.strictEqual(used, 1);
  } finally {
    global.fetch = real;
    require("../main/cooldown").clear?.();
  }
});
