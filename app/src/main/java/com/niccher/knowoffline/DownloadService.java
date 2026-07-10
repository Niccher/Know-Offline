package com.niccher.knowoffline;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import java.io.File;

/**
 * Foreground service that manages a single model download.
 * Runs independently of any Activity so the download continues even
 * when the user navigates away from ModelsActivity.
 *
 * Broadcasts:
 *   ACTION_PROGRESS  — extra: EXTRA_PCT (int), EXTRA_TEXT (String), EXTRA_REPO_ID (String)
 *   ACTION_COMPLETE  — extra: EXTRA_REPO_ID (String), EXTRA_FILE_PATH (String)
 *   ACTION_ERROR     — extra: EXTRA_REPO_ID (String), EXTRA_ERROR (String)
 *   ACTION_CANCELLED — extra: EXTRA_REPO_ID (String)
 *
 * Commands (via startService intent actions):
 *   CMD_PAUSE  — pause the active download
 *   CMD_RESUME — resume a paused download
 *   CMD_CANCEL — cancel and delete partial file
 */
public class DownloadService extends Service {

    public static final String CHANNEL_ID = "download_channel";
    public static final int NOTIF_ID = 1001;

    // Broadcast actions
    public static final String ACTION_PROGRESS  = "com.niccher.knowoffline.DOWNLOAD_PROGRESS";
    public static final String ACTION_COMPLETE  = "com.niccher.knowoffline.DOWNLOAD_COMPLETE";
    public static final String ACTION_ERROR     = "com.niccher.knowoffline.DOWNLOAD_ERROR";
    public static final String ACTION_CANCELLED = "com.niccher.knowoffline.DOWNLOAD_CANCELLED";

    // Broadcast extras
    public static final String EXTRA_PCT       = "pct";
    public static final String EXTRA_TEXT      = "text";
    public static final String EXTRA_REPO_ID   = "repo_id";
    public static final String EXTRA_FILE_PATH = "file_path";
    public static final String EXTRA_ERROR     = "error";

    // Command intent actions
    public static final String CMD_START  = "CMD_START";
    public static final String CMD_PAUSE  = "CMD_PAUSE";
    public static final String CMD_RESUME = "CMD_RESUME";
    public static final String CMD_CANCEL = "CMD_CANCEL";

    // Start extras
    public static final String EXTRA_MODEL_NAME  = "model_name";
    public static final String EXTRA_MODEL_HF_ID = "model_hf_id";
    public static final String EXTRA_HF_TOKEN    = "hf_token";
    public static final String EXTRA_DEST_DIR    = "dest_dir";

    private HfModelResolver.DownloadTask activeTask;
    private NotificationManager notifManager;
    private String activeRepoId;
    private String activeModelName;

    @Override
    public void onCreate() {
        super.onCreate();
        notifManager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        createNotificationChannel();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;

        String action = intent.getAction();
        if (action == null) action = CMD_START;

        switch (action) {
            case CMD_START:
                handleStart(intent);
                break;
            case CMD_PAUSE:
                handlePause();
                break;
            case CMD_RESUME:
                handleResume();
                break;
            case CMD_CANCEL:
                handleCancel();
                break;
        }

        return START_NOT_STICKY;
    }

    private void handleStart(Intent intent) {
        String modelName  = intent.getStringExtra(EXTRA_MODEL_NAME);
        String repoId     = intent.getStringExtra(EXTRA_MODEL_HF_ID);
        String hfToken    = intent.getStringExtra(EXTRA_HF_TOKEN);
        String destDir    = intent.getStringExtra(EXTRA_DEST_DIR);

        if (repoId == null || destDir == null) {
            stopSelf();
            return;
        }

        activeRepoId    = repoId;
        activeModelName = modelName != null ? modelName : repoId;

        // Find the ModelInfo for this repo
        ModelInfo targetModel = null;
        for (ModelInfo m : ModelInfo.all()) {
            if (m.hfRepoId.equals(repoId)) {
                targetModel = m;
                break;
            }
        }
        if (targetModel == null) {
            broadcast(ACTION_ERROR, b -> b.putExtra(EXTRA_ERROR, "Unknown model: " + repoId));
            stopSelf();
            return;
        }

        final ModelInfo model = targetModel;
        startForeground(NOTIF_ID, buildNotification("Resolving…", 0, true));

        // Resolve filename via HF API in the background
        new Thread(() -> {
            try {
                HfModelResolver resolver = new HfModelResolver(hfToken);
                HfModelResolver.ResolvedFile resolved = resolver.resolve(model);

                String slug = model.hfRepoId.replace("/", "_");
                File dest = new File(destDir, slug + "_" + resolved.fileName);

                updateNotification("Starting download…", 0, false);

                activeTask = resolver.download(resolved, new File(destDir),
                        new HfModelResolver.ProgressListener() {
                    @Override
                    public void onProgress(long downloaded, long total) {
                        int pct = total > 0 ? (int)(downloaded * 100 / total) : 0;
                        String text = "Downloading… " + pct + "% ("
                                + formatSize(downloaded) + " / " + formatSize(total) + ")";
                        updateNotification(text, pct, false);

                        Intent progress = new Intent(ACTION_PROGRESS);
                        progress.putExtra(EXTRA_REPO_ID, activeRepoId);
                        progress.putExtra(EXTRA_PCT, pct);
                        progress.putExtra(EXTRA_TEXT, text);
                        LocalBroadcastManager.getInstance(DownloadService.this).sendBroadcast(progress);
                    }

                    @Override
                    public void onComplete(File file) {
                        // Rename to stable slug-based name
                        if (!file.getAbsolutePath().equals(dest.getAbsolutePath())) {
                            file.renameTo(dest);
                        }
                        updateNotification("Download complete ✓", 100, false);
                        notifManager.cancel(NOTIF_ID);

                        Intent complete = new Intent(ACTION_COMPLETE);
                        complete.putExtra(EXTRA_REPO_ID, activeRepoId);
                        complete.putExtra(EXTRA_FILE_PATH, dest.getAbsolutePath());
                        LocalBroadcastManager.getInstance(DownloadService.this).sendBroadcast(complete);
                        stopSelf();
                    }

                    @Override
                    public void onError(Exception e) {
                        updateNotification("Download failed: " + e.getMessage(), 0, false);
                        Intent error = new Intent(ACTION_ERROR);
                        error.putExtra(EXTRA_REPO_ID, activeRepoId);
                        error.putExtra(EXTRA_ERROR, e.getMessage());
                        LocalBroadcastManager.getInstance(DownloadService.this).sendBroadcast(error);
                        stopSelf();
                    }
                });

            } catch (Exception e) {
                updateNotification("Failed: " + e.getMessage(), 0, false);
                Intent error = new Intent(ACTION_ERROR);
                error.putExtra(EXTRA_REPO_ID, activeRepoId);
                error.putExtra(EXTRA_ERROR, e.getMessage());
                LocalBroadcastManager.getInstance(this).sendBroadcast(error);
                stopSelf();
            }
        }).start();
    }

    private void handlePause() {
        if (activeTask != null) {
            activeTask.pause();
            updateNotification("Paused — tap resume to continue", -1, false);
        }
    }

    private void handleResume() {
        if (activeTask != null) {
            activeTask.resume();
            updateNotification("Resuming download…", -1, false);
        }
    }

    private void handleCancel() {
        if (activeTask != null) {
            activeTask.cancel();
            activeTask = null;
        }
        notifManager.cancel(NOTIF_ID);
        broadcast(ACTION_CANCELLED, b -> b.putExtra(EXTRA_REPO_ID, activeRepoId));
        stopSelf();
    }

    // ─────────────── Notification helpers ───────────────

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID, "Model Downloads",
                    NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Shows progress of AI model downloads");
            notifManager.createNotificationChannel(ch);
        }
    }

    private Notification buildNotification(String contentText, int progress, boolean indeterminate) {
        // Pause action
        Intent pauseIntent = new Intent(this, DownloadService.class);
        pauseIntent.setAction(CMD_PAUSE);
        PendingIntent pausePi = PendingIntent.getService(this, 1, pauseIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Cancel action
        Intent cancelIntent = new Intent(this, DownloadService.class);
        cancelIntent.setAction(CMD_CANCEL);
        PendingIntent cancelPi = PendingIntent.getService(this, 2, cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Tap to open ModelsActivity
        Intent openIntent = new Intent(this, ModelsActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Downloading: " + activeModelName)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(android.R.drawable.ic_media_pause, "Pause", pausePi)
                .addAction(android.R.drawable.ic_delete, "Cancel", cancelPi);

        if (progress >= 0) {
            builder.setProgress(100, progress, indeterminate);
        } else {
            builder.setProgress(0, 0, false);
        }

        return builder.build();
    }

    private void updateNotification(String text, int progress, boolean indeterminate) {
        notifManager.notify(NOTIF_ID, buildNotification(text, progress, indeterminate));
    }

    // ─────────────── Utilities ───────────────

    private interface BroadcastFiller {
        void fill(Intent i);
    }

    private void broadcast(String action, BroadcastFiller filler) {
        Intent i = new Intent(action);
        if (filler != null) filler.fill(i);
        LocalBroadcastManager.getInstance(this).sendBroadcast(i);
    }

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null; // We use broadcasts not binding
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        if (activeTask != null) {
            activeTask.pause(); // Preserve partial file
        }
    }
}
