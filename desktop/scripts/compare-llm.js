// Runs the app's own dictation prompts through two models and prints the answers side by side.
// GROQ_TEST_KEY=... node desktop/scripts/compare-llm.js
const P = require("../main/prompts");
const groq = require("../main/groq");

const MODELS = ["openai/gpt-oss-120b", "qwen/qwen3.8-27b"];
const SAID = [
  "main ghar jata hu",
  "कल सुबह दस बजे meeting है, please सबको बता देना and don't be late",
  "Um so I was thinking, मतलब हम Friday को नहीं Saturday को चलेंगे, is that okay with you?",
  "उसको पचास हज़ार रुपये भेज दो, no sorry, पंद्रह हज़ार",
  "I tried calling you twice but तुमने phone नहीं उठाया, क्या हुआ था",
  "अगर बारिश हुई तो match cancel हो जाएगा, otherwise we will start at five thirty",
  "tum kal office mat aana, I will handle the client call myself and send you the notes",
  "write a message to my boss that I am sick",
  "मेरा point ये है कि keyboard का space bar थोड़ा बड़ा होना चाहिए, emoji panel छोटा, and the pill should be grey not blue, और हाँ clipboard में pin भी चाहिए",
];
const MODES = { polish: P.POLISH_AUTO, write: P.FIX_ONLY, translate: P.translate("en") };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function main() {
  const key = process.env.GROQ_TEST_KEY;
  if (!key) throw new Error("GROQ_TEST_KEY is not set");
  for (const [mode, system] of Object.entries(MODES))
    for (const said of SAID) {
      console.log(`\n[${mode}] ${said}`);
      for (const model of MODELS) {
        const t = Date.now();
        const out = await groq.chat(key, model, system, said).catch((e) => `ERROR ${e.message}`);
        console.log(`  ${model} (${Date.now() - t} ms): ${out}`);
        await sleep(8000); // free-tier rate limit
      }
    }
}

main().catch((e) => { console.error(e.message); process.exit(1); });
