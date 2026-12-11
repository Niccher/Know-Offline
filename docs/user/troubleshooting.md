# Troubleshooting (User)

- **Download returns HTTP 401 or 403:**
  - Free/ungated models (Qwen 2.5, DeepSeek R1 Distill, SmolVLM2, Phi 4 Mini) do not require a token.
  - Gated models (such as **Gemma 3n E2B**) require you to accept the license on HuggingFace.co while signed in, then save a read-only `hf_...` token in **Settings → Hugging Face Token** and tap **Test Token**.
- **Download paused or interrupted on flaky Wi-Fi:**
  - Tap **Resume** in the notification or **Models** screen. `HfModelResolver` uses HTTP `Range` headers to continue from the bytes already saved on disk.
- **App crashes or feels slow when loading a 7B / Vision model:**
  - Large models need 6–8 GB+ device RAM. Try a lighter model (e.g., **Qwen 2.5 0.5B** or **1.5B**), reduce **Max Tokens** to `512` or `1024`, or switch **Backend** between `CPU` and `GPU` in **Settings**.
- **Document attachment rejected:**
  - Local document extraction supports plain-text/code formats (`.txt`, `.md`, `.csv`, `.json`, `.log`, source code) up to **10 MB**. Binary `.pdf` extraction is not yet bundled.
- **Emulator runs out of disk space:**
  - Increase your AVD's internal storage to at least **8–10 GB** in Android Studio Device Manager before downloading multi-gigabyte models.
