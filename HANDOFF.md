# Wispr handoff (read first)

## STRICT RULE FOR EVERY AI (owner, 2026-12-27): update this file after ALL work
Before you end any turn that changed or learned something: update this file (what is DONE, what REMAINS, what is untested, the next step), commit and push.
Tick a box only when verified. Never delete an open item without saying why. The next AI follows this rule too.

## Rules from the owner (Deepu)
- What's new card style: plain one-line bullets under New / Improved / Fixed (no bold titles), list every small change separately.
- **Stable release rule (always, for every AI agent):** small changes go out as `-beta.N` pre-releases for testing.
  The next stable release's What's new card and release notes combine ALL changes from every pre-release since the
  previous stable (check: `git log <last stable>..HEAD` and each beta's RELEASE_NOTES.md). Phone and PC both.
  The card never mentions free / pre-release / beta / test builds.
- Reply in Hinglish. In-app "What's new" is English.
- Work on branch `fix/v5.8.0`. Never push `main`, never tag without `-beta.N` (dash = pre-release, users are not updated) until he approves.
- Don't change defaults or model choices; only improve. Keep the context-repair system in Prompts.kt.
- Never say "complete" without checking every item. Screenshot for overlap/cut on mobile (320, 411) and PC.
- "Fixed" in What's new = only verified fixes; everything else goes under "Improvements".
- PC app (`desktop/`) gets the same features.

## v5.8.0 stable (2026-12-26, approved by owner): betas 1-15 merged into `main`, phone + PC

## Done up to v5.8.0-beta.12
Edit paste, toggle-off chips, no Gurmukhi on Auto, web search button, Insert/Copy, hold/swipe delete, clipboard history,
Teach a word, What's new card, animations, key show/copy/change, keep data on reinstall, permission off/switch, PC port.

## Requested after beta.12 (in beta.13; none tried on a real phone yet)
- Done: no GitHub links on the update card; Polish lays out lists (Write only corrects); Edit Clear; search gets today's date;
  swipe delete selects in the app, deletes on release; smaller mini window + no fullscreen mode; What's new is its own sheet.
- Open: split screen not reproducible here, ask the owner to confirm. Name mishearing only patched by a prompt example.
- Open: gibberish dictation ("Let ball par kaha rakhen... neeb ma pass pass pandhar"): needs his audio recording to reproduce.

## v5.8.3 stable (2026-12-26, owner asked: fix, test, then release)
- Device test (Android 14 + 16) and PC smoke test passed. Nothing tried on the owner's real phone yet.
- Added: set Wispr as default keyboard (Home + Settings).
- Open: Polish + Auto sometimes writes English for Hindi speech (cause not proven, needs his recording).
- Open: gibberish after clearing Recents (not reproduced); offline fallback spelling ("baink") when the Groq limit is over.
- Open: split screen not reproducible; name mishearing only patched by a prompt example.
- Do not use the owner's Groq key in CI: it eats the daily limit.

## Now: 5.8.4-beta.1 (owner request, 2026-12-26 after v5.8.3). Not done until ticked.
Rules: PRE-RELEASE only (tag v5.8.4-beta.1 + desktop-v5.8.4-beta.1); never mark it latest, don't change old releases.
Do NOT use the owner's Groq key. Don't merge to main. Reply in simple Hinglish.
- [x] Polish + Auto (Hindi switch off): he spoke a little English, then Hindi at the end; output was ALL English. Must be Hinglish for Hindi, English only for English.
- [ ] Names mis-heard: "Hinglish" -> "English", "Wispr Flow" -> "Par log / Front Card Pay", "page" -> "lock", "keyboard" -> "buddh".
- [x] Screen/keyboard goes off for a second -> listening stops at once. Recording must survive that.
- [x] Screen must not switch off while the Wispr keyboard is recording (keep screen on).
- [ ] Read Whisper docs / dictation papers / open-source apps (e.g. zachlatta/freeflow) and apply what fits.
- [x] Test everything (CI device test + PC test, no real key) before the pre-release.

Released as pre-release v5.8.4-beta.1 (CI device 34/36 + PC passed; not tried on a real phone). Done in code: translation guard (TranscriptCore `translated`), built-in Whisper words, keyboard keeps listening 8s + screen on.
Experiment (branch exp/whisper-mix, synthetic speech): word list fixes "Wispr Flow"/"Hinglish"; `language=en` translates Hindi.
Not fixed/unproven: "page"->"lock", "keyboard"->"buddh"; mic audio with screen off needs a real phone.

5.8.4-beta.2: CodeRabbit set up (.coderabbit.yaml, review PR #31, DO NOT MERGE; trigger with comment `@coderabbitai full review`, no auto review under 10 stars). Its 5 small findings fixed; Android now says why Polish did not run.
Open:
- Owner still sees "Didn't catch that. Audio saved, tap Retry." after moving from an AI chat to Google search. Cause unknown; ask which version and whether Retry works.
- CodeRabbit (not fixed): copy can fail silently with "keep history" off; another field in the same app counts as the same place.
- PC types as heard without any message when Polish fails.

5.8.4-beta.3: owner says "Didn't catch that" happens even on <1-2 min recordings and Retry never helps; he cannot re-speak. Added "Listen" on failed Recent items. NEXT: ask whether he hears his voice (no = mic capture; yes = Whisper/filters).

## State after 5.8.4-beta.3 (read this first)
DONE (pre-releases beta.1-3 published; v5.8.3 is still Latest; CI device 34/36 + PC passed; nothing tried on a real phone):
keyboard keeps listening 8s + screen on; Hindi-to-English translation guard; Wispr Flow/Hinglish words; says why Polish failed; Listen button on failed recordings; CodeRabbit (PR #31, do not merge).
REMAINS:
1. "Didn't catch that. Audio saved" (short recordings too, Retry never helps; seen after AI chat -> Google search). NOT FIXED, cause unknown.
   Next: owner plays the failed recording in beta.3 (Recent -> Listen). No voice = mic capture; clear voice = Whisper/filters.
2. Output may be untouched speech text (AI cleanup not running). Unconfirmed; ask for a screenshot of the beta toast.
3. "page" -> "lock", "keyboard" -> "buddh".
4. CodeRabbit: copy can fail silently with keep-history off; another field in the same app counts as the same place.
5. PC types as heard without a message when Polish fails.
6. Older: gibberish after clearing Recents (not reproduced), offline fallback spelling, split screen.
Rules: pre-release only, never Latest, no merge to main, do NOT use the owner's Groq key, reply in simple Hinglish.

## How to
- Desktop: `node desktop/scripts/port-prompts.js` after editing Prompts.kt; `cd desktop && npm run build:ui && npm test`.
- Android builds only in CI: push branch + `git tag v5.8.0-beta.N && git push origin <tag>`; CI workflows: release, device, smoke.
- Groq key: owner said do not use it.
