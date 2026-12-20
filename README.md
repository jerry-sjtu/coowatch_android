# Coowatch Android & Wear OS 6 Companion

Companion mobile marketplace (`:mobile`) and Wear OS 6 Watch Face Push receiver (`:wear`) for Coowatch, sharing API models, crypto verification, and Wear Data Layer protocol constants via `:core`.

## Modules

| Module | Type | Package / Application ID | SDK Targets | Responsibility |
|---|---|---|---|---|
| `:core` | Pure Kotlin/JVM (`java-library`) | `com.coowatch.push.core` | JVM 17 | REST API client (`CoowatchApiClient`), serializable models, SHA-256 verification, `WatchFaceSyncProtocol` |
| `:mobile` | Android app (Jetpack Compose) | `com.coowatch.push` | `minSdk 26`, `compileSdk 36`, `targetSdk 36` | Google Sign-In, catalog browse/detail, 1-slot favorites manager, AI custom watch face generator, Play Billing, Wear Data Layer sender |
| `:wear` | Wear OS app (Wear Compose) | `com.coowatch.push` | `minSdk 36`, `compileSdk 36`, `targetSdk 36` | Receives APK + `validationToken` over Data Layer, validates SHA-256/package prefix, manages the 1 Watch Face Push slot via `androidx.wear.watchfacepush` |

## Critical Architecture & Security Rules

1. **Matching Companion Application ID**: Both `:mobile` and `:wear` use `applicationId = "com.coowatch.push"` so Google Play Services Wearable Data Layer can route messages and assets between them.
2. **Separate Signing Keys (MANDATORY)**:
   - Companion host apps (`:mobile` and `:wear`) use `WEAROS_STORE_KEYSTORE_*` environment variables.
   - Pushed watch face APKs (`com.coowatch.watchface.*`) are compiled and signed on the backend using `WEAROS_PUSH_WF_KEYSTORE_*`.
   - **Never** sign pushed watch face APKs with the host app keystore (rejected by Google Play / Watch Face Push policy).
3. **1-Slot Watch Face Push Limit**: Wear OS 6 Watch Face Push allows **1 active slot** (`MAX_PUSH_SLOTS = 1`). The `:mobile` Favorites screen acts as the user's multi-face collection and overwrites the active slot via `updateWatchFace` on `:wear`.
4. **Defense-in-Depth Validation**: Both `:mobile` (before transfer) and `:wear` (before installation) verify APK SHA-256 digests and validate the `com.coowatch.watchface.*` package prefix.
5. **Bearer Token Hygiene**: `CoowatchApiClient.downloadArtifactBytes` never sends the member `Authorization` header to third-party signed CDN URLs.

## API Contract

See [docs/api-contract.md](docs/api-contract.md) for the distinction between live verified backend auth endpoints (`/api/v1/mobile/auth/*`, `/api/v1/mobile/me`) and proposed stub endpoints (catalog, billing, AI push).

## Local Prerequisites & Wrapper Setup

> **Note:** `gradle/wrapper/gradle-wrapper.jar` is intentionally **not** checked in as a forged binary. Generate the official wrapper once Gradle and JDK 17+ are installed.

Prerequisites:
- JDK 17+
- Android SDK Platform 36 (`android-36`) & Build Tools 36.x
- Gradle 8.11.1+ (to generate the wrapper jar)

Bootstrap and build:

```bash
# 1. Generate the official Gradle wrapper jar
gradle wrapper --gradle-version 8.11.1

# 2. Point Gradle to your Android SDK (or create local.properties with sdk.dir=...)
export ANDROID_HOME=/path/to/Android/Sdk

# 3. Run unit tests across all modules
./gradlew :core:test :mobile:testDebugUnitTest :wear:testDebugUnitTest

# 4. Build debug APKs (override backend URL if needed)
./gradlew :mobile:assembleDebug :wear:assembleDebug -Pcoowatch.apiBaseUrl=http://10.0.2.2:8000/
```

### Release Signing Environment Variables

Host companion apps (`:mobile`, `:wear`):
- `WEAROS_STORE_KEYSTORE_PATH`
- `WEAROS_STORE_KEYSTORE_PASS`
- `WEAROS_STORE_KEY_ALIAS`
- `WEAROS_STORE_KEY_PASS`

Do **not** set `WEAROS_PUSH_WF_KEYSTORE_*` in this Android client repository; those credentials belong solely to the backend compiler pipeline that signs `com.coowatch.watchface.*` APKs.
