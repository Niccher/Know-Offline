# Data and Storage

Know Offline uses **100% local storage** inside the Android application sandbox. There is no remote database or cloud sync server.

## Room SQLite Database (`know_offline_database`, Schema v5)

Source of truth: [AppDatabase.java](../../app/src/main/java/com/niccher/knowoffline/db/AppDatabase.java), [ChatSession.java](../../app/src/main/java/com/niccher/knowoffline/db/ChatSession.java), [ChatMessageEntity.java](../../app/src/main/java/com/niccher/knowoffline/db/ChatMessageEntity.java), [ChatDao.java](../../app/src/main/java/com/niccher/knowoffline/db/ChatDao.java).

```mermaid
erDiagram
  chat_sessions ||--o{ chat_messages : "has (ON DELETE CASCADE)"
  chat_sessions {
    INTEGER id PK "autoGenerate"
    TEXT title
    INTEGER createdAt "epoch ms"
    TEXT modelUsed
    INTEGER isPinned "NOT NULL DEFAULT 0"
  }
  chat_messages {
    INTEGER id PK "autoGenerate"
    INTEGER sessionId FK "indexed"
    TEXT text
    INTEGER type "1 = User, 2 = AI"
    INTEGER timestamp "epoch ms"
    TEXT imagePath "nullable local path"
    TEXT metadata "nullable perf stats"
  }
```

### Migrations
- **`MIGRATION_4_5`:** `ALTER TABLE chat_sessions ADD COLUMN isPinned INTEGER NOT NULL DEFAULT 0`
- Versions `1, 2, 3` fall back via `fallbackToDestructiveMigrationFrom(1, 2, 3)`; versions `4+` preserve user data across upgrades.

## SharedPreferences Files

| File Name | Owner | Auto-Backup | Purpose |
|-----------|-------|-------------|---------|
| `KnowOfflinePrefs` | `MainActivity`, `SettingsActivity`, `GenerationConfig` | Included | Active model name/path/template/multimodal flag, system prompt, theme (`Dark`, `Ocean`, `AMOLED`), `hideMetrics`, and generation parameters (`gen_temperature`, `gen_top_k`, `gen_top_p`, `gen_max_tokens`, `gen_backend`, `gen_context_turns`). |
| `KnowOfflineCustomModels` | `CustomModelManager` | Included | JSON array (`custom_models_json`) of user-sideloaded `.task`/`.litertlm` model metadata; auto-prunes entries whose files no longer exist on disk. |
| `KnowOfflineSecrets` | `TokenConfig` | **Excluded** (`backup_rules.xml` & `data_extraction_rules.xml`) | Base64-encoded AES-256-GCM ciphertext (`hf_token_aes_gcm`) and IV (`hf_token_iv`) encrypted via Android Keystore alias `KnowOfflineHfTokenKey`. |

## Internal File Storage (`context.getFilesDir()`)

- **`<repo_slug>_<filename>.task` / `.litertlm`:** Downloaded model binaries (e.g., `litert-community_Qwen2.5-0.5B-Instruct_q8.task`). Excluded from Android Auto-Backup by default.
- **Sideloaded model binaries:** Copied into internal storage and tracked by `CustomModelManager`.
- **`chat_images/`:** Scaled images attached to multimodal chat messages. When a session is deleted in `HistoryActivity` or all history is cleared in `SettingsActivity`, referenced files inside `chat_images/` are removed from disk to prevent storage leaks.

## JSON Backup & Restore Format (`BackupPayload` v1)

Managed by [BackupRestoreManager.java](../../app/src/main/java/com/niccher/knowoffline/BackupRestoreManager.java) via Android Storage Access Framework (`.knowoffline` JSON files):

```json
{
  "version": 1,
  "appName": "KnowOffline",
  "exportedAt": 1731140000000,
  "sessions": [
    {
      "title": "Example Chat",
      "createdAt": 1731140000000,
      "modelUsed": "Qwen 2.5 0.5B IT (Ungated)",
      "isPinned": true,
      "messages": [
        {
          "type": 1,
          "text": "Hello!",
          "timestamp": 1731140010000,
          "imagePath": null,
          "metadata": null
        }
      ]
    }
  ]
}
```

- Restore executes inside `db.runInTransaction(...)` for atomicity.
- Payloads with `version > CURRENT_VERSION` (`1`) are rejected safely.
- `imagePath` values are checked against local disk presence on restore; missing/foreign paths are nulled out.
