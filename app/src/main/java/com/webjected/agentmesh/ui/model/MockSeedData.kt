package com.webjected.agentmesh.ui.model

import com.webjected.agentmesh.data.local.llm.RamCompatibility

object MockSeedData {

    val starterPrompts = listOf(
        StarterPromptUi(
            label = "Check GitHub PRs via MCP",
            prompt = "Check our open GitHub PRs via MCP and summarize priorities.",
        ),
        StarterPromptUi(
            label = "Schedule daily briefing",
            prompt = "Create a daily 07:30 background task for my GitHub & Calendar briefing.",
        ),
        StarterPromptUi(
            label = "Test local model offline",
            prompt = "Run a quick local on-device reasoning test and report token speed.",
        ),
    )

    val models = listOf(
        ModelOptionUi(
            id = "qwen-2.5-3b",
            name = "Qwen 2.5 3B",
            shortName = "Qwen 2.5 3B",
            runtime = ModelRuntime.LOCAL,
            provider = "On-Device · LiteRT-LM",
            quantization = "INT4",
            ramLabel = "2.1 GB RAM",
            speedOrLatency = "28.4 tok/s",
            sizeLabel = "1.8 GB",
            installed = true,
            ramCompatibility = RamCompatibility.RECOMMENDED,
        ),
        ModelOptionUi(
            id = "gemma-3-1b",
            name = "Gemma 3 1B IT",
            shortName = "Gemma 3 1B",
            runtime = ModelRuntime.LOCAL,
            provider = "On-Device · LiteRT-LM",
            quantization = "INT4",
            ramLabel = "1.2 GB RAM",
            speedOrLatency = "41.2 tok/s",
            sizeLabel = "0.7 GB",
            installed = true,
            ramCompatibility = RamCompatibility.RECOMMENDED,
        ),
        ModelOptionUi(
            id = "llama-3.2-3b",
            name = "Llama 3.2 3B Instruct",
            shortName = "Llama 3.2 3B",
            runtime = ModelRuntime.LOCAL,
            provider = "Hugging Face · LiteRT-LM",
            quantization = "INT4",
            ramLabel = "2.2 GB RAM",
            speedOrLatency = "31.2 tok/s",
            sizeLabel = "1.9 GB",
            installed = false,
            requiresAuth = true,
            authSourceLabel = "Hugging Face",
            ramCompatibility = RamCompatibility.TIGHT,
        ),
        ModelOptionUi(
            id = "gemma-3n-e4b",
            name = "Gemma 3n E4B",
            shortName = "Gemma 3n E4B",
            runtime = ModelRuntime.LOCAL,
            provider = "Hugging Face · LiteRT-LM",
            quantization = "INT4",
            ramLabel = "3.4 GB RAM",
            speedOrLatency = "19.5 tok/s",
            sizeLabel = "2.9 GB",
            installed = false,
            requiresAuth = true,
            authSourceLabel = "Hugging Face",
            ramCompatibility = RamCompatibility.INSUFFICIENT,
        ),
        ModelOptionUi(
            id = "claude-3-7",
            name = "Claude 3.7 Sonnet",
            shortName = "Claude 3.7",
            runtime = ModelRuntime.BYOK,
            provider = "Anthropic",
            speedOrLatency = "Avg 1.1s",
        ),
        ModelOptionUi(
            id = "gpt-4o-mini",
            name = "GPT-4o mini",
            shortName = "GPT-4o mini",
            runtime = ModelRuntime.BYOK,
            provider = "OpenAI",
            speedOrLatency = "Avg 0.8s",
        ),
        ModelOptionUi(
            id = "deepseek-r1",
            name = "DeepSeek R1",
            shortName = "DeepSeek R1",
            runtime = ModelRuntime.BYOK,
            provider = "OpenRouter",
            speedOrLatency = "Avg 1.6s",
        ),
    )

    val byokProviders = listOf(
        ByokProviderUi(
            id = "anthropic",
            name = "Anthropic",
            baseUrl = "https://api.anthropic.com/v1",
            apiKey = "sk-ant-api03-••••••••••••••••9x2A",
            isConnected = true,
        ),
        ByokProviderUi(
            id = "openai",
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            apiKey = "sk-proj-••••••••••••••••••••4fK1",
            isConnected = true,
        ),
        ByokProviderUi(
            id = "openrouter",
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            apiKey = "sk-or-v1-••••••••••••••••••8mQ0",
            isConnected = true,
        ),
        ByokProviderUi(
            id = "custom",
            name = "Custom OpenAI-Compatible (Ollama / vLLM / Gemini)",
            baseUrl = "http://192.168.1.42:11434/v1",
            apiKey = "",
            isConnected = false,
            supportsCustomBaseUrl = true,
        ),
    )

    val mcpServers = listOf(
        McpServerUi(
            id = "github",
            name = "GitHub",
            url = "https://mcp.github.local/sse",
            toolCount = 12,
            enabled = true,
            isBuiltIn = false,
        ),
        McpServerUi(
            id = "calendar",
            name = "Calendar",
            url = "mcp://android.calendar.provider",
            toolCount = 3,
            enabled = true,
            isBuiltIn = true,
        ),
        McpServerUi(
            id = "filesystem",
            name = "App Sandbox Files",
            url = "mcp://device.storage/sandbox",
            toolCount = 5,
            enabled = true,
            isBuiltIn = true,
        ),
        McpServerUi(
            id = "fetch",
            name = "Web Fetch & Device Time",
            url = "mcp://android.builtin.utilities",
            toolCount = 3,
            enabled = true,
            isBuiltIn = true,
        ),
    )

    val threads = listOf(
        ChatThreadUi(
            id = "t1",
            title = "Open PRs & Android M3 Audit",
            timeLabel = "Just now",
            group = ThreadGroup.TODAY,
            isPinned = true,
            messages = listOf(
                ChatMessageUi(
                    id = "m1",
                    role = MessageRole.USER,
                    text = "Check our open GitHub PRs in agent-mesh-android and summarize what needs my review today.",
                ),
                ChatMessageUi(
                    id = "m2",
                    role = MessageRole.ASSISTANT,
                    thinkingText = "I should query the connected GitHub MCP server for open pull requests in agent-mesh/android-client, check CI status on each, and summarize the highest-priority review items with a concise code example.",
                    thinkingSeconds = 2,
                    thinkingExpanded = false,
                    toolCall = ToolCallUi(
                        uri = "mcp://github · list_open_prs",
                        status = ToolCallStatus.SUCCESS,
                        latencyLabel = "420ms",
                        expanded = false,
                        argsJson = """{
  "repo": "agent-mesh/android-client",
  "state": "open",
  "limit": 5
}""",
                        resultJson = """{
  "count": 2,
  "pull_requests": [
    {
      "number": 142,
      "title": "feat(workmanager): add MCP background runner",
      "author": "m-weber",
      "checks": "passing"
    },
    {
      "number": 139,
      "title": "fix(litert): release GPU delegate on pause",
      "author": "s-chen",
      "checks": "passing"
    }
  ]
}""",
                    ),
                    text = "You have **2 open pull requests** ready for review in `agent-mesh/android-client`. Both pass CI checks:\n\n1. **#142 — MCP Background Runner** by `m-weber`: Adds a `CoroutineWorker` that executes scheduled MCP tool chains while respecting battery & network constraints.\n2. **#139 — GPU Delegate Release Fix** by `s-chen`: Prevents memory spikes when switching away from local Qwen 2.5 inference.",
                    codeBlock = CodeBlockUi(
                        language = "kotlin",
                        code = """class McpTaskWorker(ctx: Context, params: WorkerParameters)
  : CoroutineWorker(ctx, params) {
  override suspend fun doWork(): Result {
    val result = mcpClient.call("github", "list_open_prs")
    return if (result.isSuccess) Result.success() else Result.retry()
  }
}""",
                    ),
                    telemetry = "1.2s · BYOK · Claude 3.7",
                ),
            ),
        ),
        ChatThreadUi(
            id = "t2",
            title = "Morning GitHub & Calendar Digest",
            timeLabel = "07:30",
            group = ThreadGroup.TODAY,
            isScheduled = true,
            messages = listOf(
                ChatMessageUi(
                    id = "m20",
                    role = MessageRole.USER,
                    text = "Fetch today's calendar events and any assigned GitHub PRs. Output a 3-bullet priority summary under 120 words.",
                ),
                ChatMessageUi(
                    id = "m21",
                    role = MessageRole.ASSISTANT,
                    text = "• **10:00 Design Sync** — Review Alabaster & Glacier Compose tokens before Milestone 1 freeze.\n• **PR #142** — Ready for final merge once WorkManager foreground service type is verified.\n• **PR #139** — Low-risk memory cleanup; safe to approve before lunch.",
                    telemetry = "2.4s · Scheduled · Claude 3.7",
                ),
            ),
        ),
        ChatThreadUi(
            id = "t3",
            title = "Local Qwen 2.5 Quantization Notes",
            timeLabel = "Yesterday",
            group = ThreadGroup.YESTERDAY,
            messages = listOf(
                ChatMessageUi(
                    id = "m31",
                    role = MessageRole.USER,
                    text = "How much RAM does Qwen 2.5 3B INT4 need on Android?",
                ),
                ChatMessageUi(
                    id = "m32",
                    role = MessageRole.ASSISTANT,
                    text = "With **INT4** quantization via **LiteRT-LM** and a 4096-token KV cache, **Qwen 2.5 3B** requires roughly **2.1 GB of RAM**. It runs comfortably offline on 8 GB Android devices without triggering LMKD.",
                    telemetry = "28.4 tok/s · Local · Qwen 2.5 3B",
                ),
            ),
        ),
        ChatThreadUi(
            id = "t4",
            title = "Morning Briefing Prompt Draft",
            timeLabel = "Dec 12",
            group = ThreadGroup.PREVIOUS_7_DAYS,
            messages = listOf(
                ChatMessageUi(
                    id = "m41",
                    role = MessageRole.USER,
                    text = "Draft a concise prompt for my 07:30 GitHub + Calendar background task.",
                ),
                ChatMessageUi(
                    id = "m42",
                    role = MessageRole.ASSISTANT,
                    text = "Use this structured prompt for reliable background execution:\n\n\"Fetch today's calendar events and any assigned GitHub PRs. Output a 3-bullet priority summary under 120 words.\"",
                    telemetry = "0.9s · BYOK · Claude 3.7",
                ),
            ),
        ),
    )

    val tasks = listOf(
        ScheduledTaskUi(
            id = "task-1",
            title = "Morning GitHub & Calendar Briefing",
            prompt = "Fetch today's calendar events and any assigned GitHub PRs. Output a 3-bullet priority summary under 120 words.",
            scheduleLabel = "Daily · 07:30",
            modelLabel = "Claude 3.7 (BYOK)",
            mcpServerIds = listOf("github", "calendar"),
            requireWifi = true,
            requireCharging = false,
            isEnabled = true,
            lastRunLabel = "Today 07:30",
            lastStatus = "Success",
            runLog = TaskRunLogUi(
                durationLabel = "2.4s",
                tokenCountLabel = "642 tokens",
                calls = listOf(
                    TaskToolTraceUi("mcp://calendar · get_agenda", "180ms", "Success"),
                    TaskToolTraceUi("mcp://github · list_open_prs", "410ms", "Success"),
                ),
                summary = "3 meetings today (Design Sync at 10:00). 2 PRs awaiting review (#142, #139). Notification delivered.",
            ),
        ),
        ScheduledTaskUi(
            id = "task-2",
            title = "Local Document Summarizer",
            prompt = "Scan newly added PDFs in the sandbox folder and generate a concise markdown digest offline.",
            scheduleLabel = "On Charging & Wi-Fi",
            modelLabel = "Qwen 2.5 3B (Local)",
            mcpServerIds = listOf("filesystem"),
            requireWifi = true,
            requireCharging = true,
            isEnabled = true,
            lastRunLabel = "Yesterday 23:15",
            lastStatus = "Success",
            runLog = TaskRunLogUi(
                durationLabel = "14.2s (On-Device)",
                tokenCountLabel = "1,180 tokens",
                calls = listOf(
                    TaskToolTraceUi("mcp://filesystem · list_recent", "45ms", "Success"),
                    TaskToolTraceUi("mcp://filesystem · write_summary", "28ms", "Success"),
                ),
                summary = "Indexed 4 new PDFs in /Documents/Specs completely offline. Saved digest to local Room DB.",
            ),
        ),
        ScheduledTaskUi(
            id = "task-3",
            title = "Competitor Price Watch",
            prompt = "Fetch pricing pages from our 3 monitored URLs and report any tier or quota changes.",
            scheduleLabel = "Every 6 hours",
            modelLabel = "GPT-4o mini (BYOK)",
            mcpServerIds = listOf("fetch"),
            requireWifi = true,
            requireCharging = false,
            isEnabled = false,
            lastRunLabel = "Dec 11 18:00",
            lastStatus = "Paused",
            runLog = TaskRunLogUi(
                durationLabel = "1.9s",
                tokenCountLabel = "410 tokens",
                calls = listOf(
                    TaskToolTraceUi("mcp://fetch · get_url", "620ms", "Success"),
                ),
                summary = "No pricing tier changes detected across 3 monitored endpoints.",
            ),
        ),
    )
}
