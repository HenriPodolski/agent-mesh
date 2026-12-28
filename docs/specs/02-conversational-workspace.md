# Conversational Workspace & Thread Management

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Empty State & First-Run Onboarding

* **Top Bar:** Centered unified **Model Selector Pill** in `CenterAlignedTopAppBar`, navigation drawer trigger (on compact widths), and **Incognito / Ephemeral Chat** toggle.
* **No Model Configured (First-Run Setup):** When no AI provider or on-device model is available yet, the empty chat screen hides the prompt input and displays three direct setup cards in order:
  1. **Open Settings**
  2. **Connect with OpenRouter** (one-tap OAuth PKCE sign-in)
  3. **Download on-device model** (direct download of an ungated LiteRT-LM model with live progress)
* **Ready Empty State:** Once at least one model is available, displays a personalized greeting and 3–4 starter prompt chips alongside the active composer.

---

## 2. Message Layout & Composer Ergonomics

* **User Messages:** Right-aligned `primaryContainer` (`18.dp` radius) bubbles capped at 82% viewport width, displaying attached file/photo chips above the prompt text.
* **AI Responses:** Full-bleed editorial layout on the primary `surface` canvas (no outer bubble) to maximize reading width for prose, code blocks, data tables, and generated images.
* **Composer Keyboard & Input Hygiene:**
  * Soft keyboard uses a **Newline** Enter key so multi-line prompts are easy to compose; sending happens via the explicit **Send** button.
  * Text fields across dialogs and forms use single-line stable labels and placeholders (`AgentMeshOutlinedTextField`, `maxLines = 1`, `softWrap = false`) with secondary guidance in `supportingText`, preventing vertical expansion jitter on focus.

---

## 3. Streaming, Scroll Policy & Lifecycle Reliability

* **Token Streaming & Telemetry:** Token-by-token streaming with subtle fade-in (`120ms`), coalesced UI updates, and a live telemetry footer (`tok/s`, backend/CPU-fallback indicators).
* **Decoupled Foreground Execution:** Active generations stream directly into Room via a decoupled `ForegroundService`/worker so switching apps or Activity recreation never drops or prematurely aborts replies.
* **Ongoing Live Status Notification:** Displays an ongoing Android notification (supporting **Live Updates** on supported APIs) showing active generation status and deep-linking directly back to the active thread (including Incognito) or a pending MCP approval prompt.
* **Bottom-Anchor Scroll-Yield (`ChatScrollPolicy`):**
  * Anchors auto-follow and **Jump to bottom** to a `1.dp` sentinel item (`__chat_bottom_anchor__`) paired with `NestedScrollConnection` drag detection.
  * Auto-scrolling yields immediately when the user drags upward and surfaces a floating **Jump to bottom** pill; tall streaming or idle messages never snap backward or stop short.
* **Reliable Stop & Immediate Edit (`StreamLifecyclePolicy`):**
  * During active generation, the **Send** button morphs into a tactile **Stop** button; tapping aborts the HTTP stream, waiting MCP tool call, or local LiteRT-LM inference immediately.
  * `NonCancellable` stream finalization guarantees aborted cloud, local, and Incognito turns commit partial output (`status = "ABORTED"`) and clear active stream state without racing newly launched turns (`clearIfMatching`).
  * Stopping displays an inline **Edit prompt** action and immediately unlocks user message editing (including Incognito edit & branch).
* **Interrupted-Stream Recovery:** If Android kills the app mid-generation (low RAM / OOM / ANR), reopening the thread preserves partial output and shows an actionable interruption notice with **Switch model** and **Retry** actions instead of a blank message or infinite spinner.

---

## 4. Conversation & Message Actions

* **Message Action Bar** under completed AI turns:
  * **Copy Markdown**
  * **Regenerate** / **Retry** — shown only on the **latest** AI answer so earlier turns cannot silently discard subsequent chat history.
  * **Share**
  * **Report AI output** — lets the user pick a reason, optionally include the reported reply (with common API key formats automatically redacted), and send via email or copy to clipboard.
  * **More:** *Select Text*, *Export Thread as `.md`*.
* **Edit & Branch (User Messages):** Long-pressing or tapping *Edit* on a user message warns that all subsequent messages in the chat will be deleted, then edits the prompt and regenerates from that point (supported in both persisted and Incognito threads, preserving the chat's latest photo context).

---

## 5. History Drawer & Full-Text Search

* **Navigation Surface:** `ModalNavigationDrawer` on compact displays; permanent navigation drawer on expanded displays (`≥ 840dp`).
* **Instant Full-Text Search:** Room `@Fts4` index (`messages_fts`) backing instant local search across conversation titles and message bodies, hardened against special FTS query characters in titles.
* **Organization & Badges:**
  * **Pinned** section at top, followed by chronological groups (*Today*, *Yesterday*, *Previous 7 Days*, and older).
  * Automatic thread title generation after Turn 1.
  * Visual badges for `Scheduled` (Planned Task output) and attached device folder threads.
* **Thread Actions:** Long-press / overflow actions for **Pin**, **Rename**, and **Delete** (with an explicit confirmation dialog before deletion, also cleaning up associated chat photos, generated images, and unshared folder grants).
* **Navigation Links:** Direct entries to **Planned Tasks**, **Settings**, and **About**.
