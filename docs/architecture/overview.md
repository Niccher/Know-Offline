# Architecture Overview

## Context & Repository Topology

**Know Offline** is a **single-repository, standalone Android application** (no sibling backend, API server, or Docker services). All conversational inference, document parsing, chat persistence, backup/restore, and device benchmarking execute locally on the user's Android device.

The only external system the app communicates with is **Hugging Face Hub** over HTTPS to:
1. Resolve current `.task` / `.litertlm` filenames in a model repository (`/api/models/{repoId}`).
2. Download model binaries with HTTP Range resume support (`/resolve/main/{file}`).
3. Optionally verify a user's personal access token (`/api/whoami-v2`).

## C4 Container Diagram

```mermaid
flowchart LR
  User["Android User"]

  subgraph Device["Android Device (com.niccher.knowoffline)"]
    UI["UI Layer<br/>(7 Activities + Adapters)"]
    Infer["Inference Engine<br/>(LLMInferenceManager + MediaPipe GenAI/Vision)"]
    Parser["Prompt & Content Helpers<br/>(ReasoningParser + DocumentTextExtractor)"]
    DL["Download Container<br/>(DownloadService + HfModelResolver)"]
    Backup["Backup & Model Registry<br/>(BackupRestoreManager + CustomModelManager)"]
    DB[("Room SQLite v5<br/>know_offline_database")]
    FS[("Internal filesDir<br/>Models + chat_images/")]
    KS[("Android Keystore<br/>AES-256-GCM Secrets")]
  end

  subgraph External["External Service (One-Time Setup)"]
    HF["Hugging Face Hub API<br/>(HTTPS)"]
  end

  User --> UI
  UI --> Parser
  UI --> Infer
  UI -->|"Intents (CMD_*)"| DL
  DL -->|"EventBus"| UI
  UI --> Backup
  UI --> DB
  Backup --> DB
  Backup --> FS
  Infer --> FS
  DL --> FS
  DL -->|"HTTPS + Optional Bearer"| HF
  UI -->|"whoami-v2 / Token Save"| KS
  UI -->|"Token Verify (HTTPS)"| HF
```

## Container Breakdown

| Container / Module | Location | Runtime / Library | Responsibility |
|--------------------|----------|-------------------|----------------|
| **UI Layer** | `app/src/main/java/com/niccher/knowoffline/*Activity.java`, `adapters/` | AndroidX AppCompat, Material Components | Chat UI, voice input (`RecognizerIntent`), model catalog, history search/pin/rename, settings, onboarding, and benchmarking. |
| **Inference Engine** | `LLMInferenceManager.java`, `GenerationConfig.java` | MediaPipe Tasks GenAI & Vision `0.10.35` | Thread-safe singleton managing native model load/unload on a dedicated single-thread executor, multi-turn chat templates (`chatml`, `gemma`, `llama3`, `plain`), CPU/GPU/Auto backend selection, and token streaming. |
| **Prompt & Content Helpers** | `ReasoningParser.java`, `DocumentTextExtractor.java` | Pure Java 11 + Android `ContentResolver` | Parses `<think>...</think>` reasoning blocks during streaming and extracts/truncates local text/code documents (`.txt`, `.md`, `.csv`, `.json`, `.log`, source files) up to 10 MB. |
| **Download Container** | `DownloadService.java`, `HfModelResolver.java`, `events/` | Android Foreground Service (`dataSync`), OkHttp3, Gson, EventBus | Concurrent resumable HTTP Range downloads, notification controls (Pause/Resume/Cancel), and path-traversal-safe local storage. |
| **Storage & Security** | `db/`, `TokenConfig.java`, `CustomModelManager.java`, `BackupRestoreManager.java` | Room `2.6.1`, SQLite, Android Keystore AES-GCM | Relational chat persistence (v5), sideloaded model registry, Keystore-encrypted HF token storage, and atomic JSON backup/restore. |

## Scalability Design (Hobby Project Built to Grow)

Although Know Offline is a hobby project under active development, its core subsystems are structured to handle larger datasets and heavier models gracefully:

- **Indexed Relational Storage:** `chat_messages` is indexed on `sessionId` with `ON DELETE CASCADE` foreign keys and explicit Room migrations (`MIGRATION_4_5`), allowing thousands of sessions and messages without full-table scans or destructive resets.
- **Bounded Context & Document Budgets:** `GenerationConfig` dynamically computes `getMaxPromptChars()` (~60% of `maxTokens`) and `getMaxDocumentChars()`, while `LLMInferenceManager` drops oldest turns and strips prior `<think>` blocks so long histories never overflow native context limits.
- **Streaming I/O & Resumable Transfers:** `HfModelResolver` streams 64 KB chunks directly to disk with HTTP `Range` support, handling multi-gigabyte models (e.g., 4.4 GB 7B weights) without buffering in RAM.
- **Explicit Native Memory Lifecycle:** `LLMInferenceManager.releaseModel()` cancels active generation, closes `LlmInferenceSession` and `LlmInference`, and frees native weights before switching models or running sequential benchmarks in `BenchmarkActivity`.
- **Atomic Backup/Restore:** `BackupRestoreManager` streams versioned JSON via `ContentResolver` and restores all sessions/messages inside a single `db.runInTransaction(...)` block.

## Trust Boundary

- **On-device boundary:** All prompts, chat history, attached images, extracted documents, and model weights remain inside the Android app sandbox (`filesDir` and Room SQLite). `android:usesCleartextTraffic="false"` enforces HTTPS-only transport.
- **External boundary:** Only `HfModelResolver` (model metadata/downloads) and `SettingsActivity` (`whoami-v2` token test) cross the network boundary to `https://huggingface.co`.
