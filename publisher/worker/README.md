SAFWAN KIDS Publisher Worker

Cloudflare Worker backend for owner-authorized direct publishing of SAFWAN KIDS MP4 videos to YouTube, Facebook Reels and Instagram Reels. The Android app now contains the native upload bridge and social-connect UI; real publishing remains unavailable until this Worker is deployed and provider accounts are authorized.

## Cloudflare resources

1. Create a Cloudflare D1 database named `safwan-kids-publisher`.
2. Create an R2 bucket named `safwan-kids-media`.
3. Enable public delivery for that R2 bucket using a Cloudflare R2 custom domain. Use the resulting HTTPS base URL as `PUBLIC_MEDIA_BASE_URL`. Instagram must be able to fetch the uploaded MP4 from this public URL.
4. In the repository's GitHub Actions secrets, add all secrets listed below. Then run **Actions → Deploy SAFWAN KIDS Publisher → Run workflow**.
5. The deploy workflow applies the D1 migration, deploys the Worker and installs the encrypted Worker secrets.

Required GitHub Actions secrets:

- `CLOUDFLARE_API_TOKEN`: token with Workers Scripts edit, D1 edit and R2 access for this account.
- `CLOUDFLARE_ACCOUNT_ID`: Cloudflare account ID.
- `D1_DATABASE_ID`: ID of the D1 database created above.
- `WORKER_URL`: full HTTPS Worker origin, e.g. `https://safwan-kids-publisher.<your-subdomain>.workers.dev`.
- `PUBLIC_MEDIA_BASE_URL`: full HTTPS public R2 custom-domain origin, without a trailing slash.
- `TOKEN_ENCRYPTION_KEY`: base64url-encoded 32 random bytes.
- `STATE_SIGNING_KEY`: long random secret used to sign OAuth state.
- `APP_PAIRING_SECRET`: long random secret entered once in the Android app's Publisher settings.
- `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`: Google OAuth web-client credentials.
- `META_APP_ID`, `META_APP_SECRET`: Meta developer app credentials.

Do not commit secrets to source control. The Android app stores the Worker URL and pairing secret in private app preferences.

## Provider setup

**YouTube:** Enable YouTube Data API v3 in Google Cloud. Create a Web application OAuth client. Add the exact redirect URI `https://YOUR-WORKER-HOST/oauth/callback`. Request the `youtube.upload` scope. Google may require OAuth consent-screen verification or test-user enrollment. Uploads default to private and are marked made-for-kids.

**Facebook and Instagram:** Configure a Meta app with Facebook Login and the required Pages/Instagram publishing products and permissions. Add the same Worker callback URI to the Meta OAuth redirect allow-list. The Facebook account must manage a Page; the Instagram account must be a linked Professional account. The current OAuth implementation selects the first Page returned by Meta; a multi-Page picker is not implemented. Meta app review/business verification may be required before public users can authorize.

## Android app use

Open Upload → enter `WORKER_URL` and `APP_PAIRING_SECRET` → Save → connect each provider → finish the provider consent screen in the browser → return to SAFWAN KIDS and tap Check connection. Generate an MP4, then choose YouTube, Facebook or Instagram. The app records a post only after the Worker returns a confirmed remote post ID and URL. Upload history is local to the app.

## API

- `GET /health`
- `POST /oauth/start` with JSON `{"platform":"youtube|facebook|instagram"}` and Bearer pairing secret
- `GET /oauth/callback`
- `GET /api/status`
- `POST /api/publish?platform=youtube|facebook|instagram&title=...&description=...` with a raw `video/mp4` request body and `X-Video-Size` header (maximum 500 MB). The Android app streams the file directly; the Worker streams it into R2 without multipart buffering.
- `GET /api/history`

OAuth tokens are encrypted at rest with AES-GCM. YouTube uploads are private by default. Meta endpoints publish Reels. Instagram publishing requires public R2 media delivery. Do not claim an upload succeeded unless the provider returns a successful remote ID.
