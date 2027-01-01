# Publisher integration validation

The Android app includes the native publishing bridge. The Cloudflare Worker is type-checked in the Android CI workflow. Deployment is a separate manual workflow after Cloudflare resources and GitHub Actions secrets are configured.

Runtime type definitions are pinned to the published Cloudflare Workers Types v5 release.
