package com.niccher.knowoffline;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.niccher.knowoffline.adapters.ChatAdapter;
import com.niccher.knowoffline.db.AppDatabase;
import com.niccher.knowoffline.db.ChatMessageEntity;
import com.niccher.knowoffline.db.ChatSession;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity {

    private AppDatabase db;
    private long currentSessionId = -1;

    private DrawerLayout drawerLayout;
    private LinearLayout layoutWelcome;
    private RecyclerView recyclerChat;
    private EditText inputMessage;
    private ImageButton btnSend;
    private TextView txtWelcomeModel;

    private LinearLayout containerDownloaded;
    private LinearLayout containerAvailable;
    private TextView txtNoModels;

    private ChatAdapter chatAdapter;
    private List<ChatMessage> messageList;
    private final Handler streamingHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        ThemeHelper.applyTheme(this);
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Toolbar
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Know Offline");
        }

        // DrawerLayout
        drawerLayout = findViewById(R.id.drawer_layout);
        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(
                this, drawerLayout, toolbar, R.string.nav_open, R.string.nav_close);
        drawerLayout.addDrawerListener(toggle);
        toggle.syncState();

        // Drawer containers
        containerDownloaded = findViewById(R.id.container_downloaded_models);
        containerAvailable  = findViewById(R.id.container_available_models);
        txtNoModels         = findViewById(R.id.txt_no_models);

        // Drawer footer actions
        findViewById(R.id.btn_nav_new_chat).setOnClickListener(v -> startNewChat());
        findViewById(R.id.btn_nav_settings).setOnClickListener(v -> {
            startActivity(new Intent(this, SettingsActivity.class));
            drawerLayout.closeDrawer(GravityCompat.START);
        });

        // History button in toolbar
        ImageButton btnHistory = findViewById(R.id.btn_toolbar_history);
        btnHistory.setOnClickListener(v -> {
            ChatHistoryBottomSheet sheet = new ChatHistoryBottomSheet();
            sheet.setOnSessionSelectedListener(session -> loadSession(session.id));
            sheet.show(getSupportFragmentManager(), "chat_history");
        });

        // Views
        layoutWelcome   = findViewById(R.id.layout_welcome);
        recyclerChat    = findViewById(R.id.recycler_chat);
        inputMessage    = findViewById(R.id.input_message);
        btnSend         = findViewById(R.id.btn_send);
        txtWelcomeModel = findViewById(R.id.txt_welcome_model);

        // Chat RecyclerView
        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList);
        LinearLayoutManager llm = new LinearLayoutManager(this);
        llm.setStackFromEnd(true);
        recyclerChat.setLayoutManager(llm);
        recyclerChat.setAdapter(chatAdapter);

        btnSend.setOnClickListener(v -> {
            String text = inputMessage.getText().toString().trim();
            if (!text.isEmpty()) sendMessage(text);
        });

        // Database
        db = AppDatabase.getDatabase(this);

        // Load model
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String modelFilePath = prefs.getString("modelFilePath", "");
        String activeModel   = prefs.getString("activeModel", null);

        txtWelcomeModel.setText(activeModel != null
                ? "⚙  Active: " + activeModel
                : "⚙  No model selected — open ☰ to download one");

        if (!modelFilePath.isEmpty()) {
            try {
                LLMInferenceManager.getInstance().initialize(this, modelFilePath);
            } catch (Exception e) {
                Toast.makeText(this, "Failed to load model: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
        }

        populateModelDrawer();
    }

    // ────────────────────── Drawer: populate model sections ──────────────────────

    private void populateModelDrawer() {
        containerDownloaded.removeAllViews();
        containerAvailable.removeAllViews();

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String activeModel = prefs.getString("activeModel", null);

        ModelInfo[] all = ModelInfo.all();
        boolean anyDownloaded = false;

        for (ModelInfo model : all) {
            File f = new File(getFilesDir(), model.fileName);
            if (f.exists() && f.length() > 0) {
                anyDownloaded = true;
                addDownloadedModelCard(model, activeModel);
            } else {
                addAvailableModelCard(model);
            }
        }

        txtNoModels.setVisibility(anyDownloaded ? View.GONE : View.VISIBLE);
    }

    private void addDownloadedModelCard(ModelInfo model, String activeModel) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_model_downloaded, containerDownloaded, false);

        TextView txtName   = card.findViewById(R.id.txt_model_name);
        TextView txtSize   = card.findViewById(R.id.txt_model_size);
        TextView txtBadge  = card.findViewById(R.id.txt_active_badge);
        Button   btnUse    = card.findViewById(R.id.btn_use_model);

        txtName.setText(model.displayName);
        txtSize.setText(model.sizeLabel);

        boolean isActive = model.displayName.equals(activeModel);
        txtBadge.setVisibility(isActive ? View.VISIBLE : View.GONE);
        btnUse.setEnabled(!isActive);
        btnUse.setText(isActive ? "Currently Active" : "Use This Model");

        btnUse.setOnClickListener(v -> switchToModel(model));
        containerDownloaded.addView(card);
    }

    private void addAvailableModelCard(ModelInfo model) {
        View card = LayoutInflater.from(this).inflate(R.layout.item_model_available, containerAvailable, false);

        TextView   txtName     = card.findViewById(R.id.txt_available_name);
        TextView   txtSize     = card.findViewById(R.id.txt_available_size);
        Button     btnDownload = card.findViewById(R.id.btn_download_model);
        LinearLayout layoutProg= card.findViewById(R.id.layout_download_progress);
        TextView   txtProg     = card.findViewById(R.id.txt_download_progress);
        ProgressBar progressBar= card.findViewById(R.id.progress_download);

        txtName.setText(model.displayName);
        txtSize.setText(model.sizeLabel);

        btnDownload.setOnClickListener(v -> {
            btnDownload.setEnabled(false);
            layoutProg.setVisibility(View.VISIBLE);

            File dest = new File(getFilesDir(), model.fileName);
            ModelDownloadManager.downloadModel(model.downloadUrl, dest, new ModelDownloadManager.DownloadListener() {
                @Override public void onProgress(int pct) {
                    progressBar.setProgress(pct);
                    txtProg.setText("Downloading... " + pct + "%");
                }
                @Override public void onComplete(File file) {
                    txtProg.setText("Done! ✓");
                    // Auto-switch to newly downloaded model
                    switchToModel(model);
                    // Refresh drawer
                    populateModelDrawer();
                }
                @Override public void onError(Exception e) {
                    txtProg.setText("Failed: " + e.getMessage());
                    btnDownload.setEnabled(true);
                }
            });
        });

        containerAvailable.addView(card);
    }

    private void switchToModel(ModelInfo model) {
        File f = new File(getFilesDir(), model.fileName);
        SharedPreferences.Editor ed = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
        ed.putString("activeModel",   model.displayName);
        ed.putString("modelFilePath", f.getAbsolutePath());
        ed.putBoolean("isModelDownloaded", true);
        ed.apply();

        txtWelcomeModel.setText("⚙  Active: " + model.displayName);

        try {
            LLMInferenceManager.getInstance().initialize(this, f.getAbsolutePath());
        } catch (Exception e) {
            Toast.makeText(this, "Load error: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }

        Toast.makeText(this, "Switched to " + model.displayName, Toast.LENGTH_SHORT).show();
        populateModelDrawer();   // refresh badges
        drawerLayout.closeDrawer(GravityCompat.START);
    }

    // ────────────────────── Chat session management ──────────────────────

    private void startNewChat() {
        currentSessionId = -1;
        messageList.clear();
        chatAdapter.notifyDataSetChanged();
        recyclerChat.setVisibility(View.GONE);
        layoutWelcome.setVisibility(View.VISIBLE);
        drawerLayout.closeDrawer(GravityCompat.START);
    }

    private void loadSession(long sessionId) {
        currentSessionId = sessionId;
        new Thread(() -> {
            List<ChatMessageEntity> msgs = db.chatDao().getMessagesForSession(sessionId);
            runOnUiThread(() -> {
                messageList.clear();
                for (ChatMessageEntity m : msgs) {
                    messageList.add(new ChatMessage(m.text, m.type, m.timestamp));
                }
                chatAdapter.notifyDataSetChanged();
                if (messageList.isEmpty()) {
                    layoutWelcome.setVisibility(View.VISIBLE);
                    recyclerChat.setVisibility(View.GONE);
                } else {
                    layoutWelcome.setVisibility(View.GONE);
                    recyclerChat.setVisibility(View.VISIBLE);
                    recyclerChat.scrollToPosition(messageList.size() - 1);
                }
            });
        }).start();
    }

    @Override
    public void onBackPressed() {
        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START);
        } else {
            super.onBackPressed();
        }
    }

    // ────────────────────── Messaging ──────────────────────

    private void sendMessage(String userText) {
        if (layoutWelcome.getVisibility() == View.VISIBLE) {
            layoutWelcome.setVisibility(View.GONE);
            recyclerChat.setVisibility(View.VISIBLE);
        }

        ChatMessage userMessage = new ChatMessage(userText, ChatMessage.TYPE_USER);
        messageList.add(userMessage);
        chatAdapter.notifyItemInserted(messageList.size() - 1);
        recyclerChat.smoothScrollToPosition(messageList.size() - 1);
        inputMessage.setText("");
        saveMessageToDb(userMessage);
        generateLocalModelResponse(userText);
    }

    private void saveMessageToDb(ChatMessage msg) {
        new Thread(() -> {
            if (currentSessionId == -1) {
                String title = msg.getMessage().length() > 30
                        ? msg.getMessage().substring(0, 30) + "…"
                        : msg.getMessage();
                SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
                String activeModel = prefs.getString("activeModel", "Unknown Model");
                ChatSession session = new ChatSession(title, System.currentTimeMillis(), activeModel);
                currentSessionId = db.chatDao().insertSession(session);
            }
            ChatMessageEntity entity = new ChatMessageEntity(
                    currentSessionId, msg.getMessage(), msg.getType(), msg.getTimestamp());
            db.chatDao().insertMessage(entity);
        }).start();
    }

    private void generateLocalModelResponse(String userPrompt) {
        final ChatMessage aiMsg = new ChatMessage("Thinking…", ChatMessage.TYPE_AI);
        messageList.add(aiMsg);
        final int idx = messageList.size() - 1;
        chatAdapter.notifyItemInserted(idx);
        recyclerChat.smoothScrollToPosition(idx);

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String systemPrompt = prefs.getString("systemPrompt", "You are a helpful assistant.");
        String fullPrompt = systemPrompt + "\nUser: " + userPrompt + "\nAssistant:";

        LLMInferenceManager.getInstance().generateAsync(fullPrompt, new LLMInferenceManager.GenerateListener() {
            final StringBuilder sb = new StringBuilder();

            @Override
            public void onPartialResult(String text, boolean done) {
                runOnUiThread(() -> {
                    if (text != null) {
                        sb.append(text);
                        aiMsg.setMessage(sb.toString().trim());
                        chatAdapter.notifyItemChanged(idx);
                        recyclerChat.smoothScrollToPosition(idx);
                    }
                    if (done) saveMessageToDb(aiMsg);
                });
            }

            @Override
            public void onError(Exception e) {
                runOnUiThread(() -> {
                    aiMsg.setMessage("Error: " + e.getMessage());
                    chatAdapter.notifyItemChanged(idx);
                    saveMessageToDb(aiMsg);
                });
            }
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        streamingHandler.removeCallbacksAndMessages(null);
    }
}