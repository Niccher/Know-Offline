package com.niccher.knowoffline;

/**
 * Parses model responses containing {@code <think>...</think>} reasoning blocks
 * (such as DeepSeek R1 Distill outputs) into separate thinking and final answer segments.
 *
 * <p>Handles partial/streaming states where {@code <think>} has been emitted but the
 * closing {@code </think>} tag has not yet arrived.</p>
 */
public final class ReasoningParser {

    private static final String OPEN_TAG = "<think>";
    private static final String CLOSE_TAG = "</think>";

    private ReasoningParser() {}

    public static final class ParsedResponse {
        public final String thinkingText;
        public final String answerText;
        public final boolean isThinkingInProgress;

        public ParsedResponse(String thinkingText, String answerText, boolean isThinkingInProgress) {
            this.thinkingText = thinkingText;
            this.answerText = answerText;
            this.isThinkingInProgress = isThinkingInProgress;
        }

        public boolean hasThinking() {
            return (thinkingText != null && !thinkingText.isEmpty()) || isThinkingInProgress;
        }
    }

    /**
     * Splits {@code raw} into a thinking block (if present) and final answer text.
     */
    public static ParsedResponse parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return new ParsedResponse(null, "", false);
        }

        int openIdx = raw.indexOf(OPEN_TAG);
        if (openIdx == -1) {
            // Some models emit a stray </think> without an opening tag if the prompt ended with <think>
            int strayClose = raw.indexOf(CLOSE_TAG);
            if (strayClose != -1) {
                String think = raw.substring(0, strayClose).trim();
                String answer = raw.substring(strayClose + CLOSE_TAG.length()).trim();
                return new ParsedResponse(think.isEmpty() ? null : think, answer, false);
            }
            return new ParsedResponse(null, raw, false);
        }

        StringBuilder thinkBuilder = new StringBuilder();
        StringBuilder answerBuilder = new StringBuilder();

        int cursor = 0;
        boolean inProgress = false;

        while (cursor < raw.length()) {
            int start = raw.indexOf(OPEN_TAG, cursor);
            if (start == -1) {
                answerBuilder.append(raw.substring(cursor));
                break;
            }
            if (start > cursor) {
                answerBuilder.append(raw.substring(cursor, start));
            }
            int contentStart = start + OPEN_TAG.length();
            int end = raw.indexOf(CLOSE_TAG, contentStart);
            if (end == -1) {
                // Still streaming inside <think>
                if (thinkBuilder.length() > 0) thinkBuilder.append("\n\n");
                thinkBuilder.append(raw.substring(contentStart));
                inProgress = true;
                break;
            } else {
                if (thinkBuilder.length() > 0) thinkBuilder.append("\n\n");
                thinkBuilder.append(raw.substring(contentStart, end));
                cursor = end + CLOSE_TAG.length();
            }
        }

        String thinking = thinkBuilder.toString().trim();
        String answer = answerBuilder.toString().trim();
        return new ParsedResponse(thinking.isEmpty() ? null : thinking, answer, inProgress);
    }

    /**
     * Returns only the visible answer text with any {@code <think>...</think>} blocks removed.
     * Useful for multi-turn prompt history, clipboard copy, and Text-To-Speech.
     */
    public static String stripThinking(String raw) {
        ParsedResponse parsed = parse(raw);
        if (!parsed.answerText.isEmpty()) {
            return parsed.answerText;
        }
        return raw != null ? raw : "";
    }
}
