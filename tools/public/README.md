# Frahang — Persian dictionary in three scripts

<p align="center"><img src="design/logo/frahang_512.png" width="120" alt="Frahang logo"></p>

**Frahang** (فرهنگ) is an Android dictionary of the Persian language for people who read and write it in different scripts. Every word is shown at once in **Latin**, **Arabic (Persian)** and **Tajik Cyrillic** script, with English, Russian and German translations, synonyms and verses from Ferdowsi's *Shahnameh*.

The project includes the Android app, a Supabase backend with row-level security, and a desktop tool for maintaining the ~40 000-word dictionary.

![Frahang: app and dictionary manager, dark theme](docs/google-play/promo/frahang_mockup_dark.png)
![Frahang: light theme](docs/google-play/promo/frahang_mockup_light.png)

> This public copy contains the full source code, but **no backend keys** and only a **300-word sample** of the dictionary. See [Build](#build).

## Features

**Android app**
- Offline search in any script (Latin, Arabic, Cyrillic), English or Russian, over a bundled SQLite database; ranking by exact match, prefix, substring and synonyms; normalisation of diacritics, Arabic letter variants and ZWNJ.
- Word card with three scripts, translations, Iranian synonyms and separately marked Arabic loanwords, and Shahnameh verses.
- Incremental sync: the app downloads only the words changed on the server since the bundled copy (`updated_at` cursor).
- Accounts (email + code, Google sign-in via Credential Manager, hCaptcha), profile with drawn avatars, account deletion.
- Community contributions: suggest new words and corrections, report errors, small tasks, points and a daily leaderboard. All submissions are reviewed by the owner.
- On-device transliteration (Arabic script → Latin → Tajik Cyrillic) with consonant checks and loanword warnings while filling the form; drag-and-drop board to sort Iranian and non-Iranian synonyms.
- Interface in English, Russian and Persian (full right-to-left layout), dark and light "glass" theme.
- Two build flavors: `play` (with accounts) and `rustore` (fully offline, no personal data).

**Backend (Supabase / PostgreSQL)** — [`supabase/migrations`](supabase/migrations)
- Row-level security everywhere; clients only read their own rows, every write goes through `SECURITY DEFINER` functions with validation and daily limits.
- Roles kept in a separate table (users cannot edit their own role), review queue, notifications, audit log, points.
- Migrations are tested against a temporary Postgres: [`supabase/tests`](supabase/tests).

**Dictionary manager** — [`tools/dict_manager`](tools/dict_manager)
- A local web app (Python standard library + vanilla JS) to edit the dictionary: table with filters and spell checks, add/merge rows with automatic conversion between scripts, undo history, review of user contributions, and upload to Supabase with the owner's secret key (kept in the macOS Keychain, never in files).
- Overview dashboard with charts of coverage and errors.

**Data pipeline** — [`tools/transcription`](tools/transcription), [`tools/enrich`](tools/enrich)
- Scripts that converted the whole dictionary to one consistent Latin alphabet (rules: [`RULES.md`](tools/transcription/RULES.md)), validated consonants against the Arabic spelling, added Tajik and German columns and marked Arabic loanwords.

## Tech stack

Kotlin · Jetpack Compose · Material 3 · Navigation (type-safe routes) · Coroutines/Flow · SQLite · Supabase (Auth, PostgREST, Storage) · Credential Manager · hCaptcha · Haze · R8 · PostgreSQL (RLS, PL/pgSQL) · Python · JavaScript

## Project structure

```
app/                      Android app (package com.example.mypersiandictyak)
  data/                   repositories, Supabase client, local dictionary, sync, transliteration
  screens/                auth, main (search, word card, settings, profile), roles, tasks
  ui/                     theme ("glass"), shared components
supabase/migrations/      database schema, RLS policies, functions
supabase/tests/           migration tests on a temporary Postgres
tools/dict_manager/       desktop dictionary manager
tools/transcription/      transcription rules and scripts
tools/enrich/             data enrichment scripts
tools/export_dictionary.py  exports the dictionary from Supabase into app/src/main/assets
```

## Build

Requirements: Android Studio (JDK 17+), Android SDK 36.

```bash
./gradlew assemblePlayDebug        # app with the sample dictionary, offline
./gradlew testPlayDebugUnitTest    # unit tests
```

Without backend settings the app runs offline: search, word cards, favorites and settings work on the 300-word sample. To connect your own Supabase project, apply the migrations from `supabase/migrations` and copy `local.properties.example` into `local.properties` with your values.

## Data and licenses

The source code is released under the [MIT License](LICENSE).

The sample dictionary in `app/src/main/assets` includes data derived from:
- OpenRussian — CC BY-SA 4.0
- EnglishPersianWordDatabase by Amir Shokri — Apache 2.0
- shahnameh-dataset by Ali Afsahnoudeh — CC BY 4.0

These data keep their original licenses. Fonts (Inter, Vazirmatn, PT Serif) are under the SIL Open Font License 1.1.
