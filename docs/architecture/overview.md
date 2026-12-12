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

## Scalability, Privacy & Data Governance

### Designed for Small Groups (~1–20 Users) — Scales Naturally to Any Size

Know Offline is built as a hobby project ideal for individuals or small groups (such as family members, up to ~20 people) who want private offline AI. Because **100% of compute and storage happens locally on each user's Android device**, scaling from 1 user → 20 family members → 100,000+ users requires **zero central servers or Docker clusters**—every phone brings its own CPU/GPU, RAM, and storage:

- **Indexed Relational Storage:** `chat_messages` is indexed on `sessionId` with `ON DELETE CASCADE` foreign keys and explicit Room migrations (`MIGRATION_4_5`), allowing thousands of sessions and messages without full-table scans or destructive resets.
- **Bounded Context & Document Budgets:** `GenerationConfig` dynamically computes `getMaxPromptChars()` (~60% of `maxTokens`) and `getMaxDocumentChars()`, while `LLMInferenceManager` drops oldest turns and strips prior `<think>` blocks so long histories never overflow native context limits.
- **Atomic Streaming Downloads (`.part`):** `HfModelResolver` streams 64 KB chunks directly to `<slug>_<file>.part` with HTTP `Range` resume support and atomically renames to the final filename only on completion, handling multi-gigabyte models without RAM buffering or partial-file corruption.
- **Explicit Native Memory Lifecycle:** `LLMInferenceManager.releaseModel()` cancels active generation, closes `LlmInferenceSession` and `LlmInference`, and frees native weights before switching models or running sequential benchmarks in `BenchmarkActivity`.
- **Atomic Backup/Restore:** `BackupRestoreManager` streams versioned JSON via `ContentResolver` and restores all sessions/messages inside a single `db.runInTransaction(...)` block.

### Multi-Tenant Isolation & Data Governance (Zero Data Mix-up)

- **Today (Standalone On-Device):** Isolation is enforced at the **physical device + Android OS sandbox** boundary. Each user has their own `MODE_PRIVATE` Room database, `filesDir`, and hardware-backed Android Keystore. Cross-user data mix-up is architecturally impossible because no prompts, chats, or files ever leave the device.
- **Optional Future Roadmap — Frontier Models (BYOK) & Dockerized Sync/Backend:**
  - *Frontier Cloud Models (not yet implemented):* If optional cloud inference (e.g., Gemini, OpenAI, Anthropic) is added later, it should be strictly opt-in **Bring-Your-Own-Key (BYOK)** using the existing Android Keystore `TokenConfig` vault, keeping local MediaPipe models as the default.
  - *Optional Self-Hosted Sync/Inference Backend (not present in this repo):* If a companion Dockerized backend were ever introduced to sync chats or offload inference for larger organizations, scaling would combine **vertical scaling** (larger GPU/RAM container instances) and **horizontal scaling** (stateless API replicas behind a reverse proxy). Data governance and multi-tenant isolation would require mandatory `tenant_id` / `user_id` scoping on every database query and object-storage prefix, zero-trust per-user JWT/session authentication, and client-side end-to-end encryption before any payload leaves the phone.

## Trust Boundary

- **On-device boundary:** All prompts, chat history, attached images, extracted documents, and model weights remain inside the Android app sandbox (`filesDir` and Room SQLite). `android:usesCleartextTraffic="false"` enforces HTTPS-only transport.
- **External boundary:** Only `HfModelResolver` (model metadata/downloads) and `SettingsActivity` (`whoami-v2` token test) cross the network boundary to `https://huggingface.co`.
