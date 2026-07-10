package com.niccher.knowoffline;

import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.adapters.ChatHistoryAdapter;
import com.niccher.knowoffline.db.AppDatabase;
import com.niccher.knowoffline.db.ChatSession;

import java.util.List;

public class HistoryActivity extends AppCompatActivity {

    private RecyclerView recyclerHistory;
    private TextView txtNoHistory;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_history);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Chat History");
            getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        }

        recyclerHistory = findViewById(R.id.recycler_history);
        txtNoHistory = findViewById(R.id.txt_no_history);

        recyclerHistory.setLayoutManager(new LinearLayoutManager(this));

        loadHistory();
    }

    private void loadHistory() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            List<ChatSession> sessions = db.chatDao().getAllSessions();
            runOnUiThread(() -> {
                if (sessions.isEmpty()) {
                    recyclerHistory.setVisibility(View.GONE);
                    txtNoHistory.setVisibility(View.VISIBLE);
                } else {
                    recyclerHistory.setVisibility(View.VISIBLE);
                    txtNoHistory.setVisibility(View.GONE);
                    ChatHistoryAdapter adapter = new ChatHistoryAdapter(sessions, session -> {
                        Intent intent = new Intent(HistoryActivity.this, MainActivity.class);
                        intent.putExtra("load_session_id", session.id);
                        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                        startActivity(intent);
                        finish();
                    });
                    recyclerHistory.setAdapter(adapter);
                }
            });
        }).start();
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
