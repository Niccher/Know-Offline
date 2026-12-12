# User Configuration

## Build-Time Variables (`local.properties` / `local.properties.example`)

Copy [local.properties.example](../../local.properties.example) to `local.properties` (or let Android Studio generate `sdk.dir` automatically). `local.properties` is git-ignored and never committed.

| Variable | Service | Required | Example | Purpose & Storage |
|----------|---------|----------|---------|-------------------|
| `sdk.dir` | Android Gradle | Yes | `/path/to/Android/Sdk` | Path to local Android SDK (local machine only; never committed). |
| `hf.token` | Android Debug Build | No | `hf_abc123...` | Optional debug-only fallback Hugging Face read token. Intentionally compiled as `""` in `release` builds so no developer key can leak into an APK. |

## How User Keys Are Stored at Runtime

When a user enters a personal Hugging Face token in **Settings**, `TokenConfig.java` encrypts it using an **Android Keystore AES-256-GCM** key (`KnowOfflineHfTokenKey`) and writes only the Base64 ciphertext and IV to `KnowOfflineSecrets.xml`, which is explicitly excluded from Android Cloud Backup and Device Transfer in `backup_rules.xml` and `data_extraction_rules.xml`.

## In-App Settings (`SettingsActivity`)

| Setting | Default | Purpose |
|---------|---------|---------|
| **Personal Hugging Face Token** | Empty | Required only for gated models (e.g., Gemma 3n). Stored encrypted via Android Keystore AES-256-GCM; includes a **Test Token** button. |
| **System Prompt & Persona Presets** | `"You are a helpful assistant."` | Customizes assistant behavior (Default, Coding Expert, Creative Writer, Language Translator, Sarcastic Bot). |
| **Theme** | `Dark` | Switches between `Dark`, `Ocean`, and `AMOLED` (with Android 12+ Material You support). |
| **Backend** | `AUTO` (`DEFAULT`) | Selects `AUTO`, `CPU`, or `GPU` acceleration for MediaPipe inference. |
| **Temperature / Top-K / Top-P** | `0.7` / `40` / `0.95` | Controls sampling creativity (`0.0–1.5`, `1–100`, `0.10–1.00`). |
| **Max Tokens** | `1024` | Context + output budget (`512`, `1024`, `2048`, or `4096`). Higher values require more RAM. |
| **Context Turns** | `6` | Number of prior conversation turns sent to the model (`0` = single-turn, up to `12`). |
| **Hide Generation Metrics** | `false` | Hides latency and tok/s stats below AI chat bubbles. |
