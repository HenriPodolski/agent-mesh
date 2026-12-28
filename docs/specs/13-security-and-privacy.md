# Security, Privacy & Safety Architecture

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Encrypted Secret Storage (`TinkKeyVault`)

* All API keys, MCP bearer tokens, and Hugging Face access tokens are encrypted with **Google Tink AEAD (`AES256_GCM`)** backed by the Android Keystore and stored in Preferences DataStore.
* **Keystore Reset Recovery:** Distinguishes permanent keyset corruption after a system security reset (cleanly resetting the vault and prompting the user to re-enter API keys rather than crashing in a loop) from transient Android Keystore errors (preserving saved keys without destructive resets).
* Secrets are never logged, placed in notifications, exposed in crash traces, or included in unencrypted backups/exports.

---

## 2. Network, TLS & SSRF Defenses (`HttpsEnforcementInterceptor`)

* **Public HTTPS Enforcement:** Strictly blocks cleartext `http://` traffic to public internet domains (including public IPv6 and numeric IP encodings) at the OkHttp layer.
* **Scoped LAN Allowlist:** Permits cleartext HTTP and optional self-signed TLS solely for true local-network destinations: loopback (`localhost`, `127.0.0.1`, `::1`, `10.0.2.2`), single-label local hostnames, RFC1918 / Tailscale / CGNAT LAN IPs, and `.local` / `.lan` / `.home` / `.internal` / `.localdomain` / `.ts.net`.
* **Redirect & Credential Hardening:**
  * Blocks all HTTPS-to-HTTP downgrades, cross-host `POST` redirects, and public-to-LAN redirects across network clients.
  * Never forwards API keys or authorization headers across host changes or insecure redirects (with explicit Hugging Face subdomain rules for model downloads).
  * Legacy MCP SSE servers are blocked from redirecting authenticated tool calls to different origins or downgrading HTTPS.
* **SSRF Prevention:** Built-in `web-fetch` and `mcp://device.browser` subresources are restricted strictly to public HTTPS hosts, blocking local/LAN SSRF and DNS rebinding attacks.

---

## 3. Incognito Isolation & Data Protection

* **Zero Disk Persistence:** Incognito conversations, messages, attached photo copies, and generated images stay strictly in RAM and are purged on exit.
* **Screen & Clipboard Protection:** Enforces `FLAG_SECURE` to block screenshots/recents previews while in Incognito, marks copied content as sensitive on Android 13+ clipboards, cleans up temporary camera capture files immediately, and forces browser cookie/storage clearing.
* **Disabled Cloud Auto Backup:** Android's automatic cloud backup (`android:allowBackup`) is disabled for unencrypted app data so chats, files, and local models stay strictly under explicit user-controlled export/backup flows.

---

## 4. Notifications, Tool Guardrails & AI Output Safety

* **Notification Privacy:** Notifications use private lock-screen visibility, omit raw tool arguments from notification text and Notification History, require device unlock before approving actions from the shade, and require opening the app to review destructive, Web Fetch, or Incognito tool requests.
* **Filesystem Containment:** Attached SAF folders (`WorkspacePathPolicy`) and app sandbox files enforce strict relative path normalization, reject `..` traversal / absolute paths / null bytes / deep nesting, enforce file size caps, and prevent deleting root folders.
* **AI Output Reporting:** Every completed AI response and the About screen provide a **Report AI output** action with structured reason selection, optional reply inclusion with automatic redaction of common API key patterns, and email/clipboard submission.
