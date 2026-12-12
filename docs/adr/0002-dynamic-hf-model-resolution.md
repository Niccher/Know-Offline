# ADR 0002: Dynamic Hugging Face Model Resolution & Resumable Downloads

- **Status:** Accepted

## Context and Problem Statement

Pre-converted LiteRT/MediaPipe model repositories on Hugging Face frequently rename quantized filenames or rotate formats (`.task` vs `.litertlm`). Hardcoding static download URLs in the app causes silent 404 failures for users without an app update.

## Decision Drivers

- Prevent hardcoded URL rot across model updates
- Support reliable multi-gigabyte downloads on mobile networks
- Protect against path-traversal attacks from remote API filenames

## Considered Options

1. **Dynamic resolution via Hugging Face `/api/models/{repoId}` + HTTP Range streaming** (`HfModelResolver` + `DownloadService`).
2. **Hardcoded CDN URLs** — simple, but breaks whenever upstream filenames change.

## Decision Outcome

Store only `hfRepoId`, `fileNameHint`, and `preferredExtension` in `ModelInfo.all()`. At download time, `HfModelResolver` queries `https://huggingface.co/api/models/{repoId}`, selects the matching candidate, sanitizes the filename, verifies canonical path containment inside `filesDir`, and streams 64 KB chunks with HTTP `Range` resume support inside a foreground `DownloadService`.

## Consequences

- **Positive:** Resilient to upstream filename changes; users can pause/resume multi-GB downloads even across backgrounding.
- **Negative:** Requires one lightweight metadata API call (`GET /api/models/{repoId}` + `HEAD`) before starting the binary stream.
