package com.agentx.core.agent.orchestrator

import com.agentx.core.agent.actions.AgentActionRequest
import com.agentx.core.agent.actions.AgentActionType
import com.agentx.core.agent.actions.AgentRuntimeHost
import com.agentx.core.agent.actions.BuiltInUnitConverter
import com.agentx.core.agent.actions.LiveDeviceDiagnosticsTool
import com.agentx.core.agent.tools.CalculatorTool
import com.agentx.core.agent.tools.SystemTimeTool
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryQuery
import com.agentx.core.memory.MemoryType
import com.agentx.core.rag.RagEngine
import java.util.Locale
import java.util.UUID

data class RoutedAgentOutcome(
    val senderTitle: String,
    val markdownContent: String,
    val executedToolId: String,
    val memorySummary: String? = null
)

/**
 * Deterministic sub-2ms AI Agent intent & command router for built-in Tools, Functions,
 * and Android Agentic Actions. Ensures immediate, zero-hallucination execution for clear
 * commands and natural action requests without relying solely on tiny local model tool syntax.
 */
object NaturalLanguageAgentRouter {

    private val TIMER_REGEX = Regex(
        """^(?:/timer\s*|set\s+(?:a\s+)?timer\s+(?:for\s+)?|start\s+(?:a\s+)?(?:countdown|timer)\s+(?:for|of)\s+)(\d+(?:\.\d+)?)\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hrs|hour|hours|s|m|h)\b(?:\s+(?:(?:for|called|named|labeled)\s+)?(.+))?$""",
        RegexOption.IGNORE_CASE
    )
    private val ALARM_REGEX = Regex(
        """^(?:/alarm\s*|set\s+(?:an\s+)?alarm\s+(?:for|at)\s+)(\d{1,2})(?::(\d{2}))?\s*(am|pm)?\b(?:\s+(?:(?:for|called|named|labeled)\s+)?(.+))?$""",
        RegexOption.IGNORE_CASE
    )
    private val CONVERT_REGEX = Regex(
        """^(?:/convert\s+|convert\s+)(-?\d+(?:\.\d+)?)\s*([a-zA-Z°µ/]+)\s+(?:to|into|in)\s+([a-zA-Z°µ/]+)(?:\s+(?:for|of)\s+(.+))?$""",
        RegexOption.IGNORE_CASE
    )
    private val REMEMBER_REGEX = Regex(
        """^(?:/remember\s+|remember\s+(?:that\s+)?|save\s+(?:to|in)\s+memory(?:\s*:)?\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val RECALL_REGEX = Regex(
        """^(?:/recall(?:\s+(.*))?|what\s+do\s+you\s+remember(?:\s+(?:about\s+)?(.*))?|search\s+memory(?:\s+(?:for\s+)?(.*))?)$""",
        RegexOption.IGNORE_CASE
    )
    private val OPEN_SCREEN_REGEX = Regex(
        """^(?:/open\s+|open\s+|go\s+to\s+)(?:the\s+)?(settings|rag|rag\s*&?\s*connections|knowledge\s+base|models|agents|teams|profile)(?:\s+screen|\s+tab|\s+page)?$""",
        RegexOption.IGNORE_CASE
    )
    private val COPY_REGEX = Regex(
        """^(?:/copy\s+|copy\s+(?:to\s+clipboard\s*)?:?\s*)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val CALENDAR_REGEX = Regex(
        """^(?:/calendar\s+|(?:schedule|add|create)\s+(?:a\s+)?calendar\s+(?:event|meeting|appointment)(?:\s*:|\s+for|\s+called)?\s+)(.+)$""",
        RegexOption.IGNORE_CASE
    )
    private val EMAIL_REGEX = Regex(
        """^(?:/email\s+|(?:compose|draft|send)\s+(?:an\s+)?email\s+to\s+)(\S+@\S+\.\S+)(?:\s+(?:about|subject)\s+(.+))?$""",
        RegexOption.IGNORE_CASE
    )
    private val CALC_NL_REGEX = Regex(
        """^(?:calculate|compute|evaluate)\s+([0-9+\-*/().%\^\s]+)$""",
        RegexOption.IGNORE_CASE
    )
    private val DEVICE_NL_REGEX = Regex(
        """^(?:/device|/battery|(?:check|show|what\s+is|what's)\s+(?:my\s+)?(?:battery|device\s+status|device\s+info|system\s+status|telemetry)\??)$""",
        RegexOption.IGNORE_CASE
    )
    private val TIME_NL_REGEX = Regex(
        """^(?:/time|what\s+time\s+is\s+it\??|current\s+(?:date\s+and\s+)?time|what\s+is\s+(?:today'?s\s+)?(?:date|time)\??)$""",
        RegexOption.IGNORE_CASE
    )

    suspend fun tryRoute(
        rawPrompt: String,
        memoryManager: DefaultLongTermMemoryManager? = null,
        ragEngine: RagEngine? = null,
        isMedicalApp: Boolean = false
    ): RoutedAgentOutcome? {
        val trimmed = rawPrompt.trim()
        if (trimmed.isEmpty()) return null
        // Strip sentence-ending punctuation (Gboard auto-period) on non-structured commands, while preserving JSON/slash syntax
        val text = if (trimmed.startsWith("/") || trimmed.endsWith("}")) trimmed
        else trimmed.replace(Regex("""(?<=[a-zA-Z])[.!?]+$"""), "").trim()
        if (text.isEmpty()) return null
        val lower = text.lowercase()

        if (lower == "/actions" || lower == "/tools" || lower == "/agent") {
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Built-in Agent Catalog",
                markdownContent = buildHelpCatalog(isMedicalApp),
                executedToolId = "agent_catalog"
            )
        }

        // 1. Timer agentic action
        TIMER_REGEX.matchEntire(text)?.let { m ->
            val qty = m.groupValues[1].toDoubleOrNull() ?: 1.0
            val unit = m.groupValues[2].lowercase()
            val label = m.groupValues[3].trim().ifBlank { "AgentX Timer" }
            val seconds = when {
                unit.startsWith("h") -> (qty * 3600.0).toInt()
                unit.startsWith("m") -> (qty * 60.0).toInt()
                else -> qty.toInt()
            }.coerceIn(1, 86400)
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = AgentActionType.SET_TIMER,
                    title = "Set Countdown Timer ($seconds s)",
                    payload = mapOf("seconds" to seconds.toString(), "label" to label)
                )
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Timer Action",
                markdownContent = outcome.summaryMarkdown,
                executedToolId = "action_set_timer",
                memorySummary = "Set timer for $seconds s ($label)"
            )
        }

        // 2. Alarm agentic action
        ALARM_REGEX.matchEntire(text)?.let { m ->
            var hour = m.groupValues[1].toIntOrNull() ?: 7
            val minute = m.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
            val amPm = m.groupValues[3].lowercase()
            val label = m.groupValues[4].trim().ifBlank { "AgentX Alarm" }
            if (amPm == "pm" && hour in 1..11) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            hour = hour.coerceIn(0, 23)
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = AgentActionType.SET_ALARM,
                    title = String.format(Locale.US, "Set Alarm %02d:%02d", hour, minute),
                    payload = mapOf("hour" to hour.toString(), "minute" to minute.toString(), "label" to label)
                )
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Alarm Action",
                markdownContent = outcome.summaryMarkdown,
                executedToolId = "action_set_alarm",
                memorySummary = "Set alarm for $hour:$minute ($label)"
            )
        }

        // 3. Unit & lab converter
        CONVERT_REGEX.matchEntire(text)?.let { m ->
            val value = m.groupValues[1].toDoubleOrNull() ?: return null
            val from = m.groupValues[2]
            val to = m.groupValues[3]
            val analyte = m.groupValues[4]
            val res = BuiltInUnitConverter.convert(value, from, to, analyte)
            val md = res.fold(
                onSuccess = { it.second },
                onFailure = { "Unit conversion error: ${it.message}" }
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Unit Converter",
                markdownContent = md,
                executedToolId = "unit_convert"
            )
        }

        // 4. Deterministic math expressions via NL ("calculate 15 * (4 + 6)")
        CALC_NL_REGEX.matchEntire(text)?.let { m ->
            val expr = m.groupValues[1].trim()
            val res = runCatching { CalculatorTool.evaluateMathExpression(expr) }
            if (res.isSuccess) {
                val value = res.getOrThrow()
                val formatted = if (value % 1.0 == 0.0 && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()
                return RoutedAgentOutcome(
                    senderTitle = "AgentX • Calculator Tool",
                    markdownContent = "## Math Result\n\n• Expression: `$expr`\n• Result: **$formatted**",
                    executedToolId = "tool_math_calc"
                )
            }
        }

        // 5. Persistent Memory Save
        REMEMBER_REGEX.matchEntire(text)?.let { m ->
            val fact = m.groupValues[1].trim()
            if (fact.isNotBlank() && memoryManager != null) {
                val key = "note_${UUID.randomUUID().toString().take(8)}"
                memoryManager.store(
                    MemoryEntry(
                        id = "agent_mem_${UUID.randomUUID()}",
                        type = MemoryType.RECENT,
                        key = key,
                        content = fact,
                        tags = listOf("agent_saved", "recent"),
                        importance = 0.92f,
                        isPinned = true,
                        source = "agent_action",
                        isUsableInCurrentChat = true
                    )
                )
                return RoutedAgentOutcome(
                    senderTitle = "AgentX • Memory Saved",
                    markdownContent = "## Saved to Persistent Memory\n• Tier: **Recent (Active)**\n• Note: **$fact**\n\nI will retain this context across conversations.",
                    executedToolId = "save_memory",
                    memorySummary = fact
                )
            }
        }

        // 6. Memory Recall
        RECALL_REGEX.matchEntire(text)?.let { m ->
            if (memoryManager != null) {
                val query = (m.groupValues[1].ifBlank { m.groupValues[2].ifBlank { m.groupValues[3] } }).trim()
                val hits = memoryManager.search(MemoryQuery(query = query, limit = 8))
                    .filterNot { it.key.startsWith("cap_") }
                val md = if (hits.isEmpty()) {
                    "No saved memory notes matched `${query.ifBlank { "all" }}`. Try saying `Remember that ...` to store facts."
                } else {
                    buildString {
                        appendLine("## Recalled Memories (${hits.size})")
                        hits.forEach { entry ->
                            appendLine("• **[${entry.resolvedTier.displayName}]** ${entry.content}")
                        }
                    }.trim()
                }
                return RoutedAgentOutcome(
                    senderTitle = "AgentX • Memory Recall",
                    markdownContent = md,
                    executedToolId = "recall_memory"
                )
            }
        }

        // 7. In-App Navigation Action
        OPEN_SCREEN_REGEX.matchEntire(text)?.let { m ->
            val rawScreen = m.groupValues[1].lowercase().trim()
            val normalized = when {
                rawScreen.contains("rag") || rawScreen.contains("knowledge") -> "settings"
                rawScreen.contains("setting") -> "settings"
                rawScreen.contains("model") -> "models"
                rawScreen.contains("agent") -> "agents"
                rawScreen.contains("team") -> "teams"
                rawScreen.contains("profile") -> "profile"
                else -> "settings"
            }
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = AgentActionType.OPEN_SCREEN,
                    title = "Open $normalized",
                    payload = mapOf("screen" to normalized)
                )
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • App Navigation",
                markdownContent = outcome.summaryMarkdown,
                executedToolId = "action_open_screen"
            )
        }

        // 8. Copy to Clipboard Action
        COPY_REGEX.matchEntire(text)?.let { m ->
            val toCopy = m.groupValues[1].trim()
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = AgentActionType.COPY_CLIPBOARD,
                    title = "Copy Text to Clipboard",
                    payload = mapOf("text" to toCopy, "label" to "AgentX Clip")
                )
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Clipboard Action",
                markdownContent = outcome.summaryMarkdown,
                executedToolId = "action_copy_clipboard"
            )
        }

        // 9. Calendar Event Action
        CALENDAR_REGEX.matchEntire(text)?.let { m ->
            val title = m.groupValues[1].trim()
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = AgentActionType.CREATE_CALENDAR_EVENT,
                    title = "Create Calendar Event",
                    payload = mapOf("title" to title)
                )
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Calendar Action",
                markdownContent = outcome.summaryMarkdown,
                executedToolId = "action_create_calendar_event"
            )
        }

        // 10. Email Composer Action
        EMAIL_REGEX.matchEntire(text)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val subject = m.groupValues[2].trim()
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = AgentActionType.COMPOSE_EMAIL,
                    title = "Compose Email",
                    payload = mapOf("to" to recipient, "subject" to subject)
                )
            )
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Email Action",
                markdownContent = outcome.summaryMarkdown,
                executedToolId = "action_compose_email"
            )
        }

        // 11. Live Device Telemetry / Battery / Connectivity
        if (DEVICE_NL_REGEX.matches(text)) {
            val md = LiveDeviceDiagnosticsTool.formatSnapshot(AgentRuntimeHost.readTelemetry())
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Device Telemetry",
                markdownContent = md,
                executedToolId = "device_diagnostics"
            )
        }

        // 11b. Live Date & Time
        if (TIME_NL_REGEX.matches(text)) {
            val res = SystemTimeTool().execute("{}")
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Clock Tool",
                markdownContent = res.output,
                executedToolId = "tool_datetime"
            )
        }

        // 12. List Indexed RAG Documents
        if (lower == "/docs" || lower == "list documents" || lower == "list uploaded docs") {
            val docs = ragEngine?.indexedDocuments.orEmpty()
            val md = if (docs.isEmpty()) {
                "No RAG documents are uploaded yet. Say `open settings` or use the paperclip button to upload PDF, DOCX, CSV, or TXT files."
            } else {
                "## Knowledge Base Documents (${docs.size})\n" +
                    docs.joinToString("\n") { "• **${it.second}**" }
            }
            return RoutedAgentOutcome(
                senderTitle = "AgentX • Knowledge Base",
                markdownContent = md,
                executedToolId = "rag_search"
            )
        }

        return null
    }

    fun buildHelpCatalog(isMedicalApp: Boolean): String = buildString {
        appendLine("## Built-In AI Agent (Tools, Functions & Actions)")
        appendLine("You can trigger these directly in natural language, via `/commands`, or autonomously during AI chat:")
        appendLine()
        appendLine("**Tools & Calculators**")
        appendLine("• `Calculate <expr>` or `/calc 15 * (4 + 6) / 2` — Exact arithmetic")
        appendLine("• `Convert 70 kg to lb` or `/convert 180 mg/dL to mmol/L` — Unit & clinical lab conversions")
        if (isMedicalApp) {
            appendLine("• `/egfr`, `/crcl`, `/qtc`, `/gap`, `/na`, `/ca`, `/curb65`, `/bmi`, `/drug` — Clinical scoring & interactions")
        } else {
            appendLine("• `/json {...}` — Validate JSON syntax & byte size")
            appendLine("• `/summary <text>` — Key sentence extractive summary")
        }
        appendLine("• `/time` — UTC & local device clock")
        appendLine()
        appendLine("**System & Memory Functions**")
        appendLine("• `Check battery` / `/device` — Real battery %, thermal, network & RAM")
        appendLine("• `Remember that <fact>` / `/remember <fact>` — Persist facts across sessions")
        appendLine("• `What do you remember` / `/recall <topic>` — Recall saved memory")
        appendLine("• `/docs` — Inspect uploaded RAG Knowledge Base documents")
        appendLine()
        appendLine("**Android Agentic Actions**")
        appendLine("• `Set a timer for 10 minutes` or `/timer 5 min Tea` — Opens Android Clock timer")
        appendLine("• `Set an alarm for 7:30 am` or `/alarm 7:30 Morning` — Sets Android Clock alarm")
        appendLine("• `Schedule calendar event Review at 4pm` — Pre-fills Calendar event")
        appendLine("• `Compose email to user@example.com about Report` — Opens email draft")
        appendLine("• `Copy to clipboard: <text>` — Copies text immediately")
        appendLine("• `Open settings` / `Open models` / `Open agents` — Navigates inside AgentX")
    }.trim()
}
