# DESIGN.md — Aero Gallery Design System ("Aero Quiet Precision")

> Single Source of Truth for visual tokens, typography, motion choreography, accessibility floor, and anti-patterns.

---

## 1. Visual Philosophy & Strict Anti-Patterns

Aero Gallery follows **Content-First Quiet Precision**: the UI stays calm, sharp, and unobtrusive so photos and videos remain the visual hero.

### Strictly Banned (Zero Tolerance)
- **NO** AI purple/pink/neon gradients or glowing cards inside daily app screens.
- **NO** heavy real-time glassmorphism blur (`RenderEffect` / backdrop blur) over scrolling media grids (causes FPS drops and battery drain on mid-range Android devices).
- **NO** emojis as UI icons anywhere (use strictly monoline SVG vector icons: Material Symbols Rounded Thin or Lucide XML vectors).
- **NO** colored left-border accent stripes on settings or tool cards.
- **NO** cluttered badges over grid thumbnails (max: minimal video duration pill in bottom-right, tiny favorite heart or `.jxl` indicator only when enabled).
- **NO** untouched default Material 3 purple palette or default unstyled system pickers.
- **NO** animations on high-frequency daily actions (fast grid scrolling, numpad PIN entry keys, rapid photo swiping).

---

## 2. Color Tokens (Light Default + True AMOLED Dark)

Light mode is the Day-0 default; True AMOLED Dark (`#000000` canvas) is a first-class mode with equal polish.

| Semantic Token | Light Mode (Default) | True AMOLED Dark | Usage |
|---|---|---|---|
| `bgCanvas` | `#F8F9FA` | `#000000` | Main scaffold & grid backdrop |
| `bgSurface` | `#FFFFFF` | `#121214` | Cards, bottom sheets, floating action pills |
| `bgSurfaceAlt` | `#F1F3F5` | `#1C1C20` | Segmented pill tracks, input fields, subtle chips |
| `borderHairline` | `#E5E7EB` | `#242429` | 1dp crisp dividers (no heavy drop shadows in dark mode) |
| `textPrimary` | `#111827` | `#F3F4F6` | Titles, primary labels (4.5:1+ contrast guaranteed) |
| `textSecondary` | `#6B7280` | `#9CA3AF` | Metadata, subtitles, timestamps |
| `danger` | `#DC2626` | `#F87171` | Destructive actions, Hold-to-Confirm crimson fill |
| `success` | `#059669` | `#34D399` | Lossless JXL savings, clean verification states |
| `warning` | `#D97706` | `#FBBF24` | Cache warnings, recovery key alerts |
| `viewerCanvas` | `#000000` | `#000000` | Always pitch-black in fullscreen photo/video viewer |

### Custom Accent Engine (Live-Switchable)

| Preset Name | Light Accent (`accent`) | Dark Accent (`accent`) | On-Accent Text |
|---|---|---|---|
| **Aero Steel Blue** *(Default)* | `#2563EB` | `#60A5FA` | `#FFFFFF` / `#090D16` |
| **Emerald** | `#059669` | `#34D399` | `#FFFFFF` / `#062016` |
| **Warm Amber** | `#D97706` | `#FBBF24` | `#FFFFFF` / `#1C1304` |
| **Terracotta** | `#C2410C` | `#FB923C` | `#FFFFFF` / `#1E0B04` |
| **Monochrome Graphite** | `#18181B` | `#E4E4E7` | `#FFFFFF` / `#09090B` |
| **Material You (Dynamic)** | System `dynamicLightColorScheme` primary | System `dynamicDarkColorScheme` primary | Dynamic `onPrimary` |

---

## 3. Typography & Radii

- **Font Family:** `Plus Jakarta Sans` (display/headers) + `Inter` (body/UI), bundled strictly as **Latin-subset `.ttf/.woff2` variable or minimal weights** (Regular 400, Medium 500, SemiBold 600, Bold 700) to keep APK size minimal.
- **Tabular Figures (`fontFeatureSettings = "tnum"`):** Mandatory on ALL numeric readouts — file sizes, cache meters, JXL savings %, video durations, scrubber Month/Year dates, ISO/Shutter/Aperture specs, and countdown timers.
- **Shape Radii:**
  - Grid Thumbnails: `2.dp` (edge-to-edge tight spacing `2.dp` gap)
  - Buttons / Pills / Chips: `999.dp` (full capsule) or `12.dp` (compact controls)
  - Tool & Settings Cards: `16.dp` with `1.dp` `borderHairline`
  - Modal Bottom Sheets: `24.dp` top corners

---

## 4. Full-Screen Welcome Experience (One-Standout Rule)

The Welcome flow is the **ONLY** screen allowed to use the signature standout aesthetic moment:

- **Layout:** True edge-to-edge full-screen (`enableEdgeToEdge()`, safe against status bars, punch-hole notches, gesture nav bars, 360px narrow phones, foldables, and tablets).
- **Signature Visual:** Subtle **Ambient Living Gradient Drift** (low-GPU radial aura tinted with the active accent color, 16s gentle drift, paused immediately when `prefers-reduced-motion` is enabled).
- **Kinetic Typography:** **Mask-Rise** title entrance (`Aero Gallery`, `320ms`, `CubicBezierEasing(0.23f, 1f, 0.32f, 1f)`).
- **3 Crisp Onboarding Pages (HorizontalPager with gliding pill indicator):**
  1. **Instant Speed & Zero Bloat** — Hard cache cap, 120fps grid, universal viewer including `.jxl`.
  2. **Pro Studio & VLC-Grade Video** — Built-in GPU shader editor, 100+ cinematic micro-LUTs, Precision Cut & all-format playback.
  3. **True Offline Privacy** — XChaCha20-Poly1305 encrypted vault, strict fingerprint/face lock, decoy vault, and zero trackers.
- **Final Slide Action:** Clean permission request (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, optional `MANAGE_EXTERNAL_STORAGE` explanation for real-folder moves/EXIF edits) + primary CTA (`Start Exploring`).

---

## 5. Motion Choreography & Micro-Interaction Laws

Every animation must pass the **Decision Gate** (communicates causality, hierarchy, or spatial origin; never slows down 50x/day tasks).

### Timing & Authored Curves
- **Micro-feedback (tactile press, icon swap):** `120ms – 160ms`
- **Standard UI transitions (tabs, pills, cards):** `180ms – 240ms`
- **Bottom sheets & modals:** Enter `240ms – 300ms`, **Exit 25–30% faster** (`160ms – 190ms`)
- **Entrance curve:** `CubicBezierEasing(0.23f, 1f, 0.32f, 1f)` (Decelerate crisp, zero childish bounce)
- **On-screen move / sliding pill:** `CubicBezierEasing(0.77f, 0f, 0.175f, 1f)`
- **Exit curve:** `CubicBezierEasing(0.4f, 0f, 1f, 1f)`
- **Interruptible Physics:** Rapid taps or flicks must cancel running animations cleanly and land on the exact final state and focus.

### Approved Motion Patterns (Applied by Context)
1. **Shared-Element Spatial Morph:** Grid thumbnail -> Fullscreen viewer zoom + velocity-aware drag-down-to-dismiss back to exact grid cell.
2. **Interruptible 2D Sliding Pill:** Albums (`Real Folders | Virtual Albums`) and Tools segmented controls smoothly track horizontal/vertical bounds without jank.
3. **Hold-to-Confirm (1.2s Crimson Fill + Haptic Pulse):** Mandatory for **Permanent Delete**, **Empty Recycle Bin**, and **Wipe Vault** to prevent accidental loss.
4. **Crossfade Icon Swap (160ms):** Favorite toggle, Theme swap, Lock/Unlock, Copy-to-Clipboard checkmark.
5. **Tactile Press (`scale = 0.97f`):** Primary CTA buttons, tool cards, and floating pill actions.
6. **Rolling Tabular Numbers:** Storage meter, Cache freed counter, and JXL compression savings % tick smoothly with `tnum`.
7. **Haptic-Visual Pairing:** Ultra-Fast Timeline Scrubber month ticks, Editor slider center `0` detent, Vault unlock confirmation.
8. **Reduced Motion Override:** Respect Android system `ANIMATOR_DURATION_SCALE == 0` AND in-app `Settings -> Appearance -> Reduced Motion` toggle (converts spatial slides/drifts to instant or 100ms opacity crossfades).

---

## 6. Navigation & Information Architecture

### Bottom Navigation (4 Clean Tabs, Edge-to-Edge Safe)
1. **Photos:** Pinch-to-zoom grid (`2 / 3 / 4 / 5` columns), floating sticky Month header, compact filter chips (`All · Videos · JXL · Screenshots · Favorites`), right-edge Timeline Scrubber.
2. **Albums:** 2D Sliding Pill (`Real Folders | Virtual Albums`), optional circular People strip (only when Phase 4 People Pack is installed), discreet Vault access (header lock icon or stealth long-press mode).
3. **Tools:** Top live **Storage & Cache Health Card** (1-tap Purge), clean 2-column grid for **Heavy Media**, **Duplicate Finder**, **Smart Swipe Cleanup** (isolated workspace), **Batch JXL Converter**, **EXIF Date Fixer**, **Zero-Trace Link Viewer**, and **Local Recycle Bin**.
4. **Settings:** Strictly organized into **6 collapsible/grouped sections**:
   - `1. Appearance & Motion`
   - `2. Storage, Cache & Recycle Bin`
   - `3. JPEG XL & Sharing Privacy`
   - `4. Privacy & Encrypted Vault`
   - `5. Video Player & Add-ons`
   - `6. Updates, Notices & About`

---

## 7. Production Edge-Case & Accessibility Floor

- **Minimum Touch Target:** `48.dp` recommended (`44.dp` hard floor) for every interactive control.
- **360px Width & Zoom Safety:** Long filenames, deep folder paths, and EXIF values must wrap cleanly or ellipsize with tap-to-expand; tag/chip rows wrap cleanly or use an operable `+n` overflow chip.
- **IME / Keyboard Safety:** All dialogs and sheets with text inputs (Rename, Vault PIN/Note, Link URL, EXIF edit) use `imePadding()` + single scrollable container so Android 15/16 soft keyboards never crush or hide submit buttons.
- **Color-Independent Status:** Badges and error states always pair color with an explicit icon and/or text label.
- **Responsive Custom SVG Charts:** The Info Sheet RGB/Luminance Histogram and Storage Breakdown bars measure exact rendered pixel width (no stretched `preserveAspectRatio="none"` distortion) and guard zero-value bins cleanly.
