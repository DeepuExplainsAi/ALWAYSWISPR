# Wispr handoff (read first)

**RULE FOR EVERY AI (owner):** before any work, read this whole file in detail. Keep updating it: before starting a
task, after each step, and before ending your turn (asked, changed, verified, not verified, next). Commit and push it.

**README downloads are one-click (owner):** buttons and file names link straight to the files of the current stable.
After each STABLE release (not betas), once the assets are up: `scripts/readme-links.sh 5.10.3`, then PR to main.

## LATEST (2 Jan 2027): v5.10.3 stable
Owner asked: "star on GitHub" line + collapsible "Support" (his UPI QR, `assets/web/support-qr.png`)
in app Settings (bottom) and README; new stable. Then: English only, short and professional; small "♥ Support" button
on the front page (opens Settings with the QR); ♥ in the PC mini window (`openSupport`). Only the word "Support"; fixed a phone/PC overlap of the mode bar and "I speak" box. CSP img-src now allows 'self'. Screenshot: local Chromium (add 1G swap first,
the sandbox has 482 MB RAM). Not verified: on a real phone; scanning the QR with a UPI app (decoded by OpenCV only).

## Earlier (2 Jan 2027): v5.10.2 STABLE (owner asked for stable, Latest, Android + desktop)
Since beta.1: ads off (`ADS = false` until owner enables KLIPY); gentler blur; each download uploaded once; desktop shown as
"Always Wispr" (`app.setName("Wispr")` keeps data + keychain); one-line repo card; 35 MB ASR note removed.
Verified: release.yml and desktop.yml builds, emulator screenshots.
NOT verified: desktop update from 5.10.1 on a real Windows/Mac/Linux; delete-swipe selection on screen; Voice Keyboard GIF
page; real phone.
README: Android column names all three apps; downloads are one-click; "click your device to download" line above the buttons; shortcuts table is 2x2 (4 columns were cut off on phone).
Open: AI "not working well" (need the exact symptom); KLIPY ads; iPhone app (not started).

## NOW: 5.10.1 released; fixing keyboard freeze for 5.10.2 (1 Jan 2027). Reply in Hinglish.
Owner: keyboard freezes (no key or menu reacts, sometimes will not open) after switching apps, then paste or mic,
or on tapping the offered screenshot; every app.
Cause found in code: each keyboard opening built a new Board that registered a screenshot watcher, never closed.
Fix: `board?.close()` in onCreateInputView, branch exp/shot-tap (f3963b0), test ShotTapTest.
Runs: 53193774143 (without fix, should fail), 53193818288 (with fix, should pass). NOT verified yet; not on his phone.
Next: if proven, bring only the fix (+ test) to main (not the screens.yml change), release 5.10.2.
His video (2 Jan): keyboard area blank (keys invisible) after screenshots. Also keyboard no longer fades in from
transparent, so a stalled animation cannot hide keys (exp/shot-tap). "cannot record ... Recorder is recording" in that
video is Android's message while his screen recorder holds the mic.
Owner rule: in FAQ and README never name only Hindi/English: say all languages (full list in the FAQ).
Owner rule: the app works online AND offline, always write both. In README text call it "Always Wispr"
("Wispr Flow" is another company's app). Owner wants this file updated before starting work.
Not verified for 5.10.1: real phone/PC/mic, auto-update on open, non-Hindi ASR, old versions' notification.
Mistakes not to repeat: desktop/renderer/ is generated; screenshot before calling UI work done;
the screenshot tap was shipped without any test that tapped it.

### "Didn't catch that. Audio saved, tap Retry" (owner showed it again, screenshot: Polish, Google search box in browser)
Same as old open issue #1; cause still unknown, not fixed. Asked: does Wispr > Recent > Listen play his voice?
No voice = mic capture (Recorder/WisprImeService); clear voice = recognition/filter path (log which one threw NoSpeech).
ASR on by default gives a second recogniser, not proven to cure it.

### 5.10.1 STABLE RELEASED (2027-01-01)
PR #38-#40 merged; tags v5.10.1 + desktop-v5.10.1; Latest; 8 README links answer 206. Android 34/36 + Windows smoke passed on the released code.
Unverified: real phone/PC/mic, AI with a real Groq key, non-Hindi ASR, old-build update notification, auto-update on open (needs a 5.10.2).
Open: "Didn't catch that" cause unknown (owner asked to check Recent > Listen). Owner rules: add to his text, never replace; never name the ASR engine
in UI/README; Groq = post-processing/Polish, ChatGPT/OpenRouter/custom API = AI features.

## 5.10.0 released; owner then asked for the code on main (fast-forwarded). Push main only when he asks.

## NOW: 5.10.0 STABLE (owner approved) from fix/keyboard-stuck
Asked (1 Jan 2027), checklist:
- [x] ASR on PC (WASM, desktop/main/asr.js, switch in mini window). Tested on Gemini TTS Hindi WAV under Node, not in a packaged app.
- [x] ASR first sentence was dropped when speech started at once: 1 s silence padded in front (Asr.kt, asr.js).
- [x] Offline: ASR needs no Groq key; Translit.java/translit.js keep common English words (Prompts.LOANWORDS); Points makes spoken points a list.
- [x] ASR on = on device, online only if it fails (a toast/status says so). Off = online, device if unreachable or 429.
- [x] Polish layout (bullets / numbered / *highlight*) in Prompts.CLEAN. Modes are locked per recording.
- [x] Gemini in Ask AI + "Use for Polish & Translate too" (off by default; Groq backup), live model list.
- [x] Quota text + refresh (Groq headers, OpenRouter /key; Google/ChatGPT report nothing).
- [x] CI green (device 34+36, screenshots, Windows smoke + packaged ASR). Tags v5.10.0 and desktop-v5.10.0.
Live Gemini Write/Polish/Translate checked through the PC engine on one Hindi clip. Not verified: real phone, real mic, mixed-language speech with ASR (Hindi model only).

## NOW: v5.10.0-beta.2 (branch fix/keyboard-stuck): keyboard-stuck fixes + ASR switch
beta.2 released: off-main-thread clipboard/word saving, ASR preload + menu tile, auto caps without app flag, punctuation eats suggestion space. Screenshots + device test 34+36 green (53144516193; 34 crashed once in survivesAppSwitching, passed on rerun, cause unknown). Not verified on a phone: freeze fixes. Wants Gboard parity; autocorrect is the main gap.
ASR = on-phone tinyasr (Hindi only, off by default, also offline/429 backup); keyboard + advanced flavors. Device test 34+36 green (53140164758, realGroq skipped).
Not verified: real phone; keyboard not opening on box tap (not reproduced). Not done: PC app has neither; no extra Groq post-processing change.
Default stays Whisper: FLEURS hi 60 clips tiny WER 11.6; Gemini transcribe 0.9 vs tiny 8.0 on 5. Whisper comparison needs a Groq key. Stable only on owner's OK.

## NOW: v5.9.14 stable released (backup key Save/Test/Remove, optional Google voice backup). Not tried with a real Google or second Groq key; owner to test on his phone.
## Earlier: v5.9.10 stable tagged (5.9.9 content + in-app What's new fixed). Verify assets of release v5.9.10.
Rule: update the newsDlg list in web/index.html on every release, not only RELEASE_NOTES.md.
Not verified: owner's "closes after update" (not reproduced); English+Hindi -> all English (no Groq key in vault, not fixed);
glide and backup key on a real phone. Groq's AUP forbids extra accounts to get round limits: don't advise it.
Possibly open: Gravity.BOTTOM in the sizePreset path (WisprImeService).

## Before: owner wants problems + plan BEFORE coding (2026-12-30), then all parts and a stable release. Reply in Hinglish.
Reported: app glitches and closes on opening after updating to 5.9.8. Probe (5.9.7 -> 5.9.8 APK, Android 34+36
emulator): not reproduced, no crash log. Asked owner where it closes; waiting for answer. No app code changed.
Plan: 1 crash; 2 fewer Groq calls (blank result -> extra model, verify cached tokens, usage count);
3 glide: port FlorisBoard shape+location+frequency (Apache-2.0; disabled in their main; HeliBoard is GPL, not usable);
4 animations for keyboard pages/menu; 5 English+Hindi (needs owner audio); 6 test, combined notes, stable.
Ideas offered: usage meter, offline fallback when limit ends, backup key/provider.

## Before: owner asked (2026-12-30) to finish and release 5.9.8 STABLE; why do limits run out? Reply in Hinglish.
Changed: Undo/Redo no longer covered by suggestions; keyboard AI panel crossfade; daily-limit message gives retry time;
device.yml uses GROQ_TEST_KEY only with the manual `groq` input (pushes never spend it). Stable notes written.
Device test 34+36 green (run 52745290388, realGroq skipped); tags v5.9.8 + desktop-v5.9.8 pushed. Released: v5.9.8 is Latest, APKs + PC files + SHA256SUMS verified present. Ask owner: is GROQ_TEST_KEY from the same Groq account as the phone key?
Limits: per dictation 1 speech call (+1 if language is re-asked) and 0-2 text calls; CI/compare-llm spend GROQ_TEST_KEY (account unknown).
Not done: English+Hindi -> all English (needs owner's real audio); glide typing accuracy (needs example words);
fewer Groq calls in the app (unchanged); smooth animation for other sections; nothing checked on owner's phone.

## Before: owner feedback on 5.9.7 (2026-12-30), then a new release page entry. Reply in Hinglish.
Priority order:
1. 30s dictation takes 2-3 min, sometimes half text / "Didn't catch that, Retry" (good network). Polish mode.
2. English then Hindi came out all English (probe: large-v3 auto keeps both on a clean synthetic clip, so check the text stage).
3. Use fewer Groq calls (limits run out).
4. Backspace swipe deletes all text at once: must delete in steps by swipe distance.
5. Glide typing wrong words: take ideas/code from a licence-compatible open-source keyboard.
6. Undo/redo glitch.  7. M- as default height.
8. AI: thinking indicator while working; smooth transition after voice AI question; every section opens/closes with smooth animation.
9. Best OpenRouter free models (long limits) for chat/search.
10. Confirm the three modes are separated (he asks if applied).

### Done for v5.9.8-beta.1 (pre-release; device test 34+36 passed with realGroq skipped, PC 30/30)
- Still all-English with "I speak: Hinglish" on his phone. Synthetic English+Hindi clip stays mixed on large-v3 and turbo
  (auto and hi). Next: need his real audio of that sentence.
- 1: Louder now uploads AAC (was WAV, ~1 MB per 30s), speech call timeout scales with size, retries stop after 45s, cut-off
  LLM reply is an error. Likely cause of the delay, NOT proven on his phone.
- 4: swipe step 24 -> 48dp. 7: M- default. 8 (part): thinking dots.
- NOT done: 2 (Whisper probe fine on synthetic; ask him to try "I speak: Hinglish"), 3 (no change), 5 glide (need example
  words; FlorisBoard's classifier is Apache-2.0), 6 (need what the glitch looks like), 8 smooth transitions.
- 9: openrouter/free stays default; 50 req/day, 1000 after buying $10 credits. 10: modes are separate paths in Engine.shape.

## Before: 5.9.7 released as stable; owner: "writing is right, small slips now and then, fix later"
Next: wait for examples of the slips (spoken words + what was typed). Device test skipped realGroq (daily limit).

## Before: 5.9.7 implemented, one stable release at the end (owner). Reply in Hinglish.
Asked: the six items (keyboard AI in keyboard chat, web on by default, live date, models per provider, languages
question, Auto/Translate behaviour), plus Hindi typed as Vietnamese, plus a keyboard height just under M; also all languages.
Changed: "speaks" setting + first-launch dialog; retryLanguage re-asks when Auto hears another language;
answerInPlace -> askInPanel; model chips in panel.html; M- height. AUTO_HINT was never sent (dead code, removed):
the earlier "hint leaked Hindi->English" finding does not apply to the app. That cause is still unknown.
Free OpenRouter and custom providers answer without web search.
Verified: PC 30/30, release build, device test on Android 34+36 (realGroq skipped: daily limit). Releasing v5.9.7 stable.
Not verified: phone behaviour, real speech with the language filter, Polish/Translate with a real model, the new
chat panel/dialog on screen. Owner still on 5.9.6 reports Hindi heard as Japanese/Vietnamese: the filter needs the
first-launch question answered.

## NOW: v5.9.14 stable released (backup key Save/Test/Remove, optional Google voice backup). Not tried with a real Google or second Groq key; owner to test on his phone.
Next: owner tests on phone: Polish Hinglish text, first message, ChatGPT connect, OpenRouter.

Asked: OpenRouter key only + free models; ChatGPT disconnect/reconnect and Android 404; Polish = clean up and fix
spelling (replaces 5.9.5 "punctuation only"); keep Polish/Translate apart; better first message; stable release.
Changed: Ai.kt/ai.js (token URL, no OpenRouter OAuth, openrouter/free, max_tokens 4096, prompt=login), prompts
(freeflow/Handy/OpenWhispr style; TRANSLATE_RULES), guard allows small fixes, Recorder warms the connection, one
retry for a dropped cleanup call.
Also: cross-script guard is length only (cause of "eplikeshan" text); shorter prompts and Whisper hints.
Not verified: phone behaviour, ChatGPT sign-in with a real account, first-message cause (not reproduced).

## Before: 5.9.3-beta.1 (pre-release only; reply in Hinglish)

Asked: install addyosmani/agent-skills; clipboard latest first; emoji row on/off; Gboard-like theme (his video); AI on the
keyboard (ChatGPT plan, OpenRouter, OpenAI-compatible fallback); What's new lists everything since the Advanced keyboard.
Changed: Ai.kt (official Sign in with ChatGPT OSS flow), Ask AI key search, emoji row, photo brightness/borders.
Added: one-tap OpenRouter, key links/Paste, emoji sections in one scroll, glide (no long-press on slow slide, 93 Hinglish words).
Verified: CI unit tests + release build, emulator screenshots (emoji, toolbar, menu). Not verified on a phone: ChatGPT and
OpenRouter sign-in, glide feel, emoji row, clipboard order. Not done: Gboard photo crop and theme sheet. Released: v5.9.3-beta.1.
Next: owner's feedback on glide (ask for a word that came out wrong).

## NOW: v5.9.14 stable released (backup key Save/Test/Remove, optional Google voice backup). Not tried with a real Google or second Groq key; owner to test on his phone.

Link: https://github.com/DeepuExplainsAi/ALWAYSWISPR/releases/tag/v5.9.2-beta.2 (3 APKs + SHA256SUMS; no PC installers).
Branch `kb/beta5` (not merged to main). Reply to owner in Hinglish, end with a list of what was done.

### Owner asked (this round)
1. 5.9.1 install fails: "package conflicts with an existing package". All 3 APKs and PC must keep one signing key.
2. Dictation wrong; extra AI calls / restrictions made it worse; wants what is said typed; Groq limit runs out;
   learn from open-source dictation apps.
3. Write mode: said "hello bhai kya haal chal hai", got "Hello, brother, how are you?" (I speak: Auto).
4. Fast mode switching must lock the mode at once (Write / Polish / Translate).

### Changed since 5.9.1
- beta.1: Write makes no "fix words" AI call (fixWrite=false, settings schema 10, phone + PC). Polish output guard
  same-script overlap 0.7 -> 0.4 (the added-lines limit 1.2x+3 stays). build-ui.js: phone-only news items optional.
- beta.2: mode captured in Engine.submit at the stop tap (it was read after audio processing). Test
  DictationTest#modeIsLockedAtStop. PC code already read it on submit.

### Checked
- One signing key for every APK since 3.x (cert sha256 1fd4eecab884b7c5; only v2.0.0 differs), same package.
- Emulator Android 34: 3.0.0, 5.0.2, 5.2.6, 5.8.3 -> 5.9.2-beta.1 Advanced upgrade fine.
- PC `npm test` 28/28. Device test (run 52570436219, Android 34 + 36): modeIsLockedAtStop passed; only realGroq
  failed (daily limit). Release APKs built.

### Not fixed / not verified
- Install conflict: phone-specific (cause unknown; pre-Advanced app on it). Advice given: save key, uninstall every
  Wispr copy (all users, Dual Apps, Secure Folder), install. No reply yet.
- Translation in Write: with fix off the text is the speech model's own output. Not reproduced with TTS (Hindi clips
  gave Devanagari; en-IN clips partly hit the limit). Asked owner to try "I speak: Hinglish"; no result yet.
  If it persists: try language=hi then romanise for Auto/Hinglish (test English speech too).
- Hindi in Roman letters still needs a second AI call (ROMAN). Open-source apps not studied this round.
- Nothing tried on a real phone by us.

### Test key
CI secret GROQ_TEST_KEY: 100 speech requests/day per model, used up today. If it is the same Groq account as the
owner's phone key, our tests eat his limit (unknown; told him).

## Earlier: stable 5.9.1 released (2026-12-29); waiting for the owner's real-phone result

Owner: on 5.9.0 whatever he says is typed wrong; wants Write as default and a rulebook. Done: Write default (one-time
switch, phone + PC), Polish cannot add lines (typed text not sent, output guard 0.7 / 1.2x+3). Device tests pass
(real Groq: Write and Polish passed, Translate hit the daily limit)., strict FIX_ONLY rules (no guessing in Write; Polish keeps the context repair), far-voice gate
removed (suspect only). Cause NOT proven. Then owner: release STABLE (5.9.1) quickly, notes and What's new list only
changes since 5.9.0. Also: REPAIR narrowed (never invent), compression_ratio junk limit 3 -> 2.4.

## Earlier: stable release round (2026-12-29; read this first, overrides everything below)

Branch `kb/beta5`. beta.11 is released (577fc21, pre-release). Owner now wants: fix all below, then a STABLE release
(presumably v5.9.0) with all 3 Android APKs and all PC installers together, grouped Android / PC in the notes.
Reply in Hinglish, end with a list of what was done.

Priority (owner): Hindi, English, Hinglish and the other languages must have no mistakes. Bhojpuri is wanted
(today it comes out as some other language) but is LOW priority.

- [x] Language switching: large-v3 + all four text prompts kept Hindi and English (synthetic voices). Turbo (fallback) can drop a language.
      toggle off = Hindi as Hinglish, English stays English.
- [x] Write mode English for Hindi: fixed one cause (mode was read at processing time, now the recording's own mode). Speech model itself not ruled out.
- [x] Indian accent: large-v3 transcribed synthetic Indian voices correctly; no code change. Not tried with the owner's voice.
- [x] Tone: RULE 5 in Prompts.kt; story and AI-prompt samples checked (gpt-oss-20b).
      words). NO prompt change made yet (chat wrongly said AI-prompt handling was added).
- [x] Bhojpuri: selectable language; one synthetic clip came out as Bhojpuri.
- [x] 1234 key + number pad, KLIPY wording; screenshots viewed.
      (required). Edited in Layouts.kt, Board.kt, panel.html: committed, CI build + screenshots in progress.
- [x] PC 28/28, release build, device test 34/36 (real-Groq test skipped: daily limit), screenshots viewed. Releasing v5.9.0 from kb/beta5 (not merged to main).
- [x] Experiment branch `exp/stt` removed.

Speech findings (synthetic TTS only; branch `exp/stt`, workflow stt.yml, CI key):
- Hindi-English once: large-v3 auto, turbo auto, large-v3 lang=hi kept both.
- Hindi-English-Hindi-English: turbo auto DROPPED both Hindi parts; silence-split chunks got every part right.
  large-v3 on this clip not tested yet.
- CI key limits: large-v3 100/day, gpt-oss-120b 100/day, turbo 10/min (shared with device tests).

## Older: beta.10 testing

Owner's words this round: read this file well and keep updating it; run ALL tests and look at screenshots BEFORE calling
anything done; end the chat reply with a list of what was done. Pre-release only. Reply in Hinglish.

Checked on 269c9ba: release build + unit tests, device test (Android 34, 36), PC tests 28/28, emulator screenshots viewed.
- [x] Mode word Poli / Writ / Trans in the strip, also while typing; switches at once.
- [x] Smaller GIF chips; GIF search; emoji/GIF bottom bar hides on scroll down, returns on scroll up.
- [x] Keyboard menu: Auto caps, Suggestions, Screenshots as icons, no overlap.
- [x] Copied-text pill and screenshot offer show; Clipboard page shows the picture; 62 layouts listed.
- [ ] Not exercised by tests: sending a screenshot, switches' effect, navy theme, "Gboard" height, far-voice filter.
- [ ] Nothing tried on a real phone.

Releases: beta.10 done; beta.11 = full mode words + complete What's new card. Open: owner says Polish/Write does not keep the spoken language (asked which case). For each release tag `v*-beta.N` then `desktop-v*-beta.N`; both must be pre-releases, latest stays v5.8.3.
Not done: other Gboard settings from his screenshots; Chinese/Japanese/Korean.

## 2026-12-29: beta.10 in progress

Owner asked (after beta.9): images in clipboard; his Gboard colour (navy theme) and key size ("Gboard" height); NO test ads now (WisprImeService.ADS=false); all world languages (scripts/port-layouts.py; credit only in NOTICE files, not in app UI or What's new; no Chinese/Japanese/Korean: they need conversion engines); include the far-voice filter; release a pre-release. He also sent Gboard settings screenshots (spell check, emoji size etc.) without asking for them: ask.

LATEST (overrides the ad notes below):
- beta.9 RELEASED (pre-release, owner OK'd the ad place; latest stays v5.8.3).
- After beta.9, unreleased: Louder.gate mutes far voices/noise behind a close speaker (phone only; overlapping voices stay; not tried on a real phone). Ask before releasing beta.10 and add its release note then.
- Owner wants the ad where KLIPY puts it: inside the GIF results (GIF tab only), and to SEE it before the release. Done: adSlot in panel.html + native overlay (WisprImeService.moveAd), screenshot-checked on the emulator. WAITING for his OK.
- Also added: GPT-OSS 120B default for AI chat (schema 8); copied-text offer also on abc→Hindi.
- Release state: tags v5.9.0-beta.9 / desktop-v5.9.0-beta.9 exist at e3047e2 (older ad design). Release has PC files only (pre-release; electron-builder first created it as a normal release, fixed by hand: check this after every desktop tag). APK job cancelled. After his OK: move the two beta.9 tags to HEAD (or use beta.10), verify pre-release + latest still v5.8.3.

Owner asked (in order):
1. KLIPY ads in the Advanced keyboard. Then: NOT above the keyboard, user experience must not suffer. No extra "ads" wording on the keyboard.
2. Toolbar mode button: tap cycles Write > Polish > Translate, with a better icon.
3. What is Glide (answer: slide over letters without lifting to type a word; English/Hinglish only; on/off in the menu). Tell him in chat.
4. Update the privacy policy, then a new pre-release.
5. Themes like Gboard (his screenshots: default, colours, gradients, "+" own theme).
6. The big emoji-style button on top of the keyboard should be GIF.

Latest from owner: no ad at the bottom either; few, small, only where he picks. Then he said: do not turn ads off. beta.9 = one small banner on the GIF tab only; he also gets an image of possible places.

Done in code (CI and phone checks NOT done yet unless a later entry says so):
- Ad: own WebView with no JS bridge (WisprImeService.showAd), a 50dp strip at the BOTTOM of the GIF/sticker panel only. KLIPY's test ad showed on the emulator (it carries KLIPY's own "AD" badge). Never render ad HTML inside panel.html: the bridge reaches iframes.
- Mode icons: pencil, sparkle, 文A (kb_mode_write/polish, kb_translate).
- PRIVACY.md new; README, release notes, in-app privacy lines mention ads.
- Themes: kb/Themes.kt, panel.html #t-theme, key kbTheme; own photo via MainActivity picker. Gboard's landscape photos are not included.
- GIF button on the toolbar (kb_gif); emoji stay on the comma key long press.

Left: build + device test + screenshots, check themes and ad position in shots, tag v5.9.0-beta.9 and desktop-v5.9.0-beta.9, send direct link (Play Protect: More details > Install anyway).
Still open from before: Play Protect appeal (reminder 2027-01-01).

## 2026-12-29: beta.8 Advanced installed with "Install anyway"

- Play Protect dialog > More details > Install anyway works (Advanced beta.8, on top of 5.8.3 build 178). The Accessibility (Orb) APK is fully blocked, no override.
- Appeal still open; check later whether a fresh install of beta.8 warns.

## 2026-12-29: v5.8.3 code, rebuilt today, is also blocked

- Owner: published v5.8.3 Keyboard-Wispr installs; the same code rebuilt (build 178, branch exp/583-control) is blocked.
- So the block does not come from recent code or ads. New builds of this app get blocked (why: unknown, Google gives no reason).
- Do not keep changing code to get past it. Wait for the appeal; long-term option is a Play developer account. Owner can use v5.8.3 meanwhile.

## 2026-12-29: Play Protect appeal submitted

- Submitted by the owner for beta.8 (SHA-256 002b0783...47f5e1, VirusTotal 0/67). Google says no reply will be sent.
- Check by reinstalling the same beta.8 APK after a few days.

## 2026-12-29: control build also blocked

- Owner: the control build (beta.6 code, build 177) is blocked too. So beta.7 code is unlikely the cause; Play Protect seems to block new builds of this app (inference, Google gives no reason).
- NEXT: owner files the Play Protect appeal. Longer term: ship through Play (internal testing).

## 2026-12-29 (later): beta.8 also blocked; clipboard offer restored

- beta.8 (no clipboard offer) was blocked too, so that guess was wrong. Owner asked for the offer back: restored on kb/beta5, not released.
- Owner suspects ads. No ad code or ad SDK is in the app; only KLIPY GIF/sticker search.
- Waiting: owner installs the control build (beta.6 code, new build 177, branch exp/beta6-control). Installs = beta.7 code is the cause; blocked = code is unlikely the cause, appeal to Google.

## 2026-12-29: Play Protect blocked beta.7; beta.8 published (pre-release)

- Owner: beta.6 installs, beta.7 is blocked by Play Protect as harmful (Vivo phone).
- beta.4-7 Advanced APKs have identical permissions, components and cert; no accessibility service.
- **Cause NOT proven.** Leading guess: the automatic clipboard offer added after beta.6. beta.8 removes it (history and pinning stay).
- beta.8 also keeps the settings header below the status bar (insets now on a frame around the WebView). Not checked on a phone.
- CI passed: release build, device test API 34/36 (real-Groq test skipped, branch exp/nokey), PC build.
- beta.8 APK: no accessibility service. `hasFragileUserData` is on, so uninstall can offer "Keep app data"; apps cannot pre-tick it.
- NEXT: owner installs beta.8. If still blocked, check the rest of the beta.6..beta.7 diff and/or file the appeal:
  https://support.google.com/googleplay/android-developer/contact/protectappeals

## LATEST: read this first
- Owner (2026-12-28): "check everything, show screenshots, update handoff, THEN publish the pre-release" (v5.9.0-beta.7).
  Release only if the device test passes on the code head. Screenshots of keyboard, panels, PC and app shown.
- Code head d14cd07: APK build + PC smoke pass. Device test rerun 52346614308: first run failed only on the Groq test
  key's daily limit.
- After the device test passes: tag `v5.9.0-beta.7` (pre-release), then `desktop-v5.9.0-beta.7`. No merge to main.
- Open: basic voice keyboard orb still orange; called-off rule counter-case unchecked (`~/scratch/t/rule.js`);
  Hindi->English mistakes (need owner recordings); "related words" suggestions; nothing tried on a real phone;
  no emulator screenshot of the phone app screens; LLM default GPT-OSS 120B compared on one synthetic clip only.

## 2026-12-28 19:00-20:00 UTC (todo "Connect github", second session)
- Screenshots of every keyboard section taken on the emulator (`screens.yml`, push to `exp/screens`): letters, symbols,
  Hindi, mic on, menu, cursor, languages, emoji, GIF, stickers, text faces, GIF search, clipboard, AI pages.
- Fixed: emoji the phone cannot draw showed as an empty box; "Search" chip wrapped onto two lines.
- Row heights checked by calculation against his Gboard screenshot (1000105247.png): within 2%.
- Groq test key is over its daily limit, so the real-Groq test is skipped on branch `exp/nokey` (test code only).
  Rerun `device.yml` on the release code once the limit resets.
- Gboard notes: our panel's search suggestions have no arrow icon; the sticker tab icon differs.
- Basic (non-Advanced) voice keyboard keeps the orange orb: ask before changing the brand colour.

## NOW: v5.9.14 stable released (backup key Save/Test/Remove, optional Google voice backup). Not tried with a real Google or second Groq key; owner to test on his phone.
Branch `kb/beta5`. Deliver as v5.9.0-beta.7 pre-release only. Nothing ticked until verified.
Screenshots: todo attachments 1000105245-54. Screen recording = Gboard's Third Party Notices list (seen).
- [ ] App screens: old (pre-5.9) look; keyboard stays Gboard-like.
- [ ] Settings: paste a new Groq key with Connect + Test (today only Show/Copy/Remove once a key is saved).
- [ ] Translate icon: tap cycles Polish -> Translate -> Write. Tint grey, never blue.
- [ ] Mic pill + waveform grey in every state (orange today while "Writing it down"). Never blue.
- [ ] Silence with pill on types junk. Voice sometimes wrong ("main ghar jata hu" -> "I did it").
- [ ] Emoji tap glitch/overlap. GIF search glitch; no blinking cursor. Panel may be a bit taller than keys, like Gboard.
- [ ] Delete key: hold must repeat (today one at a time).
- [ ] Clipboard: pin.
- [ ] Latest copied text offered in the suggestion strip to paste, like Gboard.
- [ ] Autocorrect like Gboard: after undoing a correction do not repeat it; offer typed word + right word + related words.
- [ ] Space bar / row heights match Gboard (compare 1000105249 with 1000105247).
- [ ] Answer: what glide does; where keyboard languages are; which open-source libraries were added.
- [ ] Best open-source libraries per area (Apache/MIT only; no GPL).
- Agent skills installed from addyosmani/agent-skills.

## START HERE (written 2026-12-27, before the next round of work)

### State
- Released: **v5.9.0-beta.4** (pre-release, last good build). The owner's phone screenshot still shows an older keyboard (Polish chip, हिंदी tile).
- In progress: branch `kb/beta5`, **PR #35** into `fix/v5.8.0`. NOT merged, NOT released. Contains languages on/off (16), Gboard-like toolbar/keys/colours, resting mic = Wispr wave in grey, smoother pill.
- Device test for head 20b2030: run 52144680558, in_progress . Screenshots are in its artifacts `screens-34/36` (`adv-*.png`).
- The owner asked to SEE the screenshots before anything more is released. Show them first.

### Done after that, waiting for CI, CodeRabbit and the owner's look (not released)
- The 4 CodeRabbit findings, with a unit test that every letter key types one letter.
- Autocorrect: `Dict.autocorrect()` (space) changes only sure slips; `correct()` still feeds the suggestion chip.
- GIF/sticker search: Search chip in `panel.html` with its own small keys (checked in jsdom).
- Menu: icon-in-circle entries (`KeysView.icons`, `res/drawable/kb_m_*.xml`).

### Still open
- "Every page like the screenshot": only the menu was redone. Clipboard, AI and settings pages are not.
- Agent skills: follow https://github.com/addyosmani/agent-skills (debugging, test first, review, UI).

### 2026-12-27, latest
- Owner approved release: tag `v5.9.0-beta.5` cut from `kb/beta5` WITHOUT merging PR #35, so CodeRabbit can still review it.
- beta.6 (pushed, being built): `hi_abc` = `kb/Translit.kt` (rules + word list, offline); `hi` = `Layouts.varnamala` (vowel row turns into का कि की after a consonant; 1/2 page has the rest). Not tried on a phone. Owner: the emoji mark on the comma key must be grey like Gboard's (done, with the globe). Owner said keys looked stretched next to Gboard: row height is now 0.121 x screen width (measured from his screenshot). Height has 5 levels (XS-XL). Compare emulator screenshots with his Gboard screenshot (todoforai attachment 1000105236) before calling the match done; beta.5 is published, these changes are not.
- Then CodeRabbit on PR #35 (`@coderabbitai review`; no reply yet to the requests after 17:12 UTC), then merge into `fix/v5.8.0`.
- Owner's rule: commit and push early and often, and keep this block current, so work survives a limit running out.

### 2026-12-28 00:10 (owner time): latest requests, in this order
Owner's screenshots: todo attachments 1000105238, 1000105243, 1000105244, pasted-1798396276336, pasted-1798396374941.
1. Recording pill: Gboard colours instead of orange; the cross/tick buttons must look professional.
2. Autocorrect must offer the RIGHT suggestions (still never rewrite Hinglish).
3. Emoji panel is taller than Gboard's and overlaps above and below. Same height as the keys; Gboard layout (back arrow, Search, category icons on top; ABC, emoji, GIF, sticker, :-), delete at the bottom).
4. GIF/sticker search like Gboard: back arrow + "Search stickers", suggestion rows, the NORMAL keyboard below typing into the search box (not into the app), search key in place of enter. The current mini-keyboard in panel.html is confusing: replace it.
5. The app's own screens in the same Gboard colours.
6. "No key or anything may be lost, even after delete/old version" (API key, settings). Android wipes app data on uninstall and the Keystore key with it; check backup/export options and tell the owner the tradeoff.
7. Use agent-skills, get CodeRabbit's review, then release.

Status: items 1-5 are coded and pushed (native search header in `Board`, `theme.css` per flavor, `Dict.SHORT`). Not yet seen on an emulator or phone: the search header and the panel. Item 6 is unanswered (uninstall wipes data; a backup file would be the fix). Item 7: CI, CodeRabbit on PR #35, then release beta.6.

### 2026-12-28: owner asked for STABLE instead of another beta
Releasing v5.9.0 (+ desktop-v5.9.0): merge into `main`, tag without suffix. This approval covers v5.9.0 only.
Not verified on a phone: search header, panel height, GIF sending, Hindi keyboards. CodeRabbit never reviewed the commits after b310c1c.

### 2026-12-28: KLIPY ads (next update, AFTER v5.9.0)
- Owner wants to earn: he switched on "Ads API" for the KLIPY key "Wispr" (same key). Ads show at positions 1-5 of the grid.
- Not built: `panel.html renderMedia` drops items without `file`. Docs: docs.klipy.com/advertisements (ad items carry HTML in `content`; send ad-min/max width and height). A test call returned no ads yet.
- Render ads only in the GIF/sticker panel, sandboxed, with no bridge to `WisprPanel` (it can read and type text). CSP needs widening only for that frame.
- Change the "no tracking" line in the release notes and README privacy text when ads ship.

### Owner: pre-release only (stable approval withdrawn)
- Release v5.9.0-beta.6 from kb/beta5. Do NOT merge `main` or tag v5.9.0. Device and release CI passed on 0415941, emulator screenshots showed no overlap.
- OPEN BUG (not reproduced): Translate mode, he said "main ghar jata hu", it typed "I did it". He suspects the voice handling. Unproven suspect: `Louder.boost` raises quiet recordings (and their noise) up to 10x. Next: ask if Write mode hears the same sentence right.

### 2026-12-28: list after v5.9.0-beta.6 (published, pre-release) - IN PROGRESS
1. App screens: back to the old look (drop the Gboard colours in advanced theme.css).
2. Silence with the pill on types junk; voice sometimes wrong. Fix at the source.
3. Pill and waveform grey, never orange or blue.
4. Translate icon: tap cycles Polish -> Translate -> Write; active tint grey, not blue.
5. Emoji tap glitch/overlap. GIF search glitch, no blinking cursor in its box.
6. Delete key works only one letter at a time ("cut button").
7. Clipboard pin.
8. Key heights to match Gboard (bottom row taller, number row shorter).
9. New API key paste box with Connect/Test in settings (which provider: ASK).
10. He asks: what glide does, where keyboard languages are, which open-source libraries were added. Answer.

### Claude Code session (todo "Connect GitHub"): owner's message after beta.6, being worked on NOW
His message + screenshots (our keyboard 1000105247, translate icon 1000105248, Gboard 1000105249, key screen 1000105251):
1. App screens: old look again (colours as before 5.9).
2. Key settings: paste a NEW key there with Connect and Test (assumed Groq: his screenshot is the Groq key card).
3. Translate icon: tap cycles Polish -> Translate -> Write. Active tint grey, never blue.
4. Mic pill and waveform grey (still orange while "Writing it down"). Never blue.
5. Silence with the pill on still types junk. Voice sometimes right, sometimes wrong.
6. Emoji tap glitch/overlap. GIF search glitch; its search box has no blinking cursor.
7. Delete ("cut button") removes only one at a time (hold should repeat).
8. Clipboard pin.
9. Space bar row height/size to match Gboard (he sent both).
10. Answer him: what glide does; where keyboard languages are; which open-source libraries were added.
11. "Add the best open-source libraries for each area."
12. Keep this handoff detailed and updated BEFORE and after work.

### How to work here
- Update this block BEFORE starting each new piece of work (owner's rule).
- Owner writes Hinglish from a phone; reply in short simple Hinglish. In-app "What's new" stays English.
- Pre-release tags only (`vX.Y.Z-beta.N`). Never push or merge `main`, never mark a beta latest, never change old releases. Base branch `fix/v5.8.0`; other sessions also push there, so fetch first. Never use the owner's Groq key in CI.
- No Java/SDK in the agent sandbox: build and test in CI. `gh workflow run release.yml --ref <branch>` (build + unit tests), `gh workflow run device.yml --ref <branch>` (emulator, screenshots). One crash in `survivesAppSwitching` was flaky; rerun.
- Get CodeRabbit's review BEFORE merging (`@coderabbitai review` on the PR; about one per hour; merged PRs get none).
- Keys (never in the repo): vault `api/klipy` = GitHub secret `WISPR_KLIPY_KEY` (test key, 100 calls/hour for all users).
- After `Prompts.kt` edits run `node desktop/scripts/port-prompts.js`; `cd desktop && npm run build:ui && npm test`.
- Owner's target-keyboard spec: `todoforai:keyboard-blueprint/` (no measurements). Sizes come from the owner's Gboard screenshot.
- Never verified on a real phone: GIF/sticker sending, new layouts, colours.

---


## STRICT RULE FOR EVERY AI (owner, 2026-12-27): update this file after ALL work
Before you end any turn that changed or learned something: update this file, commit and push.
- Write in detail, not a summary: what was asked, what changed (files), how it was verified, what is NOT verified,
  what remains, the next step.
- Tick a box only when verified. Never delete an open item without saying why. The next AI follows this rule too.

## Where things stand (2026-12-27)
- Latest stable: **v5.8.3** (= `main`). Do not change it.
- Pre-releases: **v5.8.4-beta.1, beta.2, beta.3** (+ matching `desktop-` tags). Newest to test: beta.3.
- Branch: `fix/v5.8.0`. Review PR #31 (fix/v5.8.0 -> main) exists for CodeRabbit only. **Do not merge.**
- CI passed for beta.3: device tests (Android 14 and 16, fake Groq server), PC smoke test, release unit tests
  (first release run failed with Maven HTTP 429; rerun passed).
- **Nothing in 5.8.4 has been tried on a real phone.**

## Advanced Whisper Keyboard (2026-12-27)
Asked: act as Team B on the owner's clean-room blueprint, add the Wispr voice keyboard, ship it as a third APK
"Advanced Whisper Keyboard", marked Recommended, as a pre-release (not stable). No server.
- Code, coverage and gaps: `docs/ADVANCED_KEYBOARD.md`. Version is now 5.9.0; first tag `v5.9.0-beta.1`.
- release.yml builds 3 APKs; device.yml also types on the advanced keyboard; updater picks the APK by build.
- [x] Release build and unit tests pass in CI (run 52103034389). Pictures at 320/411 looked right.
- [x] Review findings fixed; Advanced APK checked: no accessibility service (owner's hard rule for this APK).
- [x] Pre-release `v5.9.0-beta.1` tagged on the owner's request to push what is done.
- [x] Advanced real-typing device test passed on Android 34 and 36 (run 52112705596, dd2d4a9). Cause of the earlier
  failures: screen readers/tests were not told when key labels changed.
- [x] Pre-release `v5.9.0-beta.2` with that fix.
- Owner's rules (2026-12-27): never change the signing key; an update must keep the API key and all data; a new key
  can be entered in Settings; do not change how updates behave. Verified: same certificate on 5.8.3 and 5.9.0 APKs.
  Uninstall keeps data only if "Keep app data" is ticked (`hasFragileUserData`); not tried on a real phone.
- [ ] CodeRabbit full review of the advanced keyboard (comment `@coderabbitai full review` on PR #31) and fix findings.
- [ ] Owner tries it on a real phone.

## OPEN ISSUES (work on these, top first)

### 1. "Didn't catch that. Audio saved, tap Retry." - NOT FIXED, cause unknown, most painful
Owner's report: happens with short (under 1-2 min) and long recordings; 4-5 Retries never help; seen after
talking to an AI in the Google app and then moving to Google search. He cannot re-speak a long dictation.
When text does arrive it sometimes looks unprocessed (no AI cleanup). His installed version is not confirmed.
- Where the message comes from: `Engine.kt` `work()` throws `NoSpeech` when (a) the speech models return blank
  (`transcribeAny`), including when `TranscriptCore.parseTranscriptionResponse` filters everything (junk segments,
  known hallucinations, hint echo), or (b) `shape()` returns blank (cleanup model said EMPTY).
- Unproven ideas: mic delivers silence/noise in some app states (the "mic gave only silence" check fires only when
  amplitude is exactly 0); a filter drops real speech; the model returns blank.
- Next step: owner installs beta.3, opens Wispr -> Recent -> "Listen to your recording".
  No voice heard = recording problem (Recorder.kt / WisprImeService). Voice clear = transcription/filter problem:
  log which of the three paths fired and show it in the message.

### 2. Output is sometimes plain speech text (cleanup not running)
beta.2 shows a toast with the reason ("...: typed as heard, without Polish."). Ask the owner for a screenshot.
PC (`desktop/main/engine.js`) still falls back silently: add the same message there.

### 3. Mis-heard words
"page" -> "lock" and "keyboard" -> "buddh" are not addressed. Product names were added to the speech
word list (improved on synthetic speech only; not confirmed with his voice).

### 4. CodeRabbit findings left
- "Copied" can be shown although the clipboard write failed; with "keep history" off the text is then lost.
- Keyboard hidden and reopened in ANOTHER FIELD of the same app within 8 s counts as the same place.

### 5. Older
Gibberish after clearing Recents (not reproduced); offline fallback spelling ("baink") when the Groq limit is over;
split screen (not reproducible, ask him to confirm); name mishearing only patched by a prompt example.
Reading papers / open-source apps (zachlatta/freeflow; Interspeech 2025 biswas25 Hindi-English Whisper) was asked
for and is NOT done beyond finding the links and reading Groq's speech-to-text docs.

## What 5.8.4 changed
- Keyboard (`WisprImeService.kt`): keeps listening 8 s after the keyboard hides or screen goes off; in another app
  it stops and copies (tick there also copies); screen stays on while listening; switching keyboards keeps words;
  15 min limit. Other app's text is never sent as context.
- Translation guard (`TranscriptCore.translated`, JS twin in `desktop/main/transcript_core.js`): rejects cleanup
  output that turned spoken Hindi into English (then the words as heard are used). Taken-back words are ignored.
- Speech prompt: adds product names for auto/en/hi/hinglish; prompt-echo filter now from 3 words.
- Failed recordings can be played in Recent (`getAudio` bridge: MainActivity.kt and desktop/main/main.js).
- `.coderabbit.yaml` added.

## Experiment: how Whisper hears mixed speech (branch `exp/whisper-mix`, never merge)
faster-whisper large-v3 and turbo on synthetic gTTS clips in CI (not his voice, not Groq's serving):
auto kept both languages; forcing `language=en` translated Hindi; a word list fixed product names;
`hi` + word list once turned English-only speech into Hindi (large-v3). Do not force `language`.

## How to build, test, release
- Android builds only in CI (the sandbox cannot). Push to `fix/v5.8.0` runs `device.yml` (~13 min) and `smoke.yml`.
- PC: after editing Prompts.kt run `node desktop/scripts/port-prompts.js`;
  `cd desktop && npm ci --ignore-scripts && npm run build:ui && npm test` (28 tests).
- UI is one file, `app/src/main/assets/web/index.html`, shared by phone and PC (PC strips `<li data-phone>`).
- Release (pre-release):
  1. Update `RELEASE_NOTES.md` (APK names contain the tag, e.g. `-beta.3`), What's new in index.html, this file.
     Version: `gradle.properties` `wispr.version`, `desktop/package.json` + lock.
  2. Push, wait for device + smoke to pass.
  3. `git tag vX.Y.Z-beta.N && git push origin <tag>`; wait for release.yml; check `gh release view` says pre-release.
  4. ONLY THEN push `desktop-vX.Y.Z-beta.N` (desktop.yml would otherwise create a release not marked pre-release).
- CodeRabbit: comment `@coderabbitai full review` on the PR (no automatic review under 10 stars).
- **Do not use the owner's Groq key** (not for tests, not in CI).

## Rules from the owner (Deepu)
- What's new card style: plain one-line bullets under New / Improved / Fixed (no bold titles), list every small change separately.
- **Stable release rule (always, for every AI agent):** small changes go out as `-beta.N` pre-releases for testing.
  The next stable release's What's new card and release notes combine ALL changes from every pre-release since the
  previous stable (check: `git log <last stable>..HEAD` and each beta's RELEASE_NOTES.md). Phone and PC both.
  The card never mentions free / pre-release / beta / test builds.
- Reply in Hinglish. In-app "What's new" is English.
- Work on branch `kb/beta5`. Never push `main`, never tag without `-beta.N` (dash = pre-release, users are not updated) until he approves.
- Don't change defaults or model choices; only improve. Keep the context-repair system in Prompts.kt.
- Never say "complete" without checking every item. Screenshot for overlap/cut on mobile (320, 411) and PC.
- "Fixed" in What's new = only verified fixes; everything else goes under "Improvements".
- PC app (`desktop/`) gets the same features.

## History (older notes, kept; the sections above are current)

### v5.8.0 stable (2026-12-26, approved by owner): betas 1-15 merged into `main`, phone + PC

### Done up to v5.8.0-beta.12
Edit paste, toggle-off chips, no Gurmukhi on Auto, web search button, Insert/Copy, hold/swipe delete, clipboard history,
Teach a word, What's new card, animations, key show/copy/change, keep data on reinstall, permission off/switch, PC port.

### Requested after beta.12 (in beta.13; none tried on a real phone yet)
- Done: no GitHub links on the update card; Polish lays out lists (Write only corrects); Edit Clear; search gets today's date;
  swipe delete selects in the app, deletes on release; smaller mini window + no fullscreen mode; What's new is its own sheet.
- Open: split screen not reproducible here, ask the owner to confirm. Name mishearing only patched by a prompt example.
- Open: gibberish dictation ("Let ball par kaha rakhen... neeb ma pass pass pandhar"): needs his audio recording to reproduce.

### v5.8.3 stable (2026-12-26, owner asked: fix, test, then release)
- Device test (Android 14 + 16) and PC smoke test passed. Nothing tried on the owner's real phone yet.
- Added: set Wispr as default keyboard (Home + Settings).
- Open: Polish + Auto sometimes writes English for Hindi speech (cause not proven, needs his recording).
- Open: gibberish after clearing Recents (not reproduced); offline fallback spelling ("baink") when the Groq limit is over.
- Open: split screen not reproducible; name mishearing only patched by a prompt example.
- Do not use the owner's Groq key in CI: it eats the daily limit.

### Now: 5.8.4-beta.1 (owner request, 2026-12-26 after v5.8.3). Not done until ticked.
Rules: PRE-RELEASE only (tag v5.8.4-beta.1 + desktop-v5.8.4-beta.1); never mark it latest, don't change old releases.
Do NOT use the owner's Groq key. Don't merge to main. Reply in simple Hinglish.
- [x] Polish + Auto (Hindi switch off): he spoke a little English, then Hindi at the end; output was ALL English. Must be Hinglish for Hindi, English only for English.
- [ ] Names mis-heard: "Hinglish" -> "English", product name -> "Par log / Front Card Pay", "page" -> "lock", "keyboard" -> "buddh".
- [x] Screen/keyboard goes off for a second -> listening stops at once. Recording must survive that.
- [x] Screen must not switch off while the Wispr keyboard is recording (keep screen on).
- [ ] Read Whisper docs / dictation papers / open-source apps (e.g. zachlatta/freeflow) and apply what fits.
- [x] Test everything (CI device test + PC test, no real key) before the pre-release.

Released as pre-release v5.8.4-beta.1 (CI device 34/36 + PC passed; not tried on a real phone). Done in code: translation guard (TranscriptCore `translated`), built-in Whisper words, keyboard keeps listening 8s + screen on.
Experiment (branch exp/whisper-mix, synthetic speech): word list fixes product names; `language=en` translates Hindi.
Not fixed/unproven: "page"->"lock", "keyboard"->"buddh"; mic audio with screen off needs a real phone.

5.8.4-beta.2: CodeRabbit set up (.coderabbit.yaml, review PR #31, DO NOT MERGE; trigger with comment `@coderabbitai full review`, no auto review under 10 stars). Its 5 small findings fixed; Android now says why Polish did not run.
Open:
- Owner still sees "Didn't catch that. Audio saved, tap Retry." after moving from an AI chat to Google search. Cause unknown; ask which version and whether Retry works.
- CodeRabbit (not fixed): copy can fail silently with "keep history" off; another field in the same app counts as the same place.
- PC types as heard without any message when Polish fails.

5.8.4-beta.3: owner says "Didn't catch that" happens even on <1-2 min recordings and Retry never helps; he cannot re-speak. Added "Listen" on failed Recent items. NEXT: ask whether he hears his voice (no = mic capture; yes = Whisper/filters).


## 5.9.0-beta.3 (2026-12-27, owner asked: "Gboard jaisa + Wispr", own name, very detailed handoff)
Reply to the owner in simple Hinglish. Pre-release only; never mark latest, never merge to main.

### Owner's full request (screenshots of Gboard 18.8.4 on his phone)
1. Keyboard felt short. 2. Mic pill default smaller than old "S". 3. Opens with animation + vibration, animation "best possible".
4. Emoji / GIF / sticker / :-) panel like Gboard, every emoji in Gboard-like categories. 5. Free, ideally unlimited, open-source or API.
6. Gboard's look plus Wispr voice, under his own name. 7. Run CodeRabbit.

### Done in beta.3 (code only; NOT tried on a real phone)
- Row height S/M/L = 48/56/64dp (was 46/52/60). `KeysView.slots`: every page is as tall as the letters page (4 or 5 rows).
- Mic pill S/M/L = 132/176/250dp, 40dp high in the Advanced keyboard; default S.
- `Board.buzz()`: tick on keyboard open and pill open/close (follows the Vibrate switch).
- Emoji: `assets/web/panel.html` (emoji section) + generated `assets/web/emoji.js` (`python3 scripts/gen-emoji.py`,
  Unicode latest = 18.0). Categories, Recent (localStorage), skin tones on long press, text faces, ABC and delete.
  Emoji the phone font cannot draw are hidden by a canvas width check (verify on the phone; jsdom cannot).

### Not done, in the order to do them
- (DONE in beta.3, see below) GIF + stickers: needed the owner's free Klipy key (partner.klipy.com/api-keys). Test key 100 calls/hour; Klipy says the
  production key is unlimited after a request form (checked 2026-12-27). Tenor shut down 2026-06-30. Insert with
  InputConnectionCompat.commitContent; show Klipy attribution. Let the user paste the key like the Groq key; never commit it.
- Emoji search (a WebView inside the keyboard cannot be typed into: route Board keys into the search box).
- Emoji suggestion row and Gboard toolbar (grid, sticker, settings, translate, palette, mic); grid menu with round tiles.
- Number pad like Gboard (operator column), "12 34" key on symbols, comma key with emoji hint, clipboard images.
- Resize by dragging, floating keyboard, translate bar.
- Better animation (spring on keyboard/pill; androidx.dynamicanimation is Apache-2.0).
- Emoji Kitchen: Google's images, no licence or public API. Do not use.

### Sources and licences
- Gboard is closed source; the owner's video is only its "Third Party Notices" list (generic libraries, no keyboard code).
- Reusable: FlorisBoard and AOSP LatinIME (Apache-2.0). HeliBoard is GPL-3: do not copy into this Apache-2.0 app.

### How to
- Android builds only in CI (`release.yml` workflow_dispatch on a branch = test build, tag `v*-beta.N` = pre-release).
- CodeRabbit: PR into fix/v5.8.0, comment `@coderabbitai review`; free limit is about one review per hour.
- Work in ~/ (not /tmp, it is wiped).

### GIF and stickers (beta.3)
- Owner's Klipy key: vault `api/klipy`, GitHub secret `WISPR_KLIPY_KEY` -> `BuildConfig.KLIPY_KEY`. Never commit it.
  It is inside the APK, so it can be extracted. Treat it as a TEST key (100 calls/hour, shared by all users) until the
  owner gets production access in the Klipy partner panel.
- `panel.html` (tag chips, no typed search yet) -> `PanelBridge.sendMedia` -> `Media.kt` -> `commitContent` via FileProvider.
- The panel CSP allows only its own scripts, api.klipy.com and static.klipy.com.
- Not verified on a real phone: sending into WhatsApp, how stickers look there, Klipy attribution guidelines.

### Owner's screen recording (all frames seen)
It is Gboard 18.8.4's "Third Party Notices" list: the libraries the owner is pointing to. Gboard itself is closed; these parts are open source
and fit us: androidx `dynamicanimation` (spring open animation, next step for "best animation"), `emoji2` / emoji picker (newest emoji on old
phones), Glide (animated GIF previews if the WebView grid is ever replaced), Lottie. OkHttp is already used.

### 5.9.0-beta.4
Fixed CodeRabbit's findings on beta.3 (review PR #34, draft, never merge; base branch `review/base`). A merged PR gets no review: review before merging.

### 5.9.0-beta.5: languages and Gboard-like look
- `kb/Layouts.kt` `languages`: add a language there. Indic ones are Devanagari InScript shifted by Unicode block. Settings `kbLangs` (on), `kbLang` (current).
- Suggestions, autocorrect and glide are English/Hinglish only; other languages need word lists (AOSP/HeliBoard dictionaries, check licence).
- Not done: abc->Hindi transliteration, handwriting, compact Hindi, emoji/GIF search, Gboard number pad.
- Owner's blueprint of the target keyboard (static analysis, no measurements): `todoforai:keyboard-blueprint/`.

### 5.9.4 (stable)
- Asked: Gboard theme flow from the video, fix UI overlaps/AI/emoji/delete/glide, test with screenshots and clicks, stable release.
- Done: `ThemeActivity` (replaces the panel's theme tab), keyboard chat hides title/tabs, menu icons on photo, duplicate `challenge()` in Ai.kt, `scripts/e2e.mjs` (run by hand; the gh login cannot add workflows).
- Verified: release.yml, emulator screenshots (glide 5/5 words), panel click test.
- Not verified: ChatGPT/OpenRouter full sign-in, glide feel and pinch crop on a real phone.
- One saved photo theme only (Gboard keeps several).
- Released v5.9.4 (stable, marked Latest, 3 APKs).

### 5.9.5-beta.1
- Owner: pre-releases only unless he says stable in that message. v5.9.4 was switched to pre-release, v5.9.1 is Latest again.
- Asked: GPT login fails (invalid_grant) and no URL pasting; photo keyboard like Gboard; old main-page card layout; AI setup in settings and main page.
- Done: SignInService (shortService), single code exchange, paste box removed, Gboard photo styling, small AI button, shorter news body.
- Not verified: sign-in on a real account; black nav area (needs Android 15+, emulator is 14).

### 5.9.5-beta.2
- Asked: undo/redo, Gboard-like number pad, learn repeated phrases, Polish must not cut or change words, never write other product names,
  stable release only after everything works on his phone.
- Done: Ctrl+Z/Ctrl+Shift+Z buttons ("‹" brings tools back over suggestions), `Dict.follow/after` + encrypted `pairs.enc`,
  four-column pad, punctuation-only guard (um/uh/hmm may go; self-corrections are now kept on purpose), no names in the speech prompt.
- Verified on emulator: undo, redo, next word, glide 5/5, number pad. PC: 28 tests.
- Open: ChatGPT/OpenRouter sign-in on a real account; fast-speech accuracy and 20-30 s delay (need his recording); no stable yet.
- Emulator glide section failed once and passed on rerun.

### 5.9.5 stable (owner asked in chat)
- ChatGPT sign-in now uses the OpenAI Codex CLI's OAuth client (works on Free; unofficial, OpenAI can block it). The UI says only "ChatGPT".
  Not yet tried with a real account.
- Added: live model lists (free first, Refresh), theme font/bold/size, PC AI providers for Ask AI.
- Open: 20-30 s delay after speaking; Hindi heard as English not checked with real audio.
