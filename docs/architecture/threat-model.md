# Threat Model (STRIDE)

Know Offline processes sensitive user prompts and local documents entirely on-device. The primary attack surfaces are: (1) HTTPS model downloads from Hugging Face, (2) local storage of user HF tokens and chat history, and (3) untrusted user-imported files (backup JSON, custom models, text documents).

## STRIDE Analysis

| Category | Threat Vector | Risk | Mitigation in Code |
|----------|---------------|------|--------------------|
| **Spoofing** | Impersonating Hugging Face Hub or injecting a MITM proxy on untrusted Wi-Fi | Medium | `android:usesCleartextTraffic="false"` in `AndroidManifest.xml` enforces HTTPS-only connections via Android's default network security config and OkHttp3 TLS verification. |
| **Tampering** | Path traversal via malicious remote filenames returned by Hugging Face API (`../../etc/...`) | High | `HfModelResolver.resolve()` strips directory segments via `new File(chosen).getName().replaceAll("[^a-zA-Z0-9._-]", "_")`, and `DownloadTask.runDownload()` verifies `outFile.getCanonicalPath().startsWith(destDir.getCanonicalPath() + File.separator)`. |
| **Tampering** | Malicious or foreign `imagePath` injected into an imported `.knowoffline` backup JSON | Medium | `BackupRestoreManager.importDatabase()` validates file existence before binding `imagePath`, and `HistoryActivity.cleanupOrphanedImages()` enforces canonical path containment inside `filesDir/chat_images/` before deleting files. |
| **Repudiation** | N/A (single-user local app with no multi-user audit log requirement) | Low | Local timestamps are recorded on all sessions and messages in Room. |
| **Information Disclosure** | Leakage of developer or user Hugging Face tokens via APK reverse-engineering or Android Cloud Backup | High | 1. `app/build.gradle` sets `BuildConfig.HF_TOKEN = ""` in `release` builds.<br>2. User tokens are encrypted at rest with **Android Keystore AES-256-GCM** (`TokenConfig.java`) in `KnowOfflineSecrets`.<br>3. `backup_rules.xml` and `data_extraction_rules.xml` explicitly exclude `KnowOfflineSecrets.xml` from cloud backup and device transfer. |
| **Information Disclosure** | Other apps reading private chats or models | Low | Room database, preferences, models, and `chat_images/` live in `MODE_PRIVATE` app-sandboxed storage. `DownloadService` and `MainActivity` are `android:exported="false"`. |
| **Denial of Service** | Memory exhaustion from huge text attachments or unbounded multi-turn prompts | Medium | `DocumentTextExtractor` rejects files > `10 MB` (`MAX_FILE_SIZE_BYTES`) and caps extracted text to `GenerationConfig.getMaxDocumentChars()`. `LLMInferenceManager` trims history to `contextTurns` and `getMaxPromptChars()`. |
| **Elevation of Privilege** | Excessive Android permissions | Low | Only `INTERNET`, `ACCESS_NETWORK_STATE`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, and `POST_NOTIFICATIONS` are declared. Voice input delegates to the OS via `RecognizerIntent` without requiring `RECORD_AUDIO`. |

## Security Checklist for Contributors

- Never commit `local.properties` or real `hf_*` tokens.
- Never log `hfToken` or raw `Authorization` headers.
- Keep `KnowOfflineSecrets.xml` excluded in both `backup_rules.xml` and `data_extraction_rules.xml`.
- Validate canonical file paths whenever writing or deleting files derived from external metadata or backup files.
