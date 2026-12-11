# ADR 0003: Android Keystore AES-256-GCM Token Storage

- **Status:** Accepted

## Context and Problem Statement

Gated Hugging Face models (such as Gemma 3n) require a personal Hugging Face read token. Embedding a developer token into release APKs risks credential theft, and storing a user's token in plaintext `SharedPreferences` risks exposure via device backups or extraction.

## Decision Drivers

- Release APKs must never contain developer credentials
- Ungated models should work with zero token configuration
- User-entered tokens must be encrypted at rest and excluded from Android Cloud Backup

## Considered Options

1. **Android Keystore AES-256-GCM encryption in a dedicated `KnowOfflineSecrets` preference file excluded from backup** (`TokenConfig.java`).
2. **Plaintext `SharedPreferences`** — insecure if backed up or extracted.
3. **Compile-time `BuildConfig` only** — impossible for end users of prebuilt APKs to supply their own token.

## Decision Outcome

Implement a 3-tier token lookup in `TokenConfig.java`:
1. User-supplied token encrypted via Android Keystore (`AES/GCM/NoPadding`, 256-bit key) in `KnowOfflineSecrets`, explicitly excluded in `backup_rules.xml` and `data_extraction_rules.xml`.
2. Debug-only `BuildConfig.HF_TOKEN` from `local.properties` (forced to `""` in `release` builds).
3. Empty string `""` for unauthenticated ungated downloads.

## Consequences

- **Positive:** Safe release builds, zero-friction onboarding for ungated models, and hardware-backed encryption for gated model tokens.
- **Negative:** If a user restores the app onto a new phone, they must re-enter their Hugging Face token in Settings (intentional security behavior).
