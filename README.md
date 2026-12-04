# Mplayer

A lightweight, responsive browser-based video player with a dark navy interface and cyan accents.

## Run it

Open [Mplayer](https://aasimabdul.github.io/Mplayer/) if GitHub Pages is enabled, or download/clone this repository and open `index.html` in a modern browser. No build step or dependencies are required.

## Features

- Open local video files using the file picker or drag and drop
- Play/pause, seek, jump back/forward 10 seconds
- Volume and mute controls
- Playback speed from 0.5× to 2×
- Fullscreen playback
- Load external subtitle files supported by the browser's text-track implementation
- Responsive layout for desktop and mobile
- Local playback: files are opened in the browser and are not uploaded to a server
- Keyboard shortcuts: Space (play/pause), ← / → (seek), F (fullscreen), M (mute)

## Format notes

Playback is provided by the browser's native HTML video engine. MP4/H.264 and WebM are commonly supported, depending on the browser and device. Container names alone do not guarantee codec support: MKV, AVI, and some audio/video codecs may not play in every browser. Subtitle support depends on browser track support; WebVTT is the most reliable format.

## Privacy

Mplayer does not upload selected videos or subtitles. Object URLs are used locally in the browser and released when the page is closed.

## License

MIT
