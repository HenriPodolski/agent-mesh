# Attached Device Folder Workspace (`AGENTS.md` & SAF Tools)

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Attachment Flow & Upfront Workspace Trust

* **Composer Entry:** `+ → Add Folder` launches Android's Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`) with persistable URI permissions.
* **Workspace Trust Dialog (`FolderTrustDialog`):** Before attaching any folder, displays:
  * Folder display name, readable path hint, and top-level item count
  * **`AGENTS.md` detected** badge with an expandable scrollable monospace preview when present
  * Model capability notice if the active model does not support tool calling
  * Three explicit choices:
    * **Trust Folder (Read & Write):** Enables read tools, write/edit/delete tools (guarded by approvals), and optional `AGENTS.md` auto-loading.
    * **Open Read-Only:** Restricts the workspace strictly to read/list/search tools; write tools are omitted and `AGENTS.md` is not auto-loaded.
    * **Cancel:** Attaches nothing and releases unneeded URI grants.

---

## 2. Virtual Per-Conversation MCP Toolset (`mcp://android.builtin/attached-folder`)

Scoped strictly to the active conversation's attached SAF tree and active even when the global **MCP Tools** toggle is OFF:

| Tool Name | Mode | Approval Policy | Capabilities & Guardrails |
| :--- | :--- | :--- | :--- |
| `folder_list` | Read | Auto-approved | Lists files/directories (optional `recursive`, `max_depth`); skips `.git`, `node_modules`, `build`, `.gradle`, `.idea`, etc.; capped at 200 entries. |
| `folder_read` | Read | Auto-approved | Line-sliced (`start_line`/`end_line`) UTF-8 text reads (capped at 256 KB / 24K chars) + on-device PDFBox text extraction for `.pdf` files; rejects binary files. |
| `folder_search` | Read | Auto-approved | Searches filenames or UTF-8 contents with optional regex and subpath filter; capped at 150 files / 50 matches. |
| `folder_write` | Write | Inline approval (`Approve Once` / `Always Allow` / `Deny`) | Creates or overwrites UTF-8 text files (capped at 512 KB), auto-creating parent directories, preserving exact extensions, and truncating cleanly on shorter overwrites. |
| `folder_edit` | Write | Inline approval (`Approve Once` / `Always Allow` / `Deny`) | Targeted exact search-and-replace (`old_text` → `new_text`, optional `replace_all`); preserves non-UTF-8 safety checks and fails safely if not found or ambiguous. |
| `folder_create_dir` | Write | Inline approval (`Approve Once` / `Always Allow` / `Deny`) | Creates a directory and any missing parent directories inside the attached folder. |
| `folder_delete` | Destructive | Always prompts red destructive approval (no `Always Allow`) | Permanently deletes a file or subdirectory; cannot delete the root folder itself. |

* **Path Security (`WorkspacePathPolicy`):** Normalizes relative paths and rejects `..` traversal, absolute/Windows drive paths, null bytes, control characters, and nesting beyond 24 levels.
* **Automatic `AGENTS.md` Loading:** For trusted folders with `attachedFolderLoadAgentsMd = true`, reads root `AGENTS.md` (up to 24 KB) and injects it as framed folder-scoped instructions in the system prompt without bypassing tool approval guardrails.

---

## 3. Workspace UX, Lifecycle & Model Capability Handling

* **Attached Folder Banner & Inspector (`AttachedFolderBanner`, `FolderInspectorSheet`):**
  * Compact pill above the composer showing folder name, `Read-Only` / `R/W` state, `AGENTS.md` indicator, or `Reconnect` warning if Android revokes SAF access.
  * Tapping opens the **Attached Folder** inspector sheet to switch Read-Only / Read & Write, toggle `Use AGENTS.md Instructions`, preview `AGENTS.md`, **Change Folder** (re-triggers Trust dialog and clears thread write approvals), **Reconnect Folder**, or **Detach Folder**.
* **Persistence, Incognito & Shared-Grant Safety:**
  * Persisted per thread in Room (`conversations.attachedFolder*`) and indicated by a folder badge in `HistoryDrawer`.
  * Supported in Empty Chat draft state before Turn 1; kept strictly in memory for Incognito chats.
  * Reference-checked against other threads and Auto-Backup SAF URIs before releasing persistable URI permissions on detach/delete/wipe.
* **Non-Tool-Capable Model Handling:** Displays an inline warning banner above the composer (`"<model> can't read or edit folder files"`) with a one-tap **Switch Model** button; remote tool-unsupported API errors render an actionable error card with **Switch Model**.
