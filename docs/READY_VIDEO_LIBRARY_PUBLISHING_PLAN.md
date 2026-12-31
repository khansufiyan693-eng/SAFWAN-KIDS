# SAFWAN KIDS — Video-only app specification

## Home screen
Show exactly four large category options:
- Long Videos
- Short Videos
- Nazms
- Naats

No other home-screen cards, bottom navigation, studio, story/script generator, learning/counting section, novel section, settings dashboard, analytics, publishing workflow, upload log, or unrelated tools.

## Category screens
Each category contains only its own finished videos. Every video entry opens a direct in-app MP4 player with play/pause, seek, and full-screen controls supplied by Android WebView. Do not show a text-only story/script as if it were a video. Do not show demo or placeholder clips as finished content.

## Video asset locations
- Long Videos: `app/src/main/assets/videos/long/`
- Short Videos: `app/src/main/assets/videos/short/`
- Nazms: `app/src/main/assets/videos/nazm/`
- Naats: `app/src/main/assets/videos/naat/`

Register each finished MP4 in the `VIDEO_LIBRARY` array in `app/src/main/assets/index.html`. Validate playback on an Android device before calling an item ready.

## Creative separation
- Long Videos are complete long-form productions.
- Short Videos are original short-form productions, not clips, crops, recaps, sped-up edits, or shortened versions of Long Videos.
- Nazms and Naats remain separate video collections.
- SAFWAN KIDS characters remain Hania, Ammar Khan, Safwan and Zaidan. Do not include animals in any content.
- Stories use native-script Urdu or Hindi dialogue, not Roman script. Preserve respectful and verified wording for religious content.

## Current implementation and honest status
The app UI and Android entry activity have been replaced with a minimal video-only player shell. The app has exactly four categories and no script-generation, TTS, publishing, or 3D-rendering interface. The unused native publishing and procedural 3D renderer source files have been removed.

**There are currently zero MP4 assets in the repository.** Therefore the four categories are implemented, but the library will remain empty until actual finished video files are created and added. Do not claim videos are present or playable until they are packaged and verified on a real Android device.

Current target version: 1.5.0 (versionCode 30).
