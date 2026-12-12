# Contributing to Know Offline

Thank you for checking out **Know Offline**! This is a privacy-first **hobby project** under active development (**work in progress**), designed with clean local-first architecture so it can scale gracefully to larger chat histories, larger on-device models, and richer multimodal workflows.

Fellow coders of all experience levels are warmly welcome to jump in—whether you want to fix a bug, add support for a new LiteRT/MediaPipe model, improve the UI, write tests, or polish documentation.

## Branching & Pull Request Workflow

This repository uses a two-branch model:

- **`master`** — stable, release-ready branch. Do not push directly to `master`.
- **`dev`** — active integration/staging branch where all ongoing work is collected before opening a Merge/Pull Request into `master`.

### How to contribute

1. **Fork or branch off `dev`:**
   ```bash
   git checkout dev
   git pull origin dev
   git checkout -b feat/your-short-description
   ```
2. **Make your changes** following the engineering guidelines in [docs/engineering/making-changes.md](docs/engineering/making-changes.md).
3. **Run unit tests** locally:
   ```bash
   ./gradlew test
   ```
4. **Commit with a clear, descriptive message** (Conventional Commits style: `feat:`, `fix:`, `docs:`, `refactor:`, `test:`).
5. **Open a Pull Request targeting `dev`.** Describe what you changed, why, and how you tested it.

## Good Areas for Contributors

- **Model catalog & prompt templates:** Adding and testing new `.task` / `.litertlm` models from `litert-community` in `ModelInfo.java`.
- **Offline document parsing:** Extending `DocumentTextExtractor.java` (e.g., optional PDF/DOCX extraction).
- **UI/UX polish:** Improving chat markdown rendering, accessibility, and Material You theming.
- **Automated testing:** Expanding JVM unit tests and instrumented Room migration tests.

## Code of Conduct & Ground Rules

- Keep everything **100% offline-first** for inference and user data—never introduce telemetry, analytics, or cloud chat relays.
- Never commit secrets (`local.properties`, personal Hugging Face tokens, or signing keystores).
- Keep documentation in `README.md` and `docs/` in sync with behavioral changes.

For full local setup and architecture details, see [docs/README.md](docs/README.md).
