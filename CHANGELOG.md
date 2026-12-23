# Changelog

All notable user-facing changes to **Agent Mesh** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added
- Added inline **AI image generation** in chat for capable models across OpenRouter (auto-detected via output modalities), Google Gemini AI Studio (native Gemini image models and Imagen), and OpenAI / OpenAI-compatible image endpoints (`/images/generations` and `/images/edits`), complete with an **Image** badge and filter in the Model Selector, a compact aspect-ratio & output-toggle pill in the composer for image-capable models, bounded conversational follow-up editing, a fullscreen pinch-to-zoom viewer, **Save to Gallery**, **Share**, strict RAM-only handling in Incognito chats, and an upfront choice before creating backups to include or exclude generated images (plus an Auto-Backup setting).
- Added **Add Folder** to the chat composer `+` menu so you can attach a device folder to any chat with an upfront Workspace Trust prompt (Read & Write or Read-Only), live file read/search/write/edit/delete tools with inline write approvals, automatic `AGENTS.md` instruction loading, a folder inspector sheet, and one-tap model-switch suggestions when using models without tool calling.
- Added a flexible date, time, and recurrence picker for Planned Tasks supporting one-time runs, custom hourly/daily/weekly/monthly intervals (such as Monday & Wednesday every 2 weeks), optional end dates, live next-run previews, full searchable model selection matching the chat top bar, and editing or deleting existing tasks.
- Added a built-in **Planned Tasks** MCP tool so language models in chat can list, create, schedule, update, pause/resume, and delete background Planned Tasks on your behalf.

### Changed
- Tightened on-device local model RAM guardrails: corrected Qwen 2.5 1.5B memory metadata (`Q8`, `2.0 GB RAM`), blocked downloading, loading, or running local models with insufficient device RAM, added explicit confirmation warnings and reduced context length (`2048` tokens) on **Tight RAM** devices, and added a confirmation dialog before deleting downloaded local models.

### Fixed
- Fixed rate-limit errors (HTTP 429) hiding the provider's own explanation; the chat error card now shows quota details such as an exhausted free tier.
- Fixed interrupted chat replies after low-memory app kills, ANRs, or `OutOfMemoryError` appearing blank or silently stopped; chats now show an actionable error notice explaining the interruption with quick **Switch model** and **Retry** actions.
- Fixed pressing the Android system Back button on **Planned Tasks**, **Settings**, **About**, or with the navigation drawer open closing the app instead of closing the drawer or returning to chat.
- Fixed untranslated English labels in the **Local On-Device Models** sheet, **Model Selector**, relative thread timestamps (e.g., `"3m ago"`), and History Drawer actions (`"Thread actions"`, `"Clear search"`) across all 12 app locales.
- Fixed chat auto-scrolling and the **Jump to bottom** button snapping back or stopping short on tall messages during streaming and idle states.
- Fixed the **Stop** button not reliably interrupting active cloud or local model responses, and added an inline **Edit prompt** action alongside unlocking message editing immediately after stopping (including in Incognito chats).
- Fixed the chat prompt input keyboard showing a Send action instead of a Newline key; Enter now inserts a new line while the send button submits the prompt.
- Fixed gated Hugging Face model downloads failing with fine-grained access tokens by preserving auth headers safely across Hugging Face redirects, flushing tokens before starting downloads, updating the Llama 3.2 3B repository URL, and adding inline **Verify access** and **Accept license** actions with detailed diagnostics.
- Fixed custom MCP servers showing raw internal IDs instead of their display names in the Planned Tasks editor and task cards.
- Fixed the attachment bottom sheet (Photos, Camera, Document) opened from the composer `+` button not following the app's active theme (e.g., rendering in light mode when the app was set to dark mode).
- Fixed single-line text inputs expanding to two lines on focus by enforcing single-line placeholders and labels, tightening overly long hints, and moving secondary guidance to supporting helper text.

## [1.0.1] - 2026-12-21

### Changed
- Updated app launcher icon and localized Google Play Store screenshots and graphics.

### Fixed
- Fixed in-app browser tool behavior and session handling.

## [1.0] - 2026-12-18

### Added
- Initial release of Agent Mesh for Android with BYOK cloud providers, on-device LiteRT-LM models, MCP tools, in-app browser tool, scheduled tasks, and encrypted local storage.
