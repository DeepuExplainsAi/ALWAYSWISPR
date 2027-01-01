// Boots the real app with a fake microphone and a local fake Groq, then clicks through it. Used by CI.
// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
const http = require("node:http");
const fs = require("node:fs");
const os = require("node:os");
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { _electron, chromium } = require("playwright-core");

const dir = path.join(__dirname, "..");
const shots = path.join(dir, "smoke");
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const errors = [];
let uploads = 0;

const server = http.createServer((req, res) => {
  req.resume().on("end", () => {
    res.setHeader("content-type", "application/json");
    if (req.url.endsWith("/models")) return res.end(JSON.stringify({ data: ["whisper-large-v3", "openai/gpt-oss-120b", "openai/gpt-oss-20b"].map((id) => ({ id })) }));
    if (req.url.endsWith("/transcriptions")) { uploads++; return res.end(JSON.stringify({ text: "hello from the smoke test", segments: [] })); }
    res.end(JSON.stringify({ choices: [{ message: { content: "Hello from the smoke test." } }] }));
  });
});

const shot = (p, n) => p.screenshot({ path: path.join(shots, `${n}.png`) });

async function step(name, fn) {
  try { console.log("OK  ", name, (await fn()) ?? ""); }
  catch (e) { errors.push(name); console.log("FAIL", name, e.message.split("\n")[0]); }
}

/** The pill wave with a scripted mic level: flat in room noise, moving with near and far voice. */
async function wave() {
  const browser = await chromium.launch();
  await step("wave follows the voice only", async () => {
    const p = await browser.newPage({ viewport: { width: 120, height: 32 }, deviceScaleFactor: 4 });
    await p.addInitScript(() => {
      window.amp = 0;
      window.WisprBubble = { level: () => window.amp && window.amp * (0.8 + Math.random() * 0.4), click() {}, drag() {}, on: (cb) => (window.state = cb) };
    });
    await p.goto(pathToFileURL(path.join(dir, "ui/bubble.html")).href);
    await p.evaluate(() => window.state("rec"));
    const rows = () => p.evaluate(() => { // canvas rows that have ink
      const c = document.getElementById("w"), d = c.getContext("2d").getImageData(0, 0, c.width, c.height).data;
      return new Set([...d.keys()].filter((i) => i % 4 === 3 && d[i] > 20).map((i) => (i / 4 / c.width) | 0)).size;
    });
    const at = async (amp, name) => {
      await p.evaluate((a) => (window.amp = a), amp); await sleep(1500);
      await p.screenshot({ path: path.join(shots, `${name}.png`), omitBackground: true });
      return rows();
    };
    await sleep(500); // the mic is starting and reports 0
    const quiet = await at(0.004, "wave-silent");
    const loud = await at(0.15, "wave-voice");
    await at(0.004, "wave-after");
    const far = await at(0.02, "wave-far-voice");
    const result = `rows: silent ${quiet}, voice ${loud}, far ${far}`;
    if (quiet > 6 || loud < 40 || far < 15) throw new Error(result);
    return result;
  });
  await browser.close();
}

/** The Android WebView pages with a stand-in bridge: settings and every tab must run without script errors. */
async function androidPages() {
  const browser = await chromium.launch();
  const settings = JSON.stringify({ hasKey: true, askedSpeaks: true, mode: "polish", lang: "auto", target: "en", spell: "", version: "x", updates: "auto" });
  for (const [file, clicks] of [["index.html", ["#newsCardOk", "#openSettings"]], ["panel.html", ["[data-tab=chat]", "[data-tab=models]", "[data-tab=home]"]]]) {
    await step(`Android ${file}`, async () => {
      const p = await browser.newPage();
      const bad = [];
      p.on("pageerror", (e) => bad.push(e.message));
      await p.addInitScript((s) => {
        const reply = { getSettings: s, models: "[]", perms: "{}", getHistory: "[]", updateState: "{}", chatHistory: "[]" };
        window.WisprNative = window.WisprPanel = new Proxy({}, { get: (_, n) => () => (n in reply ? reply[n] : "") });
      }, settings);
      await p.goto(pathToFileURL(path.join(dir, "../app/src/main/assets/web", file)).href);
      for (const c of clicks) await p.click(c, { timeout: 3000 }).catch((e) => { if (c !== "#newsCardOk") throw e; }); // only shown after an update
      await shot(p, `android-${file.split(".")[0]}`);
      if (file === "index.html") for (const width of [320, 411]) { // the settings sheet on small phones
        await p.setViewportSize({ width, height: 760 });
        await p.locator("#usage").scrollIntoViewIfNeeded();
        await shot(p, `android-settings-${width}`);
        for (const [btn, want] of [["#key2Save", "Paste the key"], ["#key2Test", "No key saved"], ["#key2Remove", "removed"], ["#gkeyTest", "No key saved"]]) {
          await p.click(btn, { timeout: 3000 });
          const got = await p.textContent(btn.startsWith("#g") ? "#gkeyStatus" : "#key2Status");
          if (!got.includes(want)) bad.push(`${btn}: ${got}`);
        }
      }
      if (bad.length) throw new Error(bad.join("; "));
    });
  }
  for (const theme of [true, false]) await step(`keyboard window ${theme ? "dark" : "light"}`, async () => {
    const p = await browser.newPage({ viewport: { width: 411, height: 360 }, deviceScaleFactor: 2 });
    const bad = [];
    p.on("pageerror", (e) => bad.push(e.message));
    await p.addInitScript((s) => {
      const reply = { getSettings: s, models: "[]", chatHistory: "[]", sourceText: "kal meeting hai", clips: '["pehla","doosra"]' };
      window.WisprPanel = new Proxy({}, { get: (_, n) => () => (n in reply ? reply[n] : "") });
    }, JSON.stringify({ ...JSON.parse(settings), dark: theme }));
    await p.goto(pathToFileURL(path.join(dir, "../app/src/main/assets/web/panel.html")).href + "#tab=edit");
    for (const t of ["edit", "home", "chat", "models"]) {
      await p.click(`[data-tab=${t}]`, { timeout: 3000 });
      if (!(await p.isVisible(`#t-${t}`))) throw new Error(t + " tab is blank");
      await shot(p, `kbwin-${theme ? "dark" : "light"}-${t}`);
    }
    if (bad.length) throw new Error(bad.join("; "));
  });
  await browser.close();
}

(async () => {
  fs.mkdirSync(shots, { recursive: true });
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const app = await _electron.launch({
    executablePath: require("electron"),
    args: [dir, "--use-fake-device-for-media-stream", "--force-device-scale-factor=1.25", // scaled display: where a dragged window used to grow
       `--user-data-dir=${fs.mkdtempSync(path.join(os.tmpdir(), "wispr-"))}`],
    env: { ...process.env, WISPR_GROQ_BASE: `http://127.0.0.1:${server.address().port}/` },
  });
  const hook = (p) => {
    const name = () => p.url().split("/").pop();
    p.on("console", (m) => m.type() === "error" && errors.push(`${name()}: ${m.text()}`));
    p.on("pageerror", (e) => errors.push(`${name()}: ${e.message}`));
  };
  app.on("window", hook); app.windows().forEach(hook);
  const page = async (file) => {
    for (let i = 0; i < 50; i++) { const w = app.windows().find((w) => w.url().includes(file)); if (w) return w; await sleep(200); }
    throw new Error(`no window ${file}`);
  };

  const main = await page("index.html");
  await main.reload(); await sleep(1500);
  if (await main.isVisible("#speaksOk")) await main.click("#speaksOk"); // first launch asks which languages you speak
  const bubble = await page("bubble.html");
  await step("microphone opens", () => bubble.evaluate(() => Promise.resolve("")));
  await step("save key", async () => {
    await main.fill("#keyInput", "gsk_" + "a".repeat(40)); await main.press("#keyInput", "Enter"); await sleep(1500);
    if (!(await main.evaluate(() => JSON.parse(WisprNative.getSettings()).hasKey))) throw new Error("key not saved");
  });
  await shot(main, "1-home");
  await step("settings open", async () => {
    await main.click("#openSettings", { timeout: 3000 }); await sleep(800); await shot(main, "2-settings");
    if (!(await main.evaluate(() => !!document.querySelector("dialog[open]")))) throw new Error("no dialog");
  });
  await step("every switch and picker saves", () => main.evaluate(() => {
    const bad = [];
    for (const el of document.querySelectorAll("dialog[open] input[type=checkbox], dialog[open] select")) {
      if (el.type === "checkbox") { el.click(); el.click(); }
      else if (el.options.length) el.dispatchEvent(new Event("change", { bubbles: true }));
      else bad.push(el.id);
    }
    if (bad.length) throw new Error("empty pickers: " + bad);
  }));
  await main.keyboard.press("Escape");
  await step("dictate by shortcut", async () => {
    await app.evaluate(() => global.wispr.toggleDictation()); await sleep(2500); await shot(bubble, "3-pill");
    const s = await bubble.evaluate(() => [document.getElementById("pill").dataset.s, document.getElementById("msg").textContent]);
    if (s[0] !== "rec") throw new Error("pill says " + s.join(" "));
    await app.evaluate(() => global.wispr.toggleDictation()); await sleep(4000);
    if (!uploads) throw new Error("audio never sent");
    const clip = await app.evaluate(({ clipboard }) => clipboard.readText());
    if (!clip.includes("smoke test")) throw new Error("text not delivered: " + clip);
  });
  await step("mini window", async () => {
    await app.evaluate(() => global.wispr.togglePanel()); const p = await page("panel.html"); await sleep(1500); await shot(p, "4-panel");
  });
  await step("removed Android-only rows are hidden", async () => {
    await main.click("#openSettings");
    for (const id of ["holdSel", "payPauseSw"]) if (await main.isVisible("#" + id)) throw new Error(id + " visible");
  });
  await step("repo card and ASR switch", async () => {
    for (const q of ["dialog .repo", "#asrSw", "#pillSize"]) { const el = main.locator(q); await el.scrollIntoViewIfNeeded(); if (!(await el.isVisible())) throw new Error(q + " hidden"); }
    await shot(main, "5-settings-pill-asr");
    await main.locator("dialog .repo").scrollIntoViewIfNeeded(); await sleep(500); await shot(main, "6-repo-card");
    await main.keyboard.press("Escape"); await sleep(500);
    await main.locator("main .repo").scrollIntoViewIfNeeded(); await shot(main, "7-home-repo");
  });
  const size = () => app.evaluate(({ BrowserWindow }) => BrowserWindow.getAllWindows().find((w) => w.webContents.getURL().includes("bubble.html")).getSize().join("x"));
  for (const [percent, want] of [["50", "60x32"], ["100", "120x32"], ["300", "360x96"]]) await step(`pill ${percent}% keeps its size while dragged`, async () => {
    await main.evaluate((v) => WisprNative.setSetting("pillSize", JSON.stringify(v)), percent); await sleep(2000);
    await app.evaluate(() => global.wispr.toggleDictation()); await sleep(2000);
    const drag = async () => {
      await bubble.evaluate(() => { WisprBubble.drag("start", 500, 500); for (let i = 1; i <= 40; i++) WisprBubble.drag("move", 500 - (i % 20) * 3, 500 - (i % 20) * 2); WisprBubble.drag("end"); });
      await sleep(500);
      return size();
    };
    const first = await drag();
    for (let i = 0; i < 4; i++) await drag();
    const after = await drag();
    await shot(bubble, `8-pill-${percent}`);
    await app.evaluate(() => global.wispr.toggleDictation()); await sleep(3000);
    const off = after.split("x").some((n, i) => Math.abs(n - want.split("x")[i]) > 2);
    if (off || after !== first) throw new Error(`first drag ${first}, sixth ${after}`);
    return after;
  });
  await app.close(); server.close();
  await wave();
  await androidPages();
  console.log(errors.length ? "PROBLEMS:\n" + errors.join("\n") : "ALL GOOD");
  process.exit(errors.length ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
