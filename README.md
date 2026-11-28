<div align="center">✨ TWIRLLY

CREATE. EDIT. SHARE.

Your creativity. Your content. Your community.

A short-video and creative social platform bringing together content creation, entertainment, and social interaction.

<br/>"Platform" (https://img.shields.io/badge/Platform-Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
"Language" (https://img.shields.io/badge/Language-Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
"Backend" (https://img.shields.io/badge/Backend-Firebase-FFCA28?style=for-the-badge&logo=firebase&logoColor=black)
"Website" (https://img.shields.io/badge/Website-Available-4285F4?style=for-the-badge&logo=googlechrome&logoColor=white)

<br/>An idea turned into an application, a website, and a growing platform.

</div>---

🌍 About Twirlly

Twirlly is a social entertainment and content creation platform developed with the goal of bringing multiple creative experiences together.

It started with an idea: creating a place where people could share videos, discover creators, edit content, watch stories and drama episodes, and connect with others.

That idea developed into an Android application supported by a companion website and Firebase infrastructure.

<div align="center">🎬 One platform. Multiple experiences.

🎥 Create| 🌎 Discover| 💬 Connect
Make and edit content| Explore videos and creators| Interact with others

</div>---

🚀 Main Features

🎥 01 — Video Feed and Discovery

- For You and Following feeds.
- Discover creators and content.
- Video and image posts.
- Likes and comments.
- Creator profiles.
- Follow and unfollow functionality.
- Navigation between posts and users.

🎨 02 — Creator Studio

A built-in editing experience designed to help creators prepare their content.

Editing tools| Capabilities
🎞️ Timeline| Multi-clip editing
✂️ Clip controls| Trimming, speed, and volume
🎵 Audio| Music and voice-over
✍️ Text| Text, stickers, and emojis
🌈 Visuals| Filters and visual effects
🎬 Animation| Transitions and animations
🎯 Precision| Keyframes and beat markers
📁 Projects| Templates and drafts
📤 Export| Export and publish content

📱 03 — Stories

Share temporary content with the Twirlly community.

- Stories experience.
- 24-hour story availability.
- Content sharing.

🎭 04 — Drama and Episodes

Twirlly includes an entertainment experience for drama series and episodes.

- Drama viewing screens.
- Multiple-episode support.
- Episode navigation.

🔴 05 — LIVE

The Android application includes a LIVE experience with:

- Camera and microphone controls.
- LIVE session timing.
- Virtual gift-related features.
- Camera adjustment controls.

👤 06 — Profiles and Social Interaction

- Profile pictures and banners.
- Profile customization.
- Follow and unfollow.
- Verified-account display support.
- Comments and reactions.
- Blocked-account controls.
- Account and privacy settings.

💎 07 — Premium and Coins

Twirlly includes Premium and coin-related functionality.

- Premium features.
- Coin-related functionality.
- Google Play Billing integration.

Purchases depend on the configured billing products and release environment.

🛡️ 08 — Wellbeing and Account Controls

- Kids Mode controls.
- PIN-related controls.
- Screen-time break reminders.
- Bedtime settings.
- Account management.
- Logout and account deletion controls.

---

🌐 The Twirlly Website

<div align="center">More than an Android application.

The project also includes a companion website.

</div>The website provides a web-based introduction to Twirlly and supports selected account and social experiences.

Website capabilities include:

- 🔐 Account registration and sign-in.
- ✉️ Email verification.
- 🔵 Google sign-in.
- 👤 User profiles.
- 🔎 Username lookup.
- 🎞️ Public post feeds.
- ▶️ Individual post viewing.
- ❤️ Likes and comments.
- 🤝 Follow-related information.
- 🔗 Post-sharing links.

☁️ Website Hosting and Deployment

The website is deployed separately from the Android application using Firebase Hosting.

The repository includes an automated deployment workflow:

"/.github/workflows/firebase.yml"

<details>
<summary><b>⚙️ Deployment information</b></summary>Configuration| Value
Hosting platform| Firebase Hosting
Runtime| Node.js 22
Deployment automation| GitHub Actions
Firebase project| "twirlly-75313"
Required GitHub secret| "FIREBASE_SERVICE_ACCOUNT"

The workflow is configured to deploy the website, Cloud Functions, and Firestore rules.

Successful deployment requires the appropriate Firebase configuration and GitHub Actions secret.

</details>---

🧰 Technology Stack

<div align="center">Area| Technologies
📱 Android| Kotlin, Jetpack Compose
🔥 Backend| Firebase
🌐 Website| HTML, CSS, JavaScript
🔐 Authentication| Firebase Authentication
🗄️ Database| Cloud Firestore
☁️ Hosting| Firebase Hosting
⚙️ Server functions| Firebase Cloud Functions
🛒 Payments| Google Play Billing
🔨 Build system| Gradle
🤖 Automation| GitHub Actions

</div>---

📋 Android Application Information

Property| Configuration
Application| Twirlly
Application ID| "com.example.twirlly"
Minimum SDK| 24
Compile SDK| 35
Target SDK| 35
Version name| 3.0
Version code| 5
Java| 17

<details>
<summary><b>📦 Build the Android application</b></summary>1. Clone or download the repository.
2. Open the project in Android Studio.
3. Install Java 17 and the required Android SDK.
4. Configure the required Firebase files and services.
5. Allow Gradle to synchronize.
6. Build the Android application.

GitHub Actions APK Build

The repository includes:

"/.github/workflows/main.yml"

The workflow builds a debug APK and uploads an artifact named:

"Twirlly-debug-apk"

You can access the generated artifact from a successful workflow run under the repository's Actions section.

</details>---

🗂️ Repository Structure

Twirlly-/
│
├── 📱 app/
│   └── src/main/
│       ├── java/com/example/twirlly/
│       └── AndroidManifest.xml
│
├── 🌐 web/
│   ├── index.html
│   ├── app.js
│   ├── package.json
│   └── manifest.webmanifest
│
├── 🔥 firebase/
│   └── firestore.rules
│
├── ⚙️ .github/
│   └── workflows/
│       ├── main.yml
│       └── firebase.yml
│
├── build.gradle.kts
├── settings.gradle.kts
└── README.md

---

🔄 Development and Future Growth

Twirlly is an evolving project. Its application, website, and backend infrastructure can continue developing independently while supporting the wider platform.

Some features depend on Firebase configuration, server-side services, or external platform configuration. Availability may differ between development and production environments.

---

💡 The Vision Behind Twirlly

Twirlly began as an idea to bring content creation and entertainment together in one platform.

The goal is to create an experience where people can:

- Create and edit their own content.
- Discover videos and creators.
- Share moments through stories.
- Enjoy drama and episodic entertainment.
- Connect with other users.
- Participate in LIVE experiences.

What started as an idea has grown into an Android application, a companion website, and a connected backend project.

<div align="center">---

✨ TWIRLLY

CREATE. EDIT. SHARE.

Built from an idea. Developed into a platform.

<sub>Thank you for visiting the Twirlly project.</sub>

</div>
