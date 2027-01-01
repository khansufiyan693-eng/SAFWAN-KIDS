# SAFWAN KIDS

Personal-use Android storytelling and cartoon-video studio for one owner on one device. The current product design does not require app accounts, Firebase, or a hosted application backend.

## Current implementation
- Urdu-first interface with English, Hindi and Urdu options.
- Optional Gemini story generation using the user's own API key, stored locally on the device.
- Three AI story options with story-specific cast and scene descriptions in the generated script.
- Local script/novel library and JSON backup/restore.
- On-device text-to-speech playback.
- On-device OpenGL ES 2.0 procedural 3D renderer exporting MP4 to Movies/SAFWAN KIDS.
- Shorts duration is clamped to 30–60 seconds and Shorts output is forced to 9:16.
- Shorts audio is synthesized from spoken narration/dialogue only (not scene directions) and muxed into the MP4.
- Long-video audio mixing remains a separate manual edit action.
- Local YouTube upload log with duplicate Video ID checks; this records uploads but does not upload videos.

## Server/backend status
There is no deployed SAFWAN KIDS server, database, OAuth service, job queue, or remote media storage in this branch. Gemini requests currently go directly from the Android app to Google's API using the key entered by the owner. This is convenient for a personal single-device build but does not provide server-side key protection.

Direct YouTube, Instagram, and Facebook publishing, account authorization, automatic thumbnails/metadata, remote upload history, analytics, and a secure server-side Gemini proxy are not implemented. They require platform credentials and a separately deployed backend; the app must not show these as completed capabilities.

## Important media limitations
The OpenGL renderer is a basic procedural 3D scene made from primitive geometry. It is not a production-quality cinematic character-animation system. Although AI scripts describe story-specific characters and actions, the current renderer does not yet convert those descriptions into matching 3D models, dynamic cast selection, character-specific acting, lip-sync, or scene-accurate environments. Shorts currently use the device's available TTS voice; distinct character voices are not yet implemented. Long videos are currently silent unless audio is added manually.

## Build and verification
GitHub Actions builds a debug APK, checks the embedded JavaScript syntax, verifies the APK archive, and uploads the APK artifact. A successful CI build proves compilation and packaging only; it does not prove on-device rendering, TTS, audio muxing, visual quality, or social-platform uploads.
