# Agent Mesh

Agent Mesh is an Android AI client for cloud models with your own API key and for models that run on your phone. It adds MCP tools, an in-app browser tool and scheduled tasks. There is no account and no developer server: data is stored on the device, and requests go directly to the providers you configure.

Website: [agentmesh.webjected.com](https://agentmesh.webjected.com) · Privacy policy: [agentmesh.webjected.com/privacy](https://agentmesh.webjected.com/privacy)

<img src="docs/images/screenshot-chat.webp" alt="Agent Mesh chat screen with two web-fetch tool calls and the answer" width="320">

## Features

- **Your own API keys.** OpenRouter (including sign-in with OAuth PKCE), Anthropic, Google Gemini, OpenAI, and OpenAI- or Anthropic-compatible servers such as LiteLLM, Ollama or vLLM.
- **On-device models.** Download or import LiteRT-LM models and run them without a network connection.
- **MCP tools.** Remote MCP servers (Streamable HTTP and SSE) and built-in tools for time, web fetch, sandboxed files and the Android calendar. Write actions can require approval.
- **In-app browser tool.** The model can open and read web pages in a visible WebView. It asks before opening a new domain and does not type into password fields.
- **Scheduled tasks.** Prompts that run in the background with WorkManager and report results as a notification and in a thread.
- **Your data.** JSON export, daily backups to a folder you choose, and a one-step wipe of all app data. API keys and tokens are encrypted with AES-256-GCM (Google Tink, Android Keystore).

## Building

Requirements: Android Studio with JDK 17 and the Android SDK for API 37. The app runs on Android 8.0 (API 26) and later.

```sh
./gradlew assembleDebug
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

## Copyright

Copyright © 2026 Henri Podolski. All rights reserved.
