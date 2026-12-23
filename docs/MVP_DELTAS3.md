# Agent Mesh — MVP Deltas 3 (Post-MVP Capabilities, Workspace, Image Generation & Platform Polish)

> **Purpose:** This document sits alongside `docs/FEATURE_SPEC.md`, `docs/MVP_DELTAS1.md`, and `docs/MVP_DELTAS2.md`. It captures **every user-facing feature, MCP toolset, provider integration, UX/reliability upgrade, security hardening measure, localization expansion, and Room/DataStore schema addition** implemented in the codebase that is not already specified in those three documents.

---

## 1. Summary of Additions vs. Prior Specs

| Area | Prior Baseline (`FEATURE_SPEC` / `DELTAS1` / `DELTAS2`) | Added / Changed in Current Implementation |
| :--- | :--- | :--- |
| **Chat Image Generation** | Text/vision input only; no image generation | Inline **AI image generation & bounded conversational editing** across OpenRouter, Google Gemini AI Studio (Gemini native image & Imagen), and OpenAI / OpenAI-compatible image endpoints; **Image** badge & filter, composer **Image** options pill (aspect ratio & hybrid toggle), fullscreen pinch-to-zoom lightbox, **Save to Gallery**, **Share**, RAM-only Incognito isolation, and **optional image bundling** in manual & automatic backups. |
| **Attached Device Folder** | Single-file attachments & private app sandbox files | **`+ → Add Folder`** SAF folder attachment per conversation with upfront **Workspace Trust** dialog (Read & Write vs. Read-Only), virtual scoped MCP tools (`mcp://android.builtin/attached-folder`), inline write/destructive approvals, automatic **`AGENTS.md`** instruction loading, **Folder Inspector** sheet, reconnect recovery, and **Switch Model** guidance for non-tool-capable models. |
| **Planned Tasks Scheduling** | Fixed cadences (`HOURLY`, `DAILY`, `WEEKDAYS`, `WEEKLY`) & basic creation | Calendar-accurate **flexible date, time & recurrence picker** (`ONCE`, `HOURLY`, `DAILY`, `WEEKLY` multi-day, `MONTHLY`, `MANUAL`, custom intervals, start/end dates, live next-run preview), task **edit & delete**, searchable model picker matching chat, human-readable MCP server names, enriched Markdown run logs with tool traces, and headless write-tool blocking. |
| **Planned Tasks MCP** | UI-only task management | Built-in **`mcp://android.builtin/planned-tasks`** MCP server (`list_planned_tasks`, `list_available_mcp_servers`, `create_planned_task`, `update_planned_task`, `delete_planned_task`) so models can manage scheduled tasks from chat with inline approval for mutations. |
| **Built-in Local MCP Tools** | Time, sandbox files, and `mcp://device.browser` | Added **`mcp://android.builtin/web-fetch`** (`fetch_url`, `fetch_json`) and opt-in **`mcp://android.builtin/calendar`** (`list_upcoming_events`, `search_events` behind `READ_CALENDAR` runtime permission). |
| **BYOK Onboarding & Routing** | Manual API key entry for Anthropic/OpenAI/OpenRouter/Custom | Added **1-Tap OpenRouter OAuth PKCE** (`agentmesh://oauth/openrouter`), first-class **Google Gemini AI Studio** provider, automatic **Detect & Connect** endpoint protocol auto-detection (`OpenAI-compatible` vs. `Anthropic`), searchable/filterable **Model Selector**, and **actionable recovery error cards** (Connect Provider, Switch Model, Manage Local Models, Configure MCP). |
| **Local Models (LiteRT-LM)** | Basic catalog downloads + RAM badge + CPU fallback | Added **gated Hugging Face token auth** (redirect-safe Bearer handling avoiding pre-signed CDN leaks, token normalization, inline **Verify access** diagnostics, **Accept license** link), **HTTP `Range` resumable foreground downloads** with `StatFs` storage pre-checks, **SAF `.litertlm` sideload import**, memory-trim engine release (`onTrimMemory`), and **Simulate Offline Mode** / auto-fallback settings. |
| **Chat UX & Reliability** | Basic streaming, stop button, search drawer | Added **bottom-sentinel scroll policy** (fixes tall-message snap-back & Jump-to-bottom), **`NonCancellable` stream finalization** with immediate **Stop** + inline **Edit prompt** (including Incognito edit & branch), **Newline** composer Enter key, single-line stable **`AgentMeshOutlinedTextField`**, consistent themed modal sheets, and Room **`@Fts4` full-text search** (`messages_fts`). |
| **Security & Secrets** | `EncryptedSharedPreferences` + LAN self-signed TLS | Migrated secrets to **Google Tink AEAD (`AES256_GCM`) + Android Keystore** (`TinkKeyVault`), and added **`HttpsEnforcementInterceptor`** strictly blocking cleartext HTTP for public hosts while permitting loopback/RFC1918/Tailscale LAN hosts. |
| **About, Tip Jar & i18n** | Dual `play`/`foss` flavors proposed; English only | Added **About** screen (version info, privacy badges, Privacy Policy, support contact, searchable **Open Source Licenses** sheet), unified **Google Play Billing 9.2.1** consumable **Tip Jar** (`tip_coffee`, `tip_lunch`, `tip_supporter`) with graceful unsigned-build fallback, configurable **Default System Prompt**, and **12-locale internationalization** with Android 13+ Per-App Language support. |

---

## 2. Inline AI Image Generation, Editing & Optional Backup Bundling

### 2.1 Capability Discovery & Multi-Protocol Routing
* **Zero Side Effects on Text Models:** All standard text/chat models, Anthropic providers, and local LiteRT-LM models resolve to `ImageOutputCapability.NONE`, leaving text streaming, Extended Thinking, and MCP tool payloads untouched.
* **Provider Discovery & Heuristics (`ImageGenerationPolicy`, `EndpointAutoDetector`):**
  * **OpenRouter (`OPENROUTER_CHAT_MODALITIES`):** Automatically detects image-capable models from `/models` `architecture.output_modalities`, persisted in `provider_configs.imageCapableModelsJson` (`DiscoveredImageModel(modelId, supportsTextOutput)`), with fallback heuristics for known image models. Sends `modalities: ["image", "text"]` (hybrid) or `["image"]` (dedicated) on `/chat/completions` and strips inline `data:image/...;base64,...` URIs from prose into clean image cards.
  * **Google Gemini AI Studio:** Automatically routes native Gemini image models (`GEMINI_NATIVE_IMAGE`, e.g. `gemini-2.5-flash-image`, `nano-banana*`) to the native `:generateContent` API (`responseModalities: ["TEXT", "IMAGE"]`, `imageConfig.aspectRatio`) and Imagen models (`GEMINI_IMAGEN`, `imagen-*`) to the `:predict` endpoint.
  * **OpenAI & OpenAI-Compatible (`OPENAI_IMAGES_API`):** Routes dedicated image models (`gpt-image-*`, `dall-e-*`, `flux-*`, `sdxl`, etc.) to `/images/generations` and multipart `/images/edits` (when editing a prior image).
* **Bounded Conversational Follow-Up Editing:** Follow-up turns automatically attach up to `1` (`MAX_FOLLOWUP_CONTEXT_IMAGES`) most recent generated image as editing context without requiring manual re-attachment.

### 2.2 Model Selector, Composer & Gallery UX
* **Model Selector (`ModelSelectorSheet`):** Image-capable models display an **Image** badge and can be filtered with the **Image** filter chip.
* **Composer Image Options (`ImageOptionsSheet`):** When an image-capable model is active, a compact **Image** pill appears in the composer opening a bottom sheet with:
  * **Generate images** toggle (shown only for hybrid text+image models; turning it OFF streams a plain text response).
  * **Aspect Ratio** selector: `Auto`, `1:1`, `16:9`, `9:16`, `4:3`, `3:4`.
* **Inline Gallery & Viewer (`GeneratedImageGallery`):**
  * Pulsing generating placeholder card during active image generation.
  * Rounded inline image cards with optional revised-prompt captions and quick overlay actions.
  * Fullscreen lightbox (`GeneratedImageLightboxDialog`) with pinch-to-zoom and double-tap zoom.
  * **Save to Gallery** (MediaStore export to `Pictures/Agent Mesh`) and **Share** (via `FileProvider` `shared_images/` cache).

### 2.3 Storage Isolation, Cleanup & Backup Opt-In
* **Private File Storage (`GeneratedImageStore`):** Raw image bytes are never stored in SQLite. Persisted images are saved under app-private `filesDir/generated_images/<threadId>/` (20 MB per-image safety cap) with lightweight metadata (`PersistedGeneratedImage`) stored in `messages.generatedImagesJson`.
* **Incognito Isolation & Deterministic Cleanup:** Incognito generated images stay strictly in memory (`ConcurrentHashMap`, zero disk writes) and are cleared on exit. Regenerate, Edit & Branch, Delete Thread, and Wipe All Local Data delete associated image files cleanly.
* **Upfront Backup Choice (`BackupImagesDialog`, `DataExportManager`, `AutoBackupWorker`):**
  * When saved generated images exist, both manual **Export All Data** and **Back up now** present an upfront dialog showing the exact image count and total storage size so the user can choose text-only JSON/ZIP vs. a `.zip` archive bundling `backup.json` + `images/<threadId>/...`.
  * Persistent **Include generated images** toggle (`autoBackupIncludeImages`, default `false`) under Settings → Automatic Backups.

---

## 3. Attached Device Folder Workspace (`+ → Add Folder`, SAF Tools & `AGENTS.md`)

### 3.1 Attachment & Upfront Workspace Trust
* **Composer Entry:** `+` Attachment Sheet includes **Add Folder**, launching Android SAF (`ACTION_OPEN_DOCUMENT_TREE`) with persistable URI permissions.
* **Workspace Trust Dialog (`FolderTrustDialog`):** Before attaching any folder, displays the folder name, readable path hint, top-level item count, an **`AGENTS.md` detected** badge with expandable scrollable monospace preview, and explicit choices:
  * **Trust Folder (Read & Write):** Enables read tools, write/edit/delete tools (guarded by approvals), and optional `AGENTS.md` auto-loading.
  * **Open Read-Only:** Strictly restricts the folder to read/list/search tools; write tools are omitted and `AGENTS.md` is not auto-loaded.
  * **Cancel:** Attaches nothing and releases unneeded grants.

### 3.2 Virtual Per-Conversation MCP Toolset (`mcp://android.builtin/attached-folder`)
Scoped strictly to the active conversation's attached SAF tree and active even when the global **MCP Tools** toggle is OFF:

| Tool Name | Mode | Approval Policy | Capabilities & Guardrails |
| :--- | :--- | :--- | :--- |
| `folder_list` | Read | Auto-approved | Lists files/directories (optional `recursive`, `max_depth`); skips `.git`, `node_modules`, `build`, `.gradle`, `.idea`, etc.; capped at 200 entries. |
| `folder_read` | Read | Auto-approved | Line-sliced (`start_line`/`end_line`) UTF-8 text reads (capped at 256 KB / 24K chars) + on-device PDFBox text extraction for `.pdf` files; rejects binary files. |
| `folder_search` | Read | Auto-approved | Searches filenames or UTF-8 contents with optional regex and subpath filter; capped at 150 files / 50 matches. |
| `folder_write` | Write | Inline approval (`Approve Once` / `Always Allow` / `Deny`) | Creates or overwrites UTF-8 text files (capped at 512 KB), auto-creating parent directories and truncating cleanly on shorter overwrites. |
| `folder_edit` | Write | Inline approval (`Approve Once` / `Always Allow` / `Deny`) | Targeted exact search-and-replace (`old_text` → `new_text`, optional `replace_all`); fails safely if not found or ambiguous. |
| `folder_create_dir` | Write | Inline approval (`Approve Once` / `Always Allow` / `Deny`) | Creates a directory and any missing parent directories inside the attached folder. |
| `folder_delete` | Destructive | Always prompts red destructive approval (no `Always Allow`) | Permanently deletes a file or subdirectory; cannot delete the root folder itself. |

* **Path Security (`WorkspacePathPolicy`):** Normalizes relative paths and rejects `..` traversal, absolute/Windows drive paths, null bytes, control characters, and nesting beyond 24 levels.
* **Automatic `AGENTS.md` Loading:** For trusted folders with `loadAgentsMd = true`, reads root `AGENTS.md` (up to 24 KB) and injects it as framed folder-scoped instructions in the system prompt without bypassing tool approval guardrails.

### 3.3 Folder UX, Lifecycle & Model Capability Handling
* **Attached Folder Banner & Inspector (`AttachedFolderBanner`, `FolderInspectorSheet`):**
  * Compact pill above the composer displaying folder name, `Read-Only` / `R/W` state, `AGENTS.md` indicator, or `Reconnect` warning if Android revokes SAF access.
  * Tapping opens the **Attached Folder** inspector sheet to switch Read-Only / Read & Write, toggle `Use AGENTS.md Instructions`, preview `AGENTS.md`, **Change Folder** (re-triggers Trust dialog & clears thread write approvals), **Reconnect Folder**, or **Detach Folder**.
* **Persistence, Incognito & Shared-Grant Safety:** Persisted per thread in Room (`conversations.attachedFolder*`), shown as a folder badge in `HistoryDrawer`, supported in Empty Chat draft state before Turn 1, kept strictly in memory for Incognito chats, and reference-checked against other threads and Auto-Backup SAF URIs before releasing persistable permissions.
* **Non-Tool-Capable Model Handling:** Displays a capability note in the Trust dialog and an inline warning banner above the composer (`"<model> can't read or edit folder files"`) with a one-tap **Switch Model** button; remote tool-unsupported API errors render an actionable error card with **Switch Model**.

---

## 4. Flexible Planned Tasks Recurrence & Built-in Planned Tasks MCP

### 4.1 Calendar-Accurate Scheduling & Task Management (`TaskScheduleSpec`, `TaskSchedulePicker`)
* **Structured Recurrence Rules:** Persisted in `scheduled_tasks.scheduleConfigJson` alongside backward-compatible legacy cadence columns:
  * **Frequencies:** `ONCE` (one-time run at specific date/time), `HOURLY`, `DAILY`, `WEEKLY` (arbitrary multi-day ISO day-of-week selection, e.g. Monday & Wednesday), `MONTHLY` (day of month `1..31` clamped to short months), and `MANUAL`.
  * **Custom Intervals:** Every `N` hours (`1..24`), days (`1..365`), weeks (`1..52`), or months (`1..12`).
  * **Date Bounds & Preview:** Optional start date (`startDateIso`), optional inclusive end date (`endDateIso`), and live computed next-run preview in the editor and task cards.
* **Task Editing, Model Selection & Run Logs:**
  * Full **Edit** and **Delete** flows for existing tasks (automatically updating/cancelling WorkManager schedules).
  * Searchable **Model Selector** inside the Planned Tasks editor matching the chat top bar, plus human-readable MCP server display names (replacing raw internal IDs).
  * Enriched **Run Log** sheet displaying Markdown-rendered output summary, `tokenCount`, structured `toolTraceJson`, and an **Open Full Thread** action.
  * Headless background safety: write/destructive MCP tool calls under `AUTO_READ_ONLY` or `ALWAYS_ASK` are cleanly blocked and recorded as `Blocked` in the run trace instead of hanging for UI input.

### 4.2 Built-in Planned Tasks MCP (`mcp://android.builtin/planned-tasks`)
Exposes 5 tools via `PlannedTasksMcpHandler` with built-in `serverInstructions` (guiding models to check `get_current_time` for relative dates and `list_available_mcp_servers` for server IDs):
* `list_planned_tasks` (read-only) — returns configured tasks, schedules, next run ISO timestamps, attached MCP servers, and status.
* `list_available_mcp_servers` (read-only) — lists built-in and custom MCP servers with exact IDs and display names.
* `create_planned_task` (write, requires inline approval) — creates and schedules a new Planned Task with full `TaskScheduleSpec` parameters.
* `update_planned_task` (write, requires inline approval) — updates prompt, schedule, model, MCP servers, constraints, delivery mode, or active/paused state.
* `delete_planned_task` (destructive, requires inline approval) — permanently deletes a task and cancels its WorkManager job.

---

## 5. Expanded Built-in Local MCP Tools (`LocalMcpToolProvider`)

In addition to `device_time`, `app_sandbox_files`, `device_browser` (`MVP_DELTAS2.md`), `planned_tasks`, and `attached_folder`:
* **Web Fetch (`mcp://android.builtin/web-fetch`):**
  * `fetch_url(url, max_chars = 12000..24000)` — fetches HTTP(S) pages and returns stripped readable plain text and page title.
  * `fetch_json(url)` — performs HTTP GET against JSON APIs and returns the response payload.
* **Android Calendar (`mcp://android.builtin/calendar`, disabled by default):**
  * Guarded by Android runtime `READ_CALENDAR` permission.
  * `list_upcoming_events(days = 7..60)` — reads upcoming events from `CalendarContract`.
  * `search_events(query)` — searches calendar events across the past 30 days and next 60 days by title or location.

---

## 6. BYOK Provider Onboarding, Auto-Detection & Error Recovery

* **1-Tap OpenRouter OAuth PKCE (`OpenRouterOAuthManager`):** Official RFC 7636 S256 browser sign-in flow redirecting back to `agentmesh://oauth/openrouter` and exchanging the code for a user-scoped API key stored in `KeyVault`.
* **Google Gemini AI Studio Provider:** First-class provider preset (`https://generativelanguage.googleapis.com/v1beta/openai` for chat/streaming plus native `/v1beta` derivation for image models).
* **Automatic Endpoint Detection (`EndpointAutoDetector`):** Unified **Detect & Connect** workflow for custom endpoints (LiteLLM, Ollama, vLLM, proxies): normalizes schemes (applying LAN cleartext rules vs. HTTPS), probes OpenAI-compatible `/models` first with automatic fallback to native Anthropic Messages API, resolves canonical base URLs, infers human-readable labels, and fetches live model catalogs.
* **Searchable & Filterable Model Selector (`ModelSelectorSheet`):** Real-time search input, horizontal per-provider filter chips, **Image** filter chip, and active-model pinning to the top of each section.
* **Actionable Inline Error Cards (`ErrorAction`):** Failed turns and unconfigured states persist structured recovery targets (`OPEN_BYOK_PROVIDERS`, `OPEN_MODEL_SELECTOR`, `OPEN_LOCAL_MODELS`, `OPEN_MCP_SERVERS`) rendered as primary one-tap action buttons.

---

## 7. On-Device Local Models (LiteRT-LM): Gated Hugging Face Auth & Import

* **Gated Hugging Face Download Authentication (`HuggingFaceDownloadAuth`):**
  * Stores optional classic or fine-grained Hugging Face tokens in `KeyVault` (`hf_access_token`) with normalization (strips whitespace, newlines, and accidental `Bearer ` prefixes).
  * Custom redirect handler preserves `Authorization: Bearer` across `huggingface.co` / `*.huggingface.co` / `hf.co` hops while stripping auth headers from pre-signed S3/CloudFront/CDN redirect targets and unrelated hosts.
  * Inline **Verify access** action returning actionable HTTP/license diagnostics and an **Accept license** link jumping straight to the gated model's repository page.
  * Curated LiteRT-LM catalog: `Qwen 2.5 1.5B Instruct` (ungated), `Gemma 3 1B IT`, and `Llama 3.2 3B`.
* **Resumable Foreground Downloads & SAF Sideloading (`ModelDownloadWorker`, `LiteRtLmClient`):**
  * Foreground `CoroutineWorker` (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`) supporting HTTP `Range` resume via `.part` staging files, atomic rename on completion, and `StatFs` free-storage pre-checks.
  * **Import `.litertlm`** via Android SAF to register locally transferred model files without downloading.
  * `LiteRtLmClient.releaseEngine()` integrated with `ComponentCallbacks2.onTrimMemory` to prevent Android LMKD kills under memory pressure.
  * **Simulate Offline Mode** and **Offline Auto-Fallback** toggles in `SettingsDataStore` for testing and graceful offline model switching.

---

## 8. Chat UX, Scrolling, Stream Lifecycle & Input Stability

* **Bottom-Anchor Scroll Policy (`ChatScrollPolicy`):** Anchors auto-follow and **Jump to bottom** to a `1.dp` sentinel item (`__chat_bottom_anchor__`) at index `messageCount`, paired with `NestedScrollConnection` drag detection, preventing tall streaming or idle messages from stopping short or snapping upward.
* **Reliable Stream Stop & Immediate Edit Prompt (`StreamLifecyclePolicy`):**
  * `NonCancellable` stream finalization guarantees aborted cloud, local LiteRT-LM, and Incognito turns commit partial content and clear active stream state without race conditions against newly launched turns (`clearIfMatching`).
  * Displays an inline **Edit prompt** action right after stopping and unlocks user message editing immediately (including Incognito edit & branch via `planIncognitoEdit`).
* **Composer & Text Input Hygiene:**
  * Chat composer soft keyboard uses a **Newline** Enter key (submissions happen via the Send button).
  * Reusable `AgentMeshOutlinedTextField` locks labels and placeholders to a single line (`maxLines = 1`, `softWrap = false`) across Settings, BYOK, MCP, Rename, and Planned Tasks dialogs so fields never expand vertically on focus, moving secondary guidance to `supportingText`.
  * All bottom sheets (including the composer `+` Attachment Sheet) and dialogs compose strictly inside `AgentMeshTheme` so Light/Dark themes apply consistently.
* **Full-Text Message Search (`MessageFtsEntity`):** Room `@Fts4` index (`messages_fts`) backing instant full-text search across conversation message bodies in `HistoryDrawer`.

---

## 9. Security, About Screen, Play Billing Tip Jar & 12-Locale i18n

* **Tink AEAD Key Vault (`TinkKeyVault`):** Encrypts all API keys, MCP bearer tokens, and Hugging Face access tokens with Google Tink `AES256_GCM` backed by Android Keystore and Preferences DataStore (replacing `EncryptedSharedPreferences`).
* **Public HTTPS Enforcement (`HttpsEnforcementInterceptor`):** Strictly blocks cleartext `http://` requests to public internet domains at the OkHttp layer while allowing cleartext solely for loopback (`localhost`, `127.0.0.1`, `::1`, `10.0.2.2`), single-label local hostnames, RFC1918/Tailscale/CGNAT LAN IPs, and `.local`/`.lan`/`.home`/`.internal`/`.localdomain`/`.ts.net`.
* **About Screen & Open Source Licenses (`AboutScreen`, `OpenSourceLicenses`):**
  * Accessible from History Drawer → **About**: displays app identity, version name/code, privacy badges (`Zero Telemetry`, `Hardware Keystore`, `Direct BYOK & On-Device`), **Privacy Policy** (`https://agentmesh.webjected.com/privacy`), **Contact & Support** (`agentmesh@webjected.com`), and a searchable, expandable **Open Source Licenses** bottom sheet.
* **Unified Play Billing Tip Jar (`TipJarBillingManager`):**
  * Integrates Google Play Billing Library `9.2.1` (`enableAutoServiceReconnection`, `enableOneTimeProducts`, `consumeAsync`) directly in the single app build with 3 optional consumable tiers (`tip_coffee`, `tip_lunch`, `tip_supporter`) and graceful store-unavailable messaging on unsigned/sideloaded builds (superseding the dual `play`/`foss` flavors drafted in `MVP_DELTAS1.md`).
* **Configurable Default System Prompt:** Editable `defaultSystemPrompt` persisted in `SettingsDataStore`.
* **12-Locale Internationalization & Per-App Language (`locales_config.xml`):**
  * Full localized `strings.xml` and Android 13+ system Per-App Language picker support for 12 locales: `en-US`, `es-419`, `pt-BR`, `de-DE`, `fr-FR`, `ja-JP`, `ko-KR`, `ru-RU`, `id-ID`, `hi-IN`, `it-IT`, `zh-CN`.

---

## 10. Room Database & Settings Schema Diff (Additions Not in Prior Specs)

Current Room database version is **v6** (`exportSchema = true`, non-destructive migrations `1→2→3→4→5→6`).

### 10.1 Column Additions by Migration
* **`MIGRATION_1_2` (`messages`):**
  * `errorActionType: String? = null`
  * `errorActionTarget: String? = null`
* **`MIGRATION_3_4` (`scheduled_tasks`):**
  * `scheduleConfigJson: String? = null` *(plus `cadenceType` expanded with `"ONCE"`, `"MONTHLY"`, `"MANUAL"`)*
* **`MIGRATION_4_5` (`conversations`):**
  * `attachedFolderUri: String? = null`
  * `attachedFolderName: String? = null`
  * `attachedFolderReadOnly: Boolean = false`
  * `attachedFolderTrusted: Boolean = false`
  * `attachedFolderLoadAgentsMd: Boolean = true`
* **`MIGRATION_5_6` (`messages` & `provider_configs`):**
  * `messages.generatedImagesJson: String? = null`
  * `provider_configs.imageCapableModelsJson: String = "[]"`

### 10.2 Additional Persisted Tables & Columns Beyond `FEATURE_SPEC.md`
* **New Tables:** `messages_fts` (`@Fts4` content table for `messages.content`), `provider_configs`, `mcp_servers`, `local_models`.
* **Additional Columns:** `messages.thinkingSeconds`, `messages.telemetry`, `messages.errorMessage`; `scheduled_tasks.scheduleLabel`; `task_run_logs.tokenCount`, `task_run_logs.toolTraceJson`, `task_run_logs.summary`.

### 10.3 Additional `SettingsDataStore` Keys Beyond Prior Specs
* `default_system_prompt: String`
* `simulate_offline: Boolean` (default `false`)
* `offline_auto_fallback: Boolean` (default `true`)
* `auto_backup_include_images: Boolean` (default `false`)
