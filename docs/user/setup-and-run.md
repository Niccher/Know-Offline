# Setup and Run (User Guide)

For the quick-start steps, see the root [README.md](../../README.md).

## Why Clone & Build Locally in Android Studio (Security)

We strongly recommend obtaining Know Offline via `git clone` (or a tagged GitHub Release `.zip`) and building it locally in **Android Studio** on your own machine:
- **Full transparency:** You can audit the exact Java source and `AndroidManifest.xml` permissions before installing.
- **Personal signing trust:** You control the APK signing key rather than trusting third-party binaries.
- **Zero credential exposure:** Your optional `local.properties` file stays strictly on your machine and is git-ignored; release builds intentionally strip `BuildConfig.HF_TOKEN`.

## Recommended Device Specs

| Model Tier | Example Model | Disk Space | Recommended RAM |
|------------|---------------|------------|-----------------|
| Tiny / Test | SmolLM 135M, Qwen 2.5 0.5B | ~0.5 GB | 2–3 GB |
| Balanced (Recommended) | Qwen 2.5 1.5B, DeepSeek R1 1.5B, SmolVLM2 2.2B | ~2 GB | 4–6 GB |
| Heavy / High-End | Phi 4 Mini, Gemma 3n E2B, DeepSeek R1 7B | 3–5 GB | 6–8 GB+ |

## First-Run Verification

1. Install the app (`./gradlew installDebug`) and open **Know Offline**.
2. On the **Onboarding** screen, select an ungated model (such as **Qwen 2.5 0.5B IT** or **Qwen 2.5 1.5B IT**) and tap **Download**.
3. Confirm the foreground download notification appears with live percentage progress and Pause/Cancel buttons.
4. Once downloaded, enable **Airplane Mode** (optional) and send a prompt in **MainActivity** to verify 100% offline streaming responses.
5. *(Optional)* Open **Models → Device Benchmark** to measure your device's TTFT (ms), tokens/sec, peak RAM, and thermal delta.
6. *(Optional)* Open **Chat History → ⋮ → Backup / Restore** to export or import your conversations as a `.knowoffline` JSON file.
