# Local Development Setup

## Prerequisites

- **Android Studio** (Ladybug or newer recommended)
- **JDK 11+** (configured in Android Studio or `JAVA_HOME`)
- **Android SDK** with:
  - Compile SDK: **API 35**
  - Target SDK: **API 34**
  - Min SDK: **API 31** (Android 12+)
- **Device / Emulator:** Physical Android 12+ phone (recommended for realistic LLM speeds and GPU acceleration) or an emulator with at least **4 GB RAM** and **6–10 GB free storage**.

## Setup Steps

1. Clone and check out `dev`:
   ```bash
   git clone https://github.com/Niccher/Know-Offline.git
   cd Know-Offline
   git checkout dev
   ```
2. Open the folder in Android Studio so it generates `local.properties` with `sdk.dir=...` (never committed to Git).
3. *(Optional)* If you want a build-time Hugging Face token for debug builds (useful for testing gated models like Gemma 3n without typing it in Settings each reinstall), append to `local.properties`:
   ```properties
   hf.token=hf_your_read_only_token
   ```
   > **Note:** Release builds intentionally strip `BuildConfig.HF_TOKEN` to `""`. Users enter their own token inside **Settings**, where `TokenConfig` encrypts it with Android Keystore AES-256-GCM.
4. Sync Gradle and run unit tests to verify your toolchain:
   ```bash
   ./gradlew test
   ```
5. Run the `app` configuration on your device or emulator (`./gradlew installDebug`).

## Local Documentation Preview (Optional)

If you want to preview the engineering docs locally via MkDocs Material:

```bash
pip install mkdocs-material
mkdocs serve
```
