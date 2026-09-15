package com.niccher.knowoffline.db;

import androidx.room.Entity;
import androidx.room.PrimaryKey;
import androidx.room.ForeignKey;
import androidx.room.Index;

@Entity(
    tableName = "chat_messages",
    foreignKeys = @ForeignKey(
        entity = ChatSession.class,
        parentColumns = "id",
        childColumns = "sessionId",
        onDelete = ForeignKey.CASCADE
    ),
    indices = {@Index("sessionId")}
)
public class ChatMessageEntity {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public long sessionId;
    public String text;
    public int type; // 1 for User, 2 for AI
    public long timestamp;
    public String imagePath;
    public String metadata; // Persistent generation stats

    public ChatMessageEntity(long sessionId, String text, int type, long timestamp) {
        this.sessionId = sessionId;
        this.text = text;
        this.type = type;
        this.timestamp = timestamp;
        this.imagePath = null;
    }
}
