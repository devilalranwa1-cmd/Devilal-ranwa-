# Varta — Voice & Video Calling Android App

**Varta** is a modern Android voice and video calling app built with **Kotlin**, **Jetpack Compose**, **Material 3**, **CameraX**, **AudioRecord**, and **Firebase** (Google Sign-In + Cloud Firestore).

## Features

- **Google Sign-In** via Jetpack Credential Manager (`GetSignInWithGoogleOption` + silent auto sign-in).
- **On Varta Directory**: Opt-in non-PII user directory (`discoverable` toggle in Settings) to call other signed-in users.
- **Real-Time Call Signaling**: Firestore-backed call state machine (`RINGING` → `ACCEPTED` / `REJECTED` / `ENDED` / `MISSED`) with an animated **Incoming Call Overlay** (Accept / Decline).
- **Live CameraX Video Preview**: Front and back camera switching, camera on/off toggle, and smooth permission prompts.
- **Live Microphone & Audio Controls**: Real-time `AudioRecord` waveform visualizer, mute/unmute, speakerphone/earpiece routing via `AudioManager`, and `ToneGenerator` DTMF keypad tones.
- **Contacts & Call History**: Cloud-synced private contacts (with favorites, search, photo picker avatars, and native phone dialer shortcut) and filtered call logs (`All`, `Missed`, `Video`, `Voice`).
- **Room Code Sharing**: Generate and share room codes using the Android Sharesheet (`Intent.ACTION_SEND`).
- **Adaptive Material 3 UI**: Edge-to-edge layout, `NavigationBar` on phones and `NavigationRail` on tablets/foldables, custom *Plus Jakarta Sans* + *Inter* typography, Light/Dark/System themes, and custom adaptive launcher icon.

> **Note on media transport:** Cloud Firestore handles authentication, user discovery, call signaling (ring/accept/decline/end), contacts, and history. Live camera and microphone currently run locally on-device via CameraX and AudioRecord; peer-to-peer remote audio/video streaming across devices requires integrating a WebRTC media SDK.

## Tech Stack

- **Language & UI**: Kotlin, Jetpack Compose, Material 3
- **Camera & Audio**: CameraX (`camera2`, `core`, `lifecycle`, `view`), `AudioRecord`, `AudioManager`, `ToneGenerator`
- **Backend & Auth**: Firebase Firestore (named database), Firebase Auth, Jetpack Credential Manager, Google ID
- **Images**: Coil Compose, zero-permission Android Photo Picker (`PickVisualMedia`)
- **Fonts**: Plus Jakarta Sans & Inter (bundled locally in `app/src/main/res/font/`)
- **Testing**: `@firebase/rules-unit-testing` + Node test runner (`firestore.test.js`)

## Getting Started

1. **Clone the repository**
   ```bash
   git clone https://github.com/<your-username>/<your-repo>.git
   cd <your-repo>
   ```

2. **Configure Firebase**
   - Create a Firebase project in the [Firebase Console](https://console.firebase.google.com/).
   - Enable **Authentication → Google Sign-In**.
   - Create a **Cloud Firestore** database and note its database ID.
   - Register your Android app with package name `com.aistudio.vartacall.qrtxmn` (or update `applicationId` in `app/build.gradle.kts`) and add your debug SHA-1/SHA-256 fingerprints.
   - Copy `app/google-services.json.example` or download your real `google-services.json` into `app/google-services.json`.
   - Create `app/src/main/res/values/firebase_applet_config.xml`:
     ```xml
     <?xml version="1.0" encoding="utf-8"?>
     <resources>
         <string name="firestore_database_id" translatable="false">YOUR_DATABASE_ID</string>
     </resources>
     ```

3. **Deploy Firestore Security Rules**
   - Update `firebase.json` with your Firestore database ID.
   - Test locally with the Firestore emulator:
     ```bash
     firebase emulators:start --only firestore --project demo-no-project
     FIRESTORE_EMULATOR_HOST="127.0.0.1:8085" node --test firestore.test.js
     ```
   - Deploy `firestore.rules` to your Firebase project.

4. **Build & Run**
   - Open the project in Android Studio and run on a device or emulator (API 24+), or run:
     ```bash
     ./gradlew :app:assembleDebug
     ```

## Project Structure

```text
app/src/main/java/com/example/
├── MainActivity.kt               # Edge-to-edge host, Auth gate & adaptive navigation
├── audio/CallAudioController.kt  # AudioManager routing, ToneGenerator & AudioRecord RMS meter
├── camera/CameraPreview.kt       # Lifecycle-safe CameraX live preview with lens flip
├── data/                         # Entities, PreferencesStore, Room fallback layer
├── firebase/                     # AuthHelper, CloudModels, FirestoreErrorHandler, VartaCloudRepository
├── ui/
│   ├── components/               # ContactAvatar, info dialog, dialer & share helpers
│   ├── screens/                  # AuthScreen, CallsScreen, ContactsScreen, KeypadScreen,
│   │                             # ActiveCallScreen, IncomingCallOverlay, SettingsSheet
│   └── theme/                    # Luminous Jade Material 3 palette, typography & shapes
└── viewmodel/VartaViewModel.kt   # State management & real-time call signaling coordinator
firestore.rules                   # Zero-trust Firestore security rules
firestore.test.js                 # Local emulator rules test suite
firebase-blueprint.json           # Schema blueprint reference
```

## License

Licensed under the [MIT License](LICENSE).
