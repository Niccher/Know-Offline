package com.niccher.knowoffline.db;

import androidx.room.Entity;
import androidx.room.PrimaryKey;

@Entity(tableName = "chat_sessions")
public class ChatSession {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public String title;
    public long createdAt;
    public String modelUsed;
    public boolean isPinned;

    public ChatSession(String title, long createdAt, String modelUsed) {
        this.title = title;
        this.createdAt = createdAt;
        this.modelUsed = modelUsed;
        this.isPinned = false;
    }
}
