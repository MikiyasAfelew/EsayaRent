
# EsayaRent Testing Guide

## 1. Requirements

- Android Studio
- JDK 17
- Node.js and npm
- Firebase CLI

## 2. Android Unit Tests

Run all debug unit tests:

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

## 3. Android Lint

Run Android lint checks:

```powershell
.\gradlew.bat :app:lintDebug
```

## 4. Build Android APK

Build the debug APK:

```powershell
.\gradlew.bat :app:assembleDebug
```

APK output:

`app/build/outputs/apk/debug/app-debug.apk`

## 5. Firebase Emulator Setup

Install project dependencies:

```powershell
npm install
```

Start the Firestore emulator:

```powershell
npx firebase emulators:start --only firestore --project renteasy-rules-test
```

The Firestore emulator runs on port 8081.

Keep the emulator running while executing the rules tests.

## 6. Firestore Security Rules Tests

Open a second PowerShell terminal and run:

```powershell
npm run test:rules
```

The tests check:

- User profile access and updates
- Support ticket permissions
- Identity verification permissions
- Unauthorized access restrictions

## 7. Continuous Integration

GitHub Actions automatically runs:

- Android unit tests
- Android lint
- Debug APK build
- APK artifact upload

The uploaded artifact is named:

`EsayaRent-debug-apk`

## 8. OSMDroid physical-device tests

The map gesture, marker, picker permission, attribution screenshot, rotation, and
background/foreground checklist is in [`docs/OSMDROID_MAP.md`](docs/OSMDROID_MAP.md). These checks
require a physical device and must not be marked complete based only on unit tests.
