package com.niccher.knowoffline;

/** Represents a single AI model that can be downloaded for on-device inference. */
public class ModelInfo {
    public final String displayName;    // e.g. "Google Gemma 2B IT"
    public final String fileName;       // e.g. "gemma_2b_it_cpu_int8.bin"
    public final String downloadUrl;
    public final String sizeLabel;      // e.g. "1.4 GB"

    public ModelInfo(String displayName, String fileName, String downloadUrl, String sizeLabel) {
        this.displayName = displayName;
        this.fileName = fileName;
        this.downloadUrl = downloadUrl;
        this.sizeLabel = sizeLabel;
    }

    /** Returns all models the app supports. */
    public static ModelInfo[] all() {
        return new ModelInfo[]{
            new ModelInfo(
                "Google Gemma 2B IT",
                "gemma_2b_it_cpu_int8.bin",
                "https://storage.googleapis.com/mediapipe-models/llm_inference/gemma_2b_it/cpu/1/gemma_2b_it_cpu_int8.bin",
                "1.4 GB"
            ),
            new ModelInfo(
                "Microsoft Phi-2",
                "phi_2_cpu_int8.bin",
                "https://storage.googleapis.com/mediapipe-models/llm_inference/phi_2/cpu/1/phi_2_cpu_int8.bin",
                "2.8 GB"
            ),
            new ModelInfo(
                "TII Falcon 1B",
                "falcon_1b_cpu_int8.bin",
                "https://storage.googleapis.com/mediapipe-models/llm_inference/falcon_1b/cpu/1/falcon_1b_cpu_int8.bin",
                "1.2 GB"
            ),
        };
    }
}
