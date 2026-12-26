// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
// Port of Parallel.kt: the same thing said several ways goes on separate lines.
const words = (s) => new Set(s.toLowerCase().split(/[^\p{L}\p{M}\p{N}']+/u).filter(Boolean));

function alike(a, b) {
  const x = words(a), y = words(b);
  return Math.min(x.size, y.size) >= 5 && [...x].filter((w) => y.has(w)).length >= 0.7 * Math.max(x.size, y.size);
}

function sentence(s) {
  const t = s.trim().replace(/,+$/, "");
  return "- " + t[0].toUpperCase() + t.slice(1) + (/[.?!।]$/.test(t) ? "" : ".");
}

const layout = (text) => text.split("\n").map((line) => {
  if (line.startsWith("- ")) return line;
  const parts = line.split(/(?<=[.?!,।])[ \t]+/), out = [];
  let plain = [];
  for (let i = 0, end; i < parts.length; i = end) {
    for (end = i + 1; end < parts.length && alike(parts[end - 1], parts[end]); end++);
    if (end - i === 1) { plain.push(parts[i]); continue; }
    if (plain.length) out.push(plain.join(" "));
    plain = [];
    out.push(parts.slice(i, end).map(sentence).join("\n"));
  }
  if (plain.length) out.push(plain.join(" "));
  return out.join("\n");
}).join("\n");

module.exports = { layout };
