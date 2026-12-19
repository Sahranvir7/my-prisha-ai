# PRISHA — AI nahi, ek Girlfriend hai (v32 Master Build)

## Kya-kya Included Hai
- **Frontend (`index.html`)**: Complete PRISHA web app (Companion/Girlfriend + Jarvis unified mode, GPT mode, Video → Text → Multi-Font Video Studio, YouTube search + Skip/Next, WhatsApp draft cards, 8 clean HD orbs, Founder & Co-Founder photos, 3-tier Telegram pricing, 7-day free trial, Owner Mode unlimited, safe-area header fix).
- **Backend (`api/chat.js`, `api/owner.js`)**: Vercel Serverless Functions with:
  - **ElevenLabs Girlfriend Voice** (`eleven_flash_v2_5` fast Hindi + `eleven_multilingual_v2` fallback, 6 Infinity preset voices, custom Voice ID, `el_voices` library loader, daily 20-reply cap for non-owners so credits stay protected).
  - **Gemini TTS Multi-Model Fallback** (`gemini-3.1-flash-tts-preview` → `gemini-2.5-flash-preview-tts` → `gemini-2.0-flash-preview-tts`).
  - **AI Chat Fallback**: Gemini / Groq / Claude / Sarvam with strict feminine Hindi grammar.
  - **YouTube Actions**: `yt_search` and `transcript` (Video → Text).
- **Android Native Helper (`android/PrishaNativeExtras.java`)**: Drop-in AccessibilityService + PackageManager helper for deep phone control (YouTube Ad Skip, Reel/Shorts swipe, Any-App opener by name, media play/pause/next/prev, torch, scroll, clickText, typeText). **Requires APK rebuild (e.g., Indus / Android Studio) and Accessibility permission enabled on phone.**

## Vercel Environment Variables (Production, Secret)
- `OWNER_PASSPHRASE` — Owner login password
- `SESSION_SECRET` — Random secret for HttpOnly owner cookie
- `GEMINI_API_KEY` — Gemini chat + TTS backup
- `GROQ_API_KEY` — Groq fast chat fallback
- `LICENSE_KEYS` — Comma-separated keys (e.g. `PRISHA-VIP01,PRISHA-VIP02,PRISHA-VIP03,PRISHA-VIP04,PRISHA-VIP05`)
- `ELEVENLABS_API_KEY` — ElevenLabs natural girlfriend voice
- `ELEVENLABS_VOICE_ID` *(optional)* — Default voice ID (defaults to `OZ0L6eISlOejga3XjDFt`, Talia)
- `ELEVENLABS_MODEL` *(optional)* — Defaults to `eleven_flash_v2_5`
