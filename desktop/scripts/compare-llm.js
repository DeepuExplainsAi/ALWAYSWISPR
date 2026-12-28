// Runs the app's own dictation prompts through two models and prints the answers side by side.
// GROQ_TEST_KEY=... node desktop/scripts/compare-llm.js
const P = require("../main/prompts");
const groq = require("../main/groq");

const MODELS = ["openai/gpt-oss-120b", "qwen/qwen3.8-27b"];
// As Whisper hears fast speech: run-ons, changes of mind halfway, sound-alike words, no punctuation.
const SAID = [
  "अच्छा सुनो कल की meeting चार बजे रख लो नहीं चार नहीं साढ़े पाँच और Rahul को भी अरे Rahul छोड़ो वो छुट्टी पे है Priya को बुला लेना and tell her to bring the laptop no not the laptop the projector",
  "so basically the client wants the delivery by Monday I mean he said Monday but then उसने बोला कि बुधवार तक भी चलेगा but payment पहले चाहिए half half नहीं पूरा नहीं आधा advance और बाकी delivery के बाद",
  "मेरी whisper flow वाली app में hing lish बोलता हूँ तो वो सब english में लिख देता है यार मतलब जो हिंदी में बोला वो हिंदी में ही रहे roman में and the english part should stay as it is",
  "उसको बोल देना की में आज नहीं आ पाउँगा तबियत ठीक नहीं है fever है एक सौ दो but I will join the call at three no make it three thirty and send me the file before that वरना में देख नहीं पाउँगा",
  "can you please book two tickets sorry three tickets मम्मी भी आ रही है for Jaipur on the fifteenth no sixteenth सुबह वाली train और अगर train full हो तो bus देख लेना लेकिन AC वाली",
];
const MODES = { polish: P.POLISH_AUTO, translate: P.translate("en") };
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
