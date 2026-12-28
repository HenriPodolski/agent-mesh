# Settings Hub, Backups, About & Licensing

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Settings Hub (`SettingsScreen`)

* **Appearance:**
  * Theme mode (*System*, *Light*, *Dark*)
  * **Dynamic Color (Material You)** opt-in toggle (default `OFF` to preserve the Alabaster & Glacier palette)
  * **Chat Prose Font Scale** (`0.9x` – `1.3x`)
* **AI Providers & On-Device Models:**
  * Manage cloud/custom BYOK providers, OAuth PKCE sign-in, and networking toggles (see [Model Routing & Cloud AI Providers](07-byok-providers-and-routing.md)).
  * Manage LiteRT-LM catalog downloads, Hugging Face access tokens, SAF `.litertlm` imports, and Offline Mode / Auto-Fallback (see [On-Device Local Models](08-on-device-local-models.md)).
* **Chat Behavior:**
  * **Default System Prompt:** Uses a locale-aware built-in default prompt unless customized by the user (`customSystemPrompt`).
  * **Chat Memory (`contextTokenCap`):** Configurable per-chat token cap (`0 = Auto`).
  * **Max MCP Steps** (`1..20`, default `8`) and **Local Browser Step Cap** / **Session Cookies** toggle.
* **MCP Servers:** Add/edit remote server URLs, bearer headers, connection status indicators, approval mode (*Before changes* / *Always* / *Never*), and per-server enable toggles.

---

## 2. Backups, Resilience & Local Data Management

* **Manual Export & Import (`DataExportManager`):**
  * Export all chats, tasks, and configurations as JSON or `.zip` archive via SAF.
  * When persisted generated images exist, an upfront `BackupImagesDialog` shows image count and storage size so the user can choose text-only vs. bundling `backup.json` + `images/<threadId>/...`.
  * Multi-turn chat photo copies are excluded from backups; secrets remain outside unencrypted exports.
* **Automatic Rolling SAF Backups (`AutoBackupWorker`):**
  * Scheduled local backups to a user-selected SAF folder retaining the rolling last `N` snapshots (`autoBackupMaxSnapshots`, default `5`, range `1..20`).
  * Supports **Back up now** and a persistent **Include generated images** toggle (`autoBackupIncludeImages`, default `false`).
* **Corrupt-Data Resilience (`TolerantJson`):**
  * Persisted JSON payloads deserialize with tolerant defaults; malformed rows are quarantined instead of crashing app startup, with a visible counter and clear action under *Settings → Privacy & Data → Unreadable Entries*.
* **Complete Local Data Wipe:**
  * **Wipe All Local Data** shows an explicit confirmation summarizing everything removed, then deletes Room tables, `TinkKeyVault` secrets, downloaded on-device models, agent sandbox files, chat photo copies, generated images, browser data, and unshared folder permissions.

---

## 3. About Screen, Licensing & Tip Jar

* **About Screen (`AboutScreen`):** Accessible from History Drawer → **About**, displaying:
  * App identity, version name, and version code
  * Privacy badges (*Zero Telemetry*, *Hardware Keystore*, *Direct BYOK & On-Device*) — accurately stating chats live locally on-device and API keys/tokens are encrypted
  * **Privacy Policy** (`https://agentmesh.webjected.com/privacy`), **Contact & Support** (`agentmesh@webjected.com`), and **Report AI output**
  * **App License** viewer displaying the **GNU GPL v3.0 or later (`GPL-3.0-or-later`)** terms, irrevocability notice, and **Trademarks** exclusion (`TRADEMARKS.md`) for the Agent Mesh name and logo
  * Searchable, expandable **Third-Party Licenses** bottom sheet (accurately listing Google Play Billing Library as *Proprietary (Android SDK License)* alongside open-source libraries)
* **Unified Google Play Billing Tip Jar (`TipJarBillingManager`):**
  * Single app build integrating Google Play Billing Library `9.2.1` (`enableAutoServiceReconnection`, `enableOneTimeProducts`, `consumeAsync`) with 3 optional consumable tiers (`tip_coffee`, `tip_lunch`, `tip_supporter`).
  * Displays neutral placeholders (`—`) until live localized prices load from Google Play and graceful store-unavailable messaging on unsigned/sideloaded builds.
