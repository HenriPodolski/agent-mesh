# Agent Guidelines — Agent Mesh

## Project Overview
- **Platform:** Android (Kotlin, Jetpack Compose, Material 3, Hilt, Room, WorkManager, LiteRT-LM).
- **Module:** Single app module `:app` (`com.webjected.agentmesh`), `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37`.
- **Verification:** `./gradlew :app:assembleDebug :app:testDebugUnitTest` (plus `:app:lintDebug` when changing UI, resources, permissions, or manifest).

---

## Quality Bar, Language & Localization Principles

- **Aim for best-in-class quality on every change:** Every task—new feature, refinement, or bug fix—must at least maintain, and ideally elevate, **code quality, performance, security, and UX/UI**. Never stop at a bare-minimum patch that merely satisfies the immediate request.
- **UX/UI care in bug fixes:** When fixing a bug, review the entire affected user journey (states, empty/error feedback, spacing, theming, motion, accessibility). Implement any needed UX/UI improvements to the same or higher design standard as the rest of the app.
- **English for code and technical docs:** Write all code, identifiers, comments, KDocs, and internal/technical documentation (including root `CHANGELOG.md`, `docs/MANUAL_REGRESSION_PLAN.md`, and design/feature specs) in **English**, even when the user prompt is in another language (e.g., German).
- **Multilingual user-facing & store documentation:** Maintain all user-facing app strings (`strings.xml`) and store documentation—Google Play Store listings (`docs/store/`), localized screenshot copy, and localized Play Store changelogs / release notes—across **all 12 app locales** (`en-US`, `de-DE`, `es-419`, `fr-FR`, `hi-IN`, `id`, `it-IT`, `ja-JP`, `ko-KR`, `pt-BR`, `ru-RU`, `zh-CN`).
- **Context-aware localization:** Never translate app strings, store listings, or release notes mechanically word-for-word. Always inspect where and how a text is used (screen context, UI element type, character/space budget, surrounding labels, user intent) and craft natural, idiomatic phrasing in every language.

---

## Architecture & Code Quality Rules

Follow iSAQB design principles (high cohesion, low coupling, information hiding, explicit boundaries, KISS/YAGNI) and Android/Kotlin best practices for maintainability, readability, and scalability.

### 1. Structure, Modularity & Dependencies
- **Strict dependency direction:** `ui` → `data`/`domain`; `data` must never import `ui` (place shared models/enums in `data` or a shared domain package).
- **Prevent god classes:** Do not expand oversized files (`AppViewModel`, `SettingsScreen`, `ChatSessionManager`, `DeviceBrowserController`). Extract cohesive, single-responsibility units (feature state holders, domain policies, sub-composables) for new logic.
- **Information hiding & explicit contracts:** Default to `private`/`internal`. Make illegal states unrepresentable with `sealed` hierarchies, enums, or value types instead of raw strings/booleans.
- **Pure domain boundaries:** Keep business rules, parsers, guardrails, and scheduling free of Android framework types (`Context`, `Uri`, `WebView`) for fast JVM testability.
- **Readability & YAGNI:** Prefer shallow control flow (early returns), self-documenting names, and comments that explain *why* (invariants/trade-offs), not *what*. Add abstractions only at real variation or testing seams.

### 2. Kotlin, Concurrency, Performance & Resilience
- **Immutability first:** Prefer `val`, immutable data classes, and read-only collections across state and boundaries.
- **Structured concurrency & zero main-thread blocking:** Inject dispatchers/scopes; never use `GlobalScope`. Keep `suspend` functions main-safe and prevent ANRs/jank by offloading DB, network, file I/O, PDF/Markdown parsing, image decoding, and LiteRT-LM inference to `IO`/`Default`.
- **60/120fps runtime & resource discipline:** Avoid per-token or per-frame allocation churn during streaming and scrolling, downsample and bound-cache images, keep cold start and WorkManager battery overhead lean, deterministically release streams, cursors, WebViews, and LiteRT-LM sessions (`use`/`finally`), and check `DeviceMemoryMonitor` before heavy on-device inference.
- **Explicit error handling & lifecycle resilience:** Never silently swallow exceptions; always rethrow `CancellationException`. Parse persisted/untrusted payloads with `TolerantJson` and explicit defaults; enforce timeouts and bounded retries on network/MCP I/O. Handle **configuration changes, process death, offline/flaky networks, low-RAM devices, and mid-flight cancellation** cleanly without data loss or stuck states.

### 3. Jetpack Compose & Award-Grade UX/UI
- **Design craft & visual identity:** Uphold Agent Mesh's calm, editorial **Alabaster & Glacier** Material 3 design language (`AgentMeshTheme`, `AgentMeshTheme.extendedColors`, `AgentMeshShapes`, `agentMeshTypography`). Use intentional whitespace, clear typographic hierarchy, and tonal surface elevation (`surfaceContainerLow`–`Highest`) consistently—never hardcode light/dark colors or mix ad-hoc styling. Compose all screens, bottom sheets, and dialogs inside `AgentMeshTheme` (hosted by `AgentMeshShell` in `app/src/main/java/com/webjected/agentmesh/ui/AgentMeshApp.kt`).
- **Complete UI states:** Design and verify all five states on every user-facing surface—**Empty, Loading/Streaming, Content, Offline/Degraded, and Error**—using plain-language guidance and direct recovery actions (never dead-end errors or blank screens).
- **Motion, feedback & ergonomics:** Use restrained, purposeful transitions without layout jumps, immediate visual/haptic feedback on key actions (send/stop/copy/approve/destructive confirms), smooth scroll-yield during streaming, proper **edge-to-edge** rendering, **IME/keyboard insets**, and **Predictive Back** support.
- **Accessibility & adaptive excellence:** Enforce ≥ `48.dp` touch targets, WCAG contrast in both Light and Dark modes, semantic TalkBack grouping and `contentDescription`s, zero clipping or overlap up to 200% font scaling (`proseFontScale` + system scale), and clean responsive layouts across compact phones, landscape, foldables, and tablets.
- **Unidirectional Data Flow & recomposition hygiene:** Pass immutable UI state down and event lambdas up. Keep reusable composables stateless; do not pass ViewModels or DAOs into leaf composables. Collect flows with `collectAsStateWithLifecycle()`, supply stable `key`s in lazy lists, avoid allocations/I/O during composition, and use `derivedStateOf` for frequently changing derived state.
- **Texts are always translated, never hardcoded:** Every text a user can see (UI, content descriptions, snackbars, dialogs, notifications, errors, default names) lives in `strings.xml` and is translated into **all** app locales in the same change—tailored to the actual UI context and usage rather than translated literally; use `plurals` for counts. Read it with `stringResource`/`pluralStringResource` in composables and with `AppText` elsewhere, format dates and numbers for the current locale, and never compare or branch on a translated text. Only text read solely by the AI model, brand/protocol names, and license texts stay in English.
- **Visual verification:** When making meaningful UI changes, verify the rendered output via Compose Previews, Visual Lint, or device screenshots whenever available rather than judging layout purely from code.

### 4. Persistence, Security, DI & Verification
- **Room migrations:** Always bump DB version, add an explicit `Migration`, and export schemas (`app/schemas`); never use destructive fallback in production. Map DB entities at boundaries rather than leaking them into UI components.
- **Security & privacy by design (defense in depth):** Store secrets exclusively in `KeyVault` (Tink)—never log or leak tokens, API keys, private prompts, or sensitive tool payloads into logs, crash output, notifications, clipboard, or unencrypted exports/backups. Preserve `HttpsEnforcementInterceptor`, incognito isolation, strict path/URI canonicalization (prevent path traversal / SAF boundary escape), WebView/Intent hardening, and MCP/browser approval guardrails.
- **DI, WorkManager & R8:** Prefer constructor injection (split Hilt modules by concern as they grow). Keep `@HiltWorker` jobs idempotent with explicit constraints/backoff. Release builds run R8 (`isMinifyEnabled = true`)—keep `@Serializable` models, JNI, and reflection boundaries R8-safe.
- **Testability & verification:** Add/update JVM unit tests (`:app:testDebugUnitTest`) for domain logic, parsers, state transitions, edge cases, and bug fixes; inject clocks/dependencies for determinism. Always verify with `./gradlew :app:assembleDebug :app:testDebugUnitTest`, and run `:app:lintDebug` when changing UI, resources, permissions, or manifest.

---

## Play Store Marketing, ASO & Store Asset Sync

Follow the full **ASO & Copywriting Standards** in `docs/store/README.md` whenever authoring or updating Play Store copy, release notes, or visual store assets:
- **Benefit-first copy & tone:** Lead with tangible user outcomes (privacy, model freedom, offline power, real tool automation) in clear, confident, human language—never dump raw technical jargon without immediate user benefit.
- **Market-native ASO across all 12 locales:** Optimize titles, short descriptions, opening hooks, and feature bullets for local search intent and natural persuasion in each locale rather than translating US English keywords literally. Strictly enforce Google Play character limits (**Title ≤ 30**, **Short Description ≤ 80**, **Full Description ≤ 4,000** with a compelling first ~250-character hook, **Release Notes ≤ 500**) and Google Play metadata policies (no keyword stuffing, unsubstantiated superlatives, or misleading claims).
- **Keep store assets aligned with the real app:** Whenever notable features, visual upgrades, or UI terminology change, update affected store listings (`docs/store/translations/`, `docs/store/listing.csv`), screenshot copy (`docs/store/src/copy.js`, `docs/store/src/ui.js`), and rendered assets so the Play Store accurately showcases the current app.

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
4. **Draft Play Store "What's new" notes & sync localized store docs**
   - Follow `docs/store/README.md` (ASO & Copywriting Standards) to write benefit-led, concise Play Store release notes / changelogs derived from the release section, strictly under Google Play's **500-character limit** per locale.
   - Maintain localized Play Store release notes / changelogs and any affected Play Store listing or screenshot copy (`docs/store/translations/`, `docs/store/listing.csv`, `docs/store/src/`) across all 12 Play Store locales (`en-US`, `de-DE`, `es-419`, `fr-FR`, `hi-IN`, `id`, `it-IT`, `ja-JP`, `ko-KR`, `pt-BR`, `ru-RU`, `zh-CN`), crafted naturally for each market rather than translated literally.
5. **Verify & Tag**
   - Run `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug` to confirm a clean build, passing tests, and clean lint.
   - Remind the user (or run only when explicitly asked) to tag the release commit after committing, e.g.:
     ```sh
     git tag -a vX.Y.Z -m "Release vX.Y.Z"
     ```
     Tagging ensures the next release audit has an exact Git baseline.
