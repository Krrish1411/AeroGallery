# ARCHITECTURE.md — Aero Gallery Technical Blueprint

---

## 1. High-Level System Architecture

```text
┌─────────────────────────────────────────────────────────────────────────┐
│                     Android App (Kotlin + Jetpack Compose)              │
│  Welcome │ Photos Grid │ Albums │ Pro GPU Editor │ Media3 Player │ Vault│
├─────────────────────────────────────────────────────────────────────────┤
│                     Platform Bridges & Local Services                   │
│  MediaStore Sync │ SQLite Index │ KeyStore (BIOMETRIC_STRONG) │ SAF/INT │
│  AGSL/GLES Shaders + Micro-LUTs │ Media3 + Stripped FFmpeg │ RingCache  │
├────────────────────────────── UniFFI (JNI) ─────────────────────────────┤
│               Rust Core (`rust/aero-gallery-core` — OS-Agnostic)        │
│  1. JXL Engine (Lossless JPG <-> JXL streaming + decode)                │
│  2. Vault Crypto (XChaCha20-Poly1305 + Argon2id + 12-Chunk RingBuffer)  │
│  3. Metadata Engine (EXIF/XMP/IPTC parser, GPS stripper, Date fixer)    │
│  4. Media Intelligence (SHA-256 + dHash duplicates, RGB Histogram)      │
│  5. People Clustering (DBSCAN over L2-normalized face embeddings)       │
└─────────────────────────────────────────────────────────────────────────┘
```

> **Future PC Readiness:** Because all heavy algorithms live inside `rust/aero-gallery-core` with zero Android imports, a future Windows/Linux desktop client (Tauri v2 or native UI) can bind the exact same Rust crate directly.

---

## 2. Directory Layout

```text
AeroGallery/
├── AGENTS.md
├── ARCHITECTURE.md
├── CHANGELOG.md
├── DESIGN.md
├── README.md
├── SECURITY.md
├── .gitignore
├── meta/
│   └── app-status.json                 # Update checker & in-app Notice modal feed
├── docs/
│   └── ANDROID_SIGNING_SETUP.md        # Pre-GitHub release keystore & secrets guide
├── scripts/
│   └── check-lines.mjs                 # Enforces <=300 soft / 350 hard line cap
├── .github/
│   ├── RELEASE_NOTES_TEMPLATE.md
│   └── workflows/
│       ├── ci-android.yml              # Rust tests + Android debug APK check
│       ├── release-android.yml         # Signed arm64-v8a Stripped Full APK release
│       └── cleanup-runs.yml            # Keeps strictly <= 10 runs per workflow
├── rust/
│   └── aero-gallery-core/
│       ├── Cargo.toml
│       └── src/
│           ├── lib.rs                  # UniFFI exports
│           ├── jxl/                    # Lossless JPG<->JXL & thumbnail decode
│           ├── vault/                  # XChaCha20-Poly1305, Argon2id, RingBuffer
│           ├── exif/                   # Parser, raw tag dump, GPS strip, Date fix
│           ├── hash/                   # SHA-256, perceptual dHash, RGB histogram
│           └── people/                 # DBSCAN face clustering (Phase 4)
└── android/
    ├── settings.gradle.kts
    ├── build.gradle.kts
    └── app/
        ├── build.gradle.kts            # Stripped Full APK config + R8 + signing
        ├── proguard-rules.pro
        └── src/main/
            ├── AndroidManifest.xml
            ├── res/raw/keep.xml        # Protects dynamic icons/LUT assets under R8
            ├── assets/luts/            # 100+ compact 3D LUTs (~3-5 KB each)
            └── java/io/github/krrish1411/aerogallery/
                ├── MainActivity.kt
                ├── ui/
                │   ├── theme/          # Aero tokens, Light/AMOLED Dark, Accent Engine
                │   ├── components/     # SlidingPill, HoldToConfirm, SvgHistogram, UpdateModal
                │   ├── welcome/        # Full-screen Welcome experience
                │   ├── photos/         # 120fps Grid, Timeline Scrubber, Viewer, InfoSheet
                │   ├── albums/         # Real Folders, Virtual Albums, People strip
                │   ├── editor/         # Pro GPU Shader Editor + LUTs + Blur + Perspective
                │   ├── player/         # VLC-grade Media3 Player + Lock + Precision Trim
                │   ├── tools/          # Storage Health, Heavy, Duplicates, Smart Swipe, Link Viewer, Bin
                │   ├── vault/          # Biometric/PIN Gate, Vault Grid, Recovery Key, Decoy
                │   └── settings/       # 6-group organized Settings & Add-on Manager
                ├── data/               # SQLite/Room index, LRU Hard Cache, RingStreamCache
                └── platform/           # BiometricStrongHelper, IntentBridge (Edit in/Use as), FilePickerGuard
```

---

## 3. Key Subsystem Designs

### A. Hard Cache Cap & Fast Thumbnail Engine
- **Two-tier cache:** Small L1 in-memory bitmap LRU (sized to ~8% of device heap) + strict L2 disk LRU (`WebP/JXL` micro-thumbnails `256px`).
- **Hard Cap Enforcer:** User slider (`25 MB – 500 MB`, default `100 MB`). Every disk cache write checks total directory bytes; background evictor prunes oldest entries immediately if usage exceeds 95% of cap.
- **1-Tap Purge:** Deletes L2 directory contents atomically and resets live storage gauge.

### B. Single Stripped Full APK Video Architecture
- **Primary Path:** AndroidX Media3 (`ExoPlayer`) + hardware `MediaCodec` (H.264, HEVC, VP9, AV1).
- **Rare-Format Path:** Custom stripped FFmpeg extension compiled with **decoders-only** (`--disable-everything --enable-decoder=ac3,eac3,dca,truehd,flac,opus,vorbis,mp3,aac,alac --enable-demuxer=matroska,avi,mov,ogg,flac --enable-parser=...`), paired with libass/Media3 subtitle renderer for `.srt/.ass/.vtt`.
- **Lazy Loading:** Native FFmpeg `.so` loads only when Media3 detects an unsupported track -> **0 MB idle RAM**.
- **Precision Cut Trim:** Default hardware `MediaCodec` frame-exact re-encode around cut boundaries (plus optional Fast Keyframe Stream-Copy toggle).

### C. Zero-Trace Link & Drive Viewer (Circular Dynamic-Purging Cache)
- Uses HTTP `Range` requests with a fixed-ceiling **Circular Ring-Buffer Cache** (default `50 MB` max, configurable).
- As playback advances past segment `k`, segments `< k - 2` are dynamically purged in the background so multi-gigabyte remote streams play smoothly without freezing or filling device storage.
- Closing the viewer immediately clears the entire temp ring buffer unless the user taps **Save to Device**.
- Private/permission-locked Google Drive URLs return a clean actionable notice (*"Private Drive link detected — open in browser or download locally first"*).

### D. Vault Sliding-Window RAM Ring Buffer (`n .. n+11`)
- File layout: `[4B Magic "AGV1"][1B Version][3B Flags][4B ChunkSize][24B BaseNonce][Encrypted Chunks...]`
- Chunk `i` uses deterministic derived sub-nonce `BaseNonce XOR LE64(i)` with **XChaCha20-Poly1305** + Associated Data (`file_uuid || chunk_index`) preventing chunk reordering or truncation attacks.
- **Ring Buffer:** Capacity = **12 slots** (`n` active + `n+1..n+11` async prefetched by Rust worker thread).
  - `256 KB` chunk = `3 MB` RAM max; `512 KB` chunk (4K) = `6 MB` RAM max.
  - On advance to `n+1`, slot `n-1` is overwritten in place with `zeroize::Zeroize::zeroize()` before reuse.
  - On seek to byte offset `B`, `target_chunk = B / chunk_size` executes in `O(1)`, cancels stale prefetch, zeroizes old slots, and immediately fills `target_chunk .. target_chunk+11`.
  - Exposed to AndroidX Media3 via a custom `VaultRingDataSource : BaseDataSource` — zero plaintext bytes ever touch flash storage.

### E. Pro Photo Editor (GPU Shader + Micro-LUT Pipeline)
- Single-pass GLES 3.0 / AGSL fragment shader evaluates Exposure, Contrast, Highlights, Shadows, Whites, Blacks, Clarity, Dehaze, Vibrance, Temp, Tint, 8-band HSL, RGB/Luma Tone Curves (1D 256-entry texture LUT), Split Toning, Vignette, Grain, and active 3D LUT (`16x16x16` compressed `.png/.bin` ~3–5 KB) in one GPU draw call.
- Interactive editing operates on screen-sized proxy texture (< 25 MB RAM).
- Final **Save** (default: **Save as Copy**) tiles full-resolution image (up to 108MP / `.jxl`) through the identical shader pipeline and re-attaches preserved EXIF metadata.
- **Copy/Paste Edits** serializes the entire adjustment state to a compact JSON recipe (< 2 KB) for 1-tap batch application.

### F. In-App Update Checker & Notice Modal (`meta/app-status.json`)
- Zero tracking: app fetches a single static JSON file hosted in this GitHub repository (`https://raw.githubusercontent.com/krrish1411/AeroGallery/main/meta/app-status.json`).
- Supports semantic version comparison (`latestVersionCode > BuildConfig.VERSION_CODE`), changelog bullets, direct GitHub Release APK link, and optional dismissible **Important Notice** banner/modal keyed by `notice.id`.
