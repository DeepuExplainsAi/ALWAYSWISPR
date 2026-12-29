// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
// Clicks every button of the keyboard panel in Chromium with a fake phone bridge; fails on a page error or a squeezed chat.
// Run: npm i --no-save playwright && npx playwright install chromium && node scripts/e2e.mjs
import { chromium } from "playwright";
import { mkdirSync } from "node:fs";

const page_ = new URL("../app/src/main/assets/web/panel.html", import.meta.url).href;
const bridge = () => {
  const settings = { aiProvider: "gpt", mode: "write", lang: "auto", target: "en", stt: "", llm: "", chatModel: "", dark: true, kbGlide: true };
  const answers = {
    getSettings: () => JSON.stringify(settings), setSetting: (k, v) => { settings[k] = v; },
    models: () => "[]", clips: () => JSON.stringify([{ t: "hello", time: 1 }]), chatHistory: () => "[]", pins: () => "[]", clipTimes: () => "[1]", images: () => "[]", themes: () => "",
    canSearch: () => true, del: a => (window.deleted ||= []).push(a), hasTarget: () => true, takeAsk: () => "", takeSearch: () => "", adHeight: () => 0, klipyKey: () => "",
  };
  window.WisprPanel = new Proxy(answers, { get: (o, k) => o[k] || (() => "") });
};

mkdirSync("e2e", { recursive: true });
const browser = await chromium.launch();
const problems = [];
for (const tab of ["home", "edit", "chat", "models", "clip", "emoji"]) {
  const page = await browser.newPage({ viewport: { width: 360, height: 300 }, hasTouch: true });
  page.on("pageerror", e => problems.push(`${tab}: ${e.message}`));
  await page.addInitScript(bridge);
  await page.goto(`${page_}#tab=${tab}`);
  await page.screenshot({ path: `e2e/${tab}.png` });
  if (tab === "chat") {
    const room = (await page.locator("#msgs").boundingBox())?.height ?? 0;
    if (room < 140) problems.push(`chat: only ${room}px for messages`);
  }
  if (tab === "chat") { // hold the delete key: the keyboard must get down (0), then up (1)
    await page.locator("#t-chat [data-del]").click({ delay: 700 });
    const got = await page.evaluate(() => (window.deleted || []).join());
    if (got !== "0,1") problems.push(`chat delete key sent "${got}"`);
  }
  const buttons = page.locator("button:visible");
  const count = Math.min(await buttons.count(), 60);
  for (let i = 0; i < count; i++) {
    await page.evaluate(t => window.WisprPanelTab(t), tab);
    await buttons.nth(i).click({ timeout: 1000 }).catch(() => {});
  }
  console.log(`${tab}: clicked ${count}`);
  await page.close();
}
await browser.close();
if (problems.length) { console.error(problems.join("\n")); process.exit(1); }
