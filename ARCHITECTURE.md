# VIEW1ON — Multi-Platform Social Media & Video Platform Architecture

## 1. Shared Multi-Platform Architecture

VIEW1ON operates as a unified cross-platform ecosystem backed by a single Firebase project (`view1on`):

| Layer | Web & Capacitor Shell (`/web`) | Native Android Runtime (`/app`) | Shared Backend (`/firebase*`, `/functions`) |
|---|---|---|---|
| **Framework** | React 19 + TypeScript + Vite | Kotlin + Jetpack Compose + Material 3 + Media3 | Firebase Auth, Cloud Firestore, RTDB, Storage, Cloud Functions |
| **Packaging** | Responsive SPA + Capacitor (`com.view1on`) | Native Android Gradle APK/AAB (`com.view1on`) | `firestore.rules`, `database.rules.json`, `functions/index.js` |
| **Design System** | CSS Variables (`tokens.css`) + `designSystem.ts` + `PremiumUI.tsx` | `Color.kt`, `Theme.kt`, `Type.kt`, `PremiumDesignSystem.kt` | Shared visual identity: Dark Black, Deep Purple, Electric Blue, Glassmorphism |
| **Authentication** | Firebase Auth Web SDK (Email + Google) | Firebase Auth + Jetpack `CredentialManager` | Shared UID, Email Verification, Server-verified Admin claims/records |

> **Environment Note**: Inside this AI Studio Android container, Gradle (`compile_applet`) builds and runs the native Kotlin/Jetpack Compose APK in `/app/`. The `/web/` workspace houses the shared React + TypeScript + Capacitor source tree connected to the exact same Firebase project (`view1on`) and Firestore schema so web deployments and external Capacitor builds share identical UI tokens, security rules, and data contracts.

---

## 2. Folder Structure

```text
.
├── ARCHITECTURE.md                  # Master architecture & stage roadmap
├── firebase.json                    # Firebase project & emulator config
├── firebase-blueprint.json          # Canonical Firestore collection schema
├── firestore.rules                  # Zero-trust Firestore security rules
├── firestore.test.js                # 15+ Firestore rules emulator tests
├── database.rules.json              # Realtime Database security rules
├── functions/                       # Firebase Cloud Functions (Node.js)
│   ├── index.js
│   └── package.json
│
├── web/                             # React + TypeScript + Capacitor Web App
│   ├── package.json
│   ├── tsconfig.json
│   ├── vite.config.ts
│   ├── capacitor.config.ts          # Capacitor Android wrapper config (com.view1on)
│   ├── index.html
│   └── src/
│       ├── main.tsx
│       ├── App.tsx
│       ├── styles/
│       │   ├── tokens.css           # Stage 1 CSS variables (Dark Black / Deep Purple / Electric Blue)
│       │   └── design-system.css    # Glassmorphism, gradients, neon glow, responsive layout
│       ├── theme/
│       │   └── designSystem.ts      # Typed tokens & motion preferences
│       ├── components/
│       │   ├── ui/
│       │   │   └── PremiumUI.tsx    # GlassCard, GradientButton, NeonBadge, PremiumBackdrop
│       │   └── motion/              # (Stage 2) Reusable 35-preset animation system
│       ├── services/                # (Stage 3+) Firebase Auth, Firestore, Storage
│       └── features/                # (Stage 4+) Feed, Video/Shorts, Upload, Profile, Admin
│
└── app/                             # Native Android Gradle Application (Kotlin + Compose)
    └── src/main/java/com/example/
        ├── MainActivity.kt
        ├── data/
        │   ├── model/               # Firestore models (UserProfile, CreatorChannel, Video, Post, etc.)
        │   ├── remote/              # Cloudinary & error unwrapping
        │   ├── repository/          # Firebase Auth, Video, Channel, Admin & Security repos
        │   └── security/            # App Check, DeviceSecurityTracker, LoginAttemptGuard
        └── ui/
            ├── theme/
            │   ├── Color.kt         # Stage 1 Dark Black / Deep Purple / Electric Blue tokens
            │   ├── Type.kt          # Outfit + Plus Jakarta Sans + JetBrains Mono scale
            │   ├── Theme.kt         # M3 Dark/Light ColorScheme + View1onThemeTokens
            │   └── PremiumDesignSystem.kt # GlassCard, GradientButton, NeonBadge, Backdrop
            ├── components/          # Shared Compose components
            ├── navigation/          # Type-safe Compose Navigation routes
            ├── screens/             # Auth, Feed, Shorts, Watch, Upload, Channel, Profile, Admin
            └── viewmodel/           # MVVM ViewModels & StateFlows
```

---

## 3. Staged Delivery Plan

- **Stage 1 (Current):** Project Architecture, Folder Structure, & Premium UI Design System (Dark Black, Deep Purple, Electric Blue, Glassmorphism cards, Gradient Purple/Blue buttons, Neon glow, Typography, Responsive grid).
- **Stage 2:** Complete Reusable Global Animation System (35 presets across Framer Motion + Jetpack Compose + `prefers-reduced-motion` accessibility).
- **Stage 3:** Shared Firebase Configuration (`web/src/services/firebase.ts` synced with `app/google-services.json` & `firestore.rules`).
- **Stage 4:** Authentication System (Login, Signup, Forgot Password, Email Verification, Session Persistence, User Role = `"User"`).
- **Stage 5–10:** Home Feed, Video/Shorts Feed, Media Upload, Likes & Comments, Follow/Profile/History/Saved, & Role-Verified Admin Dashboard.
- **Stage 11–14:** Capacitor Android Integration, Responsive Web Optimization, Security Hardening (`firestore.rules` + Cloud Functions), and Full Verification.
