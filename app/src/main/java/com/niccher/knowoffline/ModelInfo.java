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
    public final boolean isCustom;       // true if user sideloaded
    public final String customFilePath;  // local file path if isCustom
    public final String promptTemplate;  // "chatml", "gemma", "llama3", "plain"
    public final int minRamGb;           // recommended minimum device RAM in GB

    public ModelInfo(String displayName, String hfRepoId, String fileNameHint,
                      String preferredExtension, String sizeLabel,
                      String description, boolean gated, boolean isMultimodal) {
        this(displayName, hfRepoId, fileNameHint, preferredExtension, sizeLabel,
             description, gated, isMultimodal, "chatml", 4);
    }

    public ModelInfo(String displayName, String hfRepoId, String fileNameHint,
                      String preferredExtension, String sizeLabel,
                      String description, boolean gated, boolean isMultimodal,
                      String promptTemplate, int minRamGb) {
        this(displayName, hfRepoId, fileNameHint, preferredExtension, sizeLabel,
             description, gated, isMultimodal, false, null, promptTemplate, minRamGb);
    }

    public ModelInfo(String displayName, String customFilePath, String sizeLabel,
                     boolean isMultimodal, String promptTemplate) {
        this(displayName,
             "custom:" + (customFilePath != null ? new java.io.File(customFilePath).getName() : displayName),
             "",
             customFilePath != null && customFilePath.endsWith(".task") ? ".task" : ".litertlm",
             sizeLabel,
             "Custom Local Model",
             false,
             isMultimodal,
             true,
             customFilePath,
             promptTemplate != null ? promptTemplate : "chatml",
             4);
    }

    public ModelInfo(String displayName, String hfRepoId, String fileNameHint,
                      String preferredExtension, String sizeLabel,
                      String description, boolean gated, boolean isMultimodal,
                      boolean isCustom, String customFilePath, String promptTemplate, int minRamGb) {
        this.displayName = displayName;
        this.hfRepoId = hfRepoId;
        this.fileNameHint = fileNameHint;
        this.preferredExtension = preferredExtension;
        this.sizeLabel = sizeLabel;
        this.description = description;
        this.gated = gated;
        this.isMultimodal = isMultimodal;
        this.isCustom = isCustom;
        this.customFilePath = customFilePath;
        this.promptTemplate = promptTemplate;
        this.minRamGb = Math.max(1, minRamGb);
    }

    public static java.util.List<ModelInfo> getAll(android.content.Context context) {
        java.util.List<ModelInfo> list = new java.util.ArrayList<>();
        if (context != null) {
            for (CustomModelManager.CustomModel cm : CustomModelManager.getCustomModels(context)) {
                list.add(cm.toModelInfo());
            }
        }
        java.util.Collections.addAll(list, all());
        return list;
    }

    /**
     * Finds a completed local model binary for {@code model} in {@code dir},
     * explicitly ignoring incomplete {@code .part} download files and zero-byte files.
     */
    public static java.io.File findDownloadedFile(java.io.File dir, ModelInfo model) {
        if (model == null) return null;
        if (model.isCustom && model.customFilePath != null) {
            java.io.File cf = new java.io.File(model.customFilePath);
            return (cf.exists() && cf.isFile() && cf.length() > 0 && !cf.getName().endsWith(".part")) ? cf : null;
        }
        if (dir == null || !dir.exists() || model.hfRepoId == null) return null;
        String slug = model.hfRepoId.replace("/", "_");
        java.io.File[] files = dir.listFiles();
        if (files == null) return null;
        for (java.io.File f : files) {
            String name = f.getName();
            if (f.isFile() && name.startsWith(slug) && !name.endsWith(".part") && f.length() > 0) {
                return f;
            }
        }
        return null;
    }

    /**
     * All supported models, sourced from the official litert-community
     * org on Hugging Face (Google's pre-converted MediaPipe/LiteRT models).
     * Add new entries here — filenames are resolved dynamically, so you
     * only need the repo ID and a hint for which quantization to prefer.
     */
    public static ModelInfo[] all() {
        return new ModelInfo[]{

            // Ungated — completely free, no license acceptance needed
            new ModelInfo(
                "Qwen 2.5 0.5B IT (Ungated)",
                "litert-community/Qwen2.5-0.5B-Instruct",
                "q8",
                ".task",
                "~0.4 GB",
                "CPU — extremely light, fast, ungated model for Android",
                false, false, "chatml", 3
            ),
            new ModelInfo(
                "Qwen 2.5 1.5B IT (Ungated)",
                "litert-community/Qwen2.5-1.5B-Instruct",
                "q8",
                ".task",
                "~1.2 GB",
                "CPU — balanced speed/smartness, ungated model for Android",
                false, false, "chatml", 4
            ),
            new ModelInfo(
                "DeepSeek R1 Distill Qwen 1.5B (Ungated)",
                "litert-community/DeepSeek-R1-Distill-Qwen-1.5B",
                "int4",
                ".litertlm",
                "~1.8 GB",
                "CPU — reasoning model, MIT licensed, ungated",
                false, false, "chatml", 4
            ),
            new ModelInfo(
                "SmolLM 135M Instruct (Ungated, test model)",
                "litert-community/SmolLM-135M-Instruct",
                "q8",
                ".task",
                "~0.1 GB",
                "CPU — tiny, good for verifying pipeline (high hallucination)",
                false, false, "chatml", 2
            ),
            new ModelInfo(
                "SmolVLM2 2.2B Instruct (Vision, Ungated)",
                "litert-community/SmolVLM2-2.2B",
                "int4",
                ".litertlm",
                "~1.8 GB",
                "CPU/GPU — Fully open VLM, works immediately for vision/OCR",
                false, true, "chatml", 4
            ),
            new ModelInfo(
                "Phi 4 Mini Instruct (Ungated)",
                "litert-community/Phi-4-mini-instruct",
                "int4",
                ".litertlm",
                "~2.2 GB",
                "CPU — high-performance reasoning model from Microsoft",
                false, false, "plain", 6
            ),
            new ModelInfo(
                "DeepSeek R1 Distill Qwen 7B (Ungated)",
                "litert-community/DeepSeek-R1-Distill-Qwen-7B",
                "int4",
                ".litertlm",
                "~4.4 GB",
                "CPU — powerful reasoning, requires 8GB+ RAM devices",
                false, false, "chatml", 8
            ),

            // Gated — requires accepting license on huggingface.co first
            new ModelInfo(
                "Gemma 3n E2B IT (Vision Preview, Gated)",
                "google/gemma-3n-E2B-it-litert-lm",
                "gemma-3n-E2B-it-int4",
                ".litertlm",
                "~3.7 GB",
                "CPU/GPU — Gemma 3 vision-language model, supports image/text",
                true, true, "gemma", 6
            ),
        };
    }
}
