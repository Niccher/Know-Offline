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
    private List<ChatSession> displayedSessions;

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
                if (displayedSessions != null && position >= 0 && position < displayedSessions.size()) {
                    ChatSession session = displayedSessions.get(position);
                    deleteSession(session);
                }
            }
        };
        new ItemTouchHelper(swipeCallback).attachToRecyclerView(recyclerHistory);

        loadHistory();
    }

    private static final int REQ_BACKUP = 2001;
    private static final int REQ_RESTORE = 2002;

    private void loadHistory() {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            List<ChatSession> sessions = db.chatDao().getAllSessions();
            runOnUiThread(() -> {
                sessionList = sessions;
                displayedSessions = sessions;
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

                        @Override
                        public void onSessionLongClick(ChatSession session) {
                            showSessionActionDialog(session);
                        }
                    });
                    recyclerHistory.setAdapter(adapter);
                }
            });
        }).start();
    }

    private void filterHistory(String query) {
        if (sessionList == null) return;
        if (query == null || query.trim().isEmpty()) {
            displayedSessions = sessionList;
            if (sessionList.isEmpty()) {
                recyclerHistory.setVisibility(View.GONE);
                txtNoHistory.setVisibility(View.VISIBLE);
            } else {
                recyclerHistory.setVisibility(View.VISIBLE);
                txtNoHistory.setVisibility(View.GONE);
                ChatHistoryAdapter adapter = new ChatHistoryAdapter(sessionList, new ChatHistoryAdapter.OnSessionClickListener() {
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

                    @Override
                    public void onSessionLongClick(ChatSession session) {
                        showSessionActionDialog(session);
                    }
                });
                recyclerHistory.setAdapter(adapter);
            }
            return;
        }

        List<ChatSession> filtered = new ArrayList<>();
        String lowerQuery = query.toLowerCase().trim();
        for (ChatSession session : sessionList) {
            if ((session.title != null && session.title.toLowerCase().contains(lowerQuery)) || 
                (session.modelUsed != null && session.modelUsed.toLowerCase().contains(lowerQuery))) {
                filtered.add(session);
            }
        }
        
        displayedSessions = filtered;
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

                @Override
                public void onSessionLongClick(ChatSession session) {
                    showSessionActionDialog(session);
                }
            });
            recyclerHistory.setAdapter(adapter);
        }
    }

    private void showSessionActionDialog(ChatSession session) {
        String pinAction = session.isPinned ? "Unpin Chat" : "Pin to Top 📌";
        CharSequence[] options = new CharSequence[]{pinAction, "Rename Chat ✏️", "Delete Chat 🗑️"};

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle(session.title)
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        togglePinSession(session);
                    } else if (which == 1) {
                        showRenameDialog(session);
                    } else if (which == 2) {
                        deleteSession(session);
                    }
                })
                .show();
    }

    private void togglePinSession(ChatSession session) {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            boolean newPinState = !session.isPinned;
            db.chatDao().updateSessionPin(session.id, newPinState);
            runOnUiThread(() -> {
                Toast.makeText(HistoryActivity.this,
                        newPinState ? "Chat pinned to top" : "Chat unpinned",
                        Toast.LENGTH_SHORT).show();
                loadHistory();
            });
        }).start();
    }

    private void showRenameDialog(ChatSession session) {
        final EditText input = new EditText(this);
        input.setText(session.title);
        input.setSelection(session.title != null ? session.title.length() : 0);
        int padding = (int) (16 * getResources().getDisplayMetrics().density);
        input.setPadding(padding, padding, padding, padding);

        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Rename Chat")
                .setView(input)
                .setPositiveButton("Save", (dialog, which) -> {
                    String newTitle = input.getText().toString().trim();
                    if (!newTitle.isEmpty()) {
                        renameSession(session, newTitle);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void renameSession(ChatSession session, String newTitle) {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            db.chatDao().updateSessionTitle(session.id, newTitle);
            runOnUiThread(() -> {
                Toast.makeText(HistoryActivity.this, "Chat renamed", Toast.LENGTH_SHORT).show();
                loadHistory();
            });
        }).start();
    }

    private void deleteSession(ChatSession session) {
        new Thread(() -> {
            AppDatabase db = AppDatabase.getDatabase(this);
            List<com.niccher.knowoffline.db.ChatMessageEntity> msgs = db.chatDao().getMessagesForSession(session.id);
            db.runInTransaction(() -> {
                db.chatDao().deleteMessagesForSession(session.id);
                db.chatDao().deleteSession(session.id);
            });
            cleanupOrphanedImages(msgs);
            runOnUiThread(() -> {
                Toast.makeText(HistoryActivity.this, "Chat deleted", Toast.LENGTH_SHORT).show();
                loadHistory();
            });
        }).start();
    }

    private void cleanupOrphanedImages(List<com.niccher.knowoffline.db.ChatMessageEntity> messages) {
        if (messages == null) return;
        java.io.File imagesDir = new java.io.File(getFilesDir(), "chat_images");
        try {
            String canonicalDir = imagesDir.getCanonicalPath() + java.io.File.separator;
            for (com.niccher.knowoffline.db.ChatMessageEntity m : messages) {
                if (m.imagePath != null && !m.imagePath.isEmpty()) {
                    java.io.File img = new java.io.File(m.imagePath);
                    if (img.exists() && img.getCanonicalPath().startsWith(canonicalDir)) {
                        img.delete();
                    }
                }
            }
        } catch (Exception ignored) {}
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        getMenuInflater().inflate(R.menu.menu_history, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == android.R.id.home) {
            finish();
            return true;
        } else if (id == R.id.action_backup) {
            startBackup();
            return true;
        } else if (id == R.id.action_restore) {
            startRestore();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void startBackup() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("application/json");
        intent.putExtra(Intent.EXTRA_TITLE, "KnowOffline_Backup_" + System.currentTimeMillis() + ".knowoffline");
        startActivityForResult(intent, REQ_BACKUP);
    }

    private void startRestore() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"application/json", "application/octet-stream"});
        startActivityForResult(intent, REQ_RESTORE);
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;

        android.net.Uri uri = data.getData();
        if (requestCode == REQ_BACKUP) {
            Toast.makeText(this, "Exporting backup…", Toast.LENGTH_SHORT).show();
            BackupRestoreManager.exportDatabase(this, uri, new BackupRestoreManager.BackupCallback() {
                @Override
                public void onSuccess(int sessionCount, int messageCount) {
                    Toast.makeText(HistoryActivity.this,
                            "✓ Backup complete (" + sessionCount + " chats, " + messageCount + " messages)",
                            Toast.LENGTH_LONG).show();
                }

                @Override
                public void onError(Exception e) {
                    Toast.makeText(HistoryActivity.this,
                            "Backup failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            });
        } else if (requestCode == REQ_RESTORE) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Restore Chats")
                    .setMessage("Do you want to import chats from this backup file?")
                    .setPositiveButton("Restore", (d, w) -> {
                        Toast.makeText(this, "Restoring chats…", Toast.LENGTH_SHORT).show();
                        BackupRestoreManager.importDatabase(this, uri, new BackupRestoreManager.RestoreCallback() {
                            @Override
                            public void onSuccess(int sessionCount, int messageCount) {
                                Toast.makeText(HistoryActivity.this,
                                        "✓ Restored " + sessionCount + " chats (" + messageCount + " messages)",
                                        Toast.LENGTH_LONG).show();
                                loadHistory();
                            }

                            @Override
                            public void onError(Exception e) {
                                Toast.makeText(HistoryActivity.this,
                                        "Restore failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                            }
                        });
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }
}
