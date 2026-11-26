# VIEW1ON / NOVA — Universal App Development & Anywhere Update System

This repository is engineered so the owner can **edit, test, version, build, back up, restore, and publish** **Website**, **Android**, and **iOS** from any device—including a **4GB RAM MacBook**, Windows PC, Linux workstation, Android Studio, Xcode, VS Code, GitHub Codespaces, Google AI Studio, or supported mobile code editors—with heavy compilation offloaded to **GitHub Actions Cloud Runners**.

---

## 1. Central Source Code & Ownership Control

- **Recommended Repository Visibility**: Keep your GitHub repository **Private** under your personal GitHub account.
- **Single Monorepo Structure**:
  - `app/` — Native Android Jetpack Compose + Media3 APK/AAB (`com.view1on`).
  - `web/` — React 19 + TypeScript + Vite SPA + Capacitor Android & iOS shell (`com.view1on`).
  - `functions/` — Firebase Cloud Functions v2 (Node.js 20), AI guard, WAF, Cloudinary signing.
  - `firestore.rules`, `database.rules.json`, `storage.rules`, `firebase-blueprint.json` — Database schemas & zero-trust rules.
  - `.github/workflows/` — Cloud CI verification, Android APK/AAB, macOS iOS IPA/TestFlight, Firebase Hosting deploy, and Automatic Backups.
  - `version.json`, `CHANGELOG.md`, `scripts/version-manager.mjs` — Synchronized release versioning across all 3 platforms.
- **Branch Protection (Recommended on GitHub)**:
  1. Protect `main` branch (`Require pull request` or status checks `verify-web-functions-security` and `verify-android-and-firestore-rules`).
  2. Create a GitHub **Environment** named **`production`** with **Required Reviewers** = your GitHub account so no release (`android-release.yml`, `ios-release.yml`, `web-deploy.yml`) ever publishes without your click.

---

## 2. Anywhere Editing Guide (Including 4GB RAM MacBook & Mobile)

| Tool / Device | How to Edit Safely | Memory / Build Strategy |
|---|---|---|
| **GitHub Web / GitHub.dev** | Open repo on GitHub and press `.` (period) on any desktop/tablet browser | Zero local install; commits directly to branch |
| **GitHub Codespaces** | Open **Code → Codespaces → Create codespace** (`.devcontainer/devcontainer.json` auto-configures Node 20, Java 17, Gradle, Extensions) | Runs in cloud container — **zero load on your 4GB RAM MacBook** |
| **VS Code (Mac / Win / Linux)** | Clone repo & open folder (`.vscode/settings.json` excludes heavy Gradle/build caches from indexing) | Edit & run lightweight Node/TS checks; push to trigger Cloud Builds |
| **Google AI Studio** | Export/Sync project with GitHub (`Settings → Push to GitHub`) | Use `"Update My App"` prompt anytime; follows `AGENTS.md` |
| **Android Studio** | Open root folder (`settings.gradle.kts`) when working natively on Android | Use on 8GB+ desktop or let Cloud CI run `assembleRelease` / `bundleRelease` |
| **Xcode (macOS)** | Run `cd web && npm run cap:sync:ios && npm run cap:open:ios` | Or trigger `Cloud iOS IPA Archive & TestFlight Build` on `macos-latest` Cloud Runner |
| **Mobile Code Editors** | iOS (**Working Copy** + **Textastic** / **GitHub Mobile**) or Android (**Termux** / **GitHub Mobile** / browser **Codespaces**) | Commit changes to GitHub; Cloud Actions tests and builds APK/IPA/Web |

---

## 3. Required GitHub Encrypted Secrets (Zero Secrets in Code)

Add these in **GitHub Repository → Settings → Secrets and variables → Actions** (and production secrets inside `production` environment):

### Web & Cloudinary Public Build Config
- `VITE_FIREBASE_API_KEY`
- `VITE_FIREBASE_AUTH_DOMAIN` (`view1on.firebaseapp.com`)
- `VITE_FIREBASE_PROJECT_ID` (`view1on`)
- `VITE_FIREBASE_STORAGE_BUCKET` (`view1on.firebasestorage.app`)
- `VITE_FIREBASE_MESSAGING_SENDER_ID`
- `VITE_FIREBASE_APP_ID`
- `VITE_CLOUDINARY_CLOUD_NAME`
- `VITE_CLOUDINARY_UPLOAD_PRESET`
- `VITE_RECAPTCHA_V3_SITE_KEY`
- `CLOUDINARY_CLOUD_NAME` (for Android `BuildConfig`)
- `CLOUDINARY_UPLOAD_PRESET` (for Android `BuildConfig`)

### Firebase Deployment
- `FIREBASE_SERVICE_ACCOUNT_VIEW1ON` (Service Account JSON for Firebase Hosting / optional gated rules deploy)

### Android Release Signing (Keep Safe Offline Backup Too!)
1. Generate your upload keystore once locally or in a secure shell:
   ```bash
   keytool -genkey -v -keystore my-upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
   base64 -i my-upload-key.jks | pbcopy   # Store backup in password manager + GitHub Secret
   ```
2. Add GitHub Secrets:
   - `ANDROID_KEYSTORE_BASE64`
   - `STORE_PASSWORD`
   - `KEY_PASSWORD`
   *(Keep an encrypted offline copy of `my-upload-key.jks` + passwords in your password manager — losing your Play upload key blocks future Play Store updates!)*

### Apple iOS Distribution & TestFlight
- `APPLE_TEAM_ID`
- `APPLE_CERTIFICATE_BASE64` (base64 `.p12` Apple Distribution certificate)
- `APPLE_CERTIFICATE_PASSWORD`
- `APPLE_PROVISION_PROFILE_BASE64` (base64 App Store provisioning profile for `com.view1on`)
- `APP_STORE_CONNECT_API_KEY_ID`
- `APP_STORE_CONNECT_API_ISSUER_ID`
- `APP_STORE_CONNECT_API_KEY_BASE64` (base64 `.p8` key)

### Server-Only Cloud Functions Secrets (Firebase Secret Manager ONLY)
Never add these to `.env` or GitHub public vars — set directly on Firebase:
```bash
firebase functions:secrets:set GEMINI_API_KEY
firebase functions:secrets:set CLOUDINARY_CLOUD_NAME
firebase functions:secrets:set CLOUDINARY_API_KEY
firebase functions:secrets:set CLOUDINARY_API_SECRET
```

---

## 4. Cloud Builds (MacBook 4GB RAM Friendly)

Open **GitHub → Actions** and click **Run workflow** (or push a version tag `v1.0.1`):
- **`Continuous Verification`**: Runs automatically on every push/PR — tests Web, TypeScript, Cloud Functions security, Dev System, Firestore Emulator rules, and Android unit tests.
- **`Cloud Android APK & AAB Release Build`**: Produces downloadable **Debug APK**, **Signed Release APK**, and **Google Play `.aab`**.
- **`Cloud iOS IPA Archive & TestFlight Build`**: Runs on Apple cloud `macos-latest` hardware — compiles React+TS, syncs Capacitor iOS, exports signed **`.ipa`**, and optionally submits to **TestFlight**.
- **`Web Production Build & Firebase Hosting Deploy`**: Builds `web/dist` and deploys HTTPS SPA to Firebase Hosting.

---

## 5. Version Management & Rollback / Restore

### Bump Version Across All Platforms
```bash
# Bug Fix (1.0.0 -> 1.0.1, versionCode 1 -> 2)
node scripts/version-manager.mjs bump patch --type="Bug Fix" --note="Fixed playback edge case"

# New Feature (1.0.1 -> 1.1.0, versionCode 2 -> 3)
node scripts/version-manager.mjs bump minor --type="New Feature" --note="Added playlist queue"

# Design / Security Upgrade with explicit label
node scripts/version-manager.mjs bump 1.2.0 --type="Design Upgrade" --note="Refined Watch UI"
node scripts/version-manager.mjs bump 1.3.0 --type="Security Upgrade" --note="Hardened session checks"

# Major Release (2.0.0)
node scripts/version-manager.mjs bump major --type="Major Update" --note="NOVA 2.0 release"
```

### Automatic Backup & Restore Any Older Version
- Every Sunday (and manually anytime), `.github/workflows/backup-snapshot.yml` creates a timestamped Git tag (`backup/vX.Y.Z-YYYYMMDD-HHMMSS`) and uploads a 90-day `.tar.gz` full source archive artifact.
- **Restore to a previous tag or release anytime**:
  ```bash
  git fetch --tags
  git tag -l                          # View all v* releases & backup/* snapshots
  git checkout -b restore/from-1.0.0 v1.0.0
  # Or safely revert a single bad commit without losing history:
  git revert <commit-sha>
  ```
