// Speech to text on this computer (tinyasr WebAssembly): port of Asr.kt. Runs in its own thread.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const path = require("node:path");
const { Worker, isMainThread, parentPort, workerData } = require("node:worker_threads");

if (isMainThread) {
  const dir = path.join(__dirname, "../asr").replace("app.asar", "app.asar.unpacked");
  const available = () => fs.existsSync(path.join(dir, "hi.tzf"));
  // One model file per group of languages. Hindi is in the app; the others are downloaded when first needed (~35 MB).
  const PACKS = "bn en-es-it-pt fa hi-mr-ur gu-bn-pa-si-or-as ta-te-kn-ml am ar be bg-sr-hr-bs-sl-mk el en-km en-ru-uk fr-de he hu-fi-et id-ms ja ka-hy kk-ky ko ku lt-lv mn my nl-sv-no-da-is-af pl-cs-sk ro-sq tg th-lo tk tr-az tt-ba uz vi yue zh".split(" ");
  const SOURCE = "https://github.com/dkaraush/tinyasr/raw/82df8aaa266baacd80f54f80459028dd24e55b31/models/";
  const code = (lang) => (["auto", "hinglish", "bho"].includes(lang) ? "hi" : lang);
  const pack = (lang) => PACKS.find((p) => p.split("-").includes(code(lang)));
  const supports = (lang) => !!pack(lang);
  let store = dir; // downloaded packs; main.js moves this to the user's data folder
  const init = (d) => { store = d; };
  const fetching = new Map();

  /** The pack's model file, or "" while it is still being downloaded (the download starts here). */
  function packFile(lang) {
    const p = pack(lang);
    if (!p) return "";
    if (p === "hi-mr-ur") return path.join(dir, "hi.tzf");
    const file = path.join(store, `asr-${p}.tzf`);
    if (fs.existsSync(file)) return file;
    if (!fetching.has(p)) fetching.set(p, fetch(`${SOURCE}${p}.tzf.gz`)
      .then(async (r) => {
        if (!r.ok) throw new Error(r.status);
        fs.writeFileSync(file + ".part", require("node:zlib").gunzipSync(Buffer.from(await r.arrayBuffer())));
        fs.renameSync(file + ".part", file);
      })
      .catch(() => {})
      .finally(() => fetching.delete(p)));
    return "";
  }
  const fetched = (lang) => fetching.get(pack(lang));

  let worker = null, seq = 0;
  const waiting = new Map();

  function start() {
    if (worker) return worker;
    worker = new Worker(__filename, { workerData: dir });
    worker.unref();
    const drop = () => { worker = null; for (const done of waiting.values()) done(null); waiting.clear(); };
    worker.on("message", ([id, text]) => { waiting.get(id)?.(text); waiting.delete(id); });
    worker.on("error", drop);
    worker.on("exit", drop);
    return worker;
  }

  /** Loads the models ahead of time. */
  const warm = (lang = "hi") => { if (available() && packFile(lang)) start(); };

  /** The words in a 16 kHz mono 16-bit WAV, or null if this computer could not do it. */
  function transcribe(wav, lang = "hi") {
    if (!available() || wav.length <= 44 || wav.toString("ascii", 0, 4) !== "RIFF" || wav.readUInt32LE(24) !== 16000) return Promise.resolve(null);
    const file = packFile(lang);
    if (!file) return Promise.resolve(null);
    // a second of quiet first: speech that starts with the recording loses its first sentence
    const pcm = new Float32Array(((wav.length - 44) >> 1) + 24000);
    for (let i = 0; i < (wav.length - 44) >> 1; i++) pcm[16000 + i] = wav.readInt16LE(44 + i * 2) / 32768;
    return new Promise((done) => {
      const id = ++seq;
      waiting.set(id, done);
      start().postMessage([id, pcm, file, code(lang)], [pcm.buffer]);
    });
  }

  module.exports = { available, warm, transcribe, supports, init, fetched };
} else {
  const read = (f) => fs.readFileSync(path.join(workerData, f));
  const { exports: w } = new WebAssembly.Instance(new WebAssembly.Module(read("tinyasr.wasm")), { env: { now: () => performance.now() / 1000 } });
  const bytes = () => new Uint8Array(w.memory.buffer); // taken anew: the memory moves when it grows
  const put = (data) => { const at = w.tinyasr_alloc(data.length); bytes().set(data, at); return at; };
  const text = (at) => { const b = bytes(); return Buffer.from(b.subarray(at, b.indexOf(0, at))).toString(); };

  const vad = read("vad.onnx");
  const err = w.tinyasr_alloc(512);
  let models = 0, loaded = "";
  function load(file) {
    if (file === loaded) return;
    if (models) w.tinyasr_free(models); // one language pack in memory at a time
    const asr = fs.readFileSync(file);
    const a = put(asr), v = put(vad);
    models = w.tinyasr_load(a, asr.length, v, vad.length, err, 512);
    w.tinyasr_dealloc(a, asr.length);
    w.tinyasr_dealloc(v, vad.length);
    if (!models) throw new Error(text(err));
    loaded = file;
  }

  parentPort.on("message", ([id, pcm, model, lang]) => {
    load(model);
    const name = Buffer.from(lang + "\0"), l = put(name);
    const file = w.tinyasr_file_new(models, l, 4, err, 512);
    w.tinyasr_dealloc(l, name.length);
    if (!file) return parentPort.postMessage([id, null]);
    const at = put(new Uint8Array(pcm.buffer));
    w.tinyasr_file_push(file, at, pcm.length);
    w.tinyasr_file_finish(file);
    let out = "";
    for (let p; (p = w.tinyasr_file_next(file)); )
      for (const word of JSON.parse(text(p))) out += (out && !word.join ? " " : "") + word.text;
    w.tinyasr_file_free(file);
    w.tinyasr_dealloc(at, pcm.byteLength);
    parentPort.postMessage([id, out]);
  });
}
