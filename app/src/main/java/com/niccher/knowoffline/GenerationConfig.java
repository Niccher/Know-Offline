package com.niccher.knowoffline;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Immutable configuration snapshot for local LLM generation parameters and hardware acceleration.
 *
 * <p>Persisted in {@code KnowOfflinePrefs} SharedPreferences. Changes to {@link #maxTokens} or
 * {@link #backend} require reloading the MediaPipe {@code LlmInference} engine; changes to
 * {@link #temperature}, {@link #topK}, {@link #topP}, and {@link #contextTurns} take effect
 * immediately on the next prompt turn.</p>
 */
public class GenerationConfig {

    public static final String PREFS_NAME = "KnowOfflinePrefs";

    public static final String KEY_TEMPERATURE   = "gen_temperature";
    public static final String KEY_TOP_K         = "gen_top_k";
    public static final String KEY_TOP_P         = "gen_top_p";
    public static final String KEY_MAX_TOKENS    = "gen_max_tokens";
    public static final String KEY_BACKEND       = "gen_backend";
    public static final String KEY_CONTEXT_TURNS = "gen_context_turns";

    public static final String BACKEND_DEFAULT = "DEFAULT";
    public static final String BACKEND_CPU     = "CPU";
    public static final String BACKEND_GPU     = "GPU";

    public static final float  DEFAULT_TEMPERATURE   = 0.7f;
    public static final int    DEFAULT_TOP_K         = 40;
    public static final float  DEFAULT_TOP_P         = 0.95f;
    public static final int    DEFAULT_MAX_TOKENS    = 1024;
    public static final String DEFAULT_BACKEND       = BACKEND_DEFAULT;
    public static final int    DEFAULT_CONTEXT_TURNS = 6;

    public final float temperature;
    public final int topK;
    public final float topP;
    public final int maxTokens;
    public final String backend;
    public final int contextTurns;

    public GenerationConfig(float temperature, int topK, float topP,
                            int maxTokens, String backend, int contextTurns) {
        this.temperature = clamp(temperature, 0.0f, 1.5f);
        this.topK = Math.max(1, Math.min(100, topK));
        this.topP = clamp(topP, 0.1f, 1.0f);
        this.maxTokens = Math.max(256, Math.min(4096, maxTokens));
        this.backend = normalizeBackend(backend);
        this.contextTurns = Math.max(0, Math.min(12, contextTurns));
    }

    public static GenerationConfig defaults() {
        return new GenerationConfig(
                DEFAULT_TEMPERATURE,
                DEFAULT_TOP_K,
                DEFAULT_TOP_P,
                DEFAULT_MAX_TOKENS,
                DEFAULT_BACKEND,
                DEFAULT_CONTEXT_TURNS
        );
    }

    public static GenerationConfig load(Context context) {
        if (context == null) return defaults();
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return new GenerationConfig(
                prefs.getFloat(KEY_TEMPERATURE, DEFAULT_TEMPERATURE),
                prefs.getInt(KEY_TOP_K, DEFAULT_TOP_K),
                prefs.getFloat(KEY_TOP_P, DEFAULT_TOP_P),
                prefs.getInt(KEY_MAX_TOKENS, DEFAULT_MAX_TOKENS),
                prefs.getString(KEY_BACKEND, DEFAULT_BACKEND),
                prefs.getInt(KEY_CONTEXT_TURNS, DEFAULT_CONTEXT_TURNS)
        );
    }

    public static void save(Context context, GenerationConfig config) {
        if (context == null || config == null) return;
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putFloat(KEY_TEMPERATURE, config.temperature)
                .putInt(KEY_TOP_K, config.topK)
                .putFloat(KEY_TOP_P, config.topP)
                .putInt(KEY_MAX_TOKENS, config.maxTokens)
                .putString(KEY_BACKEND, config.backend)
                .putInt(KEY_CONTEXT_TURNS, config.contextTurns)
                .apply();
    }

    /**
     * Returns a safe character budget for the formatted input prompt (system + history + user turn),
     * keeping ~60% of the MediaPipe {@link #maxTokens} budget for input and ~40% for generation.
     */
    public int getMaxPromptChars() {
        return Math.max(600, (int) (maxTokens * 1.8f));
    }

    /**
     * Returns a safe character budget for an attached local document so it fits alongside
     * the system prompt, user question, and generated reply within {@link #maxTokens}.
     */
    public int getMaxDocumentChars() {
        return Math.max(400, (int) (maxTokens * 1.5f));
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String normalizeBackend(String raw) {
        if (BACKEND_CPU.equalsIgnoreCase(raw)) return BACKEND_CPU;
        if (BACKEND_GPU.equalsIgnoreCase(raw)) return BACKEND_GPU;
        return BACKEND_DEFAULT;
    }
}
