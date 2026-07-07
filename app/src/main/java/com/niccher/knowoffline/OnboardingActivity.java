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

                // Start simulated download
                btnDownloadModel.setEnabled(false);
                radioGroupModels.setEnabled(false);
                for(int i = 0; i < radioGroupModels.getChildCount(); i++){
                    radioGroupModels.getChildAt(i).setEnabled(false);
                }
                
                layoutProgress.setVisibility(View.VISIBLE);
                simulateDownload();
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
                    editor.putString("activeModel", "Google Gemma 2B");
                } else if (selectedId == R.id.radioLlama) {
                    editor.putString("activeModel", "Meta Llama-3 8B");
                } else if (selectedId == R.id.radioPhi) {
                    editor.putString("activeModel", "Microsoft Phi-3 Mini");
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

    private void simulateDownload() {
        progressStatus = 0;
        progressBarModel.setProgress(0);

        new Thread(new Runnable() {
            public void run() {
                while (progressStatus < 100) {
                    progressStatus += 2;
                    
                    // Update the progress bar and display the current value
                    downloadHandler.post(new Runnable() {
                        public void run() {
                            progressBarModel.setProgress(progressStatus);
                            txtProgressState.setText("Downloading Model: " + progressStatus + "%");
                        }
                    });
                    
                    try {
                        // Sleep for 50 milliseconds to simulate delay
                        Thread.sleep(50);
                    } catch (InterruptedException e) {
                        e.printStackTrace();
                    }
                }
                
                downloadHandler.post(new Runnable() {
                    public void run() {
                        txtProgressState.setText("Download Complete!");
                        btnStartChatting.setVisibility(View.VISIBLE);
                    }
                });
            }
        }).start();
    }
}
