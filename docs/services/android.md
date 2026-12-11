# Android Application (`:app`)

## Runtime & Build Configuration

| Property | Value | Source |
|----------|-------|--------|
| Namespace / App ID | `com.niccher.knowoffline` | `app/build.gradle` |
| Language | Java 11 (`sourceCompatibility` / `targetCompatibility = 11`) | `app/build.gradle` |
| Android Gradle Plugin | `9.2.1` | `gradle/libs.versions.toml` |
| SDK Versions | `minSdk = 31`, `targetSdk = 34`, `compileSdk = 35` | `app/build.gradle` |
| UI Framework | Material Components (`1.11.0`) XML layouts (Compose disabled) | `app/build.gradle` |
| Inference Engine | MediaPipe `tasks-genai:0.10.35`, `tasks-vision:0.10.35` | `app/build.gradle` |
| Persistence | Room `2.6.1` (SQLite) + Android Keystore AES-GCM | `app/build.gradle`, `TokenConfig.java` |
| Networking & IPC | OkHttp3 `4.12.0`, Gson `2.11.0`, EventBus `3.3.1` | `app/build.gradle` |

## Activities & Services

| Component | Exported | Responsibility |
|-----------|----------|----------------|
| `OnboardingActivity` | `true` (`MAIN`/`LAUNCHER`) | First-run welcome, starter model selection, and initial download flow. |
| `MainActivity` | `false` | Primary chat screen: streaming markdown/reasoning bubbles, image attachment (vision models), document attachment (`DocumentTextExtractor`), voice input (`RecognizerIntent`), and quick model switcher. |
| `ModelsActivity` | `false` | Built-in Hugging Face catalog, concurrent download controls, custom `.task`/`.litertlm` sideloading (`CustomModelManager`), and launcher for `BenchmarkActivity`. |
| `HistoryActivity` | `false` | Real-time search across sessions, pin/rename/swipe-delete (with image cleanup), and JSON backup/restore via `BackupRestoreManager`. |
| `SettingsActivity` | `false` | System prompt & persona presets, Dark/Ocean/AMOLED themes, generation controls (`GenerationConfig`), Keystore-encrypted HF token management + live `whoami-v2` verification, downloaded model deletion, and history clearing. |
| `BenchmarkActivity` | `false` | Sequential 100-token device benchmark across downloaded models measuring TTFT (ms), sustained tok/s, peak PSS RAM (MB), and battery temperature delta (°C). |
| `AboutActivity` | `false` | App metadata and version info. |
| `DownloadService` | `false` (`dataSync`) | Foreground service managing concurrent resumable model downloads and notification actions. |

## Built-in Model Catalog (`ModelInfo.all()`)

| Model | Hugging Face Repo | Format / Hint | Approx. Size | Min RAM | Multimodal | Gated | Prompt Template |
|-------|-------------------|---------------|--------------|---------|------------|-------|-----------------|
| Qwen 2.5 0.5B IT | `litert-community/Qwen2.5-0.5B-Instruct` | `.task` / `q8` | ~0.4 GB | 3 GB | No | No | `chatml` |
| Qwen 2.5 1.5B IT | `litert-community/Qwen2.5-1.5B-Instruct` | `.task` / `q8` | ~1.2 GB | 4 GB | No | No | `chatml` |
| DeepSeek R1 Distill Qwen 1.5B | `litert-community/DeepSeek-R1-Distill-Qwen-1.5B` | `.litertlm` / `int4` | ~1.8 GB | 4 GB | No | No | `chatml` |
| SmolLM 135M Instruct | `litert-community/SmolLM-135M-Instruct` | `.task` / `q8` | ~0.1 GB | 2 GB | No | No | `chatml` |
| SmolVLM2 2.2B Instruct | `litert-community/SmolVLM2-2.2B` | `.litertlm` / `int4` | ~1.8 GB | 4 GB | Yes | No | `chatml` |
| Phi 4 Mini Instruct | `litert-community/Phi-4-mini-instruct` | `.litertlm` / `int4` | ~2.2 GB | 6 GB | No | No | `plain` |
| DeepSeek R1 Distill Qwen 7B | `litert-community/DeepSeek-R1-Distill-Qwen-7B` | `.litertlm` / `int4` | ~4.4 GB | 8 GB | No | No | `chatml` |
| Gemma 3n E2B IT | `google/gemma-3n-E2B-it-litert-lm` | `.litertlm` / `gemma-3n-E2B-it-int4` | ~3.7 GB | 6 GB | Yes | Yes | `gemma` |

## Common Gradle Tasks

```bash
./gradlew assembleDebug          # Build debug APK
./gradlew installDebug           # Install debug APK onto connected device/emulator
./gradlew test                   # Run JVM unit tests
./gradlew connectedAndroidTest   # Run instrumented tests on device/emulator
./gradlew lint                   # Run Android Lint static analysis
```

## Developer Recipes

- **Add a new built-in model:** Add a `new ModelInfo(...)` entry in `ModelInfo.all()` with the Hugging Face repo ID, file hint, preferred extension (`.task` or `.litertlm`), `promptTemplate`, and `minRamGb`. Do not hardcode direct download URLs.
- **Add a new prompt template family:** Update `LLMInferenceManager.resolveTemplateFamily()` and the `switch (family)` block in `formatConversationPrompt()`, then add a unit test in `FeatureCapabilitiesTest.java`.
- **Add a new Activity:** Create the Activity + XML layout, call `ThemeHelper.applyTheme(this)` before `super.onCreate(...)`, and register it in `AndroidManifest.xml` with `android:exported="false"`.
