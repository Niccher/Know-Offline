# ADR 0001: On-Device LLM & Vision Inference via MediaPipe Tasks GenAI

- **Status:** Accepted

## Context and Problem Statement

Know Offline's core promise is complete user privacy: prompts, personal notes, images, and chat histories must never leave the user's phone, and the app must remain usable with zero internet connectivity.

## Decision Drivers

- 100% offline inference without requiring users to self-host a server
- Support for both text-only LLMs and vision-language models (VLMs) on Android 12+ (API 31+)
- Hardware acceleration (CPU / GPU) with a clean Java-compatible Android SDK

## Considered Options

1. **Google MediaPipe Tasks GenAI & Vision (`tasks-genai` / `tasks-vision`)** — official Android AARs supporting `.task` and `.litertlm` quantized models on CPU and GPU.
2. **Custom JNI wrapper around `llama.cpp`** — high flexibility for GGUF models, but adds NDK/CMake cross-compilation and native crash maintenance overhead.
3. **Remote self-hosted backend (FastAPI/Ollama)** — breaks the standalone offline-phone use case.

## Decision Outcome

Adopt **MediaPipe Tasks GenAI & Vision (`0.10.35`)**, wrapped behind a dedicated thread-safe singleton (`LLMInferenceManager`) running native calls on a single-thread `ExecutorService` with explicit `releaseModel()` memory cleanup.

## Consequences

- **Positive:** Zero NDK/C++ build complexity, native CPU/GPU backend selection, and built-in vision modality (`setEnableVisionModality(true)`).
- **Negative:** Model compatibility is limited to `.task` and `.litertlm` formats (rather than arbitrary GGUF files), and native memory must be explicitly released when switching models.
