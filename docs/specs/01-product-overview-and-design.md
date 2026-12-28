# Product Overview, Design System & Platform Principles

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Product Overview

**Agent Mesh** is a native Android AI workspace built with **Jetpack Compose**, **Material 3 Expressive**, **Hilt**, **Room**, **WorkManager**, and **LiteRT-LM** (`com.webjected.agentmesh`, `minSdk = 26`, `targetSdk = 37`, `compileSdk = 37`).

It combines a calm, editorial chat experience with:
* **BYOK (Bring Your Own Key)** cloud and self-hosted AI providers
* **On-device local LLM inference** (offline capable via LiteRT-LM)
* **Inline AI image generation & conversational editing**
* **Attached device folder workspaces** (`AGENTS.md` + scoped SAF tools)
* **MCP (Model Context Protocol)** remote and built-in local tool execution
* **Visible on-device `WebView` browser MCP**
* **Flexible scheduled background tasks** (`WorkManager`)

---

## 2. Core Architectural Principles

* **Local-First, Zero Proprietary Backend:** All chat threads, API keys, MCP configurations, local models, and task histories stay strictly on-device (Room + DataStore + Tink AEAD / Android Keystore). Requests go directly to the providers or servers configured by the user.
* **Offline Graceful Degradation:** When offline (or in simulated Offline Mode), cloud BYOK models clearly surface unreachable status with a one-tap **Switch model** action, while on-device local models and reachable LAN/local MCP tools remain active.
* **Lifecycle & Process-Death Resilience:** Active navigation state, selected thread, OpenRouter OAuth sessions, camera capture state, folder reconnect flows, and in-flight background generations survive configuration changes and Android process recreation without silent data loss.
* **Smooth 60/120fps Runtime:** UI state mapping and long Markdown/code parsing are offloaded off the main thread, rapid streaming token updates are coalesced, device memory checks are cached, and list items use stable keys for smooth scrolling.

---

## 3. Visual & Interaction Design System

* **Visual Reference:** [`docs/design/agent_mesh_android_m3_prototype.html`](../design/agent_mesh_android_m3_prototype.html).
* **Palette & Theme (`AgentMeshTheme`):** Editorial **"Alabaster & Glacier"** Material 3 palette with tonal surface elevation (`surfaceContainerLow`–`surfaceContainerHighest`), Android system typography, and opt-in Material You Dynamic Color (default `OFF` to preserve the Glacier palette).
* **Theme Consistency:** All screens, bottom sheets (including the composer `+` Attachment Sheet), and dialogs compose inside `AgentMeshTheme`, with dark-mode launch styling to prevent white flashes on cold start.
* **Adaptive Layouts:**
  * Compact phones, landscape orientations, foldables, and tablets are first-class layouts.
  * Expanded displays (`≥ 840dp`) render a permanent navigation drawer alongside comfortable max-width editorial framing for chats, composer, Settings, and Planned Tasks.
* **Motion, Insets & Ergonomics:**
  * Restrained destination crossfades and purposeful transitions without layout jumps.
  * Full **edge-to-edge** rendering with proper status bar, navigation bar, and **IME (keyboard)** insets across screens, modal sheets, and fullscreen viewers.
  * Native Android **Predictive Back** support (closing drawers and returning from secondary screens to chat rather than exiting the app unexpectedly).
  * Subtle tactile haptic feedback on key actions (send/stop, copy, tool approvals, and destructive confirmations).

---

## 4. Accessibility & Internationalization

* **Accessibility:**
  * Minimum `48.dp` touch targets on all actions, steppers, and dismissal controls.
  * WCAG AA color contrast in both Light and Dark themes (including success badges, critical context pills, and syntax highlighting).
  * Full-row TalkBack switch/checkbox semantics, section headings, live-region announcements, and localized `contentDescription` labels.
  * Zero clipping or overlap up to **200% font scale** (system font scale combined with in-app prose font scale `0.9x`–`1.3x`).
* **12-Locale Internationalization (`locales_config.xml`):**
  * Context-aware translations (including proper plurals, locale-formatted dates/schedules, and localized default system prompt) across all 12 supported locales: `en-US`, `de-DE`, `es-419`, `fr-FR`, `hi-IN`, `id`, `it-IT`, `ja-JP`, `ko-KR`, `pt-BR`, `ru-RU`, `zh-CN`.
  * Supports Android 13+ system **Per-App Language** switching with immediate UI updates.
