# SAFWAN KIDS Publisher Worker

Cloudflare Worker backend for owner-authorized publishing of SAFWAN KIDS MP4 videos to YouTube, Facebook Reels and Instagram Reels. Media files are stored in the public Supabase Storage bucket; Cloudflare D1 continues to store publishing history and encrypted OAuth tokens.

## Storage setup

1. Create a Supabase project on the Free plan.
2. Create a bucket named `safwan-kids-media` and enable **Public bucket**.
3. Keep the bucket file-size limit at 50 MB. The Android app and Worker enforce a 50 MB maximum.
4. Keep the Supabase legacy **service_role JWT key private**. Add it only as a GitHub Actions secret; never put it in the Android app or source code.
5. Keep the existing Cloudflare D1 database named `safwan-kids-publisher`.

## GitHub Actions secrets

Add these in repository Settings → Secrets and variables → Actions:

- `CLOUDFLARE_API_TOKEN`: Workers Scripts edit and D1 edit permissions (R2 access is no longer needed).
- `CLOUDFLARE_ACCOUNT_ID`
- `D1_DATABASE_ID`
- `WORKER_URL`: full HTTPS Worker origin.
- `SUPABASE_URL`: project URL.
- `SUPABASE_SERVICE_ROLE_KEY`: Supabase legacy service_role JWT key; server-side only. Do not use the publishable/anon key.
- `TOKEN_ENCRYPTION_KEY`: base64url-encoded 32 random bytes.
- `STATE_SIGNING_KEY`: long random secret used to sign OAuth state.
- `APP_PAIRING_SECRET`: long random secret entered once in the Android app's Publisher settings.
- `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`: Google OAuth web-client credentials.
- `META_APP_ID`, `META_APP_SECRET`: Meta developer app credentials.

Do not commit secrets to source control. The Android app stores only the Worker URL and pairing secret in private app preferences. Supabase credentials stay inside the Worker.

## Deploy

Run **Actions → Deploy SAFWAN KIDS Publisher → Run workflow**. The workflow checks TypeScript, applies the D1 migration, deploys the Worker, and installs the Worker secrets.

## Provider setup

**YouTube:** Enable YouTube Data API v3 in Google Cloud. Create a Web application OAuth client. Add the exact redirect URI `https://YOUR-WORKER-HOST/oauth/callback`. Request the `youtube.upload` scope. Uploads default to private and are marked made-for-kids.

**Facebook and Instagram:** Configure a Meta app with Facebook Login and the required Pages/Instagram publishing products and permissions. Add the same Worker callback URI to the Meta OAuth redirect allow-list. The Facebook account must manage a Page; the Instagram account must be a linked Professional account. Meta app review/business verification may be required.

## Android app use

Open Upload → enter `WORKER_URL` and `APP_PAIRING_SECRET` → Save → connect each provider → finish provider consent in the browser → return to SAFWAN KIDS and tap Check connection. Generate an MP4 of at most 50 MB, then choose YouTube, Facebook or Instagram. The app records a post only after the provider returns a successful remote post ID.

## API

- `GET /health`
- `POST /oauth/start` with JSON `{"platform":"youtube|facebook|instagram"}` and Bearer pairing secret
- `GET /oauth/callback`
- `GET /api/status`
- `POST /api/publish?platform=youtube|facebook|instagram&title=...&description=...` with raw `video/mp4` body and `X-Video-Size` header (maximum 50 MB)
- `GET /api/history`

The Worker streams uploads into Supabase Storage, uses the public object URL for Instagram processing, and reads the stored object for YouTube/Facebook transfers. OAuth tokens are encrypted at rest with AES-GCM. YouTube uploads are private by default. Never report a publish as successful unless the provider returns a confirmed remote ID.
