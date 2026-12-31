# SAFWAN KIDS — Video-only app specification

## Home screen
Show exactly five category options:
- Long Videos
- Short Videos
- Nazms
- Naats
- Moral Drama Stories

No other home-screen cards, bottom navigation, studio, story/script generator, learning/counting section, novel section, settings dashboard, analytics, publishing workflow, upload log, or unrelated tools.

## Category screens
Each category contains only its own finished videos. Every video entry opens a direct in-app MP4 player. Do not show text-only stories, demo clips, placeholders, or repeated content as finished videos.

## Library target and separation
Target at least 1,000 distinct finished videos in each category (5,000 minimum overall). No MP4 may be registered in more than one category. Short Videos must be original short-form productions, not crops, recaps, sped-up edits, or shortened versions of Long Videos.

## Moral Drama Stories
Create original, engaging, family-friendly dramatic stories with emotional stakes and age-appropriate twists, followed by a clear positive lesson. Suitable themes include honesty, kindness, friendship, helping others, courage, patience, and respect for parents. Content must remain modest and child-safe: no nudity, sexual content, indecent clothing, graphic violence, or animal characters.

## Character and language rules
The four recurring characters are Hania, Ammar Khan, Safwan and Zaidan. Keep their names and identities consistent. Stories use native-script Urdu or Hindi dialogue, not Roman script. Preserve respectful and verified wording for religious content.

## Video asset locations
- Long Videos: `app/src/main/assets/videos/long/`
- Short Videos: `app/src/main/assets/videos/short/`
- Nazms: `app/src/main/assets/videos/nazm/`
- Naats: `app/src/main/assets/videos/naat/`
- Moral Drama Stories: `app/src/main/assets/videos/moral/`

Register each real MP4 in `VIDEO_LIBRARY` in `app/src/main/assets/index.html`. Validate playback on an Android device before calling an item ready.

## Honest status
The five-category video-only app shell is implemented. There are currently zero MP4 assets in the repository, so the video library is not populated yet. Do not claim the 5,000-video target is achieved until distinct files exist and have been checked.

Current target version: 1.5.0 (versionCode 30).
