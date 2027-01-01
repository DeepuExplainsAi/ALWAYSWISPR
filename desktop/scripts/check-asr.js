// Run by the packaged app (ELECTRON_RUN_AS_NODE=1): ASR must work from inside app.asar.
const fs = require("fs"), path = require("path");
const asr = require(path.join(process.resourcesPath, "app.asar/main/asr"));
asr.transcribe(fs.readFileSync(path.join(__dirname, "../test/fixtures/hindi.wav"))).then((text) => {
  console.log("ASR:", text);
  process.exit(/meeting/.test(text || "") ? 0 : 1);
});
