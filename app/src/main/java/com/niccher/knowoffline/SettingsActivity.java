package com.niccher.knowoffline;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.TextView;
import android.widget.Switch;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

import com.niccher.knowoffline.db.AppDatabase;

import java.io.File;

public class SettingsActivity extends AppCompatActivity {

    private EditText editSystemPrompt;
    private RadioGroup radioGroupTheme;
    private LinearLayout containerSettingsModels;
    private Switch switchHideMetrics;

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
                            AppDatabase.getDatabase(this).chatDao().clearAllSessions();
                            runOnUiThread(() -> {
                                Toast.makeText(this, "All chat history cleared!", Toast.LENGTH_SHORT).show();
                            });
                        }).start();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        // ── Downloaded models list ──
        populateDownloadedModels(prefs);
    }

    private void populateDownloadedModels(SharedPreferences prefs) {
        containerSettingsModels.removeAllViews();
        String activeModel = prefs.getString("activeModel", null);
        ModelInfo[] all = ModelInfo.all();
        boolean anyFound = false;

        int colorPrimaryText = ThemeHelper.resolveColorAttr(this, R.attr.appTextColorPrimary);
        int colorSecondaryText = ThemeHelper.resolveColorAttr(this, R.attr.appTextColorSecondary);
        int colorSurface = ThemeHelper.resolveColorAttr(this, R.attr.appColorSurface);

        for (ModelInfo model : all) {
            // Find by slug prefix — same logic as ModelsActivity.findDownloadedFile()
            File f = findDownloadedFile(model);
            if (f == null) continue;
            anyFound = true;

            View card = LayoutInflater.from(this).inflate(
                    android.R.layout.simple_list_item_1, containerSettingsModels, false);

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
            txtMeta.setText(model.sizeLabel + badge);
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
                            if (f.delete()) {
                                // Clear prefs if this was the active model
                                if (model.displayName.equals(prefs.getString("activeModel", null))) {
                                    prefs.edit()
                                            .remove("activeModel")
                                            .remove("modelFilePath")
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
