<div align="center">

# Know Offline

**Privacy-first, 100% on-device LLM chat app for Android — download a model once, chat offline forever.**

![Java](https://img.shields.io/badge/Java-11-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Android](https://img.shields.io/badge/Android-minSdk%2031-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)
![Status](https://img.shields.io/badge/Status-Work%20in%20Progress-orange?style=for-the-badge)

</div>

---

> **Hobby Project & Work in Progress:** Know Offline started as a personal hobby project built for individuals and small groups (e.g., family members up to ~20 users) who want private AI without cloud servers. Because every phone runs its own local model and sandboxed SQLite database, it scales effortlessly to any number of users with **zero shared server state and zero risk of cross-user data mix-up**. **Fellow coders are warmly welcome to contribute!** See [CONTRIBUTING.md](CONTRIBUTING.md).

**Standalone repository:** No separate backend, web server, or Docker containers exist in this repo. The only external network call is HTTPS to Hugging Face Hub for user-initiated, one-time model downloads.

**If you only need to build and run the app, this page is enough.**  
Software engineers & contributors: see [docs/README.md](docs/README.md) and [AGENTS.md](AGENTS.md).

---

## Key Capabilities & Feature Matrix

| Capability | Details | Status |
| :--- | :--- | :---: |
| **100% Offline LLM Inference** | Runs quantized `.task` (`q8`) and `.litertlm` (`int4`) models locally on CPU/GPU via MediaPipe Tasks GenAI | Implemented |
| **On-Device Multimodal Vision** | Supports vision-language models (e.g., `SmolVLM2`) for local image/document analysis | Implemented |
| **Resumable Model Downloads** | Foreground `DownloadService` with atomic `.part` files and HTTP Range resume over OkHttp3 | Implemented |
| **Encrypted Local History** | Room SQLite (`AppDatabase` v5 + exported `app/schemas/`) stores sessions, messages, and latency stats locally | Implemented |
| **Hardware-Backed Token Storage** | Optional Hugging Face token encrypted at rest with Android Keystore AES-256-GCM (`KnowOfflineSecrets`) | Implemented |
| **Tunable Inference Controls** | Configurable backend (`AUTO`/`CPU`/`GPU`), temperature, top-K/P, max tokens, and context window turns | Implemented |

---

## High-Level Architecture

```mermaid
flowchart LR
    subgraph AndroidDevice["Android Device (100% Offline After Model Download)"]
        UI["UI Layer (7 Activities)\nChat · Models · Settings · History"]
        LLM["LLMInferenceManager\nMediaPipe Tasks GenAI & Vision"]
        DL["DownloadService\nForeground Service (.part Resumable)"]
        DB[("Room SQLite (v5)\nChatSession · ChatMessageEntity")]
        KS[("Android Keystore\nAES-256-GCM Secrets + filesDir")]
    end

    HF["Hugging Face Hub\n(Optional One-Time HTTPS Model Download)"]

    UI -- "Prompts, Images & Sampling Params" --> LLM
    UI -- "CMD_START / PAUSE / CANCEL" --> DL
    DL -- "EventBus Progress / Complete" --> UI
    UI <--> DB
    UI <--> KS
    DL -- "Resumable .task / .litertlm" --> HF
```

> **Privacy Boundary:** No chat messages, prompts, images, or usage telemetry ever leave the device. After a model is downloaded to app-private `filesDir`, the app operates completely in Airplane Mode.

---

## Tech Stack Summary

| Layer | Technology | Role |
| :--- | :--- | :--- |
| **Language & SDK** | Java 11, Android SDK 31–35 (AGP 9.2.1) | Native Android app (Material Components XML UI, Material You) |
| **On-Device LLM & Vision** | MediaPipe Tasks GenAI & Vision (`0.10.35`) | Executes `.task` (`q8`) and `.litertlm` (`int4`) LLMs/VLMs locally |
| **Local Database** | AndroidX Room (`2.6.1`, `app/schemas/`) | Indexed, migration-safe persistence for sessions, messages, and stats |
| **Networking & Downloads** | OkHttp3 (`4.12.0`), Gson (`2.11.0`) | Dynamic Hugging Face model resolution + atomic `.part` resumable downloads |
| **Local IPC** | Greenrobot EventBus (`3.3.1`) | Decouples foreground `DownloadService` progress events from UI Activities |
| **Security** | Android Keystore (AES-256-GCM) | Encrypts optional user-supplied HF tokens at rest (excluded from cloud backup) |

---

## Security-First Installation: Clone & Build Locally

For maximum security, **clone this repository and build the APK yourself in Android Studio** (or via Gradle CLI) rather than installing untrusted third-party APKs. Building locally lets you inspect the code, sign with your own keystore, and keep `local.properties` strictly on your machine.

### Prerequisites

- **Android device or emulator** running Android 12+ (`minSdk = 31`) with **4–8 GB+ RAM** and **2–5 GB** free storage
- **Android Studio** (Ladybug+) with **JDK 11+**
- **Hugging Face token (optional):** Ungated models (`Qwen 2.5`, `DeepSeek R1 Distill`, `SmolVLM2`, `Phi 4 Mini`) work with **no token**. A [read-only HF token](https://huggingface.co/settings/tokens) is only required for gated models (e.g., `Gemma 3n`).

### Quick Start

```bash
# 1. Clone the repository
git clone https://github.com/Niccher/Know-Offline.git
cd Know-Offline

# 2. Optional: copy local.properties.example -> local.properties (never commit)
cp local.properties.example local.properties

# 3. Build and install debug APK onto your device/emulator
./gradlew assembleDebug
./gradlew installDebug
```

1. Launch **Know Offline** on your Android device.
2. Open the **Models** screen and download a model (`q8` `.task` for fast 0.5B–1.5B models, or `int4` `.litertlm` for 1.5B–7B reasoning/vision models).
3. Switch off Wi-Fi/mobile data if desired and chat 100% offline.

---

## Configuration & Key Storage Reference

| Setting / Variable | Where Configured | Required | How It Is Stored |
| :--- | :--- | :---: | :--- |
| **Personal HF Token** | In-app **Settings** | Gated models only | Encrypted at rest via **Android Keystore AES-256-GCM** (`KnowOfflineSecrets`, excluded from Auto-Backup) |
| **`hf.token`** | `local.properties` ([example](local.properties.example)) | No | Debug build fallback only; intentionally blank (`""`) in release builds |
| **Inference Backend** | In-app **Settings** | No | `KnowOfflinePrefs` (`AUTO` / `CPU` / `GPU` delegate selection) |
| **Sampling Parameters** | In-app **Settings** | No | Local temperature, top-K, top-P, max tokens, and context turn limits |

Full configuration guide: [docs/user/configuration.md](docs/user/configuration.md).

---

## Verification & Testing Commands

Run these checks locally before opening a pull request:

```bash
# Run Android Lint & JVM unit tests
./gradlew lintDebug testDebugUnitTest

# Build debug APK (also validates Room schema export to app/schemas/)
./gradlew assembleDebug

# Validate strict MkDocs documentation build
mkdocs build --strict
```

---

## Troubleshooting Quick Reference

| Symptom | Likely Cause | Fix |
| :--- | :--- | :--- |
| Gated model returns `HTTP 401/403` | License not accepted or missing HF token | Accept the model license on HuggingFace.co and save a read-only token in **Settings** |
| Out-of-memory / app killed on load | Model exceeds device RAM budget | Choose a smaller model (`Qwen 2.5 0.5B` / `1.5B`) or reduce **Max Tokens** in **Settings** |
| Download interrupted mid-way | Network drop or background restriction | Tap **Resume** — incomplete `.part` files resume cleanly via HTTP Range requests |
| Slow token generation | GPU delegate fallback or thermal throttling | Switch backend between `GPU` and `CPU` in **Settings** and shorten context turns |

Detailed troubleshooting: [docs/user/troubleshooting.md](docs/user/troubleshooting.md).

---

## Project Layout & Documentation Map

```text
Know_Offline/
├── app/
│   ├── build.gradle              # Android SDK 31–35, MediaPipe, Room schema export
│   ├── schemas/                  # Exported Room JSON schemas for safe DB migrations
│   └── src/main/                 # 7 Activities, LLMInferenceManager, DownloadService, Room DB
├── docs/                         # Architecture, ADRs, quantization & user guides
├── local.properties.example      # Safe template for optional debug hf.token
├── mkdocs.yml                    # MkDocs documentation site configuration
└── AGENTS.md                     # Ground-truth constraints & commands for AI coding agents
```

| Audience | Document |
| :--- | :--- |
| **Engineers (Start Here)** | [docs/README.md](docs/README.md) · [AGENTS.md](AGENTS.md) |
| **Architecture & Governance** | [docs/architecture/overview.md](docs/architecture/overview.md) |
| **Quantization & Android Services** | [docs/services/android.md](docs/services/android.md) |
| **User Docs** | [docs/user/configuration.md](docs/user/configuration.md) · [docs/user/troubleshooting.md](docs/user/troubleshooting.md) |
| **Community & Policy** | [CONTRIBUTING.md](CONTRIBUTING.md) · [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md) · [SECURITY.md](SECURITY.md) · [CHANGELOG.md](CHANGELOG.md) |

---

## Roadmap, Contributing & License

- **Focus Areas:** Expanded on-device model catalog, automated Room migration tests via `app/schemas/`, memory/thermal telemetry overlays, and optional future BYOK/sync patterns documented in [docs/architecture/overview.md](docs/architecture/overview.md).
- **License:** Released under the [MIT License](LICENSE).
