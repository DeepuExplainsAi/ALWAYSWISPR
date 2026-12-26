# Wispr handoff (read first)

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

## 5.8.3 in progress (NOT released; code on main at owner's request)
- Fixed in code, not tried on the owner's phone: see RELEASE_NOTES.md "Fixed".
- Owner's report: after clearing Recents, output like "Kl mjhe bink jana he" = offline Urdu transliteration, used when the Groq text model fails (free limit is 100 requests/day per model). Link to Recents not explained.
- Open: offline fallback spelling; Android 14 emulator crashed once in KeyboardSwitchTest (cause not found).
- Do not use the owner's Groq key in CI: it eats the daily limit. No tag/release without owner approval.

## How to
- Desktop: `node desktop/scripts/port-prompts.js` after editing Prompts.kt; `cd desktop && npm run build:ui && npm test`.
- Android builds only in CI: push branch + `git tag v5.8.0-beta.N && git push origin <tag>`; CI workflows: release, device, smoke.
- Groq key: `tfa-vault get -f key api/groq` (never print).
