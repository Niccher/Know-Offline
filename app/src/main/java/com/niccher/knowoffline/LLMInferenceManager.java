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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Thread-safe singleton manager for local, on-device LLM inference using Google MediaPipe / LiteRT.
 *
 * <p>Concurrency & Lifecycle:
 * Native MediaPipe model loading, session execution, and generation are offloaded to a dedicated
 * single-thread executor to prevent blocking the Android main Looper thread. Partial token results
 * and completion notifications are posted back to the main thread through {@link android.os.Handler}.
 * Memory deallocation must be explicitly managed via {@link #releaseModel()} when switching or
 * deleting models to free native weights from RAM.</p>
 */
public class LLMInferenceManager {
    private static volatile LLMInferenceManager instance;
    private volatile LlmInference llmInference;
    private volatile LlmInferenceSession activeSession;
    private volatile GenerateListener currentListener;
    private volatile String currentModelPath = null;
    private volatile boolean isCancelled = false;
    private volatile boolean isMultimodal = false;

    private volatile String activePromptTemplate = null;
    private volatile GenerationConfig generationConfig = GenerationConfig.defaults();
    private volatile int loadedMaxTokens = -1;
    private volatile String loadedBackend = null;
    private volatile boolean loadedMultimodal = false;

    public interface GenerateListener {
        void onPartialResult(String text, boolean done);
        void onError(Exception e);
    }

    public interface BenchmarkListener {
        void onFirstToken(long ttftMs);
        void onToken(int tokenCount, String text);
        void onComplete(long ttftMs, float sustainedTps, int totalTokens, long totalElapsedMs);
        void onError(Exception e);
    }

    public interface InitializationListener {
        void onSuccess();
        void onError(Exception e);
    }

    public void setActivePromptTemplate(String template) {
        this.activePromptTemplate = template;
    }

    public void setGenerationConfig(GenerationConfig config) {
        this.generationConfig = (config != null) ? config : GenerationConfig.defaults();
    }

    public GenerationConfig getGenerationConfig() {
        return generationConfig;
    }

    /**
     * Returns true if the currently loaded engine matches the given path, multimodal flag,
     * and engine-level generation parameters (maxTokens & backend).
     */
    public boolean isLoadedWith(String modelPath, boolean isMultimodal, GenerationConfig config) {
        if (llmInference == null || modelPath == null || !modelPath.equals(currentModelPath)) {
            return false;
        }
        GenerationConfig cfg = (config != null) ? config : GenerationConfig.defaults();
        return this.loadedMultimodal == isMultimodal
                && this.loadedMaxTokens == cfg.maxTokens
                && cfg.backend.equals(this.loadedBackend);
    }

    private final java.util.concurrent.ExecutorService executor =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    private final android.os.Handler mainHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());

    private LLMInferenceManager() {}

    public static LLMInferenceManager getInstance() {
        if (instance == null) {
            synchronized (LLMInferenceManager.class) {
                if (instance == null) {
                    instance = new LLMInferenceManager();
                }
            }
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
     * Initializes the model asynchronously. Reloads the native engine if the model path,
     * multimodal mode, maxTokens, or preferred backend changed.
     */
    public void initializeAsync(Context context, String modelPath, boolean isMultimodal, InitializationListener initListener) {
        final GenerationConfig cfg = GenerationConfig.load(context);
        this.generationConfig = cfg;

        // Skip redundant re-initialization if model and engine-level options are unchanged
        if (isLoadedWith(modelPath, isMultimodal, cfg)) {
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
                    loadedMaxTokens = -1;
                    loadedBackend = null;
                }

                File modelFile = new File(modelPath);
                if (!modelFile.exists()) {
                    throw new Exception("Model file does not exist at path: " + modelPath);
                }

                this.isMultimodal = isMultimodal;

                LlmInferenceOptions.Builder optionsBuilder = LlmInferenceOptions.builder()
                        .setModelPath(modelPath)
                        .setMaxTokens(cfg.maxTokens)
                        .setMaxTopK(100);

                if (GenerationConfig.BACKEND_CPU.equals(cfg.backend)) {
                    optionsBuilder.setPreferredBackend(LlmInference.Backend.CPU);
                } else if (GenerationConfig.BACKEND_GPU.equals(cfg.backend)) {
                    optionsBuilder.setPreferredBackend(LlmInference.Backend.GPU);
                } else {
                    optionsBuilder.setPreferredBackend(LlmInference.Backend.DEFAULT);
                }

                if (isMultimodal) {
                    // Vision model requires setting max images capacity
                    optionsBuilder.setMaxNumImages(1);
                }

                LlmInferenceOptions options = optionsBuilder.build();
                llmInference = LlmInference.createFromOptions(context, options);
                currentModelPath = modelPath;
                loadedMaxTokens = cfg.maxTokens;
                loadedBackend = cfg.backend;
                loadedMultimodal = isMultimodal;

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

    private final java.util.concurrent.atomic.AtomicBoolean isGenerating =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    /**
     * Explicitly releases the model from native memory. Call when you want to
     * free RAM without loading a new model (e.g. on low memory).
     */
    public void releaseModel() {
        executor.submit(() -> {
            if (isGenerating.get()) {
                if (activeSession != null) {
                    try {
                        activeSession.cancelGenerateResponseAsync();
                    } catch (Exception ignored) {}
                }
                long timeout = System.currentTimeMillis() + 3000;
                while (isGenerating.get() && System.currentTimeMillis() < timeout) {
                    try {
                        Thread.sleep(50);
                    } catch (InterruptedException ignored) {}
                }
            }
            releaseActiveSession();
            if (llmInference != null) {
                try {
                    llmInference.close();
                } catch (Exception ignored) {}
                llmInference = null;
                currentModelPath = null;
                loadedMaxTokens = -1;
                loadedBackend = null;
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
            } catch (Exception ignored) {}
        }
        if (!isGenerating.get()) {
            releaseActiveSession();
        }
    }

    /** Convenience overload for single-turn text-only prompts. */
    public void generateAsync(String systemPrompt, String userPrompt, GenerateListener listener) {
        generateAsync(systemPrompt, Collections.emptyList(), userPrompt, null, listener);
    }

    /** Convenience overload for single-turn prompts with optional image. */
    public void generateAsync(String systemPrompt, String userPrompt, Bitmap image, GenerateListener listener) {
        generateAsync(systemPrompt, Collections.emptyList(), userPrompt, image, listener);
    }

    /**
     * Generates a response asynchronously using the active {@link GenerationConfig} and
     * multi-turn conversation history.
     *
     * <p>Prior messages in {@code history} are trimmed to {@code generationConfig.contextTurns}
     * pairs and formatted using the active model family's native chat template.</p>
     */
    public void generateAsync(String systemPrompt, List<ChatMessage> history, String userPrompt,
                              Bitmap image, GenerateListener listener) {
        if (llmInference == null) {
            listener.onError(new Exception("LLM not initialized. Please select and download a model."));
            return;
        }

        final List<ChatMessage> historySnapshot = (history != null && !history.isEmpty())
                ? new ArrayList<>(history) : Collections.emptyList();
        final GenerationConfig cfg = this.generationConfig != null ? this.generationConfig : GenerationConfig.defaults();

        this.isCancelled = false;
        this.currentListener = listener;

        executor.submit(() -> {
            try {
                releaseActiveSession();

                LlmInferenceSession.LlmInferenceSessionOptions.Builder sessionOptions =
                        LlmInferenceSession.LlmInferenceSessionOptions.builder()
                                .setTemperature(cfg.temperature)
                                .setTopK(cfg.topK)
                                .setTopP(cfg.topP);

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

                // Format the multi-turn conversation using the active model family's chat template
                int maxContextChars = cfg.getMaxPromptChars();
                String formattedQuery = formatConversationPrompt(
                        activePromptTemplate,
                        currentModelPath,
                        systemPrompt,
                        historySnapshot,
                        userPrompt,
                        cfg.contextTurns,
                        maxContextChars
                );
                activeSession.addQueryChunk(formattedQuery);

                isGenerating.set(true);
                activeSession.generateResponseAsync(new com.google.mediapipe.tasks.genai.llminference.ProgressListener<String>() {
                    @Override
                    public void run(String partialResult, boolean done) {
                        if (isCancelled) {
                            if (done) {
                                isGenerating.set(false);
                                releaseActiveSession();
                            }
                            return;
                        }
                        mainHandler.post(() -> {
                            if (currentListener != null) {
                                currentListener.onPartialResult(partialResult, done);
                            }
                        });
                        if (done) {
                            isGenerating.set(false);
                            releaseActiveSession();
                        }
                    }
                });
            } catch (Exception e) {
                isGenerating.set(false);
                mainHandler.post(() -> {
                    if (currentListener != null) {
                        currentListener.onError(e);
                    }
                });
            }
        });
    }

    public void generateBenchmarkAsync(String systemPrompt, String userPrompt, int maxTokens, BenchmarkListener listener) {
        if (llmInference == null) {
            if (listener != null) listener.onError(new Exception("LLM not initialized."));
            return;
        }

        this.isCancelled = false;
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
                String formattedQuery = formatPromptTemplate(systemPrompt, userPrompt);
                activeSession.addQueryChunk(formattedQuery);

                final long startTimeMs = System.currentTimeMillis();
                final long[] firstTokenTimeMs = {0};
                final int[] tokensGenerated = {0};
                final boolean[] isCancelling = {false};
                final float[] finalTps = {0};
                final int[] finalTokens = {0};
                final long[] finalTtft = {0};
                final long[] finalElapsed = {0};

                isGenerating.set(true);
                activeSession.generateResponseAsync(new com.google.mediapipe.tasks.genai.llminference.ProgressListener<String>() {
                    @Override
                    public void run(String partialResult, boolean done) {
                        if (isCancelled) {
                            if (done) {
                                isGenerating.set(false);
                                releaseActiveSession();
                            }
                            return;
                        }

                        long now = System.currentTimeMillis();
                        if (partialResult != null && !partialResult.isEmpty()) {
                            if (firstTokenTimeMs[0] == 0) {
                                firstTokenTimeMs[0] = now;
                                long ttft = now - startTimeMs;
                                mainHandler.post(() -> {
                                    if (listener != null) listener.onFirstToken(ttft);
                                });
                            }
                            if (!isCancelling[0]) {
                                tokensGenerated[0]++;
                                final int currentCount = tokensGenerated[0];
                                mainHandler.post(() -> {
                                    if (listener != null) listener.onToken(currentCount, partialResult);
                                });
                            }
                        }

                        // Reached target token limit: snapshot benchmark metrics and request cancellation.
                        // Do NOT close session or notify listener yet: wait for done == true from native C++ engine.
                        if (tokensGenerated[0] >= maxTokens && !isCancelling[0] && !done) {
                            isCancelling[0] = true;
                            long totalElapsedMs = now - startTimeMs;
                            long ttft = firstTokenTimeMs[0] > 0 ? (firstTokenTimeMs[0] - startTimeMs) : totalElapsedMs;
                            long decodingElapsedMs = now - (firstTokenTimeMs[0] > 0 ? firstTokenTimeMs[0] : startTimeMs);
                            float sustainedTps = 0;
                            if (tokensGenerated[0] > 1 && decodingElapsedMs > 0) {
                                sustainedTps = (tokensGenerated[0] - 1) / (decodingElapsedMs / 1000.0f);
                            } else if (totalElapsedMs > 0) {
                                sustainedTps = tokensGenerated[0] / (totalElapsedMs / 1000.0f);
                            }

                            finalTtft[0] = ttft;
                            finalTps[0] = sustainedTps;
                            finalTokens[0] = tokensGenerated[0];
                            finalElapsed[0] = totalElapsedMs;

                            if (activeSession != null) {
                                try {
                                    activeSession.cancelGenerateResponseAsync();
                                } catch (Exception ignored) {}
                            }
                            return;
                        }

                        if (done) {
                            isGenerating.set(false);
                            if (!isCancelling[0]) {
                                long totalElapsedMs = now - startTimeMs;
                                long ttft = firstTokenTimeMs[0] > 0 ? (firstTokenTimeMs[0] - startTimeMs) : totalElapsedMs;
                                long decodingElapsedMs = now - (firstTokenTimeMs[0] > 0 ? firstTokenTimeMs[0] : startTimeMs);
                                float sustainedTps = 0;
                                if (tokensGenerated[0] > 1 && decodingElapsedMs > 0) {
                                    sustainedTps = (tokensGenerated[0] - 1) / (decodingElapsedMs / 1000.0f);
                                } else if (totalElapsedMs > 0) {
                                    sustainedTps = tokensGenerated[0] / (totalElapsedMs / 1000.0f);
                                }

                                finalTtft[0] = ttft;
                                finalTps[0] = sustainedTps;
                                finalTokens[0] = tokensGenerated[0];
                                finalElapsed[0] = totalElapsedMs;
                            }

                            // Safely release session now that native decoding loop has returned and released locks
                            releaseActiveSession();

                            final float outTps = finalTps[0];
                            final int outTokens = finalTokens[0];
                            final long outTtft = finalTtft[0];
                            final long outElapsed = finalElapsed[0];

                            mainHandler.post(() -> {
                                if (listener != null) {
                                    listener.onComplete(outTtft, outTps, outTokens, outElapsed);
                                }
                            });
                        }
                    }
                });
            } catch (Exception e) {
                isGenerating.set(false);
                mainHandler.post(() -> {
                    if (listener != null) listener.onError(e);
                });
            }
        });
    }

    private String formatPromptTemplate(String systemPrompt, String userPrompt) {
        return formatConversationPrompt(
                activePromptTemplate, currentModelPath, systemPrompt,
                Collections.emptyList(), userPrompt, 0, 4096);
    }

    /**
     * Resolves the canonical template family ("llama3", "gemma", "chatml", or "plain")
     * from an explicit template key or by inspecting the model filename.
     */
    static String resolveTemplateFamily(String explicitTemplate, String modelPath) {
        if (explicitTemplate != null && !explicitTemplate.trim().isEmpty()) {
            String tmpl = explicitTemplate.toLowerCase(Locale.US).trim();
            if ("llama3".equals(tmpl) || "llama".equals(tmpl)) return "llama3";
            if ("gemma".equals(tmpl)) return "gemma";
            if ("chatml".equals(tmpl) || "qwen".equals(tmpl) || "deepseek".equals(tmpl)) return "chatml";
            if ("plain".equals(tmpl)) return "plain";
        }
        if (modelPath != null) {
            String pathLower = modelPath.toLowerCase(Locale.US);
            if (pathLower.contains("qwen") || pathLower.contains("deepseek")) return "chatml";
            if (pathLower.contains("gemma")) return "gemma";
            if (pathLower.contains("llama")) return "llama3";
        }
        return "plain";
    }

    /**
     * Formats a multi-turn conversation (system prompt + bounded prior history + current user turn)
     * according to the active model family's chat template.
     *
     * <p>Prior AI messages have any {@code <think>...</think>} reasoning chains stripped to avoid
     * wasting context tokens. Oldest history entries are dropped first if {@code maxHistoryTurns}
     * or {@code maxContextChars} would be exceeded.</p>
     */
    static String formatConversationPrompt(String explicitTemplate,
                                           String modelPath,
                                           String systemPrompt,
                                           List<ChatMessage> history,
                                           String currentUserPrompt,
                                           int maxHistoryTurns,
                                           int maxContextChars) {
        String family = resolveTemplateFamily(explicitTemplate, modelPath);
        String sys = systemPrompt != null ? systemPrompt.trim() : "";
        String currentUser = currentUserPrompt != null ? currentUserPrompt.trim() : "";

        // Filter valid prior turns (skip placeholders, empty messages, and error banners)
        List<ChatMessage> cleaned = new ArrayList<>();
        if (history != null && maxHistoryTurns > 0) {
            for (ChatMessage msg : history) {
                if (msg == null || msg.getMessage() == null) continue;
                String text = msg.getMessage().trim();
                if (text.isEmpty() || "Thinking…".equals(text) || text.startsWith("Error: ")
                        || "[Generation stopped]".equals(text)) {
                    continue;
                }
                if (msg.getType() == ChatMessage.TYPE_AI) {
                    text = ReasoningParser.stripThinking(text).trim();
                    if (text.isEmpty()) continue;
                }
                cleaned.add(new ChatMessage(text, msg.getType(), msg.getTimestamp()));
            }
        }

        // Enforce turn window (each turn = 1 user + 1 AI message)
        int maxMessages = Math.max(0, maxHistoryTurns * 2);
        if (cleaned.size() > maxMessages) {
            cleaned = new ArrayList<>(cleaned.subList(cleaned.size() - maxMessages, cleaned.size()));
        }

        // Enforce character budget (reserve space for system prompt + current user prompt)
        int reservedChars = sys.length() + currentUser.length() + 256;
        int historyBudget = Math.max(0, maxContextChars - reservedChars);
        List<ChatMessage> boundedHistory = new ArrayList<>();
        int usedChars = 0;
        for (int i = cleaned.size() - 1; i >= 0; i--) {
            ChatMessage m = cleaned.get(i);
            int len = m.getMessage().length() + 32;
            if (usedChars + len > historyBudget) {
                break;
            }
            usedChars += len;
            boundedHistory.add(0, m);
        }

        StringBuilder sb = new StringBuilder();
        switch (family) {
            case "llama3":
                if (!sys.isEmpty()) {
                    sb.append("<|start_header_id|>system<|end_header_id|>\n")
                      .append(sys).append("<|eot_id|>\n");
                }
                for (ChatMessage m : boundedHistory) {
                    String role = (m.getType() == ChatMessage.TYPE_USER) ? "user" : "assistant";
                    sb.append("<|start_header_id|>").append(role).append("<|end_header_id|>\n")
                      .append(m.getMessage()).append("<|eot_id|>\n");
                }
                sb.append("<|start_header_id|>user<|end_header_id|>\n")
                  .append(currentUser).append("<|eot_id|>\n")
                  .append("<|start_header_id|>assistant<|end_header_id|>\n");
                break;

            case "gemma": {
                // Gemma has no separate system role; prepend system prompt to the first user turn
                boolean sysPrepended = sys.isEmpty();
                for (ChatMessage m : boundedHistory) {
                    if (m.getType() == ChatMessage.TYPE_USER) {
                        sb.append("<start_of_turn>user\n");
                        if (!sysPrepended) {
                            sb.append(sys).append("\n\n");
                            sysPrepended = true;
                        }
                        sb.append(m.getMessage()).append("<end_of_turn>\n");
                    } else {
                        sb.append("<start_of_turn>model\n")
                          .append(m.getMessage()).append("<end_of_turn>\n");
                    }
                }
                sb.append("<start_of_turn>user\n");
                if (!sysPrepended) {
                    sb.append(sys).append("\n\n");
                }
                sb.append(currentUser).append("<end_of_turn>\n")
                  .append("<start_of_turn>model\n");
                break;
            }

            case "chatml":
                if (!sys.isEmpty()) {
                    sb.append("<|im_start|>system\n").append(sys).append("<|im_end|>\n");
                }
                for (ChatMessage m : boundedHistory) {
                    String role = (m.getType() == ChatMessage.TYPE_USER) ? "user" : "assistant";
                    sb.append("<|im_start|>").append(role).append("\n")
                      .append(m.getMessage()).append("<|im_end|>\n");
                }
                sb.append("<|im_start|>user\n").append(currentUser).append("<|im_end|>\n")
                  .append("<|im_start|>assistant\n");
                break;

            default: // "plain"
                if (!sys.isEmpty()) {
                    sb.append(sys).append("\n");
                }
                for (ChatMessage m : boundedHistory) {
                    String role = (m.getType() == ChatMessage.TYPE_USER) ? "User" : "Assistant";
                    sb.append(role).append(": ").append(m.getMessage()).append("\n");
                }
                sb.append("User: ").append(currentUser).append("\nAssistant:");
                break;
        }
        return sb.toString();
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
