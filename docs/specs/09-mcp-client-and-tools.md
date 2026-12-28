# MCP Client, Agentic Tool Loop & Built-in Tools

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Remote MCP Transports & Resilience

* **Supported Transports:** Streamable HTTP and legacy SSE for remote and LAN MCP servers, with optional Bearer authorization headers stored in `TinkKeyVault`.
* **SSE & Redirect Hardening:** Blocks legacy MCP SSE servers from redirecting authenticated tool calls to different origins or downgrading HTTPS connections; LAN MCP servers support Android 17 Nearby Devices permission guidance.
* **Fast Unreachable Fallback:** Unreachable MCP servers do not stall replies—after ~3 seconds, the session continues using the server's last cached tool schemas (`cachedToolsJson`) with a concise notice.

---

## 2. Agentic Tool Execution Loop

* **Discovery & Instructions Forwarding:** On session start, fetches `tools/list` from enabled MCP servers, injects tool schemas into the model request, and forwards any MCP server `serverInstructions` into the system prompt.
* **Bounded Multi-Step Execution:** Runs multi-step `tools/call` cycles automatically up to the configurable `maxMcpSteps` limit (default `8`, range `1..20`) to prevent runaway token loops.
* **Cancellation & Idempotency:** Tapping **Stop** interrupts in-flight or waiting MCP calls immediately; error handling ensures tool actions are not accidentally executed twice after a failure.

---

## 3. Permission Modes & Approval Flows

Each MCP server is configurable in Settings with one of three plain-language approval policies:

| Stored Enum | UI Label | Behavior |
| :--- | :--- | :--- |
| `AUTO_READ_ONLY` | **Before changes** | Runs read-only tools automatically (except tools with explicit external-access guards like Web Fetch); prompts inline confirmation before write/destructive calls. |
| `ALWAYS_ASK` | **Always** | Prompts before every tool call on that server. |
| `FULL_AUTO` | **Never** | Executes tools without prompting (still subject to explicit hard guardrails such as destructive folder delete or foreground-only browser restrictions). |

* **Inline Approval Cards:** Destructive or overwriting tools explicitly warn about data modification/deletion before the user approves.
* **Background Notification Approvals:** When a write tool awaits approval while the app is backgrounded, posts a high-priority notification with hardened privacy:
  * Private lock-screen visibility with raw tool arguments omitted from notification text and Notification History.
  * Device unlock required before approving from notifications.
  * Destructive calls, Web Fetch requests, and Incognito tool calls always require opening the app to review and approve.

---

## 4. Built-in Local MCP Servers (`LocalMcpToolProvider`)

| Server URI | Default | Tools & Guardrails |
| :--- | :--- | :--- |
| `mcp://android.builtin/time` | Enabled | Local device date, time, and timezone (`get_current_time`) for accurate relative date reasoning. |
| `mcp://android.builtin/sandbox-files` | Enabled | Read/write/list/delete files inside an isolated app-private agent sandbox; enforces file size caps, path canonicalization, and blocks deleting the sandbox root folder. |
| `mcp://android.builtin/web-fetch` | Enabled | `fetch_url(url, max_chars = 12000..24000)` and `fetch_json(url)`. Read-only; **asks before contacting a website** (*Allow Once* or *Allow for Chat*) with an external-server warning. Strictly restricted to public HTTPS hosts (blocks local/LAN SSRF, DNS rebinding, and oversized responses). Usable in Planned Tasks when **Web pages** is selected (unless set to **Always** ask). |
| `mcp://android.builtin/calendar` | Disabled (opt-in) | `list_upcoming_events(days = 7..60)` and `search_events(query)` via `CalendarContract` (past 30 / next 60 days), guarded by Android runtime `READ_CALENDAR` permission. |
| `mcp://device.browser` | Enabled | Visible on-device `WebView` browser tools — see [On-Device WebView Browser MCP](10-device-browser-mcp.md). |
| `mcp://android.builtin/attached-folder` | Per-chat | Virtual SAF workspace tools active when a device folder is attached — see [Attached Device Folder Workspace](06-attached-folder-workspace.md). |
| `mcp://android.builtin/planned-tasks` | Enabled | Create, inspect, update, and delete background tasks — see [Planned Background Tasks](11-planned-background-tasks.md). |
