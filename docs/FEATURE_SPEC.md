# Agent Mesh — MVP Feature Specification (Android)

## 1. Product Overview & Core Principles
**Agent Mesh** is a native Android AI client (Jetpack Compose + Material 3 Expressive) combining a refined, editorial chat experience with **BYOK (Bring Your Own Key)** cloud providers, **on-device local LLM inference**, **MCP (Model Context Protocol)** tool execution, and **scheduled background tasks**.

* **Visual & Interaction Reference:** `/docs/design/agent_mesh_prototype.html` ("Alabaster & Glacier" palette, Android system font, edge-to-edge layout).
* **Local-First Architecture:** All chat threads, API keys, MCP configurations, and task histories live on-device (Room + EncryptedSharedPreferences / Android Keystore). No proprietary backend.
* **Offline Graceful Degradation:** When offline, cloud BYOK models automatically disable in the model switcher while on-device local models and LAN/local MCP tools remain active.

---

## 2. Functional Requirements

### F1. Conversational Workspace & Thread Management
* **Empty State:** Personalized greeting, active model pill in the `CenterAlignedTopAppBar`, incognito/ephemeral chat toggle, and 3–4 starter prompt chips.
* **Message Layout:**
    * *User messages:* Right-aligned `primaryContainer` (`18.dp` radius) bubbles capped at 82% viewport width, displaying attached file chips above the prompt text.
    * *AI responses:* Full-bleed editorial layout on the primary `surface` canvas (no outer bubble) to maximize reading width for code and tables.
* **Streaming & Generation Controls:**
    * Token-by-token streaming with subtle fade-in (`120ms`) and live token/sec (`tok/s`) telemetry badge in the message footer.
    * Composer **Send** button morphs into a tactile **Stop** button during active generation; tapping aborts the HTTP stream or local inference immediately and preserves partial output.
* **Conversation Actions (Claude-style):**
    * **Message Action Bar** under every completed AI turn: *Copy Markdown*, *Regenerate* (re-runs from that turn), *Share*, and *More* (*Select Text*, *Export Thread as .md*).
    * **Edit & Branch:** Long-pressing or tapping *Edit* on a user message allows editing the prompt and regenerating the response from that point.
    * **History Drawer (`ModalNavigationDrawer`):** Instant local search bar across titles and message bodies, pinned threads section, chronological grouping (*Today*, *Yesterday*, *Previous 7 Days*), auto-generated thread titles after Turn 1, and long-press actions (*Pin*, *Rename*, *Delete*).

### F2. Rich Response Blocks
* **Markdown Engine:** Full CommonMark + GitHub Flavored Markdown (headings, lists, blockquotes, bold/italic, links, horizontal rules).
* **Code Blocks:** Framed `12.dp` container with a `surfaceContainer` header showing the language label and a one-tap **Copy** button (morphs to a checkmark for 2 seconds), plus horizontal scrolling and syntax highlighting.
* **Data Tables:** Horizontally scrollable tables with sticky header row and a full-screen expand action for wide datasets.
* **Thinking / Reasoning Accordion:** Collapsible `surfaceContainerLow` card showing a live wavy progress indicator and elapsed seconds while reasoning tokens stream, collapsing cleanly once final prose begins.
* **MCP Tool Execution Cards:** Collapsible inline cards displaying:
    * Server URI & tool name (e.g., `mcp://github · list_open_prs`), status indicator (*Running*, *Success*, *Error*), and duration (`ms`).
    * Expandable payload drawer showing formatted JSON **Arguments** and **Result**.

### F3. Multimodal Attachments & Context Management
* **Attachment Sheet (`ModalBottomSheet`):**
    * **Photos:** Native Android Photo Picker (JPEG/PNG/WebP).
    * **Camera:** Direct intent capture.
    * **Files:** Storage Access Framework picker for PDF, TXT, MD, CSV, JSON, and source code files (on-device text extraction for local/text-only models).
* **Composer Tray:** Dismissible `56.dp` preview thumbnails above the text input.
* **Context Indicator:** Subtle warning pill when estimated thread tokens exceed 80% of the active model's context window.

### F4. Model Routing: BYOK & Local On-Device Runtime
* **Unified Model Selector Pill:** Centered in the top bar; opens a bottom sheet grouping **Cloud (BYOK)** and **On-Device (Local)** models, plus toggles for **Extended Thinking** and **MCP Tools**.
* **BYOK Providers:**
    * First-class adapters for **Anthropic** (Messages API), **OpenAI** (Chat Completions / Responses API), **OpenRouter**, and **Custom OpenAI-Compatible URL** (for self-hosted Ollama/vLLM endpoints).
    * Encrypted key storage + **Test Connection** button that fetches available model IDs.
* **Local On-Device Inference:**
    * Powered by Google **LiteRT-LM** (`com.google.ai.edge.litertlm:litertlm-android`) or `llama.cpp` JNI for `.litertlm` / `.gguf` models.
    * **Local Model Manager (in Settings):** Curated download list showing file size, quantization (e.g., `Q4_K_M`), required RAM, and device compatibility badge (preventing OOM crashes on lower-RAM devices).

### F5. MCP (Model Context Protocol) Client & Tool Loop
* **Transport Support:** Streamable HTTP and SSE for remote/LAN MCP servers, plus built-in local Android utility tools (e.g., device time, local file sandbox read/write, clipboard/share intents).
* **Agentic Execution Loop:**
    * On session start, client fetches `tools/list` from enabled MCP servers and injects tool schemas into the model request.
    * Executes multi-step `tools/call` cycles automatically up to a configurable max-step limit (default: `8` iterations) to prevent runaway token loops.
* **Tool Permission Modes:**
    * *Auto-Approve Read-Only:* Executes read/fetch tools automatically; prompts inline confirmation card before destructive/write tool calls.
    * *Always Ask / Full Auto:* Configurable per MCP server in Settings.

### F6. Planned Background Tasks (On-Device `WorkManager` Scheduler)
* **Task Creation & Editing:**
    * **Name & Self-Contained Prompt:** Clear instructions executed autonomously without user follow-up.
    * **Model & MCP Scope:** Select which BYOK or local model runs the task and which MCP servers are enabled.
    * **Schedule Cadence:** *Hourly*, *Daily (at chosen time)*, *Weekdays*, *Weekly (day + time)*, or *Manual Only*.
    * **Device Constraints:** Toggle *Require Unmetered Wi-Fi* and *Only While Charging* (auto-enabled by default when a local on-device model is selected).
* **Controls & Testing (Claude Parity):**
    * **Active / Paused Switch** on every task card.
    * **Run Now** button to enqueue an immediate `OneTimeWorkRequest` for testing.
* **Execution & Output:**
    * Runs via `CoroutineWorker` (promoted to a `ForegroundService` when running local inference or tasks exceeding 2 minutes).
    * Each completed run generates a **new conversation thread** tagged `Scheduled` in History, records an entry in the task's **Run Log** (timestamp, status, duration, token count, error trace), and fires an Android system notification linking directly to the generated thread.

### F7. Settings Hub
* **Appearance:** Theme (*System*, *Light*, *Dark*), **Dynamic Color (Material You)** opt-in toggle (default `OFF` to preserve the Glacier palette), and Chat Prose Font Scale (`0.9x` – `1.3x`).
* **Providers & Models:** Manage BYOK API keys/endpoints and download/delete local models.
* **MCP Servers:** Add/edit server URLs, bearer headers, connection status indicators, and per-server tool toggles.
* **Privacy & Data:** Export all chats/tasks as JSON/Markdown archive, clear cache, or wipe all local data.

---

## 3. Core Data Schema (Room Database)

```kotlin
// High-level Room entities for Antigravity scaffolding

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val modelId: String,
    val isPinned: Boolean = false,
    val isIncognito: Boolean = false,
    val sourceTaskId: String? = null, // Non-null if generated by a Planned Task
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String, // "user" | "assistant" | "tool"
    val content: String,
    val thinkingContent: String? = null,
    val toolCallsJson: String? = null, // Serialized list of MCP tool invocations & results
    val attachmentsJson: String? = null,
    val tokensPerSecond: Float? = null,
    val createdAt: Long
)

@Entity(tableName = "scheduled_tasks")
data class ScheduledTaskEntity(
    @PrimaryKey val id: String,
    val name: String,
    val prompt: String,
    val modelId: String,
    val enabledMcpServerIdsJson: String,
    val cadenceType: String, // "HOURLY" | "DAILY" | "WEEKDAYS" | "WEEKLY"
    val triggerHour: Int,
    val triggerMinute: Int,
    val triggerDayOfWeek: Int? = null,
    val requireUnmeteredWifi: Boolean = true,
    val requireCharging: Boolean = false,
    val isActive: Boolean = true,
    val lastRunAt: Long? = null,
    val lastRunStatus: String? = null // "SUCCESS" | "FAILED" | "RUNNING"
)

@Entity(tableName = "task_run_logs")
data class TaskRunLogEntity(
    @PrimaryKey val id: String,
    val taskId: String,
    val conversationId: String?,
    val triggerType: String, // "SCHEDULED" | "MANUAL"
    val status: String, // "SUCCESS" | "FAILED"
    val durationMs: Long,
    val errorMessage: String? = null,
    val executedAt: Long
)