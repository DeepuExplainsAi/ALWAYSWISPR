// Temporary probe: what Whisper returns with no language and with Hindi forced.
const fs = require("fs"), path = require("path");
const dir = path.join(__dirname, "clips");
(async () => {
  for (const f of fs.readdirSync(dir).sort()) for (const model of ["whisper-large-v3", "whisper-large-v3-turbo"]) for (const lang of [null, "hi"]) {
    const form = new FormData();
    form.append("file", new Blob([fs.readFileSync(path.join(dir, f))]), f);
    form.append("model", model); form.append("temperature", "0"); form.append("response_format", "verbose_json");
    if (lang) form.append("language", lang);
    const r = await fetch("https://api.groq.com/openai/v1/audio/transcriptions", { method: "POST", headers: { Authorization: "Bearer " + process.env.GROQ_TEST_KEY }, body: form });
    const j = await r.json();
    console.log(f, model, lang || "auto", r.status, j.language, JSON.stringify(j.text || j.error));
    await new Promise((s) => setTimeout(s, 4000));
  }
})();
