# Inline AI Image Generation & Editing

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Capability Discovery & Multi-Protocol Routing

* **Zero Side Effects on Text Models:** All standard text/chat models, Anthropic providers, and local LiteRT-LM models resolve to `ImageOutputCapability.NONE`, leaving text streaming, Extended Thinking, and MCP tool payloads untouched.
* **Provider Discovery & Routing (`ImageGenerationPolicy`, `EndpointAutoDetector`):**
  * **OpenRouter (`OPENROUTER_CHAT_MODALITIES`):** Automatically detects image-capable models from `/models` `architecture.output_modalities`, persisted in `provider_configs.imageCapableModelsJson` (`DiscoveredImageModel(modelId, supportsTextOutput)`), with fallback heuristics for known image models. Sends `modalities: ["image", "text"]` (hybrid) or `["image"]` (dedicated) on `/chat/completions` and extracts inline `data:image/...;base64,...` payloads from prose into clean image cards.
  * **Google Gemini AI Studio:** Routes native Gemini image models (`GEMINI_NATIVE_IMAGE`, e.g., `gemini-2.5-flash-image`, `nano-banana*`) to `:generateContent` (`responseModalities: ["TEXT", "IMAGE"]`, `imageConfig.aspectRatio`) and Imagen models (`GEMINI_IMAGEN`, `imagen-*`) to the `:predict` endpoint.
  * **OpenAI & OpenAI-Compatible (`OPENAI_IMAGES_API`):** Routes dedicated image models (`gpt-image-*`, `dall-e-*`, `flux-*`, `sdxl`, etc.) to `/images/generations` and multipart `/images/edits` when refining a previous image.
* **Bounded Conversational Follow-Up Editing:** Follow-up turns automatically attach up to `1` (`MAX_FOLLOWUP_CONTEXT_IMAGES`) most recent generated image as editing context without requiring manual re-attachment.

---

## 2. Model Selector, Composer & Gallery UX

* **Model Selector (`ModelSelectorSheet`):** Image-capable models display an **Image** badge and can be isolated with the **Image** filter chip.
* **Composer Image Options (`ImageOptionsSheet`):** When an image-capable model is active, a compact **Image** pill appears in the composer opening a bottom sheet with:
  * **Generate images** toggle (shown only for hybrid text+image models; turning it OFF streams a plain text response).
  * **Aspect Ratio** selector: `Auto`, `1:1`, `16:9`, `9:16`, `4:3`, `3:4`.
* **Inline Gallery & Viewer (`GeneratedImageGallery`):**
  * Pulsing placeholder card while image generation is in progress.
  * Rounded inline image cards with optional revised-prompt captions and quick overlay actions.
  * Fullscreen lightbox (`GeneratedImageLightboxDialog`) supporting pinch-to-zoom and double-tap zoom.
  * **Save to Gallery:** Exports via `MediaStore` to `Pictures/Agent Mesh`.
  * **Share:** Shares via `FileProvider` from the `shared_images/` cache.

---

## 3. Storage Isolation, Cleanup & Backup Opt-In

* **Private File Storage (`GeneratedImageStore`):** Raw image bytes are never stored in SQLite. Persisted images are saved under app-private `filesDir/generated_images/<threadId>/` (enforcing a 20 MB per-image cap), with lightweight metadata (`PersistedGeneratedImage`) stored in `messages.generatedImagesJson`.
* **Incognito Isolation:** Generated images in Incognito chats remain strictly in memory (`ConcurrentHashMap`, zero disk writes) and are purged when leaving Incognito.
* **Deterministic Cleanup:** **Regenerate**, **Edit & Branch**, **Delete Thread**, and **Wipe All Local Data** cleanly delete all associated generated image files.
* **Upfront Backup Choice (`BackupImagesDialog`, `DataExportManager`, `AutoBackupWorker`):**
  * Whenever persisted generated images exist, both manual **Export All Data** and **Back up now** present an upfront dialog reporting exact image count and total storage size, allowing the user to choose text-only JSON/ZIP or a `.zip` archive bundling `backup.json` + `images/<threadId>/...`.
  * Settings → Automatic Backups includes a persistent **Include generated images** toggle (`autoBackupIncludeImages`, default `false`).
