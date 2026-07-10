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

    @Query("SELECT * FROM chat_sessions ORDER BY createdAt DESC")
    List<ChatSession> getAllSessions();

    @Query("SELECT * FROM chat_messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    List<ChatMessageEntity> getMessagesForSession(long sessionId);

    @Query("DELETE FROM chat_sessions WHERE id = :sessionId")
    void deleteSession(long sessionId);

    @Query("DELETE FROM chat_messages WHERE sessionId = :sessionId")
    void deleteMessagesForSession(long sessionId);

    @Query("DELETE FROM chat_sessions")
    void clearAllSessions();
}

