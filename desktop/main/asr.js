// Speech to text on this computer (tinyasr WebAssembly, Hindi model): port of Asr.kt. Runs in its own thread.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const path = require("node:path");
const { Worker, isMainThread, parentPort, workerData } = require("node:worker_threads");

if (isMainThread) {
  const dir = path.join(__dirname, "../asr").replace("app.asar", "app.asar.unpacked");
  const available = () => fs.existsSync(path.join(dir, "hi.tzf"));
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
  const warm = () => { if (available()) start(); };

  /** The words in a 16 kHz mono 16-bit WAV, or null if this computer could not do it. */
  function transcribe(wav) {
    if (!available() || wav.length <= 44 || wav.toString("ascii", 0, 4) !== "RIFF" || wav.readUInt32LE(24) !== 16000) return Promise.resolve(null);
    // a second of quiet first: speech that starts with the recording loses its first sentence
    const pcm = new Float32Array(((wav.length - 44) >> 1) + 24000);
    for (let i = 0; i < (wav.length - 44) >> 1; i++) pcm[16000 + i] = wav.readInt16LE(44 + i * 2) / 32768;
    return new Promise((done) => {
      const id = ++seq;
      waiting.set(id, done);
      start().postMessage([id, pcm], [pcm.buffer]);
    });
  }

  module.exports = { available, warm, transcribe, LANGS: ["auto", "hinglish", "hi", "bho"] };
} else {
  const read = (f) => fs.readFileSync(path.join(workerData, f));
  const { exports: w } = new WebAssembly.Instance(new WebAssembly.Module(read("tinyasr.wasm")), { env: { now: () => performance.now() / 1000 } });
  const bytes = () => new Uint8Array(w.memory.buffer); // taken anew: the memory moves when it grows
  const put = (data) => { const at = w.tinyasr_alloc(data.length); bytes().set(data, at); return at; };
  const text = (at) => { const b = bytes(); return Buffer.from(b.subarray(at, b.indexOf(0, at))).toString(); };

  const asr = read("hi.tzf"), vad = read("vad.onnx");
  const err = w.tinyasr_alloc(512);
  const a = put(asr), v = put(vad);
  const models = w.tinyasr_load(a, asr.length, v, vad.length, err, 512);
  w.tinyasr_dealloc(a, asr.length);
  w.tinyasr_dealloc(v, vad.length);
  if (!models) throw new Error(text(err));
  const hi = put(Buffer.from("hi\0"));

  parentPort.on("message", ([id, pcm]) => {
    const file = w.tinyasr_file_new(models, hi, 4, err, 512);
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
