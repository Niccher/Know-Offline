package com.niccher.knowoffline.db;

import androidx.room.Dao;
import androidx.room.Insert;
import androidx.room.Query;

import java.util.List;

@Dao
public interface ChatDao {

    @Insert
    long insertSession(ChatSession session);

    @Insert
    void insertMessage(ChatMessageEntity message);

    @Query("SELECT * FROM chat_sessions ORDER BY isPinned DESC, createdAt DESC")
    List<ChatSession> getAllSessions();

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    List<ChatMessageEntity> getMessagesForSession(long sessionId);

    @Query("SELECT * FROM chat_messages ORDER BY timestamp ASC")
    List<ChatMessageEntity> getAllMessages();

    @Query("UPDATE chat_sessions SET isPinned = :isPinned WHERE id = :sessionId")
    void updateSessionPin(long sessionId, boolean isPinned);

    @Query("UPDATE chat_sessions SET title = :newTitle WHERE id = :sessionId")
    void updateSessionTitle(long sessionId, String newTitle);

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    void deleteSession(long sessionId);

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    void deleteMessagesForSession(long sessionId);

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId AND timestamp >= :fromTimestamp")
    void deleteMessagesFromTimestamp(long sessionId, long fromTimestamp);

    @Query("DELETE FROM chat_sessions")
    void clearAllSessions();

    @Query("DELETE FROM chat_messages")
    void clearAllMessages();
}

