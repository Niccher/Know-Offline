package com.niccher.knowoffline;

import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import java.io.File;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ModelsActivity extends AppCompatActivity {

    private LinearLayout containerDownloaded;
    private LinearLayout containerAvailable;
    private TextView txtNoModels;

    private HfModelResolver.DownloadTask activeDownloadTask;
    private String downloadingModelRepoId;
    private int lastProgressPct = 0;
    private String lastProgressText = "";

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_models);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Models");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        containerDownloaded = findViewById(R.id.container_downloaded_models);
        containerAvailable  = findViewById(R.id.container_available_models);
        txtNoModels         = findViewById(R.id.txt_no_models);

        populateModelList();
    }

    // ─────────────────────── UI population ────────────────────────

    private void populateModelList() {
        containerDownloaded.removeAllViews();
        containerAvailable.removeAllViews();

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String activeModel = prefs.getString("activeModel", null);

        ModelInfo[] all = ModelInfo.all();
        boolean anyDownloaded = false;

        for (ModelInfo model : all) {
            // A model is "downloaded" if any file in filesDir starts with the expected local name
            File found = findDownloadedFile(model);
            if (found != null) {
                anyDownloaded = true;
                addDownloadedModelCard(model, found, activeModel);
            } else {
                addAvailableModelCard(model);
            }
        }

        txtNoModels.setVisibility(anyDownloaded ? View.GONE : View.VISIBLE);
    }

    /**
     * Scans getFilesDir() for a file belonging to this model.
     * We match by hfRepoId slug + preferredExtension to survive filename changes.
     */
    private File findDownloadedFile(ModelInfo model) {
        String slug = model.hfRepoId.replace("/", "_");
        File dir = getFilesDir();
        if (dir == null || !dir.exists()) return null;
        File[] files = dir.listFiles();
        if (files == null) return null;
        for (File f : files) {
            if (f.getName().startsWith(slug) && f.length() > 0) return f;
        }
        return null;
    }

    private void addDownloadedModelCard(ModelInfo model, File localFile, String activeModel) {
        View card = LayoutInflater.from(this)
                .inflate(R.layout.item_model_downloaded, containerDownloaded, false);

        ((TextView) card.findViewById(R.id.txt_model_name)).setText(model.displayName);
        ((TextView) card.findViewById(R.id.txt_model_size)).setText(formatSize(localFile.length()));

        boolean isActive = model.displayName.equals(activeModel);
        card.findViewById(R.id.txt_active_badge).setVisibility(isActive ? View.VISIBLE : View.GONE);

        Button btnUse = card.findViewById(R.id.btn_use_model);
        btnUse.setEnabled(!isActive);
        btnUse.setText(isActive ? "Currently Active" : "Use This Model");
        btnUse.setOnClickListener(v -> switchToModel(model, localFile));

        Button btnDelete = card.findViewById(R.id.btn_delete_model);
        if (btnDelete != null) {
            btnDelete.setOnClickListener(v -> deleteModel(model, localFile));
        }

        containerDownloaded.addView(card);
    }

    private void addAvailableModelCard(ModelInfo model) {
        View card = LayoutInflater.from(this)
                .inflate(R.layout.item_model_available, containerAvailable, false);

        ((TextView) card.findViewById(R.id.txt_available_name)).setText(model.displayName);
        TextView sizeView = card.findViewById(R.id.txt_available_size);
        sizeView.setText(model.sizeLabel + " · " + (model.gated ? "🔒 license required" : "✓ Free"));

        LinearLayout layoutProg = card.findViewById(R.id.layout_download_progress);
        TextView     txtProg    = card.findViewById(R.id.txt_download_progress);
        ProgressBar  progressBar= card.findViewById(R.id.progress_download);
        Button       btnDownload= card.findViewById(R.id.btn_download_model);
        Button       btnPause   = card.findViewById(R.id.btn_pause_resume);
        Button       btnCancel  = card.findViewById(R.id.btn_cancel);

        boolean isThisModelDownloading = model.hfRepoId.equals(downloadingModelRepoId);
        boolean isAnyModelDownloading = downloadingModelRepoId != null;

        if (isThisModelDownloading) {
            btnDownload.setEnabled(false);
            layoutProg.setVisibility(View.VISIBLE);
            progressBar.setProgress(lastProgressPct);
            txtProg.setText(lastProgressText);
            
            if (activeDownloadTask != null && activeDownloadTask.isPaused()) {
                btnPause.setText("Resume");
            } else {
                btnPause.setText("Pause");
            }

            btnPause.setOnClickListener(v -> {
                if (activeDownloadTask != null) {
                    if (activeDownloadTask.isPaused()) {
                        activeDownloadTask.resume();
                        btnPause.setText("Pause");
                        txtProg.setText("Resuming...");
                        lastProgressText = "Resuming...";
                    } else {
                        activeDownloadTask.pause();
                        btnPause.setText("Resume");
                        txtProg.setText("Paused");
                        lastProgressText = "Paused";
                    }
                }
            });

            btnCancel.setOnClickListener(v -> {
                if (activeDownloadTask != null) {
                    activeDownloadTask.cancel();
                }
                activeDownloadTask = null;
                downloadingModelRepoId = null;
                lastProgressPct = 0;
                lastProgressText = "";
                populateModelList();
            });

        } else {
            layoutProg.setVisibility(View.GONE);
            btnDownload.setEnabled(!isAnyModelDownloading);
        }

        btnDownload.setOnClickListener(v -> {
            // Disable other downloads
            downloadingModelRepoId = model.hfRepoId;
            lastProgressPct = 0;
            lastProgressText = "Resolving download URL…";
            populateModelList(); // Refresh lists to show progress on this card and disable others

            HfModelResolver resolver = new HfModelResolver(TokenConfig.getHfToken());

            // Step 1: resolve the actual filename via HF API (off main thread)
            executor.submit(() -> {
                try {
                    HfModelResolver.ResolvedFile resolved = resolver.resolve(model);

                    // Derive a stable local filename: slug_<resolved filename>
                    String slug = model.hfRepoId.replace("/", "_");
                    File dest = new File(getFilesDir(), slug + "_" + resolved.fileName);

                    mainHandler.post(() -> {
                        lastProgressText = "Starting download...";
                        updateDownloadingCardText(model.hfRepoId, lastProgressText);
                    });

                    // Step 2: stream download with progress
                    activeDownloadTask = resolver.download(resolved, dest.getParentFile(),
                            new HfModelResolver.ProgressListener() {

                        // Override to save to our named dest instead of resolved.fileName
                        File actualDest = dest;

                        @Override
                        public void onProgress(long downloaded, long total) {
                            mainHandler.post(() -> {
                                if (total > 0) {
                                    int pct = (int) (downloaded * 100 / total);
                                    lastProgressPct = pct;
                                    lastProgressText = "Downloading… " + pct + "% ("
                                            + formatSize(downloaded) + " / " + formatSize(total) + ")";
                                    updateDownloadingCardProgress(model.hfRepoId, pct, lastProgressText);
                                }
                            });
                        }

                        @Override
                        public void onComplete(File file) {
                            // HfModelResolver saves to resolved.fileName; rename to our stable name
                            if (!file.equals(actualDest)) {
                                file.renameTo(actualDest);
                            }
                            mainHandler.post(() -> {
                                lastProgressText = "Done ✓";
                                activeDownloadTask = null;
                                downloadingModelRepoId = null;
                                switchToModel(model, actualDest);
                                populateModelList();
                            });
                        }

                        @Override
                        public void onError(Exception e) {
                            mainHandler.post(() -> {
                                activeDownloadTask = null;
                                downloadingModelRepoId = null;
                                lastProgressPct = 0;
                                lastProgressText = "Failed: " + e.getMessage();
                                Toast.makeText(ModelsActivity.this, "Download failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                populateModelList();
                            });
                        }
                    });

                } catch (Exception e) {
                    mainHandler.post(() -> {
                        activeDownloadTask = null;
                        downloadingModelRepoId = null;
                        lastProgressPct = 0;
                        lastProgressText = "Resolve error: " + e.getMessage();
                        Toast.makeText(ModelsActivity.this, "Resolve failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        populateModelList();
                    });
                }
            });
        });

        containerAvailable.addView(card);
    }

    private void updateDownloadingCardProgress(String repoId, int pct, String text) {
        for (int i = 0; i < containerAvailable.getChildCount(); i++) {
            View child = containerAvailable.getChildAt(i);
            TextView nameView = child.findViewById(R.id.txt_available_name);
            // Search model corresponding to the card
            for (ModelInfo m : ModelInfo.all()) {
                if (m.displayName.equals(nameView.getText().toString()) && m.hfRepoId.equals(repoId)) {
                    ProgressBar progressBar = child.findViewById(R.id.progress_download);
                    TextView txtProg = child.findViewById(R.id.txt_download_progress);
                    if (progressBar != null) progressBar.setProgress(pct);
                    if (txtProg != null) txtProg.setText(text);
                    return;
                }
            }
        }
    }

    private void updateDownloadingCardText(String repoId, String text) {
        for (int i = 0; i < containerAvailable.getChildCount(); i++) {
            View child = containerAvailable.getChildAt(i);
            TextView nameView = child.findViewById(R.id.txt_available_name);
            for (ModelInfo m : ModelInfo.all()) {
                if (m.displayName.equals(nameView.getText().toString()) && m.hfRepoId.equals(repoId)) {
                    TextView txtProg = child.findViewById(R.id.txt_download_progress);
                    if (txtProg != null) txtProg.setText(text);
                    return;
                }
            }
        }
    }

    // ─────────────────────── Actions ────────────────────────

    private void switchToModel(ModelInfo model, File localFile) {
        SharedPreferences.Editor ed = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
        ed.putString("activeModel",        model.displayName);
        ed.putString("modelFilePath",      localFile.getAbsolutePath());
        ed.putBoolean("isModelDownloaded", true);
        ed.apply();

        Toast.makeText(this, "Loading " + model.displayName + "...", Toast.LENGTH_SHORT).show();
        LLMInferenceManager.getInstance().initializeAsync(this, localFile.getAbsolutePath(), new LLMInferenceManager.InitializationListener() {
            @Override
            public void onSuccess() {
                Toast.makeText(ModelsActivity.this, "Switched to " + model.displayName, Toast.LENGTH_SHORT).show();
                populateModelList();
            }

            @Override
            public void onError(Exception e) {
                Toast.makeText(ModelsActivity.this, "Load error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                populateModelList();
            }
        });
    }

    private void deleteModel(ModelInfo model, File localFile) {
        if (localFile.delete()) {
            SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
            if (model.displayName.equals(prefs.getString("activeModel", null))) {
                prefs.edit()
                        .remove("activeModel")
                        .remove("modelFilePath")
                        .putBoolean("isModelDownloaded", false)
                        .apply();
            }
            Toast.makeText(this, model.displayName + " deleted.", Toast.LENGTH_SHORT).show();
            populateModelList();
        } else {
            Toast.makeText(this, "Failed to delete file.", Toast.LENGTH_SHORT).show();
        }
    }

    // ─────────────────────── Helpers ────────────────────────

    private String formatSize(long bytes) {
        if (bytes <= 0) return "? MB";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        executor.shutdownNow();
    }
}
