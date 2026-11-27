# Đô Ai Code

Android Compose client + Node.js AI gateway. Gemini is tried first; OpenAI is used as automatic fallback. Provider keys remain on the backend.

## Project layout

This archive intentionally keeps project files in one directory. `AndroidManifest.xml` and `MainActivity.kt` are configured as root-level Android sources; the Android application is the Gradle root project (there is no `:app` module).

## 1. Configure Android

Edit `MainActivity.kt`:
- `BACKEND_URL`: public HTTPS URL of the backend.
- `SUPABASE_URL`: Supabase project URL.

## 2. Configure Supabase OAuth

Create a Supabase project. Enable Google, Facebook and GitHub under Authentication > Providers and enter each provider's OAuth credentials.
Add this redirect URL to Supabase Auth URL configuration:
`doaicode://auth/callback`
For each provider, configure the callback URL shown by Supabase in that provider's developer console. Android receives the returned `access_token` through the app deep link.

## 3. Run backend

In the project root, copy `.env.example` to `.env`, fill API keys and Supabase values, then run:
```bash
npm install
npm start
```
Deploy behind HTTPS. Do not put Gemini/OpenAI keys in the Android app or public repository.

## 4. Build debug APK with GitHub Actions

GitHub only discovers Actions workflows stored under `.github/workflows/`. To keep this ZIP flat, the workflow is supplied as `build-apk.yml` at the root. In the GitHub repository, place a copy at `.github/workflows/build-apk.yml` (the repository may therefore have that one required workflow subdirectory).

The workflow runs `gradle --no-daemon assembleDebug` against the root Android project and uploads the generated APK as the `Do-Ai-Code-debug` artifact. This is a debug APK, not a Play Store release.

## Current implementation

- Neon blue/purple Compose chat UI.
- Google/Facebook/GitHub OAuth entry points via Supabase authorize endpoint.
- Chat API with Gemini-first and OpenAI fallback.
- Export latest answer to TXT through Android document picker.
- GitHub Actions debug APK workflow definition.

## Important configuration

The app is a starter project and requires your own Supabase project, OAuth provider credentials, and deployed backend. The OAuth callback is wired for the access-token fragment; production deployments should use PKCE with a maintained Supabase Android SDK and secure session storage/refresh. The app does not yet compile generated Android projects or package APKs from prompts; it currently generates code as chat text and exports that text. APK generation requires a separate isolated build worker and artifact storage service.
