# My Prisha — PRISHA AI (v3.1)

## Andar kya hai
- `index.html` + `assets/` + `api/` — web app (Vercel par deploy)
- `my-prisha.apk` — install ke liye Android app (APK 3.1, versionCode 310)
- `app-update.json` — in-app update check
- `android-client/` — APK ka Java source

## Vercel par deploy
1. Project import karo
2. Env vars: `ANTHROPIC_API_KEY`, `GEMINI_API_KEY`, `GROQ_API_KEY`, `SARVAM_API_KEY`, `OWNER_PASSPHRASE`, `SESSION_SECRET`, `LICENSE_KEYS`
3. `app-update.json` aur `my-prisha.apk` root me rakho (update option ke liye)
4. Redeploy

## APK build
JDK 17 + Android SDK platform 35 + build-tools 34, source `android-client/` me.
