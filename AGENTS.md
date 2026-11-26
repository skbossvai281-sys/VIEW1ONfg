# VIEW1ON / NOVA — AI Assistant & Safe Update Protocol (`"Update My App"`)

When the project owner says **"Update My App"** (or requests any new feature, UI/UX upgrade, bug fix, security improvement, or platform update) in **Google AI Studio**, **GitHub Codespaces**, **VS Code**, or any other coding tool, follow this mandatory **10-Step Safe Update Protocol**:

## Mandatory 10-Step Update Workflow

1. **Pull & Inspect Latest Main Repository Code**
   - Verify clean workspace and sync from the main GitHub branch (`git fetch origin && git status`).
   - Read `version.json`, `CHANGELOG.md`, `ARCHITECTURE.md`, and affected platform files (`app/`, `web/`, `functions/`, `firestore.rules`).

2. **Create a Backup / Restore Point First**
   - Tag or branch before editing (`git checkout -b update/<short-slug>` or trigger `.github/workflows/backup-snapshot.yml`) so the previous state can be restored at any moment.

3. **Audit Existing Project & Detect Current Version**
   - Run `node scripts/version-manager.mjs check` to verify current SemVer, `androidVersionCode`, and `iosBuildNumber`.
   - Confirm existing features that must remain intact (Auth, Home Feed, Video Upload/Playback, Video Editor, Channels, Notifications, Admin Console).

4. **Implement Requested Changes Across Platforms**
   - Keep **Website (`web/`)**, **Android (`app/` + Capacitor)**, **iOS (Capacitor iOS)**, and **Backend (`functions/` + `firestore.rules`)** aligned cleanly.
   - Never hardcode API keys, signing passwords, `.jks`/`.p8`/`.p12` files, or Firebase Admin secrets in source code.
   - Never modify `signingConfigs` or `buildTypes.*.signingConfig` in `app/build.gradle.kts`, and never modify `debug.keystore*`.

5. **Run Automated Tests**
   - Node suites: `node --test functions/security.test.js web/watchFeed.test.mjs web/editor.test.mjs scripts/devSystem.test.mjs`
   - Firestore Rules + Android Robolectric/Unit suites:
     `firebase emulators:exec --only auth,firestore --project demo-no-project "FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 node --test firestore.test.js && gradle :app:testDebugUnitTest --no-configuration-cache"`

6. **Run Security Audit**
   - Run `node scripts/security-check.mjs` to ensure zero secrets, zero `signInAnonymously()`, and zero unsafe DOM/SSRF/injection regressions.
   - Update `walkthrough.md` when security-sensitive code or rules change.

7. **Verify Database & Rules Compatibility**
   - Cross-check `firebase-blueprint.json`, `firestore.rules`, `database.rules.json`, `storage.rules`, Android `Models.kt`, and Web TypeScript interfaces (`videoWatchService.ts`, `mediaUploadService.ts`).

8. **Verify Multi-Platform Builds**
   - **Android**: `gradle :app:assembleDebug` (or Cloud Actions `android-release.yml` for signed APK & AAB).
   - **Web**: `npm --prefix web run lint:tsc && npm --prefix web run build`.
   - **iOS**: Verify Capacitor iOS sync & `scripts/configure-ios-plist.mjs` (or run Cloud macOS `ios-release.yml` for `.xcarchive` / `.ipa`).

9. **Bump Version & Generate Testing Report + Changelog**
   - Run `node scripts/version-manager.mjs bump <patch|minor|major|X.Y.Z> --type="<Category>" --note="<Summary>"`
     - `1.0.1` — Bug Fix (`patch`)
     - `1.1.0` — New Feature (`minor`)
     - `1.2.0` — Design Upgrade (`minor`)
     - `1.3.0` — Security Upgrade (`minor`)
     - `2.0.0` — Major Update (`major`)
   - Ensure `androidVersionCode` and `iosBuildNumber` incremented strictly.
   - Report ONLY tests and builds that actually ran and passed after the final edit. Never claim an unverified step succeeded.

10. **Request Explicit Owner Approval Before Release**
    - Stop before deploying to production Firebase Hosting/Rules/Functions, pushing a `v*` release tag, publishing to Google Play, or uploading to TestFlight / App Store Connect.
    - Present the exact changelog, test results, and release checklist and wait for explicit owner approval.
