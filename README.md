# CampusLinx (Unofficial)

An unofficial native Android client for ITER (SOA University, Bhubaneswar), written in Kotlin and Jetpack Compose. This project is not affiliated with or endorsed by SOA University.

## Overview

- **Package ID:** `com.jeetron1x.campuslinx`
- **Version:** `4.0.3` (`versionCode 14`)
- **Platform:** Android 8.0+ (`minSdk 26`, `targetSdk 35`, `compileSdk 35`)
- **Stack:** Kotlin 2.1.21, Jetpack Compose (BOM `2025.05.01`), Material 3, Firebase Auth (anonymous) & Cloud Firestore (BOM `33.7.0`), ML Kit on-device text recognition (`16.0.1`), ZXing core (`3.5.3`), Play Services Code Scanner (`16.1.0`)

## Features

- **Portal integration (`portal/`):** Connects directly to `https://soaportals.com` over HTTPS using the user's own student ID, password, and captcha. Uses an in-app WebView for Cloudflare's connection check (`cf_clearance` cookie) and reuses that cookie for native API calls. Passwords and captchas are never saved or logged.
- **Offline encrypted cache:** The portal session token, profile, attendance, results, and portal timetable are stored in `SharedPreferences` encrypted with AES-256-GCM via Android Keystore (`PortalVault`). Backups and device transfers are disabled (`allowBackup="false"`, `data_extraction_rules.xml`).
- **Attendance & planner:** Displays per-subject and overall attendance from the portal with safe-skip / must-attend calculations and a local what-if stepper that does not alter portal records.
- **Results:** Lists published semester SGPA/CGPA records and loads per-subject breakdowns on demand.
- **Timetable:** Pulls class schedules automatically from the portal term picker. Also supports importing a timetable screenshot/photo via on-device ML Kit OCR (no images are uploaded).
- **Notices & calendar:** Links to the official ITER notice board and academic calendar, with local offline reminders.
- **Optional co-op (`coop/`, `firebase/`):** Disabled by default. When enabled, uses Firebase Anonymous Auth and Cloud Firestore for nicknames, colour slots, 8-character friend codes/QR codes, parties (up to 5 members, 10-minute invite expiry), and a weekly raid driven by 25-minute server-timestamped focus sessions (up to 4 hits per day). Portal IDs, passwords, sessions, attendance, and marks are never sent to Firebase.
- **Local activities & Wi-Fi multiplayer:** Includes offline/LAN activities (`adventure/`, `archive/`, `court/`, `depot/`, `futsal/`, `hostel/`, `kart/`, `kitchen/`, `physics/`). LAN multiplayer connects directly over site-local IPv4 TCP with a per-room 6-digit PIN and unencrypted traffic.

## Repository Layout

```text
app/src/main/java/com/campuslinx/unofficial/
  portal/       Portal HTTP client, Cloudflare classification, Keystore vault, sync
  data/         Attendance/timetable parsers, local preferences, subject matching
  coop/         Firebase co-op repository, QR helpers, raid math
  ui/           Compose screens (Home, Attendance, Calendar, Results, Profile, Portal, Settings, Web)
  adventure/    Campus exploration, journal, weekly board view
  archive/, court/, depot/, futsal/, hostel/, kart/, kitchen/, physics/
app/src/test/   JVM unit tests (241 tests)
firebase/
  firestore.rules       Cloud Firestore security rules
  firebase.json         Local emulator configuration
  tests/rules.test.js   Emulator security rules test suite (55 tests)
  tests/local-load.cjs  Demo-only local Firestore load harness
licenses/       Font licenses (OFL)
```

## Security & Privacy Notes

- **Portal traffic:** HTTPS only (`usesCleartextTraffic="false"`). In-app portal WebView restricts navigation to `soaportals.com` (and `challenges.cloudflare.com` for subframes).
- **No stored passwords:** Only the portal session token and downloaded records are persisted inside the Keystore-backed encrypted cache. Signing out clears the portal cache and WebView cookies; locally saved timetable slots are stored separately.
- **Co-op backend:** Enforced server-side via `firebase/firestore.rules` using server time (`request.time`), deterministic `friendships` pair IDs, bidirectional block checks, real calendar/7-day week validation, exact invite expiry matching, and immutable hits requiring a 25-minute-old session doc.
- **LAN multiplayer:** Traffic between devices on local Wi-Fi is unencrypted TCP. Only share room codes on trusted networks.
- **Known limitations:**
  - OTP-only portal accounts must sign in on the official portal.
  - Firebase Spark plan limits (Identity Platform 3,000 DAU, 100 new accounts/hour/IP, Firestore 50,000 reads and 20,000 writes/day) cap campus-wide scale for the optional co-op backend.
  - `isMinifyEnabled` and `isShrinkResources` are currently `false` in `app/build.gradle.kts` to avoid stripping reflection-heavy Compose/Firebase/ML Kit/OpenGL classes without dedicated keep rules and device QA.

## Build From Source

Signing keys, `local.properties`, and `app/google-services.json` are excluded from this repository.

### Prerequisites

- JDK 17
- Android SDK (API 35) with Build Tools
- Gradle 8.11.1 (or open in Android Studio)
- Node.js 18+ and Firebase CLI (for Firestore rules tests)

### Setup

1. Create `local.properties` at the repository root pointing to your Android SDK:
   ```properties
   sdk.dir=/path/to/Android/sdk
   ```
2. Place your own Firebase config file at `app/google-services.json` (with Anonymous Auth and Cloud Firestore enabled for package `com.jeetron1x.campuslinx`).
3. For a signed release build, place `campuslinx-release.jks` plus `pass.txt`/`keypass.txt` (or `keystore.properties` with `storePassword` and `keyPassword`) in `../inspect/keys/`, or adjust `signingConfigs` in `app/build.gradle.kts`.

### Commands

```bash
# Unit tests
gradle testReleaseUnitTest

# Android release lint
gradle lintRelease

# Release APK (requires signing config)
gradle assembleRelease

# Firestore security rules emulator tests
cd firebase
npm ci
npm test
```

## Installing Releases

Download `CampusLinx-4.0.3.apk` and `CampusLinx-4.0.3.apk.sha256` from the Releases page and verify the checksum before installing.

## Third-Party Credits & Licenses

- Fonts: Baloo Bhaina 2 and Mukta under the SIL Open Font License ([licenses/](licenses/)).
- Engine audio excerpts and Shanghai International Circuit layout: CC BY 3.0 / CC BY 4.0 attributions are listed in `app/src/main/assets/fleet/engine-credits.txt`.
- This repository does not imply endorsement by SOA University or any third-party asset author.
