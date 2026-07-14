package com.niccher.knowoffline;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInference.LlmInferenceOptions;

import java.io.File;

public class LLMInferenceManager {
    private static LLMInferenceManager instance;
    private LlmInference llmInference;
    private GenerateListener currentListener;
    private String currentModelPath = null;

    public interface GenerateListener {
        void onPartialResult(String text, boolean done);
        void onError(Exception e);
    }

    public interface InitializationListener {
        void onSuccess();
        void onError(Exception e);
    }

    private final java.util.concurrent.ExecutorService executor =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler mainHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private LLMInferenceManager() {}

    public static LLMInferenceManager getInstance() {
        if (instance == null) {
            instance = new LLMInferenceManager();
        }
        return instance;
    }

    /** Returns true if a model is currently loaded and ready to generate. */
    public boolean isInitialized() {
        return llmInference != null;
    }

    /** Returns the file path of the currently-loaded model, or null if none. */
    public String getCurrentModelPath() {
        return currentModelPath;
    }

    /**
     * Initializes the model asynchronously. If the same model path is already
     * loaded, calls onSuccess immediately without reloading.
     */
    public void initializeAsync(Context context, String modelPath, InitializationListener initListener) {
        // Skip redundant re-initialization for the same model
        if (modelPath != null && modelPath.equals(currentModelPath) && llmInference != null) {
            mainHandler.post(() -> {
                if (initListener != null) initListener.onSuccess();
            });
            return;
        }

        executor.submit(() -> {
            try {
                // Close and release current model from native memory
                if (llmInference != null) {
                    llmInference.close();
                    llmInference = null;
                    currentModelPath = null;
                }

                File modelFile = new File(modelPath);
                if (!modelFile.exists()) {
                    throw new Exception("Model file does not exist at path: " + modelPath);
                }

                LlmInferenceOptions options = LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .build();

                llmInference = LlmInference.createFromOptions(context, options);
                currentModelPath = modelPath;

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

    /**
     * Explicitly releases the model from native memory. Call when you want to
     * free RAM without loading a new model (e.g. on low memory).
     */
    public void releaseModel() {
        executor.submit(() -> {
            if (llmInference != null) {
                llmInference.close();
                llmInference = null;
                currentModelPath = null;
            }
        });
    }

    /** Convenience overload for text-only prompts. */
    public void generateAsync(String prompt, GenerateListener listener) {
        generateAsync(prompt, null, listener);
    }

    /**
     * Generates a response asynchronously. If {@code image} is non-null and the
     * loaded model supports vision (multimodal), the image is passed alongside
     * the prompt. If the model is text-only, the image is silently ignored and
     * only the text prompt is sent.
     */
    public void generateAsync(String prompt, Bitmap image, GenerateListener listener) {
        if (llmInference == null) {
            listener.onError(new Exception("LLM not initialized. Please select and download a model."));
            return;
        }

        this.currentListener = listener;
        try {
            // MediaPipe tasks-genai does not yet expose a stable multimodal API on all
            // versions; we attempt image-aware generation and fall back to text-only.
            if (image != null) {
                try {
                    // Reflective call so the code compiles even on older tasks-genai builds
                    // that lack addImage(). On supported builds this will succeed.
                    llmInference.getClass()
                            .getMethod("addImage", Bitmap.class)
                            .invoke(llmInference, image);
                } catch (NoSuchMethodException ignored) {
                    // tasks-genai version does not support addImage — fall through to text-only
                } catch (Exception e) {
                    mainHandler.post(() -> listener.onError(e));
                    return;
                }
            }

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
