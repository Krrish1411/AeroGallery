<div align="center">

# Aero Gallery

**Ultra-fast, 100% local, zero-bloat Android media gallery powered by Jetpack Compose + Rust Core.**

[![Platform](https://img.shields.io/badge/Platform-Android%2011%2B%20(arm64--v8a)-111827?style=flat-square)](#)
[![Core](https://img.shields.io/badge/Core-Rust%20%2B%20UniFFI-2563EB?style=flat-square)](#)
[![Privacy](https://img.shields.io/badge/Privacy-100%25%20Offline%20%7C%20Zero%20Trackers-059669?style=flat-square)](#)
[![License](https://img.shields.io/badge/License-MIT-6B7280?style=flat-square)](LICENSE)

</div>

---

## Why Aero Gallery?

Stock galleries bloat cache to gigabytes, push cloud subscriptions, lag on large libraries, and still force you to install separate apps for video playback, photo editing, cleanup, and private vaults. **Aero Gallery** packs all of it into a **Single Stripped Full APK (~22–32 MB)** with **0 MB idle codec RAM** and a strict user-controlled cache cap.

### Core Highlights

- **Instant Speed & Hard Cache Cap:** Smooth 120fps scrolling across 50,000+ photos, Ultra-Fast Timeline Scrubber, and a user-controlled cache ceiling (`25 MB – 500 MB`) with 1-tap purge.
- **First-Class JPEG XL (`.jxl`):** Native lossless viewing, 1-tap lossless JPG-to-JXL compression (bit-for-bit original JPG reconstruction), and **Smart Share** (single or multi-select export as compatible JPG or original JXL + optional GPS/EXIF strip).
- **Aero Way Pro Photo Editor:** Single-pass GPU shader engine (< 25 MB preview RAM), 100+ cinematic Micro 3D LUTs (~500 KB total), 8-color HSL mixer, RGB/Luminance Tone Curves, Split Toning, Privacy Blur/Pixelate brush, Perspective Crop, EXIF Photo Frames, Copy/Paste Batch Edits, and long-press Before/After.
- **VLC-Grade Lightweight Video Player:** Hardware-first AndroidX Media3 + stripped on-demand FFmpeg decoders (`MKV, AVI, AC3, EAC3, DTS, TrueHD, FLAC, Opus, ASS/SSA`), brightness/volume/2x-speed gestures, Controls Lock, Rotation Lock, dual-audio, subtitle sync, A–B loop, PiP, background audio, HD frame grab, and **Precision Cut** video trim.
- **Zero-Trace Link & Drive Viewer:** Stream direct media URLs, HLS/DASH, local Wi-Fi streams, and public Google Drive links using a circular dynamic-purging RAM/cache buffer (capped ~50 MB) — nothing saved permanently unless you tap **Save to Device**.
- **Military-Grade Encrypted Vault:** Chunked **XChaCha20-Poly1305** in Rust with a **10–12 chunk sliding-window RAM ring buffer** (`n..n+11`, immediate `zeroize` on eviction) for lag-free encrypted video playback, **strict `BIOMETRIC_STRONG` (Fingerprint / Class-3 Face only — zero Android Device PIN fallback)**, Aero Vault PIN + Offline Recovery Key, **Decoy Vault**, RAM-only thumbnails, and `FLAG_SECURE`.
- **Deep Info, Native Intents & Cleanup Tools:** Swipe-up Info Sheet with live SVG RGB histogram, raw EXIF/XMP/IPTC tags, inline EXIF Date Fixer, `Edit in...` (with automatic JXL compatibility bridge), `Use as...`, Local Recycle Bin, Heavy Media Breakdown, Duplicate Finder, and an isolated **Smart Swipe Cleanup** workspace.
- **Optional On-Device People Grouping (Phase 4 Add-on):** Optional ~5–8 MB offline ML model pack (BlazeFace + MobileFaceNet + Rust DBSCAN), downloadable and removable in 1 tap — runs only while charging and idle, strictly excluding the Vault.

---

## Architecture Overview

```text
Aero Gallery
├── android/                  # Kotlin + Jetpack Compose UI, Media3, GPU Shaders, KeyStore
├── rust/aero-gallery-core/   # OS-agnostic Rust engine (UniFFI): JXL, XChaCha20 Vault,
│                             #   Sliding-Window Ring Buffer, EXIF, Hashing, DBSCAN
├── meta/app-status.json      # Zero-tracking in-app Update Checker & Notice feed
└── .github/workflows/        # Cloud CI builds, signed releases, 10-run auto-cleanup
```

See [`ARCHITECTURE.md`](ARCHITECTURE.md), [`DESIGN.md`](DESIGN.md), and [`SECURITY.md`](SECURITY.md) for deep technical specs.

---

## Building (8 GB RAM Friendly)

Heavy Android Gradle + Rust NDK cross-compilation is offloaded to **GitHub Actions CI** so local machines stay fast and responsive.

1. Complete [`docs/ANDROID_SIGNING_SETUP.md`](docs/ANDROID_SIGNING_SETUP.md) **before** your first GitHub push/release.
2. Push to `main` to trigger debug CI verification (`ci-android.yml`).
3. Tag a release (`git tag v1.0.0 && git push origin v1.0.0`) to build and publish a signed `arm64-v8a` APK (`release-android.yml`).

---

## Privacy Promise

Aero Gallery is **100% offline-first**. No analytics SDKs, no crash telemetry, no ad libraries, and no background cloud sync. The only optional network requests occur when you explicitly open a remote link in the **Zero-Trace Link Viewer**, check for updates in **Settings -> Updates**, or download the optional **People Pack**.
