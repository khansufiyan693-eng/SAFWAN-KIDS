# Ready Video Library and Publishing Plan

## Product structure

The in-app finished-video library has four permanent collections:

1. Short Videos
2. Long Videos
3. Counting 1–1000, split into 100 parts of ten numbers each (1–10 through 991–1000). The 100 parts rotate through varied child-safe visual stages such as a garden, mountain valley, colourful train, flower meadow, ocean learning deck, space classroom, rainbow bridge, number town, waterfall garden, and festival stage.
4. Original Islamic Stories, published as multi-part episodes with verified religious wording and respectful presentation.

The library must not impose a 100-video total cap. It should be able to page/stream large catalogues and load video assets on demand. Never show a placeholder as a finished video. The current Android project has no packaged finished-video assets yet; the UI therefore displays a truthful empty state until actual MP4 assets and metadata are added.

## Ready video record

Each catalogue item should eventually include:
- Stable unique video ID and collection/part/episode number
- MP4 asset URI or remote asset reference, file size, duration, resolution, aspect ratio
- Original title, language, short and long description, hashtags, thumbnail asset
- Audience declaration (Made for Kids must be explicitly confirmed by the channel owner per destination)
- Copyright/licence provenance for visuals, voices, music and sound effects
- Content QA status, upload eligibility and version

Video files must be validated before they become Ready: playable MP4, audio/video tracks present, duration and dimensions valid, thumbnail present, and metadata complete.

## Next → Finish publishing flow

1. Select a ready video and destination platforms.
2. The app prepares platform-specific title/caption, description, hashtags, thumbnail and aspect ratio from approved catalogue metadata. User should only need Next and Finish, except required legal/platform declarations and first-time account authorization.
3. Preview the final platform package and confirm publishing. No silent publication and no fabricated success state.
4. Upload independently to each selected platform; retain per-platform job IDs, remote media IDs, URLs, timestamps, privacy/audience settings, and errors.
5. Retry only failed destinations. Never duplicate an already successful destination upload.
6. Once all selected destinations have succeeded, remove the item from Ready and move it into Uploaded Videos. If some destinations fail, show Partial Upload and keep retry available; do not lose the source item.
7. Keep a permanent Upload History and a separate Uploaded Videos library. Store idempotency keys to prevent accidental duplicate uploads.

## Platform integrations and security

Direct publishing requires OAuth authorization and platform-specific official APIs:
- YouTube Data API video upload, including explicit Made for Kids declaration and privacy selection.
- Facebook Pages video/Reels publishing through Meta Graph API with Page authorization.
- Instagram publishing for eligible Professional accounts through Meta's publishing API; personal accounts and unsupported media types cannot be promised direct publishing.

OAuth client secrets and refresh tokens must not be embedded in the APK or exposed to WebView JavaScript. Use a secured backend/token broker, encrypted token storage, least-privilege scopes, refresh/revocation handling, and clear connection status. Do not claim a platform is connected until the authorization callback and a safe account read succeed. Respect API quotas, file-size/duration/aspect-ratio limits, music rights, child-safety rules and platform policy. A platform may require a separate confirmation or declaration; do not bypass it.

## Current implementation boundary

The current app already has local scripts, an upload history record, video rendering, Gallery export/share, and a draft publishing queue. It does not yet have a completed-video asset catalogue or working YouTube/Facebook/Instagram OAuth upload APIs. The first code change adds the four-collection library screen, counting-part structure, local catalogue persistence, and inclusion of catalogue records in encrypted backup/restore. It does not create actual finished MP4 stories or perform social-platform uploads.


## Production priority and distinct formats (31 December 2026)

- Phase 1 is long-form production: target 1,000 original long videos TOTAL across the three collections before starting short-video production. This is not 1,000 per category.
- Long Videos are split into three distinct collections: Stories, Nazms (children's poems), and Naats; the Script Studio offers explicit Children's Story, Children's Nazm and Children's Naat formats. Do not collapse these into one mixed category.
- Long story episodes target 2–3 minutes each, with a complete beginning, middle and satisfying ending. Keep the children visibly acting, laughing, playing and speaking their own dialogue.
- Nazms use original rhythmic poetry, music and visual staging designed for that format. Naats use respectful devotional presentation and verified religious wording; never invent sacred text or claim unverified recitation is accurate.
- Shorts are a later, separate production phase. A Short must not be a clipped, cropped, summarized, sped-up or shortened version of any Long Video. It must have its own original premise, hook, scene sequence, dialogue, visual rhythm, framing and ending.
- Current app UI now expresses this order and the three long-video collections. The target is a production goal, not a claim that 1,000 finished video files exist. Only validated MP4 assets count as finished videos.
- HD realistic-feeling 3D remains a quality target. Do not describe the existing procedural low-poly renderer as photorealistic or professionally rigged; verify real rendered samples before claiming that quality has been achieved.


- Next application package version is prepared as SAFWAN KIDS 1.4.15 (versionCode 29); a signed release still requires the configured signing secrets and successful release job.
