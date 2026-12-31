# SAFWAN KIDS

A personal-use Android storytelling and cartoon video studio for one owner on one device. No app account or Firebase login is required.

## Included
- Urdu-first interface with English, Hindi and Urdu options
- Optional Gemini AI story/script generation (requires the user's own API key and remains subject to Google's free-tier quotas and limits)
- Local script library and YouTube publishing log with duplicate Video ID checks, published status, video ID, link and date
- On-device text-to-speech playback
- On-device MP4 renderer with animated backgrounds, scene landmarks and four cartoon-style characters
- Long-video render choices: approximately 3 minutes or 10 minutes; Shorts remain script-based
- MP4 output saved to the phone's Movies/SAFWAN KIDS gallery folder
- Personal JSON backup and restore for saved scripts and publishing records using Android file picker
- GitHub Actions debug APK build with JavaScript syntax and APK archive checks

## Zero-cloud-cost video path
The MP4 renderer runs on the Android phone and does not call a paid video-generation API. It can create long, stylized 2D cartoon/story animation from a script. Rendering takes approximately the selected video duration and uses phone battery, storage and processing power. It does not require video credits.

## Important limitations
- This is a locally rendered 2D cartoon-style animation, not a generative 3D film model. It does not yet provide realistic 3D character acting, consistent cinematic character animation, or lip-synced dialogue.
- On-device voice playback is available, but narration/music are not yet mixed into the exported MP4.
- Gemini AI story generation is online and requires a valid API key; free-tier availability and quotas are controlled by Google. The video renderer itself is offline.
- YouTube publishing log is manual until OAuth upload integration is added.
- Trend cards are starter ideas until the YouTube Data API is connected.
- Analytics are not yet connected.

## Build
Run **Build SAFWAN KIDS APK** in GitHub Actions. The workflow uploads the `SAFWAN-KIDS-APK` artifact.
