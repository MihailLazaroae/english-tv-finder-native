# English TV Finder Native — 4.0-alpha

Prototype source, NOT a compiled or tested APK. The production PWA is unchanged.

## Design
- Native Android activity with WebView, HTTPS-only curated entry points, Safe Browsing and rejection of main-frame navigation outside the curated hosts.
- CC EN ON/OFF in the viewing toolbar, including fullscreen video hosted in the WebView.
- Android MediaProjection consent + RECORD_AUDIO permission. Playback capture targets the app UID only; no microphone source is used. No screenshots/video recording, no transcription uploads or retained audio/text. Captions generated offline by Vosk after the model has been bundled.
- Foreground service with stop action. Leaving the activity or switching stations stops capture. No attempts to defeat DRM or playback capture restrictions.
- Sites can refuse WebView playback; WebView audio routing may not match the app UID. Neither playback nor capture is guaranteed. English-only recognition; no translation.

## Build
Requires JDK 17, Android SDK 35, Gradle 8.9, and internet for Maven and the official Vosk model (~40 MB). Run `bash scripts/prepare-model.sh`, then `gradle :app:assembleDebug :app:lintDebug`. A manual GitHub Actions workflow is included but has NOT been executed. Debug APK output is `app/build/outputs/apk/debug/app-debug.apk`. Do not distribute as a verified release; debug key is not a production signing key.

## Acceptance gates (all pending device/build verification)
1. Build/lint passes and install on Android 16 tablet.
2. Start a curated English live source, activate CC inside the app, approve Android capture, verify genuine matching transcription and stop/restart.
3. Test full-screen controls, switching stations, screen rotation, leaving app, permission rejection, capture revoked, silence/blocked playback.
4. Check caption latency, intelligibility, and that network traffic never contains audio/transcript. Test protected media fails safely without microphone fallback.
5. Ensure model extraction, resource use, and notification stop action work. Validate model digest against a trusted publisher reference before release. Validate current official station URLs, availability and WebView compatibility individually.

## References
- https://developer.android.com/media/platform/av-capture
- https://developer.android.com/develop/background-work/services/fgs/service-types
- https://alphacephei.com/vosk/models (English model Apache 2.0)
- https://github.com/alphacep/vosk-android-demo
