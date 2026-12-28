# Rich Response Blocks & Rendering

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Markdown Engine

* **CommonMark + GitHub Flavored Markdown (GFM):** Supports headings, nested lists, task lists, blockquotes, bold/italic/strikethrough, clickable links, inline code, tables, and horizontal rules.
* **Literal Angle-Bracket & HTML Preservation:** Generic type syntax (such as `List<String>`) and inline HTML snippets are preserved faithfully rather than stripped from rendered prose.
* **Off-Main-Thread Parsing:** Long Markdown documents and syntax highlighting work are prepared off the main thread to preserve 60/120fps scrolling and streaming responsiveness.

---

## 2. Code Blocks

* Framed `12.dp` container with a `surfaceContainer` header displaying:
  * Detected language label
  * One-tap **Copy** button (morphs to a checkmark for 2 seconds with haptic confirmation)
  * **Fullscreen Expand** button opening a dedicated edge-to-edge dialog (with system bar insets) for reading wide snippets comfortably on phones
* Horizontal scrolling and WCAG AA–compliant syntax highlighting across Light and Dark themes.

---

## 3. Data Tables

* Horizontally scrollable GFM tables with a sticky header row.
* **Fullscreen Expand** action for inspecting wide datasets without line-wrapping distortion.

---

## 4. Thinking / Reasoning Accordion

* Collapsible `surfaceContainerLow` card for models emitting reasoning/thinking tokens (Claude Extended Thinking, OpenAI reasoning models, etc.).
* Shows a live wavy progress indicator and elapsed seconds (`thinkingSeconds`) while reasoning streams, then collapses cleanly once final prose begins.
* Users can expand or collapse reasoning traces at any time after completion.

---

## 5. Inline MCP Tool Execution Cards

* Collapsible inline cards rendered inside the assistant turn for every MCP invocation:
  * Server URI and tool name (e.g., `mcp://github · list_open_prs`, `mcp://device.browser · browser_click`, `mcp://android.builtin/attached-folder · folder_read`).
  * Status indicator (*Running*, *Success*, *Blocked*, *Denied*, *Error*) and execution duration (`ms`).
  * Expandable payload drawer displaying formatted JSON **Arguments** and **Result**.
* Inline confirmation cards appear directly in the stream whenever a tool requires user approval (with explicit destructive warnings for delete/overwrite actions and external-server notices for web fetches).

---

## 6. Actionable Inline Error Cards

* Failed turns, missing provider setups, rate limits (HTTP 429), tool-unsupported models, and interrupted local/cloud generations render plain-language error cards instead of dead-end messages.
* Persists structured recovery targets (`errorActionType` / `errorActionTarget` via `ErrorAction`) rendered as primary one-tap recovery buttons:
  * `OPEN_BYOK_PROVIDERS` (**Connect Provider** / **AI Providers**)
  * `OPEN_MODEL_SELECTOR` (**Switch Model**)
  * `OPEN_LOCAL_MODELS` (**Manage Local Models**)
  * `OPEN_MCP_SERVERS` (**Configure MCP**)
* Provider HTTP 429 quota/rate-limit payloads surface the provider's own explanation when available (falling back to plain-language retry guidance otherwise).
