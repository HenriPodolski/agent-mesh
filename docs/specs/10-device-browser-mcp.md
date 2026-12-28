# On-Device WebView Browser MCP (`mcp://device.browser`)

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Scope & Architecture

Agent Mesh exposes a lightweight, **on-device, visible `WebView` browser** as a built-in MCP server (`mcp://device.browser`)—with no bundled Chromium, no Node/Python runtime, no `proot`, and no Android `AccessibilityService`.

* **On-Demand Lifecycle:** Instantiates the `WebView` only when a browser tool is called or the user opens the live sheet. Live `WebView` instances are never embedded inside `LazyColumn` chat items.
* **Foreground Interactive Only:** Strictly designed for active chat sessions where the user can supervise navigation. `WorkManager` background Planned Tasks are blocked from silently running interactive `WebView` browsing; any background attempt returns a structured `requires_foreground` error and posts a notification to run manually.

---

## 2. Internal MCP Tool Surface (`mcp://device.browser`)

| Tool Name | Arguments | Returns | Notes |
| :--- | :--- | :--- | :--- |
| `browser_open` | `url: String` | `{ url, title, status }` | Public HTTPS only; triggers per-domain approval if the origin is not yet trusted. |
| `browser_read_dom` | `maxChars: Int = 8000` | `{ url, title, snapshot }` | Extracts a compact, distilled accessibility/DOM text snapshot with stable element refs (avoids dumping raw HTML into token budgets). |
| `browser_click` | `ref: String` | `{ url, title, status }` | Clicks an interactive element matching a `ref` from the latest `browser_read_dom` snapshot. |
| `browser_type` | `ref: String, text: String, submit: Boolean = false` | `{ url, title, status }` | Types text into an input field; blocked on sensitive password/payment fields unless the user takes over. |
| `browser_screenshot` | `fullPage: Boolean = false` | `{ mimeType, base64 }` | Captures the visible viewport for vision-capable models (resized/compressed to control token cost). |

---

## 3. Visible UX & User Controls

* **Live Status Pill:** Whenever `mcp://device.browser` is active, displays a compact `primaryContainer` **"Agent is browsing · `<domain>`"** pill anchored above the composer or top bar. Tapping opens the live `WebView` sheet.
* **Live `WebView` Bottom Sheet:** Full-height `ModalBottomSheet` displaying the live page, read-only URL bar, back/reload controls, and two primary controls:
  * **Take Over:** Immediately pauses the agent tool loop and hands touch control to the user (for logins, 2FA, or CAPTCHAs), switching to a **Resume Agent** action when ready.
  * **Stop & Close:** Aborts the active tool call, destroys the `WebView` instance, and clears temporary session data.
* **Inline MCP Tool Cards:** Each browser action renders as a standard collapsible MCP card (`mcp://device.browser · browser_click`) with domain, status, latency, and expandable arguments/result.

---

## 4. Security & Reliability Guardrails (Mandatory)

1. **Per-Domain Permission Prompt:** On first navigation to any new origin (`scheme + host`), shows an inline confirmation card (*Allow Once* / *Allow for Session* / *Deny*) to limit prompt-injection navigation onto unintended sites.
2. **Hard Stop on CAPTCHA / Login / Password Gates:** Upon detecting a CAPTCHA challenge, login wall, or password input, immediately returns `{ status: "blocked", reason: "user_action_required", url }` and surfaces **Take Over** rather than retrying.
3. **Configurable Step Cap:** Enforces a hard maximum of `browserMaxSteps` browser tool steps per turn (default `10`, configurable `1..30` in Settings).
4. **Hardened `WebView` Baseline:**
   * `allowFileAccess = false`, `allowContentAccess = false`, `allowFileAccessFromFileURLs = false`, `allowUniversalAccessFromFileURLs = false`.
   * `mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW`.
   * Zero `addJavascriptInterface` bridges exposed to page scripts; DOM extraction and actions execute via scoped, ephemeral `evaluateJavascript(...)` calls only.
   * Intercepts non-HTTP(S) schemes (`intent://`, `tel://`, `mailto://`) and external app links in `shouldOverrideUrlLoading`.
   * Restricts both main-frame navigation and subresources to public HTTPS hosts, blocking local/LAN SSRF and private network access.
   * Guards back navigation cleanly and applies dark-mode hints to prevent white flashes in Dark Mode.
5. **Cookie & Incognito Isolation:** Clears cookies and DOM storage by default when the sheet is closed, with an opt-in `browserPersistSessionCookies` toggle in Settings (forced OFF with mandatory clearing in Incognito chats).
