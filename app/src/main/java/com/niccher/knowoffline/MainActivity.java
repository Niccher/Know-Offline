package com.niccher.knowoffline;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.Toast;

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
import com.niccher.knowoffline.db.ChatSession;
import com.niccher.knowoffline.db.ChatMessageEntity;
import android.content.SharedPreferences;
import android.view.Menu;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {

    private AppDatabase db;
    private long currentSessionId = -1;

    private DrawerLayout drawerLayout;
    private LinearLayout layoutWelcome;
    private RecyclerView recyclerChat;
    private EditText inputMessage;
    private ImageButton btnSend;

    private ChatAdapter chatAdapter;
    private List<ChatMessage> messageList;
    private final Handler streamingHandler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        // Setup Toolbar
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        if (getSupportActionBar() != null) {
            getSupportActionBar().setTitle("Know Offline");
        }

        // Setup DrawerLayout & NavigationView
        drawerLayout = findViewById(R.id.drawer_layout);
        NavigationView navigationView = findViewById(R.id.nav_view);
        navigationView.setNavigationItemSelectedListener(this);

        ActionBarDrawerToggle toggle = new ActionBarDrawerToggle(this, drawerLayout, toolbar,
                R.string.nav_open, R.string.nav_close);
        drawerLayout.addDrawerListener(toggle);
        toggle.syncState();
        
        db = AppDatabase.getDatabase(this);
        loadSessionsIntoDrawer();

        // Initialize Android Views
        layoutWelcome = findViewById(R.id.layout_welcome);
        recyclerChat = findViewById(R.id.recycler_chat);
        inputMessage = findViewById(R.id.input_message);
        btnSend = findViewById(R.id.btn_send);
        android.widget.Spinner spinnerModels = findViewById(R.id.spinner_models);

        // Setup Spinner
        List<String> availableModels = new ArrayList<>();
        availableModels.add("Google Gemma 2B");
        availableModels.add("Meta Llama-3 8B");
        availableModels.add("Microsoft Phi-3 Mini");
        
        android.widget.ArrayAdapter<String> spinnerAdapter = new android.widget.ArrayAdapter<>(this, android.R.layout.simple_spinner_item, availableModels);
        spinnerAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinnerModels.setAdapter(spinnerAdapter);

        // Load active model from preferences
        android.content.SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String activeModel = prefs.getString("activeModel", "Google Gemma 2B");
        int spinnerPosition = spinnerAdapter.getPosition(activeModel);
        if (spinnerPosition >= 0) {
            spinnerModels.setSelection(spinnerPosition);
        }

        // Setup RecyclerView config
        messageList = new ArrayList<>();
        chatAdapter = new ChatAdapter(messageList);

        LinearLayoutManager layoutManager = new LinearLayoutManager(this);
        layoutManager.setStackFromEnd(true);

        recyclerChat.setLayoutManager(layoutManager);
        recyclerChat.setAdapter(chatAdapter);

        // Listen for user input execution
        btnSend.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String userText = inputMessage.getText().toString().trim();
                if (!userText.isEmpty()) {
                    sendMessage(userText);
                }
            }
        });
    }

    @Override
    public boolean onNavigationItemSelected(@NonNull MenuItem item) {
        int id = item.getItemId();

        if (id == R.id.nav_new_chat) {
            currentSessionId = -1;
            messageList.clear();
            chatAdapter.notifyDataSetChanged();
            recyclerChat.setVisibility(View.GONE);
            layoutWelcome.setVisibility(View.VISIBLE);
        } else if (item.getGroupId() == 100) {
            loadSession(id);
        } else if (id == R.id.nav_settings) {
            startActivity(new Intent(this, SettingsActivity.class));
        } else if (id == R.id.nav_theme) {
            startActivity(new Intent(this, SettingsActivity.class));
            Toast.makeText(this, "Theme settings available in Settings", Toast.LENGTH_SHORT).show();
        } else if (id == R.id.nav_about) {
            startActivity(new Intent(this, AboutActivity.class));
        }

        drawerLayout.closeDrawer(GravityCompat.START);
        return true;
    }

    private void loadSessionsIntoDrawer() {
        new Thread(() -> {
            List<ChatSession> sessions = db.chatDao().getAllSessions();
            runOnUiThread(() -> {
                NavigationView navigationView = findViewById(R.id.nav_view);
                Menu menu = navigationView.getMenu();
                menu.removeGroup(100);
                for (ChatSession session : sessions) {
                    MenuItem item = menu.add(100, (int) session.id, Menu.NONE, session.title);
                    item.setIcon(android.R.drawable.ic_menu_recent_history);
                }
            });
        }).start();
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

    private void sendMessage(String userText) {
        // Switch UI states if this is the first message typed
        if (layoutWelcome.getVisibility() == View.VISIBLE) {
            layoutWelcome.setVisibility(View.GONE);
            recyclerChat.setVisibility(View.VISIBLE);
        }

        // Add user message to UI update block
        ChatMessage userMessage = new ChatMessage(userText, ChatMessage.TYPE_USER);
        messageList.add(userMessage);
        chatAdapter.notifyItemInserted(messageList.size() - 1);
        recyclerChat.smoothScrollToPosition(messageList.size() - 1);

        // Clear input field box immediately
        inputMessage.setText("");
        
        saveMessageToDb(userMessage);

        // Simulate local LLM model thinking delay and streaming response
        simulateLocalModelResponse();
    }
    
    private void saveMessageToDb(ChatMessage msg) {
        new Thread(() -> {
            if (currentSessionId == -1) {
                String title = msg.getMessage().length() > 20 ? msg.getMessage().substring(0, 20) + "..." : msg.getMessage();
                ChatSession newSession = new ChatSession(title, System.currentTimeMillis());
                currentSessionId = db.chatDao().insertSession(newSession);
                runOnUiThread(this::loadSessionsIntoDrawer);
            }
            ChatMessageEntity entity = new ChatMessageEntity(currentSessionId, msg.getMessage(), msg.getType(), msg.getTimestamp());
            db.chatDao().insertMessage(entity);
        }).start();
    }

    private void simulateLocalModelResponse() {
        // Create an empty AI chat bubble object that we will update word by word
        final ChatMessage aiResponsePlaceholder = new ChatMessage("Thinking...", ChatMessage.TYPE_AI);
        messageList.add(aiResponsePlaceholder);
        final int aiMessageIndex = messageList.size() - 1;
        chatAdapter.notifyItemInserted(aiMessageIndex);
        recyclerChat.smoothScrollToPosition(aiMessageIndex);

        // Load active model from preferences
        SharedPreferences prefs = getSharedPreferences("KnowOfflinePrefs", MODE_PRIVATE);
        String systemPrompt = prefs.getString("systemPrompt", "You are a helpful coding assistant");

        // The mock response text array we want to type out smoothly
        final String fullResponseText = "[Prompt: " + systemPrompt + "] This is a simulated token-streamed response from Know Offline. When you integrate MediaPipe or llama.cpp, you will receive individual characters or words sequentially. This architecture guarantees your UI remains completely smooth during heavy local CPU/GPU/NPU calculations.";
        final String[] words = fullResponseText.split(" ");

        // Use a recursive Handler postDelayed runnable to chunk out words
        streamingHandler.postDelayed(new Runnable() {
            int currentWordIndex = 0;
            StringBuilder currentTextString = new StringBuilder();

            @Override
            public void run() {
                if (currentWordIndex < words.length) {
                    currentTextString.append(words[currentWordIndex]).append(" ");

                    // Update our existing object text values without re-adding lines
                    aiResponsePlaceholder.setMessage(currentTextString.toString().trim());
                    chatAdapter.notifyItemChanged(aiMessageIndex);

                    currentWordIndex++;
                    // Post next word in 120 milliseconds for a natural typing pace
                    streamingHandler.postDelayed(this, 120);
                } else {
                    saveMessageToDb(aiResponsePlaceholder);
                }
            }
        }, 800); // 800ms initial "thinking latency" simulation
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        // Prevent memory leaks if the activity is destroyed mid-stream execution
        streamingHandler.removeCallbacksAndMessages(null);
    }
}