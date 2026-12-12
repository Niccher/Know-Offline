package com.niccher.knowoffline;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.app.ProgressDialog;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.StatFs;
import android.provider.OpenableColumns;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import com.niccher.knowoffline.events.*;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ModelsActivity extends AppCompatActivity {

    private static final int REQ_IMPORT_MODEL = 3001;

    private LinearLayout containerDownloaded;
    private LinearLayout containerAvailable;
    private TextView txtNoModels;
    private TextView txtDeviceSpecs;
    private int deviceTotalRamGb = 0;

    // Concurrent download states
    private final Set<String> activeDownloads = java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final ConcurrentHashMap<String, Integer> progressMap = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, String> progressTextMap = new ConcurrentHashMap<>();
    private ProgressDialog activeImportDialog = null;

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
        txtDeviceSpecs      = findViewById(R.id.txt_device_specs);

        updateDeviceSpecsBanner();

        Button btnImport = findViewById(R.id.btn_import_local_model);
        if (btnImport != null) {
            btnImport.setOnClickListener(v -> startImportLocalModel());
        }

        Button btnBenchmark = findViewById(R.id.btn_benchmark_models);
        if (btnBenchmark != null) {
            btnBenchmark.setOnClickListener(v -> startActivity(new Intent(this, BenchmarkActivity.class)));
        }

        populateModelList();
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Register broadcast receiver to receive download updates from DownloadService
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this);
        }
        // Re-sync active downloads in case service continued running while Activity was away
        activeDownloads.clear();
        activeDownloads.addAll(DownloadService.getActiveRepoIds());
        populateModelList();
    }

    @Override
    protected void onPause() {
        super.onPause();
        // Unregister receiver when not visible — DownloadService continues independently
        EventBus.getDefault().unregister(this);
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (activeImportDialog != null && activeImportDialog.isShowing()) {
            try {
                activeImportDialog.dismiss();
            } catch (Exception ignored) {}
            activeImportDialog = null;
        }
    }

    // ─────────────────────── UI population ────────────────────────

    private void populateModelList() {
        containerDownloaded.removeAllViews();
        containerAvailable.removeAllViews();

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String activeModel = prefs.getString("activeModel", null);
        boolean anyDownloaded = false;

        // 1. Sideloaded / Custom models
        List<CustomModelManager.CustomModel> customModels = CustomModelManager.getCustomModels(this);
        for (CustomModelManager.CustomModel cm : customModels) {
            File f = new File(cm.filePath);
            if (f.exists() && f.length() > 0) {
                anyDownloaded = true;
                addDownloadedModelCard(cm.toModelInfo(), f, activeModel);
            }
        }

        // 2. Built-in catalog models
        ModelInfo[] all = ModelInfo.all();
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
        return ModelInfo.findDownloadedFile(getFilesDir(), model);
    }

    private void addDownloadedModelCard(ModelInfo model, File localFile, String activeModel) {
        View card = LayoutInflater.from(this)
                .inflate(R.layout.item_model_downloaded, containerDownloaded, false);

        ((TextView) card.findViewById(R.id.txt_model_name)).setText(model.displayName);
        String multiModalIndicator = model.isMultimodal ? " · \uD83D\uDDBC\uFE0F Vision" : "";
        String customIndicator = model.isCustom ? " · 📁 Sideloaded" : "";
        ((TextView) card.findViewById(R.id.txt_model_size)).setText(formatSize(localFile.length()) + multiModalIndicator + customIndicator);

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
        String ramBadge = "";
        if (deviceTotalRamGb > 0) {
            ramBadge = (deviceTotalRamGb >= model.minRamGb)
                    ? " · ✓ Fits RAM"
                    : " · ⚠ Needs " + model.minRamGb + "GB+ RAM";
        }
        sizeView.setText(model.sizeLabel + " · " + (model.gated ? "🔒 license required" : "✓ Free") + multiModalIndicator + ramBadge);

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

    private void updateDeviceSpecsBanner() {
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                am.getMemoryInfo(mi);
                deviceTotalRamGb = (int) Math.max(1, Math.round(mi.totalMem / (1024.0 * 1024 * 1024)));
            }
        } catch (Exception ignored) {
            deviceTotalRamGb = 0;
        }

        long freeBytes = 0;
        try {
            StatFs stat = new StatFs(getFilesDir().getAbsolutePath());
            freeBytes = stat.getAvailableBytes();
        } catch (Exception ignored) {}

        if (txtDeviceSpecs != null) {
            String ramText = deviceTotalRamGb > 0 ? deviceTotalRamGb + " GB RAM" : "RAM unknown";
            String storageText = freeBytes > 0 ? formatSize(freeBytes) + " free storage" : "Storage unknown";
            txtDeviceSpecs.setText("📱 Device: " + ramText + " · " + storageText);
        }
    }

    private void startModelDownload(ModelInfo model) {
        String hfToken = TokenConfig.getHfToken(this);
        if (model.gated && hfToken.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("Hugging Face Token Required")
                    .setMessage(model.displayName + " is a gated model. Please paste your Hugging Face Personal Access Token in Settings and accept the model license on huggingface.co first.")
                    .setPositiveButton("Open Settings", (d, w) -> startActivity(new Intent(this, SettingsActivity.class)))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        if (deviceTotalRamGb > 0 && deviceTotalRamGb < model.minRamGb) {
            new AlertDialog.Builder(this)
                    .setTitle("High Memory Warning")
                    .setMessage(model.displayName + " recommends at least " + model.minRamGb + " GB RAM, but this device has ~"
                            + deviceTotalRamGb + " GB RAM. Loading it may be slow or run out of memory.\n\nDownload anyway?")
                    .setPositiveButton("Download Anyway", (d, w) -> launchDownloadService(model, hfToken))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        launchDownloadService(model, hfToken);
    }

    private void launchDownloadService(ModelInfo model, String hfToken) {
        activeDownloads.add(model.hfRepoId);
        progressMap.put(model.hfRepoId, 0);
        progressTextMap.put(model.hfRepoId, "Starting…");
        populateModelList(); // Refresh UI immediately

        Intent svcIntent = new Intent(this, DownloadService.class);
        svcIntent.setAction(DownloadService.CMD_START);
        svcIntent.putExtra(DownloadService.EXTRA_MODEL_NAME,  model.displayName);
        svcIntent.putExtra(DownloadService.EXTRA_MODEL_HF_ID, model.hfRepoId);
        svcIntent.putExtra(DownloadService.EXTRA_HF_TOKEN,    hfToken);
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
        ed.putString("activeModel",              model.displayName);
        ed.putString("modelFilePath",            localFile.getAbsolutePath());
        ed.putBoolean("isModelDownloaded",       true);
        ed.putBoolean("activeModelIsMultimodal", model.isMultimodal);
        ed.putString("activeModelPromptTemplate", model.promptTemplate != null ? model.promptTemplate : "chatml");
        ed.apply();

        LLMInferenceManager.getInstance().setActivePromptTemplate(model.promptTemplate);

        Toast.makeText(this, "Switching to " + model.displayName + "…", Toast.LENGTH_SHORT).show();
        LLMInferenceManager.getInstance().initializeAsync(this, localFile.getAbsolutePath(), model.isMultimodal,
                new LLMInferenceManager.InitializationListener() {
            @Override
            public void onSuccess() {
                if (isFinishing() || isDestroyed()) return;
                Toast.makeText(ModelsActivity.this,
                        "✓ " + model.displayName + " ready", Toast.LENGTH_SHORT).show();
                populateModelList();
            }

            @Override
            public void onError(Exception e) {
                if (isFinishing() || isDestroyed()) return;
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

        if (model.isCustom) {
            CustomModelManager.removeCustomModel(this, localFile.getAbsolutePath());
        }

        boolean deleted = !localFile.exists() || localFile.delete();
        if (deleted) {
            SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
            if (model.displayName.equals(prefs.getString("activeModel", null))) {
                prefs.edit()
                        .remove("activeModel")
                        .remove("modelFilePath")
                        .remove("activeModelIsMultimodal")
                        .remove("activeModelPromptTemplate")
                        .putBoolean("isModelDownloaded", false)
                        .apply();
            }
            Toast.makeText(this, model.displayName + " deleted.", Toast.LENGTH_SHORT).show();
            populateModelList();
        } else {
            Toast.makeText(this, "Failed to delete file.", Toast.LENGTH_SHORT).show();
        }
    }

    // ─────────────────────── Import Local Model ────────────────────────

    private void startImportLocalModel() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                "application/octet-stream",
                "application/x-tar",
                "*/*"
        });
        startActivityForResult(intent, REQ_IMPORT_MODEL);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_IMPORT_MODEL && resultCode == RESULT_OK && data != null && data.getData() != null) {
            handleImportUri(data.getData());
        }
    }

    private void handleImportUri(Uri uri) {
        String fileName = "imported_model.task";
        long fileSize = -1;

        try (Cursor cursor = getContentResolver().query(uri, null, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (nameIdx >= 0) fileName = cursor.getString(nameIdx);
                int sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE);
                if (sizeIdx >= 0) fileSize = cursor.getLong(sizeIdx);
            }
        } catch (Exception ignored) {}

        final String finalFileName = fileName;
        final long finalFileSize = fileSize;
        String lowerName = fileName.toLowerCase();
        if (!lowerName.endsWith(".task") && !lowerName.endsWith(".litertlm") && !lowerName.endsWith(".bin")) {
            new AlertDialog.Builder(this)
                    .setTitle("Model Format Warning")
                    .setMessage("The selected file \"" + fileName + "\" does not have a standard LiteRT / MediaPipe model extension (.task or .litertlm).\n\nDo you want to continue importing it anyway?")
                    .setPositiveButton("Continue", (d, w) -> showImportConfigDialog(uri, finalFileName, finalFileSize))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }

        showImportConfigDialog(uri, fileName, fileSize);
    }

    private void showImportConfigDialog(Uri uri, String fileName, long fileSize) {
        String defaultName = fileName;
        int dot = defaultName.lastIndexOf('.');
        if (dot > 0) defaultName = defaultName.substring(0, dot);

        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        layout.setPadding(pad, pad, pad, pad);

        TextView labelName = new TextView(this);
        labelName.setText("Model Display Name:");
        labelName.setTextSize(14f);
        labelName.setPadding(0, 0, 0, (int) (4 * getResources().getDisplayMetrics().density));
        layout.addView(labelName);

        final EditText editName = new EditText(this);
        editName.setText(defaultName);
        layout.addView(editName);

        final CheckBox checkMultimodal = new CheckBox(this);
        checkMultimodal.setText("Vision / Multimodal Model (Processes Images)");
        boolean defaultVision = fileName.toLowerCase().contains("vlm") || fileName.toLowerCase().contains("vision");
        checkMultimodal.setChecked(defaultVision);
        checkMultimodal.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, (int) (8 * getResources().getDisplayMetrics().density));
        layout.addView(checkMultimodal);

        TextView labelTemplate = new TextView(this);
        labelTemplate.setText("Prompt Template Format:");
        labelTemplate.setTextSize(14f);
        labelTemplate.setPadding(0, (int) (8 * getResources().getDisplayMetrics().density), 0, (int) (4 * getResources().getDisplayMetrics().density));
        layout.addView(labelTemplate);

        final Spinner spinnerTemplate = new Spinner(this);
        String[] templates = new String[]{"ChatML (Qwen / DeepSeek)", "Gemma (<start_of_turn>)", "Llama 3 (<|start_header_id|>)", "Plain (User: / Assistant:)"};
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, templates);
        spinnerTemplate.setAdapter(adapter);

        String lower = fileName.toLowerCase();
        if (lower.contains("gemma")) {
            spinnerTemplate.setSelection(1);
        } else if (lower.contains("llama")) {
            spinnerTemplate.setSelection(2);
        } else {
            spinnerTemplate.setSelection(0);
        }
        layout.addView(spinnerTemplate);

        final String finalDefaultName = defaultName;
        new AlertDialog.Builder(this)
                .setTitle("Import Local Model")
                .setView(layout)
                .setPositiveButton("Import", (d, w) -> {
                    String displayName = editName.getText().toString().trim();
                    if (displayName.isEmpty()) displayName = finalDefaultName;
                    boolean isMultimodal = checkMultimodal.isChecked();
                    int sel = spinnerTemplate.getSelectedItemPosition();
                    String template = "chatml";
                    if (sel == 1) template = "gemma";
                    else if (sel == 2) template = "llama3";
                    else if (sel == 3) template = "plain";

                    copyModelFromUri(uri, displayName, fileName, fileSize, isMultimodal, template);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void copyModelFromUri(Uri uri, String displayName, String fileName, long fileSize, boolean isMultimodal, String template) {
        StatFs stat = new StatFs(getFilesDir().getAbsolutePath());
        long freeBytes = stat.getAvailableBytes();
        if (fileSize > 0 && freeBytes < (fileSize + 50 * 1024 * 1024L)) {
            new AlertDialog.Builder(this)
                    .setTitle("Insufficient Storage")
                    .setMessage("Your device has " + formatSize(freeBytes) + " free, but this model requires " + formatSize(fileSize) + ".\nPlease free up storage space first.")
                    .setPositiveButton("OK", null)
                    .show();
            return;
        }

        ProgressDialog progress = new ProgressDialog(this);
        progress.setTitle("Importing Local Model");
        progress.setMessage("Copying file to app storage…");
        progress.setProgressStyle(ProgressDialog.STYLE_HORIZONTAL);
        progress.setMax(100);
        progress.setCancelable(false);
        activeImportDialog = progress;
        progress.show();

        new Thread(() -> {
            String sanitized = fileName.replaceAll("[^a-zA-Z0-9._-]", "_");
            String customId = "custom_" + System.currentTimeMillis();
            File dest = new File(getFilesDir(), customId + "_" + sanitized);

            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(dest)) {
                if (in == null) throw new IOException("Could not open file stream");

                byte[] buffer = new byte[65536];
                int read;
                long totalCopied = 0;
                long lastUpdate = System.currentTimeMillis();

                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                    totalCopied += read;
                    if (System.currentTimeMillis() - lastUpdate > 250) {
                        lastUpdate = System.currentTimeMillis();
                        int pct = fileSize > 0 ? (int) (totalCopied * 100 / fileSize) : 0;
                        long cur = totalCopied;
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            progress.setProgress(pct);
                            progress.setMessage(formatSize(cur) + (fileSize > 0 ? " / " + formatSize(fileSize) : ""));
                        });
                    }
                }
                out.flush();

                CustomModelManager.CustomModel cm = new CustomModelManager.CustomModel(
                        customId,
                        displayName,
                        dest.getName(),
                        dest.getAbsolutePath(),
                        dest.length(),
                        isMultimodal,
                        template
                );
                CustomModelManager.addCustomModel(this, cm);

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (progress.isShowing()) progress.dismiss();
                    activeImportDialog = null;
                    Toast.makeText(this, "✓ " + displayName + " imported successfully", Toast.LENGTH_SHORT).show();
                    populateModelList();
                });
            } catch (Exception e) {
                if (dest.exists()) dest.delete();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (progress.isShowing()) progress.dismiss();
                    activeImportDialog = null;
                    Toast.makeText(this, "Import error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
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
