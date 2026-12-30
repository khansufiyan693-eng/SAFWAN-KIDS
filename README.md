# SAFWAN KIDS

A personal-use Android storytelling and cartoon video studio for one owner on one device. No app account or Firebase login is required.

## Included
- English app interface with separate Urdu and Hindi story-language selection
- Urdu/Hindi-only story templates plus Gemini AI story generation for Long Video and Shorts featuring Hania, Ammar Khan, Safwan and Zaidan; generated story language is validated and retried if the script is wrong
- Local script library and YouTube publishing log with duplicate Video ID checks, published status, video ID, link and date
- On-device Urdu/Hindi text-to-speech playback and MP4 narration synthesis
- MP4 audio track with synthesized narration plus a procedurally generated original background melody
- Action-first AI story prompts with scene actions, speaker-labelled dialogue, camera cues and sound/music cues
- Script saving now verifies the local save and reports storage errors
- Native OpenGL ES 2.0 off-screen 3D renderer with depth-tested procedural character meshes, animated limbs/faces, camera movement, trees, clouds and a school bus; 3D frames are encoded to H.264 MP4 with narration and music
- MP4 output saved to the phone's Movies/SAFWAN KIDS gallery folder
- Password-encrypted AES-256-GCM backup and restore for scripts, serialized novels, upload history, publishing plans, generated MP4 files and Gemini API key; backup can be saved to local storage or a cloud-drive document provider
- GitHub Actions debug APK build with JavaScript syntax and APK archive checks

## External setup needed later
- Gemini API key: AI-generated original scripts and scene planning
- YouTube Data API key: current YouTube topic/trend research
- YouTube OAuth app registration, verified redirect URI and channel authorization are still required before a creator-facing upload integration can be implemented
- No Firebase or multi-user login is required for the intended single-device personal-use setup.

## Current limitations
- The current 3D characters are stylized procedural low-poly figures built from 3D meshes, not detailed custom sculpted/rigged character assets. Facial mouth movement is a simple animation and is not yet synchronized phoneme-by-phoneme to narration; scene action variety, detailed environments, shadows and cinematic effects still need expansion.
- MP4 narration and a procedurally generated original melody are mixed into the video. Voice quality and Urdu/Hindi availability depend on the Android text-to-speech engine and installed voice data. The background melody is synthesized in-app, not a professionally recorded soundtrack.
- YouTube publishing log is manual until a compliant creator-facing OAuth upload integration is configured.
- Direct YouTube, Facebook and Instagram OAuth connections and actual uploads are not implemented; the publishing section currently saves plans and requires account-connection work.
- The app does not yet fetch live channel analytics or live trends.
- Secure backup/restore and MP4 creation still need real-device tests on supported Android phones.
- Secure backup requires the same password for restore; losing the password makes the archive unrecoverable. Gemini API key is additionally encrypted inside the backup and re-encrypted with the new phone's Android Keystore on restore.
- Trend cards are starter ideas until the YouTube Data API is connected.

## Build
Run **Build SAFWAN KIDS APK** in GitHub Actions. The workflow uploads `SAFWAN-KIDS-debug-APK` and, on the feature branch, `SAFWAN-KIDS-signed-release-APK`.


## Current build
- Version 1.4.0 (versionCode 14).
- App interface is English; story and narration language can be selected separately as Urdu or Hindi.
- Template stories and AI-generated story titles use the selected story language.
- Script IDs are stable and are migrated into local storage; publishing plans are included in JSON backup/restore.
- Gemini API key is encrypted at rest with Android Keystore and sent in the API request header.
- Publishing plans require an explicit Made for Kids / Not Made for Kids audience declaration. This does not upload the video or set the audience on YouTube.
