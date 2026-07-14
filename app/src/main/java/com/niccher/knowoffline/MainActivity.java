package com.niccher.knowoffline;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.GravityCompat;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.navigation.NavigationView;
import com.niccher.knowoffline.adapters.ChatAdapter;
import com.niccher.knowoffline.db.AppDatabase;
import com.niccher.knowoffline.db.ChatMessageEntity;
import com.niccher.knowoffline.db.ChatSession;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {

    private AppDatabase db;
    private long currentSessionId = -1;

    private DrawerLayout drawerLayout;
    private LinearLayout layoutWelcome;
    private LinearLayout layoutImagePreview;
    private RecyclerView recyclerChat;
    private EditText inputMessage;
    private ImageButton btnSend;
    private ImageButton btnAttachImage;
    private ImageButton btnRemoveImage;
    private ImageView imgPreview;
    private TextView txtWelcomeModel;
    private com.google.android.material.button.MaterialButton btnChangeModel;

    private ChatAdapter chatAdapter;
    private List<ChatMessage> messageList;
    private final Handler streamingHandler = new Handler(Looper.getMainLooper());
    
    private String selectedImagePath = null;
    
    private final ActivityResultLauncher<PickVisualMediaRequest> pickMedia =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    saveImageToLocal(uri);
                }
            });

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

        // NavigationView
        NavigationView navView = findViewById(R.id.nav_view);
        navView.setNavigationItemSelectedListener(this);

        // Views
        layoutWelcome      = findViewById(R.id.layout_welcome);
        layoutImagePreview = findViewById(R.id.layout_image_preview);
        recyclerChat       = findViewById(R.id.recycler_chat);
        inputMessage       = findViewById(R.id.input_message);
        btnSend            = findViewById(R.id.btn_send);
        btnAttachImage     = findViewById(R.id.btn_attach_image);
        btnRemoveImage     = findViewById(R.id.btn_remove_image);
        imgPreview         = findViewById(R.id.img_preview);
        txtWelcomeModel    = findViewById(R.id.txt_welcome_model);
        btnChangeModel     = findViewById(R.id.btn_change_model);

        // Chat RecyclerView
        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList);
        LinearLayoutManager llm = new LinearLayoutManager(this);
        llm.setStackFromEnd(true);
        recyclerChat.setLayoutManager(llm);
        recyclerChat.setAdapter(chatAdapter);

        btnSend.setOnClickListener(v -> {
            String text = inputMessage.getText().toString().trim();
            if (!text.isEmpty() || selectedImagePath != null) {
                if (selectedImagePath != null && !isCurrentModelMultimodal()) {
                    Toast.makeText(this, "The active model cannot process images. Please select a Vision Language Model (VLM).", Toast.LENGTH_LONG).show();
                    return;
                }
                sendMessage(text, selectedImagePath);
                selectedImagePath = null;
                layoutImagePreview.setVisibility(View.GONE);
            }
        });
        
        btnAttachImage.setOnClickListener(v -> {
            pickMedia.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
        });
        
        btnRemoveImage.setOnClickListener(v -> {
            selectedImagePath = null;
            layoutImagePreview.setVisibility(View.GONE);
        });

        btnChangeModel.setOnClickListener(v -> showModelPickerDialog());

        // Database
        db = AppDatabase.getDatabase(this);

        handleIntent(getIntent());
    }
    
    private void saveImageToLocal(Uri uri) {
        try {
            InputStream in = getContentResolver().openInputStream(uri);
            File outDir = new File(getFilesDir(), "chat_images");
            if (!outDir.exists()) outDir.mkdirs();
            File outFile = new File(outDir, "img_" + System.currentTimeMillis() + ".jpg");
            FileOutputStream out = new FileOutputStream(outFile);
            byte[] buffer = new byte[4096];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
            in.close();
            out.flush();
            out.close();
            
            selectedImagePath = outFile.getAbsolutePath();
            layoutImagePreview.setVisibility(View.VISIBLE);
            imgPreview.setImageURI(Uri.fromFile(outFile));
        } catch (Exception e) {
            Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
        }
    }
    
    private boolean isCurrentModelMultimodal() {
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String activeModelName = prefs.getString("activeModel", null);
        if (activeModelName == null) return false;
        for (ModelInfo info : ModelInfo.all()) {
            if (info.displayName.equals(activeModelName)) {
                return info.isMultimodal;
            }
        }
        return false;
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String modelFilePath = prefs.getString("modelFilePath", "");
        String activeModel   = prefs.getString("activeModel", null);

        txtWelcomeModel.setText(activeModel != null
                ? "⚙  Active: " + activeModel
                : "⚙  No model selected — go to Models to download one");
        // Sync Change Model button label
        updateModelButtonLabel(activeModel);

        if (!modelFilePath.isEmpty()) {
            LLMInferenceManager llmMgr = LLMInferenceManager.getInstance();
            // Only initialize if the model path has changed (avoids repeated "Loading…" toasts)
            if (!modelFilePath.equals(llmMgr.getCurrentModelPath())) {
                Toast.makeText(this, "Loading model, please wait…", Toast.LENGTH_SHORT).show();
                llmMgr.initializeAsync(this, modelFilePath, new LLMInferenceManager.InitializationListener() {
                    @Override
                    public void onSuccess() {
                        Toast.makeText(MainActivity.this,
                                "✓ Model ready", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(Exception e) {
                        Toast.makeText(MainActivity.this,
                                "Failed to load model: " + e.getMessage(), Toast.LENGTH_LONG).show();
                    }
                });
            }
        }
    }

    private void updateModelButtonLabel(String activeModel) {
        if (btnChangeModel == null) return;
        if (activeModel != null) {
            // Trim long model names for the small button
            String label = activeModel.length() > 22
                    ? activeModel.substring(0, 22) + "…" : activeModel;
            btnChangeModel.setText(label);
        } else {
            btnChangeModel.setText("No model");
        }
    }

    private void showModelPickerDialog() {
        // Collect only downloaded models
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<ModelInfo> downloaded = new java.util.ArrayList<>();
        for (ModelInfo m : ModelInfo.all()) {
            java.io.File found = findDownloadedModelFile(m);
            if (found != null) {
                downloaded.add(m);
                names.add((m.isMultimodal ? "\uD83D\uDDBC\uFE0F " : "\uD83D\uDCAC ") + m.displayName);
            }
        }
        if (names.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("No Models Downloaded")
                    .setMessage("No models are downloaded yet. Go to Models in the menu to download one.")
                    .setPositiveButton("Open Models", (d, w) -> startActivity(new Intent(this, ModelsActivity.class)))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        String[] items = names.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Switch Model")
                .setItems(items, (dialog, which) -> {
                    ModelInfo selected = downloaded.get(which);
                    java.io.File file = findDownloadedModelFile(selected);
                    if (file == null) return;
                    SharedPreferences.Editor ed = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
                    ed.putString("activeModel",        selected.displayName);
                    ed.putString("modelFilePath",      file.getAbsolutePath());
                    ed.putBoolean("isModelDownloaded", true);
                    ed.apply();
                    updateModelButtonLabel(selected.displayName);
                    txtWelcomeModel.setText("⚙  Active: " + selected.displayName);
                    Toast.makeText(this, "Switching to " + selected.displayName + "…", Toast.LENGTH_SHORT).show();
                    LLMInferenceManager.getInstance().initializeAsync(this, file.getAbsolutePath(),
                            new LLMInferenceManager.InitializationListener() {
                                @Override public void onSuccess() {
                                    Toast.makeText(MainActivity.this, "✓ Model ready", Toast.LENGTH_SHORT).show();
                                }
                                @Override public void onError(Exception e) {
                                    Toast.makeText(MainActivity.this, "Load error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                            });
                })
                .setNegativeButton("Manage Models", (d, w) -> startActivity(new Intent(this, ModelsActivity.class)))
                .show();
    }

    private java.io.File findDownloadedModelFile(ModelInfo model) {
        String slug = model.hfRepoId.replace("/", "_");
        java.io.File dir = getFilesDir();
        if (dir == null || !dir.exists()) return null;
        java.io.File[] files = dir.listFiles();
        if (files == null) return null;
        for (java.io.File f : files) {
            if (f.getName().startsWith(slug) && f.length() > 0) return f;
        }
        return null;
    }

    private void handleIntent(Intent intent) {
        long sessionId = intent.getLongExtra("load_session_id", -1);
        if (sessionId != -1) {
            loadSession(sessionId);
        }
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();

        if (id == R.id.nav_new_chat) {
            startNewChat();
        } else if (id == R.id.nav_history) {
            startActivity(new Intent(this, HistoryActivity.class));
        } else if (id == R.id.nav_models) {
            startActivity(new Intent(this, ModelsActivity.class));
        } else if (id == R.id.nav_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
        } else if (id == R.id.nav_about) {
            startActivity(new Intent(this, AboutActivity.class));
        }

        drawerLayout.closeDrawer(GravityCompat.START);
        return true;
    }

    // ────────────────────── Chat session management ──────────────────────

    private void startNewChat() {
        currentSessionId = -1;
        messageList.clear();
        chatAdapter.notifyDataSetChanged();
        recyclerChat.setVisibility(View.GONE);
        layoutWelcome.setVisibility(View.VISIBLE);
    }

    private void loadSession(long sessionId) {
        currentSessionId = sessionId;
        new Thread(() -> {
            List<ChatMessageEntity> msgs = db.chatDao().getMessagesForSession(sessionId);
            runOnUiThread(() -> {
                messageList.clear();
                for (ChatMessageEntity m : msgs) {
                    ChatMessage msg = new ChatMessage(m.text, m.type, m.timestamp);
                    msg.setImagePath(m.imagePath);
                    messageList.add(msg);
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

    private void sendMessage(String userText, String imagePath) {
        if (layoutWelcome.getVisibility() == View.VISIBLE) {
            layoutWelcome.setVisibility(View.GONE);
            recyclerChat.setVisibility(View.VISIBLE);
        }

        ChatMessage userMessage = new ChatMessage(userText, ChatMessage.TYPE_USER);
        userMessage.setImagePath(imagePath);
        messageList.add(userMessage);
        chatAdapter.notifyItemInserted(messageList.size() - 1);
        recyclerChat.smoothScrollToPosition(messageList.size() - 1);
        inputMessage.setText("");
        saveMessageToDb(userMessage);
        generateLocalModelResponse(userText, imagePath);
    }

    private void saveMessageToDb(ChatMessage msg) {
        new Thread(() -> {
            if (currentSessionId == -1) {
                String title = msg.getMessage().length() > 30
                        ? msg.getMessage().substring(0, 30) + "…"
                        : msg.getMessage();
                if (title.isEmpty() && msg.getImagePath() != null) {
                    title = "Image Request";
                }
                SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
                String activeModel = prefs.getString("activeModel", "Unknown Model");
                ChatSession session = new ChatSession(title, System.currentTimeMillis(), activeModel);
                currentSessionId = db.chatDao().insertSession(session);
            }
            ChatMessageEntity entity = new ChatMessageEntity(
                    currentSessionId, msg.getMessage(), msg.getType(), msg.getTimestamp());
            entity.imagePath = msg.getImagePath();
            db.chatDao().insertMessage(entity);
        }).start();
    }

    private void generateLocalModelResponse(String userPrompt, String imagePath) {
        final ChatMessage aiMsg = new ChatMessage("Thinking…", ChatMessage.TYPE_AI);
        messageList.add(aiMsg);
        final int idx = messageList.size() - 1;
        chatAdapter.notifyItemInserted(idx);
        recyclerChat.smoothScrollToPosition(idx);

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String systemPrompt = prefs.getString("systemPrompt", "You are a helpful assistant.");
        String fullPrompt = systemPrompt + "\nUser: " + userPrompt + "\nAssistant:";

        final long startTimeMs = System.currentTimeMillis();
        
        Bitmap bitmap = null;
        if (imagePath != null) {
            bitmap = BitmapFactory.decodeFile(imagePath);
        }

        LLMInferenceManager.getInstance().generateAsync(fullPrompt, bitmap, new LLMInferenceManager.GenerateListener() {
            final StringBuilder sb = new StringBuilder();
            int tokenCount = 0;

            @Override
            public void onPartialResult(String text, boolean done) {
                runOnUiThread(() -> {
                    if (text != null && !text.isEmpty()) {
                        sb.append(text);
                        tokenCount++;
                        aiMsg.setMessage(sb.toString().trim());
                        chatAdapter.notifyItemChanged(idx);
                        recyclerChat.smoothScrollToPosition(idx);
                    }
                    if (done) {
                        // Set timestamp to COMPLETION time, not start time
                        long endTimeMs = System.currentTimeMillis();
                        long elapsedMs = endTimeMs - startTimeMs;
                        aiMsg.setTimestamp(endTimeMs);

                        // Build generation metadata string
                        float elapsedSec = elapsedMs / 1000f;
                        float tokPerSec = tokenCount > 0 && elapsedSec > 0
                                ? tokenCount / elapsedSec : 0;
                        String meta = String.format(Locale.getDefault(),
                                "⚡ %.1f s · %d tokens · %.1f tok/s",
                                elapsedSec, tokenCount, tokPerSec);
                        aiMsg.setMetadata(meta);
                        chatAdapter.notifyItemChanged(idx);

                        saveMessageToDb(aiMsg);
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                runOnUiThread(() -> {
                    aiMsg.setMessage("Error: " + e.getMessage());
                    aiMsg.setTimestamp(System.currentTimeMillis());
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