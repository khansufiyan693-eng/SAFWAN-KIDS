# SAFWAN KIDS

SAFWAN KIDS is an Android children's storytelling studio prototype.

## Included
- Android app shell (package: `com.safwankids.studio`)
- Urdu-first home screen and sections for Islamic stories, learning, adventure, bedtime and ideas
- Script drafting for long-video and Shorts story outlines featuring Hania, Ammar Khan, Safwan and Zaidan
- Local script library
- YouTube publishing log with duplicate Video ID checks
- GitHub Actions workflow for debug APK builds

## Not yet included
This first implementation does **not** render finished animated MP4 videos, generate voice audio, fetch live YouTube trends, upload videos automatically, or read channel analytics. Those need a rendering service and authorized YouTube Data API OAuth connection. The publishing log is local-only and is not an upload mechanism.

## Build
Run **Build SAFWAN KIDS APK** in GitHub Actions (or push to `main`). The resulting APK is uploaded as the `SAFWAN-KIDS-APK` artifact.
