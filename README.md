✨ Twirlly

Create. Edit. Share.

<p align="center">
  <img src="https://img.shields.io/badge/TWIRLLY-Creativity%20Without%20Limits-ff2d87?style=for-the-badge" />
  <img src="https://img.shields.io/badge/ANDROID-KOTLIN-3DDC84?style=for-the-badge&logo=android&logoColor=white" />
  <img src="https://img.shields.io/badge/BUILD-GRADLE-02303A?style=for-the-badge&logo=gradle&logoColor=white" />
  <img src="https://img.shields.io/badge/BACKEND-FIREBASE-FFCA28?style=for-the-badge&logo=firebase&logoColor=black" />
</p><p align="center"><strong>One creative space. Endless possibilities.</strong></p><p align="center">
Discover creators, make and edit content, share moments, explore entertainment and connect with a community.
</p><p align="center">
  <a href="https://twirlly-75313.web.app/"><strong>🌐 TWIRLLY WEBSITE</strong></a>
  •
  <a href="https://github.com/alectryonvanguard-netizen/Twirlly-/actions"><strong>⚙️ BUILD HISTORY</strong></a>
  •
  <a href="LIVEKIT_SETUP.md"><strong>🔴 LIVEKIT SETUP</strong></a>
</p>---

🌍 About Twirlly

Twirlly is an evolving social-creative platform that brings content discovery, creator tools, entertainment and community features together.

The project includes a native Android application, a companion web experience and Firebase-backed cloud services.

Development is ongoing, so the availability of individual features depends on implementation and backend configuration.

📱 Platform Components

Component| Location| Purpose
Native Android app| "app/"| Main Kotlin application
Companion website| "web/"| Browser-based experience
Cloud Functions| "functions/"| Server-side Firebase operations
Firebase configuration| "firebase/"| Database rules and configuration
GitHub Actions| ".github/workflows/"| Automated builds and deployment

Android Application

The Android app uses Kotlin, Jetpack Compose and AndroidX libraries.

Its source is organized into feature-focused files:

- App and accounts: MainActivity, Auth, FirebaseAuthProviders, WelcomeScreen, UserScreens, Verify.
- Feed and discovery: FeedScreen, BrowseScreens, RemoteContent, ProfileScreens.
- Creator tools: Studio, StudioScreen, Media, Export, Renderer, Watermark, EmojiPick.
- Community: Inbox, Comments, Communities, ShareSheet, Push.
- Entertainment: Drama, StoriesWidget, StoriesConfigActivity.
- LIVE: LiveScreen, LiveExtras, LiveKitRoomSession.
- Cloud and payments: Cloud, CloudChart, CloudPay, CloudShare, Billing.
- Safety: Safety, Wellbeing, Legal, SettingsScreen, AccountBannedScreen.
- Additional experiences: Ads, AiLabel, Translate, Rewards, Premium, Shop, MiniApps, ChartTheme and widget-related modules.

These filenames describe the current source layout; they do not imply every feature is complete or production-ready.

Companion Web Experience

The "web/" directory contains:

- "index.html" — web application entry point.
- "app.js" — browser-side application logic.
- "style.css" — interface styling.
- "manifest.webmanifest" — web app configuration.
- "sw.js" — service-worker file.
- "icon-192.png" and "icon-512.png" — application icons.
- "assetlinks.json" — Android app association.
- "robots.txt" — crawler instructions.

The web source includes account access, profiles, search, posts, comments, likes, following, content viewing, creation tools, rewards and support pages.

Website: https://twirlly-75313.web.app/

🎬 Creative and Social Experiences

- Discover: For You and Following feeds, creator discovery and content browsing.
- Create and edit: Multi-track editing direction with clips, text, visual effects, audio, voice-over, transitions and export tools.
- Share: Video and image posts, profiles and social interactions.
- Stories and drama: Temporary stories and episode-oriented entertainment.
- Community: Comments, inbox, communities, follows and sharing.
- LIVE: LiveKit-based room and token infrastructure.
- Personalization: Settings, wellbeing, safety and account management.

🔴 LIVE Infrastructure

Twirlly integrates the LiveKit Android SDK and Firebase callable-function token service.

The "functions/" directory currently defines:

- "startLiveKitRoom" — creates or claims a LIVE room for its host.
- "joinLiveKitRoom" — issues a viewer token with publishing disabled.
- "endLiveKitRoom" — lets the host mark a room as ended.

The service checks for verified accounts and keeps LiveKit credentials server-side using Firebase Secret Manager.

Setup instructions: "LIVEKIT_SETUP.md" (LIVEKIT_SETUP.md)

The SDK and token functions are present, with further integration into the main LIVE interface still required.

☁️ Backend and Services

Technology| Role
Firebase Authentication| Account sign-in
Cloud Firestore| Application data
Firebase Storage| Media storage integration
Firebase Cloud Functions| Server-side operations
LiveKit| Real-time audio/video
GitHub Actions| Automated builds and deployment

Firebase project: "twirlly-75313"

🧰 Technology Stack

Area| Technology
Android language| Kotlin
Android UI| Jetpack Compose
Build system| Gradle
Android media| AndroidX Media3
Camera| CameraX
Image loading| Coil
Widgets| AndroidX Glance
Translation| Google ML Kit
Real-time media| LiveKit
Web| HTML, CSS and JavaScript
Backend| Firebase
Server runtime| Node.js 22
Payments| Google Play Billing
Automation| GitHub Actions

🏗️ Repository Structure

Twirlly-/
├── .github/
│   └── workflows/
│       ├── main.yml
│       └── firebase.yml
├── app/
│   ├── src/main/
│   │   ├── AndroidManifest.xml
│   │   ├── java/com/example/Twirlly/
│   │   │   └── Kotlin feature modules
│   │   └── res/
│   ├── build.gradle.kts
│   └── Android configuration
├── firebase/
│   └── firestore.rules
├── functions/
│   ├── index.js
│   └── package.json
├── web/
│   ├── index.html
│   ├── app.js
│   ├── style.css
│   ├── manifest.webmanifest
│   ├── sw.js
│   └── icons and web assets
├── LIVEKIT_SETUP.md
├── firebase.json
├── build.gradle.kts
├── gradle.properties
├── gradle-wrapper.properties
├── settings.gradle.kts
└── README.md

⚙️ Android Build Configuration

Setting| Value
Application ID| "com.example.twirlly"
Namespace| "com.example.twirlly"
Compile SDK| 35
Minimum SDK| 24
Target SDK| 35
Version code| 5
Version name| 3.0
Java / Kotlin target| 17

Build Locally

Requirements: Android SDK, JDK 17 and compatible Gradle 8.9 environment.

git clone https://github.com/alectryonvanguard-netizen/Twirlly-.git
cd Twirlly-
gradle assembleDebug

Generated APK:

app/build/outputs/apk/debug/app-debug.apk

Firebase Google Services configuration is applied when "app/google-services.json" exists.

🤖 Automated Android Builds

Workflow: ".github/workflows/main.yml"

The Build APK workflow:

1. Checks out the repository.
2. Configures Java 17.
3. Sets up Gradle 8.9.
4. Builds the debug APK.
5. Generates the signing report.
6. Uploads the APK as "Twirlly-debug-apk".

"View GitHub Actions" (https://github.com/alectryonvanguard-netizen/Twirlly-/actions)

☁️ Firebase Deployment

Workflow: ".github/workflows/firebase.yml"

The deployment workflow uses Node.js 22 and the GitHub Actions secret:

"FIREBASE_SERVICE_ACCOUNT"

It checks available deployment components and deploys the configured hosting, functions and Firestore rules to "twirlly-75313".

Storage deployment is conditional on the required rules and opt-in marker files being present.

🔐 Security and Responsible Development

- Keep Firebase service-account credentials and LiveKit secrets private.
- Keep privileged operations on trusted server-side functions.
- Apply and review Firestore and Storage security rules.
- Protect user accounts and generated content.
- Never embed private API secrets in Android code.
- Test third-party integrations and payment flows before production release.
- Respect content ownership and copyright.

🧭 Development Direction

Twirlly is actively evolving.

Current development areas include:

- Improving the native Android experience.
- Expanding creator and media tools.
- Developing social discovery and community experiences.
- Continuing LIVE integration.
- Improving the companion web experience.
- Strengthening backend, privacy and account protection.
- Refining premium, rewards and payment functionality.

This roadmap describes development direction, not a guarantee that every feature is production-ready.

🤝 Project Links

Resource| Link
Twirlly website| https://twirlly-75313.web.app/
GitHub repository| https://github.com/alectryonvanguard-netizen/Twirlly-
Build history| https://github.com/alectryonvanguard-netizen/Twirlly-/actions
LiveKit documentation| "LIVEKIT_SETUP.md" (LIVEKIT_SETUP.md)

---

<p align="center">
<strong>✨ TWIRLLY</strong><br/>
CREATE. EDIT. SHARE.<br/><br/>
Your creativity. Your content. Your community.
</p><sub>Twirlly is an independently developed project under active development. Features and service availability depend on implementation, configuration and deployment status.</sub>
