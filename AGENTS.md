# Agent Guidelines — Agent Mesh

## Project Overview
- **Platform:** Android (Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, LiteRT-LM).
- **Module:** Single app module `:app` (`com.webjected.agentmesh`), `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37`.
- **Verification:** `./gradlew :app:assembleDebug :app:testDebugUnitTest`

---

## Architecture & Code Quality Rules

Follow iSAQB design principles (high cohesion, low coupling, information hiding, explicit boundaries, KISS/YAGNI) and Android/Kotlin best practices for maintainability, readability, and scalability.

### 1. Structure, Modularity & Dependencies
- **Strict dependency direction:** `ui` → `data`/`domain`; `data` must never import `ui` (place shared models/enums in `data` or a shared domain package).
- **Prevent god classes:** Do not expand oversized files (`AppViewModel`, `SettingsScreen`, `ChatSessionManager`, `DeviceBrowserController`). Extract cohesive, single-responsibility units (feature state holders, domain policies, sub-composables) for new logic.
- **Information hiding & explicit contracts:** Default to `private`/`internal`. Make illegal states unrepresentable with `sealed` hierarchies, enums, or value types instead of raw strings/booleans.
- **Pure domain boundaries:** Keep business rules, parsers, guardrails, and scheduling free of Android framework types (`Context`, `Uri`, `WebView`) for fast JVM testability.
- **Readability & YAGNI:** Prefer shallow control flow (early returns), self-documenting names, and comments that explain *why* (invariants/trade-offs), not *what*. Add abstractions only at real variation or testing seams.

### 2. Kotlin, Concurrency & Resilience
- **Immutability first:** Prefer `val`, immutable data classes, and read-only collections across state and boundaries.
- **Structured concurrency:** Inject dispatchers/scopes; never use `GlobalScope`. Keep `suspend` functions main-safe (offload DB, network, file, PDF, and LiteRT-LM work to `IO`/`Default`).
- **Explicit error handling:** Never silently swallow exceptions; always rethrow `CancellationException`. Parse persisted/untrusted payloads with `TolerantJson` and explicit defaults; enforce timeouts and bounded retries on network/MCP I/O.
- **Resource & memory discipline:** Deterministically release streams, cursors, WebViews, and LiteRT-LM sessions (`use`/`finally`), and check `DeviceMemoryMonitor` before heavy on-device inference.

### 3. Jetpack Compose & UI
- **Unidirectional Data Flow:** Pass immutable UI state down and event lambdas up. Keep reusable composables stateless; do not pass ViewModels or DAOs into leaf composables.
- **Lifecycle & recomposition hygiene:** Collect flows with `collectAsStateWithLifecycle()`, supply stable `key`s in lazy lists, avoid allocations/I/O during composition, and use `derivedStateOf` for frequently changing derived state.
- **Theming:** Compose all screens, bottom sheets, and dialogs inside `AgentMeshTheme` (hosted by `AgentMeshShell` in `app/src/main/java/com/webjected/agentmesh/ui/AgentMeshApp.kt`) using `MaterialTheme.colorScheme` / `AgentMeshTheme.extendedColors`—never hardcode light/dark colors.
- **Texts are always translated, never hardcoded:** Every text a user can see (UI, content descriptions, snackbars, dialogs, notifications, errors, default names) lives in `strings.xml` and is translated into **all** app locales in the same change; use `plurals` for counts. Read it with `stringResource`/`pluralStringResource` in composables and with `AppText` elsewhere, format dates and numbers for the current locale, and never compare or branch on a translated text. Only text read solely by the AI model, brand/protocol names, and license texts stay in English.

### 4. Persistence, Security, DI & Testing
- **Room migrations:** Always bump DB version, add an explicit `Migration`, and export schemas (`app/schemas`); never use destructive fallback in production. Map DB entities at boundaries rather than leaking them into UI components.
- **Security & privacy by design:** Store secrets exclusively in `KeyVault` (Tink)—never log tokens, API keys, or private prompts, and never store secrets in plaintext. Preserve `HttpsEnforcementInterceptor`, incognito isolation, and MCP/browser approval guardrails.
- **DI, WorkManager & R8:** Prefer constructor injection (split Hilt modules by concern as they grow). Keep `@HiltWorker` jobs idempotent with explicit constraints/backoff. Release builds run R8 (`isMinifyEnabled = true`)—keep `@Serializable` models and reflection boundaries R8-safe.
- **Testability & verification:** Add/update JVM unit tests (`:app:testDebugUnitTest`) for domain logic, parsers, state transitions, and bug fixes; inject clocks/dependencies for determinism. Always verify with `./gradlew :app:assembleDebug :app:testDebugUnitTest`.

---

## Changelog, Manual Regression Plan & Release Preparation Process

We maintain a disciplined, repo-backed changelog and manual regression workflow so release notes and QA checklists are always ready across sessions without relying on chat memory.

### 1. Continuous Change Tracking (`CHANGELOG.md` & `docs/MANUAL_REGRESSION_PLAN.md`)
Whenever you complete a task that introduces a **user-facing** change, setting, UI surface, or Room schema migration:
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
5. **Update `docs/MANUAL_REGRESSION_PLAN.md` in the same task before finishing:**
   - Add new `REG-XX` test scenarios for any new feature, workflow, guardrail, or user-visible bug fix.
   - Update existing `REG-XX` rows and header metadata (such as current Room DB version, migration chain, and Pre-Test Setup notes) whenever existing behavior, UI, or schemas change, and remove obsolete rows if a feature is removed.
6. Skip `CHANGELOG.md` and `docs/MANUAL_REGRESSION_PLAN.md` only for purely internal refactors, test-only updates, or build/docs housekeeping that do not affect app users or manual QA (unless explicitly requested).
7. Omit empty subsections under `## [Unreleased]`.

### 2. Preparing a Release
When the user asks to **prepare a release** (or asks what changed since the last release), follow this exact checklist:

1. **Audit against Git history (source-of-truth cross-check)**
   - Find the last release baseline: check the latest Git tag (`git tag --sort=-creatordate`) or, if no tag exists yet, the last commit that bumped `versionCode`/`versionName` in `app/build.gradle.kts`.
   - Inspect `git log <baseline>..HEAD --oneline` and `git status` / `git diff` to verify whether any user-facing changes were committed or modified without matching `CHANGELOG.md` and `docs/MANUAL_REGRESSION_PLAN.md` updates.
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
