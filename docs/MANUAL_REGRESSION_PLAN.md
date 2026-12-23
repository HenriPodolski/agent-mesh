# Agent Mesh — Manual Regression Plan

> **Living Document:** Update this plan whenever a feature, setting, schema migration, or UI surface is added, modified, or removed.
> **Last Updated:** MVP + `MVP_DELTAS1.md` (Rows 1–9) + `MVP_DELTAS2.md` (`mcp://device.browser`) + About/Privacy Policy/Play Billing + Flexible Planned Tasks & Built-in Planned Tasks MCP + Chat Scroll/Stop/Composer & HF Auth Fixes + Attached Device Folder Workspace (`+ → Add Folder` & `AGENTS.md`) + Inline Chat Image Generation & Optional Backup Bundling + Code Review Fixes (REG-73 to REG-84) + Full Translation & Plain Wording (REG-85 to REG-88).
> **Target Package:** `com.webjected.agentmesh` (Room DB v6, `minSdk 26`, `targetSdk 37`).

---

## Pre-Test Setup & Environment Matrix

- [ ] **Fresh install** (clear app data / uninstall first) AND **Upgrade install** (upgrade from previous DB version to verify non-destructive Room migrations `1→2→3→4→5→6`).
- [ ] Test at least one **Light** and **Dark** theme pass (plus Dynamic Color toggle on Android 12+).
- [ ] Test with at least one **BYOK provider** (OpenRouter, Anthropic, OpenAI, or LiteLLM/Ollama) and one **offline / simulated-offline** pass.
- [ ] Prepare a test device folder (e.g., under `Documents/AgentMeshTest`) containing a sample `AGENTS.md`, text/code files, and a `.pdf` for Attached Folder Workspace tests.
- [ ] Confirm Android notification permission (`POST_NOTIFICATIONS`) is granted when testing foreground streaming, MCP background approvals, and Planned Tasks.

---

## 1. App Launch, Persistence & Schema Migration

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-01** | Cold start & empty state | Launch on clean install. | Lands on Empty Chat with starter prompt chips, Model Selector pill, and zero crashes or ANRs. | [ ] |
| **REG-02** | Upgrade migration (`v4/v5 → v6`) | Install new APK over an existing v4 or v5 install containing saved threads, BYOK providers, MCP servers, and scheduled tasks. | All existing threads, messages, keys, and tasks remain intact; `attachedFolder*` (v5) and `messages.generatedImagesJson` / `provider_configs.imageCapableModelsJson` (v6) migrate cleanly with zero crashes or data loss. | [ ] |
| **REG-03** | Interrupted stream recovery | Force-kill the app mid-stream, then relaunch and open the thread. | Partial assistant message is preserved with `ABORTED` status (no infinite spinner). | [ ] |
| **REG-04** | Corrupt JSON quarantine | Corrupt a JSON column (e.g., `cachedToolsJson` or `toolCallsJson`) or verify `TolerantJson` behavior. | App launches normally without crashing; corrupt payload is quarantined and `Settings → Privacy & Data → Unreadable Entries` increments and can be cleared. | [ ] |

---

## 2. AI Providers, Auto-Detection & Networking

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-05** | Missing provider guidance | With no providers configured, send a prompt in Empty Chat. | Error card explains setup is needed and provides a **primary deep-link button** straight to AI Providers (retry secondary). | [ ] |
| **REG-06** | 1-Tap OpenRouter OAuth PKCE | Open `Settings → AI Providers → Connect OpenRouter`. Complete browser login and redirect back via `agentmesh://oauth/openrouter`. | API key stored in Tink Keystore vault; OpenRouter appears in configured list with live fetched models. | [ ] |
| **REG-07** | Add custom server (auto-detect) | Tap `+ Add Provider`, enter a LiteLLM / Ollama / OpenAI-compatible or Anthropic URL + API key, tap **Detect & Connect**. | Auto-detects protocol (OpenAI vs Anthropic), fetches available models, saves provider cleanly. | [ ] |
| **REG-08** | Edit existing provider | Tap an already configured provider in the list. | Reveals pre-filled edit form with URL, masked key status, custom model ID, and networking switches. | [ ] |
| **REG-09** | Allow self-signed TLS (LAN) | Enable **Allow self-signed TLS (LAN only)** on a LAN endpoint (`192.168.x.x` / `10.x.x.x` / `.local`) and test. Verify a public domain still enforces strict HTTPS TLS. | LAN self-signed endpoint connects cleanly; public hosts never bypass certificate verification. | [ ] |
| **REG-10** | Force HTTP/1.1 | Enable **Force HTTP/1.1** on a provider behind a reverse proxy and stream a long reply. | Connection uses HTTP/1.1 without HTTP/2 stream resets; setting persists across restarts. | [ ] |
| **REG-11** | Delete provider | Delete a configured provider from the edit view. | Provider removed from Room & Model Selector; stored API key purged from Tink Keystore. | [ ] |
| **REG-72** | Provider rate-limit / quota detail | Send a prompt with a key whose quota is exhausted (or a mock endpoint returning HTTP 429 with an error message). | Error card shows the provider's own explanation (e.g., `limit: 0 for free tier`); without a provider message it advises waiting and retrying. | [ ] |
| **REG-73** | Redirects & cleartext rules | Point a custom provider with an API key at a server that redirects to another host. Then try to add `http://[2001:db8::10]/v1` and `http://134744072/v1`. | The redirect is refused with a clear message and the other host receives no key; both public addresses are refused over HTTP. LAN addresses (`192.168.x.x`, `fd…`, `.local`) still work. | [ ] |
| **REG-74** | Claude & OpenAI reasoning models | With real keys, enable **Extended Thinking** on a current Claude model (4.6 or newer) and an older one (4.5), then send a prompt to an OpenAI reasoning model. | All reply without an HTTP 400 error; Claude shows its thinking summary. | [ ] |
| **REG-75** | LAN server without internet | With a LAN provider selected, disconnect the internet but keep Wi-Fi, then send a prompt. Turn on **Offline Mode** and check again. | The LAN model stays selectable and replies, with no "running on-device" banner. With Offline Mode it is unavailable. | [ ] |

---

## 3. Chat Streaming, Scroll-Yield, Composer & Live Status

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-12** | Real-time SSE streaming & thinking | Send a prompt requiring reasoning (`Extended Thinking` enabled). | Reasoning accordion updates live with elapsed seconds; assistant prose streams token-by-token; telemetry shows tok/s and model name on completion. | [ ] |
| **REG-13** | Scroll-yield & Jump to bottom (tall messages) | During a long multi-paragraph stream (and on an idle thread with tall messages), drag upward to read earlier content, then tap **Jump to bottom**. | Auto-scroll stops immediately on upward drag without snapping back; floating **"Jump to bottom"** pill appears and smoothly scrolls all the way to the true bottom (not stopping short on tall messages), re-engaging auto-follow. | [ ] |
| **REG-14** | Background streaming (`ForegroundService`) | Start a long stream, immediately switch to another Android app or home screen for 10+ seconds, then return. | Ongoing notification (`Streaming…`) stays visible; stream continues writing directly to Room and completes without dropping tokens. | [ ] |
| **REG-15** | Live Updates notification & Stop action | Inspect the active streaming notification in the shade (and status bar chip on Android 16+). Tap the notification body; on a second run, tap **Stop**. | Tapping body deep-links directly to the active thread; tapping **Stop** cancels the stream cleanly and dismisses the foreground service. | [ ] |
| **REG-16** | In-chat Stop button & immediate Edit prompt | Start streaming on a cloud model, a local LiteRT-LM model, and an Incognito chat; tap the composer **Stop** button mid-response, then tap the inline **Edit prompt** action. | Generation stops immediately with `Response stopped` status; inline **Edit prompt** chip appears and user message editing is unlocked right away (including in Incognito). | [ ] |
| **REG-17** | Composer Enter/Newline key & single-line inputs | Type in the chat composer and press the soft keyboard Enter key; also focus single-line inputs across Settings, Rename Chat, AI Providers, MCP, and Planned Tasks dialogs. | Chat composer keyboard shows a Newline action (Enter inserts a line break; circular send button submits). Single-line text fields never expand their placeholder/label to two lines on focus. | [ ] |
| **REG-18** | Message actions (Edit, Regenerate, Copy, Share, Export `.md`) | Edit a user message to branch, regenerate the last assistant reply, copy text, share, and export thread as Markdown. | Branch truncates following turns cleanly; Regenerate (and Retry) is offered only on the last answer and replaces it; older answers keep Copy, Share, and Export; Markdown export opens Android share sheet with valid `.md`. | [ ] |
| **REG-76** | Photo follow-ups | Send a photo, ask a follow-up, regenerate, restart the app, then edit the photo message. Switch to a text-only model and ask another follow-up. Repeat in Incognito. | Every answer still knows the photo; the text-only model answers without it. Deleting the chat removes its folder in `filesDir/chat_photos/`; Incognito never writes there. | [ ] |
| **REG-77** | Chat search | Create chats where the search word appears only in a title, only in a message, and nowhere. Search while typing, including special characters. | Title and message matches are listed, no match shows the empty state, and the app never crashes. | [ ] |
| **REG-78** | Incognito reply notification | Start a long Incognito reply, leave the app, and tap the notification. | The live Incognito chat opens with the reply still streaming. | [ ] |
| **REG-79** | HTML-like text in answers | Ask for text containing `List<String>`, `<br>`, and an HTML table outside a code block. | Nothing disappears: generics are shown as typed, `<br>` breaks the line, and other HTML is shown as code. | [ ] |
| **REG-19** | Incognito mode | Toggle Incognito (ghost icon) in top bar, send messages, then exit Incognito or close app. | Banner/indicator confirms Incognito; zero messages written to Room DB or History Drawer. | [ ] |

---

## 4. Rich Output Blocks & Code Fullscreen

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-20** | GFM Markdown & Tables | Ask for a response containing headings, bold/italic, nested lists, blockquotes, links, and a multi-column GFM table. | All Markdown elements render crisply; wide tables scroll horizontally without clipping or wrapping headers awkwardly. | [ ] |
| **REG-21** | Code block Copy & Fullscreen Expand | Ask for a wide 40-line Kotlin/JSON snippet. Tap **Copy**, then tap the **Expand (Fullscreen)** icon in the code block header. | Copy copies raw code and shows snackbar; Fullscreen dialog opens with syntax highlighting, horizontal + vertical scrolling, Copy button, and Close button. | [ ] |

---

## 5. Multimodal Attachments & Context Token Cap

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-22** | Attachment sheet theming + Image & Document attachments | Switch app theme to Dark (then Light), tap composer `+`, attach a photo/camera image and a `.pdf` or `.txt` file, remove one chip, and send remaining with a prompt. | Attachment bottom sheet matches active Light/Dark theme; preview chips appear above composer; image is compressed cleanly and sent; PDF text is extracted via PDFBox and included in prompt. | [ ] |
| **REG-23** | Context budget warning (80%+) | Build a long conversation or attach a large document until usage crosses 80%. | Context warning pill appears cleanly in the composer/chat header. | [ ] |
| **REG-24** | Chat memory limit | In `Settings → Appearance & Chat → Chat Memory`, switch from `Auto` to `4K` (then `16K`). Send messages in a long thread. | Setting persists; oldest history turns are trimmed automatically to respect the configured cap while always keeping the latest user prompt. | [ ] |

---

## 6. MCP Client, Instructions & Approvals

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-25** | Built-in local MCP tools | Enable `device_time`, `app_sandbox_files`, `web_fetch`, `planned_tasks`, and `calendar_read` (granting `READ_CALENDAR`). Ask prompts exercising each. | Tool call accordions show server URI, args, latency, and output; model synthesizes answers accurately. | [ ] |
| **REG-26** | Remote MCP server + `instructions` forwarding | Add a remote Streamable HTTP or Legacy SSE MCP server (with optional access token) that returns `instructions` in `initialize`. | Server connects, caches tool schemas & `serverInstructions` in Room, displays its human-readable server name (never raw internal ID) across UI surfaces, and forwards server instructions into the LLM system prompt during chat & scheduled tasks. | [ ] |
| **REG-27** | Inline Tool Approval card | Set a server to ask `Always` or trigger a write/destructive tool (e.g., `app_sandbox_files` write) while app is foregrounded. Test **Allow Once**, **Always in This Chat**, and **Deny**. | Execution suspends until decision; large argument payloads stay bounded/scrollable without pushing buttons off-screen; `Always in This Chat` skips subsequent non-destructive prompts for that server in the same thread; `Deny` informs the model gracefully. | [ ] |
| **REG-28** | Background MCP approval notification | Trigger a write/destructive MCP tool call and immediately background the app before approving. Tap **Approve** or **Deny** directly from the notification action. | Notification displays tool name & server; inline action resumes or denies the paused `ChatSessionManager` tool loop without reopening the app. | [ ] |
| **REG-81** | Unreachable MCP server | Add a remote MCP server, chat once, take the server down (ideally so it hangs), and send two more prompts. | The reply starts after about 3 seconds with a short "couldn't reach" notice and the last known tools; the notice is not repeated on the next prompt. | [ ] |
| **REG-82** | MCP tool errors & Stop | Trigger a tool call that the server answers with an error, then one that hangs, and tap **Stop**. | The server receives each call only once and its error text is shown; Stop ends the wait immediately. | [ ] |

---

## 7. Planned Tasks, Flexible Recurrence & Planned Tasks MCP

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-29** | Create task — A New Chat Every Time | Open `Planned Tasks → + New Task`, choose **A new chat every time**, pick cadence, model, MCP tools, and save. Tap **Run Now**. | WorkManager runs in foreground (`dataSync`); creates a new `Scheduled` thread in History Drawer; Last Run sheet shows Markdown-rendered summary + tool trace + **Open Full Chat**. | [ ] |
| **REG-30** | Create task — Always the Same Chat | Create a task with **Always the same chat** (`Create it automatically the first time` or pick an existing thread). Tap **Run Now** twice. | Card shows `"All results in one chat"` badge; both runs append into the exact same conversation thread without creating duplicate History entries. | [ ] |
| **REG-31** | Flexible recurrence picker, searchable model picker & editing | Create a task with custom recurrence (e.g., `WEEKLY`, every 2 weeks on Mon & Wed, custom start date/time and optional end date; also test `ONCE`, `HOURLY`, `DAILY`, `MONTHLY`, `MANUAL`). Pick model via the searchable model selector and select a custom MCP server. Edit and delete the task. | Live next-run preview updates accurately; searchable model picker matches the chat top bar; custom MCP server shows its display name (not raw ID); editing updates schedule cleanly; deleting cancels WorkManager job and removes task. | [ ] |
| **REG-32** | Built-in Planned Tasks MCP from chat | With `Planned Tasks` MCP enabled, ask the chat model to create a recurring task using a relative date (e.g. "every Tuesday at 8am starting next week"), list tasks, pause/resume it, update it, and delete it. | Model calls `get_current_time` / `list_available_mcp_servers` as needed and invokes `mcp://android.builtin/planned-tasks` tools; mutations require inline approval and immediately reflect on the Planned Tasks screen. | [ ] |
| **REG-33** | Task toggle & notification deep link | Toggle a task OFF then ON; tap a completed task notification from the Android shade. | Toggling cancels/reschedules WorkManager job; tapping notification deep-links directly into the task's resulting thread. | [ ] |
| **REG-83** | Hourly schedule & run history | Create an hourly task starting at 08:00 and check the next run late in the evening. Run a task, then edit it and toggle it OFF and ON. | The next run is the following hour, also past midnight. Run history stays after editing and toggling. | [ ] |
| **REG-34** | Headless write-tool safety | Run a background task whose MCP server is set to ask `Before changes` and prompt it to write a file. | Destructive/write call is blocked headlessly and logged as `Blocked` in Last Run trace (never hangs waiting for UI). | [ ] |

---

## 8. Local On-Device Models (LiteRT-LM) & Offline Routing

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-35** | RAM badge, Low RAM warning & Insufficient RAM block | Open `Settings → On-Device Models` (and `ModelSelectorSheet`). Test on a low-RAM device (e.g. 2.5–3 GB RAM) and a mid/high-RAM device. | Displays real device free/total RAM and localized RAM compatibility badge (**Recommended**, **Low RAM**, or **Insufficient RAM**) on both installed and downloadable models. Models with **Insufficient RAM** are blocked from downloading, loading, and running; **Low RAM** models show an explicit confirmation warning dialog before download/load and run with reduced context (`2048` tokens). | [ ] |
| **REG-36** | Gated Hugging Face auth, Verify access & Accept license | Enter a fine-grained Hugging Face token, tap **Verify access**, test **Accept license** link, and download a gated model (Gemma 3 1B or Llama 3.2 3B). Also test an invalid/unaccepted token to verify diagnostics. | **Verify access** reports clear status/diagnostics; **Accept license** opens the model page; gated downloads preserve auth safely across Hugging Face redirects and complete without 401/403 errors. | [ ] |
| **REG-37** | Download / Cancel / SAF Import / Delete confirmation | Start a model download, verify WorkManager progress, cancel or complete, test **Import .litertlm** via SAF, and tap Delete on an installed model. | Progress updates live; imported `.litertlm` registers and becomes selectable; tapping Delete opens a confirmation dialog showing model name and file size before removing disk files and resetting status. | [ ] |
| **REG-38** | On-device inference, CPU fallback & interrupted-stream recovery | Select an installed local model (or toggle **Offline Mode**) and send a prompt. Also force-kill the app mid-generation (or simulate low-memory kill) and reopen the thread. | Runs fully offline via LiteRT-LM; if GPU/NPU falls back to CPU, telemetry displays `Local (CPU fallback)` and Local Models sheet displays **CPU Fallback Active**. After an unexpected kill or OOM mid-stream, reopening the thread displays a clear localized error card (with **Switch Model** and **Retry**) instead of an empty reply. | [ ] |
| **REG-80** | On-device model cannot run | Select an installed local model, make RAM scarce (or use a model above the device limit) with a cloud provider configured, and send a prompt. Also switch models or background the app during a local reply. | The local model stays selected and an error card offers **Retry** and **Switch model**; nothing is sent to the cloud. Switching or backgrounding mid-reply does not crash. | [ ] |

---

## 9. History Drawer, Settings, Backups & Data Controls

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-39** | History Drawer search, pin, folder badge & delete | Open drawer, search via FTS4 query, pin/unpin a thread, verify folder badge on threads with an attached folder, and delete a thread. | Matching threads filter instantly; pinned threads stay grouped at top; attached-folder threads show folder icon + name; deleted threads disappear cleanly (releasing unused SAF URI grants). | [ ] |
| **REG-40** | Appearance controls | Toggle Theme (`System / Light / Dark`), Dynamic Color, and Chat Text Size slider (`0.9x–1.3x`). | UI updates immediately across all screens, sheets, and dialogs and persists after app restart. | [ ] |
| **REG-41** | Manual JSON Export & Clear Cache | Tap `Settings → Privacy & Data → Export Chats & Tasks`, then `Clear Cache`. | Share sheet receives valid `agent-mesh-backup.json` (zero API keys/secrets included); Clear Cache removes temporary export/attachment files. | [ ] |
| **REG-42** | Automatic SAF `.zip` Backups & Rolling Retention | Tap `Choose Folder` via Android SAF, select a directory, choose `Keep 3`, tap **Back Up Now** 4 times. | Creates timestamped `agentmesh_backup_yyyyMMdd_HHmmss.zip` containing `backup.json`; automatically prunes oldest snapshot so only the latest 3 remain; daily WorkManager schedule enabled. | [ ] |
| **REG-43** | Wipe All Local Data | Tap `Wipe All Local Data` and confirm dialog. | Clears Room tables, Tink Keystore secrets, DataStore settings, quarantine log, cache, downloaded models, sandbox files, chat photos, generated images, browser data, scheduled jobs, folder permissions, and any draft/incognito attached folder state; the dialog names models, files, and images; re-seeds cleanly with zero crashes. | [ ] |

---

## 10. About, Play Billing Tip Jar, Licenses & Privacy Policy

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-44** | About screen navigation & build info | Open History Drawer → **About**. | Displays Agent Mesh identity, version name/code, privacy badges (`Stored on Device`, `No Tracking`, `Android Keystore`). | [ ] |
| **REG-45** | Tip the Developer (Play Billing) | Verify the 3 consumable tip tiers (`tip_coffee`, `tip_lunch`, `tip_supporter`) load prices on a Play-signed test track (or show graceful store-unavailable message on unsigned builds). Complete a license-tester purchase. | Purchase flow launches, consumes immediately via `consumeAsync`, displays thank-you banner, and allows repeat tipping. | [ ] |
| **REG-46** | Privacy Policy & Contact links | Tap **Privacy Policy** (`agentmesh.webjected.com/privacy`) and **Contact & Support** (`agentmesh@webjected.com`). | Privacy Policy opens `https://agentmesh.webjected.com/privacy` in browser; Contact opens email composer addressed to `agentmesh@webjected.com`. | [ ] |
| **REG-47** | Open Source Licenses viewer | Tap **Open Source Licenses**, search for `"Room"` or `"JetBrains"`, expand an entry, tap project link. | Search filters accurately; expanded entry shows full license text and copyright; link opens cleanly. | [ ] |

---

## 11. Built-in On-Device WebView Browser MCP (`mcp://device.browser`)

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-48** | Server registration & guardrail settings | Open `Settings → MCP Servers → Local Browser` (`mcp://device.browser`). | Lists 5 tools (`browser_open`, `browser_read_dom`, `browser_click`, `browser_type`, `browser_screenshot`), configurable **Maximum browser steps per message** (`5 / 10 / 15 / 20`, default `10`), and **Stay Signed In to Websites** switch (default OFF). | [ ] |
| **REG-49** | Per-domain approval & HTTPS enforcement | Ask the agent to open an HTTPS page (e.g., `https://example.com`) and also attempt an `http://` or `intent://` link. | First visit to a new HTTPS origin shows inline **Allow Browser Navigation?** prompt (`Allow Once` / `Until closed` / `Deny`). Unsafe/cleartext schemes are blocked immediately. | [ ] |
| **REG-50** | Live browsing pill & visible `WebView` sheet | After approving navigation, observe above the composer and tap the **"Agent is browsing · `<domain>`"** pill. | Light-blue (`primaryContainer`) pill shows domain + step counter (`1/10`). Tapping opens full-height `ModalBottomSheet` with read-only HTTPS URL bar, Back/Reload, live WebView (no white flash in Dark Mode), **Take Over**, and **Stop & Close**. | [ ] |
| **REG-51** | DOM snapshot, click, type & screenshot tools | Ask the agent to inspect a public search/docs page, type a query, click a link, and take a screenshot. | Standard collapsible inline MCP cards render (`mcp://device.browser · browser_read_dom`, `browser_click`, etc.) with compact distilled DOM refs (`e1`, `e2`) and compressed JPEG screenshot without dumping raw HTML. | [ ] |
| **REG-52** | CAPTCHA / login / password hard stop & Take Over | Direct the agent to a login page or password/payment field. | Tool immediately returns `{ status: "blocked", reason: "user_action_required", url }` without typing or retrying; surfaces alert banner and **Take Over** button. Tapping **Take Over** pauses the agent and hands touch control to the user; **Let AI Continue** resumes cleanly. | [ ] |
| **REG-53** | Step cap enforcement (10-step default) | Configure step cap to `5` (or default `10`) and run a multi-step browse request exceeding the cap. | Stops cleanly at the configured cap with `step_limit_reached` instead of looping indefinitely. | [ ] |
| **REG-54** | Stop & Close + Ephemeral cookie cleanup | Tap **Stop & Close** with *Stay Signed In to Websites* OFF (then re-test with it ON). | Aborts active tool work, destroys the `WebView` instance, dismisses the pill & sheet, and clears cookies/DOM storage when OFF (retains session cookies when ON). | [ ] |
| **REG-55** | WorkManager background task block (`requires_foreground`) | Create a Planned Task with `device_browser` enabled and prompt it to open a website; tap **Run Now**. | Background worker strictly refuses to launch `WebView`, returns `requires_foreground` error, logs `Requires Foreground` in Last Run, and posts a notification to run manually. | [ ] |

---

## 12. Attached Device Folder Workspace (`+ → Add Folder` & `AGENTS.md`)

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-56** | Add Folder & upfront Workspace Trust dialog | Tap composer `+` → **Add Folder** and select a device folder containing an `AGENTS.md` file via Android SAF. Inspect the **Trust this folder?** dialog, expand **Preview AGENTS.md**, and test **Cancel** first before re-selecting. | Dialog displays folder name, readable path hint, top-level item count, `AGENTS.md detected` badge with scrollable monospace preview, **Trust Folder**, **Open Read-Only**, and **Cancel**. Cancelling attaches nothing and leaves no composer pill. | [ ] |
| **REG-57** | Restricted Read-Only mode enforcement | Pick a folder and choose **Open Read-Only**. Ask the model to list/search/read files, then ask it to create or edit a file. | Composer pill displays lock icon + `Read-Only` badge (no `AGENTS.md` badge). `folder_list`, `folder_read`, and `folder_search` succeed automatically; write/edit/delete tools are not exposed, modifications are refused, and `AGENTS.md` is not auto-loaded. | [ ] |
| **REG-58** | Trusted Read & Write tools + inline approval guardrails | Pick a folder (or switch in Folder Inspector) to **Trust Folder** (badge `Can edit`). Ask a BYOK model to: (1) list files, read a text file & a `.pdf`, and search text; (2) create a file (`folder_write`) and edit it (`folder_edit`, including shorter overwrite); (3) create a subdirectory (`folder_create_dir`); (4) delete the test file (`folder_delete`). | Read/list/search tools auto-run. Write, edit, and create-dir pause for inline `ToolApprovalCard` (`Allow Once` / `Always in This Chat` / `Deny`); shorter overwrites truncate cleanly with no trailing garbage. `folder_delete` **always** shows the red destructive approval card (no `Always in This Chat`) even after thread writes were allowed. | [ ] |
| **REG-84** | Edits keep file encoding & type | In a trusted folder, have the agent edit one line of a Windows-1252 file with umlauts, then create `script.py` and `notes.xyz`. | Only the requested text changes and the umlauts stay intact; new files keep the exact names requested. | [ ] |
| **REG-59** | `AGENTS.md` auto-loading & Folder Inspector Sheet | With a trusted folder containing a distinctive rule in `AGENTS.md`, send a prompt and confirm the model follows the rule. Tap the attached folder pill to open **Attached Folder** inspector sheet; toggle **Read-Only / Read & Write**, toggle **Use AGENTS.md Instructions**, expand preview, test **Change Folder**, and test **Remove Folder from Chat**. | Model follows folder-scoped `AGENTS.md` guidance without bypassing approval guardrails. Inspector sheet switches modes cleanly (Read-Only disables `AGENTS.md` switch), **Change Folder** re-triggers the Trust dialog and clears prior thread write approvals, and **Remove Folder from Chat** removes the pill cleanly. | [ ] |
| **REG-60** | Persistence across restarts, global MCP-off opt-in & Access Lost recovery | Attach a folder to a chat (including from Empty Chat before sending the first message), turn global **MCP Tools** OFF in Model Selector, switch threads and force-restart the app. Re-open the chat and ask to read a file. Also rename/delete the folder externally to test lost SAF access. | Folder persists across chat creation and app restarts, appears in History Drawer badge, and folder tools still work when global MCP is OFF. When Android access is lost, pill & inspector show `Reconnect` / `Access Lost` and **Reconnect Folder** restores access cleanly. | [ ] |
| **REG-61** | Incognito folder isolation & Auto-Backup safety | Toggle Incognito ON, attach a folder, run a read, then exit Incognito (or tap New Chat). Separately, verify detaching/deleting a chat using the same folder as Auto-Backup does not break Auto-Backup. | Incognito folder stays strictly in memory and disappears completely on exit with zero Room persistence. Shared SAF URI grants remain valid for other chats and Auto-Backup. | [ ] |
| **REG-62** | Non-tool-capable models & Switch Model suggestion | Attach a folder while a local LiteRT-LM model is active (or switch to a local model on a chat with an attached folder), then send a prompt asking to inspect a file. Also test a remote BYOK model that rejects tool calling (HTTP 400/404/422) if available. | Trust dialog shows model-capability note; inline warning banner above composer shows `"<model> can't read or edit folder files"` with a one-tap **Switch Model** button opening `ModelSelectorSheet`; local model answers honestly without fabricating file contents. Remote tool-unsupported errors render an actionable error card with **Switch Model**. | [ ] |

---

## 13. Inline Chat Image Generation & Optional Image Backups

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-63** | Zero side effects on text-only models | Select standard text models (Anthropic Claude, OpenAI `gpt-4o`, OpenRouter Claude/DeepSeek, Gemini `gemini-2.5-flash`, local LiteRT-LM) and send prompts with Extended Thinking and MCP Tools enabled. | No **Image** badge on text-only models, no Image pill in the composer, and streaming/thinking/MCP tool calls behave identically with zero HTTP 400 or payload regressions. | [ ] |
| **REG-64** | Model discovery badge, filter & Composer Image pill | Connect OpenRouter, Google Gemini AI Studio, or OpenAI. Open `ModelSelectorSheet`, tap the **Image** filter chip, select an image-capable model (e.g., `gemini-2.5-flash-image`, `gpt-image-1`, `dall-e-3`, or an OpenRouter image model), then tap the composer **Image** pill. | Image-capable models show the **Image** badge and appear under the **Image** filter. Composer displays the Image options pill; hybrid text+image models show both **Generate images** toggle and **Aspect ratio** (`Auto`, `1:1`, `16:9`, `9:16`, `4:3`, `3:4`), while dedicated image-only models show Aspect Ratio only. | [ ] |
| **REG-65** | Inline generation, viewer, Save to Gallery & Share | Prompt an image-capable model (e.g., `"Draw a watercolor mountain cabin at dusk"`). Tap the resulting image, pinch-to-zoom and double-tap zoom, tap **Save**, and tap **Share**. Force-restart the app and reopen the thread. | Pulsing generating placeholder appears during generation; generated image renders inline with rounded corners and optional revised-prompt caption; fullscreen lightbox supports pinch/double-tap zoom; **Save** exports to `Pictures/Agent Mesh`; **Share** opens Android share sheet; image persists across restarts. | [ ] |
| **REG-66** | Conversational follow-up editing & hybrid toggle-off | Immediately follow up with `"Now make it snowy night"` without re-attaching the image. On a hybrid model (Gemini Image / OpenRouter multimodal), toggle **Generate images** OFF in the Image pill and ask a plain text question. | Follow-up turn passes the previous generated image as bounded context and outputs an edited image. With **Generate images** OFF on a hybrid model, reply streams as normal text without requesting an image. | [ ] |
| **REG-67** | Incognito RAM isolation & file cleanup | Toggle Incognito ON, generate an image, verify it displays, then exit Incognito (or start New Chat). In a normal thread, test **Regenerate**, **Edit message**, **Delete Thread**, and **Wipe All Local Data**. | Incognito image stays strictly in memory (zero files written under `filesDir/generated_images/`) and is wiped on exit. Regenerating, branching, deleting threads, or wiping data removes corresponding stored image files cleanly. | [ ] |
| **REG-68** | User choice for including images in backups | With at least one saved generated image, tap `Settings → Privacy & Data → Export All Data` and also tap **Back up now** under Automatic Backups. Test both unchecked (text-only `.json` / lightweight `.zip`) and checked (`.zip` with `backup.json` + `images/`). Verify the **Include generated images** Auto-Backup toggle persists. | Upfront dialog shows exact image count & total size and lets the user choose before creating the backup. Unchecked exports lightweight JSON/ZIP without image files; checked creates a ZIP archive containing `backup.json` and `images/<threadId>/...`. | [ ] |

---

## 14. Localization & Per-App Language (`12 Locales`)

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-69** | Android Per-App Language picker (API 33+) | Open Android `Settings → Apps → Agent Mesh → Language`. | Lists all 12 supported locales (`en-US`, `es-419`, `pt-BR`, `de-DE`, `fr-FR`, `ja-JP`, `ko-KR`, `ru-RU`, `id-ID`, `hi-IN`, `it-IT`, `zh-CN`). | [ ] |
| **REG-70** | UI layout & truncation check in verbose & CJK locales | Switch app language to German (`de-DE`), Russian (`ru-RU`), Japanese (`ja-JP`), and Hindi (`hi-IN`); inspect Empty Chat, History Drawer (timestamps like `"vor 3 Min."` & TalkBack `"Chat-Aktionen"`), Model Selector, On-Device Models sheet (RAM badges, Low RAM warning, Delete dialog), Composer Image options sheet, Generated Image actions/viewer, Backup images choice dialog, Attachment Sheet (`Add Folder`), Folder Trust Dialog, Folder Inspector, Switch Model banner, Planned Tasks recurrence picker, Settings, MCP Servers, Local Browser, and About. | All primary labels, plurals, chips, segmented buttons, banners, timestamps, content descriptions, and dialogs translate naturally with zero English fallback, clipped text, broken format tokens, or layout overflow. | [ ] |
| **REG-71** | System Back navigation across drawer and secondary screens | Open the History Drawer and press system Back; navigate to **Planned Tasks**, **Settings**, and **About** and press system Back from each; then press system Back from the main Chat screen. | System Back closes the open drawer first; from **Planned Tasks**, **Settings**, and **About**, Back returns to the active chat (or Empty Chat) instead of closing the app; from the main Chat screen with drawer closed, Back exits the app normally. | [ ] |
| **REG-85** | No English leftovers | In a language other than English, open every screen and sheet: provider and MCP forms, the Planned Task editor and run log, About and licenses, Local Browser. Trigger snackbars, a wrong API key, an unreachable server, and a task notification. | Everything is in the app language. Only brand and protocol names, license texts, tool results, and the server's own error details may stay in English. | [ ] |
| **REG-86** | Switching language while the app runs | With a chat and a planned task present, change the app language and return to the app. | Titles, task schedule, next run, statuses, built-in MCP server names, and the unchanged default system prompt are in the new language at once; a system prompt you wrote yourself is unchanged. | [ ] |
| **REG-87** | Localized schedules | In German, Russian, and Japanese, set a task to every 1, 2, and 5 hours/days/weeks/months, monthly on day 31, and once with a date. | Number forms are correct (e.g. Russian `2 дня` / `5 дней`), dates use the local format, weekday names are translated, and the text is not cut off. | [ ] |
| **REG-88** | Edit warning & approval wording | In a chat with several answers, edit an early message; then trigger a write tool and a delete tool. Repeat in German and Russian. | The edit dialog warns that all later messages will be deleted. The approval card offers **Allow Once**, **Always in This Chat**, and **Deny** without cut-off text (buttons may wrap); the delete tool warns that data can be deleted or overwritten and offers no **Always in This Chat**. | [ ] |
