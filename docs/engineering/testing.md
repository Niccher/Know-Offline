# Testing

## Running Tests

### JVM Unit Tests (Fast, No Device Required)
```bash
./gradlew test
```

### Instrumented Android Tests (Requires Device or Emulator)
```bash
./gradlew connectedAndroidTest
```

## Existing Test Suites

| Test File | Scope | What it Verifies |
|-----------|-------|------------------|
| `app/src/test/java/com/niccher/knowoffline/FeatureCapabilitiesTest.java` | Pure JVM | `ReasoningParser` (`<think>` streaming & complete blocks), `LLMInferenceManager.formatConversationPrompt` (ChatML/Gemma templates, turn window, think-tag stripping), `GenerationConfig` clamping & token budgets, `ModelInfo` RAM requirements, `DocumentTextExtractor` truncation/wrapping/empty-stream rejection, and `ChatAdapter` inline-code markdown escaping. |
| `app/src/test/java/com/niccher/knowoffline/BackupPayloadTest.java` | Pure JVM | `BackupRestoreManager.BackupPayload` JSON round-trip serialization, `CustomModelManager.CustomModel` → `ModelInfo` conversion, malformed JSON handling, catalog prompt templates, path-traversal filename sanitization, and backup version constraints. |
| `app/src/test/java/com/niccher/knowoffline/ReflectionTest.java` | Pure JVM | Inspects MediaPipe `LlmInference` class methods when present on classpath (gracefully skips if native library is unavailable on desktop JVM). |
| `app/src/androidTest/java/com/niccher/knowoffline/ExampleInstrumentedTest.kt` | Device/Emulator | Basic instrumentation context check (`com.niccher.knowoffline`). |

## Writing New Tests

- Keep pure business logic (parsers, prompt formatters, validators, budget calculators, DTO serializers) in package-private or `public static` pure-Java methods so they can be tested in milliseconds under `app/src/test/` without Robolectric or an emulator.
- For database migrations (`MIGRATION_4_5`, etc.) or Keystore `TokenConfig` round-trips, add instrumented tests under `app/src/androidTest/`.
