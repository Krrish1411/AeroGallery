# AGENTS.md — Aero Gallery Repository Guardrails & AI Workflow Rules

> Every coding AI (Antigravity, Helium Medium, Gemini, Neon Reviewer) MUST read this file alongside `DESIGN.md` and `ARCHITECTURE.md` before modifying any code.

---

## 1. Non-Negotiable Architecture Rules

1. **Tech Stack Lock:**
   - **Android UI & Platform:** Kotlin + Jetpack Compose + Material 3 (strictly themed with `DESIGN.md` tokens).
   - **Core Engine:** OS-agnostic Rust crate `rust/aero-gallery-core` bridged via `UniFFI` (`arm64-v8a` primary target, `armeabi-v7a` optional).
   - **Video Engine:** Single Stripped Full APK — Hardware `MediaCodec` + AndroidX Media3 primary, plus stripped FFmpeg **decoders-only** (`AC3, EAC3, DTS, TrueHD, Opus, FLAC, Vorbis, MKV, AVI, ASS/SSA`) loaded lazily on demand (0 MB idle RAM).
   - **No WebView / Capacitor / Electron / Heavy Chart Libraries / Full libVLC.**
2. **Offline-First & Zero Bloat:**
   - Zero analytics, zero crash-reporting SDKs, zero ads, zero Aero Suite cross-app bridge in v1.0.
   - Offline OCR / Text-to-Speech is explicitly excluded.
   - All network calls are strictly opt-in/explicit (Zero-Trace Link Viewer, GitHub Update/Notice JSON fetch, Phase 4 optional People ML model download).
3. **Security & Vault Invariants (Zero Compromise):**
   - File encryption: **XChaCha20-Poly1305** chunked AEAD in Rust (`256 KB` standard / `512 KB` 4K chunks).
   - Playback engine: **10–12 chunk sliding-window RAM ring buffer (`n..n+11`)** with async prefetch, `O(1)` seek, and mandatory `zeroize` overwrite on every evicted chunk (`n-1`) and on vault lock.
   - Biometrics: Strictly `BiometricManager.Authenticators.BIOMETRIC_STRONG` (Fingerprint / Class-3 Face ONLY). **NEVER** include `DEVICE_CREDENTIAL` (Android Device PIN/Pattern/Password fallback is strictly forbidden). Fallback is strictly Aero Vault's own internal PIN (Argon2id).
   - Hardware KeyStore: `AES-256-GCM` key with `setUserAuthenticationRequired(true)` and `setInvalidatedByBiometricEnrollment(true)`.
   - Decoy Vault: Dual independent header key slots + independent SQLCipher metadata DBs with zero UI hint of decoy existence.
   - `FLAG_SECURE` enabled on every Vault composable/activity state; thumbnails decrypted strictly into RAM memory buffers (never plain disk cache); stale biometric prompts cleared on `onPause()`; file-picker lock guard (`markFilePickerOpened/Closed`) prevents false auto-lock when importing media.
   - People Scanner, Duplicate Cleaner, MediaStore scanner, and Recycle Bin MUST strictly skip the Vault directory.
4. **Smart Swipe Cleanup Isolation:**
   - Swipe-left-to-trash / swipe-right-to-keep MUST ONLY work inside `Tools -> Smart Swipe Cleanup`. Normal photo viewing uses standard horizontal paging without destructive swipe triggers.

---

## 2. Engineering & Code Quality Caps

- **File Line Cap:** Soft target **`<= 300` lines**, hard cap **`350` lines** per Kotlin/Rust/script source file.
  - Run `node scripts/check-lines.mjs` at the end of every phase. Never bypass or raise the cap—split cleanly into focused modules (`ui/`, `state/`, `domain/`, `data/`).
- **8 GB RAM Local Machine Rule:**
  - Do NOT force heavy local Android Gradle APK assembly or multi-ABI Rust NDK compiles on an 8 GB RAM host.
  - Local checks: `node scripts/check-lines.mjs`, `cargo check` / `cargo test` (host target inside `rust/aero-gallery-core`), static grep/import verification, and syntax checks.
  - Full Android NDK + Gradle APK builds run in **GitHub Actions CI**.
- **ProGuard / R8 Safety:**
  - Release builds MUST enable `isMinifyEnabled = true` and `isShrinkResources = true` with keep rules for `UniFFI` / JNA bindings, `androidx.biometric.**`, `androidx.media3.**`, `sqlcipher`, and custom drawables (`res/raw/keep.xml`).
- **Signing & Secrets Hygiene:**
  - NEVER commit `.jks`, `.keystore`, `keystore.properties`, or secrets.
  - NEVER bundle `prompts/` into APKs or release archives (kept in `.gitignore`).

---

## 3. Planner -> Executor -> Reviewer Split (Aero Workflow)

1. **Executor (Antigravity + Helium Medium):**
   - Executes **one Phase at a time** from `prompts/PHASE_N_*.md`.
   - Reads listed files first, implements every numbered Task ID (`Task X.1`, `Task X.2`), runs the **End-of-Phase Re-Verification Loop**, creates a **single clean local `git commit`**, and **STOPS** without pushing.
2. **Reviewer (Neon AI):**
   - After every phase commit, runs `prompts/NEON_PHASE_REVIEW_PROMPT.md` against `git diff HEAD~1..HEAD`.
   - Audits security invariants, line caps, UI tokens/anti-patterns, memory safety (`zeroize`), and unwired callers, outputting a strict **PASS / FIX REQUIRED** verdict.
3. **Push & Release Discipline:**
   - Push to `main` only after Phase verification passes, keeping GitHub Actions usage lean.
   - `cleanup-runs.yml` automatically prunes workflow history to keep **at most 10 runs per workflow**.
