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

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends AppCompatActivity implements NavigationView.OnNavigationItemSelectedListener {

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

        // Initialize Android Views
        layoutWelcome = findViewById(R.id.layout_welcome);
        recyclerChat = findViewById(R.id.recycler_chat);
        inputMessage = findViewById(R.id.input_message);
        btnSend = findViewById(R.id.btn_send);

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
            messageList.clear();
            chatAdapter.notifyDataSetChanged();
            recyclerChat.setVisibility(View.GONE);
            layoutWelcome.setVisibility(View.VISIBLE);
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
        messageList.add(new ChatMessage(userText, ChatMessage.TYPE_USER));
        chatAdapter.notifyItemInserted(messageList.size() - 1);
        recyclerChat.smoothScrollToPosition(messageList.size() - 1);

        // Clear input field box immediately
        inputMessage.setText("");

        // Simulate local LLM model thinking delay and streaming response
        simulateLocalModelResponse();
    }

    private void simulateLocalModelResponse() {
        // Create an empty AI chat bubble object that we will update word by word
        final ChatMessage aiResponsePlaceholder = new ChatMessage("Thinking...", ChatMessage.TYPE_AI);
        messageList.add(aiResponsePlaceholder);
        final int aiMessageIndex = messageList.size() - 1;
        chatAdapter.notifyItemInserted(aiMessageIndex);
        recyclerChat.smoothScrollToPosition(aiMessageIndex);

        // The mock response text array we want to type out smoothly
        final String fullResponseText = "This is a simulated token-streamed response from Know Offline. When you integrate MediaPipe or llama.cpp, you will receive individual characters or words sequentially. This architecture guarantees your UI remains completely smooth during heavy local CPU/GPU/NPU calculations.";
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