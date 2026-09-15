package com.niccher.knowoffline;

import android.content.Intent;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;
import android.widget.EditText;
import android.text.TextWatcher;
import android.text.Editable;
import java.util.ArrayList;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.adapters.ChatHistoryAdapter;
import com.niccher.knowoffline.db.AppDatabase;
import com.niccher.knowoffline.db.ChatSession;

import java.util.List;

public class HistoryActivity extends AppCompatActivity {

    private RecyclerView recyclerHistory;
    private TextView txtNoHistory;
    private EditText editSearch;
    private List<ChatSession> sessionList;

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
        editSearch = findViewById(R.id.edit_search_history);

        editSearch.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                filterHistory(s.toString());
            }
            @Override
            public void afterTextChanged(Editable s) {}
        });

        recyclerHistory.setLayoutManager(new LinearLayoutManager(this));

        ItemTouchHelper.SimpleCallback swipeCallback = new ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT | ItemTouchHelper.RIGHT) {
            @Override
            public boolean onMove(@NonNull RecyclerView recyclerView, @NonNull RecyclerView.ViewHolder viewHolder, @NonNull RecyclerView.ViewHolder target) {
                return false;
            }

            @Override
            public void onSwiped(@NonNull RecyclerView.ViewHolder viewHolder, int direction) {
                int position = viewHolder.getAdapterPosition();
                if (sessionList != null && position >= 0 && position < sessionList.size()) {
                    ChatSession session = sessionList.get(position);
                    deleteSession(session);
                }
            }
        };
        new ItemTouchHelper(swipeCallback).attachToRecyclerView(recyclerHistory);

        loadHistory();
    }

    private void loadHistory() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            List<ChatSession> sessions = db.chatDao().getAllSessions();
            runOnUiThread(() -> {
                sessionList = sessions;
                if (sessions.isEmpty()) {
                    recyclerHistory.setVisibility(View.GONE);
                    txtNoHistory.setVisibility(View.VISIBLE);
                } else {
                    recyclerHistory.setVisibility(View.VISIBLE);
                    txtNoHistory.setVisibility(View.GONE);
                    ChatHistoryAdapter adapter = new ChatHistoryAdapter(sessions, new ChatHistoryAdapter.OnSessionClickListener() {
                        @Override
                        public void onSessionClick(ChatSession session) {
                            Intent intent = new Intent(HistoryActivity.this, MainActivity.class);
                            intent.putExtra("load_session_id", session.id);
                            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                            startActivity(intent);
                            finish();
                        }

                        @Override
                        public void onDeleteClick(ChatSession session) {
                            deleteSession(session);
                        }
                    });
                    recyclerHistory.setAdapter(adapter);
                }
            });
        }).start();
    }


    private void filterHistory(String query) {
        if (sessionList == null) return;
        List<ChatSession> filtered = new ArrayList<>();
        String lowerQuery = query.toLowerCase();
        for (ChatSession session : sessionList) {
            if (session.title.toLowerCase().contains(lowerQuery) || 
                (session.modelUsed != null && session.modelUsed.toLowerCase().contains(lowerQuery))) {
                filtered.add(session);
            }
        }
        
        if (filtered.isEmpty()) {
            recyclerHistory.setVisibility(View.GONE);
            txtNoHistory.setVisibility(View.VISIBLE);
        } else {
            recyclerHistory.setVisibility(View.VISIBLE);
            txtNoHistory.setVisibility(View.GONE);
            ChatHistoryAdapter adapter = new ChatHistoryAdapter(filtered, new ChatHistoryAdapter.OnSessionClickListener() {
                @Override
                public void onSessionClick(ChatSession session) {
                    Intent intent = new Intent(HistoryActivity.this, MainActivity.class);
                    intent.putExtra("load_session_id", session.id);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    startActivity(intent);
                    finish();
                }

                @Override
                public void onDeleteClick(ChatSession session) {
                    deleteSession(session);
                }
            });
            recyclerHistory.setAdapter(adapter);
        }
    }

    private void deleteSession(ChatSession session) {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            db.chatDao().deleteMessagesForSession(session.id);
            db.chatDao().deleteSession(session.id);
            runOnUiThread(() -> {
                Toast.makeText(HistoryActivity.this, "Chat deleted", Toast.LENGTH_SHORT).show();
                loadHistory();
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
