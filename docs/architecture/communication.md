# Component & Network Communication

## Communication Matrix

| From | To | Transport | Auth | Base URL / Channel | Notes |
|------|----|-----------|------|--------------------|-------|
| `ModelsActivity` / `OnboardingActivity` | `DownloadService` | Android `Intent` (`startForegroundService`) | None (unexported service) | Actions: `CMD_START`, `CMD_PAUSE`, `CMD_RESUME`, `CMD_CANCEL` | Passes `repo_id`, `model_name`, `hf_token`, `dest_dir` |
| `DownloadService` | `ModelsActivity` / `OnboardingActivity` | Greenrobot `EventBus` | None (in-process) | `DownloadProgressEvent`, `DownloadCompleteEvent`, `DownloadErrorEvent`, `DownloadCancelledEvent` | Decouples foreground service lifecycle from UI |
| `HfModelResolver` | Hugging Face Hub API | HTTPS (OkHttp3) | Optional `Bearer <hf_token>` | `https://huggingface.co/api/models/{repoId}` | Resolves live `.task`/`.litertlm` filename from `siblings` |
| `HfModelResolver` | Hugging Face CDN | HTTPS + `Range` header | Optional `Bearer <hf_token>` | `https://huggingface.co/{repoId}/resolve/main/{file}` | `HEAD` for content length; `GET` 200/206/416 resumable stream |
| `SettingsActivity` | Hugging Face Auth API | HTTPS (OkHttp3) | `Bearer <hf_token>` | `https://huggingface.co/api/whoami-v2` | Validates user-entered or stored token on demand |
| `MainActivity` / `BenchmarkActivity` | `LLMInferenceManager` | In-process Java singleton + `ExecutorService` + `Handler` | None | `initializeAsync`, `generateAsync`, `generateBenchmarkAsync`, `releaseModel` | Native work runs on single-thread executor; callbacks post to main Looper |
| `HistoryActivity` | `BackupRestoreManager` | Android SAF (`ACTION_CREATE_DOCUMENT` / `ACTION_OPEN_DOCUMENT`) | OS URI grant | `ContentResolver` stream | Atomic JSON export/import |

## Resumable Model Download Flow

```mermaid
sequenceDiagram
  autonumber
  participant UI as ModelsActivity
  participant Svc as DownloadService
  participant Res as HfModelResolver
  participant HF as Hugging Face Hub

  UI->>Svc: Intent(CMD_START, repoId, hfToken, destDir)
  Svc->>Svc: Track repoId in resolvingRepos & startForeground()
  Svc->>Res: resolve(ModelInfo)
  Res->>HF: GET /api/models/{repoId} (optional Bearer)
  HF-->>Res: JSON siblings[]
  Res->>HF: HEAD /resolve/main/{chosenFile}
  HF-->>Res: Content-Length
  Res-->>Svc: ResolvedFile(safeFileName, downloadUrl, size)
  Svc->>Res: download(resolved, destDir, slug_fileName)
  Res->>HF: GET /resolve/main/{chosenFile} (Range: bytes=existing-)
  loop 64 KB chunks
    HF-->>Res: Stream chunk
    Res-->>Svc: onProgress(downloaded, total)
    Svc-->>UI: EventBus(DownloadProgressEvent)
  end
  Res-->>Svc: onComplete(file)
  Svc-->>UI: EventBus(DownloadCompleteEvent)
  Svc->>Svc: checkServiceStop()
```

## Offline Multi-Turn & Multimodal Inference Flow

```mermaid
sequenceDiagram
  autonumber
  participant UI as MainActivity
  participant Doc as DocumentTextExtractor
  participant LLM as LLMInferenceManager
  participant MP as MediaPipe LlmInference
  participant RP as ReasoningParser
  participant DB as Room SQLite

  opt Local Document Attached
    UI->>Doc: extract(uri, cfg.getMaxDocumentChars())
    Doc-->>UI: ExtractedDocument
    UI->>Doc: buildPromptWithDocument(doc, userText)
  end
  UI->>DB: insertMessage(USER)
  UI->>LLM: generateAsync(systemPrompt, history, prompt, optionalBitmap)
  LLM->>LLM: formatConversationPrompt() (strips prior <think>, enforces turn/char budget)
  LLM->>MP: LlmInferenceSession(temp, topK, topP, visionModality)
  opt Vision Model + Bitmap
    LLM->>MP: addImage(scaleBitmapDown(512px))
  end
  LLM->>MP: addQueryChunk(formattedQuery) & generateResponseAsync()
  loop Streaming Tokens
    MP-->>LLM: partialResult
    LLM-->>UI: onPartialResult(text, done)
    UI->>RP: parse(accumulatedText)
    RP-->>UI: ParsedResponse(thinkingText, answerText, isThinkingInProgress)
  end
  UI->>DB: insertMessage(AI + generation metadata)
```

## Error Handling Conventions

- **Hugging Face HTTP errors:** `401` reports missing/invalid token or unaccepted gated license; `403` instructs the user to accept the model's license terms on `huggingface.co/{repoId}`; `416` triggers completion check or clean retry from byte 0.
- **Inference errors:** `LLMInferenceManager` catches native/runtime exceptions on its worker thread and delivers them to `GenerateListener.onError` / `InitializationListener.onError` on the Android main thread.
- **Document extraction errors:** `DocumentTextExtractor` throws descriptive `IOException` messages for files > 10 MB, unsupported binary `.pdf` files, or empty streams.
