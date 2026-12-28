# Planned Background Tasks & Tasks MCP

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Task Scheduling & Configuration (`TaskScheduleSpec`, `TaskSchedulePicker`)

* **Task Fields:**
  * **Name & Self-Contained Prompt:** Autonomous instructions executed without interactive follow-up.
  * **Model Selection:** Reuses the searchable **Model Selector** from chat (supporting both Cloud BYOK and On-Device models).
  * **MCP Scope:** Select enabled built-in and custom MCP servers using human-readable display names.
* **Flexible Calendar-Accurate Recurrence:** Persisted in `scheduled_tasks.scheduleConfigJson` alongside backward-compatible legacy columns:
  * **Frequencies:** `ONCE` (specific date/time), `HOURLY` (runs continuously around the clock across midnight), `DAILY`, `WEEKLY` (arbitrary multi-day ISO day-of-week selection, e.g., Monday & Wednesday), `MONTHLY` (day `1..31`, clamped cleanly for shorter months), and `MANUAL`.
  * **Custom Intervals:** Every `N` hours (`1..24`), days (`1..365`), weeks (`1..52`), or months (`1..12`).
  * **Date Bounds & Locale Preview:** Optional start date (`startDateIso`), optional inclusive end date (`endDateIso`), and a live locale-formatted next-run preview in both the editor and task cards.
* **Run Conditions Section:**
  * **Only while charging:** Clearly explained; automatically locked **ON** with a battery-protection explanation whenever an on-device model is selected.
  * **Wi-Fi only (`requireUnmeteredWifi`):** Clearly explained toggle to avoid metered mobile data usage.
* **Delivery Target:**
  * `NEW_THREAD` — creates a new `Scheduled`-tagged thread per run.
  * `EXISTING_THREAD` (`targetConversationId`) — appends all runs into a single persistent thread (created automatically on first run or chosen from existing threads) to avoid spamming History.

---

## 2. Task Controls, Execution & Run Logs

* **Management Controls:**
  * Full **Create**, **Edit**, and **Delete** flows (with delete confirmation dialog; editing or toggling preserves existing run history).
  * **Active / Paused** switch on every task card (cancels or reschedules `WorkManager` jobs cleanly).
  * **Run Now** button enqueuing an immediate `OneTimeWorkRequest` for on-demand testing.
* **Background Execution:**
  * Executes via `CoroutineWorker` (promoted to a `ForegroundService` when running local inference or long tasks).
  * **Headless Safety:** Write/destructive MCP tool calls under `AUTO_READ_ONLY` or `ALWAYS_ASK` are cleanly blocked and logged as `Blocked` in the run trace (never hanging on unavailable UI). Interactive `mcp://device.browser` is blocked with `requires_foreground`. Built-in `web-fetch` is permitted when explicitly enabled on the task (unless set to `ALWAYS_ASK`).
* **Enriched Run Logs & Notifications:**
  * Records each execution in `task_run_logs` (`triggerType`, `status`, `durationMs`, `tokenCount`, `toolTraceJson`, Markdown `summary`, `errorMessage`, `executedAt`).
  * Run Log sheet displays Markdown-rendered summaries, accurate status indicators (distinct success vs. error states), structured tool traces, and an **Open Full Chat** link.
  * Posts a system notification upon completion deep-linking directly to the resulting conversation thread.

---

## 3. Built-in Planned Tasks MCP (`mcp://android.builtin/planned-tasks`)

Exposes 5 tools via `PlannedTasksMcpHandler` with built-in `serverInstructions` guiding models to consult `get_current_time` for relative dates and `list_available_mcp_servers` for exact server IDs:

| Tool Name | Mode | Approval Policy | Description |
| :--- | :--- | :--- | :--- |
| `list_planned_tasks` | Read | Auto-approved | Lists configured tasks, schedules, next-run ISO timestamps, MCP servers, and active/paused status. |
| `list_available_mcp_servers` | Read | Auto-approved | Lists built-in and custom MCP servers with exact IDs and human-readable names. |
| `create_planned_task` | Write | Inline approval | Creates and schedules a new Planned Task with full `TaskScheduleSpec` parameters. |
| `update_planned_task` | Write | Inline approval | Updates prompt, schedule, model, MCP servers, run conditions, delivery mode, or active/paused state. |
| `delete_planned_task` | Destructive | Inline approval | Permanently deletes a task and cancels its `WorkManager` job. |
