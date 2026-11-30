# Summary of Changes

## 1. Picture-in-Picture (PiP) & Mini-Player

* **Audio PiP & Recents Privacy:** Improved Picture-in-Picture mode to support audio-only playback (displaying centered cover art) and prevented stale full-screen video frames from appearing in Android's Recent Apps view.
* **Persistent Mini-Player:** Added a mini-player bar above the bottom navigation whenever background audio is active, featuring a scrubbable progress bar, timestamps, playback controls, a close button, and tap-to-expand support.
* **Smart Play Button Positioning:** Detail screen Play buttons automatically shift upward when the mini-player is visible so controls never overlap.

## 2. Dedicated Audio Player & Album Artwork

* **Full-Screen Music Player:** Added a dedicated portrait interface for audio files with a blurred album-art backdrop, square cover art, playback speed presets (`0.25x`–`8.0x`), a queue sheet, and full transport controls (shuffle, repeat, previous/next).
* **Synced & Unsynced Lyrics:** Added support for reading embedded lyrics (including LRC timestamps) so you can switch between cover art and auto-scrolling, tap-to-seek lyrics.
* **Cover Art Thumbnails:** Audio files now display embedded album artwork in the media picker and playlist screens, falling back to a music note icon when none is present.

## 3. Local Audio Scanning & Folder Whitelist

* **Audio Library Support:** Extended local media scanning to index music and audio files alongside videos.
* **Folder Whitelist & Audio Toggle:** Added a folder filter dialog in the toolbar so you can choose specific directories to include and toggle audio file scanning on or off at any time.
* **Updated Permissions & File Picker:** Updated storage permissions on Android 13+ to support both video and audio access, and updated the system file picker to accept all media types.

## 4. Expanded Media Info & Copyable Metadata

* **Resizable In-Player Info Panel:** Added an Info button to the player's top bar that opens a resizable side panel (in landscape) or bottom sheet (in portrait) while shifting the video frame so content stays unobstructed.
* **Deeper File Inspection & One-Tap Copy:** Added missing audio bitrate estimation, container tag and embedded lyrics inspection, and one-tap copy buttons across both the in-player info panel and the media picker's info dialog.

## 5. Custom Accent Colors & Subtitle Settings

* **Custom Theme Color Picker:** Added a custom accent color picker in Appearance settings with 10 preset swatches, hex code input, and Hue/Saturation/Brightness sliders.
* **Explicit "None" Subtitle Option:** Separated "Default" from "None" in preferred subtitle language settings so subtitles can be disabled by default.