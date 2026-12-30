# SAFWAN KIDS

A personal-use Android storytelling and cartoon video studio for one owner on one device. No app account or Firebase login is required.

## Included
- Urdu-first interface with English, Hindi and Urdu options
- Story templates plus optional Gemini AI story generation for Long Video and Shorts featuring Hania, Ammar Khan, Safwan and Zaidan
- Local script library and YouTube publishing log with duplicate Video ID checks, published status, video ID, link and date
- On-device text-to-speech playback
- Native animated MP4 story renderer with four cartoon-style characters
- MP4 output saved to the phone's Movies/SAFWAN KIDS gallery folder
- Personal JSON backup and restore for saved scripts, serialized novels, upload history, publishing plans and language settings using Android file picker
- GitHub Actions debug APK build with JavaScript syntax and APK archive checks

## External setup needed later
- Gemini API key: AI-generated original scripts and scene planning
- YouTube Data API key: current YouTube topic/trend research
- YouTube OAuth Client ID and one-time channel authorization: upload videos and access private channel analytics
- No Firebase or multi-user login is required for the intended single-device personal-use setup.

## Current limitations
- Current MP4 renderer is a simple animated story-card video; it does not yet mix narration/music into the MP4 or create production-grade character animation.
- Voice playback is available on-device, but exportable narration tracks and audio/video mixing remain to be implemented.
- YouTube publishing log is manual until a compliant creator-facing OAuth upload integration is configured.
- The app does not yet fetch live channel analytics or live trends.
- JSON backup does not include rendered MP4 files or the Gemini key; the key stays encrypted in Android Keystore and survives normal in-place app updates.
- Trend cards are starter ideas until the YouTube Data API is connected.
- Analytics are not yet connected.

## Build
Run **Build SAFWAN KIDS APK** in GitHub Actions (or push to `main`). The workflow uploads the `SAFWAN-KIDS-APK` artifact.


## Current build
- Version 1.3.3 (versionCode 7).
- Script IDs are stable and are migrated into local storage; publishing plans are included in JSON backup/restore.
- Gemini API key is encrypted at rest with Android Keystore and sent in the API request header.
- Publishing plans require an explicit Made for Kids / Not Made for Kids audience declaration. This does not upload the video or set the audience on YouTube.
