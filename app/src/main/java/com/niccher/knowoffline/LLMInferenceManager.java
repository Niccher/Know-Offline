package com.niccher.knowoffline;

import android.content.Context;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInference.LlmInferenceOptions;

import java.io.File;

public class LLMInferenceManager {
    private static LLMInferenceManager instance;
    private LlmInference llmInference;
    private GenerateListener currentListener;

    public interface GenerateListener {
        void onPartialResult(String text, boolean done);
        void onError(Exception e);
    }

    private LLMInferenceManager() {}

    public static LLMInferenceManager getInstance() {
        if (instance == null) {
            instance = new LLMInferenceManager();
        }
        return instance;
    }

    public void initialize(Context context, String modelPath) throws Exception {
        if (llmInference != null) {
            llmInference.close();
            llmInference = null;
        }

        File modelFile = new File(modelPath);
        if (!modelFile.exists()) {
            throw new Exception("Model file does not exist at path: " + modelPath);
        }

        LlmInferenceOptions options = LlmInferenceOptions.builder()
                .setModelPath(modelPath)
                .setResultListener((partialResult, done) -> {
                    if (currentListener != null) {
                        currentListener.onPartialResult(partialResult, done);
                    }
                })
                .setErrorListener(error -> {
                    if (currentListener != null) {
                        currentListener.onError(new Exception(error));
                    }
                })
                .build();

        llmInference = LlmInference.createFromOptions(context, options);
    }

    public void generateAsync(String prompt, GenerateListener listener) {
        if (llmInference == null) {
            listener.onError(new Exception("LLM Inference not initialized. Please select and download a model."));
            return;
        }

        this.currentListener = listener;
        llmInference.generateResponseAsync(prompt);
    }
}
