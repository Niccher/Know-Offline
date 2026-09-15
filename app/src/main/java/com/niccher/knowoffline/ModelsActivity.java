package com.niccher.knowoffline;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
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
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import com.niccher.knowoffline.events.*;

import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ModelsActivity extends AppCompatActivity {

    private LinearLayout containerDownloaded;
    private LinearLayout containerAvailable;
    private TextView txtNoModels;

    // Concurrent download states
    private final Set<String> activeDownloads = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ConcurrentHashMap<String, Integer> progressMap = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> progressTextMap = new ConcurrentHashMap<>();

    // ─────────────────────── Broadcast receiver ────────────────────────


    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onProgressEvent(DownloadProgressEvent event) {
        String repoId = event.repoId;
        int pct = event.pct;
        String text = event.text;
        
        if (pct == -1) {
            progressTextMap.put(repoId, "Paused");
            updateDownloadingCardPauseState(repoId, true);
        } else {
            progressMap.put(repoId, pct);
            progressTextMap.put(repoId, text != null ? text : "");
            updateDownloadingCardProgress(repoId, pct, progressTextMap.get(repoId));
            updateDownloadingCardPauseState(repoId, false);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCompleteEvent(DownloadCompleteEvent event) {
        String repoId = event.repoId;
        String path = event.filePath;
        
        activeDownloads.remove(repoId);
        progressMap.remove(repoId);
        progressTextMap.remove(repoId);
        
        if (path != null) {
            for (ModelInfo m : ModelInfo.all()) {
                if (m.hfRepoId.equals(repoId)) {
                    switchToModel(m, new File(path));
                    break;
                }
            }
        }
        populateModelList();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onErrorEvent(DownloadErrorEvent event) {
        String repoId = event.repoId;
        String err = event.error;
        
        activeDownloads.remove(repoId);
        progressMap.remove(repoId);
        progressTextMap.remove(repoId);
        
        Toast.makeText(ModelsActivity.this, "Download failed: " + err, Toast.LENGTH_LONG).show();
        populateModelList();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCancelledEvent(DownloadCancelledEvent event) {
        String repoId = event.repoId;
        activeDownloads.remove(repoId);
        progressMap.remove(repoId);
        progressTextMap.remove(repoId);
        populateModelList();
    }

    // ─────────────────────── Lifecycle ────────────────────────

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_models);

        // Request POST_NOTIFICATIONS on Android 13+ so the DownloadService notification appears
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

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

    @Override
    protected void onResume() {
        super.onResume();
        // Register broadcast receiver to receive download updates from DownloadService
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this);
        }
        populateModelList(); // Refresh state in case download completed while we were away
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Unregister receiver when not visible — DownloadService continues independently
        EventBus.getDefault().unregister(this);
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
        String multiModalIndicator = model.isMultimodal ? " · \uD83D\uDDBC\uFE0F Vision" : "";
        ((TextView) card.findViewById(R.id.txt_model_size)).setText(formatSize(localFile.length()) + multiModalIndicator);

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
        String multiModalIndicator = model.isMultimodal ? " · \uD83D\uDDBC\uFE0F Vision" : "";
        sizeView.setText(model.sizeLabel + " · " + (model.gated ? "🔒 license required" : "✓ Free") + multiModalIndicator);

        LinearLayout layoutProg = card.findViewById(R.id.layout_download_progress);
        TextView     txtProg    = card.findViewById(R.id.txt_download_progress);
        ProgressBar  progressBar= card.findViewById(R.id.progress_download);
        Button       btnDownload= card.findViewById(R.id.btn_download_model);
        Button       btnPause   = card.findViewById(R.id.btn_pause_resume);
        Button       btnCancel  = card.findViewById(R.id.btn_cancel);

        boolean isThisDownloading = activeDownloads.contains(model.hfRepoId);

        if (isThisDownloading) {
            btnDownload.setVisibility(View.GONE);
            layoutProg.setVisibility(View.VISIBLE);
            
            int pct = progressMap.getOrDefault(model.hfRepoId, 0);
            progressBar.setProgress(pct);
            
            String text = progressTextMap.getOrDefault(model.hfRepoId, "Starting…");
            txtProg.setText(text);
            
            boolean isPaused = "Paused".equals(text);
            btnPause.setText(isPaused ? "Resume" : "Pause");

            btnPause.setOnClickListener(v -> {
                String currentText = btnPause.getText().toString();
                String cmd = "Pause".equals(currentText)
                        ? DownloadService.CMD_PAUSE : DownloadService.CMD_RESUME;
                Intent svcIntent = new Intent(this, DownloadService.class);
                svcIntent.setAction(cmd);
                svcIntent.putExtra(DownloadService.EXTRA_MODEL_HF_ID, model.hfRepoId);
                startService(svcIntent);
                
                btnPause.setText("Pause".equals(currentText) ? "Resume" : "Pause");
            });

            btnCancel.setOnClickListener(v -> {
                Intent svcIntent = new Intent(this, DownloadService.class);
                svcIntent.setAction(DownloadService.CMD_CANCEL);
                svcIntent.putExtra(DownloadService.EXTRA_MODEL_HF_ID, model.hfRepoId);
                startService(svcIntent);
            });

        } else {
            layoutProg.setVisibility(View.GONE);
            btnDownload.setVisibility(View.VISIBLE);
            btnDownload.setEnabled(true); // Allow concurrent clicks
        }

        btnDownload.setOnClickListener(v -> startModelDownload(model));

        containerAvailable.addView(card);
    }

    // ─────────────────────── Download via Service ────────────────────────

    private void startModelDownload(ModelInfo model) {
        activeDownloads.add(model.hfRepoId);
        progressMap.put(model.hfRepoId, 0);
        progressTextMap.put(model.hfRepoId, "Starting…");
        populateModelList(); // Refresh UI immediately

        Intent svcIntent = new Intent(this, DownloadService.class);
        svcIntent.setAction(DownloadService.CMD_START);
        svcIntent.putExtra(DownloadService.EXTRA_MODEL_NAME,  model.displayName);
        svcIntent.putExtra(DownloadService.EXTRA_MODEL_HF_ID, model.hfRepoId);
        svcIntent.putExtra(DownloadService.EXTRA_HF_TOKEN,    TokenConfig.getHfToken());
        svcIntent.putExtra(DownloadService.EXTRA_DEST_DIR,    getFilesDir().getAbsolutePath());

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(svcIntent);
        } else {
            startService(svcIntent);
        }
    }

    private void updateDownloadingCardProgress(String repoId, int pct, String text) {
        if (repoId == null) return;
        for (int i = 0; i < containerAvailable.getChildCount(); i++) {
            View child = containerAvailable.getChildAt(i);
            TextView nameView = child.findViewById(R.id.txt_available_name);
            if (nameView == null) continue;
            for (ModelInfo m : ModelInfo.all()) {
                if (m.displayName.equals(nameView.getText().toString())
                        && m.hfRepoId.equals(repoId)) {
                    ProgressBar pb  = child.findViewById(R.id.progress_download);
                    TextView txtProg = child.findViewById(R.id.txt_download_progress);
                    if (pb != null) pb.setProgress(pct);
                    if (txtProg != null) txtProg.setText(text);
                    return;
                }
            }
        }
    }

    private void updateDownloadingCardPauseState(String repoId, boolean isPaused) {
        if (repoId == null) return;
        for (int i = 0; i < containerAvailable.getChildCount(); i++) {
            View child = containerAvailable.getChildAt(i);
            TextView nameView = child.findViewById(R.id.txt_available_name);
            if (nameView == null) continue;
            for (ModelInfo m : ModelInfo.all()) {
                if (m.displayName.equals(nameView.getText().toString())
                        && m.hfRepoId.equals(repoId)) {
                    Button btnPause = child.findViewById(R.id.btn_pause_resume);
                    if (btnPause != null) {
                        btnPause.setText(isPaused ? "Resume" : "Pause");
                    }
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

        Toast.makeText(this, "Switching to " + model.displayName + "…", Toast.LENGTH_SHORT).show();
        LLMInferenceManager.getInstance().initializeAsync(this, localFile.getAbsolutePath(),
                new LLMInferenceManager.InitializationListener() {
            @Override
            public void onSuccess() {
                Toast.makeText(ModelsActivity.this,
                        "✓ " + model.displayName + " ready", Toast.LENGTH_SHORT).show();
                populateModelList();
            }

            @Override
            public void onError(Exception e) {
                Toast.makeText(ModelsActivity.this,
                        "Load error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                populateModelList();
            }
        });
    }

    private void deleteModel(ModelInfo model, File localFile) {
        // If it's the active model, release it from memory first
        String activePath = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE)
                .getString("modelFilePath", "");
        if (localFile.getAbsolutePath().equals(activePath)) {
            LLMInferenceManager.getInstance().releaseModel();
        }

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
}
