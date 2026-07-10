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

    public interface InitializationListener {
        void onSuccess();
        void onError(Exception e);
    }

    private final java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());

    private LLMInferenceManager() {}

    public static LLMInferenceManager getInstance() {
        if (instance == null) {
            instance = new LLMInferenceManager();
        }
        return instance;
    }

    public void initializeAsync(Context context, String modelPath, InitializationListener initListener) {
        executor.submit(() -> {
            try {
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
                        .build();

                llmInference = LlmInference.createFromOptions(context, options);
                
                mainHandler.post(() -> {
                    if (initListener != null) initListener.onSuccess();
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (initListener != null) initListener.onError(e);
                });
            }
        });
    }

    public void generateAsync(String prompt, GenerateListener listener) {
        if (llmInference == null) {
            listener.onError(new Exception("LLM Inference not initialized. Please select and download a model."));
            return;
        }

        this.currentListener = listener;
        try {
            llmInference.generateResponseAsync(prompt, (partialResult, done) -> {
                if (currentListener != null) {
                    currentListener.onPartialResult(partialResult, done);
                }
            });
        } catch (Exception e) {
            listener.onError(e);
        }
    }
}
