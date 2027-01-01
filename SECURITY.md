# SECURITY.md — Aero Gallery Vault & Privacy Threat Model

## 1. Cryptographic Primitives (Shipped in v1.0.0)

| Layer | Algorithm | Parameters / Details |
|---|---|---|
| **Vault File Payload** | `XChaCha20-Poly1305` (Rust `chacha20poly1305`) | 192-bit nonce, 256 KB chunked AEAD with per-entry `entry.json` encrypted metadata |
| **Vault Manifests** | Atomic AEAD JSON (`manifest_0.avlt`, `manifest_1.avlt`) | Written via `.tmp` + `fsync` + `.bak` fallback; both initialized at setup |
| **PIN Key Derivation** | `Argon2id` (Rust `argon2`) | **`m = 32 MiB, t = 3, p = 1`** (tuned for mobile unlock speed & brute-force resistance) |
| **Hardware Biometric Wrap** | `AndroidKeyStore` `AES-256-GCM` | `setUserAuthenticationRequired(true)`, `setInvalidatedByBiometricEnrollment(true)` |
| **Memory Hygiene** | Rust `zeroize` + Kotlin `.fill(0)` | Keys copied locally during import; evicted buffers and keys zeroed on lock/exit |

> **Important Backup Warning:** Vault files live inside **app-private local storage** (`filesDir/.avlt/`). **Uninstalling Aero Gallery or clearing app data permanently deletes the Vault** unless you export or create an encrypted `.aerovault` backup first.
>
> **Encrypted `.aerovault` Backup / Restore:** Exports a ZIP archive of the already-encrypted `filesDir/.avlt/` contents while excluding device-bound `bio.wrap` and transient `*.tmp` files. Restore enforces Zip-Slip path validation and archive size caps, performs an atomic directory swap, and locks the Vault so you must re-unlock with the backup PIN.

## 2. Strict Biometric Authentication Policy

- **Allowed Authenticators:** `BiometricManager.Authenticators.BIOMETRIC_STRONG` **ONLY** (hardware fingerprint / Class-3 face).
- **Strictly Forbidden:** `DEVICE_CREDENTIAL` fallback (Android lock-screen PIN/pattern never unlocks Aero Vault).
- **No PIN Length Leak:** The PIN pad uses an explicit Unlock button (no auto-submit on digit count) and does not store `pinLen` in plaintext.
- **Persistent Lockout Backoff:** Failed PIN attempts persist across restarts (`15s → 60s → 5m → 15m`).

## 3. Offline Recovery Key & Decoy Vault

- **Offline Recovery Key:** Generated once at Vault creation (260-bit entropy formatted as grouped Base32 blocks) wrapping the Real Master Key slot. Recovery dialog rejects numeric PINs.
- **Decoy Vault:** Fixed-size opaque key slots (`Real`, `Decoy`, `Recovery`) and both manifest files initialized at setup. Wiping inside a decoy session deletes **only** decoy blobs and `manifest_1.avlt` — real Vault data is untouched.

## 4. Runtime & Network Privacy

1. **`FLAG_SECURE`:** Forced on all Vault screens (blocks screenshots, recordings, and Recents previews).
2. **Timed Background Lock:** Zeroes the active Vault key 30 seconds after backgrounding (file-picker grace capped at 3 minutes).
3. **Share Privacy Stripper:** Strips JPEG APP1/APP13/COM and trailing bytes after the first `EOI` (motion-photo payloads) while preserving a minimal 1-tag `Orientation` APP1 when rotated. Animated GIF/WebP files keep their native format. Videos show an explicit warning that metadata stripping applies to photos only.
4. **Explicit Network Usage Only:** Aero Gallery makes zero background network calls. Internet is used only when you explicitly:
   - Open a URL in **Link Viewer**
   - Tap **Check for Updates** / **Dev Notice**
   - Tap **Look up place name (uses internet)** inside **Media Info**

## 5. Optional Storage Permission Disclosure

- `MANAGE_EXTERNAL_STORAGE` is declared solely as an **optional** local-only fallback for the in-app Recycle Bin copy/restore flow on Android 11+.
- Aero Gallery works normally under standard Scoped Storage (`READ_MEDIA_IMAGES`, `READ_MEDIA_VIDEO`, `MediaStore.createTrashRequest`) without granting All Files Access.

## 6. Planned for v1.1+

- SQLCipher-encrypted Vault metadata database (currently uses atomic AEAD-encrypted manifest files).
