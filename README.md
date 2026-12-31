<div align="center">

# Aero Gallery

**Fast, local-first Android media gallery built with Jetpack Compose, Material 3, Media3, and Rust Core.**

[![Platform](https://img.shields.io/badge/Platform-Android%2011%2B%20(arm64--v8a)-111827?style=flat-square)](#)
[![Core](https://img.shields.io/badge/Core-Rust%20%2B%20UniFFI-2563EB?style=flat-square)](#)
[![Privacy](https://img.shields.io/badge/Privacy-Offline--First%20%7C%20Zero%20Trackers-059669?style=flat-square)](#)
[![License](https://img.shields.io/badge/License-MIT-6B7280?style=flat-square)](LICENSE)

</div>

---

## Shipped in v1.0.0

- **Fast Media Timeline & Cache Control:** Daily-grouped `Photos` grid (`Today`, `Yesterday`, date), `DATE_TAKEN` sorting, `2 ↔ 5` column pinch-zoom, drag-to-multi-select, sort order toggle (`Newest / Oldest / Largest`), velocity-gated sidebar scrubber (`"July 2026"` pill), stateless 320px `ImageDecoder` thumbnail cache, and a user-controlled cache cap (`25 MB – 500 MB`) with 1-tap purge.
- **Universal Media Viewer & Privacy-Safe Share:** Swipeable photo + inline video pager with filmstrip scrubber, full inline video controls + `Original / Crop` toggle, **Smart Share** preserving animated GIF/WebP, stripping JPEG GPS/EXIF/trailing motion-photo payloads while preserving Orientation, warning on videos, and unique 24h temp share files.
- **Photo Editor & Batch WebP Optimizer:** Non-destructive preview & up-to-4096px export with filters, basic adjustments, real aspect-ratio center-crop, normalized drag-to-blur privacy brush, custom text labels, EXIF photo frames, unsaved-edits confirmation, and EXIF-preserving Batch WebP Optimizer.
- **Hardware Video Player (Media3):** ExoPlayer with HLS/DASH support, audio focus & headphone-unplug pause, brightness/volume/2x-speed gestures, Controls Lock, Rotation Lock, PiP (auto-hides HUD, keeps playing), A–B loop, sleep timer, frame grab, and video trimmer.
- **Zero-Trace Link Viewer:** Direct URL, MP4, WebM, HLS (`.m3u8`), and DASH (`.mpd`) streaming with zero disk caching and automatic cleanup on exit.
- **Encrypted Aero Vault:** Chunked **XChaCha20-Poly1305** storage in app-private `.avlt/`, atomic AEAD manifests with `.bak` recovery, `Argon2id` PIN KDF (`32 MiB, t=3, p=1`), hardware fingerprint unlock (`BIOMETRIC_STRONG` only — zero device PIN fallback), offline recovery key, decoy vault slot with isolated wipe, persistent lockout backoff, `FLAG_SECURE`, encrypted `.aerovault` backup/restore, and Vault Settings (`Change PIN`, `Re-enroll Fingerprint`, PIN-confirmed `Wipe`).
- **Albums, Info & Cleanup Tools:** Device Folders + scrollable My Albums (create, rename, confirmed delete, multi-select Add to Album), offline GPS coordinates with opt-in place-name lookup, live RGB histogram, SHA-256 checksum, Recycle Bin (crash-safe DB-before-delete insert), Heavy Media Breakdown, Duplicate Finder (resolution-ranked, blank-image variance guard, cached scan), isolated **Smart Swipe Cleanup**, and safe EXIF Date Fixer.

## Planned for v1.1+

- Lossless JPG-to-JXL batch conversion
- Optional stripped FFmpeg decoder pack (`AC3, EAC3, DTS, TrueHD, ASS/SSA`)
- Background audio playback & Link Viewer "Save to Device"
- SQLCipher-encrypted metadata DB for Vault
- On-device People Clustering model pack (opt-in offline download)

---

## Architecture Overview

```text
Aero Gallery
├── android/                  # Kotlin + Jetpack Compose UI, Media3, KeyStore
├── rust/aero-gallery-core/   # OS-agnostic Rust engine (UniFFI): EXIF, XChaCha20 Vault,
│                             #   Argon2id KDF, Hashing, JXL detection, DBSCAN
├── meta/app-status.json      # Opt-in update checker & notice feed
└── .github/workflows/        # Cloud CI debug builds (testDebugUnitTest + lintDebug + assembleDebug)
```

---

## Privacy Promise

Aero Gallery is **offline-first** with zero analytics, zero crash telemetry, and zero ads. Network requests occur only when you explicitly:
1. Open a remote link in **Link Viewer**
2. Tap **Check for Updates / Dev Notice** in Settings
3. Tap **Look up place name (uses internet)** inside a photo's Info Sheet
