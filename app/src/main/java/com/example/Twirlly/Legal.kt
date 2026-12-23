package com.example.twirlly

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// BEFORE PUBLISHING: replace the three placeholders below and have a qualified lawyer review both documents
// for the countries where you operate (EU/UK GDPR, California CCPA, COPPA, app-store and AdMob requirements).
const val LEGAL_ENTITY = "Twirlly"
const val LEGAL_ADDRESS = "https://twirlly-ui-layout.netlify.app"
const val GOVERNING_LAW = "the country where Twirlly's operator is established"
const val SUPPORT_EMAIL = "samsungacom249@gmail.com"

const val PRIVACY_POLICY = """PRIVACY POLICY
Effective date: November 17, 2026

1. WHO WE ARE
${LEGAL_ENTITY} ("Twirlly", "we", "us") makes the Twirlly app for creating, editing and watching short videos. Questions about this policy: ${SUPPORT_EMAIL}.

2. WHAT WE STORE
Account: your email address and how you sign in (Google or email and password). Passwords are handled by Google Firebase Authentication. Twirlly never sees or stores your password, and we never see your Google password.
Profile: your name, username, bio and privacy setting. Other signed-in people can see your name, username, bio and badge.
Your content: your posts and drafts (as edits that point to files in your gallery), stories, playlists, favorites, blocked list, rewards and settings. This is saved in your own private space online and on your phone. Nobody else can read it.
Kids mode: the PIN is stored only as a salted, scrambled value, never the PIN itself.
Your gallery photos and videos are not copied by Twirlly. A post only remembers where the file is on your phone.

3. WHERE IT IS KEPT AND HOW IT IS PROTECTED
Your online data is kept with Google Firebase (Google Cloud). It travels encrypted (HTTPS) and is encrypted where it is stored. Security rules allow only you to read or write your private data. Firebase App Check helps make sure requests come from the real Twirlly app. Only accounts with a confirmed email can save data online.
We do not use advertising, tracking or analytics tools in the app, and we do not sell your information.

4. PERMISSIONS
Photos and videos: you choose the files in the system picker. Camera and microphone: used on the LIVE screen and for voice-overs. Notifications: used to tell you when something happens in the app. Internet: used to sign in and save your data. You can turn each permission off in your phone settings.

5. SHARING
We share something only when you press Share, and then it goes to the app you choose. Your public profile details can be seen by other signed-in people. We may disclose information if the law requires it.

6. YOUR CONTROL
You can edit your profile (name and username can change once every 7 days), export your data, log out (this clears the phone, your data stays in your account), or delete your account in Settings. Deleting your account removes your account, username, profile and everything saved online, and clears this phone. Copies in Firebase backups are removed on Firebase's normal schedule.
If you use Twirlly as a guest, your data stays only on your phone and is deleted when you log out or uninstall the app.

7. KIDS MODE AND CHILDREN
Twirlly is not for children under 13. Kids mode locks create, LIVE, settings and profile editing behind a PIN. Three wrong PINs lock it for a while. If the PIN is forgotten, the account owner can reset it after confirming the account password or Google account.

8. SECURITY
We use encrypted connections, private storage rules, confirmed emails, limits on wrong tries and checks that requests come from the real app. No system is perfectly secure, so please use a strong password and keep your phone locked.

9. KEEPING DATA
We keep your data while your account exists. After you delete it, we remove it as described above.

10. CHANGES
We may update this policy. The effective date at the top shows the latest version.

11. CONTACT
${LEGAL_ENTITY}
${LEGAL_ADDRESS}
Email: ${SUPPORT_EMAIL}"""

const val TERMS = """TERMS OF SERVICE
Effective date: November 6, 2026

1. ACCEPTING THESE TERMS
By using Twirlly you agree to these Terms. If you do not agree, please do not use the app.

2. WHO CAN USE TWIRLLY
You must be at least 13 years old, and old enough in your country to agree to these Terms.

3. YOUR CONTENT
You own the photos, videos, music and text you use. You are responsible for having the right to use them. Do not use Twirlly for content that is illegal, hateful, harassing, violent, sexual involving minors, misleading, or that copies other people's work without permission. Be careful with music: only use songs you are allowed to use.

4. USING THE APP
Twirlly is provided for personal use. Do not copy, reverse engineer, sell or misuse the app, and do not try to break its security.

5. PREMIUM
Premium unlocks extra tools, stickers and colours. In this version Premium can be switched on for testing. When paid subscriptions are added through Google Play, the price, renewal and refund rules shown by Google Play will apply, and you can cancel in Google Play at any time.

6. LIVE
The LIVE screen lets you try your camera, microphone, effects and chat. If live streaming to other people is added later, extra community rules will apply and we will show them to you first.

7. ENDING USE
You can stop using Twirlly at any time by deleting the app. We may remove features or end the service with reasonable notice where possible.

8. NO WARRANTY
Twirlly is provided "as is" and "as available". We do not promise that it will always work, be free of errors, or keep your data safe if your phone is lost or reset.

9. LIMIT OF LIABILITY
To the extent allowed by law, ${LEGAL_ENTITY} is not responsible for indirect or accidental losses, or for loss of content, arising from your use of the app.

10. CHANGES
We may change these Terms. If you keep using Twirlly after a change, you accept the new Terms.

11. GOVERNING LAW
These Terms are governed by ${GOVERNING_LAW}.

12. CONTACT
${LEGAL_ENTITY}
${LEGAL_ADDRESS}
Email: ${SUPPORT_EMAIL}"""


const val LICENSES = """OPEN-SOURCE SOFTWARE LICENSES
AND THIRD-PARTY COMPONENT ACKNOWLEDGEMENTS

DOCUMENTATION AND SOFTWARE ATTRIBUTION

This document provides acknowledgements and licensing information for open-source software, development frameworks, libraries, and third-party components incorporated into the Android application development environment.

The software components identified below are maintained by their respective authors, organizations, contributors, and open-source development communities.

Each component remains subject to its original copyright notices, licensing conditions, redistribution requirements, and applicable intellectual property rights.

--------------------------------------------------

1. KOTLIN PROGRAMMING LANGUAGE

Project: Kotlin
Primary Developer: JetBrains
License: Apache License, Version 2.0
Official Website: https://kotlinlang.org/
Source Repository: https://github.com/JetBrains/kotlin

Kotlin is a statically typed, modern programming language used for Android application development.

It provides the programming foundation for application implementation, business logic, data structures, functional operations, asynchronous execution, and integration with Android framework APIs.

Relevant Kotlin technologies and development capabilities include:

- Kotlin language syntax and type system.
- Null-safety mechanisms.
- Extension functions.
- Data classes and sealed classes.
- Higher-order functions.
- Lambda expressions.
- Coroutines and asynchronous programming.
- Collection processing.
- Java interoperability.
- Kotlin standard library.
- Structured concurrency.

The Kotlin compiler, standard library, and associated components are distributed under their respective licensing terms.

--------------------------------------------------

2. ANDROID JETPACK AND ANDROIDX

Project: Android Jetpack
Developer: Google and AndroidX contributors
License: Apache License, Version 2.0
Official Documentation:
https://developer.android.com/jetpack

Android Jetpack is a collection of libraries designed to support modern Android application architecture and development.

AndroidX provides compatibility libraries, application architecture components, user-interface infrastructure, lifecycle management, and other development utilities.

The following AndroidX technologies are acknowledged:

2.1 JETPACK COMPOSE

Project: AndroidX Jetpack Compose
License: Apache License 2.0

Jetpack Compose is a declarative user-interface toolkit for Android.

It provides composable functions, reactive interface rendering, state management integration, and reusable UI components.

Development capabilities include:

- Composable UI functions.
- Composition and recomposition.
- Modifier-based interface configuration.
- Declarative component rendering.
- State-driven UI updates.
- Layout composition.
- UI interaction handling.
- Material Design integration.
- Navigation between interface states.
- Responsive interface construction.

2.2 ANDROIDX ACTIVITY

Project: AndroidX Activity
License: Apache License 2.0

Provides integration between Android activities and modern Android application components.

It supports activity lifecycle operations, system navigation, activity result handling, and integration with Jetpack Compose.

2.3 ANDROIDX LIFECYCLE

Project: AndroidX Lifecycle
License: Apache License 2.0

Provides lifecycle-aware application components and utilities.

It supports lifecycle observation, state management, lifecycle-aware operations, and integration with application architecture components.

2.4 ANDROIDX CORE

Project: AndroidX Core
License: Apache License 2.0

Provides compatibility utilities and extensions for Android platform functionality.

It supports access to Android framework capabilities through standardized APIs and compatibility implementations.

2.5 ANDROIDX FOUNDATION

Project: Compose Foundation
License: Apache License 2.0

Provides fundamental Compose interface elements and layout infrastructure.

Its functionality includes layout composition, scrolling, gestures, interaction handling, drawing, and foundational UI components.

2.6 ANDROIDX MATERIAL 3

Project: Compose Material 3
License: Apache License 2.0

Provides Material Design 3 components and theming infrastructure for declarative Android interfaces.

It includes interface components, color schemes, typography, shapes, surfaces, dialogs, navigation elements, and interaction components.

--------------------------------------------------

3. ANDROID CAMERAX

Project: CameraX
Developer: Google
License: Apache License 2.0
Official Documentation:
https://developer.android.com/media/camera/camerax

CameraX is an Android Jetpack library that simplifies camera integration and device-compatible camera functionality.

It provides camera-related development interfaces and supports integration with Android camera hardware.

Relevant technical components include:

- ProcessCameraProvider.
- CameraSelector.
- Preview.
- ImageCapture.
- ImageAnalysis.
- Camera lifecycle binding.
- Camera configuration.
- Camera use-case management.

CameraX is distributed under its applicable open-source licensing conditions.

--------------------------------------------------

4. ANDROID MEDIA3 AND EXOPLAYER

Project: AndroidX Media3
Developer: Google
License: Apache License 2.0
Official Documentation:
https://developer.android.com/media/media3

Media3 is an Android multimedia framework providing APIs for media playback and related media application functionality.

ExoPlayer is the media player implementation available through the Media3 ecosystem.

Relevant development components include:

- ExoPlayer.
- Player interface.
- MediaItem.
- MediaSource.
- Media playback state management.
- Playback controls.
- Media session integration.
- Audio and video playback.
- Media format handling.
- Player event listeners.
- Playback lifecycle management.

These components provide reusable multimedia infrastructure for Android development.

The individual Media3 modules are subject to their applicable licensing terms.

--------------------------------------------------

5. COIL IMAGE LOADING LIBRARY

Project: Coil
License: Apache License 2.0
Source Repository:
https://github.com/coil-kt/coil

Coil is an image-loading library designed for Kotlin and Android applications.

It provides asynchronous image loading and integration with Android interface frameworks.

Relevant capabilities include:

- Asynchronous image requests.
- Image loading and rendering.
- Image caching.
- Memory-efficient image handling.
- Request management.
- Image decoding.
- Compose image integration.
- Loading-state management.
- Error-state handling.

Coil is distributed under the Apache License 2.0.

--------------------------------------------------

6. ANDROID APPLICATION DEVELOPMENT COMPONENTS

The Android development environment also relies on platform development infrastructure and build-system components.

These include:

6.1 ANDROID SDK

The Android Software Development Kit provides development interfaces, platform APIs, build utilities, and tooling required for Android application compilation and integration.

6.2 ANDROID GRADLE PLUGIN

The Android Gradle Plugin provides Android-specific build configuration, resource processing, compilation integration, packaging, and build variant management.

6.3 GRADLE BUILD SYSTEM

Gradle provides an automated build and dependency management environment.

It supports build configuration, task execution, dependency resolution, project configuration, and software packaging.

6.4 ANDROID MANIFEST

The AndroidManifest.xml file defines essential Android application configuration, including application components, permissions, package-related metadata, and platform integration declarations.

6.5 ANDROID RESOURCE SYSTEM

The Android resource system manages application resources such as layouts, drawable assets, strings, colors, themes, and other packaged resources.

These Android development components are acknowledged separately from third-party open-source runtime libraries. Their individual licensing and distribution conditions apply.

--------------------------------------------------

7. THIRD-PARTY DEPENDENCIES

Android application development may involve direct and transitive dependencies.

A direct dependency is explicitly declared in a project build configuration.

A transitive dependency is introduced through another dependency and may be required for its internal functionality.

The complete dependency graph can therefore contain additional software components beyond those explicitly referenced in the application's source files.

The licensing requirements of each resolved dependency must be evaluated independently.

Dependency versions, artifact coordinates, repository sources, and applicable licenses should be verified against the actual Gradle dependency configuration and resolved build graph.

No third-party dependency is assumed to be covered by a single universal license.

--------------------------------------------------

8. COPYRIGHT AND INTELLECTUAL PROPERTY

All third-party software remains the property of its respective copyright holders.

The acknowledgement of a software component does not transfer copyright ownership, trademarks, patents, or other intellectual property rights to the application developer.

Project names, trademarks, logos, and product names belong to their respective owners.

References are provided solely for software identification, development documentation, and licensing acknowledgement.

--------------------------------------------------

9. APACHE LICENSE, VERSION 2.0

Several open-source components identified in this document are distributed under the Apache License, Version 2.0.

The Apache License 2.0 provides permissions and conditions relating to:

- Reproduction of licensed software.
- Distribution of original software.
- Modification and derivative works.
- Copyright notice preservation.
- Patent license provisions.
- Redistribution requirements.
- Inclusion of applicable license information.
- Attribution and NOTICE file requirements where applicable.

Redistribution must comply with the original license conditions.

The complete and authoritative license text is available at:

https://www.apache.org/licenses/LICENSE-2.0

--------------------------------------------------

10. OPEN-SOURCE LICENSE COMPLIANCE

The use and distribution of third-party software requires appropriate attention to licensing obligations.

Relevant compliance considerations include:

- Maintaining applicable copyright notices.
- Preserving required attribution information.
- Including required license documentation.
- Reviewing dependency licensing conditions.
- Identifying license changes between dependency versions.
- Respecting redistribution requirements.
- Reviewing transitive dependencies.
- Maintaining applicable NOTICE files.
- Respecting third-party intellectual property rights.

The licensing requirements of individual dependencies must be assessed according to their actual distribution terms.

--------------------------------------------------

11. THIRD-PARTY SOFTWARE MODIFICATIONS

Where an open-source component is modified, the applicable license conditions concerning modified files and derivative works must be respected.

Changes to third-party software do not automatically transfer ownership of the original software.

Original copyright notices and applicable attribution information must be retained as required by the relevant license.

Any independently developed application code remains separate from the ownership of incorporated third-party components.

--------------------------------------------------

12. LICENSE INFORMATION AND UPDATES

The dependencies used within the Android application may change during development.

Software libraries may be upgraded, replaced, removed, or introduced as part of application maintenance and feature development.

Consequently, this document may be revised to reflect the actual third-party components included in subsequent releases.

The final distributed application should retain accurate licensing information corresponding to its resolved dependency versions.

--------------------------------------------------

13. ACKNOWLEDGEMENTS

Acknowledgement is given to the developers, contributors, maintainers, organizations, and open-source communities responsible for the software technologies referenced in this document.

Their contributions to programming languages, Android development frameworks, multimedia infrastructure, image processing, application architecture, and software engineering provide valuable foundations for modern application development.

All acknowledged projects retain their respective ownership and licensing arrangements.

--------------------------------------------------

14. LEGAL DISCLAIMER

This document provides general third-party software acknowledgements and licensing information.

It is not a replacement for the original license agreements.

The original license text and applicable copyright notices take precedence over this summary.

Each component remains governed by its respective license.

Users and distributors of third-party software are responsible for complying with the applicable licensing requirements.

--------------------------------------------------

END OF OPEN-SOURCE SOFTWARE ACKNOWLEDGEMENTS

Project: Twirlly
Application Package: com.example.twirlly
Platform: Android
Primary Development Language: Kotlin
Interface Framework: Jetpack Compose
Build System: Gradle
Dependency Management: Gradle

Third-party software remains the property of its respective copyright holders.

All rights and licensing conditions are reserved by their respective owners."""

@Composable
fun LegalDialog(kind: String, onDismiss: () -> Unit) {
    val title = when (kind) {
        "privacy" -> "Privacy Policy"
        "terms" -> "Terms of Service"
        else -> "Open-source licenses"
    }
    val body = when (kind) {
        "privacy" -> PRIVACY_POLICY
        "terms" -> TERMS
        else -> LICENSES
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(8.dp)) {
                    Text(body, fontSize = 14.sp, lineHeight = 21.sp)
                }
            }
        }
    }
}
