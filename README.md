# SAFWAN KIDS

A personal-use Android storytelling and cartoon video studio for one owner on one device. No app account or Firebase login is required.

## Included
- English app interface with separate Urdu and Hindi story-language selection
- Urdu/Hindi-only story templates plus Gemini AI story generation for Long Video and Shorts featuring Hania, Ammar Khan, Safwan and Zaidan; generated story language is validated and retried if the script is wrong
- Local script library and YouTube publishing log with duplicate Video ID checks, published status, video ID, link and date
- On-device text-to-speech playback
- Action-first AI story prompts with scene actions, speaker-labelled dialogue, camera cues and sound/music cues
- Script saving now verifies the local save and reports storage errors
- Native H.264 MP4 renderer using MediaCodec byte-buffer encoding; current artwork remains 2D story-card animation (not production-grade 3D)
- MP4 output saved to the phone's Movies/SAFWAN KIDS gallery folder
- Password-encrypted AES-256-GCM backup and restore for scripts, serialized novels, upload history, publishing plans, generated MP4 files and Gemini API key; backup can be saved to local storage or a cloud-drive document provider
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
- Secure backup requires the same password for restore; losing the password makes the archive unrecoverable. Gemini API key is additionally encrypted inside the backup and re-encrypted with the new phone's Android Keystore on restore.
- Trend cards are starter ideas until the YouTube Data API is connected.
- Analytics are not yet connected.

## Build
Run **Build SAFWAN KIDS APK** in GitHub Actions (or push to `main`). The workflow uploads the `SAFWAN-KIDS-APK` artifact.


## Current build
- Version 1.3.8 (versionCode 12).
- App interface is English; story and narration language can be selected separately as Urdu or Hindi.
- Template stories and AI-generated story titles use the selected story language.
- Script IDs are stable and are migrated into local storage; publishing plans are included in JSON backup/restore.
- Gemini API key is encrypted at rest with Android Keystore and sent in the API request header.
- Publishing plans require an explicit Made for Kids / Not Made for Kids audience declaration. This does not upload the video or set the audience on YouTube.
