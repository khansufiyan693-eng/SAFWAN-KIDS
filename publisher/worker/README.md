SAFWAN KIDS Publisher Worker

Cloudflare Worker backend source for owner-authorized publishing to YouTube, Facebook Reels and Instagram Reels.

Setup: create Worker, D1 database and R2 bucket; apply migrations/0001_init.sql; configure an R2 public custom domain; set APP_ORIGIN and PUBLIC_MEDIA_BASE_URL; add secrets TOKEN_ENCRYPTION_KEY (32 random bytes encoded base64url), STATE_SIGNING_KEY, APP_PAIRING_SECRET, GOOGLE_CLIENT_ID, GOOGLE_CLIENT_SECRET, META_APP_ID and META_APP_SECRET. Configure provider redirect URI as https://YOUR-WORKER/oauth/callback.

Google requires YouTube Data API v3 and youtube.upload scope. Meta requires app review/permissions, a Facebook Page, and linked Instagram Professional account. Meta OAuth connects the first available Page; multi-page selection is not implemented yet.

Endpoints: GET /health; POST /oauth/start with JSON platform and bearer pairing secret; GET /oauth/callback; GET /api/status; POST /api/publish?platform=youtube|facebook|instagram with multipart video (MP4, max 500MB), title and description; GET /api/history.

Tokens are encrypted at rest using AES-GCM. YouTube visibility defaults to private and made-for-kids is true. Meta endpoints publish Reels. Android app integration and Cloudflare deployment are separate next steps: this source is not live until Cloudflare resources, secrets, provider OAuth settings and deployment are configured. Do not commit secrets.
