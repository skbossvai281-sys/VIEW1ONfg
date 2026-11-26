# VIEW1ON / NOVA — Multi-Platform Social Media & Native Video Editor

VIEW1ON (NOVA Studio) combines a **native Android Jetpack Compose + Media3 Transformer** application (`/app`) and a **React + TypeScript + Capacitor** web/hybrid client (`/web`) backed by a shared **Firebase** project (`view1on`).

## Architecture Overview

- `app/` — Installable Android APK (`com.view1on`) featuring:
  - **NOVA Video Editor (`com.example.editor.*`, `VideoEditorScreen`, `VideoEditorViewModel`)** powered by **Jetpack Media3 (`media3-transformer`, `media3-effect`, `media3-exoplayer`)**:
    - Video selection via Android Photo Picker (`PickVisualMedia`) & Camera recording (`CaptureVideo`, runtime `CAMERA` permission).
    - Non-destructive multi-clip **Trim**, **Split at Playhead**, **Merge Clips**, **Reorder**, and **Delete**.
    - Aspect Ratios (**9:16**, **16:9**, **1:1**), **Crop** (`Crop`), **Rotate 90°**, and **Flip H/V** (`ScaleAndRotateTransformation`).
    - **8 Visual Filters** plus **Brightness, Contrast, Saturation, Color Hue** shaders (`Brightness`, `Contrast`, `HslAdjustment`, `RgbFilter`).
    - **Slow Motion (0.25x–0.75x)** & **Fast Motion (1.5x–3.0x)** (`SpeedProvider`).
    - Draggable **Text Overlays**, **Stickers**, and **Watermark** composited via Media3 `OverlayEffect` + `BitmapOverlay`.
    - **Music Track Mixer** + **Original Audio Volume / Mute** (`VolumeAudioProcessor`).
    - **Thumbnail Picker & Playhead Frame Capture**.
    - **720p / 1080p H.264/AAC MP4 Export** with real-time progress, **Cancel Export**, **Preview Final Video**, **Save to Device Gallery** (`MediaStore.Video.Media` scoped storage), and **Publish to NOVA Home Feed** (Firebase Storage + Cloud Firestore).
  - Full Social Feed, Shorts, Watch Player, Channel System, Upload Studio, Notifications, Search, Profile, and Admin Control Panel.
- `web/` — React 19 + TypeScript + Vite + **Capacitor (`com.view1on`)** mobile-first web app with `VideoEditorStudio.tsx`, `novaVideoEditor.ts` (Capacitor `NovaVideoEditor` bridge + Web Canvas/WebAudio/MediaRecorder engine), and Firebase Web SDK integration.
- `firestore.rules`, `storage.rules`, `database.rules.json`, `functions/index.js` — Shared zero-trust security rules and Cloud Functions.

---

## Building the Installable Android APK

### Option 1: AI Studio / Native Android Gradle APK (`app/`)
1. **Debug APK** (via command line or AI Studio Build/Export menu):
   ```bash
   gradle :app:assembleDebug
   ```
   Output APK: `app/build/outputs/apk/debug/app-debug.apk`
2. **Release APK / Play App Bundle (AAB)**:
   - Configure signing environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) or use AI Studio **Settings → Generate APK/AAB**.
   - Run:
     ```bash
     gradle :app:assembleRelease
     gradle :app:bundleRelease
     ```

### Option 2: Web + Capacitor Android Packaging (`web/`)
1. Configure Firebase Web SDK keys in `web/.env` (copy from `web/.env.example`):
   ```env
   VITE_FIREBASE_API_KEY=...
   VITE_FIREBASE_AUTH_DOMAIN=view1on.firebaseapp.com
   VITE_FIREBASE_PROJECT_ID=view1on
   VITE_FIREBASE_STORAGE_BUCKET=view1on.firebasestorage.app
   VITE_FIREBASE_MESSAGING_SENDER_ID=...
   VITE_FIREBASE_APP_ID=...
   ```
2. Install web dependencies, build production SPA, wire the native Media3 plugin, and build the APK (see `web/APK_BUILD_GUIDE.md` for full plugin copy steps):
   ```bash
   cd web
   npm install
   npm run build
   npx cap add android   # first time only
   # Copy web/capacitor-plugins/android/* into web/android/app/
   npx cap sync android
   cd android && ./gradlew assembleDebug
   ```
   Output APK: `web/android/app/build/outputs/apk/debug/app-debug.apk` (or `npx cap open android` for signed Release APK / AAB).

## Running Verification Tests

- **Full Android Unit, Robolectric & Firebase Emulator Test Suite**:
  ```bash
  firebase emulators:exec --only auth,firestore --project demo-no-project "gradle :app:testDebugUnitTest"
  ```
- **Firestore Security Rules Tests**:
  ```bash
  firebase emulators:exec --only firestore --project demo-no-project "FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 node --test firestore.test.js"
  ```
- **Universal Dev System, Security Hygiene & Version Sync Tests**:
  ```bash
  node scripts/version-manager.mjs check
  node scripts/security-check.mjs
  node --test functions/security.test.js web/watchFeed.test.mjs web/editor.test.mjs scripts/devSystem.test.mjs
  ```

---

## Universal Development, Cloud Builds & Multi-Platform Releases

- **Universal Editing & Cloud Build Handbook**: See [`DEVELOPMENT_SYSTEM.md`](./DEVELOPMENT_SYSTEM.md)
- **Future AI `"Update My App"` Protocol**: See [`AGENTS.md`](./AGENTS.md)
- **iOS Archive & TestFlight Guide**: See [`web/IOS_BUILD_GUIDE.md`](./web/IOS_BUILD_GUIDE.md)
- **Release Version History**: See [`CHANGELOG.md`](./CHANGELOG.md) and [`version.json`](./version.json)

