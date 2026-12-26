# Wispr handoff (read first)

## Rules from the owner (Deepu)
- Reply in Hinglish. In-app "What's new" is English.
- Work on branch `fix/v5.8.0`. Never push `main`, never tag without `-beta.N` (dash = pre-release, users are not updated) until he approves.
- Don't change defaults or model choices; only improve. Keep the context-repair system in Prompts.kt.
- Never say "complete" without checking every item. Screenshot for overlap/cut on mobile (320, 411) and PC.
- "Fixed" in What's new = only verified fixes; everything else goes under "Improvements".
- PC app (`desktop/`) gets the same features.

## Done up to v5.8.0-beta.12
Edit paste, toggle-off chips, no Gurmukhi on Auto, web search button, Insert/Copy, hold/swipe delete, clipboard history,
Teach a word, What's new card, animations, key show/copy/change, keep data on reinstall, permission off/switch, PC port.

## Requested after beta.12 (status)
- [ ] Remove "GitHub page" / open-on-GitHub option from the update card
- [ ] Polish must differ from Write: Polish formats like Wispr Flow (lists, 1-2-3, paragraphs, order) on its own; Write only corrects
- [ ] Clear button in Edit
- [ ] Voice mishears names (spoke "Claude", got "Claudio"/"Kalode")
- [ ] AI search gives stale answers (said Claude 3.5 Sonnet, 2024); must be live
- [ ] Swipe on delete: highlight the text in the app while swiping, delete on release (like Gboard)
- [ ] Split screen / small window: keyboard covers or hides everything; typed text must stay visible
- [ ] "What's new" from Settings jumps to main page: open in place, scrollable, confirm button closes

## How to
- Desktop: `node desktop/scripts/port-prompts.js` after editing Prompts.kt; `cd desktop && npm run build:ui && npm test`.
- Android builds only in CI: push branch + `git tag v5.8.0-beta.N && git push origin <tag>`; CI workflows: release, device, smoke.
- Groq key: `tfa-vault get -f key api/groq` (never print).
