# Making Changes Safely

Use this map to find the exact files to touch for common changes.

| If you want to… | Files to touch |
|-----------------|----------------|
| Add or update a built-in model | `app/src/main/java/com/niccher/knowoffline/ModelInfo.java` |
| Change prompt templates or context budgeting | `LLMInferenceManager.java`, `GenerationConfig.java`, `FeatureCapabilitiesTest.java` |
| Change `<think>` reasoning parsing | `ReasoningParser.java`, `adapters/ChatAdapter.java`, `FeatureCapabilitiesTest.java` |
| Change local document extraction | `DocumentTextExtractor.java`, `MainActivity.java`, `FeatureCapabilitiesTest.java` |
| Change model downloading or notifications | `DownloadService.java`, `HfModelResolver.java`, `events/*.java` |
| Change Room DB schema or queries | `db/AppDatabase.java`, `db/ChatSession.java`, `db/ChatMessageEntity.java`, `db/ChatDao.java` (add a Room `Migration`!) |
| Change JSON backup/restore schema | `BackupRestoreManager.java`, `BackupPayloadTest.java` |
| Change Chat UI or themes | `MainActivity.java`, `adapters/ChatAdapter.java`, `ThemeHelper.java`, `res/layout/item_chat_bubble_*.xml`, `res/values/themes.xml` |
| Change Settings or HF token handling | `SettingsActivity.java`, `TokenConfig.java`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` |
| Change device benchmarking | `BenchmarkActivity.java`, `LLMInferenceManager.java` |

## Definition of Done

Before opening a Pull Request into `dev` (or merging `dev` → `master`), verify:

- [ ] Code builds cleanly with `./gradlew assembleDebug`
- [ ] Unit tests pass (`./gradlew test`) and new logic has unit test coverage
- [ ] Any Room entity change increments `AppDatabase` version and provides a tested `Migration`
- [ ] No secrets (`hf_*` tokens, `local.properties`, keystores) or `.idea/` files are staged
- [ ] `README.md` updated if user setup/configuration changed; `docs/` updated if architecture or workflows changed
- [ ] Commit message clearly explains *what* changed and *why*
