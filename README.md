<div align="center">

# Know Offline

**Privacy-first, 100% on-device LLM chat app for Android — download a model once, chat offline forever.**

![Java](https://img.shields.io/badge/Java-11-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Android](https://img.shields.io/badge/Android-minSdk%2031-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-blue?style=for-the-badge)
![Status](https://img.shields.io/badge/Status-Work%20in%20Progress-orange?style=for-the-badge)

</div>

---

> **Hobby Project & Work in Progress:** Know Offline started as a personal hobby project to run modern LLMs privately on Android without cloud servers. Although it is still a work in progress, its indexed SQLite storage, bounded context windows, resumable streaming downloads, and explicit native memory management are designed so it can scale cleanly to larger chat histories, bigger local models, and richer multimodal data. **Fellow coders are very welcome to help!** See [CONTRIBUTING.md](CONTRIBUTING.md).

**Standalone repository:** This project has no separate backend, web server, or Docker containers. All inference, storage, document extraction, backup/restore, and benchmarking run locally on the Android device. The only external network call is HTTPS to Hugging Face Hub for optional model downloads.

**If you only need to build and run the app, this page is enough.**  
Software engineers & contributors: [docs/README.md](docs/README.md).

## Tech Stack

| Layer | Technology | What it does |
|-------|------------|--------------|
| Language & Platform | Java 11 · Android SDK 31–35 (AGP 9.2.1) | Native Android app (Material Components XML UI, Material You) |
| On-Device LLM & Vision | MediaPipe Tasks GenAI & Vision (`0.10.35`) | Runs `.task` and `.litertlm` LLMs/VLMs locally on CPU or GPU |
| Local Database | AndroidX Room (`2.6.1`) / SQLite | Indexed, migration-safe storage for sessions, messages, and stats |
| Networking & Downloads | OkHttp3 (`4.12.0`) · Gson (`2.11.0`) | Resolves Hugging Face repos and streams resumable HTTP Range downloads |
| Local IPC | Greenrobot EventBus (`3.3.1`) | Decouples foreground `DownloadService` progress from UI Activities |
| Security | Android Keystore (AES-256-GCM) | Encrypts user-supplied Hugging Face tokens at rest (excluded from cloud backup) |

## How Containers & Components Interact

```mermaid
flowchart LR
  subgraph AndroidDevice["Android Device (100% Offline After Download)"]
    UI["UI Layer (7 Activities)"]
    LLM["LLMInferenceManager (MediaPipe GenAI/Vision)"]
    DL["DownloadService (Foreground Service)"]
    DB[("Room SQLite + Keystore + filesDir")]
  end
  HF["Hugging Face Hub (HTTPS API)"]

  UI -->|"Prompts, Images, Docs"| LLM
  UI -->|"CMD_START/PAUSE/CANCEL"| DL
  DL -->|"EventBus Progress/Complete"| UI
  UI -->|"Sessions, Backups, Prefs"| DB
  DL -->|"Resumable .task/.litertlm"| HF
```

## Prerequisites

- **Android device or emulator** running Android 12+ (API 31+) with 4–8 GB+ RAM and 2–5 GB free storage
- **JDK 11+** (or Android Studio Ladybug+)
- **Hugging Face token (optional):** Free/ungated models (Qwen 2.5, DeepSeek R1 Distill, SmolVLM2, Phi 4 Mini) work without a token. A [read-only HF token](https://huggingface.co/settings/tokens) is only needed for gated models (e.g., Gemma 3n) and can be entered inside **Settings** or in `local.properties`.

## Setup and Run

1. Clone the repository and switch to the active branch:
   ```bash
   git clone https://github.com/Niccher/Know-Offline.git
   cd Know-Offline
   ```
2. *(Optional, for gated models in debug builds)* Add your Hugging Face token to `local.properties`:
   ```bash
   echo "hf.token=hf_your_read_token_here" >> local.properties
   ```
3. Build the debug APK:
   ```bash
   ./gradlew assembleDebug
   ```
4. Install on a connected device or emulator:
   ```bash
   ./gradlew installDebug
   ```
5. Launch **Know Offline**, complete onboarding by downloading a model (or sideloading a local `.task`/`.litertlm` file), and start chatting offline.

## Configuration Users May Change

| Setting / Variable | Where | Required | Purpose |
|--------------------|-------|----------|---------|
| Personal HF Token | In-app **Settings** (or `hf.token` in `local.properties`) | Only for gated models | Authenticates gated Hugging Face model downloads |
| Backend & Sampling | In-app **Settings** | No | CPU/GPU/Auto backend, temperature, top-K, top-P, max tokens, context turns |
| Theme & Persona | In-app **Settings** | No | Dark/Ocean/AMOLED theme and system prompt presets |

Full reference: [docs/user/configuration.md](docs/user/configuration.md).

## Something Went Wrong?

- **Gated model returns HTTP 401/403:** Accept the model's license on HuggingFace.co and save a valid read-only token in **Settings**.
- **Out-of-memory crash on large models:** Switch to a smaller model (e.g., Qwen 2.5 0.5B/1.5B) or lower **Max Tokens** in **Settings**.
- **Download stalls or fails:** Check connectivity and tap **Resume**—downloads use HTTP Range requests to continue from where they stopped.

Details: [docs/user/troubleshooting.md](docs/user/troubleshooting.md).

## Contributing & Engineering Docs

Want to help build Know Offline? Read [CONTRIBUTING.md](CONTRIBUTING.md) and explore the engineering docs:

- Engineering home: [docs/README.md](docs/README.md)
- Architecture & scaling: [docs/architecture/overview.md](docs/architecture/overview.md)
- Component communication: [docs/architecture/communication.md](docs/architecture/communication.md)
- Making changes safely: [docs/engineering/making-changes.md](docs/engineering/making-changes.md)

## License

Released under the [MIT License](LICENSE).
