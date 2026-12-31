# SAFWAN KIDS — Video Library

SAFWAN KIDS is being simplified into a video-only Android app.

## The only four sections
1. Long Videos
2. Short Videos
3. Nazms
4. Naats

The home screen contains only these four category buttons. Opening a category shows its finished MP4 videos with an in-app video player. Story generation, script studio, novels, counting lessons, publishing dashboards, upload forms, analytics panels, and other studio screens have been removed from the app interface and the unused native generation modules have been removed.

## Adding finished videos
Place finished MP4 files in the matching folder under:

- `app/src/main/assets/videos/long/`
- `app/src/main/assets/videos/short/`
- `app/src/main/assets/videos/nazm/`
- `app/src/main/assets/videos/naat/`

Then add each file to the `VIDEO_LIBRARY` array in `app/src/main/assets/index.html`, using its category key (`long`, `short`, `nazm`, or `naat`), title, and relative asset path.

Example:
```js
{ category: "long", title: "Example title", src: "videos/long/example.mp4" }
```

Only real completed MP4 files should be registered. Empty categories display an honest empty state; no placeholder is represented as a finished video.

## Current asset status
The repository currently contains **zero MP4 video assets**. The four-section video-only app shell is implemented, but actual videos still need to be produced and added before the categories can show playable content.

## Build
GitHub Actions builds the Android APK. Current target version: **1.5.0**, versionCode **30**.
