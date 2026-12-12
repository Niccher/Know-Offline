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

**Standalone repository:** No separate backend, web server, or Docker containers exist in this repo. The only external network call is HTTPS to Hugging Face Hub for one-time model downloads. (Optional BYOK frontier cloud models and optional sync backends are documented as future roadmap patterns in [docs/architecture/overview.md](docs/architecture/overview.md).)

**If you only need to build and run the app, this page is enough.**  
Software engineers & contributors: [docs/README.md](docs/README.md).

## Tech Stack

| Layer | Technology | What it does |
|-------|------------|--------------|
| Language & Platform | Java 11 · Android SDK 31–35 (AGP 9.2.1) | Native Android app (Material Components XML UI, Material You) |
| On-Device LLM & Vision | MediaPipe Tasks GenAI & Vision (`0.10.35`) | Runs `.task` (`q8`) and `.litertlm` (`int4`) LLMs/VLMs locally on CPU/GPU |
| Local Database | AndroidX Room (`2.6.1`) / SQLite | Indexed, migration-safe storage for sessions, messages, and stats |
| Networking & Downloads | OkHttp3 (`4.12.0`) · Gson (`2.11.0`) | Dynamic Hugging Face resolution + atomic `.part` resumable downloads |
| Local IPC | Greenrobot EventBus (`3.3.1`) | Decouples foreground `DownloadService` progress from UI Activities |
| Security | Android Keystore (AES-256-GCM) | Encrypts user-supplied HF tokens at rest (excluded from cloud backup) |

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

## Security First: Clone & Build in Android Studio

For maximum security, **clone this repository and build the APK yourself in Android Studio** (or via Gradle) rather than installing untrusted third-party APKs. Building locally lets you inspect the source, sign with your own keystore, and keep `local.properties` strictly on your machine. Source snapshots are also available via GitHub **Release tags** (`.zip` / `.tar.gz`), while `git clone` is recommended for pulling updates.

## Prerequisites

- **Android device or emulator** running Android 12+ (API 31+) with 4–8 GB+ RAM and 2–5 GB free storage
- **Android Studio (Ladybug+)** with **JDK 11+**
- **Hugging Face token (optional):** Ungated models (`Qwen 2.5`, `DeepSeek R1 Distill`, `SmolVLM2`, `Phi 4 Mini`) work without a token. A [read-only HF token](https://huggingface.co/settings/tokens) is only needed for gated models (e.g., `Gemma 3n`).

## Setup and Run

1. Clone the repository:
   ```bash
   git clone https://github.com/Niccher/Know-Offline.git
   cd Know-Offline
   ```
2. Open in **Android Studio** (auto-creates `local.properties` with `sdk.dir`), or copy [local.properties.example](local.properties.example) to `local.properties` (never committed).
3. Build and install on your device/emulator:
   ```bash
   ./gradlew assembleDebug
   ./gradlew installDebug
   ```
4. Launch **Know Offline**, download a model (default `q8` `.task` for fast 0.5B–1.5B models or `int4` `.litertlm` for 1.5B–7B reasoning/vision models), and chat offline.

## Configuration & Key Storage

| Setting / Variable | Where | Required | How it is stored |
|--------------------|-------|----------|------------------|
| Personal HF Token | In-app **Settings** | Only for gated models | Encrypted at rest via **Android Keystore AES-256-GCM** (`KnowOfflineSecrets`, excluded from Auto-Backup) |
| `hf.token` | `local.properties` (see [local.properties.example](local.properties.example)) | No | Debug build fallback only; intentionally blank (`""`) in release builds |
| Backend & Sampling | In-app **Settings** | No | Local `KnowOfflinePrefs` (`AUTO`/`CPU`/`GPU`, temp, top-K/P, max tokens, context turns) |

Full reference: [docs/user/configuration.md](docs/user/configuration.md).

## Something Went Wrong?

- **Gated model returns HTTP 401/403:** Accept the license on HuggingFace.co and save a valid read-only token in **Settings**.
- **Out-of-memory on large models:** Pick a smaller model (e.g., `Qwen 2.5 0.5B`/`1.5B`) or lower **Max Tokens** in **Settings**.
- **Download interrupted:** Tap **Resume**—incomplete `.part` files resume cleanly via HTTP Range requests.

Details: [docs/user/troubleshooting.md](docs/user/troubleshooting.md).

## Contributing & Engineering Docs

- Engineering home: [docs/README.md](docs/README.md) · Contributing: [CONTRIBUTING.md](CONTRIBUTING.md)
- Architecture, scaling & data governance: [docs/architecture/overview.md](docs/architecture/overview.md)
- Quantization & Android service guide: [docs/services/android.md](docs/services/android.md)

## License

Released under the [MIT License](LICENSE).
