## 5.8.0 beta 15
- Repeated or contrasting sentences now go on separate lines in Polish.
- Copy and other editor buttons no longer get cut off on small screens.
- What's new shows again after every update, including betas.

## 5.8.0 beta 14
- Fixed: keyboard turning blank or stuck after switching apps.
- Fixed: web search error “Tool choice is required”, and the “Check what's live on Groq” button.
- Fixed: page scrolling behind Settings.
- New: emoji key, Cut button in Edit, What's new card on the main screen.
- Polish puts repeated or contrasting sentences on separate lines.

**Privacy:** your API key and history are encrypted on your device. Audio and text are sent only to Groq, over encrypted HTTPS, for processing. No Wispr server, no account, no tracking.

## Wispr 5.8.0 (test build)

New
- Teach a word: type it, say it your way, and Wispr writes it correctly.
- Better at half-said or fast words.
- Web search button in AI chat.
- Insert and Copy buttons in Edit.
- Clipboard history.
- Show or hide your saved API key in Settings, with a link to get a Groq key.
- Turn off permissions or switch keyboard from Settings.
- When deleting the app, tick "Keep app data" to keep your key and settings.
- Saved data is no longer overwritten if the phone fails to unlock it once.
- Delete key: hold to remove words, or swipe left.
- "What's new" list inside the app after an update.

Fixed
- Edit said "pasted" but nothing appeared.
- Selected buttons can be turned off again.
- Hinglish no longer comes out in Punjabi script on Auto detect.
- Text and buttons no longer get cut off on small screens.

## Wispr v5.7.5: free AI voice typing in Hinglish, Hindi and English (Android, Windows, macOS, Linux)

**Speak instead of typing:** Wispr types clean text into WhatsApp, Gmail, Docs or any other app. Free and open-source Wispr Flow alternative; you use your own free Groq key.

### Download for Android: any ONE of the two APKs
| APK | What you get |
| --- | --- |
| **WITHOUT Accessibility (Recommended)**<br>`Keyboard-Wispr-v5.7.5.apk` | Voice keyboard, built in. Switch any time: long-press the space bar on your keyboard and pick Wispr. |
| **WITH Accessibility**<br>`Wispr-Orb-v5.7.5.apk` | For those who want to turn Accessibility on: an orange orb appears when your keyboard opens. |

Installing one replaces the other; your key and settings stay. **PC:** Windows `.exe`, macOS `.dmg`, Linux `.AppImage` / `.deb` are below.

### New in v5.7.5
- **Fixed:** "Something went wrong (IllegalArgumentException)" on every dictation and Retry. An unused address box in Settings is removed, and anything typed in it is cleared automatically.
- If something else fails, the message now shows the exact cause.

### New in v5.7.4
- A clear privacy note on the setup screen, and simpler descriptions.
- Password boxes are never read, including by Edit.

### New in v5.7.3
- **Fixed:** repeated "Didn't catch that". If one speech model hears nothing, the other one now tries.
- Short sentences are no longer dropped by the clean-up step.
- A recording that still can't be read is kept: open Wispr and tap Retry.
- Android now tells you when the mic is giving only silence.

### New in v5.7
- Cleaner look: simpler app and file names.
- **Better AI model by default:** Qwen 3.8 27B for clean-up, translate, edit and chat. It got more misheard words right in our tests. GPT-OSS 120B is the backup.
- **Fixed:** after one rate limit the app stayed on the backup model for good.
- Speech recognition stays on Whisper Large v3, the more accurate one in our tests.

### Voice keyboard (Android), new since v5.3.0
- Redesigned, **dark by default**, with a button to switch to light.
- **Write / Polish / Translate** on the top row; Polish is the default.
- The same orange orb and waveform pill as the floating orb, with a bigger pill.
- Open, close and press animations with light haptics.
- ABC key (back to your normal keyboard) at the top left.
- **Edit text** opens straight into the edit screen.
- Fixed: bottom row cut off, overlap with the navigation bar, and problems opening after the screen was off.

### Accuracy
- Words that only sound like what you said are fixed to fit the topic.
- Better handling when you switch between Hindi and English.
- A soft, quiet recording is turned up before it is written down (Android and PC).
- The text already in the box (last 400 characters, never passwords) is sent to your AI provider as context (Android).

### Everything Wispr does
- Voice typing in Hinglish, Hindi (Devanagari switch), English and 25+ languages, with auto detect.
- Translate while you speak.
- Removes "umm" and "uh", adds punctuation, makes numbered lists from spoken points, understands self-corrections.
- Edit mode: change selected text by voice command.
- AI chat in a mini window.
- Custom spellings, history with retry.
- PC: global shortcut, types where your cursor is.
- No Wispr account and no Wispr server. Your key is stored encrypted on your device.

<sub>Copyright © 2026 Deepu Gupta · Licensed under the Apache License 2.0</sub>

## Wispr v5.6.1 (Android, Windows, macOS, Linux) (previous)

- **Quiet voice (Android):** a soft recording is turned up before it is written down.
- **Fixed:** the keyboard's bottom row (space, enter) could be cut off, in dark and light, and the keyboard could fail to open properly after the screen was off.
- **Fewer wrong words:** words that only sound like what you said are now fixed to fit the topic.
- **Android:** the text already in the box (last 400 characters, never passwords) is sent with your dictation to your AI provider, so it knows what you are talking about.

## Wispr v5.3.0 (Android, Windows, macOS, Linux) (previous)

**`Keyboard-Wispr-v5.3.0.apk`**: voice keyboard, no Accessibility needed.


## Wispr v5.2.7 (Android, Windows, macOS, Linux) (previous)

- **Auto detect is the default:** speak any language and it is written in that language. Existing Hinglish and Hindi settings move to Auto.
- **Hindi switch:** off (default) writes Hindi as Hinglish; on writes it in Devanagari.
- **Orb (Android):** deeper orange with three clean waves.

## Wispr v5.2.6 (Android, Windows, macOS, Linux) (previous)

- **Points:** counted or listed items come out as a numbered or "-" list; "points mein likho" works.
- **Fillers:** "umm, uh, hmm" and similar are removed even if AI cleanup fails.
- **Language:** with English, Hindi or Hinglish selected, audio detected as another language is heard again in yours.
- **Recording bar:** drag it anywhere; it stays where you leave it.
- **Orb:** lighter, without the glow around it.
- Cleanup uses less of your Groq limit again, so it falls back to raw text less often.

## Wispr v5.2.5 (Android, Windows, macOS, Linux) (previous)

- **Phone:** the voice wave was invisible while recording. Fixed.
- **Phone:** a pop-up or notification from a payment-like app could switch Wispr off everywhere. Now it pauses only when that app is on screen.
- If the orb is already gone, turn Wispr on again in Settings > Accessibility.

## Wispr v5.2.4 (Android, Windows, macOS, Linux) (previous)

- **Wave:** a small, fine orange mesh wave with no box or border behind it. Flat in silence, moves with your voice.
- **Buttons:** smaller, quieter cancel and done buttons.
- **Types, never replies:** if the AI answers you ("Thank you") or cuts your sentence short, its output is discarded and your own words are typed.
- **Fewer wrong words:** noise and repetition segments and echoed style hints are dropped; the cleanup model uses the whole sentence to fix misheard words.
- **Corrections:** also understands "cut that", "delete that", "isko kaat do", "hata do".
- **Quiet or distant voice:** the mic now applies gain (phone and PC). Cleanup may take a little longer.

## Wispr v5.2.3 (Android, Windows, macOS, Linux) (previous)

### Changed
- **Smaller recording pill** on phone and PC, in the orange theme.
- **Waveform follows your voice only**: flat dots when you are quiet, bars rise when you speak.

### Fixed
- **PC "No microphone found"**: Wispr now tries every input device, not only the default. If none opens it shows the reason and opens Sound settings.

## Wispr v5.2.2 (previous) (Android, Windows, macOS, Linux)

### Changed
- **New waveform**: white layered silk waves on a solid black pill (bubble, voice keyboard and PC), visible over any app.

### Fixed
- **Windows / macOS / Linux: Settings did not open.** It opens again, and Android-only options are hidden on PC.
- **Mini window**: removed the leftover empty "Screen" tab that caused a script error.
- **PC microphone**: retries with default audio settings, shows the real reason when the mic fails, and opens the system microphone settings when it is blocked.
- Windows no longer asks you to "Allow" the microphone when it is not blocked.

If Windows still says the microphone is blocked: Settings → Privacy & security → Microphone → turn on **Let desktop apps access your microphone**.

## Wispr v5.2.1 (previous) (Android, Windows, macOS, Linux)

### Changed (Android)
- **Floating bubble is back**: it appears over any keyboard and types straight into the text box. It needs the Wispr **Accessibility** permission (Restricted setting: App info → ⋮ → Allow restricted settings).
- **Replaces the v5.1.x floating orb** (Display over other apps, copy and paste). If you used that orb, turn on Accessibility once after updating.
- **Hold the bubble** to open the mini window (modes, Hindi/Hinglish, AI models, AI chat).
- **Payment apps**: the bubble hides in banking and UPI apps. A Quick Settings tile ("Wispr Orb") pauses it. If a payment app still blocks you, turn Accessibility off and use the Wispr Voice Keyboard.

### Fixed
- Voice Keyboard opens Wispr when the microphone permission or API key is missing.

## Wispr v5.1.4 (previous) (Android, Windows, macOS, Linux)

### Changed — orb only shows while a keyboard is open (Android)
- The floating orb now appears only when a keyboard is on screen and hides when it closes. Android 11+ (older versions keep it always visible).

## Wispr v5.1.3 (previous) (Android, Windows, macOS, Linux)

### Added — floating orb over your normal keyboard (Android, no Accessibility)
- A glowing orb floats over every app and over Google keyboard. Your default keyboard stays as it is.
- Tap to record, ✓ to finish, ✕ to cancel. Drag to move it. Long-press opens Wispr.
- Needs only **Display over other apps** (Finish setup → "Floating orb"). No Accessibility.
- Without Accessibility Android does not allow typing into other apps, so the text is **copied**: long-press the text box → Paste. (The Wispr Voice Keyboard still types directly.)
- The orb comes back after a restart or an update.

## Wispr v5.1.2 (previous) (Android, Windows, macOS, Linux)

### Fixed — Voice Keyboard orb and Mini Window (Android)
- **Orb tap no longer fails silently**: if the microphone is not allowed, Wispr opens and asks for it right away; if the Groq key is missing, Wispr opens so you can add it. Other problems show a message above the orb and as a toast.
- **Mini Window**: fixed the calls between the panel and the keyboard that made Edit/Models/Size/Chat input throw errors (`refreshModels`, `keyboard`, `sizePreset`). If the WebView is missing you now get a clear message instead of nothing.
- A layout error can no longer leave a blank keyboard; it shows the error text instead.

## Wispr v5.1.1 (previous) (Android, Windows, macOS, Linux)

### Added — Mini Window inside the Wispr Voice Keyboard (Android)
- Hold the orb (or tap "✦ Menu") to open the Mini Window right in the keyboard: modes, Hindi/Hinglish, Edit text, AI models and AI chat, with text inserted straight into the box you are typing in.
- Tap the orb once to dictate as before.

## Wispr v5.1.0 (previous) (Android, Windows, macOS, Linux)

### Changed — Android is keyboard-only
- **Wispr Voice Keyboard** is the one way to dictate on Android: glowing orange particle orb mic, luminous silk-ribbon waveform driven by an adaptive noise-floor, compact recording pill. No Accessibility needed, so payment and banking apps are never affected.
- Removed the floating bubble, its Accessibility service, the mini window and PaymentShield (nothing left to block payments).
- Keyboard permission row and update handling simplified accordingly.

### Improved — Cleanup prompts (Android + Desktop)
- Automatic numbered/bullet lists when you count or enumerate points ("one, two, three", "pehla, doosra", "number ek"), automatic paragraph breaks on topic change, spoken greetings/closings placed correctly, dictated "new line" / punctuation words converted.

## Wispr v5.0.2 (Android, Windows, macOS, Linux)

### Fixed
- **Allow status (Android)**: Keyboard and bubble now show "On" as soon as Android reports them enabled (checked via the system managers, not only Settings strings). The keyboard no longer needs to be the default to count as On, so you can keep Gboard and switch when needed.
- **Floating bubble**: restored window tracking (`flagRetrieveInteractiveWindows`, `typeWindowsChanged`) so the bubble can find the open keyboard and sit above it. Payment apps stay protected by PaymentShield.
- ProGuard keeps `WisprImeService` so the voice keyboard survives release minification.
- Settings model list loads correctly on Android and Desktop.

## Wispr v5.0.1 (previous) (previous) (Android, Windows, macOS, Linux)

### Fixed — Allow buttons (Android)
- **Wispr Voice Keyboard**: "Allow" now opens Keyboard settings to switch it on, then, on the next tap, opens the keyboard picker so you can actually select it. It shows "On" only when the keyboard is enabled and selected.
- **Floating bubble**: "Allow" opens Wispr's own Accessibility page directly (Android 14+), with a hint for "Restricted setting" (App info → ⋮ → Allow restricted settings).
- If a Settings screen can't be opened, App info opens instead of nothing happening.
- Removed the old "Understand screen" text from the Accessibility description.

## Wispr v5.0.0 (previous) (Android, Windows, macOS, Linux)

### Fixed — Payment & Banking App Compatibility (Android)
- **Zero-Accessibility Voice Keyboard (`WisprImeService`)**: Added a native Android InputMethodService voice keyboard (`Wispr Voice Keyboard`). Turn Accessibility completely OFF and use Wispr Voice Keyboard so , PhonePe, Paytm, and banking apps **never** block payments.
- **Hardened Floating Bubble + `PaymentShield`**: Removed `flagRetrieveInteractiveWindows` and minimized Accessibility event types in `accessibility_config.xml`. Added `PaymentShield.kt` so `BubbleService` immediately hides and skips all window/node inspection whenever , PhonePe, Paytm, BHIM, CRED, or Indian banking apps are in the foreground.

### Removed — Complete OCR & Screen Capture Removal
- Completely removed all OCR, screenshot, and screen-reading code across Android and Desktop (`ScreenReader.kt`, `takeScreenshot`, `desktopCapturer`, `understandImage`, `understandText`, `visionModel`, `Screen Recording` permission).

### Added — Core Voice & Pipeline Upgrades (Android + Desktop)
- **Smart Whisper Hallucination Filter (`TranscriptCore.kt` & `transcript_core.js`)**: Requests `verbose_json` from Whisper models and checks segment-level `no_speech_prob >= 0.1` against curated hallucination phrases and 30+ multilingual subtitle credits (Amara, ZDF, QTSS, etc.), eliminating silence hallucinations without dropping genuine short dictations.
- **Upgraded Cleanup Prompts (`Prompts.kt` → `prompts.generated.js`)**: Strict filler/hesitation/duplicate-start removal, `EMPTY` sentinel for filler-only speech, strict multi-language self-corrections (*"no actually"*, *"nahi nahi"*, *"matlab"*), developer syntax (*"underscore"* → `_`, *"dash dash fix"* → `--fix`), email greeting/closing formatting, and full Hinglish-first preservation.
- **Post-Processing Safety Guardrails**:
  - **Distrust-EMPTY Guard**: Never silently discards real dictations (`>= 60` alphanumeric characters) if the LLM erroneously returns `EMPTY`.
  - **Prompt-Echo Guard**: 12-word sliding-window detector rejects leaked system-prompt text.
  - **Instruction-Execution Guard**: Detects and rejects when the LLM tries to answer or execute a dictated instruction instead of cleaning it.
- **Rate-Limit Cooldown Manager (`CooldownManager.kt` & `cooldown.js`)**: Parses `x-ratelimit-remaining-requests`, `x-ratelimit-reset-requests`, `retry-after`, and `x-ratelimit-reset-tokens` headers to cool down rate-limited models and immediately route to healthy fallback models.
- **Edit Mode (`COMMAND_MODE`)**: Transform pasted/selected text with a voice or text command (e.g. *"make this shorter"*, *"fix grammar"*, *"convert to bullets"*) in the mini window on both Android and Desktop.
- **Custom OpenAI-Compatible API URL**: Leave blank for Groq (default), or point Wispr to Ollama, LM Studio, or OpenAI.
