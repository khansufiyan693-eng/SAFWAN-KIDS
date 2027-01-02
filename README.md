# SAFWAN KIDS

Urdu-first Android storytelling and cartoon-video studio.

## Current Android features

- Urdu, English and Hindi interface options.
- Gemini story/script generation using the owner's API key stored in Android private preferences.
- Story format selection for Long Video or Short Video; Short Video is kept vertical (9:16) and limited to 30–60 seconds.
- Story JSON carries the generated cast, visual scene descriptions, narration and dialogue into the native renderer.
- Script/novel library with local persistence and JSON backup/restore.
- Reference-image selection and multimodal story prompting; the selected image guides story generation.
- MP4 encoding through Android MediaCodec + EGL input surface, with output verification before the video is copied into Movies/SAFWAN KIDS.
- On-device narration synthesis. The app selects distinct installed offline TTS voices for speakers when the phone has compatible voices; actual language and voice availability depends on the device. No cloud TTS is called implicitly.
- Narration audio is encoded to AAC and muxed into the MP4. Audio samples are trimmed to the rendered video duration.
- Generated video is saved to the Android Gallery.

## Video renderer limitations

The native renderer is still a procedural OpenGL ES 2.0 renderer, not a generative AI video model. It now uses the generated scene descriptions to choose simple environment elements and only displays characters named for each scene, but its characters are generic procedural 3D figures. It does not yet create faithful, individually designed character models, cinematic acting, accurate scene-specific props, lip-sync, or animate an uploaded reference photo into the video. The app must not describe this renderer as production-quality generative AI animation.

The local voice path uses the phone's installed offline TTS voices. Different voices are selected only when the device actually provides suitable offline voices; otherwise the device may reuse its default voice. Voice quality, supported languages and pronunciation are device-dependent. The optional Cloud TTS implementation is not called by the normal no-billing video workflow.

## Publisher backend

The Cloudflare Worker supports YouTube, Facebook Reels and Instagram Reels when the required provider credentials, Supabase storage and Cloudflare D1 resources are configured.

- The shared pairing secret is used only to pair a new app installation.
- Each installation receives a random private client token. Connected OAuth accounts and publish history are scoped to that client ID, so separate installations do not share account connections or history.
- OAuth state is signed, expires, is bound to the paired client, and is accepted only once.
- OAuth tokens are encrypted at rest using AES-GCM.
- The app sends the per-installation token for status, history, OAuth start and publishing requests.
- YouTube uploads default to private and are marked made-for-kids.
- Uploads are limited to 50 MB by the current Supabase storage configuration and Worker validation.

Existing accounts stored in the old global publisher tables are not automatically copied to a new installation, because doing so would expose one installation's social accounts to every other tester. Each installation must connect its own provider accounts after the per-installation migration is deployed.

Publishing still requires valid Google/Meta credentials, a deployed Worker, applied D1 migrations and configured Supabase secrets. Do not show a publish as successful unless the provider returns a remote post ID.

## Build and verification

GitHub Actions builds a debug APK, type-checks the publisher Worker, checks embedded JavaScript syntax and verifies the APK archive. The Android Emulator instrumentation test exercises story-aware MP4 export, Gallery saving and audio/video tracks. A successful build alone does not prove that every phone's local TTS voice data or hardware encoder behaves identically.
