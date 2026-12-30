// Temporary probe: which language codes Groq Whisper accepts (an invalid one makes it list them).
const fs = require("fs"), path = require("path");
(async () => {
  const f = path.join(__dirname, "clips", "en1_short.mp3");
  const form = new FormData();
  form.append("file", new Blob([fs.readFileSync(f)]), "a.mp3");
  form.append("model", "whisper-large-v3"); form.append("language", "xx");
  const r = await fetch("https://api.groq.com/openai/v1/audio/transcriptions", { method: "POST", headers: { Authorization: "Bearer " + process.env.GROQ_TEST_KEY }, body: form });
  console.log("LANGS", r.status, await r.text());
})();
