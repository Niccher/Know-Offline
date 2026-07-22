<div align="center">

# Know Offline

**On-device LLM chat app for Android — download a model once, chat privately forever, with no internet required.**

![Java](https://img.shields.io/badge/Java-11-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Android](https://img.shields.io/badge/minSdk-31-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![targetSdk](https://img.shields.io/badge/targetSdk-34-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![AGP](https://img.shields.io/badge/AGP-9.2.1-3DDC84?style=for-the-badge&logo=gradle&logoColor=white)
![MediaPipe](https://img.shields.io/badge/MediaPipe-0.10.35-4285F4?style=for-the-badge&logo=google&logoColor=white)
![Room](https://img.shields.io/badge/Room-2.6.1-FF6F00?style=for-the-badge&logo=sqlite&logoColor=white)
![License](https://img.shields.io/badge/License-MIT-yellow?style=for-the-badge)

</div>

---

## About the Project

Know Offline is a privacy-focused conversational AI assistant that runs entirely on the user's Android device. After a one-time download of a supported Large Language Model from Hugging Face (Llama, Gemma, Qwen, DeepSeek, PaliGemma, or SmolLM), all inference happens on-device via Google's MediaPipe Tasks GenAI library. No data is ever sent to the cloud, no telemetry is collected, and no internet connection is required after the initial model download.

The app is a standalone Android application — it has no companion backend, no sibling repositories, and no external service dependencies beyond Hugging Face (used only during model download). The entire codebase is written in Java with XML-based Material Design layouts.

---

## Architecture

```
┌────────────────────────────────────────────────────────────────────┐
│                        Android Device                               │
│                                                                    │
│  ┌──────────────────┐  LocalBroadcastManager   ┌────────────────┐  │
│  │  ModelsActivity   │◄──────── progress ────────│ DownloadService│  │
│  │  OnboardingAct.   │──────── complete/error ──►│  (Foreground)  │  │
│  │                   │── CMD_PAUSE / CMD_CANCEL─►│                │  │
│  └────────┬──────────┘                          └───────┬────────┘  │
│           │                                              │          │
│           │                                     ┌────────▼────────┐ │
│           │                                     │ HfModelResolver  │ │
│           │                                     │ 1. GET /api/    │ │
│           │                                     │    models/{id}   │ │
│           │                                     │ 2. HEAD resolve/ │ │
│           │                                     │ 3. GET resolve/  │ │
│           │                                     │    (with Range:  │ │
│           │                                     │     bytes=N-)   │ │
│           │                                     └────────┬────────┘ │
│           │                                              │          │
│  ┌────────▼──────────────────────────────────────────────▼──────┐   │
│  │                     MainActivity                              │   │
│  │  ┌───────────┐  ┌─────────────────┐  ┌────────────────────┐  │   │
│  │  │ ChatAdapter│  │LLMInferenceMgr  │  │ AppDatabase (Room) │  │   │
│  │  │(RecyclerVw)│  │(LlmInference)   │  │ ┌───────────────┐ │  │   │
│  │  │           │  │ generateAsync() │  │ │ chat_sessions │ │  │   │
│  │  │           │  │ onPartialResult │  │ │ chat_messages │ │  │   │
│  │  └───────────┘  └─────────────────┘  │ └───────────────┘ │  │   │
│  └──────────────────────────────────────┴────────────────────┘   │   │
│                                                                    │
│  ┌────────────────────────────────────────────────────────────┐    │
│  │  Internal Storage (app filesDir/)                           │    │
│  │  ├── {repoSlug}_{filename}.task       (model binaries)      │    │
│  │  └── chat_images/img_{timestamp}.jpg  (attached photos)     │    │
│  └────────────────────────────────────────────────────────────┘    │
└────────────────────────────────────────────────────────────────────┘

                         │  HTTPS/JSON
                         ▼
               ┌─────────────────────┐
               │  Hugging Face       │
               │  api/models/{repo}  │
               │  {repo}/resolve/main│
               └─────────────────────┘
```

### Data flow

1. **Model selection** — the user picks a model from the hardcoded catalog in `ModelInfo.java` (9 models, ungated or gated).
2. **Download** — `ModelsActivity` or `OnboardingActivity` sends `CMD_START` to `DownloadService` (a foreground service), passing the Hugging Face repo ID and the user's HF token from `BuildConfig.HF_TOKEN`.
3. **Filename resolution** — `HfModelResolver.resolve()` queries `GET https://huggingface.co/api/models/{repo}` to list current files, then picks the best match by `fileNameHint` and `preferredExtension`. A `HEAD` request fetches the file size.
4. **File download** — `HfModelResolver.DownloadTask` streams the file with `HTTP Range` headers for resume support. Progress is broadcast via `LocalBroadcastManager` back to the originating activity.
5. **Model activation** — on completion, the file path and model display name are written to `SharedPreferences` (`KnowOfflinePrefs`). `LLMInferenceManager.getInstance().initializeAsync()` loads the `.task` file into MediaPipe's `LlmInference`.
6. **Chat** — user messages are concatenated with the system prompt and sent to `LlmInference.generateResponseAsync()`. Partial results are streamed to the `ChatAdapter` (token by token). Elapsed time, token count, and tokens/second are computed and displayed per response.
7. **Persistence** — each chat session (`chat_sessions` table) and its messages (`chat_messages` table) are saved via Room. Sessions can be restored from `HistoryActivity` via `Intent` extra `load_session_id`.

---

## Features

### Chat
| Feature | Description |
|---|---|
| **Conversational UI** | Chat bubbles in a `RecyclerView` with separate layouts for user and AI messages |
| **Token streaming** | AI responses appear incrementally via `LlmInference.generateResponseAsync` callbacks |
| **Generation statistics** | Each AI message footer shows elapsed time (s), token count, and tokens/second |
| **Image attachments** | Photo picker (`PickVisualMedia`) → copied to `chat_images/` → sent to multimodal VLMs (e.g. PaliGemma) via reflective `addImage()` call |
| **Custom system prompt** | Editable text stored in `KnowOfflinePrefs`; prepended as `{systemPrompt}\nUser: {input}\nAssistant:` |

### Model Management
| Feature | Description |
|---|---|
| **Download with notification** | Foreground service shows ongoing notification with progress bar, pause, and cancel actions |
| **Pause / Resume** | HTTP `Range` header enables partial-download resume; exposed via notification buttons and in-app controls |
| **Dynamic filename resolution** | No hardcoded URLs — `HfModelResolver` queries the Hugging Face API at download time to find the current file matching the quantization hint (e.g. `int4` + `.task`) |
| **Gated model support** | Llama and Gemma models require license acceptance on huggingface.co; the app passes the user's `HF_TOKEN` in the `Authorization: Bearer` header |
| **Switch / Delete** | Downloaded models can be activated from a picker dialog within the chat screen or managed from the Models screen; deletion frees local storage and resets shared preferences if it was the active model |

### Privacy & Offline
| Feature | Description |
|---|---|
| **100% on-device inference** | After the model file is downloaded, all LLM inference runs locally. No network calls are made during chat. |
| **No telemetry** | No analytics SDK, crash reporter, or usage tracking is included or configured. |
| **Token in BuildConfig only** | The HF token is injected from `local.properties` (git-ignored) at build time; it is never present in source code. Release builds have the token blanked out. |

### UI Customization
| Feature | Description |
|---|---|
| **Dark theme** (default) | `Theme.KnowOffline.Dark` — dark background with high-contrast text |
| **Ocean theme** | `Theme.KnowOffline.Ocean` — blue-tinted alternative dark theme |
| **AMOLED theme** | `Theme.KnowOffline.AMOLED` — true-black background for AMOLED power savings |

---

## Tech Stack

| Layer | Technology | Version |
|---|---|---|
| Language | Java | 11 |
| Build plugin | Android Gradle Plugin | 9.2.1 |
| Build tool (Kotlin) | Kotlin Compiler | 2.2.10 |
| Min SDK | Android API | 31 |
| Target SDK | Android API | 34 |
| Compile SDK | Android API | 35 |
| UI framework | Material Components (XML) | 1.11.0 |
| LLM inference | MediaPipe Tasks GenAI | 0.10.35 |
| Local database | Room (runtime + compiler) | 2.6.1 |
| AppCompat | AndroidX AppCompat | 1.7.1 |
| RecyclerView | AndroidX RecyclerView | 1.4.0 |
| Core | AndroidX Core KTX | 1.13.1 |
| Lifecycle | AndroidX Lifecycle Runtime KTX | 2.11.0 |
| IPC | AndroidX LocalBroadcastManager | 1.1.0 |
| HTTP | `java.net.HttpURLConnection` (standard library) | — |
| JSON | `org.json` (standard library) | — |

---

## Prerequisites

- **Android Studio** Ladybug (2024.3) or newer
- **JDK** 17+
- **Gradle** 8.0+ (bundled wrapper at `gradlew`)
- **Android device or emulator** running Android 12+ (API 31)
- **Hugging Face account** with a [read-only access token](https://huggingface.co/settings/tokens) (required even for ungated models)
- For **gated models** (Llama 3.2, Gemma 2/3/4): the account must have accepted the respective license on huggingface.co

---

## Installation & Setup

### 1. Configure the Hugging Face token

```bash
git clone <repo-url>
cd Know_Offline
echo "hf.token=hf_your_read_token_here" > local.properties
```

The token is read by `app/build.gradle` at build time and injected into `BuildConfig.HF_TOKEN`. The file `local.properties` is git-ignored.

### 2. Build

Open the project in Android Studio and let Gradle sync, or run from the command line:

```bash
./gradlew assembleDebug
```

### 3. Install

```bash
# On a connected device or emulator
./gradlew installDebug
```

### 4. First launch

The app opens `OnboardingActivity`, which presents a list of ungated models (Qwen, DeepSeek, PaliGemma, SmolLM). Select one and tap **Download**. Grant the **Notifications** permission when prompted — this is required for the `DownloadService` foreground notification. After the download completes, tap **Start Chatting** to enter `MainActivity`.

To use a different model, open the navigation drawer (&#9776;) and go to **Models**.

---

## Database

The Room database file is `know_offline_database` (located in the app's internal SQLite directory). Schema version 3 with `fallbackToDestructiveMigration()`.

### Table: `chat_sessions`

| Column | Type | Description |
|---|---|---|
| `id` | INTEGER (PK, auto) | Session identifier |
| `title` | TEXT | First user message (truncated to 30 chars) or `"Image Request"` |
| `createdAt` | INTEGER | Unix timestamp of the first message |
| `modelUsed` | TEXT | Display name of the active model when the session was created |

### Table: `chat_messages`

| Column | Type | Description |
|---|---|---|
| `id` | INTEGER (PK, auto) | Message identifier |
| `sessionId` | INTEGER (FK → `chat_sessions.id`, CASCADE) | Parent session |
| `text` | TEXT | Message content |
| `type` | INTEGER | `1` = user message, `2` = AI response |
| `timestamp` | INTEGER | Unix timestamp |
| `imagePath` | TEXT | Absolute path to attached image file (nullable) |

Index: `sessionId` on `chat_messages`.

---

## Shared Preferences

All user settings are stored in the `KnowOfflinePrefs` file (MODE_PRIVATE).

| Key | Type | Default | Description |
|---|---|---|---|
| `activeModel` | String | `null` | Display name of the currently active model |
| `modelFilePath` | String | `""` | Absolute path to the model file on disk |
| `isModelDownloaded` | Boolean | `false` | Whether any model has been downloaded |
| `onboardingSkipped` | Boolean | `false` | Whether the user skipped the onboarding wizard |
| `systemPrompt` | String | `"You are a helpful assistant."` | System prompt prepended to every LLM request |
| `appTheme` | String | `"Dark"` | Active theme: `"Dark"`, `"Ocean"`, or `"AMOLED"` |

---

## Project Structure

```
Know_Offline/
├── build.gradle                          # Root build: declares AGP + Kotlin Compose plugins
├── settings.gradle                       # Project name "Know Offline", includes :app
├── gradle.properties                     # JVM args, configuration cache, Kotlin code style
├── gradle/
│   └── libs.versions.toml                # Version catalog (AGP 9.2.1, Kotlin 2.2.10, etc.)
├── local.properties                      # (git-ignored) hf.token build-time secret
└── app/
    ├── build.gradle                      # App module: deps, SDK versions, token injection
    └── src/main/
        ├── AndroidManifest.xml           # Permissions, 5 activities, 1 foreground service
        ├── res/
        │   ├── layout/                   # 13 XML layout files (activities, chat bubbles, model cards, nav)
        │   └── values/themes.xml         # Dark, Ocean, AMOLED theme definitions
        └── java/com/niccher/knowoffline/
            ├── OnboardingActivity.java   # First-run wizard: model selection + download
            ├── MainActivity.java         # Chat UI, session management, model switching
            ├── ModelsActivity.java       # Download, list, activate, delete models
            ├── HistoryActivity.java      # Browse, load, delete past chat sessions
            ├── SettingsActivity.java     # System prompt editor, theme picker, model list
            ├── AboutActivity.java        # Static app info screen
            ├── DownloadService.java      # Foreground service: download lifecycle + notification
            ├── HfModelResolver.java      # Hugging Face API client: resolve → download with auth + resume
            ├── LLMInferenceManager.java  # MediaPipe LlmInference singleton: init, generate, release
            ├── ModelInfo.java            # Model catalog (display name, HF repo, quantization hint)
            ├── ChatMessage.java          # In-memory chat message model
            ├── TokenConfig.java          # BuildConfig.HF_TOKEN accessor with validation
            ├── ThemeHelper.java          # Per-activity theme application helper
            ├── db/
            │   ├── AppDatabase.java      # Room database (v3, destructive migration)
            │   ├── ChatSession.java      # Session entity
            │   ├── ChatMessageEntity.java# Message entity with FK to session
            │   └── ChatDao.java          # Room DAO: insert, query, delete sessions/messages
            └── adapters/
                ├── ChatAdapter.java          # RecyclerView adapter: user + AI message bubbles
                ├── ChatHistoryAdapter.java   # RecyclerView adapter: session list
                └── ChatAccordionAdapter.java # RecyclerView adapter: expandable session list
```

---

## Configuration

| Property file | Key | BuildConfig field | Required | Notes |
|---|---|---|---|---|
| `local.properties` | `hf.token` | `HF_TOKEN` | Yes | Read-scope Hugging Face token. Debug builds only. |
| `local.properties` | `kaggle.token` | `KAGGLE_TOKEN` | No | Not currently consumed by any code path. |

The token is read during the `debug` build type via:

```groovy
buildConfigField "String", "HF_TOKEN", "\"${localProperties.getProperty('hf.token', '')}\""
```

Release builds always have `HF_TOKEN = ""`. See `TokenConfig.java` for the security rationale and recommended alternatives if distributing the app publicly.

---

## License

The existing README states the MIT license. No separate `LICENSE` file is present in the repository.

---

## Contributing

1. Fork the repository.
2. Create a feature branch: `git checkout -b feature/my-feature`
3. Commit your changes: `git commit -m 'Add my feature'`
4. Push: `git push origin feature/my-feature`
5. Open a Pull Request.

Do not commit `local.properties` or any file containing real tokens.
