# Agent Guidelines — Agent Mesh

## Project Overview
- **Platform:** Android (Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, LiteRT-LM).
- **Module:** Single app module `:app` (`com.webjected.agentmesh`), `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37`.
- **Verification commands:**
  - Debug build & unit tests: `./gradlew :app:assembleDebug :app:testDebugUnitTest`
- **Theming:** All screens, bottom sheets, and dialogs must be composed inside `AgentMeshTheme` (hosted within `AgentMeshShell` in `app/src/main/java/com/webjected/agentmesh/ui/AgentMeshApp.kt`) and use `MaterialTheme.colorScheme` / `AgentMeshTheme.extendedColors` rather than hardcoded light/dark colors.

---

## Changelog & Release Preparation Process

We maintain a disciplined, repo-backed changelog workflow so release notes are always ready across sessions without relying on chat memory.

### 1. Continuous Change Tracking (`CHANGELOG.md`)
Whenever you complete a task that introduces a **user-facing** change:
1. Update the root `CHANGELOG.md` under `## [Unreleased]` as part of the same task before finishing.
2. Place each entry under the appropriate [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) subsection:
   - `### Added` — new features or capabilities
   - `### Changed` — changes to existing behavior, UI, or defaults
   - `### Deprecated` — soon-to-be removed features
   - `### Removed` — removed features
   - `### Fixed` — bug fixes
   - `### Security` — security or privacy fixes
3. Write concise, **user-facing** bullets (describe what changed for the user, not internal class names, file paths, or refactors).
4. Do not duplicate entries: if a follow-up edit refines an already-listed `## [Unreleased]` item, update the existing bullet instead.
5. Skip `CHANGELOG.md` for purely internal refactors, test-only updates, or build/docs housekeeping that do not affect app users (unless explicitly requested).
6. Omit empty subsections under `## [Unreleased]`.

### 2. Preparing a Release
When the user asks to **prepare a release** (or asks what changed since the last release), follow this exact checklist:

1. **Audit against Git history (source-of-truth cross-check)**
   - Find the last release baseline: check the latest Git tag (`git tag --sort=-creatordate`) or, if no tag exists yet, the last commit that bumped `versionCode`/`versionName` in `app/build.gradle.kts`.
   - Inspect `git log <baseline>..HEAD --oneline` and `git status` / `git diff` to verify whether any user-facing changes were committed or modified without a matching `CHANGELOG.md` entry.
   - Surface any discrepancy so nothing is silently missed.
2. **Present the release summary & propose version**
   - Show the user the categorized list of changes to be included in the release.
   - Read current `versionCode` and `versionName` from `app/build.gradle.kts` and propose the next semantic version (`major.minor.patch`) and incremented `versionCode`.
   - Wait for confirmation before bumping versions or modifying release metadata, unless the user already specified the target version.
3. **Cut the release in files** (once confirmed)
   - Move items from `## [Unreleased]` into a new dated heading `## [X.Y.Z] - YYYY-MM-DD` (matching the release date), and leave a clean `## [Unreleased]` heading at the top of `CHANGELOG.md`.
   - Update `versionCode` and `versionName` in `app/build.gradle.kts`.
4. **Draft Play Store "What's new" notes**
   - Provide concise, user-friendly Play Store release notes derived from the release section, strictly under Google Play's **500-character limit** per locale.
   - Offer to generate localized release notes for the app's Play Store locales (`en-US`, `de-DE`, `es-419`, `fr-FR`, `hi-IN`, `id`, `it-IT`, `ja-JP`, `ko-KR`, `pt-BR`, `ru-RU`, `zh-CN` — matching `docs/store/out/`).
5. **Verify & Tag**
   - Run `:app:assembleDebug :app:testDebugUnitTest` to confirm a clean build and passing unit tests.
   - Remind the user (or run only when explicitly asked) to tag the release commit after committing, e.g.:
     ```sh
     git tag -a vX.Y.Z -m "Release vX.Y.Z"
     ```
     Tagging ensures the next release audit has an exact Git baseline.
