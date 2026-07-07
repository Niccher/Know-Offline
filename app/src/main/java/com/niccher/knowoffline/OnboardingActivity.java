package com.niccher.knowoffline;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.io.File;

public class OnboardingActivity extends AppCompatActivity {

    private RadioGroup radioGroupModels;
    private Button btnDownloadModel;
    private LinearLayout layoutProgress;
    private TextView txtProgressState;
    private ProgressBar progressBarModel;
    private Button btnStartChatting;

    private Handler downloadHandler = new Handler(Looper.getMainLooper());
    private int progressStatus = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);

        // Check if user has already completed onboarding
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        boolean isModelDownloaded = prefs.getBoolean("isModelDownloaded", false);
        if (isModelDownloaded) {
            startMainActivity();
            return;
        }

        setContentView(R.layout.activity_onboarding);

        radioGroupModels = findViewById(R.id.radioGroupModels);
        btnDownloadModel = findViewById(R.id.btnDownloadModel);
        layoutProgress = findViewById(R.id.layoutProgress);
        txtProgressState = findViewById(R.id.txtProgressState);
        progressBarModel = findViewById(R.id.progressBarModel);
        btnStartChatting = findViewById(R.id.btnStartChatting);

        btnDownloadModel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (radioGroupModels.getCheckedRadioButtonId() == -1) {
                    Toast.makeText(OnboardingActivity.this, "Please select a model first.", Toast.LENGTH_SHORT).show();
                    return;
                }

                // Start real download
                btnDownloadModel.setEnabled(false);
                radioGroupModels.setEnabled(false);
                for(int i = 0; i < radioGroupModels.getChildCount(); i++){
                    radioGroupModels.getChildAt(i).setEnabled(false);
                }
                
                layoutProgress.setVisibility(View.VISIBLE);
                
                String url = "";
                String modelFileName = "";
                int selectedId = radioGroupModels.getCheckedRadioButtonId();
                if (selectedId == R.id.radioGemma) {
                    url = "https://storage.googleapis.com/mediapipe-models/llm_inference/gemma_2b_it/cpu/1/gemma_2b_it_cpu_int8.bin";
                    modelFileName = "gemma_2b_it_cpu_int8.bin";
                } else if (selectedId == R.id.radioPhi2) {
                    url = "https://storage.googleapis.com/mediapipe-models/llm_inference/phi_2/cpu/1/phi_2_cpu_int8.bin";
                    modelFileName = "phi_2_cpu_int8.bin";
                } else if (selectedId == R.id.radioFalcon) {
                    url = "https://storage.googleapis.com/mediapipe-models/llm_inference/falcon_1b/cpu/1/falcon_1b_cpu_int8.bin";
                    modelFileName = "falcon_1b_cpu_int8.bin";
                }

                File destFile = new File(getFilesDir(), modelFileName);
                if (destFile.exists() && destFile.length() > 0) {
                    txtProgressState.setText("Model already downloaded!");
                    progressBarModel.setProgress(100);
                    btnStartChatting.setVisibility(View.VISIBLE);
                    
                    SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
                    editor.putString("modelFilePath", destFile.getAbsolutePath());
                    editor.apply();
                    return;
                }

                ModelDownloadManager.downloadModel(url, destFile, new ModelDownloadManager.DownloadListener() {
                    @Override
                    public void onProgress(int percentage) {
                        progressBarModel.setProgress(percentage);
                        txtProgressState.setText("Downloading Model: " + percentage + "%");
                    }

                    @Override
                    public void onComplete(File file) {
                        txtProgressState.setText("Download Complete!");
                        btnStartChatting.setVisibility(View.VISIBLE);
                        
                        SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
                        editor.putString("modelFilePath", file.getAbsolutePath());
                        editor.apply();
                    }

                    @Override
                    public void onError(Exception e) {
                        txtProgressState.setText("Download Failed: " + e.getMessage());
                        btnDownloadModel.setEnabled(true);
                        radioGroupModels.setEnabled(true);
                        for(int i = 0; i < radioGroupModels.getChildCount(); i++){
                            radioGroupModels.getChildAt(i).setEnabled(true);
                        }
                    }
                });
            }
        });

        btnStartChatting.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // Save state
                SharedPreferences.Editor editor = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
                editor.putBoolean("isModelDownloaded", true);
                
                // Save the selected model name
                int selectedId = radioGroupModels.getCheckedRadioButtonId();
                if (selectedId == R.id.radioGemma) {
                    editor.putString("activeModel", "Google Gemma 2B IT");
                } else if (selectedId == R.id.radioPhi2) {
                    editor.putString("activeModel", "Microsoft Phi-2");
                } else if (selectedId == R.id.radioFalcon) {
                    editor.putString("activeModel", "TII Falcon 1B");
                }
                editor.apply();

                startMainActivity();
            }
        });
    }

    private void startMainActivity() {
        Intent intent = new Intent(this, MainActivity.class);
        startActivity(intent);
        finish();
    }
}
