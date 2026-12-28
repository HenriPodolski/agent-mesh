# On-Device Local Models (LiteRT-LM)

> Back to [Feature Specification Index](../FEATURE_SPEC.md)

## 1. Runtime & Curated Catalog

* **Inference Engine (`LiteRtLmClient`):** Powered by Google **LiteRT-LM** (`com.google.ai.edge.litertlm:litertlm-android`) running `.litertlm` models completely offline on-device.
* **Curated Download Catalog:**
  * `Qwen 2.5 1.5B Instruct` — ungated, `Q8`, `2.0 GB RAM`, `1.1 GB` download (available directly from first-run onboarding)
  * `Gemma 3 1B IT` — gated via Hugging Face, `INT4`, `1.2 GB RAM`, `0.7 GB` download
  * `Llama 3.2 3B` — gated via Hugging Face, `INT4`, `2.2 GB RAM`, `1.9 GB` download
* **SAF Sideload Import:** Users can tap **Import `.litertlm`** in Settings → On-Device Models to register locally transferred `.litertlm` files via Android SAF without downloading.
* **Delete Confirmation:** Tapping delete on an installed model opens a confirmation dialog showing the model name and file size before removing disk files and resetting catalog state.

---

## 2. Device RAM Guardrails & CPU Fallback

* **Locale-Safe RAM Assessment (`DeviceMemoryMonitor`):** Displays real device free/total RAM and evaluates model compatibility safely across all number formats (including decimal commas):
  * **Recommended:** Sufficient RAM for comfortable execution.
  * **Low RAM:** Shows an explicit confirmation warning dialog before downloading or loading and automatically reduces context length to `2048` tokens.
  * **Insufficient RAM:** Hard-blocks downloading, loading, and running models that would trigger OOM/LMKD kills (while permitting an already-loaded active model to finish safely).
* **CPU Fallback Detection:** When GPU/NPU acceleration fails or is unsupported, falls back gracefully to CPU inference, displaying `Local (CPU fallback)` in message telemetry and a **CPU Fallback Active** indicator in the On-Device Models sheet.
* **Memory Pressure Management:** `LiteRtLmClient.releaseEngine()` hooks into `ComponentCallbacks2.onTrimMemory` and runs native cleanup off the main thread to avoid ANRs and Android LMKD kills.

---

## 3. Gated Hugging Face Auth & Resumable Downloads

* **Hugging Face Token Auth (`HuggingFaceDownloadAuth`):**
  * Stores optional classic or fine-grained Hugging Face access tokens in `TinkKeyVault` (`hf_access_token`), normalizing whitespace, newlines, and accidental `Bearer ` prefixes.
  * Redirect-safe header policy preserves `Authorization: Bearer` across `huggingface.co` / `*.huggingface.co` / `hf.co` redirects while stripping auth headers from pre-signed S3/CloudFront/CDN targets and unrelated hosts.
  * Inline **Verify access** action provides clear HTTP/license diagnostics, paired with an **Accept license** link opening the gated model's repository page.
* **Resumable Foreground Downloads (`ModelDownloadWorker`):**
  * Runs as a foreground `CoroutineWorker` (`FOREGROUND_SERVICE_TYPE_DATA_SYNC`) with live progress and cancellation support.
  * Supports HTTP `Range` resumption via `.part` staging files, `StatFs` free-storage pre-checks, and atomic rename on completion.

---

## 4. Offline Mode & Interrupted-Stream Handling

* **Offline Controls (`SettingsDataStore`):** Supports **Offline Mode** (`simulateOfflineMode`) for testing/local-only usage and **Offline Auto-Fallback** (`offlineAutoFallback`, default `true`) for switching gracefully to installed local models when offline.
* **No Silent Cloud Fallback:** If a selected local model fails to initialize or run, Agent Mesh surfaces an actionable error card with **Retry** and **Switch model** instead of silently sending the prompt to a cloud provider.
* **Crash / OOM Recovery:** If an on-device generation is interrupted by a low-memory kill or `OutOfMemoryError`, reopening the thread renders a clear recovery card with **Switch model** and **Retry**.
