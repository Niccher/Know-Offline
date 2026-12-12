package com.niccher.knowoffline;

import androidx.appcompat.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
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
    private volatile long currentSessionId = -1;
    private final java.util.concurrent.ExecutorService dbExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private DrawerLayout drawerLayout;
    private LinearLayout layoutWelcome;
    private LinearLayout layoutImagePreview;
    private LinearLayout layoutDocPreview;
    private RecyclerView recyclerChat;
    private EditText inputMessage;
    private ImageButton btnSend;
    private ImageButton btnAttachImage;
    private ImageButton btnAttachDoc;
    private ImageButton btnVoiceInput;
    private ImageButton btnRemoveImage;
    private ImageButton btnRemoveDoc;
    private ImageView imgPreview;
    private TextView txtDocPreview;
    private TextView txtWelcomeModel;
    private com.google.android.material.button.MaterialButton btnChangeModel;

    private ChatAdapter chatAdapter;
    private List<ChatMessage> messageList;
    
    private String selectedImagePath = null;
    private DocumentTextExtractor.ExtractedDocument attachedDocument = null;

    // Chat Queue and Stop State
    private boolean isGenerating = false;
    private final List<PendingMessage> pendingQueue = new ArrayList<>();

    // Offline Text-To-Speech engine
    private TextToSpeech tts;

    private static class PendingMessage {
        final String promptForModel;
        final String imagePath;
        PendingMessage(String promptForModel, String imagePath) {
            this.promptForModel = promptForModel;
            this.imagePath = imagePath;
        }
    }
    

    private final ActivityResultLauncher<Intent> speechResultLauncher = 
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                    ArrayList<String> matches = result.getData().getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                    if (matches != null && !matches.isEmpty()) {
                        String text = matches.get(0);
                        String current = inputMessage.getText().toString();
                        if (!current.isEmpty() && !current.endsWith(" ")) {
                            inputMessage.append(" ");
                        }
                        inputMessage.append(text);
                    }
                }
            });

    private final ActivityResultLauncher<PickVisualMediaRequest> pickMedia =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), uri -> {
                if (uri != null) {
                    saveImageToLocal(uri);
                }
            });

    private final ActivityResultLauncher<String[]> pickDocument =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) {
                    loadAttachedDocument(uri);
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
        layoutDocPreview   = findViewById(R.id.layout_doc_preview);
        recyclerChat       = findViewById(R.id.recycler_chat);
        inputMessage       = findViewById(R.id.input_message);
        btnSend            = findViewById(R.id.btn_send);
        btnAttachImage     = findViewById(R.id.btn_attach_image);
        btnAttachDoc       = findViewById(R.id.btn_attach_doc);
        btnVoiceInput      = findViewById(R.id.btn_voice_input);
        btnRemoveImage     = findViewById(R.id.btn_remove_image);
        btnRemoveDoc       = findViewById(R.id.btn_remove_doc);
        imgPreview         = findViewById(R.id.img_preview);
        txtDocPreview      = findViewById(R.id.txt_doc_preview);
        txtWelcomeModel    = findViewById(R.id.txt_welcome_model);
        btnChangeModel     = findViewById(R.id.btn_change_model);

        // Initialize Offline TTS engine
        tts = new TextToSpeech(this, status -> {
            if (status == TextToSpeech.SUCCESS) {
                if (tts != null) {
                    tts.setLanguage(Locale.US);
                }
            }
        });

        // Chat RecyclerView (Inject callbacks)
        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList, new ChatAdapter.ChatClickListener() {
            @Override
            public void onSpeakClicked(String text) {
                toggleSpeech(text);
            }

            @Override
            public void onImageClicked(String imagePath) {
                showImageModal(imagePath);
            }

            @Override
            public void onRegenerateClicked(int position) {
                regenerateAIResponse(position);
            }

            @Override
            public void onEditMessageClicked(int position) {
                editAndResendUserMessage(position);
            }
        });

        LinearLayoutManager llm = new LinearLayoutManager(this);
        llm.setStackFromEnd(true);
        recyclerChat.setLayoutManager(llm);
        recyclerChat.setAdapter(chatAdapter);

        btnSend.setOnClickListener(v -> {
            String text = inputMessage.getText().toString().trim();
            if (isGenerating && text.isEmpty() && selectedImagePath == null && attachedDocument == null) {
                // Clicked stop button (empty text when generating)
                stopGeneration();
            } else if (!text.isEmpty() || selectedImagePath != null || attachedDocument != null) {
                if (selectedImagePath != null && !isCurrentModelMultimodal()) {
                    Toast.makeText(this, "The active model cannot process images. Please select a Vision Language Model (VLM).", Toast.LENGTH_LONG).show();
                    return;
                }
                DocumentTextExtractor.ExtractedDocument docToSend = attachedDocument;
                String imgToSend = selectedImagePath;
                selectedImagePath = null;
                attachedDocument = null;
                layoutImagePreview.setVisibility(View.GONE);
                if (layoutDocPreview != null) layoutDocPreview.setVisibility(View.GONE);

                sendMessage(text, imgToSend, docToSend);
                updateSendButtonState();
            }
        });

        inputMessage.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                updateSendButtonState();
            }
            @Override public void afterTextChanged(Editable s) {}
        });
        
        btnAttachImage.setOnClickListener(v -> {
            pickMedia.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
        });

        if (btnAttachDoc != null) {
            btnAttachDoc.setOnClickListener(v -> pickDocument.launch(new String[]{
                    "text/*",
                    "application/json",
                    "application/xml",
                    "application/pdf",
                    "*/*"
            }));
        }

        if (btnRemoveDoc != null) {
            btnRemoveDoc.setOnClickListener(v -> {
                attachedDocument = null;
                if (layoutDocPreview != null) layoutDocPreview.setVisibility(View.GONE);
                updateSendButtonState();
            });
        }
        
        btnVoiceInput.setOnClickListener(v -> {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your prompt...");
            try {
                speechResultLauncher.launch(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Speech recognition not supported on this device", Toast.LENGTH_SHORT).show();
            }
        });
        
        btnRemoveImage.setOnClickListener(v -> {
            selectedImagePath = null;
            layoutImagePreview.setVisibility(View.GONE);
            updateSendButtonState();
        });

        btnChangeModel.setOnClickListener(v -> showModelPickerDialog());

        // Database
        db = AppDatabase.getDatabase(this);

        handleIntent(getIntent());
    }

    private void toggleSpeech(String text) {
        if (tts != null) {
            if (tts.isSpeaking()) {
                tts.stop();
            } else {
                tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "KnowOfflineTTS");
            }
        }
    }

    private void showImageModal(String imagePath) {
        View dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_image_modal, null);
        ImageView imgModal = dialogView.findViewById(R.id.img_modal);
        imgModal.setImageURI(Uri.fromFile(new File(imagePath)));

        AlertDialog dialog = new AlertDialog.Builder(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                .setView(dialogView)
                .create();

        dialogView.findViewById(R.id.btn_close_modal).setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    private void regenerateAIResponse(int position) {
        if (isGenerating) {
            Toast.makeText(this, "Please wait until the model finishes generating the current response", Toast.LENGTH_SHORT).show();
            return;
        }

        if (position > 0 && position < messageList.size()) {
            final long cutoffTimestamp = messageList.get(position).getTimestamp();
            final long sessionIdSnapshot = currentSessionId;

            // Remove the old AI bubble and any subsequent turns so multi-turn history stays consistent
            int removeCount = messageList.size() - position;
            messageList.subList(position, messageList.size()).clear();
            chatAdapter.notifyItemRangeRemoved(position, removeCount);

            if (sessionIdSnapshot != -1) {
                dbExecutor.execute(() -> db.chatDao().deleteMessagesFromTimestamp(sessionIdSnapshot, cutoffTimestamp));
            }

            // Re-run generation using the preceding user message
            ChatMessage userMsg = messageList.get(position - 1);
            generateLocalModelResponse(userMsg.getMessage(), userMsg.getImagePath());
        }
    }

    private void editAndResendUserMessage(int position) {
        if (isGenerating) {
            Toast.makeText(this, "Stop or wait for the current generation before editing", Toast.LENGTH_SHORT).show();
            return;
        }
        if (position < 0 || position >= messageList.size()) return;
        ChatMessage target = messageList.get(position);
        if (target.getType() != ChatMessage.TYPE_USER) return;

        final EditText editInput = new EditText(this);
        editInput.setText(target.getMessage());
        editInput.setSelection(editInput.getText().length());
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        editInput.setPadding(pad, pad, pad, pad);

        new AlertDialog.Builder(this)
                .setTitle("Edit & Resend")
                .setView(editInput)
                .setPositiveButton("Resend", (dialog, which) -> {
                    String updated = editInput.getText().toString().trim();
                    if (updated.isEmpty()) return;

                    final long cutoffTimestamp = target.getTimestamp();
                    final String originalImagePath = target.getImagePath();
                    final long sessionIdSnapshot = currentSessionId;

                    // Remove edited message and all subsequent turns from UI
                    int removeCount = messageList.size() - position;
                    if (removeCount > 0) {
                        messageList.subList(position, messageList.size()).clear();
                        chatAdapter.notifyItemRangeRemoved(position, removeCount);
                    }

                    // Delete truncated messages from Room DB before inserting the replacement
                    if (sessionIdSnapshot != -1) {
                        dbExecutor.execute(() -> db.chatDao().deleteMessagesFromTimestamp(sessionIdSnapshot, cutoffTimestamp));
                    }

                    sendMessage(updated, originalImagePath, null);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void loadAttachedDocument(Uri uri) {
        GenerationConfig cfg = GenerationConfig.load(this);
        int maxDocChars = cfg.getMaxDocumentChars();
        new Thread(() -> {
            try {
                DocumentTextExtractor.ExtractedDocument doc = DocumentTextExtractor.extract(this, uri, maxDocChars);
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    attachedDocument = doc;
                    if (layoutDocPreview != null && txtDocPreview != null) {
                        String suffix = doc.wasTruncated
                                ? " (" + doc.content.length() + " chars, truncated)"
                                : " (" + doc.content.length() + " chars)";
                        txtDocPreview.setText("📄 " + doc.fileName + suffix);
                        layoutDocPreview.setVisibility(View.VISIBLE);
                    }
                    updateSendButtonState();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, "Document error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                });
            }
        }).start();
    }

    @Override
    public boolean onCreateOptionsMenu(android.view.Menu menu) {
        getMenuInflater().inflate(R.menu.main_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        int id = item.getItemId();
        if (id == R.id.action_export) {
            exportCurrentChat();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    private void exportCurrentChat() {
        if (messageList == null || messageList.isEmpty()) {
            Toast.makeText(this, "No chat messages to export", Toast.LENGTH_SHORT).show();
            return;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("# Know Offline Chat Export\n");
        sb.append("Generated on: ").append(new java.util.Date().toString()).append("\n\n");

        for (ChatMessage msg : messageList) {
            if (msg.getType() == ChatMessage.TYPE_USER) {
                sb.append("### User:\n").append(msg.getMessage()).append("\n\n");
            } else if (msg.getType() == ChatMessage.TYPE_AI) {
                sb.append("### AI Assistant:\n").append(msg.getMessage());
                if (msg.getMetadata() != null && !msg.getMetadata().isEmpty()) {
                    sb.append("\n*").append(msg.getMetadata()).append("*\n");
                }
                sb.append("\n\n");
            }
        }

        Intent sendIntent = new Intent();
        sendIntent.setAction(Intent.ACTION_SEND);
        sendIntent.putExtra(Intent.EXTRA_TEXT, sb.toString());
        sendIntent.setType("text/markdown");

        Intent shareIntent = Intent.createChooser(sendIntent, "Export Chat Log");
        startActivity(shareIntent);
    }

    private void updateSendButtonState() {
        String text = inputMessage.getText().toString().trim();
        if (isGenerating) {
            if (text.isEmpty() && selectedImagePath == null && attachedDocument == null) {
                btnSend.setImageResource(android.R.drawable.ic_media_pause);
                btnSend.setContentDescription("Stop Generation");
            } else {
                btnSend.setImageResource(android.R.drawable.ic_menu_send);
                btnSend.setContentDescription("Send and Queue");
            }
        } else {
            btnSend.setImageResource(android.R.drawable.ic_menu_send);
            btnSend.setContentDescription("Send");
        }
    }

    private void stopGeneration() {
        LLMInferenceManager.getInstance().cancelGeneration();
        isGenerating = false;
        updateSendButtonState();

        if (!messageList.isEmpty()) {
            ChatMessage lastMsg = messageList.get(messageList.size() - 1);
            if (lastMsg.getType() == ChatMessage.TYPE_AI) {
                if ("Thinking…".equals(lastMsg.getMessage())) {
                    lastMsg.setMessage("[Generation stopped]");
                } else {
                    lastMsg.setMessage(lastMsg.getMessage() + " [Stopped]");
                }
                chatAdapter.notifyItemChanged(messageList.size() - 1);
                saveMessageToDb(lastMsg);
            }
        }
        pendingQueue.clear();
        Toast.makeText(this, "Generation stopped", Toast.LENGTH_SHORT).show();
    }

    private void processQueue() {
        if (!pendingQueue.isEmpty()) {
            PendingMessage next = pendingQueue.remove(0);
            generateLocalModelResponse(next.promptForModel, next.imagePath);
        }
    }
    
    private void saveImageToLocal(Uri uri) {
        dbExecutor.execute(() -> {
            File outDir = new File(getFilesDir(), "chat_images");
            if (!outDir.exists()) outDir.mkdirs();
            File outFile = new File(outDir, "img_" + System.currentTimeMillis() + ".jpg");

            try (InputStream in = getContentResolver().openInputStream(uri);
                 FileOutputStream out = new FileOutputStream(outFile)) {
                if (in == null) throw new java.io.IOException("Cannot open input stream for image");
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                out.flush();

                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    selectedImagePath = outFile.getAbsolutePath();
                    layoutImagePreview.setVisibility(View.VISIBLE);
                    imgPreview.setImageURI(Uri.fromFile(outFile));
                    updateSendButtonState();
                });
            } catch (Exception e) {
                if (outFile.exists()) outFile.delete();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    Toast.makeText(this, "Failed to load image", Toast.LENGTH_SHORT).show();
                });
            }
        });
    }

    static int calculateInSampleSize(int rawWidth, int rawHeight, int maxDim) {
        int inSampleSize = 1;
        if (rawWidth <= 0 || rawHeight <= 0 || maxDim <= 0) return inSampleSize;
        while ((rawWidth / (inSampleSize * 2)) >= maxDim || (rawHeight / (inSampleSize * 2)) >= maxDim) {
            inSampleSize *= 2;
        }
        return inSampleSize;
    }

    private static Bitmap decodeSampledBitmap(String imagePath, int maxDim) {
        if (imagePath == null || imagePath.isEmpty()) return null;
        File f = new File(imagePath);
        if (!f.exists() || !f.isFile()) return null;
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(imagePath, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim);
        return BitmapFactory.decodeFile(imagePath, opts);
    }
    
    private boolean isCurrentModelMultimodal() {
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String activeModelName = prefs.getString("activeModel", null);
        if (activeModelName == null) return false;
        if (prefs.contains("activeModelIsMultimodal")) {
            return prefs.getBoolean("activeModelIsMultimodal", false);
        }
        for (ModelInfo info : ModelInfo.getAll(this)) {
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
        updateModelButtonLabel(activeModel);
        updateSendButtonState();

        if (!modelFilePath.isEmpty()) {
            LLMInferenceManager llmMgr = LLMInferenceManager.getInstance();
            String promptTemplate = prefs.getString("activeModelPromptTemplate", null);
            llmMgr.setActivePromptTemplate(promptTemplate);
            GenerationConfig genCfg = GenerationConfig.load(this);
            llmMgr.setGenerationConfig(genCfg);

            if (!llmMgr.isLoadedWith(modelFilePath, isCurrentModelMultimodal(), genCfg)) {
                Toast.makeText(this, "Loading model, please wait…", Toast.LENGTH_SHORT).show();
                llmMgr.initializeAsync(this, modelFilePath, isCurrentModelMultimodal(), new LLMInferenceManager.InitializationListener() {
                    @Override
                    public void onSuccess() {
                        if (isFinishing() || isDestroyed()) return;
                        Toast.makeText(MainActivity.this,
                                "✓ Model ready", Toast.LENGTH_SHORT).show();
                    }

                    @Override
                    public void onError(Exception e) {
                        if (isFinishing() || isDestroyed()) return;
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
            String label = activeModel.length() > 22
                    ? activeModel.substring(0, 22) + "…" : activeModel;
            btnChangeModel.setText(label);
        } else {
            btnChangeModel.setText("No model");
        }
    }

    private void showModelPickerDialog() {
        java.util.List<String> names = new java.util.ArrayList<>();
        java.util.List<ModelInfo> downloaded = new java.util.ArrayList<>();
        for (ModelInfo m : ModelInfo.getAll(this)) {
            java.io.File found = findDownloadedModelFile(m);
            if (found != null) {
                downloaded.add(m);
                String tag = m.isCustom ? "📁 " : (m.isMultimodal ? "\uD83D\uDDBC\uFE0F " : "\uD83D\uDCAC ");
                names.add(tag + m.displayName);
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
                    if (isGenerating) {
                        LLMInferenceManager.getInstance().cancelGeneration();
                        isGenerating = false;
                        pendingQueue.clear();
                        updateSendButtonState();
                    }
                    SharedPreferences.Editor ed = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE).edit();
                    ed.putString("activeModel",              selected.displayName);
                    ed.putString("modelFilePath",            file.getAbsolutePath());
                    ed.putBoolean("isModelDownloaded",       true);
                    ed.putBoolean("activeModelIsMultimodal", selected.isMultimodal);
                    ed.putString("activeModelPromptTemplate", selected.promptTemplate != null ? selected.promptTemplate : "chatml");
                    ed.apply();
                    updateModelButtonLabel(selected.displayName);
                    txtWelcomeModel.setText("⚙  Active: " + selected.displayName);
                    Toast.makeText(this, "Switching to " + selected.displayName + "…", Toast.LENGTH_SHORT).show();
                    LLMInferenceManager.getInstance().setActivePromptTemplate(selected.promptTemplate);
                    LLMInferenceManager.getInstance().initializeAsync(this, file.getAbsolutePath(), selected.isMultimodal,
                            new LLMInferenceManager.InitializationListener() {
                                @Override public void onSuccess() {
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(MainActivity.this, "✓ Model ready", Toast.LENGTH_SHORT).show();
                                }
                                @Override public void onError(Exception e) {
                                    if (isFinishing() || isDestroyed()) return;
                                    Toast.makeText(MainActivity.this, "Load error: " + e.getMessage(), Toast.LENGTH_LONG).show();
                                }
                             });
                })
                .setNegativeButton("Manage Models", (d, w) -> startActivity(new Intent(this, ModelsActivity.class)))
                .show();
    }

    private java.io.File findDownloadedModelFile(ModelInfo model) {
        return ModelInfo.findDownloadedFile(getFilesDir(), model);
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
        if (isGenerating) {
            LLMInferenceManager.getInstance().cancelGeneration();
        }
        currentSessionId = -1;
        messageList.clear();
        chatAdapter.notifyDataSetChanged();
        recyclerChat.setVisibility(View.GONE);
        layoutWelcome.setVisibility(View.VISIBLE);
        selectedImagePath = null;
        attachedDocument = null;
        layoutImagePreview.setVisibility(View.GONE);
        if (layoutDocPreview != null) layoutDocPreview.setVisibility(View.GONE);
        pendingQueue.clear();
        isGenerating = false;
        updateSendButtonState();
        if (tts != null && tts.isSpeaking()) {
            tts.stop();
        }
    }

    private void loadSession(long sessionId) {
        currentSessionId = sessionId;
        dbExecutor.execute(() -> {
            List<ChatMessageEntity> msgs = db.chatDao().getMessagesForSession(sessionId);
            runOnUiThread(() -> {
                if (isFinishing() || isDestroyed()) return;
                messageList.clear();
                for (ChatMessageEntity m : msgs) {
                    ChatMessage msg = new ChatMessage(m.text, m.type, m.timestamp);
                    msg.setImagePath(m.imagePath);
                    msg.setMetadata(m.metadata);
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
                pendingQueue.clear();
                isGenerating = false;
                updateSendButtonState();
                if (tts != null && tts.isSpeaking()) {
                    tts.stop();
                }
            });
        });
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

    private void sendMessage(String userText, String imagePath, DocumentTextExtractor.ExtractedDocument doc) {
        if (layoutWelcome.getVisibility() == View.VISIBLE) {
            layoutWelcome.setVisibility(View.GONE);
            recyclerChat.setVisibility(View.VISIBLE);
        }

        String displayText;
        String promptForModel;
        if (doc != null) {
            String header = "[📄 " + doc.fileName + "]";
            displayText = userText.isEmpty() ? header + "\nSummarize this document." : header + "\n\n" + userText;
            promptForModel = DocumentTextExtractor.buildPromptWithDocument(doc, userText);
        } else {
            displayText = userText;
            promptForModel = userText;
        }

        ChatMessage userMessage = new ChatMessage(displayText, ChatMessage.TYPE_USER);
        userMessage.setImagePath(imagePath);
        messageList.add(userMessage);
        chatAdapter.notifyItemInserted(messageList.size() - 1);
        recyclerChat.smoothScrollToPosition(messageList.size() - 1);
        inputMessage.setText("");
        saveMessageToDb(userMessage);

        if (isGenerating) {
            pendingQueue.add(new PendingMessage(promptForModel, imagePath));
            Toast.makeText(this, "Message queued", Toast.LENGTH_SHORT).show();
        } else {
            generateLocalModelResponse(promptForModel, imagePath);
        }
    }

    private void saveMessageToDb(ChatMessage msg) {
        dbExecutor.execute(() -> {
            synchronized (this) {
                if (currentSessionId == -1) {
                    String title = msg.getMessage().length() > 30
                            ? msg.getMessage().substring(0, 30) + "…"
                            : msg.getMessage();
                    if (title.isEmpty() && msg.getImagePath() != null) {
                        title = "Image Request";
                    } else if (title.isEmpty()) {
                        title = "New Chat";
                    }
                    SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
                    String activeModel = prefs.getString("activeModel", "Unknown Model");
                    ChatSession session = new ChatSession(title, System.currentTimeMillis(), activeModel);
                    currentSessionId = db.chatDao().insertSession(session);
                }
            }
            ChatMessageEntity entity = new ChatMessageEntity(
                    currentSessionId, msg.getMessage(), msg.getType(), msg.getTimestamp());
            entity.imagePath = msg.getImagePath();
            entity.metadata = msg.getMetadata();
            db.chatDao().insertMessage(entity);
        });
    }

    private void generateLocalModelResponse(String userPrompt, String imagePath) {
        isGenerating = true;
        updateSendButtonState();

        // Snapshot prior conversation history (excluding the just-added user turn) for multi-turn memory
        int priorCount = Math.max(0, messageList.size() - 1);
        List<ChatMessage> historySnapshot = priorCount > 0
                ? new ArrayList<>(messageList.subList(0, priorCount))
                : new ArrayList<>();

        final ChatMessage aiMsg = new ChatMessage("Thinking…", ChatMessage.TYPE_AI);
        messageList.add(aiMsg);
        final int idx = messageList.size() - 1;
        chatAdapter.notifyItemInserted(idx);
        recyclerChat.smoothScrollToPosition(idx);

        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String systemPrompt = prefs.getString("systemPrompt", "You are a helpful assistant.");
        LLMInferenceManager.getInstance().setGenerationConfig(GenerationConfig.load(this));

        final long startTimeMs = System.currentTimeMillis();

        final LLMInferenceManager.GenerateListener genListener = new LLMInferenceManager.GenerateListener() {
            final StringBuilder sb = new StringBuilder();
            int tokenCount = 0;

            @Override
            public void onPartialResult(String text, boolean done) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    int currentIdx = messageList.indexOf(aiMsg);
                    if (currentIdx == -1) return;

                    if (text != null && !text.isEmpty()) {
                        sb.append(text);
                        tokenCount++;
                        aiMsg.setMessage(sb.toString().trim());
                        chatAdapter.notifyItemChanged(currentIdx);
                        recyclerChat.smoothScrollToPosition(currentIdx);
                    }
                    if (done) {
                        long endTimeMs = System.currentTimeMillis();
                        long elapsedMs = endTimeMs - startTimeMs;
                        aiMsg.setTimestamp(endTimeMs);

                        float elapsedSec = elapsedMs / 1000f;
                        float tokPerSec = tokenCount > 0 && elapsedSec > 0
                                ? tokenCount / elapsedSec : 0;
                        String meta = String.format(Locale.getDefault(),
                                "⚡ %.1f s · %d tokens · %.1f tok/s",
                                elapsedSec, tokenCount, tokPerSec);
                        aiMsg.setMetadata(meta);
                        chatAdapter.notifyItemChanged(currentIdx);

                        saveMessageToDb(aiMsg);

                        isGenerating = false;
                        updateSendButtonState();
                        processQueue();
                    }
                });
            }

            @Override
            public void onError(Exception e) {
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    int currentIdx = messageList.indexOf(aiMsg);
                    if (currentIdx != -1) {
                        aiMsg.setMessage("Error: " + e.getMessage());
                        aiMsg.setTimestamp(System.currentTimeMillis());
                        chatAdapter.notifyItemChanged(currentIdx);
                        saveMessageToDb(aiMsg);
                    }

                    isGenerating = false;
                    updateSendButtonState();
                    processQueue();
                });
            }
        };

        if (imagePath != null) {
            dbExecutor.execute(() -> {
                Bitmap bitmap = decodeSampledBitmap(imagePath, 512);
                LLMInferenceManager.getInstance().generateAsync(systemPrompt, historySnapshot, userPrompt, bitmap, genListener);
            });
        } else {
            LLMInferenceManager.getInstance().generateAsync(systemPrompt, historySnapshot, userPrompt, null, genListener);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        dbExecutor.shutdown();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
    }
}