package com.niccher.knowoffline;

import android.os.Bundle;
import android.view.MenuItem;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;

public class SettingsActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        Toolbar toolbar = findViewById(R.id.toolbar_settings);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
            getSupportActionBar().setTitle("Settings");
        }

        android.widget.EditText editSystemPrompt = findViewById(R.id.edit_system_prompt);
        android.widget.Button btnSavePrompt = findViewById(R.id.btn_save_prompt);
        
        android.content.SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String currentPrompt = prefs.getString("systemPrompt", "");
        editSystemPrompt.setText(currentPrompt);
        
        btnSavePrompt.setOnClickListener(new android.view.View.OnClickListener() {
            @Override
            public void onClick(android.view.View v) {
                String promptText = editSystemPrompt.getText().toString().trim();
                prefs.edit().putString("systemPrompt", promptText).apply();
                android.widget.Toast.makeText(SettingsActivity.this, "System prompt saved!", android.widget.Toast.LENGTH_SHORT).show();
            }
        });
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
