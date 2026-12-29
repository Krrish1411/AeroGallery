# SECURITY.md — Aero Gallery Vault & Privacy Threat Model

## 1. Cryptographic Primitives

| Layer | Algorithm | Parameters / Rationale |
|---|---|---|
| **Vault File Payload** | `XChaCha20-Poly1305` (Rust `chacha20poly1305`) | 192-bit nonce eliminates chunk/sync collision risk; constant-time fast performance on ARM without hardware AES throttling |
| **PIN Key Derivation** | `Argon2id` (Rust `argon2`) | Memory-hard KDF (`m=64 MiB, t=3, p=1` tuned for mobile) resisting offline brute-force |
| **Hardware Biometric Wrap** | `AndroidKeyStore` `AES-256-GCM` | `setUserAuthenticationRequired(true)`, `setInvalidatedByBiometricEnrollment(true)`, StrongBox preferred with TEE fallback |
| **Metadata Database** | `SQLCipher` (AES-256-CBC + HMAC-SHA512) | Original filenames, albums, timestamps, and folder paths never appear in plaintext |
| **Memory Hygiene** | Rust `zeroize` crate | Every key buffer and evicted ring-buffer chunk (`n-1`) is explicitly wiped from RAM |

## 2. Strict Biometric Authentication Policy

- **Allowed Authenticators:** `BiometricManager.Authenticators.BIOMETRIC_STRONG` **ONLY** (Hardware Fingerprint + Class-3 Face Unlock).
- **Strictly Forbidden:** `BiometricManager.Authenticators.DEVICE_CREDENTIAL`. Unlocking the phone with the Android system PIN/Pattern MUST NEVER unlock Aero Vault.
- **Fallback Path:** Tapping "Use PIN" opens Aero Vault's own internal PIN pad verified against Argon2id key slots.
- **Stale Prompt Protection:** `onPause()` cancels any active `BiometricPrompt` immediately and clears pending callback state to prevent stuck overlays or OEM app-switcher bypasses.

## 3. Offline Recovery Key & Decoy Vault

- **Offline Recovery Key:** On Vault creation, a 256-bit recovery secret (formatted as 6 grouped blocks of 4 Base32 characters) wraps a third independent header slot for the Real Master Data Key. Displayed **once** with an explicit confirmation checkbox so the user can store it offline (paper or AegisVault).
- **Decoy Vault:** Header contains fixed-size opaque key slots (`Real Slot`, `Decoy Slot`, `Recovery Slot`). Entering the Decoy PIN derives the Decoy Master Key and mounts a completely separate encrypted SQLCipher DB and media set. Zero UI settings or indicators reveal whether a Decoy Vault is configured.

## 4. Runtime Anti-Leak Guarantees

1. **`FLAG_SECURE`:** Forced on `Window` whenever the Vault route or Vault Viewer is active (blocks screenshots, screen recording, and Android Recents thumbnails).
2. **RAM-Only Thumbnails:** Vault thumbnails are decoded from encrypted streams directly into an in-memory `LruCache` and purged + zeroized immediately on Vault lock or app backgrounding.
3. **File-Picker Auto-Lock Guard:** Importing files into the Vault sets `markFilePickerOpened()` so Android's system picker pause does not prematurely lock the Vault, and clears immediately on return.
4. **Cross-Subsystem Isolation:** Vault storage directory includes `.nomedia`, lives in app-private storage (`filesDir/.avlt/`), and is hard-excluded from MediaStore scans, Duplicate Cleaner, Smart Swipe Cleanup, Recycle Bin, and Phase 4 People Indexing.
5. **Share Privacy Stripper:** Single and multi-select sharing strips GPS coordinates, camera serial/model, software tags, and thumbnails via Rust EXIF rewriter into a temporary stream file deleted immediately after share intent handoff.
