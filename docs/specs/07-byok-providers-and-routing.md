# Model Routing & Cloud AI Providers (BYOK)

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Unified Model Selector (`ModelSelectorSheet`)

* Triggered from the centered **Model Selector Pill** in the chat top app bar (and reused inside the Planned Tasks editor).
* Groups **Cloud (AI Providers / BYOK)** and **On-Device (Local)** models cleanly.
* Includes:
  * Real-time search bar across provider and model IDs/names
  * Horizontal per-provider filter chips plus an **Image** filter chip
  * Active model pinned to the top of its section
  * Session toggles for **Extended Thinking** and **MCP Tools**

---

## 2. Supported AI Providers (BYOK)

* **OpenRouter:**
  * **1-Tap OpenRouter OAuth PKCE (`OpenRouterOAuthManager`):** Official RFC 7636 S256 browser sign-in flow redirecting back to `agentmesh://oauth/openrouter` and exchanging the code for a user-scoped API key stored in `TinkKeyVault`.
  * Manual API key entry is also supported.
  * Automatic model catalog fetching including `architecture.output_modalities` for image-capable model detection.
* **Anthropic (Claude):** Native Messages API adapter with Extended Thinking compatibility across newer Claude models.
* **Google Gemini AI Studio:** First-class preset (`https://generativelanguage.googleapis.com/v1beta/openai` for chat/streaming plus native `/v1beta` derivation for Gemini native image and Imagen models).
* **OpenAI:** Chat Completions / Responses compatibility including reasoning models and image endpoints (`/images/generations`, `/images/edits`).
* **Custom Server (OpenAI- or Anthropic-Compatible):**
  * Supports self-hosted Ollama, LiteLLM, vLLM, and reverse proxies.
  * **Detect & Connect (`EndpointAutoDetector`):** Normalizes URL schemes (enforcing public HTTPS while allowing LAN cleartext), probes OpenAI-compatible `/models` first with automatic fallback to native Anthropic Messages API, resolves canonical base URLs, infers human-readable labels, and fetches live model catalogs.
* **Provider Lifecycle:**
  * Add, edit (pre-filled URL, masked key status, custom model ID, networking switches), test connection (latency + live model fetch), and delete (purges Room config and API key from `TinkKeyVault`).

---

## 3. Networking, LAN Access & Error Recovery

* **Per-Provider Networking Switches:**
  * **Allow self-signed TLS (LAN only):** Permits self-signed certificates strictly for local network endpoints; public domains never bypass certificate verification.
  * **Force HTTP/1.1:** Avoids HTTP/2 stream resets on long-context reverse proxies.
* **Android 17 Local Network Permission:** When connecting to or chatting with a LAN server (such as Ollama or LiteLLM) on Android 17+, prompts for Android's required **Nearby devices** / local network access and explains how to grant it if denied.
* **Offline Routing Banner:**
  * When offline (or when Offline Mode is enabled) and a cloud model is selected, displays a clear warning that the selected cloud model is unreachable offline with a one-tap **Switch model** action.
  * When an on-device or reachable LAN model is selected while offline, displays a calm status banner without blocking LAN or local requests.
  * Local models that fail to run never silently fall back to a cloud model without user visibility; they surface an actionable error card with **Retry** and **Switch model**.
* **Quota & Rate-Limit Diagnostics:** HTTP 429 responses surface the provider's own quota/tier message when returned by the API.
