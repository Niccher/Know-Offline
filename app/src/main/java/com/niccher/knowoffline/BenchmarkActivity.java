package com.niccher.knowoffline;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Debug;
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
import androidx.cardview.widget.CardView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class BenchmarkActivity extends AppCompatActivity {

    private static final String BENCHMARK_SYSTEM_PROMPT =
            "You are a precise, knowledgeable assistant.";
    private static final String BENCHMARK_USER_PROMPT =
            "Explain the theory of relativity in simple terms, covering the speed of light, spacetime curvature, and gravitational time dilation.";
    private static final int TARGET_TOKENS = 100;

    private TextView txtModelsCount;
    private Button btnRun;
    private Button btnStop;
    private CardView cardLiveStatus;
    private TextView txtLiveModel;
    private ProgressBar progressLive;
    private TextView txtLiveTokens;
    private TextView txtLiveOutput;
    private LinearLayout containerResults;

    private final List<TestTarget> availableTargets = new ArrayList<>();
    private final List<BenchmarkResult> results = new ArrayList<>();
    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private final AtomicBoolean isCancelled = new AtomicBoolean(false);

    private static class TestTarget {
        final ModelInfo model;
        final File file;

        TestTarget(ModelInfo model, File file) {
            this.model = model;
            this.file = file;
        }
    }

    private static class BenchmarkResult {
        String modelName;
        String modelSize;
        long ttftMs;
        float sustainedTps;
        int tokensGenerated;
        long totalElapsedMs;
        int peakRamMb;
        float tempDelta;
        String error;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_benchmark);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Device Benchmark");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        txtModelsCount    = findViewById(R.id.txt_models_count);
        btnRun            = findViewById(R.id.btn_run_benchmark);
        btnStop           = findViewById(R.id.btn_stop_benchmark);
        cardLiveStatus    = findViewById(R.id.card_live_status);
        txtLiveModel      = findViewById(R.id.txt_live_model);
        progressLive      = findViewById(R.id.progress_live);
        txtLiveTokens     = findViewById(R.id.txt_live_tokens);
        txtLiveOutput     = findViewById(R.id.txt_live_output);
        containerResults  = findViewById(R.id.container_benchmark_results);

        btnRun.setOnClickListener(v -> startBenchmarkSuite());
        btnStop.setOnClickListener(v -> stopBenchmarkSuite());

        loadAvailableModels();
    }

    private void loadAvailableModels() {
        availableTargets.clear();

        // 1. Check custom sideloaded models
        for (CustomModelManager.CustomModel cm : CustomModelManager.getCustomModels(this)) {
            File f = new File(cm.filePath);
            if (f.exists() && f.length() > 0) {
                availableTargets.add(new TestTarget(cm.toModelInfo(), f));
            }
        }

        // 2. Check built-in models
        for (ModelInfo m : ModelInfo.all()) {
            File f = findDownloadedFile(m);
            if (f != null && f.exists() && f.length() > 0) {
                availableTargets.add(new TestTarget(m, f));
            }
        }

        txtModelsCount.setText("Found " + availableTargets.size() + " downloaded model(s) ready to benchmark");
        btnRun.setEnabled(!availableTargets.isEmpty());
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

    private void startBenchmarkSuite() {
        if (availableTargets.isEmpty()) {
            Toast.makeText(this, "No downloaded models found to benchmark", Toast.LENGTH_SHORT).show();
            return;
        }

        isRunning.set(true);
        isCancelled.set(false);
        results.clear();
        containerResults.removeAllViews();

        btnRun.setVisibility(View.GONE);
        btnStop.setVisibility(View.VISIBLE);
        cardLiveStatus.setVisibility(View.VISIBLE);

        new Thread(this::runBenchmarkSequence).start();
    }

    private void stopBenchmarkSuite() {
        if (isRunning.get()) {
            isCancelled.set(true);
            LLMInferenceManager.getInstance().cancelGeneration();
            Toast.makeText(this, "Stopping benchmark…", Toast.LENGTH_SHORT).show();
        }
    }

    private void runBenchmarkSequence() {
        for (int i = 0; i < availableTargets.size(); i++) {
            if (isCancelled.get()) break;

            TestTarget target = availableTargets.get(i);
            final int index = i + 1;
            final int total = availableTargets.size();

            runOnUiThread(() -> {
                txtLiveModel.setText(String.format(Locale.getDefault(),
                        "[%d/%d] Benchmarking: %s", index, total, target.model.displayName));
                progressLive.setProgress(0);
                txtLiveTokens.setText("Tokens: 0 / " + TARGET_TOKENS);
                txtLiveOutput.setText("Initializing model into memory…");
            });

            BenchmarkResult res = runSingleModelBenchmark(target);
            results.add(res);

            runOnUiThread(() -> addResultCard(res));

            // Cooldown & native memory deallocation
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {}
            LLMInferenceManager.getInstance().releaseModel();
            System.gc();
            try {
                Thread.sleep(1200);
            } catch (InterruptedException ignored) {}
        }

        runOnUiThread(() -> {
            isRunning.set(false);
            btnRun.setVisibility(View.VISIBLE);
            btnStop.setVisibility(View.GONE);
            cardLiveStatus.setVisibility(View.GONE);
            Toast.makeText(this, "✓ Benchmark completed", Toast.LENGTH_LONG).show();
            restoreActiveModel();
        });
    }

    private BenchmarkResult runSingleModelBenchmark(TestTarget target) {
        BenchmarkResult result = new BenchmarkResult();
        result.modelName = target.model.displayName;
        result.modelSize = formatSize(target.file.length());

        float tempStart = getBatteryTemperature();
        int[] peakRam = new int[]{getProcessPssMb()};
        AtomicBoolean ramPolling = new AtomicBoolean(true);

        // Start background RAM poller
        new Thread(() -> {
            while (ramPolling.get()) {
                int pss = getProcessPssMb();
                if (pss > peakRam[0]) peakRam[0] = pss;
                try { Thread.sleep(150); } catch (InterruptedException ignored) {}
            }
        }).start();

        CountDownLatch initLatch = new CountDownLatch(1);
        final String[] initError = new String[1];

        LLMInferenceManager.getInstance().initializeAsync(this, target.file.getAbsolutePath(), target.model.isMultimodal,
                new LLMInferenceManager.InitializationListener() {
                    @Override
                    public void onSuccess() {
                        initLatch.countDown();
                    }

                    @Override
                    public void onError(Exception e) {
                        initError[0] = e.getMessage();
                        initLatch.countDown();
                    }
                });

        try {
            boolean initCompleted = initLatch.await(60, TimeUnit.SECONDS);
            if (!initCompleted) {
                initError[0] = "Timed out after 60s";
            }
        } catch (InterruptedException e) {
            initError[0] = "Interrupted";
        }

        if (initError[0] != null) {
            ramPolling.set(false);
            result.error = "Init error: " + initError[0];
            return result;
        }

        if (isCancelled.get()) {
            ramPolling.set(false);
            result.error = "Cancelled";
            return result;
        }

        LLMInferenceManager.getInstance().setActivePromptTemplate(target.model.promptTemplate);

        CountDownLatch genLatch = new CountDownLatch(1);
        StringBuilder textBuffer = new StringBuilder();

        LLMInferenceManager.getInstance().generateBenchmarkAsync(
                BENCHMARK_SYSTEM_PROMPT,
                BENCHMARK_USER_PROMPT,
                TARGET_TOKENS,
                new LLMInferenceManager.BenchmarkListener() {
                    @Override
                    public void onFirstToken(long ttftMs) {
                        result.ttftMs = ttftMs;
                        runOnUiThread(() -> txtLiveOutput.setText("First token received in " + ttftMs + " ms"));
                    }

                    @Override
                    public void onToken(int tokenCount, String text) {
                        textBuffer.append(text);
                        final String snippet = textBuffer.toString();
                        runOnUiThread(() -> {
                            progressLive.setProgress(Math.min(100, tokenCount));
                            txtLiveTokens.setText(String.format(Locale.getDefault(), "Tokens: %d / %d", tokenCount, TARGET_TOKENS));
                            txtLiveOutput.setText(snippet);
                        });
                    }

                    @Override
                    public void onComplete(long ttftMs, float sustainedTps, int totalTokens, long totalElapsedMs) {
                        result.ttftMs = ttftMs;
                        result.sustainedTps = sustainedTps;
                        result.tokensGenerated = totalTokens;
                        result.totalElapsedMs = totalElapsedMs;
                        genLatch.countDown();
                    }

                    @Override
                    public void onError(Exception e) {
                        result.error = e.getMessage();
                        genLatch.countDown();
                    }
                }
        );

        try {
            boolean genCompleted = genLatch.await(120, TimeUnit.SECONDS);
            if (!genCompleted) {
                result.error = "Generation timed out after 120s";
                LLMInferenceManager.getInstance().cancelGeneration();
            }
        } catch (InterruptedException e) {
            result.error = "Interrupted";
        }

        ramPolling.set(false);
        float tempEnd = getBatteryTemperature();
        result.peakRamMb = peakRam[0];
        result.tempDelta = tempEnd - tempStart;

        return result;
    }

    private void addResultCard(BenchmarkResult res) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_benchmark_result, containerResults, false);

        ((TextView) card.findViewById(R.id.txt_bench_model_name)).setText(res.modelName);
        ((TextView) card.findViewById(R.id.txt_bench_model_size)).setText(res.modelSize);

        TextView txtTtft  = card.findViewById(R.id.txt_bench_ttft);
        TextView txtTps   = card.findViewById(R.id.txt_bench_tps);
        TextView txtRam   = card.findViewById(R.id.txt_bench_ram);
        TextView txtTemp  = card.findViewById(R.id.txt_bench_temp);
        TextView txtError = card.findViewById(R.id.txt_bench_error);

        if (res.error != null && !res.error.isEmpty()) {
            txtError.setText("Failed: " + res.error);
            txtError.setVisibility(View.VISIBLE);
            txtTtft.setText("—");
            txtTps.setText("—");
            txtRam.setText(res.peakRamMb > 0 ? res.peakRamMb + " MB" : "—");
            txtTemp.setText("—");
        } else {
            txtError.setVisibility(View.GONE);
            txtTtft.setText(res.ttftMs + " ms");
            txtTps.setText(String.format(Locale.getDefault(), "%.1f tok/s", res.sustainedTps));
            txtRam.setText(res.peakRamMb + " MB");
            txtTemp.setText(String.format(Locale.getDefault(), "%+.1f °C", res.tempDelta));
        }

        containerResults.addView(card);
    }

    private float getBatteryTemperature() {
        try {
            Intent intent = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (intent != null) {
                int temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0);
                return temp / 10.0f;
            }
        } catch (Exception ignored) {}
        return 0.0f;
    }

    private int getProcessPssMb() {
        try {
            Debug.MemoryInfo memoryInfo = new Debug.MemoryInfo();
            Debug.getMemoryInfo(memoryInfo);
            return memoryInfo.getTotalPss() / 1024;
        } catch (Exception ignored) {
            return 0;
        }
    }

    private void restoreActiveModel() {
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String path = prefs.getString("modelFilePath", "");
        boolean isMulti = prefs.getBoolean("activeModelIsMultimodal", false);
        String template = prefs.getString("activeModelPromptTemplate", null);
        if (!path.isEmpty() && new File(path).exists()) {
            LLMInferenceManager.getInstance().setActivePromptTemplate(template);
            LLMInferenceManager.getInstance().initializeAsync(this, path, isMulti, null);
        }
    }

    private String formatSize(long bytes) {
        if (bytes <= 0) return "? MB";
        if (bytes < 1024 * 1024) return (bytes / 1024) + " KB";
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopBenchmarkSuite();
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) {
            finish();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
