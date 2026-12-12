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
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.io.File;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Foreground service that manages multiple concurrent model downloads.
 * Runs independently of any Activity so downloads continue even
 * when the user navigates away from ModelsActivity.
 *
 * Broadcasts:
 *   ACTION_PROGRESS  — extra: EXTRA_PCT (int), EXTRA_TEXT (String), EXTRA_REPO_ID (String)
 *   ACTION_COMPLETE  — extra: EXTRA_REPO_ID (String), EXTRA_FILE_PATH (String)
 *   ACTION_ERROR     — extra: EXTRA_REPO_ID (String), EXTRA_ERROR (String)
 *   ACTION_CANCELLED — extra: EXTRA_REPO_ID (String)
 *
 * Commands (via startService intent actions):
 *   CMD_START  — start a model download
 *   CMD_PAUSE  — pause an active download
 *   CMD_RESUME — resume a paused download
 *   CMD_CANCEL — cancel and delete partial file
 */
public class DownloadService extends Service {

    public static final String CHANNEL_ID = "download_channel";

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

    // Process-wide active download registry so UI Activities can re-sync on resume
    private static final java.util.Set<String> activeRepoIds = ConcurrentHashMap.newKeySet();

    public static boolean isDownloading(String repoId) {
        return repoId != null && activeRepoIds.contains(repoId);
    }

    public static java.util.Set<String> getActiveRepoIds() {
        return java.util.Collections.unmodifiableSet(new java.util.HashSet<>(activeRepoIds));
    }

    // Concurrent tasks state mapping
    private final ConcurrentHashMap<String, HfModelResolver.DownloadTask> tasks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> modelNames = new ConcurrentHashMap<>();
    private final java.util.Set<String> resolvingRepos = ConcurrentHashMap.newKeySet();
    private final java.util.Set<String> cancelledDuringResolve = ConcurrentHashMap.newKeySet();
    
    private NotificationManager notifManager;
    private String primaryForegroundRepoId = null;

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

        String repoId = intent.getStringExtra(EXTRA_MODEL_HF_ID);
        if (repoId == null && !CMD_START.equals(action)) {
            return START_NOT_STICKY;
        }

        switch (action) {
            case CMD_START:
                handleStart(intent);
                break;
            case CMD_PAUSE:
                handlePause(repoId);
                break;
            case CMD_RESUME:
                handleResume(repoId);
                break;
            case CMD_CANCEL:
                handleCancel(repoId);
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
            checkServiceStop();
            return;
        }

        if (tasks.containsKey(repoId) || !resolvingRepos.add(repoId)) {
            // Already running or resolving
            return;
        }
        cancelledDuringResolve.remove(repoId);
        activeRepoIds.add(repoId);

        String finalModelName = modelName != null ? modelName : repoId;
        modelNames.put(repoId, finalModelName);

        // Find the ModelInfo for this repo
        ModelInfo targetModel = null;
        for (ModelInfo m : ModelInfo.all()) {
            if (m.hfRepoId.equals(repoId)) {
                targetModel = m;
                break;
            }
        }
        if (targetModel == null) {
            resolvingRepos.remove(repoId);
            activeRepoIds.remove(repoId);
            modelNames.remove(repoId);
            org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadErrorEvent(repoId, "Unknown model: " + repoId));
            checkServiceStop();
            return;
        }

        final ModelInfo model = targetModel;
        int notifId = getNotificationId(repoId);

        // If no active foreground service, start it with this task
        if (primaryForegroundRepoId == null) {
            primaryForegroundRepoId = repoId;
            startForeground(notifId, buildNotification(repoId, finalModelName, "Resolving…", 0, true, false));
        } else {
            notifManager.notify(notifId, buildNotification(repoId, finalModelName, "Resolving…", 0, true, false));
        }

        // Resolve filename via HF API in the background
        new Thread(() -> {
            try {
                HfModelResolver resolver = new HfModelResolver(hfToken);
                HfModelResolver.ResolvedFile resolved = resolver.resolve(model);

                if (cancelledDuringResolve.remove(repoId)) {
                    resolvingRepos.remove(repoId);
                    activeRepoIds.remove(repoId);
                    modelNames.remove(repoId);
                    checkServiceStop();
                    return;
                }

                String slug = model.hfRepoId.replace("/", "_");
                String targetFileName = slug + "_" + resolved.fileName;
                File dest = new File(destDir, targetFileName);

                updateNotification(repoId, finalModelName, "Starting download…", 0, false, false);

                HfModelResolver.DownloadTask task = resolver.download(resolved, new File(destDir), targetFileName,
                        new HfModelResolver.ProgressListener() {
                    @Override
                    public void onProgress(long downloaded, long total) {
                        int pct = total > 0 ? (int)(downloaded * 100 / total) : 0;
                        String text = "Downloading… " + pct + "% ("
                                + formatSize(downloaded) + " / " + formatSize(total) + ")";
                        
                        HfModelResolver.DownloadTask currentTask = tasks.get(repoId);
                        boolean isPaused = currentTask != null && currentTask.isPaused();
                        updateNotification(repoId, finalModelName, text, pct, false, isPaused);

                        org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadProgressEvent(repoId, pct, text));
                    }

                    @Override
                    public void onComplete(File file) {
                        if (!file.getAbsolutePath().equals(dest.getAbsolutePath())) {
                            file.renameTo(dest);
                        }
                        updateNotification(repoId, finalModelName, "Download complete ✓", 100, false, false);
                        notifManager.cancel(getNotificationId(repoId));

                        tasks.remove(repoId);
                        activeRepoIds.remove(repoId);
                        modelNames.remove(repoId);

                        org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadCompleteEvent(repoId, dest.getAbsolutePath()));
                        
                        checkServiceStop();
                    }

                    @Override
                    public void onError(Exception e) {
                        Log.e("DownloadService", "Model download failed for " + repoId, e);
                        updateNotification(repoId, finalModelName, "Download failed: " + e.getMessage(), 0, false, false);
                        
                        tasks.remove(repoId);
                        activeRepoIds.remove(repoId);
                        modelNames.remove(repoId);

                        org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadErrorEvent(repoId, e.getMessage()));
                        
                        checkServiceStop();
                    }
                });

                tasks.put(repoId, task);
                resolvingRepos.remove(repoId);

            } catch (Exception e) {
                Log.e("DownloadService", "Exception resolving/starting download for " + repoId, e);
                updateNotification(repoId, finalModelName, "Failed: " + e.getMessage(), 0, false, false);
                
                resolvingRepos.remove(repoId);
                cancelledDuringResolve.remove(repoId);
                tasks.remove(repoId);
                activeRepoIds.remove(repoId);
                modelNames.remove(repoId);

                org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadErrorEvent(repoId, e.getMessage()));
                
                checkServiceStop();
            }
        }).start();
    }

    private void handlePause(String repoId) {
        HfModelResolver.DownloadTask task = tasks.get(repoId);
        if (task != null) {
            task.pause();
            String name = modelNames.getOrDefault(repoId, repoId);
            updateNotification(repoId, name, "Paused — tap resume to continue", -1, false, true);
            
            // Broadcast pause state back to UI
            org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadProgressEvent(repoId, -1, "Paused"));
        }
    }

    private void handleResume(String repoId) {
        HfModelResolver.DownloadTask task = tasks.get(repoId);
        if (task != null) {
            task.resume();
            String name = modelNames.getOrDefault(repoId, repoId);
            updateNotification(repoId, name, "Resuming download…", -1, false, false);
        }
    }

    private void handleCancel(String repoId) {
        if (resolvingRepos.contains(repoId)) {
            cancelledDuringResolve.add(repoId);
        }
        HfModelResolver.DownloadTask task = tasks.remove(repoId);
        if (task != null) {
            task.cancel();
        }
        activeRepoIds.remove(repoId);
        modelNames.remove(repoId);
        notifManager.cancel(getNotificationId(repoId));
        
        org.greenrobot.eventbus.EventBus.getDefault().post(new com.niccher.knowoffline.events.DownloadCancelledEvent(repoId));

        checkServiceStop();
    }

    private void checkServiceStop() {
        if (tasks.isEmpty() && resolvingRepos.isEmpty()) {
            primaryForegroundRepoId = null;
            stopSelf();
        } else if (primaryForegroundRepoId != null
                && !tasks.containsKey(primaryForegroundRepoId)
                && !resolvingRepos.contains(primaryForegroundRepoId)) {
            // Transfer foreground status to another active task
            String nextRepoId = !tasks.isEmpty()
                    ? tasks.keySet().iterator().next()
                    : resolvingRepos.iterator().next();
            primaryForegroundRepoId = nextRepoId;
            String name = modelNames.getOrDefault(nextRepoId, nextRepoId);
            int nextNotifId = getNotificationId(nextRepoId);
            startForeground(nextNotifId, buildNotification(nextRepoId, name, "Downloading…", 0, false, false));
        }
    }

    private int getNotificationId(String repoId) {
        return Math.abs(repoId.hashCode());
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

    private Notification buildNotification(String repoId, String modelName, String contentText, int progress, boolean indeterminate, boolean isPaused) {
        // Pause / Resume action toggling based on isPaused parameter
        Intent toggleIntent = new Intent(this, DownloadService.class);
        toggleIntent.putExtra(EXTRA_MODEL_HF_ID, repoId);
        toggleIntent.setAction(isPaused ? CMD_RESUME : CMD_PAUSE);
        PendingIntent togglePi = PendingIntent.getService(this, getNotificationId(repoId) + 1, toggleIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Cancel action
        Intent cancelIntent = new Intent(this, DownloadService.class);
        cancelIntent.putExtra(EXTRA_MODEL_HF_ID, repoId);
        cancelIntent.setAction(CMD_CANCEL);
        PendingIntent cancelPi = PendingIntent.getService(this, getNotificationId(repoId) + 2, cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        // Tap to open ModelsActivity
        Intent openIntent = new Intent(this, ModelsActivity.class);
        openIntent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent openPi = PendingIntent.getActivity(this, getNotificationId(repoId) + 3, openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        String actionLabel = isPaused ? "Resume" : "Pause";
        int actionIcon = isPaused ? android.R.drawable.ic_media_play : android.R.drawable.ic_media_pause;

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle("Downloading: " + modelName)
                .setContentText(contentText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(openPi)
                .addAction(actionIcon, actionLabel, togglePi)
                .addAction(android.R.drawable.ic_delete, "Cancel", cancelPi);

        if (progress >= 0) {
            builder.setProgress(100, progress, indeterminate);
        } else {
            builder.setProgress(0, 0, false);
        }

        return builder.build();
    }

    private void updateNotification(String repoId, String modelName, String text, int progress, boolean indeterminate, boolean isPaused) {
        int notifId = getNotificationId(repoId);
        if (repoId.equals(primaryForegroundRepoId)) {
            // Keep updating the active foreground notification
            startForeground(notifId, buildNotification(repoId, modelName, text, progress, indeterminate, isPaused));
        } else {
            notifManager.notify(notifId, buildNotification(repoId, modelName, text, progress, indeterminate, isPaused));
        }
    }

    // ─────────────── Utilities ───────────────

    private static String formatSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        for (HfModelResolver.DownloadTask task : tasks.values()) {
            task.pause();
        }
        tasks.clear();
        resolvingRepos.clear();
        cancelledDuringResolve.clear();
        activeRepoIds.clear();
        modelNames.clear();
    }
}
