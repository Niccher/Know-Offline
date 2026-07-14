package com.niccher.knowoffline;

/**
 * Catalogue of AI models the app can download and use.
 *
 * IMPORTANT: This no longer hardcodes download URLs or filenames.
 * Hugging Face repos change their exact filenames over time (quantization
 * levels get renamed, old files get deleted, new formats get added), so
 * hardcoded URLs silently rot. Instead, each entry stores a repo ID and a
 * file-selection hint; HfModelResolver queries the HF API at download time
 * to find the actual current filename that matches the hint.
 *
 * gated=true means the repo requires the user's HF account to have
 * accepted a license (e.g. the Gemma license) on huggingface.co before
 * downloads will succeed, even with a valid token.
 */
public class ModelInfo {

    public final String displayName;     // shown in UI
    public final String hfRepoId;        // e.g. "litert-community/Gemma3-1B-IT"
    public final String fileNameHint;    // substring(s) used to pick the right file, e.g. "q8" + ".task"
    public final String preferredExtension; // ".task" or ".litertlm"
    public final String sizeLabel;       // approximate, for UI only — actual size confirmed at resolve time
    public final String description;     // one-line description shown in drawer
    public final boolean gated;          // true if license acceptance is required on huggingface.co
    public final boolean isMultimodal;   // true if model can process images

    public ModelInfo(String displayName, String hfRepoId, String fileNameHint,
                      String preferredExtension, String sizeLabel,
                      String description, boolean gated, boolean isMultimodal) {
        this.displayName = displayName;
        this.hfRepoId = hfRepoId;
        this.fileNameHint = fileNameHint;
        this.preferredExtension = preferredExtension;
        this.sizeLabel = sizeLabel;
        this.description = description;
        this.gated = gated;
        this.isMultimodal = isMultimodal;
    }

    /**
     * All supported models, sourced from the official litert-community
     * org on Hugging Face (Google's pre-converted MediaPipe/LiteRT models).
     * Add new entries here — filenames are resolved dynamically, so you
     * only need the repo ID and a hint for which quantization to prefer.
     */
    public static ModelInfo[] all() {
        return new ModelInfo[]{

            // Ungated — completely free, no license acceptance needed, just a valid HF token
            new ModelInfo(
                "Qwen 2.5 0.5B IT (Ungated)",
                "litert-community/Qwen2.5-0.5B-Instruct",
                "q8",
                ".task",
                "~0.4 GB",
                "CPU — extremely light, fast, ungated model for Android",
                false, false
            ),
            new ModelInfo(
                "Qwen 2.5 1.5B IT (Ungated)",
                "litert-community/Qwen2.5-1.5B-Instruct",
                "q8",
                ".task",
                "~1.2 GB",
                "CPU — balanced speed/smartness, ungated model for Android",
                false, false
            ),
            new ModelInfo(
                "DeepSeek R1 Distill Qwen 1.5B (Ungated)",
                "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
                "q8",
                ".task",
                "~1.8 GB",
                "CPU — reasoning model, MIT licensed, ungated",
                false, false
            ),
            new ModelInfo(
                "SmolLM 135M Instruct (Ungated, test model)",
                "litert-community/SmolLM-135M-Instruct",
                "q8",
                ".task",
                "~0.1 GB",
                "CPU — tiny, good for verifying pipeline (high hallucination)",
                false, false
            ),
            new ModelInfo(
                "PaliGemma 3B Mix 224 (Vision, Ungated)",
                "google/paligemma-3b-mix-224",
                "int4",
                ".task",
                "~2.0 GB",
                "CPU/GPU — Multimodal VLM, supports processing images and text",
                false, true
            ),

            // Gated — requires accepting license on huggingface.co first
            new ModelInfo(
                "Llama 3.2 1B IT (Gated)",
                "litert-community/Llama-3.2-1B-Instruct",
                "q8",
                ".task",
                "~0.6 GB",
                "CPU/GPU — Meta Llama 3.2 license required",
                true, false
            ),
            new ModelInfo(
                "Gemma 3 1B IT (Gated)",
                "litert-community/Gemma3-1B-IT",
                "int4",
                ".task",
                "~0.8 GB",
                "CPU/GPU — Google Gemma 3 license required",
                true, false
            ),
            new ModelInfo(
                "Gemma 2 2B IT (Gated)",
                "litert-community/Gemma2-2B-IT",
                "int4",
                ".task",
                "~1.2 GB",
                "CPU/GPU — Google Gemma 2 license required",
                true, false
            ),
            new ModelInfo(
                "Gemma 4 E2B IT (Gated, LiteRT-LM)",
                "litert-community/gemma-4-E2B-it-litert-lm",
                "int4",
                ".litertlm",
                "~1.8 GB",
                "CPU — Gemma 4 license required",
                true, false
            ),
        };
    }
}
