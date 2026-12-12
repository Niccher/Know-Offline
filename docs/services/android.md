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

## Model Formats, Quantization & Parameter Trade-offs

Know Offline uses **Google MediaPipe / LiteRT** pre-converted formats (`.task` and `.litertlm`), not `llama.cpp` GGUF files:

- **Default quantizations in use:**
  - **`q8` (8-bit quantization, `.task`):** Used for compact `0.1B–1.5B` models (`Qwen 2.5 0.5B/1.5B`, `SmolLM 135M`). At small parameter counts, 8-bit weights preserve instruction-following quality while still fitting inside 0.1–1.2 GB of storage and 2–4 GB of RAM.
  - **`int4` (4-bit quantization, `.litertlm`):** Used for larger `1.5B–7B` reasoning and vision models (`DeepSeek R1 Distill`, `SmolVLM2 2.2B`, `Phi 4 Mini`, `Gemma 3n E2B`). 4-bit quantization cuts weight memory by ~4× vs. FP16, making 2B–7B models runnable on consumer phones without triggering Android's Low Memory Killer (LMK).
- **Benefits of larger parameter counts & lower quantization (higher precision, e.g., `q8` vs. `int4`):**
  - **Stronger reasoning & world knowledge:** Jumping from `0.5B` → `1.5B` → `7B` dramatically reduces hallucinations, improves multi-step coding/math accuracy, and handles longer document context.
  - **Higher precision (`q8` / FP16 vs. `int4`):** Retains finer nuance in code syntax, multilingual text, and edge-case reasoning, at the cost of ~2× RAM/storage footprint, slower time-to-first-token (TTFT), lower tok/s, and higher battery/thermal draw.
- **Custom sideloading:** Power users with 12–16 GB RAM flagship devices can sideload higher-precision or larger `.task`/`.litertlm` weights via **Models → Import Local Model** (`CustomModelManager`).

## R8 / ProGuard Keep Rules

Production keep rules live in `app/src/main/keepRules/rules.keep`, preserving Greenrobot EventBus `@Subscribe` methods, `com.niccher.knowoffline.events.**` classes, and Gson DTO models (`BackupRestoreManager$*`, `CustomModelManager$CustomModel`).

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
