# Agent Mesh

Agent Mesh is a private Android AI workspace for cloud models with your own API key and for models that run completely offline on your phone. It adds AI image generation, device folder workspaces (`AGENTS.md`), native MCP tools, a visible in-app browser tool, and flexible scheduled tasks. There is no account and no developer server: data stays on your device, and requests go directly to the providers you configure.

Website: [agentmesh.webjected.com](https://agentmesh.webjected.com) · Privacy policy: [agentmesh.webjected.com/privacy](https://agentmesh.webjected.com/privacy)

<img src="docs/images/screenshot-chat.webp" alt="Agent Mesh chat screen with two web-fetch tool calls and the answer" width="320">

## Features

- **Your own API keys.** OpenRouter (including 1-tap sign-in with OAuth PKCE), Anthropic Claude, Google Gemini, OpenAI, and OpenAI- or Anthropic-compatible servers such as Ollama, LiteLLM, or vLLM.
- **On-device offline models.** Download ungated LiteRT-LM models (such as Qwen 2.5 1.5B) or import your own `.litertlm` files and chat with no network connection.
- **AI image generation & editing.** Generate and refine images inline in chat on capable Gemini, OpenAI, and OpenRouter models, with fullscreen zoom, gallery export, and RAM-only Incognito isolation.
- **Device folder workspaces.** Attach a device folder with Read-Only or Read & Write controls, `AGENTS.md` instruction loading, and inline approval before every write.
- **MCP tools.** Remote MCP servers (Streamable HTTP and SSE) and built-in tools for time, read-only web fetch (asks once or per chat, and is chosen per planned task), sandboxed files, Android calendar, and planned tasks.
- **In-app browser tool.** The model can open and read web pages in a visible WebView. It asks before opening a new domain, blocks private network access, never types into password fields, and lets you take over at any time.
- **Flexible scheduled tasks.** Background tasks via WorkManager (one-time, hourly, daily, weekly, monthly) with run logs, notifications, and a built-in MCP tool so the AI can schedule tasks for you.
- **Privacy & safety by design.** API keys and tokens are encrypted with AES-256-GCM (Google Tink + Android Keystore), Incognito mode protects against screenshots and sensitive clipboard previews, built-in **Report AI output** action, JSON export, rolling `.zip` backups, and one-step wipe.

## Building

Requirements: Android Studio with JDK 17 and the Android SDK for API 37. The app runs on Android 8.0 (API 26) and later.

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest
```

Release builds read signing settings from a local `keystore.properties`, which is not part of the repository.

## Bug reports

Bug reports are welcome. Please [open an issue](../../issues) and include:

- app version (menu → About) and Android version
- device model
- the provider or model involved, if relevant
- steps to reproduce, what you expected and what happened

Please don't include API keys, tokens or private conversation content.

## Pull requests

This project does not accept pull requests. Ideas and suggestions are welcome as issues.

## License & Trademarks

Copyright © 2026 Henri Podolski.

- **License:** Agent Mesh is free software licensed under the **GNU General Public License v3.0 or later (`GPL-3.0-or-later`)**. See [LICENSE](LICENSE) for the full text.
- **Irrevocability:** Versions published under the GNU GPL v3.0 or later remain permanently under the GPL for all recipients (GPLv3 §§ 2, 10).
- **Trademarks (GPLv3 §7(e)):** The name **"Agent Mesh"** and the **Agent Mesh logo / app icon** are expressly excluded from the GPL license grant. Forks and modified distributions must use a distinct name, logo, and application ID. See [TRADEMARKS.md](TRADEMARKS.md).
- **Google Play Billing Library:** The optional tip jar uses Google's proprietary `com.android.billingclient:billing-ktx` library (Android Software Development Kit License Agreement). See [NOTICE](NOTICE) for the GPLv3 Section 7 additional linking permission for Google Play builds.
