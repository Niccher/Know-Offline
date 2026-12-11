# Database & Migrations

Know Offline uses **AndroidX Room (`2.6.1`)** backed by on-device SQLite (`know_offline_database`).

## Current Schema (Version 5)

- **`chat_sessions`** (`ChatSession.java`): `id`, `title`, `createdAt`, `modelUsed`, `isPinned`
- **`chat_messages`** (`ChatMessageEntity.java`): `id`, `sessionId` (FK → `chat_sessions.id`, `ON DELETE CASCADE`, indexed), `text`, `type` (`1` = User, `2` = AI), `timestamp`, `imagePath`, `metadata`

See the full ERD in [../architecture/data-and-storage.md](../architecture/data-and-storage.md).

## Migration Rules

1. **Never re-enable global `fallbackToDestructiveMigration()`** — users' offline chat history is local-only and cannot be recovered from a server.
2. When modifying any `@Entity`:
   - Increment `version` in `@Database(..., version = N)` in `AppDatabase.java`.
   - Define a `public static final Migration MIGRATION_X_Y = new Migration(X, Y) { ... }` constant.
   - Register it in `.addMigrations(MIGRATION_4_5, MIGRATION_X_Y)` inside `AppDatabase.getDatabase(...)`.
3. Update `BackupRestoreManager.java` (and `BackupPayloadTest.java`) if the new column should be preserved in `.knowoffline` JSON exports.
4. Keep `deleteSession` and `clearAllSessions` wrapped in `db.runInTransaction(...)` alongside `chat_images/` disk cleanup.
