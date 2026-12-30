// Temporary probe: English then Hindi in one clip, auto vs language=hi (large-v3 only: the daily limit is small).
const fs = require("fs"), path = require("path");
(async () => {
  for (const f of ["switch.mp3", "english.mp3"]) for (const lang of [null, "hi"]) {
    const form = new FormData();
    form.append("file", new Blob([fs.readFileSync(path.join(__dirname, "clips", f))]), f);
    form.append("model", "whisper-large-v3"); form.append("temperature", "0"); form.append("response_format", "verbose_json");
    if (lang) form.append("language", lang);
    const r = await fetch("https://api.groq.com/openai/v1/audio/transcriptions", { method: "POST", headers: { Authorization: "Bearer " + process.env.GROQ_TEST_KEY }, body: form });
    const j = await r.json();
    console.log("SW", f, lang || "auto", r.status, j.language, JSON.stringify(j.text || j.error.message));
  }
})();
