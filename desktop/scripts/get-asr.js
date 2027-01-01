// Fetches the on-computer speech engine (tinyasr, Apache-2.0) and its Hindi model into asr/. Run before electron-builder.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const path = require("node:path");
const zlib = require("node:zlib");

const REV = "82df8aaa266baacd80f54f80459028dd24e55b31";
const OUT = path.join(__dirname, "../asr");
const FILES = { "web/tinyasr.wasm": "tinyasr.wasm", "models/hi-mr-ur.tzf.gz": "hi.tzf", "models/silero_vad.onnx.gz": "vad.onnx" };

(async () => {
  fs.mkdirSync(OUT, { recursive: true });
  for (const [from, to] of Object.entries(FILES)) {
    const r = await fetch(`https://github.com/dkaraush/tinyasr/raw/${REV}/${from}`);
    if (!r.ok) throw new Error(`${from}: ${r.status}`);
    const data = Buffer.from(await r.arrayBuffer());
    fs.writeFileSync(path.join(OUT, to), from.endsWith(".gz") ? zlib.gunzipSync(data) : data);
  }
})();
