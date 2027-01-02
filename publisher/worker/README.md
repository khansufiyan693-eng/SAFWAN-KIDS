# SAFWAN KIDS Publisher Worker

Cloudflare Worker backend for publishing SAFWAN KIDS MP4 videos to YouTube, Facebook Reels and Instagram Reels. Media files are stored in the configured Supabase Storage bucket; Cloudflare D1 stores encrypted OAuth tokens, per-installation connections and per-installation publishing history.

## Installation isolation and authentication

1. The owner configures one strong `APP_PAIRING_SECRET` on the Worker and shares it only with intended testers.
2. Each app installation creates a random local client ID and calls `POST /api/pair` with the pairing secret.
3. The Worker returns a cryptographically random client token. The app stores it in private Android preferences.
4. All normal API calls use that private client token; the shared pairing secret is not sent for status, OAuth start, history or publishing after pairing.
5. Connected social accounts and publish history are keyed by the installation's client ID. Separate phones/app installations therefore do not share connected accounts or publishing records.
6. OAuth state is HMAC-signed, bound to the paired client ID and platform, expires after ten minutes and is stored as a one-time nonce. Replayed or expired callbacks are rejected.

This is per-installation isolation, not a full user-account system. Reinstalling the app creates a new installation identity. The app must pair again and reconnect its own social accounts.

The previous global `connected_accounts` and `publish_history` tables are retained for migration safety but are no longer used by the API. Existing global connections are intentionally not copied into every installation; each installation must connect its own accounts after migration.

## Storage setup

1. Create a Supabase project on the Free plan.
2. Create a bucket named `safwan-kids-media` and enable **Public bucket** for Instagram's remote video processing.
3. Keep the bucket file-size limit at 50 MB. The Android app and Worker enforce a 50 MB maximum.
4. Keep the Supabase legacy `service_role` JWT key private. Add it only as a GitHub Actions secret; never put it in the Android app or source code.
5. Keep the existing Cloudflare D1 database named `safwan-kids-publisher`.

## GitHub Actions secrets

Add these in repository Settings → Secrets and variables → Actions:

- `CLOUDFLARE_API_TOKEN`: Workers Scripts edit and D1 edit permissions.
- `CLOUDFLARE_ACCOUNT_ID`
- `D1_DATABASE_ID`
- `WORKER_URL`: full HTTPS Worker origin.
- `SUPABASE_URL`: project URL.
- `SUPABASE_SERVICE_ROLE_KEY`: Supabase legacy service_role JWT key; server-side only.
- `TOKEN_ENCRYPTION_KEY`: base64url-encoded 32 random bytes.
- `STATE_SIGNING_KEY`: long random secret used to sign OAuth state and hash client tokens.
- `APP_PAIRING_SECRET`: strong random secret used only for first-time app-installation pairing.
- `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`: Google OAuth web-client credentials.
- `META_APP_ID`, `META_APP_SECRET`: Meta developer app credentials.

Do not commit secrets to source control. The Android app stores the Worker URL, pairing secret (for pairing/re-pairing) and its private client token in private app preferences. Supabase credentials and OAuth client secrets stay inside the Worker.

## Deploy

Run **Actions → Deploy SAFWAN KIDS Publisher → Run workflow**. The workflow checks TypeScript, applies all D1 migrations (including the per-installation tables), deploys the Worker, and installs the Worker secrets.

## Provider setup

**YouTube:** Enable YouTube Data API v3 in Google Cloud. Create a Web application OAuth client. Add the exact redirect URI `https://YOUR-WORKER-HOST/oauth/callback`. Request the `youtube.upload` scope. Uploads default to private and are marked made-for-kids.

**Facebook and Instagram:** Configure a Meta app with Facebook Login and the required Pages/Instagram publishing products and permissions. Add the same Worker callback URI to the Meta OAuth redirect allow-list. The Facebook account must manage a Page; the Instagram account must be a linked Professional account. Meta app review/business verification may be required.

## Android app use

Open Upload → enter `WORKER_URL` and `APP_PAIRING_SECRET` → Save → connect each provider → finish provider consent in the browser → return to SAFWAN KIDS and tap Check connection. The first API call pairs that installation automatically and saves its private client token. Generate an MP4 of at most 50 MB, then choose YouTube, Facebook or Instagram. The app records a post only after the provider returns a confirmed remote post ID.

## API

- `GET /health`
- `POST /api/pair` with Bearer pairing secret and JSON `{"client_id":"<installation UUID>"}`
- `POST /oauth/start` with Bearer per-installation client token and JSON `{"platform":"youtube|facebook|instagram"}`
- `GET /oauth/callback` (signed, expiring, one-time state)
- `GET /api/status` (per-installation)
- `POST /api/publish?platform=youtube|facebook|instagram&title=...&description=...` with per-installation Bearer token, raw `video/mp4` body and `X-Video-Size` header (maximum 50 MB)
- `GET /api/history` (per-installation)

The Worker streams uploads into Supabase Storage, uses the public object URL for Instagram processing, and reads the stored object for YouTube/Facebook transfers. OAuth tokens are encrypted at rest with AES-GCM. YouTube uploads are private by default. Never report a publish as successful unless the provider returns a confirmed remote ID.
