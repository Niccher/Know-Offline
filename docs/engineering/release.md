# Release Process & Compatibility Matrix

## Version Compatibility Matrix

| App Version (`versionName` / `versionCode`) | Min Android SDK | Target SDK | Room DB Schema | Backup Payload Version | MediaPipe Tasks GenAI |
|---------------------------------------------|-----------------|------------|----------------|------------------------|-----------------------|
| `1.0` (`1`) — *Current WIP* | 31 (Android 12) | 34 (Android 14) | `5` (`MIGRATION_4_5`) | `1` | `0.10.35` |

## Pre-Release Checklist

1. Ensure `dev` is green (`./gradlew test` and manual smoke test on an Android 12+ device covering onboarding, download/pause/resume, multi-turn chat, image/document attachment, backup/restore, and benchmark).
2. Increment `versionCode` and `versionName` in `app/build.gradle`.
3. Verify `app/build.gradle` `release` build type keeps `BuildConfig.HF_TOKEN` blank (`""`) so no developer token is embedded in the release APK/AAB.
4. Open a Merge/Pull Request from `dev` → `master`, review the diff, and merge.
5. Tag the release commit on `master` (e.g., `git tag -a v1.0.0 -m "Release v1.0.0"`).
6. Build the release artifact locally (`./gradlew assembleRelease` or `./gradlew bundleRelease`) with your signing configuration (never commit keystores).
