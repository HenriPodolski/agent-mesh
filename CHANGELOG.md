# Changelog

All notable user-facing changes to **Agent Mesh** are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.1.0] - 2026-12-24

### Added
- Added inline **AI image generation** in chat for capable models across OpenRouter (auto-detected via output modalities), Google Gemini AI Studio (native Gemini image models and Imagen), and OpenAI / OpenAI-compatible image endpoints (`/images/generations` and `/images/edits`), complete with an **Image** badge and filter in the Model Selector, a compact aspect-ratio & output-toggle pill in the composer for image-capable models, bounded conversational follow-up editing, a fullscreen pinch-to-zoom viewer, **Save to Gallery**, **Share**, strict RAM-only handling in Incognito chats, and an upfront choice before creating backups to include or exclude generated images (plus an Auto-Backup setting).
- Added **Add Folder** to the chat composer `+` menu so you can attach a device folder to any chat with an upfront Workspace Trust prompt (Read & Write or Read-Only), live file read/search/write/edit/delete tools with inline write approvals, automatic `AGENTS.md` instruction loading, a folder inspector sheet, and one-tap model-switch suggestions when using models without tool calling.
- Added a flexible date, time, and recurrence picker for Planned Tasks supporting one-time runs, custom hourly/daily/weekly/monthly intervals (such as Monday & Wednesday every 2 weeks), optional end dates, live next-run previews, full searchable model selection matching the chat top bar, and editing or deleting existing tasks.
- Added a built-in **Planned Tasks** MCP tool so language models in chat can list, create, schedule, update, pause/resume, and delete background Planned Tasks on your behalf.

### Changed
- Tightened on-device local model RAM guardrails: corrected Qwen 2.5 1.5B memory metadata (`Q8`, `2.0 GB RAM`), blocked downloading, loading, or running local models with insufficient device RAM, added explicit confirmation warnings and reduced context length (`2048` tokens) on **Low RAM** devices, and added a confirmation dialog before deleting downloaded local models.
- Hourly Planned Tasks now run around the clock instead of stopping at midnight until the next start time. If you have hourly tasks, expect overnight runs; pause a task or pick another schedule to avoid them.
- **Wipe All Local Data** now also deletes downloaded on-device models, agent sandbox files, chat photos, generated images, browser data, and folder permissions, and the confirmation says so.
- **Regenerate** and **Retry** now appear only on the latest answer, so an earlier answer can no longer discard the rest of the chat; older answers keep Copy and Share.
- An on-device model that cannot run now shows an error with **Retry** and **Switch model** instead of your message silently going to a cloud model.
- Schedules, dates, and next-run times of Planned Tasks now follow the format of your app language, and the built-in system prompt is written in that language; prompts you wrote yourself stay as they are.
- Rewrote unclear and literally translated texts in all 12 languages so they say what a setting does: for example, **BYOK Providers** is now **AI Providers**, **Context Limit** is **Chat Memory**, **Simulate Offline Mode** is **Offline Mode**, a custom endpoint is **Custom server**, and tool servers ask when the AI should check with you first (**Before changes**, **Always**, or **Never**).
- Editing a message now warns that all later messages in the chat will be deleted, and tools that can delete or overwrite data say so before you allow them.
- Connection, sign-in, download, and backup errors now say in plain words what went wrong and what to do.
- Unreachable MCP servers no longer hold up a reply: after about 3 seconds the chat continues with the server's last known tools and a short notice.

### Fixed
- Fixed photos being forgotten after the first answer; follow-up questions, **Regenerate**, and **Edit** now include the chat's most recent photo. A reduced copy is kept inside the app, left out of backups, deleted with the chat, and never saved in Incognito.
- Fixed chat search failing or crashing depending on chat titles.
- Fixed editing or pausing a Planned Task erasing its run history.
- Fixed a possible crash when memory ran low or the model changed during an on-device reply, and an already loaded model being refused for low RAM.
- Fixed on-device models being misjudged for RAM on devices using a decimal comma.
- Fixed edits to files in an attached folder damaging text that is not UTF-8, and new files getting a wrong extension.
- Fixed model servers and MCP servers on your local network being unavailable without internet, and the app sometimes not noticing that the connection was lost.
- Fixed MCP tool actions possibly running twice after an error, and **Stop** not interrupting a waiting MCP server.
- Fixed newer Claude models rejecting requests with **Extended Thinking**, OpenAI reasoning models rejecting requests or running out of output, and replies failing on some OpenAI-compatible servers.
- Fixed tapping the reply notification of an Incognito chat opening an empty chat.
- Fixed text such as `List<String>` and HTML disappearing from answers.
- Fixed rate-limit errors (HTTP 429) hiding the provider's own explanation; the chat error card now shows quota details such as an exhausted free tier.
- Fixed interrupted chat replies after low-memory app kills, ANRs, or `OutOfMemoryError` appearing blank or silently stopped; chats now show an actionable error notice explaining the interruption with quick **Switch model** and **Retry** actions.
- Fixed pressing the Android system Back button on **Planned Tasks**, **Settings**, **About**, or with the navigation drawer open closing the app instead of closing the drawer or returning to chat.
- Fixed English text appearing when the app is set to another language: all 12 languages now cover every screen, message, error, notification, and screen-reader label, and the text switches as soon as you change the language.
- Fixed chat auto-scrolling and the **Jump to bottom** button snapping back or stopping short on tall messages during streaming and idle states.
- Fixed the **Stop** button not reliably interrupting active cloud or local model responses, and added an inline **Edit prompt** action alongside unlocking message editing immediately after stopping (including in Incognito chats).
- Fixed the chat prompt input keyboard showing a Send action instead of a Newline key; Enter now inserts a new line while the send button submits the prompt.
- Fixed gated Hugging Face model downloads failing with fine-grained access tokens by preserving auth headers safely across Hugging Face redirects, flushing tokens before starting downloads, updating the Llama 3.2 3B repository URL, and adding inline **Verify access** and **Accept license** actions with detailed diagnostics.
- Fixed custom MCP servers showing raw internal IDs instead of their display names in the Planned Tasks editor and task cards.
- Fixed the attachment bottom sheet (Photos, Camera, Document) opened from the composer `+` button not following the app's active theme (e.g., rendering in light mode when the app was set to dark mode).
- Fixed single-line text inputs expanding to two lines on focus by enforcing single-line placeholders and labels, tightening overly long hints, and moving secondary guidance to supporting helper text.
- Corrected the About text: chats are stored on your device, and it is the API keys that are encrypted.
- Fixed failed Planned Tasks showing a green status in the run log, and **New Task** having no screen-reader label.

### Security
- API keys are no longer forwarded when a server redirects to a different host or to an unencrypted connection.
- Unencrypted HTTP is now limited to addresses that are really on your local network; public IPv6 and number-only addresses are refused.

## [1.0.1] - 2026-12-21

### Changed
- Updated app launcher icon and localized Google Play Store screenshots and graphics.

### Fixed
- Fixed in-app browser tool behavior and session handling.

## [1.0] - 2026-12-18

### Added
- Initial release of Agent Mesh for Android with BYOK cloud providers, on-device LiteRT-LM models, MCP tools, in-app browser tool, scheduled tasks, and encrypted local storage.
