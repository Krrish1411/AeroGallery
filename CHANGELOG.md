# Changelog

All notable changes to **Aero Gallery** are documented here.

## [1.0.0] — Release Ready (versionCode 10100)

### Shipped Features & Hardening
- **120fps Gallery Engine:** Stateless single-tier `320×320` `ImageDecoder` thumbnail engine with `Semaphore(4)` and non-blocking async WebP writes, velocity-gated sidebar scrubber (`"July 2026"` pill), 1-time library sync bar, `DATE_TAKEN` timeline sorting, `2–5` column pinch-zoom, drag-to-multi-select, sort order toggle, and floating translucent pill dock.
- **Media Viewer & Video Player:** Full inline video controls above filmstrip with `Original / Crop` toggle, double-tap `±10s` seek, original-resolution fullscreen photo viewer (up to `4096px`), HLS (`.m3u8`) & DASH (`.mpd`) support in Link Viewer, audio focus & headphone-unplug pause, brightness restoration on exit, and PiP auto-hide/keep-playing fix.
- **Vault Security & Privacy-Safe Share:** Atomic AEAD manifests with `.bak` recovery, full 256 KB chunk buffering, key-copy isolation, decoy-isolated wipe, persistent PIN lockout backoff, encrypted `.aerovault` backup/restore (excludes device-bound `bio.wrap` & `.tmp`, Zip-Slip/size guards, atomic swap, re-unlock with backup PIN), Vault Settings (`Change PIN`, `Re-enroll Fingerprint`, confirmed `Wipe`), multi-select Vault import with `createDeleteRequest`, `32 MiB / t=3 / p=1` Argon2id, 30s background lock timer, and EXIF stripper preserving Orientation while truncating trailing motion-photo data.
- **Editor, Optimizer & Tools:** Normalized drag-to-blur privacy brush, real aspect-ratio center-crop, discard/custom-label dialogs, EXIF-oriented Batch WebP Optimizer, crash-safe Recycle Bin insert + non-colliding restore, resolution-ranked Duplicate Finder with blank-image guard & result caching, safe EXIF Date Fixer, scrollable My Albums with rename/confirmed delete, opt-in Geocoder lookup, WCAG AA contrast, 44dp touch targets, TalkBack semantics, and native wallpaper cropper.

### Planned for v1.1+
- Lossless JPG-to-JXL conversion
- Optional stripped FFmpeg decoder pack (`AC3, EAC3, DTS, TrueHD, ASS/SSA`)
- Background audio playback & Link Viewer "Save to Device"
- SQLCipher Vault database & opt-in on-device People Clustering pack
