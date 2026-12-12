package com.niccher.knowoffline;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import com.niccher.knowoffline.events.*;

import java.io.File;

public class OnboardingActivity extends AppCompatActivity {

    private RadioGroup radioGroupModels;
    private Button btnDownloadModel;
    private Button btnSkipOnboarding;
    private LinearLayout layoutProgress;
    private TextView txtProgressState;
    private ProgressBar progressBarModel;
    private Button btnStartChatting;

    private String downloadingModelRepoId = null;


    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onProgressEvent(DownloadProgressEvent event) {
        if (downloadingModelRepoId != null && !downloadingModelRepoId.equals(event.repoId)) return;
        int pct = event.pct;
        String text = event.text != null ? event.text : "";
        if (pct >= 0) {
            progressBarModel.setProgress(pct);
            txtProgressState.setText("Downloading: " + text);
        } else {
            txtProgressState.setText(text.isEmpty() ? "Paused" : text);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCompleteEvent(DownloadCompleteEvent event) {
        if (downloadingModelRepoId != null && !downloadingModelRepoId.equals(event.repoId)) return;
        String path = event.filePath;
        String repoId = event.repoId;
        
        txtProgressState.setText("Download Complete!");
        btnStartChatting.setVisibility(View.VISIBLE);
        
        SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
        editor.putString("modelFilePath", path);
        editor.putBoolean("isModelDownloaded", true);
        for (ModelInfo m : ModelInfo.all()) {
            if (m.hfRepoId.equals(repoId)) {
                editor.putString("activeModel", m.displayName);
                editor.putBoolean("activeModelIsMultimodal", m.isMultimodal);
                editor.putString("activeModelPromptTemplate", m.promptTemplate != null ? m.promptTemplate : "chatml");
                break;
            }
        }
        editor.apply();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onErrorEvent(DownloadErrorEvent event) {
        if (downloadingModelRepoId != null && !downloadingModelRepoId.equals(event.repoId)) return;
        String err = event.error;
        txtProgressState.setText("Download Failed: " + err);
        btnDownloadModel.setEnabled(true);
        radioGroupModels.setEnabled(true);
        for(int i = 0; i < radioGroupModels.getChildCount(); i++){
            radioGroupModels.getChildAt(i).setEnabled(true);
        }
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onCancelledEvent(DownloadCancelledEvent event) {
        if (downloadingModelRepoId != null && !downloadingModelRepoId.equals(event.repoId)) return;
        txtProgressState.setText("Download Cancelled.");
        btnDownloadModel.setEnabled(true);
        radioGroupModels.setEnabled(true);
        for(int i = 0; i < radioGroupModels.getChildCount(); i++){
            radioGroupModels.getChildAt(i).setEnabled(true);
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);

        // Check if user has already completed onboarding
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        boolean isModelDownloaded = prefs.getBoolean("isModelDownloaded", false);
        boolean onboardingSkipped = prefs.getBoolean("onboardingSkipped", false);
        if (isModelDownloaded || onboardingSkipped) {
            startMainActivity();
            return;
        }

        setContentView(R.layout.activity_onboarding);

        // Request notifications permission for DownloadService
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, new String[]{Manifest.permission.POST_NOTIFICATIONS}, 101);
            }
        }

        radioGroupModels = findViewById(R.id.radioGroupModels);
        btnDownloadModel = findViewById(R.id.btnDownloadModel);
        btnSkipOnboarding = findViewById(R.id.btnSkipOnboarding);
        layoutProgress = findViewById(R.id.layoutProgress);
        txtProgressState = findViewById(R.id.txtProgressState);
        progressBarModel = findViewById(R.id.progressBarModel);
        btnStartChatting = findViewById(R.id.btnStartChatting);

        // Populate dynamic radio buttons with ungated models
        int idCounter = 1000;
        for (ModelInfo model : ModelInfo.all()) {
            if (!model.gated) {
                RadioButton rb = new RadioButton(this);
                rb.setId(idCounter++);
                rb.setText(model.displayName + " (" + model.sizeLabel + ")");
                rb.setTextColor(ContextCompat.getColor(this, R.color.dark_text_primary));
                // Optional: rb.setButtonTintList(...) if you want specific styling
                rb.setPadding(0, 16, 0, 16);
                rb.setTag(model);
                radioGroupModels.addView(rb);
            }
        }

        btnSkipOnboarding.setOnClickListener(v -> {
            SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
            editor.putBoolean("onboardingSkipped", true);
            editor.apply();
            startMainActivity();
        });

        btnDownloadModel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int selectedId = radioGroupModels.getCheckedRadioButtonId();
                if (selectedId == -1) {
                    Toast.makeText(OnboardingActivity.this, "Please select a model first.", Toast.LENGTH_SHORT).show();
                    return;
                }

                RadioButton selectedRb = findViewById(selectedId);
                ModelInfo selectedModel = (ModelInfo) selectedRb.getTag();

                // Check if already downloaded (ignores incomplete .part files)
                File existingFile = ModelInfo.findDownloadedFile(getFilesDir(), selectedModel);

                if (existingFile != null) {
                    txtProgressState.setText("Model already downloaded!");
                    progressBarModel.setProgress(100);
                    btnStartChatting.setVisibility(View.VISIBLE);
                    
                    SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
                    editor.putString("modelFilePath", existingFile.getAbsolutePath());
                    editor.putString("activeModel", selectedModel.displayName);
                    editor.putBoolean("isModelDownloaded", true);
                    editor.putBoolean("activeModelIsMultimodal", selectedModel.isMultimodal);
                    editor.putString("activeModelPromptTemplate", selectedModel.promptTemplate != null ? selectedModel.promptTemplate : "chatml");
                    editor.apply();
                    return;
                }

                btnDownloadModel.setEnabled(false);
                radioGroupModels.setEnabled(false);
                for(int i = 0; i < radioGroupModels.getChildCount(); i++){
                    radioGroupModels.getChildAt(i).setEnabled(false);
                }
                
                layoutProgress.setVisibility(View.VISIBLE);
                progressBarModel.setProgress(0);
                txtProgressState.setText("Starting download...");

                downloadingModelRepoId = selectedModel.hfRepoId;

                Intent svcIntent = new Intent(OnboardingActivity.this, DownloadService.class);
                svcIntent.setAction(DownloadService.CMD_START);
                svcIntent.putExtra(DownloadService.EXTRA_MODEL_NAME, selectedModel.displayName);
                svcIntent.putExtra(DownloadService.EXTRA_MODEL_HF_ID, selectedModel.hfRepoId);
                svcIntent.putExtra(DownloadService.EXTRA_HF_TOKEN, TokenConfig.getHfToken(OnboardingActivity.this));
                svcIntent.putExtra(DownloadService.EXTRA_DEST_DIR, getFilesDir().getAbsolutePath());

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    startForegroundService(svcIntent);
                } else {
                    startService(svcIntent);
                }
            }
        });

        btnStartChatting.setOnClickListener(v -> {
            SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
            editor.putBoolean("isModelDownloaded", true);
            editor.apply();
            startMainActivity();
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        EventBus.getDefault().unregister(this);
    }

    private void startMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }
}
