# SAFWAN KIDS 1.4.14

- Fixed procedural 3D mesh vertex attribute stride so character and environment geometry is read correctly.
- Added in-app video Download (Save As) and Android Share actions after rendering.
- Kept a separate Gallery content URI for sharing and a private source URI for WebView playback.
- Hardened MP4 encoding by selecting an H.264 encoder that supports the requested dimensions and frame rate.
- Waits for video encoder input buffers and requires a valid end-of-stream frame before finalizing the MP4.

Validation:
- Android debug and signed release builds are checked by GitHub Actions.
- JavaScript syntax and APK archive checks run in CI.
- Physical-device playback, Gallery, Share, and Save As still require testing on an Android phone.
- YouTube OAuth/direct upload is not included in this release.

- Current export resolution remains HD 720p at 15 fps; Full HD 1080p is not claimed or enabled until device encoder stride handling and phone testing are complete.

Release workflow policy: regular branch pushes and pull requests run validation/build checks only. Publishing a new public release requires a version tag (for example, v1.4.15), preventing repeated attempts to overwrite an existing release.
