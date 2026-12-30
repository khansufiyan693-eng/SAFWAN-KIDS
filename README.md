# SAFWAN KIDS

SAFWAN KIDS is an Android children's storytelling and short-video creator.

## Included
- Urdu-first app interface with English, Hindi and Urdu language selection
- Story outlines for Long Video and Shorts featuring Hania, Ammar Khan, Safwan and Zaidan
- Local script library and duplicate-checking manual YouTube publishing log
- On-device text-to-speech playback
- Native animated MP4 story renderer with moving backgrounds and cartoon-style characters
- MP4 videos saved to the phone's Movies/SAFWAN KIDS gallery folder
- GitHub Actions debug APK build

## Still requires external setup
- The MP4 renderer currently creates a silent animated video; TTS is available as playback inside the app, not yet mixed into the MP4.
- Automatic YouTube upload and channel analytics require a valid YouTube OAuth configuration and user authorization.
- Live YouTube trends require a YouTube Data API key.
- AI-generated full scripts require a Gemini API key.
- Independent tester accounts and cloud-synced script/upload records require the Firebase Android configuration file for this app.
- Publishing records are stored locally and do not verify that a video was actually uploaded.

## Build
Run **Build SAFWAN KIDS APK** in GitHub Actions (or push to `main`). The resulting APK is uploaded as the `SAFWAN-KIDS-APK` artifact.
