# SAFWAN KIDS — Video Library

SAFWAN KIDS is a video-only Android app. Its five separate collections are:

1. Long Videos
2. Short Videos
3. Nazms
4. Naats
5. Moral Drama Stories — original, family-friendly dramatic stories with a positive lesson.

The home screen contains only these category buttons. Every category displays only its own finished MP4 videos with an in-app player. No story generator, script studio, novels, counting lessons, publishing dashboard, analytics, or unrelated tools.

## Video targets
The target is at least **1,000 distinct videos per category** (at least 5,000 total). No video may be duplicated or reused across categories. Long Videos and Short Videos must be independently produced works, not crops or shortened versions of each other.

## Character and content rules
Use the four recurring characters consistently: Hania, Ammar Khan, Safwan, and Zaidan. Moral Drama Stories should use engaging dramatic storytelling, emotional but age-appropriate twists, kindness, honesty, friendship, respect for parents, and a clear positive lesson. Keep all content modest and suitable for children. No nudity, sexual content, indecent clothing, graphic violence, or animal characters. Religious content must be respectful and accurately verified.

## Adding finished videos
Place MP4 files in the matching folder:
- `app/src/main/assets/videos/long/`
- `app/src/main/assets/videos/short/`
- `app/src/main/assets/videos/nazm/`
- `app/src/main/assets/videos/naat/`
- `app/src/main/assets/videos/moral/`

Register each finished MP4 in the `VIDEO_LIBRARY` array in `app/src/main/assets/index.html`, using category key `long`, `short`, `nazm`, `naat`, or `moral`, plus title and relative asset path.

Example:
```js
{ category: "moral", title: "A Promise of Honesty", src: "videos/moral/honesty-promise.mp4" }
```

Only real completed MP4 files should be registered. Empty categories show an honest empty state.

## Current asset status
The repository currently contains **zero MP4 video assets**. The five-category app interface is implemented, but actual videos still need to be produced and added. Do not claim any video is present or playable until its MP4 file is packaged and playback is verified.

## Build
Current target app version: **1.5.0**, versionCode **30**.
