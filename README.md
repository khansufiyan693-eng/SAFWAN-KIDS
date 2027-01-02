# SAFWAN KIDS

Urdu-first Android storytelling and cartoon-video studio.

## Current Android features

- Urdu, English and Hindi interface options.
- Gemini story/script generation using the owner's API key stored in Android private preferences.
- Story format selection for Long Video or Short Video; Short Video is vertical (9:16) and limited to 30–60 seconds.
- Story JSON carries generated cast, visual scene descriptions and per-scene character lists into the native renderer.
- Script/novel library with local persistence and JSON backup/restore.
- Reference-image selection and multimodal story prompting; the selected image guides story generation.
- Silent MP4 encoding through Android MediaCodec + EGL input surface, with output verification before the video is copied into Movies/SAFWAN KIDS.
- A separate audio-edit action opens the device audio picker and combines a selected soundtrack with an existing video. Audio is not synthesized or embedded during video rendering.
- Generated silent video and the separately edited audio/video output are saved to the Android Gallery.

## Video renderer limitations

The native renderer is a procedural OpenGL ES 2.0 renderer, not a generative AI video model. It uses generated scene descriptions and cast names to select simple environment elements and characters. It does not yet create cinematic generative footage, individually authored detailed 3D character models, accurate scene-specific acting, or animate an uploaded reference photo into the MP4. The app must not describe this renderer as production-quality generative AI animation.

## Audio workflow

Video rendering is silent by design. Create or import the desired audio separately, then use the audio-edit action to add, synchronize and combine that audio with the silent MP4. The app must not automatically substitute Android TTS or another generated voice/song for an approved user soundtrack.

## Golo story project

The approved SAFWAN KIDS project is **“گولو ہاتھی اور مددگار دوست”**. Golo is a blue elephant with pink ears and a yellow scarf. The story shows him helping a lost baby elephant, sharing bananas with a hungry monkey, rescuing a rabbit from mud, rebuilding a broken wooden bridge with his friends, reuniting the baby elephant with its mother and celebrating the value of helping others.

The approved final soundtrack is Suno track 1:
https://suno.com/song/feb53824-eb2d-41a6-8a59-29cce76320e0

Do not replace this approved track with Android TTS, a second voice or a newly generated song. The original Suno audio could not be imported into the current rendering workspace because its CDN download returned HTTP 403; the video is therefore kept as a silent MP4 until the approved audio file can be imported through the audio editor.

## Publisher backend

The Cloudflare Worker supports YouTube, Facebook Reels and Instagram Reels when the required provider credentials, Supabase storage and Cloudflare D1 resources are configured.

- The shared pairing secret is used only to pair a new app installation.
- Each installation receives a random private client token. Connected OAuth accounts and publish history are scoped to that client ID, so separate installations do not share account connections or history.
- OAuth state is signed, expires, is bound to the paired client and is atomically consumed once.
- OAuth tokens are encrypted at rest using AES-GCM.
- The app sends the per-installation token for status, history, OAuth start and publishing requests.
- YouTube uploads default to private and are marked made-for-kids.
- Uploads are limited to 50 MB by the current Supabase storage configuration and Worker validation.

Existing accounts stored in the old global publisher tables are not automatically copied to a new installation. Each installation must connect its own provider accounts after the per-installation migration is deployed.

Publishing still requires valid Google/Meta credentials, a deployed Worker, applied D1 migrations and configured Supabase secrets. Do not show a publish as successful unless the provider returns a remote post ID.

## Build and verification

GitHub Actions builds a debug APK, type-checks the publisher Worker, checks embedded JavaScript syntax and verifies the APK archive. The Android Emulator instrumentation test exercises story-aware silent MP4 export, Gallery saving and the absence of audio tracks. A successful build alone does not prove that every phone's hardware encoder behaves identically.
