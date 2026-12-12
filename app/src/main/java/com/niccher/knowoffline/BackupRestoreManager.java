package com.niccher.knowoffline;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.niccher.knowoffline.db.AppDatabase;
import com.niccher.knowoffline.db.ChatMessageEntity;
import com.niccher.knowoffline.db.ChatSession;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Manages full database export and import of chat sessions and messages in JSON format.
 *
 * <p>Data Integrity & Security:
 * Exports all sessions and associated messages into a versioned JSON payload. On restore,
 * all inserts execute within an atomic Room transaction ({@code runInTransaction}) to guarantee
 * relational consistency. Imported image file paths are validated against local disk presence
 * to prevent dead or cross-device file references.</p>
 */
public class BackupRestoreManager {

    public interface BackupCallback {
        void onSuccess(int sessionCount, int messageCount);
        void onError(Exception e);
    }

    public interface RestoreCallback {
        void onSuccess(int sessionCount, int messageCount);
        void onError(Exception e);
    }

    public static class BackupMessage {
        public int type;
        public String text;
        public long timestamp;
        public String imagePath;
        public String metadata;

        public BackupMessage() {}

        public BackupMessage(ChatMessageEntity entity) {
            this.type = entity.type;
            this.text = entity.text;
            this.timestamp = entity.timestamp;
            this.imagePath = entity.imagePath;
            this.metadata = entity.metadata;
        }
    }

    public static class BackupSession {
        public String title;
        public long createdAt;
        public String modelUsed;
        public boolean isPinned;
        public List<BackupMessage> messages = new ArrayList<>();

        public BackupSession() {}

        public BackupSession(ChatSession session) {
            this.title = session.title;
            this.createdAt = session.createdAt;
            this.modelUsed = session.modelUsed;
            this.isPinned = session.isPinned;
        }
    }

    public static final int CURRENT_VERSION = 1;

    public static class BackupPayload {
        public int version = CURRENT_VERSION;
        public String appName = "KnowOffline";
        public long exportedAt = System.currentTimeMillis();
        public List<BackupSession> sessions = new ArrayList<>();
    }

    private static final ExecutorService executor = Executors.newSingleThreadExecutor();
    private static final Handler mainHandler = new Handler(Looper.getMainLooper());
    private static final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public static void exportDatabase(Context context, Uri destUri, BackupCallback callback) {
        executor.submit(() -> {
            try {
                AppDatabase db = AppDatabase.getDatabase(context);
                List<ChatSession> sessions = db.chatDao().getAllSessions();
                BackupPayload payload = new BackupPayload();
                int totalMessages = 0;

                for (ChatSession s : sessions) {
                    BackupSession bs = new BackupSession(s);
                    List<ChatMessageEntity> messages = db.chatDao().getMessagesForSession(s.id);
                    for (ChatMessageEntity m : messages) {
                        bs.messages.add(new BackupMessage(m));
                    }
                    totalMessages += messages.size();
                    payload.sessions.add(bs);
                }

                try (OutputStream os = context.getContentResolver().openOutputStream(destUri)) {
                    if (os == null) throw new Exception("Failed to open destination output stream");
                    try (OutputStreamWriter writer = new OutputStreamWriter(os, StandardCharsets.UTF_8)) {
                        gson.toJson(payload, writer);
                        writer.flush();
                    }
                }

                final int finalSessionCount = sessions.size();
                final int finalMessageCount = totalMessages;
                mainHandler.post(() -> {
                    if (callback != null) callback.onSuccess(finalSessionCount, finalMessageCount);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (callback != null) callback.onError(e);
                });
            }
        });
    }

    public static void importDatabase(Context context, Uri sourceUri, RestoreCallback callback) {
        executor.submit(() -> {
            try {
                BackupPayload payload;
                try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
                    if (is == null) throw new Exception("Failed to open backup input stream");
                    try (BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                        payload = gson.fromJson(reader, BackupPayload.class);
                    }
                }

                if (payload == null || payload.sessions == null) {
                    throw new Exception("Invalid backup file format: missing sessions data");
                }
                if (payload.version > CURRENT_VERSION) {
                    throw new Exception("Unsupported backup version: " + payload.version + " (current supported version is " + CURRENT_VERSION + ")");
                }

                AppDatabase db = AppDatabase.getDatabase(context);
                int restoredSessions = 0;
                int restoredMessages = 0;

                // Run atomic restore within a transaction
                db.runInTransaction(() -> {
                    for (BackupSession bs : payload.sessions) {
                        ChatSession session = new ChatSession(
                                bs.title != null ? bs.title : "Imported Chat",
                                bs.createdAt > 0 ? bs.createdAt : System.currentTimeMillis(),
                                bs.modelUsed
                        );
                        session.isPinned = bs.isPinned;
                        long sessionId = db.chatDao().insertSession(session);

                        if (bs.messages != null) {
                            for (BackupMessage bm : bs.messages) {
                                ChatMessageEntity entity = new ChatMessageEntity(
                                        sessionId,
                                        bm.text != null ? bm.text : "",
                                        bm.type,
                                        bm.timestamp > 0 ? bm.timestamp : System.currentTimeMillis()
                                );
                                // Prevent invalid or foreign local file paths on restore
                                if (bm.imagePath != null && new java.io.File(bm.imagePath).exists()) {
                                    entity.imagePath = bm.imagePath;
                                } else {
                                    entity.imagePath = null;
                                }
                                entity.metadata = bm.metadata;
                                db.chatDao().insertMessage(entity);
                            }
                        }
                    }
                });

                restoredSessions = payload.sessions.size();
                for (BackupSession bs : payload.sessions) {
                    if (bs.messages != null) restoredMessages += bs.messages.size();
                }

                final int finalSessions = restoredSessions;
                final int finalMessages = restoredMessages;
                mainHandler.post(() -> {
                    if (callback != null) callback.onSuccess(finalSessions, finalMessages);
                });
            } catch (Exception e) {
                mainHandler.post(() -> {
                    if (callback != null) callback.onError(e);
                });
            }
        });
    }
}
