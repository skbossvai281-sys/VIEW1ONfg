# Changelog

All notable releases of **VIEW1ON / NOVA** across **Website**, **Android**, and **iOS** are tracked in this file.

## Versioning Policy

- `1.0.0` — Initial Release
- `1.0.1` — Bug Fix (`patch`)
- `1.1.0` — New Feature (`minor`)
- `1.2.0` — Design Upgrade (`minor`)
- `1.3.0` — Security Upgrade (`minor`)
- `2.0.0` — Major Update (`major`)
- `androidVersionCode` and `iosBuildNumber` increment strictly on every release.

---

## [1.0.0] - 2026-11-24 — Initial Release

### Added & Verified
- **Central Multi-Platform Monorepo**: Unified native Android (`app/`), React + TypeScript + Capacitor Web/Android/iOS (`web/`), and Firebase Cloud Functions + Security Rules (`functions/`, `firestore.rules`, `database.rules.json`, `storage.rules`).
- **Video & Social Core**: YouTube-style Home Feed, Watch Screen with Media3 + HTML5 fallback playback, Shorts feed, Upload System with Cloudinary signed delivery + Firebase Storage fallback, Creator Channels, Notifications, Search, and Role-Gated Admin Console.
- **Security Hardening**: Zero-trust Firestore/RTDB/Storage rules, non-anonymous auth enforcement, App Check integration, WAF/anti-replay/step-up protection, and SSRF/XSS/malware scanning.
- **Universal Cloud Development & CI/CD**: Automated GitHub Actions verification, Cloud Android APK/AAB signing, Cloud macOS iOS `.ipa` + TestFlight archiving, Firebase Hosting deployment, and versioned repository backups.
