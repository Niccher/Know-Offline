package com.niccher.knowoffline;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Extracts text content locally from user-selected documents (such as {@code .txt}, {@code .md},
 * {@code .csv}, {@code .json}, {@code .log}, and source code files) so they can be injected into
 * offline LLM prompts without sending any data off-device.
 */
public final class DocumentTextExtractor {

    /** Maximum raw file size allowed into memory (10 MB). */
    public static final long MAX_FILE_SIZE_BYTES = 10L * 1024 * 1024;

    /** Default cap on extracted characters to stay within local model context limits. */
    public static final int DEFAULT_MAX_CHARS = 12000;

    private DocumentTextExtractor() {}

    public static final class ExtractedDocument {
        public final String fileName;
        public final String content;
        public final int originalCharCount;
        public final boolean wasTruncated;

        public ExtractedDocument(String fileName, String content, int originalCharCount, boolean wasTruncated) {
            this.fileName = fileName;
            this.content = content;
            this.originalCharCount = originalCharCount;
            this.wasTruncated = wasTruncated;
        }
    }

    /**
     * Reads and truncates text from a {@link Uri} via Android's {@code ContentResolver}.
     *
     * @throws IOException if the file cannot be opened, exceeds {@link #MAX_FILE_SIZE_BYTES},
     *                     or contains no readable text.
     */
    public static ExtractedDocument extract(Context context, Uri uri, int maxChars) throws IOException {
        if (context == null || uri == null) {
            throw new IOException("Invalid document URI");
        }

        String fileName = "document.txt";
        long fileSize = -1;
        try (Cursor cursor = context.getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameIdx >= 0) {
                    String resolved = cursor.getString(nameIdx);
                    if (resolved != null && !resolved.trim().isEmpty()) {
                        fileName = resolved.trim();
                    }
                }
                int sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    fileSize = cursor.getLong(sizeIdx);
                }
            }
        } catch (Exception ignored) {}

        if (fileSize > MAX_FILE_SIZE_BYTES) {
            throw new IOException("File is too large (" + (fileSize / (1024 * 1024))
                    + " MB). Maximum supported size is 10 MB.");
        }

        if (fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
            throw new IOException("Binary PDF extraction requires pdfbox-android. Please attach .txt, .md, .csv, .json, .log, or code files.");
        }

        try (InputStream is = context.getContentResolver().openInputStream(uri)) {
            if (is == null) {
                throw new IOException("Could not open document stream");
            }
            return extractFromStream(fileName, is, maxChars > 0 ? maxChars : DEFAULT_MAX_CHARS);
        }
    }

    /**
     * Pure-Java stream extraction helper (unit-testable without Android Context).
     */
    static ExtractedDocument extractFromStream(String fileName, InputStream is, int maxChars) throws IOException {
        int cap = Math.max(200, maxChars);
        StringBuilder sb = new StringBuilder();
        int totalChars = 0;
        boolean truncated = false;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int read;
            while ((read = reader.read(buf)) != -1) {
                totalChars += read;
                if (sb.length() < cap) {
                    int toAppend = Math.min(read, cap - sb.length());
                    sb.append(buf, 0, toAppend);
                    if (toAppend < read) {
                        truncated = true;
                    }
                } else {
                    truncated = true;
                }
                // Stop scanning after 2x max file char cap to avoid stalling on huge streams
                if (totalChars > MAX_FILE_SIZE_BYTES) {
                    truncated = true;
                    break;
                }
            }
        }

        String text = sb.toString().trim();
        if (text.isEmpty()) {
            throw new IOException("Selected document is empty or contains no readable text.");
        }

        return new ExtractedDocument(fileName, text, totalChars, truncated);
    }

    /**
     * Wraps an attached document and the user's question into a clearly delimited prompt payload.
     */
    public static String buildPromptWithDocument(ExtractedDocument doc, String userPrompt) {
        if (doc == null) return userPrompt != null ? userPrompt : "";
        StringBuilder sb = new StringBuilder();
        sb.append("<document name=\"").append(doc.fileName).append("\"");
        if (doc.wasTruncated) {
            sb.append(" truncated=\"true\"");
        }
        sb.append(">\n")
          .append(doc.content)
          .append("\n</document>\n\n");
        if (userPrompt != null && !userPrompt.trim().isEmpty()) {
            sb.append(userPrompt.trim());
        } else {
            sb.append("Summarize this document and highlight the key points.");
        }
        return sb.toString();
    }
}
