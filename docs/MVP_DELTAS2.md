# Agent Mesh — MVP Deltas 2 (On-Device WebView Browser MCP)

> **Purpose:** This standalone delta sits alongside `docs/FEATURE_SPEC.md`, `docs/MVP_DELTAS.md`, and `docs/design/agent_mesh_prototype.html`. It specifies **Option B only**: a lightweight, **on-device, visible `WebView` browser** exposed as an internal MCP toolset—with no bundled Chromium, no Node/Python runtime, no `proot`, and no Android `AccessibilityService`.

---

## 1. Scope & Architecture

Expose a built-in local MCP server (`mcp://device.browser`) backed by a single, **on-demand, visible `WebView` sheet**.

* **Lifecycle:** Instantiate the `WebView` **only** when a browser tool is called or when the user opens the sheet. Never embed live `WebView` instances inside `LazyColumn` chat items.
* **Foreground Interactive Only:** Designed for active chat sessions where the user can supervise navigation. Scheduled `WorkManager` background tasks should **not** invoke interactive `WebView` browsing silently; if a background task attempts to call a browser tool, return a structured `requires_foreground` error and post a notification to run it manually.

---

## 2. Internal MCP Tool Surface (`mcp://device.browser`)

Keep the surface minimal and deterministic so both cloud BYOK models and small on-device models can call it reliably:

| Tool Name | Arguments | Returns | Notes |
| :--- | :--- | :--- | :--- |
| `browser_open` | `url: String` | `{ url, title, status }` | HTTPS only by default; triggers per-domain approval if not yet trusted. |
| `browser_read_dom` | `maxChars: Int = 8000` | `{ url, title, snapshot }` | Extracts a compact, distilled accessibility/DOM text snapshot with stable element refs (avoids dumping raw HTML into BYOK token budgets). |
| `browser_click` | `ref: String` | `{ url, title, status }` | Clicks an interactive element matching the ref from the latest `browser_read_dom` snapshot. |
| `browser_type` | `ref: String, text: String, submit: Boolean = false` | `{ url, title, status }` | Types text into an input field; blocked on sensitive password/payment fields unless the user takes over. |
| `browser_screenshot` | `fullPage: Boolean = false` | `{ mimeType, base64 }` | Captures the visible viewport for vision-capable models (resized/compressed to control token cost). |

---

## 3. Visible UX & User Controls

* **Live Status Pill:** Whenever `mcp://device.browser` is active, display a compact, light-blue (`primaryContainer`) **"Agent is browsing · <domain>"** pill anchored above the composer or inside the top app bar. Tapping it opens the live `WebView` sheet.
* **Live `WebView` Bottom Sheet:** Full-height `ModalBottomSheet` displaying the live page, current URL bar (read-only), back/reload controls, and two primary actions:
  * **Take Over:** Immediately pauses the agent tool loop and hands touch control to the user (for logins, 2FA, or CAPTCHAs). Includes a **Resume Agent** button when ready.
  * **Stop & Close:** Aborts the current tool call, destroys the `WebView` instance, and clears temporary session cache.
* **Inline MCP Tool Card:** Each tool call still renders in chat using the standard collapsible MCP card (`mcp://device.browser · browser_click`), showing domain, status, latency, and expandable arguments/result.

---

## 4. Security & Reliability Guardrails (Mandatory)

1. **Per-Domain Permission Prompt:** On first navigation to any new origin (`scheme + host`), show an inline confirmation card or prompt (*Allow Once* / *Allow for Session* / *Deny*). This limits prompt-injection attacks from steering the agent onto unintended or logged-in sites.
2. **Hard Stop on CAPTCHA / Login / Password Gates:** If the page presents a CAPTCHA challenge, login wall, or password input, the tool loop must immediately return `{ status: "blocked", reason: "user_action_required", url }` and surface the **Take Over** action instead of burning tokens retrying.
3. **Step Cap:** Enforce a hard maximum of **10 browser tool steps** per user turn (configurable in Settings → MCP Servers → Local Browser).
4. **Hardened `WebView` Baseline:**
   * `allowFileAccess = false`, `allowContentAccess = false`, `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`.
   * `mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW`.
   * Do **not** expose any arbitrary `addJavascriptInterface` bridge to page scripts.
   * Run DOM extraction/actions via scoped, ephemeral `evaluateJavascript(...)` calls only.
   * Intercept non-HTTP(S) schemes (`intent://`, `tel://`, `mailto://`) and external app links via `shouldOverrideUrlLoading`.
   * Guard `BackHandler` cleanly against rapid back presses and set dark-mode hints so sheets don't flash white in Dark Mode.
5. **Ephemeral vs. Persistent Cookies:** Default to clearing cookies/DOM storage when the sheet is explicitly closed, with a simple opt-in toggle in Settings if the user wants to keep logins for the current session.

---

## 5. Ready-to-Paste Prompt for Antigravity

Copy and paste this into Antigravity after `MVP_DELTAS.md` is complete:

```text
Read `docs/MVP_DELTAS2.md`. Implement ONLY the built-in on-device `WebView` browser MCP toolset (`mcp://device.browser`) described there.
Do NOT bundle Chromium, Node, Python, proot, or any Android AccessibilityService.
Do NOT rewrite existing chat, task, or settings screens.

Follow these strict rules:
1. Build the `WebView` controller and `mcp://device.browser` tool definitions first (`browser_open`, `browser_read_dom`, `browser_click`, `browser_type`, `browser_screenshot`).
2. Wire the visible `ModalBottomSheet` with the "Agent is browsing" pill, "Take Over" / "Resume Agent" controls, and "Stop & Close".
3. Enforce per-domain approval, the 10-step cap, CAPTCHA/login hard stops, and all hardened `WebView` settings listed in Section 4.
4. Keep `WorkManager` background tasks strictly blocked from invoking this interactive browser (return `requires_foreground`).
5. After implementation, run `./gradlew compileDebugKotlin` to verify zero errors.
```