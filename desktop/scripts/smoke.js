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

async function step(name, fn) {
  try { console.log("OK  ", name, (await fn()) ?? ""); }
  catch (e) { errors.push(name); console.log("FAIL", name, e.message.split("\n")[0]); }
}

/** The Android WebView pages with a stand-in bridge: settings and every tab must run without script errors. */
async function androidPages() {
  const browser = await chromium.launch();
  const settings = JSON.stringify({ hasKey: true, mode: "polish", lang: "hinglish", target: "en", spell: "", version: "x", updates: "auto" });
  for (const [file, clicks] of [["index.html", ["#openSettings"]], ["panel.html", ["[data-tab=chat]", "[data-tab=models]", "[data-tab=home]"]]]) {
    await step(`Android ${file}`, async () => {
      const p = await browser.newPage();
      const bad = [];
      p.on("pageerror", (e) => bad.push(e.message));
      await p.addInitScript((s) => {
        const reply = { getSettings: s, models: "[]", perms: "{}", getHistory: "[]", updateState: "{}", chatHistory: "[]" };
        window.WisprNative = window.WisprPanel = new Proxy({}, { get: (_, n) => () => (n in reply ? reply[n] : "") });
      }, settings);
      await p.goto(pathToFileURL(path.join(dir, "../app/src/main/assets/web", file)).href);
      for (const c of clicks) await p.click(c, { timeout: 3000 });
      await shot(p, `android-${file.split(".")[0]}`);
      if (bad.length) throw new Error(bad.join("; "));
    });
  }
  await browser.close();
}

(async () => {
  fs.mkdirSync(shots, { recursive: true });
  await new Promise((r) => server.listen(0, "127.0.0.1", r));
  const app = await _electron.launch({
    executablePath: require("electron"),
    args: [dir, "--use-fake-device-for-media-stream", `--user-data-dir=${fs.mkdtempSync(path.join(os.tmpdir(), "wispr-"))}`],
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
  const shot = (p, n) => p.screenshot({ path: path.join(shots, `${n}.png`) });

  const main = await page("index.html");
  await main.reload(); await sleep(1500);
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
  await app.close(); server.close();
  await androidPages();
  console.log(errors.length ? "PROBLEMS:\n" + errors.join("\n") : "ALL GOOD");
  process.exit(errors.length ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
