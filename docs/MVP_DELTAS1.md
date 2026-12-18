# Agent Mesh — MVP Deltas & Reliability Upgrades

> **Purpose:** This file sits alongside `docs/FEATURE_SPEC.md` and `docs/design/agent_mesh_prototype.html` to isolate **only the newly added requirements and changes** derived from late-2026 user feedback on comparable Android AI clients. Use it to brief Antigravity on incremental changes without regenerating already-implemented code.

---

## 1. Summary of Changes vs. Original MVP

| Area | Original Baseline | Added / Changed Requirement |
| :--- | :--- | :--- |
| **F1. Chat Streaming** | Basic streaming into UI | **Scroll-yield streaming** (auto-scroll stops the instant the user drags up; shows floating "Jump to bottom" pill) + **decoupled `ForegroundService`/worker** streaming directly into Room so app switching never drops replies. |
| **F1. Live Status** | No ongoing notification | Ongoing Android notification (supporting **Live Updates** on supported APIs) showing active generation status and deep-linking to the thread or pending MCP approval prompt. |
| **F2. Code Blocks** | Inline copy button | Added **Fullscreen Expand** icon on code blocks for comfortable reading of wide snippets on phones. |
| **F3. Context Control** | Passive 80% warning pill | Added configurable **per-chat token cap / truncation limit** in Settings. |
| **F4. BYOK Networking** | Standard HTTPS / HTTP/2 | Added per-provider toggles for **Allow self-signed TLS certificates** (LAN endpoints) and **Force HTTP/1.1** (long-context reverse proxies). |
| **F4. Local Models** | Manual RAM/quant labels | Added automatic **"Recommended for this device"** badge (based on available RAM) and a **CPU fallback indicator** when GPU/NPU acceleration fails or is unsupported. |
| **F5. MCP Client** | Standard tool loop + inline card | Added forwarding of MCP server **`instructions`** into the system prompt + **high-priority notification action** for write/destructive tool approvals when the app is backgrounded. |
| **F6. Planned Tasks** | Always spawned a new thread | Added **Delivery Target** toggle: `"NEW_THREAD"` vs. `"EXISTING_THREAD"` (`targetConversationId`) so high-frequency tasks don't spam History. |
| **F7. Backups & Resilience** | Manual export/import | Added scheduled **automatic local `.zip`/JSON backups** via SAF (rolling last N snapshots) + **tolerant JSON deserialization** (quarantine corrupt rows instead of crashing startup). |
| **Build Flavors** | Single build | Added `play` (Google Play Billing consumable tip jar, no external donate links) vs. `foss` (direct GitHub Sponsors / Liberapay links) Gradle product flavors. |

---

## 2. Exact Room Schema Diff

Only these fields need to be added if the initial Room database has already been scaffolded:

### `MessageEntity` (`messages` table)
```kotlin
// ADD:
val status: String = "COMPLETED" // "STREAMING" | "COMPLETED" | "ABORTED" | "ERROR"
```

### `ScheduledTaskEntity` (`scheduled_tasks` table)
```kotlin
// ADD:
val deliveryMode: String = "NEW_THREAD" // "NEW_THREAD" | "EXISTING_THREAD"
val targetConversationId: String? = null
```

*(Remember to bump the Room `@Database(version = ...)` number and provide a lightweight `Migration` adding these columns with default values so existing local data is preserved.)*

---

## 3. Ready-to-Paste Prompt for Antigravity (Incremental Changes Only)

Copy and paste the prompt below into Antigravity so it applies **only** these deltas and leaves your existing working code untouched:

```text
Read `docs/MVP_DELTAS.md`. Apply ONLY the listed changes and schema diffs to the existing codebase.
Do NOT rewrite unrelated screens or regenerate boilerplate that already works.

Follow these strict rules:
1. Work one row from the Summary table at a time.
2. For Room changes, add a proper Migration with default values—do not use destructive fallback.
3. Preserve all existing Compose UI styling and color tokens from `Theme.kt`.
4. After implementing each change, run `./gradlew compileDebugKotlin` to verify there are no broken references before moving to the next item.
```