# Contributing Guide (Engineering)

Know Offline is an open-source **hobby project** that is **still a work in progress**. Fellow coders are encouraged to contribute features, bug fixes, model catalog additions, tests, and documentation improvements.

For the top-level contributor overview, see [../../CONTRIBUTING.md](../../CONTRIBUTING.md).

## Branching Model

- **`master`** — stable branch. Updated via Merge/Pull Request from `dev`.
- **`dev`** — primary staging/integration branch. All feature branches (`feat/...`, `fix/...`, `docs/...`) branch off `dev` and target `dev` in Pull Requests.

## Workflow

```bash
git checkout dev
git pull origin dev
git checkout -b fix/short-topic
# make changes & add tests
./gradlew test
git add -A
git commit -m "fix(downloads): describe what and why"
git push -u origin fix/short-topic
```

Then open a Pull Request targeting `dev`. Once verified on `dev`, maintainers open a Merge/Pull Request from `dev` → `master`.

## Standards

- Follow the checklist in [making-changes.md](making-changes.md).
- Keep `README.md` concise (≤ 150 lines, user/operator focused); put architectural and code details in `docs/`.
- Never add cloud telemetry, third-party analytics, or hardcoded credentials.
