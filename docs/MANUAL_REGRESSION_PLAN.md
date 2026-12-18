# Agent Mesh — Manual Regression Plan

> **Living Document:** Update this plan whenever a feature, setting, schema migration, or UI surface is added, modified, or removed.
> **Last Updated:** MVP + `MVP_DELTAS1.md` (Rows 1–9) + `MVP_DELTAS2.md` (`mcp://device.browser`) + About/Privacy Policy/Play Billing.
> **Target Package:** `com.webjected.agentmesh` (Room DB v3, `minSdk 26`, `targetSdk 37`).

---

## Pre-Test Setup & Environment Matrix

- [ ] **Fresh install** (clear app data / uninstall first) AND **Upgrade install** (upgrade from previous DB version to verify non-destructive Room migrations `1→2→3`).
- [ ] Test at least one **Light** and **Dark** theme pass (plus Dynamic Color toggle on Android 12+).
- [ ] Test with at least one **BYOK provider** (OpenRouter, Anthropic, OpenAI, or LiteLLM/Ollama) and one **offline / simulated-offline** pass.
- [ ] Confirm Android notification permission (`POST_NOTIFICATIONS`) is granted when testing foreground streaming, MCP background approvals, and Planned Tasks.

---

## 1. App Launch, Persistence & Schema Migration

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-01** | Cold start & empty state | Launch on clean install. | Lands on Empty Chat with starter prompt chips, Model Selector pill, and zero crashes or ANRs. | [ ] |
| **REG-02** | Upgrade migration (`v2 → v3`) | Install new APK over an existing v2 install containing saved threads, BYOK providers, MCP servers, and tasks. | All existing threads, messages, keys, and tasks remain intact; no crash or wipe. | [ ] |
| **REG-03** | Interrupted stream recovery | Force-kill the app mid-stream, then relaunch and open the thread. | Partial assistant message is preserved with `ABORTED` status (no infinite spinner). | [ ] |
| **REG-04** | Corrupt JSON quarantine | Corrupt a JSON column (e.g., `cachedToolsJson` or `toolCallsJson`) or verify `TolerantJson` behavior. | App launches normally without crashing; corrupt payload is quarantined and `Settings → Privacy & Data → Quarantined Corrupt Records` increments and can be cleared. | [ ] |

---

## 2. BYOK Providers, Auto-Detection & Networking

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-05** | Missing provider guidance | With no providers configured, send a prompt in Empty Chat. | Error card explains setup is needed and provides a **primary deep-link button** straight to BYOK Providers (retry secondary). | [ ] |
| **REG-06** | 1-Tap OpenRouter OAuth PKCE | Open `Settings → BYOK Providers → Connect OpenRouter`. Complete browser login and redirect back via `agentmesh://oauth/openrouter`. | API key stored in Tink Keystore vault; OpenRouter appears in configured list with live fetched models. | [ ] |
| **REG-07** | Add custom endpoint (auto-detect) | Tap `+ Add Provider`, enter a LiteLLM / Ollama / OpenAI-compatible or Anthropic URL + API key, tap **Detect & Connect**. | Auto-detects protocol (OpenAI vs Anthropic), fetches available models, saves provider cleanly. | [ ] |
| **REG-08** | Edit existing provider | Tap an already configured provider in the list. | Reveals pre-filled edit form with URL, masked key status, custom model ID, and networking switches. | [ ] |
| **REG-09** | Allow self-signed TLS (LAN) | Enable **Allow self-signed TLS (LAN only)** on a LAN endpoint (`192.168.x.x` / `10.x.x.x` / `.local`) and test. Verify a public domain still enforces strict HTTPS TLS. | LAN self-signed endpoint connects cleanly; public hosts never bypass certificate verification. | [ ] |
| **REG-10** | Force HTTP/1.1 | Enable **Force HTTP/1.1** on a provider behind a reverse proxy and stream a long reply. | Connection uses HTTP/1.1 without HTTP/2 stream resets; setting persists across restarts. | [ ] |
| **REG-11** | Delete provider | Delete a configured provider from the edit view. | Provider removed from Room & Model Selector; stored API key purged from Tink Keystore. | [ ] |

---

## 3. Chat Streaming, Scroll-Yield & Live Status

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-12** | Real-time SSE streaming & thinking | Send a prompt requiring reasoning (`Extended Thinking` enabled). | Reasoning accordion updates live with elapsed seconds; assistant prose streams token-by-token; telemetry shows tok/s and model name on completion. | [ ] |
| **REG-13** | Scroll-yield & Jump to bottom | During a long multi-paragraph stream, drag upward to read earlier content. | Auto-scroll stops immediately on upward scroll; floating **"Jump to bottom"** pill appears. Tapping it smoothly scrolls to bottom and re-engages auto-follow. | [ ] |
| **REG-14** | Background streaming (`ForegroundService`) | Start a long stream, immediately switch to another Android app or home screen for 10+ seconds, then return. | Ongoing notification (`Streaming…`) stays visible; stream continues writing directly to Room and completes without dropping tokens. | [ ] |
| **REG-15** | Live Updates notification & Stop action | Inspect the active streaming notification in the shade (and status bar chip on Android 16+). Tap the notification body; on a second run, tap **Stop**. | Tapping body deep-links directly to the active thread; tapping **Stop** cancels the stream cleanly and dismisses the foreground service. | [ ] |
| **REG-16** | Message actions (Edit, Regenerate, Copy, Share, Export `.md`) | Edit a user message to branch, regenerate the last assistant reply, copy text, share, and export thread as Markdown. | Branch truncates following turns cleanly; Regenerate replaces last assistant turn; Markdown export opens Android share sheet with valid `.md`. | [ ] |
| **REG-17** | Incognito mode | Toggle Incognito (ghost icon) in top bar, send messages, then exit Incognito or close app. | Banner/indicator confirms Incognito; zero messages written to Room DB or History Drawer. | [ ] |

---

## 4. Rich Output Blocks & Code Fullscreen

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-18** | GFM Markdown & Tables | Ask for a response containing headings, bold/italic, nested lists, blockquotes, links, and a multi-column GFM table. | All Markdown elements render crisply; wide tables scroll horizontally without clipping or wrapping headers awkwardly. | [ ] |
| **REG-19** | Code block Copy & Fullscreen Expand | Ask for a wide 40-line Kotlin/JSON snippet. Tap **Copy**, then tap the **Expand (Fullscreen)** icon in the code block header. | Copy copies raw code and shows snackbar; Fullscreen dialog opens with syntax highlighting, horizontal + vertical scrolling, Copy button, and Close button. | [ ] |

---

## 5. Multimodal Attachments & Context Token Cap

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-20** | Image & Document attachments | Attach a photo/camera image and a `.pdf` or `.txt` file; remove one chip; send remaining with a prompt. | Preview chips appear above composer; image is compressed cleanly and sent; PDF text is extracted via PDFBox and included in prompt. | [ ] |
| **REG-21** | Context budget warning (80%+) | Build a long conversation or attach a large document until usage crosses 80%. | Context warning pill appears cleanly in the composer/chat header. | [ ] |
| **REG-22** | Per-chat context token cap | In `Settings → Appearance & Routing → Per-Chat Context Cap`, switch from `Auto` to `4K` (then `16K`). Send messages in a long thread. | Setting persists; oldest history turns are trimmed automatically to respect the configured cap while always keeping the latest user prompt. | [ ] |

---

## 6. MCP Client, Instructions & Approvals

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-23** | Built-in local MCP tools | Enable `device_time`, `app_sandbox_files`, `web_fetch`, and `calendar_read` (granting `READ_CALENDAR`). Ask prompts exercising each. | Tool call accordions show server URI, args, latency, and output; model synthesizes answers accurately. | [ ] |
| **REG-24** | Remote MCP server + `instructions` forwarding | Add a remote Streamable HTTP or Legacy SSE MCP server (with optional Bearer token) that returns `instructions` in `initialize`. | Server connects, caches tool schemas & `serverInstructions` in Room, and forwards server instructions into the LLM system prompt during chat & scheduled tasks. | [ ] |
| **REG-25** | Inline Tool Approval card | Set a server to `Ask Every Time` or trigger a write/destructive tool (e.g., `app_sandbox_files` write) while app is foregrounded. Test **Approve Once**, **Always Allow (Thread)**, and **Deny**. | Execution suspends until decision; `Always Allow` skips subsequent prompts for that server in the same thread; `Deny` informs the model gracefully. | [ ] |
| **REG-26** | Background MCP approval notification | Trigger a write/destructive MCP tool call and immediately background the app before approval completes. Tap **Approve** (or **Deny**) directly from the high-priority notification. | High-priority notification displays tool name + Approve/Deny actions; tapping an action resolves the suspended tool call without needing to reopen the app, and cancels the notification. | [ ] |

---

## 7. Planned Tasks (WorkManager) & Delivery Target

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-27** | Create task — New Thread per Run | Open `Planned Tasks → + New Task`, choose **New thread per run**, pick cadence, model, MCP tools, and save. Tap **Run Now**. | WorkManager runs in foreground (`dataSync`); creates a new `Scheduled` thread in History Drawer; Run Log sheet shows Markdown-rendered summary + tool trace + **Open Full Thread**. | [ ] |
| **REG-28** | Create task — Reuse Single Thread | Create a task with **Reuse single thread** (`Auto-create on first run` or pick an existing thread). Tap **Run Now** twice. | Card shows `"Single thread"` badge; both runs append into the exact same conversation thread without creating duplicate History entries. | [ ] |
| **REG-29** | Task toggle & notification deep link | Toggle a task OFF then ON; tap a completed task notification from the Android shade. | Toggling cancels/reschedules WorkManager job; tapping notification deep-links directly into the task's resulting thread. | [ ] |
| **REG-30** | Headless write-tool safety | Run a background task whose MCP server is set to `Auto Read-Only` and prompt it to write a file. | Destructive/write call is blocked headlessly and logged as `Blocked` in Run Log trace (never hangs waiting for UI). | [ ] |

---

## 8. Local On-Device Models (LiteRT-LM) & Offline Routing

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-31** | RAM badge & Recommended tag | Open `Settings → Local On-Device Models`. | Displays real device free/total RAM, `"Recommended for this device"` Glacier badge on best-fitting model(s), and RAM guard warning if a model exceeds safe memory. | [ ] |
| **REG-32** | Download / Cancel / SAF Import / Delete | Start a model download (providing HF token if gated), verify WorkManager progress, cancel or complete, test **Import .litertlm** via SAF, and delete a model. | Progress updates live; imported `.litertlm` registers and becomes selectable; deleting removes disk file and resets status. | [ ] |
| **REG-33** | On-device inference & CPU fallback indicator | Select an installed local model (or toggle **Simulate Offline Mode**) and send a prompt. | Runs fully offline via LiteRT-LM; if GPU/NPU fails and falls back to CPU, telemetry displays `Local (CPU fallback)` and Local Models sheet displays the **CPU Fallback Active** indicator card. | [ ] |

---

## 9. History Drawer, Settings, Backups & Data Controls

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-34** | History Drawer search, pin & delete | Open drawer, search via FTS4 query, pin/unpin a thread, delete a thread. | Matching threads filter instantly; pinned threads stay grouped at top; deleted threads disappear cleanly. | [ ] |
| **REG-35** | Appearance controls | Toggle Theme (`System / Light / Dark`), Dynamic Color, and Prose Font Scale slider (`0.9x–1.3x`). | UI updates immediately across all screens and persists after app restart. | [ ] |
| **REG-36** | Manual JSON Export & Clear Cache | Tap `Settings → Privacy & Data → Export Chats & Tasks`, then `Clear Cache`. | Share sheet receives valid `agent-mesh-backup.json` (zero API keys/secrets included); Clear Cache removes temporary export/attachment files. | [ ] |
| **REG-37** | Automatic SAF `.zip` Backups & Rolling Retention | Tap `Choose Folder` via Android SAF, select a directory, choose `Keep 3`, tap **Back Up Now** 4 times. | Creates timestamped `agentmesh_backup_yyyyMMdd_HHmmss.zip` containing `backup.json`; automatically prunes oldest snapshot so only the latest 3 remain; daily WorkManager schedule enabled. | [ ] |
| **REG-38** | Wipe All Local Data | Tap `Wipe All Local Data` and confirm dialog. | Clears Room tables, Tink Keystore secrets, DataStore settings, quarantine log, and cache; re-seeds cleanly with zero crashes. | [ ] |

---

## 10. About, Play Billing Tip Jar, Licenses & Privacy Policy

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-39** | About screen navigation & build info | Open History Drawer → **About**. | Displays Agent Mesh identity, version name/code, privacy badges (`Zero Telemetry`, `Hardware Keystore`, `Direct BYOK & On-Device`). | [ ] |
| **REG-40** | Tip the Developer (Play Billing) | Verify the 3 consumable tip tiers (`tip_coffee`, `tip_lunch`, `tip_supporter`) load prices on a Play-signed test track (or show graceful store-unavailable message on unsigned builds). Complete a license-tester purchase. | Purchase flow launches, consumes immediately via `consumeAsync`, displays thank-you banner, and allows repeat tipping. | [ ] |
| **REG-41** | Privacy Policy & Contact links | Tap **Privacy Policy** (`agentmesh.webjected.com/privacy`) and **Contact & Support** (`agentmesh@webjected.com`). | Privacy Policy opens `https://agentmesh.webjected.com/privacy` in browser; Contact opens email composer addressed to `agentmesh@webjected.com`. | [ ] |
| **REG-42** | Open Source Licenses viewer | Tap **Open Source Licenses**, search for `"Room"` or `"JetBrains"`, expand an entry, tap project link. | Search filters accurately; expanded entry shows full license text and copyright; link opens cleanly. | [ ] |

---

## 11. Built-in On-Device WebView Browser MCP (`mcp://device.browser`)

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-43** | Server registration & guardrail settings | Open `Settings → MCP Servers → Local Browser` (`mcp://device.browser`). | Lists 5 tools (`browser_open`, `browser_read_dom`, `browser_click`, `browser_type`, `browser_screenshot`), configurable **Step Cap per Turn** (`5 / 10 / 15 / 20`, default `10`), and **Keep Session Cookies on Close** switch (default OFF). | [ ] |
| **REG-44** | Per-domain approval & HTTPS enforcement | Ask the agent to open an HTTPS page (e.g., `https://example.com`) and also attempt an `http://` or `intent://` link. | First visit to a new HTTPS origin shows inline **Allow Browser Navigation?** prompt (`Allow Once` / `Session` / `Deny`). Unsafe/cleartext schemes are blocked immediately. | [ ] |
| **REG-45** | Live browsing pill & visible `WebView` sheet | After approving navigation, observe above the composer and tap the **"Agent is browsing · `<domain>`"** pill. | Light-blue (`primaryContainer`) pill shows domain + step counter (`1/10`). Tapping opens full-height `ModalBottomSheet` with read-only HTTPS URL bar, Back/Reload, live WebView (no white flash in Dark Mode), **Take Over**, and **Stop & Close**. | [ ] |
| **REG-46** | DOM snapshot, click, type & screenshot tools | Ask the agent to inspect a public search/docs page, type a query, click a link, and take a screenshot. | Standard collapsible inline MCP cards render (`mcp://device.browser · browser_read_dom`, `browser_click`, etc.) with compact distilled DOM refs (`e1`, `e2`) and compressed JPEG screenshot without dumping raw HTML. | [ ] |
| **REG-47** | CAPTCHA / login / password hard stop & Take Over | Direct the agent to a login page or password/payment field. | Tool immediately returns `{ status: "blocked", reason: "user_action_required", url }` without typing or retrying; surfaces alert banner and **Take Over** button. Tapping **Take Over** pauses the agent and hands touch control to the user; **Resume Agent** resumes cleanly. | [ ] |
| **REG-48** | Step cap enforcement (10-step default) | Configure step cap to `5` (or default `10`) and run a multi-step browse request exceeding the cap. | Stops cleanly at the configured cap with `step_limit_reached` instead of looping indefinitely. | [ ] |
| **REG-49** | Stop & Close + Ephemeral cookie cleanup | Tap **Stop & Close** with *Keep Session Cookies on Close* OFF (then re-test with it ON). | Aborts active tool work, destroys the `WebView` instance, dismisses the pill & sheet, and clears cookies/DOM storage when OFF (retains session cookies when ON). | [ ] |
| **REG-50** | WorkManager background task block (`requires_foreground`) | Create a Planned Task with `device_browser` enabled and prompt it to open a website; tap **Run Now**. | Background worker strictly refuses to launch `WebView`, returns `requires_foreground` error, logs `Requires Foreground` in Run Log, and posts a notification to run manually. | [ ] |

---

## 12. Localization & Per-App Language (`12 Locales`)

| ID | Scenario | Steps | Expected Result | Pass |
| :--- | :--- | :--- | :--- | :---: |
| **REG-51** | Android Per-App Language picker (API 33+) | Open Android `Settings → Apps → Agent Mesh → Language`. | Lists all 12 supported locales (`en-US`, `es-419`, `pt-BR`, `de-DE`, `fr-FR`, `ja-JP`, `ko-KR`, `ru-RU`, `id-ID`, `hi-IN`, `it-IT`, `zh-CN`). | [ ] |
| **REG-52** | UI layout & truncation check in verbose & CJK locales | Switch app language to German (`de-DE`), Russian (`ru-RU`), Japanese (`ja-JP`), and Hindi (`hi-IN`); inspect Empty Chat, Drawer, Planned Tasks, Settings, MCP Servers, Local Browser, and About. | All primary labels, plurals, chips, segmented buttons, and dialogs translate naturally with zero clipped text, broken format tokens, or layout overflow. | [ ] |


