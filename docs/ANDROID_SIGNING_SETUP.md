# Android Release Signing Setup (DO THIS BEFORE FIRST GITHUB RELEASE!)

> **IMPORTANT REMINDER:** Complete this 5-minute setup **before** pushing your first release tag to GitHub. Using a permanent release keystore ensures every future Aero Gallery update installs smoothly right over the previous version **without losing your Encrypted Vault or albums**.

---

## Step 1: Generate Your Release Keystore (One-Time Only)

Run this command on your machine (requires Java `keytool` / JDK 17+):

```bash
keytool -genkeypair -v   -keystore aero-gallery-release.jks   -alias aero-gallery   -keyalg RSA   -keysize 4096   -validity 10000   -storetype PKCS12
```

- Choose a **strong Keystore Password** and **Key Password** (you can keep both identical under PKCS12).
- Enter your name / org (`Krish Patel`, `Gandhinagar`, `Gujarat`, `IN`).

---

## Step 2: Back Up the Keystore Safely (CRITICAL!)

If you ever lose `aero-gallery-release.jks` or its password, you can NEVER sign an upgrade APK for existing installs.

1. Save `aero-gallery-release.jks` in **at least 2 offline places** (e.g., encrypted USB / AegisVault / offline drive).
2. Save the **Keystore Password**, **Key Alias (`aero-gallery`)**, and **Key Password** inside **AegisVault** (or a password manager).
3. **NEVER** copy `.jks` inside the git repo folder (`.gitignore` blocks it, but keep it outside the repo anyway).

---

## Step 3: Encode Keystore to Base64 for GitHub Secrets

**On Linux / macOS / Git Bash:**
```bash
base64 -w 0 aero-gallery-release.jks > release-keystore.b64
```

**On Windows PowerShell:**
```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("aero-gallery-release.jks")) | Out-File -NoNewline release-keystore.b64
```

Copy the entire single-line Base64 string from `release-keystore.b64`, then **delete `release-keystore.b64`** once added to GitHub.

---

## Step 4: Add the 4 GitHub Repository Secrets

Go to your GitHub repo (`https://github.com/krrish1411/AeroGallery`):

**Settings -> Secrets and variables -> Actions -> New repository secret**

Add these exact 4 secrets:

| Secret Name | Value |
|---|---|
| `ANDROID_KEYSTORE_BASE64` | Single-line Base64 content of `aero-gallery-release.jks` |
| `ANDROID_KEYSTORE_PASSWORD` | Your keystore password |
| `ANDROID_KEY_ALIAS` | `aero-gallery` |
| `ANDROID_KEY_PASSWORD` | Your key password |

---

## Step 5: Verify Signing Before Tagging v1.0.0

1. Confirm all 4 secrets appear under **Repository secrets**.
2. Push your verified code to `main` — `ci-android.yml` will test Rust + debug build.
3. Bump `versionName` and `versionCode` in `android/app/build.gradle.kts`, update `CHANGELOG.md` and `meta/app-status.json`.
4. Tag and push:
   ```bash
   git tag v1.0.0
   git push origin v1.0.0
   ```
5. `release-android.yml` will decode the keystore in memory, build the signed R8-shrunk `arm64-v8a` Stripped Full APK, verify signature via `apksigner`, attach SHA-256 checksums, and publish the GitHub Release!
