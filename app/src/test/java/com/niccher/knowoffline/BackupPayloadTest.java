package com.niccher.knowoffline;

import com.google.gson.Gson;
import com.niccher.knowoffline.db.ChatMessageEntity;
import com.niccher.knowoffline.db.ChatSession;

import org.junit.Assert;
import org.junit.Test;

public class BackupPayloadTest {

    @Test
    public void testBackupPayloadSerialization() {
        BackupRestoreManager.BackupPayload payload = new BackupRestoreManager.BackupPayload();
        payload.version = 1;
        payload.appName = "KnowOffline";

        ChatSession session = new ChatSession("Test AI Chat", 1731140000000L, "Qwen 2.5 0.5B IT");
        session.isPinned = true;

        BackupRestoreManager.BackupSession bs = new BackupRestoreManager.BackupSession(session);

        ChatMessageEntity msg1 = new ChatMessageEntity(1L, "Hello world", 1, 1731140010000L);
        ChatMessageEntity msg2 = new ChatMessageEntity(1L, "Hi there! How can I help you?", 2, 1731140020000L);
        msg2.metadata = "⚡ 0.8 s · 10 tokens · 12.5 tok/s";

        bs.messages.add(new BackupRestoreManager.BackupMessage(msg1));
        bs.messages.add(new BackupRestoreManager.BackupMessage(msg2));
        payload.sessions.add(bs);

        Gson gson = new Gson();
        String json = gson.toJson(payload);

        Assert.assertNotNull(json);
        Assert.assertTrue(json.contains("Test AI Chat"));
        Assert.assertTrue(json.contains("Hello world"));
        Assert.assertTrue(json.contains("isPinned"));

        BackupRestoreManager.BackupPayload parsed = gson.fromJson(json, BackupRestoreManager.BackupPayload.class);
        Assert.assertEquals(1, parsed.sessions.size());
        Assert.assertEquals("Test AI Chat", parsed.sessions.get(0).title);
        Assert.assertTrue(parsed.sessions.get(0).isPinned);
        Assert.assertEquals(2, parsed.sessions.get(0).messages.size());
        Assert.assertEquals("Hi there! How can I help you?", parsed.sessions.get(0).messages.get(1).text);
        Assert.assertEquals("⚡ 0.8 s · 10 tokens · 12.5 tok/s", parsed.sessions.get(0).messages.get(1).metadata);
    }

    @Test
    public void testCustomModelToModelInfoConversion() {
        CustomModelManager.CustomModel cm = new CustomModelManager.CustomModel(
                "custom_123",
                "My Sideloaded Llama",
                "llama3.task",
                "/data/user/0/com.niccher.knowoffline/files/llama3.task",
                1024L * 1024L * 850L,
                false,
                "llama3"
        );

        ModelInfo info = cm.toModelInfo();
        Assert.assertEquals("My Sideloaded Llama", info.displayName);
        Assert.assertTrue(info.isCustom);
        Assert.assertEquals("llama3", info.promptTemplate);
        Assert.assertFalse(info.isMultimodal);
        Assert.assertEquals("/data/user/0/com.niccher.knowoffline/files/llama3.task", info.customFilePath);
        Assert.assertTrue(info.sizeLabel.contains("MB"));
    }

    @Test
    public void testCorruptedOrEmptyBackupPayloadHandling() {
        Gson gson = new Gson();
        // Empty object
        BackupRestoreManager.BackupPayload empty = gson.fromJson("{}", BackupRestoreManager.BackupPayload.class);
        Assert.assertNotNull(empty);
        Assert.assertNotNull(empty.sessions);
        Assert.assertEquals(0, empty.sessions.size());

        // Malformed json should throw SyntaxException
        boolean thrown = false;
        try {
            gson.fromJson("{invalid-json", BackupRestoreManager.BackupPayload.class);
        } catch (com.google.gson.JsonSyntaxException e) {
            thrown = true;
        }
        Assert.assertTrue(thrown);
    }

    @Test
    public void testModelInfoCatalogPromptTemplates() {
        ModelInfo[] all = ModelInfo.all();
        ModelInfo gemma = null;
        ModelInfo qwen = null;
        ModelInfo phi = null;

        for (ModelInfo m : all) {
            if (m.displayName.contains("Gemma")) gemma = m;
            if (m.displayName.contains("Qwen 2.5 0.5B")) qwen = m;
            if (m.displayName.contains("Phi 4")) phi = m;
        }

        Assert.assertNotNull(gemma);
        Assert.assertEquals("gemma", gemma.promptTemplate);
        Assert.assertTrue(gemma.isMultimodal);

        Assert.assertNotNull(qwen);
        Assert.assertEquals("chatml", qwen.promptTemplate);

        Assert.assertNotNull(phi);
        Assert.assertEquals("plain", phi.promptTemplate);
    }

    @Test
    public void testPathTraversalSanitization() {
        String dangerousRemoteName = "../../etc/shadow.task";
        String safeName = new java.io.File(dangerousRemoteName).getName().replaceAll("[^a-zA-Z0-9._-]", "_");
        Assert.assertEquals("shadow.task", safeName);
        Assert.assertFalse(safeName.contains("/"));
        Assert.assertFalse(safeName.contains(".."));
    }

    @Test
    public void testBackupPayloadVersionConstraint() {
        Assert.assertEquals(1, BackupRestoreManager.CURRENT_VERSION);
        BackupRestoreManager.BackupPayload payload = new BackupRestoreManager.BackupPayload();
        Assert.assertEquals(BackupRestoreManager.CURRENT_VERSION, payload.version);
    }
}
