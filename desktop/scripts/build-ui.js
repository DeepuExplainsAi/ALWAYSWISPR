// Builds renderer/ from the Android HTML (single source of truth) plus a few desktop-only patches.
// Every patch must match, so if the Android HTML changes in a way that breaks one, the build fails loudly.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const fs = require("node:fs");
const vm = require("vm");
const path = require("node:path");

const WEB = path.join(__dirname, "../../app/src/main/assets/web");
const OUT = path.join(__dirname, "../renderer");
const UI = path.join(__dirname, "../ui");

const PERMS = `const PERMS = [
    ["mic","Microphone","So Always Wispr can hear you"],
    ...(/Mac/.test(navigator.platform) ? [["paste","Type into other apps","Allow Accessibility so Always Wispr can paste your words into the app you are using"]] : [])
  ];`;

const SHORTCUT_ROWS = `<div class="row"><label for="hotkeyIn">Dictation shortcut<small id="hotkeyNote">Press it to start talking, press it again to type. Esc cancels.</small></label><input class="field" id="hotkeyIn" readonly style="width:11rem;text-align:center"></div>
      <div class="row"><label for="panelKeyIn">Mini window shortcut<small>Modes, Edit text, AI chat</small></label><input class="field" id="panelKeyIn" readonly style="width:11rem;text-align:center"></div>
      <div class="row"><label for="autoSw">Start with the computer<small>Always Wispr waits quietly in the tray</small></label><input type="checkbox" class="switch" id="autoSw"></div>`;

function rep(src, from, to, label) {
  const hit = typeof from === "string" ? src.includes(from) : from.test(src);
  if (!hit) throw new Error(`build-ui: patch "${label}" no longer matches the Android HTML`);
  return src.replace(from, () => to);
}

function patchIndex(h) {
  const p = (from, to, label) => (h = rep(h, from, to, label));
  p(/Allow the mic and the Always Wispr orb once\.[^<]*/, "Allow the mic once. Then press your Always Wispr shortcut (Ctrl+Shift+Space, or ⌘+Shift+Space on Mac) in any app, speak, press it again, and your words get typed right there.", "onboarding");
  p(/Your key is locked with Android Keystore encryption on this phone\. Audio goes straight from your phone to Groq/, "Your key is locked with your system keychain and never shown again. Audio goes straight from your computer to Groq", "privacy");
  p("Allow these once. Always Wispr then works over every keyboard, in every app.", "Allow these once. Always Wispr then works in every app.", "perms text");
  p(/<div class="tip hidden" id="restrictedTip">[\s\S]*?<\/div>/, '<div id="restrictedTip" style="display:none"></div>', "restrictedTip");
  p(/<p class="privacy"[^>]*>When you turn on the keyboard, Android shows[^<]*<\/p>/, "", "no keyboard warning");
  h = h.replace(/\s*<li data-phone>[^\n]*<\/li>/g, ""); // phone-only What's new items, if any
  p("Saved only on this phone", "Saved only on this computer", "privacy");
  p(/<div class="row"><label for="bubbleSw">[\s\S]*?id="bubbleSw"><\/div>/, '<div class="row"><label for="bubbleSw">Floating pill<small>A compact silk-wave pill at the bottom of the screen while you speak (✕ cancels, ✓ types). It only adds text, never deletes.</small></label><input type="checkbox" class="switch" id="bubbleSw"></div>', "bubble row");
  p(/<div class="row"><label for="holdSel">/, SHORTCUT_ROWS + `\n      <div class="row"><label for="holdSel">`, "shortcut rows");
  p("Auto: on Wi-Fi, opening Always Wispr downloads, checks and installs it; Android may ask you to confirm. Your key and settings stay.", "A card appears here when a new version is out. It downloads inside Always Wispr and installs when you open Always Wispr, or when you tap Install. Your key and settings stay.", "updates text");
  p('<option value="auto">Auto download</option><option value="notify">Just notify me</option>', '<option value="auto">Check automatically</option>', "update options");
  p(/<p class="legal">Every update is checked before install:[^<]*<\/p>/, '<p class="legal">Updates download inside Always Wispr from this project\'s GitHub Releases and are checked against their checksum before install.</p>', "update legal");
  p("runs inside its Android app.", "runs inside its desktop app.", "no bridge");
  p(/const PERMS = \[[\s\S]*?\n  \];/, PERMS, "PERMS");
  p("</style>", fs.readFileSync(path.join(UI, "desktop.css"), "utf8") + "</style>", "desktop css");
  p("  /* ---------- boot ---------- */", fs.readFileSync(path.join(UI, "settings.js"), "utf8") + "\n  /* ---------- boot ---------- */", "boot marker");
  return h;
}

function patchPanel(h) {
  h = rep(h, /\$\("dictLbl"\)\.textContent = N\.hasTarget\(\)[^;]*;/, '$("dictLbl").textContent = "Speak into the text box";', "dictLbl");
  return rep(h, "</style>", ".top{-webkit-app-region:drag}.top button{-webkit-app-region:no-drag}\n</style>", "drag region");
}

// A name declared twice (Android page vs PC additions) kills the whole page script.
function checked(html) {
  for (const [, js] of html.matchAll(/<script>([\s\S]*?)<\/script>/g)) new vm.Script(js);
  return html;
}

function build() {
  fs.rmSync(OUT, { recursive: true, force: true });
  fs.mkdirSync(OUT, { recursive: true });
  const read = (f) => fs.readFileSync(path.join(WEB, f), "utf8").replace(/\r\n/g, "\n");
  fs.writeFileSync(path.join(OUT, "index.html"), checked(patchIndex(read("index.html"))));
  fs.writeFileSync(path.join(OUT, "panel.html"), checked(patchPanel(read("panel.html").replace('<script src="emoji.js"></script>\n', "").replace('<link rel="stylesheet" href="theme.css">\n', ""))));
  fs.copyFileSync(path.join(WEB, "support-qr.png"), path.join(OUT, "support-qr.png"));
  fs.copyFileSync(path.join(UI, "bubble.html"), path.join(OUT, "bubble.html"));
}

if (require.main === module) build();
module.exports = { build, patchIndex, patchPanel };
