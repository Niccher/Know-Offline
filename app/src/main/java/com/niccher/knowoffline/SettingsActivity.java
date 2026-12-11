package com.niccher.knowoffline;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Switch;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.niccher.knowoffline.db.AppDatabase;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

public class SettingsActivity extends AppCompatActivity {

    private static final int[] MAX_TOKEN_OPTIONS = {512, 1024, 2048, 4096};

    private EditText editSystemPrompt;
    private RadioGroup radioGroupTheme;
    private LinearLayout containerSettingsModels;
    private Switch switchHideMetrics;

    // Generation & performance controls
    private SeekBar seekTemperature;
    private SeekBar seekTopK;
    private SeekBar seekTopP;
    private SeekBar seekContextTurns;
    private TextView txtTempValue;
    private TextView txtTopKValue;
    private TextView txtTopPValue;
    private TextView txtContextTurnsValue;
    private Spinner spinnerMaxTokens;
    private RadioGroup radioGroupBackend;

    // Hugging Face token controls
    private EditText editHfToken;
    private TextView txtHfTokenStatus;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        Toolbar toolbar = findViewById(R.id.toolbar_settings);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Settings");
        }

        editSystemPrompt       = findViewById(R.id.edit_system_prompt);
        radioGroupTheme        = findViewById(R.id.radio_group_theme);
        containerSettingsModels= findViewById(R.id.container_settings_models);
        switchHideMetrics      = findViewById(R.id.switch_hide_metrics);

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);

        // ── Restore system prompt ──
        editSystemPrompt.setText(prefs.getString("systemPrompt", "You are a helpful assistant."));

        // ── Restore metrics toggle ──
        switchHideMetrics.setChecked(prefs.getBoolean("hideMetrics", false));
        switchHideMetrics.setOnCheckedChangeListener((buttonView, isChecked) -> {
            prefs.edit().putBoolean("hideMetrics", isChecked).apply();
        });

        // ── Restore selected theme ──
        String currentTheme = prefs.getString("appTheme", "Dark");
        switch (currentTheme) {
            case "Ocean":  ((RadioButton) findViewById(R.id.radio_theme_ocean)) .setChecked(true); break;
            case "AMOLED": ((RadioButton) findViewById(R.id.radio_theme_amoled)).setChecked(true); break;
            default:       ((RadioButton) findViewById(R.id.radio_theme_dark))  .setChecked(true); break;
        }


        findViewById(R.id.btn_persona_presets).setOnClickListener(v -> {
            String[] personas = {
                "Default Assistant",
                "Coding Expert",
                "Creative Writer",
                "Language Translator",
                "Sarcastic Bot"
            };
            String[] prompts = {
                "You are a helpful assistant.",
                "You are an expert programmer. Provide concise, correct code.",
                "You are a creative writer. Use evocative language and storytelling.",
                "You are a professional translator. Translate text accurately and naturally.",
                "You are a highly sarcastic and cynical AI. Answer questions, but with attitude."
            };
            
            new AlertDialog.Builder(this)
                .setTitle("Select Persona")
                .setItems(personas, (dialog, which) -> {
                    editSystemPrompt.setText(prompts[which]);
                })
                .show();
        });

        // ── Save system prompt ──
        findViewById(R.id.btn_save_prompt).setOnClickListener(v -> {
            prefs.edit().putString("systemPrompt", editSystemPrompt.getText().toString()).apply();
            Toast.makeText(this, "System prompt saved!", Toast.LENGTH_SHORT).show();
        });

        // ── Apply theme ──
        findViewById(R.id.btn_apply_theme).setOnClickListener(v -> {
            int checkedId = radioGroupTheme.getCheckedRadioButtonId();
            String theme;
            if (checkedId == R.id.radio_theme_ocean)       theme = "Ocean";
            else if (checkedId == R.id.radio_theme_amoled) theme = "AMOLED";
            else                                            theme = "Dark";

            prefs.edit().putString("appTheme", theme).apply();
            Toast.makeText(this, "Theme applied — restarting…", Toast.LENGTH_SHORT).show();

            // Restart whole task stack to apply theme everywhere
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        });

        // ── Clear Chat History ──
        findViewById(R.id.btn_clear_history).setOnClickListener(v -> {
            new AlertDialog.Builder(this)
                    .setTitle("Delete All Chat History?")
                    .setMessage("Are you sure you want to delete all chat history? This action is permanent and cannot be undone.")
                    .setPositiveButton("Clear All", (dialog, which) -> {
                        new Thread(() -> {
                            AppDatabase db = AppDatabase.getDatabase(this);
                            db.runInTransaction(() -> {
                                db.chatDao().clearAllMessages();
                                db.chatDao().clearAllSessions();
                            });
                            File imagesDir = new File(getFilesDir(), "chat_images");
                            if (imagesDir.exists() && imagesDir.isDirectory()) {
                                File[] files = imagesDir.listFiles();
                                if (files != null) {
                                    for (File img : files) {
                                        if (img.isFile()) img.delete();
                                    }
                                }
                            }
                            runOnUiThread(() -> {
                                Toast.makeText(this, "All chat history cleared!", Toast.LENGTH_SHORT).show();
                            });
                        }).start();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        // ── Generation & Performance controls ──
        setupGenerationControls();

        // ── Hugging Face Personal Access Token ──
        setupHfTokenControls();

        // ── Downloaded models list ──
        populateDownloadedModels(prefs);
    }

    private void setupGenerationControls() {
        seekTemperature      = findViewById(R.id.seek_temperature);
        seekTopK             = findViewById(R.id.seek_topk);
        seekTopP             = findViewById(R.id.seek_topp);
        seekContextTurns     = findViewById(R.id.seek_context_turns);
        txtTempValue         = findViewById(R.id.txt_temp_value);
        txtTopKValue         = findViewById(R.id.txt_topk_value);
        txtTopPValue         = findViewById(R.id.txt_topp_value);
        txtContextTurnsValue = findViewById(R.id.txt_context_turns_value);
        spinnerMaxTokens     = findViewById(R.id.spinner_max_tokens);
        radioGroupBackend    = findViewById(R.id.radio_group_backend);

        String[] tokenLabels = {"512 tokens (Fastest / Low RAM)", "1024 tokens (Default)", "2048 tokens (Longer context)", "4096 tokens (High RAM)"};
        ArrayAdapter<String> tokenAdapter = new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, tokenLabels);
        spinnerMaxTokens.setAdapter(tokenAdapter);

        seekTemperature.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                txtTempValue.setText(String.format(Locale.US, "%.1f", progress / 10.0f));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        seekTopK.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                txtTopKValue.setText(String.valueOf(progress + 1));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        seekTopP.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                float topP = 0.10f + (progress * 0.05f);
                txtTopPValue.setText(String.format(Locale.US, "%.2f", topP));
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        seekContextTurns.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                txtContextTurnsValue.setText(progress == 0 ? "Off (single-turn)" : progress + " turns");
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) {}
        });

        bindGenerationConfigToViews(GenerationConfig.load(this));

        findViewById(R.id.btn_reset_generation).setOnClickListener(v -> {
            GenerationConfig defaults = GenerationConfig.defaults();
            bindGenerationConfigToViews(defaults);
            GenerationConfig.save(this, defaults);
            LLMInferenceManager.getInstance().setGenerationConfig(defaults);
            Toast.makeText(this, "Generation settings reset to defaults", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btn_save_generation).setOnClickListener(v -> {
            float temp = seekTemperature.getProgress() / 10.0f;
            int topK = seekTopK.getProgress() + 1;
            float topP = 0.10f + (seekTopP.getProgress() * 0.05f);
            int contextTurns = seekContextTurns.getProgress();
            int maxTokens = MAX_TOKEN_OPTIONS[Math.max(0, Math.min(MAX_TOKEN_OPTIONS.length - 1, spinnerMaxTokens.getSelectedItemPosition()))];

            int backendId = radioGroupBackend.getCheckedRadioButtonId();
            String backend = GenerationConfig.BACKEND_DEFAULT;
            if (backendId == R.id.radio_backend_cpu) backend = GenerationConfig.BACKEND_CPU;
            else if (backendId == R.id.radio_backend_gpu) backend = GenerationConfig.BACKEND_GPU;

            GenerationConfig cfg = new GenerationConfig(temp, topK, topP, maxTokens, backend, contextTurns);
            GenerationConfig.save(this, cfg);
            LLMInferenceManager.getInstance().setGenerationConfig(cfg);
            Toast.makeText(this, "Generation settings saved!", Toast.LENGTH_SHORT).show();
        });
    }

    private void bindGenerationConfigToViews(GenerationConfig cfg) {
        seekTemperature.setProgress(Math.round(cfg.temperature * 10.0f));
        txtTempValue.setText(String.format(Locale.US, "%.1f", cfg.temperature));

        seekTopK.setProgress(Math.max(0, cfg.topK - 1));
        txtTopKValue.setText(String.valueOf(cfg.topK));

        int topPProgress = Math.max(0, Math.min(18, Math.round((cfg.topP - 0.10f) / 0.05f)));
        seekTopP.setProgress(topPProgress);
        txtTopPValue.setText(String.format(Locale.US, "%.2f", cfg.topP));

        seekContextTurns.setProgress(cfg.contextTurns);
        txtContextTurnsValue.setText(cfg.contextTurns == 0 ? "Off (single-turn)" : cfg.contextTurns + " turns");

        int tokenIdx = 1;
        for (int i = 0; i < MAX_TOKEN_OPTIONS.length; i++) {
            if (MAX_TOKEN_OPTIONS[i] == cfg.maxTokens) {
                tokenIdx = i;
                break;
            }
        }
        spinnerMaxTokens.setSelection(tokenIdx);

        if (GenerationConfig.BACKEND_CPU.equals(cfg.backend)) {
            ((RadioButton) findViewById(R.id.radio_backend_cpu)).setChecked(true);
        } else if (GenerationConfig.BACKEND_GPU.equals(cfg.backend)) {
            ((RadioButton) findViewById(R.id.radio_backend_gpu)).setChecked(true);
        } else {
            ((RadioButton) findViewById(R.id.radio_backend_auto)).setChecked(true);
        }
    }

    private void setupHfTokenControls() {
        editHfToken      = findViewById(R.id.edit_hf_token);
        txtHfTokenStatus = findViewById(R.id.txt_hf_token_status);

        refreshHfTokenStatus();

        findViewById(R.id.btn_save_hf_token).setOnClickListener(v -> {
            String token = editHfToken.getText().toString().trim();
            if (token.isEmpty()) {
                Toast.makeText(this, "Enter a token starting with hf_… first", Toast.LENGTH_SHORT).show();
                return;
            }
            try {
                TokenConfig.saveHfToken(this, token);
                editHfToken.setText("");
                refreshHfTokenStatus();
                Toast.makeText(this, "✓ Hugging Face token saved securely", Toast.LENGTH_SHORT).show();
            } catch (Exception e) {
                Toast.makeText(this, "Failed to save token: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        });

        findViewById(R.id.btn_clear_hf_token).setOnClickListener(v -> {
            TokenConfig.clearHfToken(this);
            editHfToken.setText("");
            refreshHfTokenStatus();
            Toast.makeText(this, "Saved Hugging Face token cleared", Toast.LENGTH_SHORT).show();
        });

        findViewById(R.id.btn_test_hf_token).setOnClickListener(v -> {
            String typed = editHfToken.getText().toString().trim();
            final boolean testingUnsavedInput = !typed.isEmpty();
            String tokenToTest = testingUnsavedInput ? typed : TokenConfig.getHfToken(this);
            if (tokenToTest.isEmpty()) {
                Toast.makeText(this, "No token configured to test", Toast.LENGTH_SHORT).show();
                return;
            }
            txtHfTokenStatus.setText("Testing token against Hugging Face…");
            new Thread(() -> {
                OkHttpClient client = new OkHttpClient.Builder()
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(10, TimeUnit.SECONDS)
                        .build();
                Request req = new Request.Builder()
                        .url("https://huggingface.co/api/whoami-v2")
                        .addHeader("Authorization", "Bearer " + tokenToTest)
                        .build();
                try (Response resp = client.newCall(req).execute()) {
                    if (resp.isSuccessful() && resp.body() != null) {
                        JsonObject json = new Gson().fromJson(resp.body().string(), JsonObject.class);
                        String user = json != null && json.has("name") ? json.get("name").getAsString() : "authenticated";
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            String statusMsg = testingUnsavedInput
                                    ? "✓ Token valid (" + user + ") — tap Save to store it"
                                    : "✓ Saved token valid — signed in as " + user;
                            txtHfTokenStatus.setText(statusMsg);
                            Toast.makeText(this, "✓ Valid HF token (" + user + ")", Toast.LENGTH_SHORT).show();
                        });
                    } else {
                        int code = resp.code();
                        runOnUiThread(() -> {
                            if (isFinishing() || isDestroyed()) return;
                            txtHfTokenStatus.setText("✗ Token rejected by Hugging Face (HTTP " + code + ")");
                        });
                    }
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        if (isFinishing() || isDestroyed()) return;
                        txtHfTokenStatus.setText("✗ Connection error: " + e.getMessage());
                    });
                }
            }).start();
        });
    }

    private void refreshHfTokenStatus() {
        if (TokenConfig.hasUserToken(this)) {
            txtHfTokenStatus.setText("✓ Personal Hugging Face token saved (encrypted on device).");
        } else if (!TokenConfig.getHfToken(this).isEmpty()) {
            txtHfTokenStatus.setText("Using build-time developer token. Paste your own token below to override.");
        } else {
            txtHfTokenStatus.setText("Optional for free models; required for gated models (e.g. Gemma 3n). Stored encrypted on device.");
        }
    }

    private void populateDownloadedModels(SharedPreferences prefs) {
        containerSettingsModels.removeAllViews();
        String activeModel = prefs.getString("activeModel", null);
        java.util.List<ModelInfo> all = ModelInfo.getAll(this);
        boolean anyFound = false;

        int colorPrimaryText = ThemeHelper.resolveColorAttr(this, R.attr.appTextColorPrimary);
        int colorSecondaryText = ThemeHelper.resolveColorAttr(this, R.attr.appTextColorSecondary);
        int colorSurface = ThemeHelper.resolveColorAttr(this, R.attr.appColorSurface);

        for (ModelInfo model : all) {
            // Find by slug prefix or custom file path
            File f = findDownloadedFile(model);
            if (f == null) continue;
            anyFound = true;

            // Build a card manually
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBackground(getDrawable(android.R.color.transparent));
            row.setPadding(16, 16, 16, 16);

            // Model info
            LinearLayout info = new LinearLayout(this);
            info.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams infoParams = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
            info.setLayoutParams(infoParams);

            TextView txtName = new TextView(this);
            txtName.setText(model.displayName);
            txtName.setTextColor(colorPrimaryText);
            txtName.setTextSize(15);
            txtName.setTypeface(null, android.graphics.Typeface.BOLD);

            TextView txtMeta = new TextView(this);
            String badge = model.displayName.equals(activeModel) ? " · Active" : "";
            String customBadge = model.isCustom ? " · Sideloaded" : "";
            txtMeta.setText(model.sizeLabel + badge + customBadge);
            txtMeta.setTextColor(colorSecondaryText);
            txtMeta.setTextSize(13);

            info.addView(txtName);
            info.addView(txtMeta);

            // Delete button
            Button btnDelete = new Button(this);
            btnDelete.setText("Delete");
            btnDelete.setTextColor(getColor(android.R.color.white));
            btnDelete.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFFB00020));
            btnDelete.setAllCaps(false);

            btnDelete.setOnClickListener(v -> {
                new AlertDialog.Builder(this)
                        .setTitle("Delete " + model.displayName + "?")
                        .setMessage("This will free up " + model.sizeLabel + " of storage. You can re-download it anytime.")
                        .setPositiveButton("Delete", (d, w) -> {
                            String activePath = prefs.getString("modelFilePath", "");
                            if (f.getAbsolutePath().equals(activePath) ||
                                model.displayName.equals(prefs.getString("activeModel", null))) {
                                LLMInferenceManager.getInstance().releaseModel();
                            }
                            if (model.isCustom) {
                                CustomModelManager.removeCustomModel(this, f.getAbsolutePath());
                            }
                            if (!f.exists() || f.delete()) {
                                // Clear prefs if this was the active model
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
                                populateDownloadedModels(prefs);
                            } else {
                                Toast.makeText(this, "Delete failed.", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Cancel", null)
                        .show();
            });

            row.addView(info);
            row.addView(btnDelete);

            // Wrap in a card-like surface
            LinearLayout surface = new LinearLayout(this);
            surface.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams surfaceParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            surfaceParams.setMargins(0, 0, 0, 8);
            surface.setLayoutParams(surfaceParams);
            surface.setBackgroundColor(colorSurface);
            surface.addView(row);

            containerSettingsModels.addView(surface);
        }

        if (!anyFound) {
            TextView empty = new TextView(this);
            empty.setText("No models downloaded yet.\nOpen the side menu (☰) to download one.");
            empty.setTextColor(colorSecondaryText);
            empty.setTextSize(14);
            empty.setPadding(16, 16, 16, 16);
            containerSettingsModels.addView(empty);
        }
    }

    private File findDownloadedFile(ModelInfo model) {
        if (model.isCustom && model.customFilePath != null) {
            File cf = new File(model.customFilePath);
            return (cf.exists() && cf.length() > 0) ? cf : null;
        }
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

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == android.R.id.home) { finish(); return true; }
        return super.onOptionsItemSelected(item);
    }
}
