package com.niccher.knowoffline;

import android.content.Context;
import android.graphics.Bitmap;
import com.google.mediapipe.tasks.genai.llminference.LlmInference;
import com.google.mediapipe.tasks.genai.llminference.LlmInference.LlmInferenceOptions;
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession;
import com.google.mediapipe.tasks.genai.llminference.GraphOptions;
import com.google.mediapipe.framework.image.MPImage;
import com.google.mediapipe.framework.image.BitmapImageBuilder;

import java.io.File;
import java.util.Locale;

public class LLMInferenceManager {
    private static LLMInferenceManager instance;
    private LlmInference llmInference;
    private LlmInferenceSession activeSession;
    private GenerateListener currentListener;
    private String currentModelPath = null;
    private volatile boolean isCancelled = false;
    private boolean isMultimodal = false;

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

    /** Overloaded initialization method with default non-multimodal setting. */
    public void initializeAsync(Context context, String modelPath, InitializationListener initListener) {
        initializeAsync(context, modelPath, false, initListener);
    }

    /**
     * Initializes the model asynchronously. If the same model path is already
     * loaded, calls onSuccess immediately without reloading.
     */
    public void initializeAsync(Context context, String modelPath, boolean isMultimodal, InitializationListener initListener) {
        // Skip redundant re-initialization for the same model
        if (modelPath != null && modelPath.equals(currentModelPath) && llmInference != null) {
            mainHandler.post(() -> {
                if (initListener != null) initListener.onSuccess();
            });
            return;
        }

        executor.submit(() -> {
            try {
                // Close and release current model and session from native memory
                releaseActiveSession();
                if (llmInference != null) {
                    llmInference.close();
                    llmInference = null;
                    currentModelPath = null;
                }

                File modelFile = new File(modelPath);
                if (!modelFile.exists()) {
                    throw new Exception("Model file does not exist at path: " + modelPath);
                }

                this.isMultimodal = isMultimodal;

                LlmInferenceOptions.Builder optionsBuilder = LlmInferenceOptions.builder()
                        .setModelPath(modelPath);

                if (isMultimodal) {
                    // Vision model requires setting max images capacity
                    optionsBuilder.setMaxNumImages(1);
                }

                LlmInferenceOptions options = optionsBuilder.build();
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
            releaseActiveSession();
            if (llmInference != null) {
                llmInference.close();
                llmInference = null;
                currentModelPath = null;
            }
        });
    }

    private void releaseActiveSession() {
        if (activeSession != null) {
            try {
                activeSession.close();
            } catch (Exception ignored) {}
            activeSession = null;
        }
    }

    public void cancelGeneration() {
        isCancelled = true;
        currentListener = null;
        if (activeSession != null) {
            try {
                activeSession.cancelGenerateResponseAsync();
                activeSession.close();
            } catch (Exception ignored) {}
            activeSession = null;
        }
    }

    /** Convenience overload for text-only prompts. */
    public void generateAsync(String systemPrompt, String userPrompt, GenerateListener listener) {
        generateAsync(systemPrompt, userPrompt, null, listener);
    }

    /**
     * Generates a response asynchronously using a session configuration.
     * Uses LlmInferenceSession to enable vision input processing if model is multimodal.
     */
    public void generateAsync(String systemPrompt, String userPrompt, Bitmap image, GenerateListener listener) {
        if (llmInference == null) {
            listener.onError(new Exception("LLM not initialized. Please select and download a model."));
            return;
        }

        this.isCancelled = false;
        this.currentListener = listener;

        executor.submit(() -> {
            try {
                releaseActiveSession();

                LlmInferenceSession.LlmInferenceSessionOptions.Builder sessionOptions =
                        LlmInferenceSession.LlmInferenceSessionOptions.builder();

                if (isMultimodal) {
                    sessionOptions.setGraphOptions(
                            GraphOptions.builder()
                                    .setEnableVisionModality(true)
                                    .build()
                    );
                }

                activeSession = LlmInferenceSession.createFromOptions(llmInference, sessionOptions.build());

                if (image != null && isMultimodal) {
                    Bitmap scaledImage = scaleBitmapDown(image, 512);
                    MPImage mpImage = new BitmapImageBuilder(scaledImage).build();
                    activeSession.addImage(mpImage);
                }

                // Format the user query globally using optimal system tags depending on model family
                String formattedQuery = formatPromptTemplate(systemPrompt, userPrompt);
                activeSession.addQueryChunk(formattedQuery);

                activeSession.generateResponseAsync(new com.google.mediapipe.tasks.genai.llminference.ProgressListener<String>() {
                    @Override
                    public void run(String partialResult, boolean done) {
                        if (isCancelled) {
                            releaseActiveSession();
                            return;
                        }
                        mainHandler.post(() -> {
                            if (currentListener != null) {
                                currentListener.onPartialResult(partialResult, done);
                            }
                        });
                        if (done) {
                            releaseActiveSession();
                        }
                    }
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (currentListener != null) {
                        currentListener.onError(e);
                    }
                });
            }
        });
    }

    private String formatPromptTemplate(String systemPrompt, String userPrompt) {
        if (currentModelPath == null) {
            return systemPrompt + "\nUser: " + userPrompt + "\nAssistant:";
        }

        String pathLower = currentModelPath.toLowerCase(Locale.getDefault());
        if (pathLower.contains("qwen") || pathLower.contains("deepseek")) {
            return "<|im_start|>system\n" + systemPrompt + "<|im_end|>\n" +
                   "<|im_start|>user\n" + userPrompt + "<|im_end|>\n" +
                   "<|im_start|>assistant\n";
        } else if (pathLower.contains("gemma")) {
            return "<start_of_turn>user\n" + systemPrompt + "\n\n" + userPrompt + "<end_of_turn>\n" +
                   "<start_of_turn>model\n";
        } else {
            return systemPrompt + "\nUser: " + userPrompt + "\nAssistant:";
        }
    }

    private Bitmap scaleBitmapDown(Bitmap bitmap, int maxDimension) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        if (width <= maxDimension && height <= maxDimension) {
            return bitmap;
        }
        int newWidth, newHeight;
        if (width > height) {
            newWidth = maxDimension;
            newHeight = (int) (height * ((float) maxDimension / width));
        } else {
            newHeight = maxDimension;
            newWidth = (int) (width * ((float) maxDimension / height));
        }
        return Bitmap.createScaledBitmap(bitmap, newWidth, newHeight, true);
    }
}
