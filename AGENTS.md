# Know Offline — Agent Ground Truth

## Stack & Layout
- **Role:** Privacy-first, 100% on-device LLM chat app for Android (Kotlin, Jetpack Compose, Room, OkHttp for one-time model downloads).
- **SDK Targets:** `minSdk = 31` (Android 12), `targetSdk = 34`, `compileSdk = 35`.
- **Layout:** `app/` (Android module), `docs/` (`mkdocs.yml`).

## System Boundaries
- **100% On-Device Inference:** No companion backend server. Network access is strictly limited to user-initiated model downloads; all chat inference and Room history remain strictly local on device.

## Verification Commands (Run Before Finishing)
- **Lint & Unit Tests:** `./gradlew lintDebug testDebugUnitTest`
- **Debug Build:** `./gradlew assembleDebug`
- **Docs:** `mkdocs build --strict`

## Repo-Specific Constraints
- Treat memory/RAM pressure and thermal throttling as first-class constraints during model loading and token streaming.
- Never transmit chat history or telemetry off-device.
- Never commit `local.properties` or downloaded model weights.
