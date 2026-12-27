# Advanced Whisper Keyboard: plan, coverage, gaps

Built 2026-12 from the owner's clean-room blueprint (Team B playbook) on top of the Wispr voice keyboard.
Third Gradle flavor `advanced` (same app id and signing key, so it replaces the other two APKs).

## Decisions
- Native Kotlin on the existing app, not the playbook's Electron/WebView shell: a keyboard must open instantly.
- No server. Typing, suggestions, autocorrect and glide are offline; voice and AI use the user's own Groq key.
- Original look (Wispr orange). Gboard was used only for familiar placement: strip on top, number hints,
  ?123, language key, wide space, round enter. Its December 2026 addition (sign language to text) is not copied.
- Playbook Phase 0 "wait for approval" skipped: the owner asked for the whole build through to a pre-release.

## Code
- `app/src/main/java/com/deepugupta/wispr/kb/`: `Board.kt` (strip, typing logic), `KeysView.kt` (drawing, touch,
  TalkBack nodes), `Layouts.kt`, `Dict.kt` (suggest, correct, glide).
- `app/src/advanced/`: manifest, name, IME subtype, word lists (AOSP en_US, Apache 2.0, plus small Hinglish list).
- Voice, mini window (emoji/clipboard/AI) and history are the existing `WisprImeService` code.
- Tests: `app/src/testAdvanced/` (dictionary, pictures at 320/411), `app/src/androidTestAdvanced/` (real typing).

## Blueprint coverage (fast-track core; NOT the whole blueprint)
| Blueprint area | State |
| --- | --- |
| Alpha, numeric, symbol grids; long press; shift/caps; enter actions | built |
| Number row, one-handed, height, dark/light | built (S/M/L, not free resize) |
| Suggestion strip, autocorrect with undo, personal words | built (no next-word prediction) |
| Glide typing, space cursor drag, delete swipe | built (English only) |
| Text editing pad, clipboard history, emoji | built (emoji has no search or skin tones) |
| Voice dictation, AI edit/chat/translate | existing Wispr |
| Hindi | InScript-style Devanagari keys; no Hindi suggestions |
| Other languages/subtypes (144), spell-checker service, 11 special layouts | missing |
| Floating and split keyboard | missing |
| Theme gallery/editor, design-token skins | missing (two palettes) |
| 32 settings screens | missing: switches live in the keyboard menu |
| Personal dictionary screen, shortcuts | missing |
| Action ID registry, plugin backbone, SQLite vault | not used (files encrypted with the existing Keystore code) |
| GIF/stickers, camera OCR, handwriting/stylus, cloud sync, telemetry | left out (need a server or large models) |

## Next, by value
1. Owner tries it on a real phone: typing feel, glide accuracy, autocorrect with Hinglish.
2. Next-word prediction; larger Hinglish word list; emoji search.
3. Settings screen in the app; floating/split; more languages.
