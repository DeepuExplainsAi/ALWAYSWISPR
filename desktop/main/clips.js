// Port of ClipHistory.kt: the last things copied, newest first, encrypted on this computer.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const path = require("node:path");
const Crypto = require("./crypto");

const MAX = 25;
const MAX_CHARS = 5000;

function make(dir, clipboard) {
  const file = path.join(dir, "clips.enc");
  const list = () => { try { return JSON.parse(Crypto.decStr(fs.readFileSync(file))); } catch { return []; } };
  const save = (items) => { try { fs.writeFileSync(file, Crypto.encStr(JSON.stringify(items))); } catch {} };
  const add = (text) => {
    const t = String(text).slice(0, MAX_CHARS);
    if (t.trim()) save([t, ...list().filter((x) => x !== t)].slice(0, MAX));
  };
  let seen = clipboard.readText(); // what was copied before Wispr started is left alone
  return {
    list,
    remove: (text) => save(list().filter((x) => x !== text)),
    clear: () => save([]),
    /** Password managers mark secrets with this format: those are never kept. */
    poll() {
      const now = clipboard.readText();
      if (now === seen) return;
      seen = now;
      if (!clipboard.has("ExcludeClipboardContentFromMonitorProcessing")) add(now);
    },
  };
}

module.exports = { make };
