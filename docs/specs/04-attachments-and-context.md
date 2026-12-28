# Multimodal Attachments & Context Management

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Composer Attachment Sheet (`+`)

Opening the `+` action in the chat composer presents a themed `ModalBottomSheet` with four entry points:

* **Photos:** Native Android Photo Picker for JPEG, PNG, and WebP images.
* **Camera:** Direct camera capture via intent (surviving configuration changes and process death; temporary capture files are cleaned up immediately in Incognito).
* **Files:** Storage Access Framework (SAF) document picker supporting PDF, TXT, MD, CSV, JSON, and source code files, with on-device text extraction (including PDFBox for `.pdf`) so both cloud and text-only/local models can inspect attached content.
* **Add Folder:** Attaches a device folder via SAF as a scoped workspace with `AGENTS.md` support (see [Attached Device Folder Workspace](06-attached-folder-workspace.md)).

---

## 2. Composer Preview Tray & Multi-Turn Photo Persistence

* **Composer Tray:** Displays dismissible `56.dp` preview thumbnails and file chips above the text input before sending.
* **Safe Downsampling:** High-resolution gallery and camera photos are downsampled off the main thread before decoding/encoding to prevent out-of-memory crashes.
* **Multi-Turn Photo Retention:**
  * Follow-up questions, **Regenerate**, and **Edit & Branch** automatically retain the chat's most recent photo so visual context is not forgotten after Turn 1.
  * For normal chats, a reduced copy is stored in app-private storage, excluded from manual/automatic backups, and deleted when the chat is deleted or when **Wipe All Local Data** runs.
  * For **Incognito** chats, photo data stays strictly in memory and is never written to disk.

---

## 3. Context Window & Chat Memory Controls

* **Context Indicator Pill:** Displays a subtle warning pill (with WCAG AA contrast in warning/critical states) when estimated conversation tokens exceed **80%** of the active model's context window.
* **Chat Memory (`contextTokenCap`):** Configurable per-chat token cap / truncation limit in Settings (`0 = Auto`, using the active model's limit, or an explicit token cap) to bound BYOK token spend and keep long threads responsive.
* **Low-RAM Local Cap:** When running an on-device LiteRT-LM model rated **Low RAM**, context length is automatically capped (`2048` tokens) to prevent native OOM kills.
