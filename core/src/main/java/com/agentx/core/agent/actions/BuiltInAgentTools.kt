package com.agentx.core.agent.actions

import com.agentx.core.agent.tools.ToolDefinition
import com.agentx.core.agent.tools.ToolExecutionResult
import com.agentx.core.agent.tools.ToolExecutor
import com.agentx.core.agent.tools.ToolParameter
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryQuery
import com.agentx.core.memory.MemoryType
import com.agentx.core.rag.RagEngine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale
import java.util.UUID

/** Deterministic unit & clinical lab conversion tool. */
class UnitConverterTool : ToolExecutor {
    override val definition = ToolDefinition(
        name = "unit_convert",
        description = "Converts units accurately across mass (kg/lb/g/oz), temperature (C/F/K), length (cm/m/in/ft/km/mi), volume (mL/L/floz), data (MB/GB/TB), time (s/min/hr), and clinical labs (mg/dL <-> mmol/L, umol/L).",
        parameters = listOf(
            ToolParameter("value", "number", "Numeric value to convert"),
            ToolParameter("from", "string", "Source unit, e.g. 'lb', 'mg/dL', 'C'"),
            ToolParameter("to", "string", "Target unit, e.g. 'kg', 'mmol/L', 'F'"),
            ToolParameter("analyte", "string", "Optional analyte hint for lab units: glucose, cholesterol, calcium, creatinine", isRequired = false)
        )
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject
            val value = obj["value"]?.jsonPrimitive?.doubleOrNull
                ?: error("Missing numeric 'value' argument")
            val from = obj["from"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val to = obj["to"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val analyte = obj["analyte"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val converted = BuiltInUnitConverter.convert(value, from, to, analyte).getOrThrow()
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, converted.second)
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }
}

/** Real Android/JVM hardware, battery, thermal, RAM, and network status tool. */
class LiveDeviceDiagnosticsTool : ToolExecutor {
    override val definition = ToolDefinition(
        name = "device_diagnostics",
        description = "Reads live device battery %, charging source, thermal status, Wi-Fi/cellular connectivity, and available RAM.",
        parameters = emptyList()
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        val snap = AgentRuntimeHost.readTelemetry()
        val md = formatSnapshot(snap)
        return ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, md)
    }

    companion object {
        fun formatSnapshot(snap: DeviceTelemetrySnapshot): String = buildString {
            appendLine("## Device Hardware & Live Telemetry")
            appendLine("• Device: **${snap.deviceModel}** (${snap.osVersion})")
            appendLine("• CPU Cores: **${snap.cpuCores}** • ABI: `${snap.primaryAbi}`")
            if (snap.batteryPercent != null) {
                val tempSuffix = snap.batteryTempCelsius?.let { " • ${String.format(Locale.US, "%.1f", it)}°C" }.orEmpty()
                appendLine("• Battery: **${snap.batteryPercent}%** (${snap.chargingSource}$tempSuffix)")
            }
            appendLine("• Thermal Status: **${snap.thermalState}**")
            appendLine("• Network: **${snap.networkStatus}**")
            if (snap.totalRamMb > 0L) {
                appendLine("• System RAM Free: **${snap.availableRamMb} MB** / ${snap.totalRamMb} MB${if (snap.lowMemoryWarning) " (Low Memory)" else ""}")
            }
        }.trim()
    }
}

/** Persistent agent memory writer (INSTANT or RECENT tier). */
class SaveMemoryTool(private val memoryManager: DefaultLongTermMemoryManager) : ToolExecutor {
    override val definition = ToolDefinition(
        name = "save_memory",
        description = "Saves a fact, user preference, reminder, or clinical/workflow note into persistent memory for future chats.",
        parameters = listOf(
            ToolParameter("fact", "string", "Important fact or note to remember"),
            ToolParameter("key", "string", "Short identifier key (optional)", isRequired = false),
            ToolParameter("tier", "string", "INSTANT or RECENT (default RECENT)", isRequired = false)
        )
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject
            val fact = (obj["fact"]?.jsonPrimitive?.contentOrNull ?: obj["content"]?.jsonPrimitive?.contentOrNull)
                ?.trim()?.takeIf { it.isNotEmpty() }
                ?: error("Missing 'fact' text to save")
            val rawKey = obj["key"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
                .ifBlank { "note_${UUID.randomUUID().toString().take(8)}" }
            val tierStr = obj["tier"]?.jsonPrimitive?.contentOrNull?.uppercase().orEmpty()
            val type = if (tierStr == "INSTANT") MemoryType.INSTANT else MemoryType.RECENT
            memoryManager.store(
                MemoryEntry(
                    id = "agent_mem_${UUID.randomUUID()}",
                    type = type,
                    key = rawKey,
                    content = fact,
                    tags = listOf("agent_saved", type.name.lowercase()),
                    importance = 0.92f,
                    isPinned = true,
                    source = "agent_tool",
                    isUsableInCurrentChat = true
                )
            )
            val md = "## Saved to Persistent Memory\n• Tier: **${type.name}**\n• Key: `$rawKey`\n• Note: **$fact**"
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, md)
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }
}

/** Searches across Instant, Recent, and Remote memory tiers. */
class RecallMemoryTool(private val memoryManager: DefaultLongTermMemoryManager) : ToolExecutor {
    override val definition = ToolDefinition(
        name = "recall_memory",
        description = "Searches saved persistent user memories, chat takeaways, preferences, and active capabilities.",
        parameters = listOf(
            ToolParameter("query", "string", "Topic or keyword to search in memory", isRequired = false)
        )
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = runCatching { Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull()
            val query = obj?.get("query")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val hits = memoryManager.search(MemoryQuery(query = query, limit = 8))
                .filterNot { it.key.startsWith("cap_") }
            val md = if (hits.isEmpty()) {
                "No custom saved memories matched `${query.ifBlank { "all" }}`."
            } else {
                buildString {
                    appendLine("## Recalled Memories (${hits.size})")
                    hits.forEach { m ->
                        appendLine("• **[${m.resolvedTier.displayName}]** `${m.key}`: ${m.content}")
                    }
                }.trim()
            }
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, md)
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }
}

/** Searches uploaded RAG documents (both Settings Knowledge Base & chat attachments). */
class RagSearchTool(private val ragEngine: RagEngine) : ToolExecutor {
    override val definition = ToolDefinition(
        name = "rag_search",
        description = "Searches uploaded PDF, DOCX, CSV, or text knowledge documents for grounded snippets.",
        parameters = listOf(
            ToolParameter("query", "string", "Search query")
        )
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = runCatching { Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull()
            val query = obj?.get("query")?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val docs = ragEngine.indexedDocuments
            if (docs.isEmpty()) {
                return@runCatching ToolExecutionResult(
                    UUID.randomUUID().toString(),
                    definition.name,
                    true,
                    "No documents are currently uploaded in RAG & Connections or attached in chat."
                )
            }
            if (query.isBlank()) {
                val listMd = "## Indexed RAG Documents (${docs.size})\n" +
                    docs.joinToString("\n") { "• **${it.second}** (`${it.first.take(12)}`)" }
                return@runCatching ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, listMd)
            }
            val citations = ragEngine.retrieveRelevant(query = query, topK = 4)
            val out = if (citations.isEmpty()) {
                "No matching passages found across ${docs.size} indexed document(s) for `$query`."
            } else {
                ragEngine.formatCitationsForPrompt(citations)
            }
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, out)
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }
}

/** Dispatches real Android OS or in-app agentic actions via [AgentRuntimeHost]. */
class DeviceAgentActionTool(
    override val definition: ToolDefinition,
    private val fixedType: AgentActionType? = null
) : ToolExecutor {

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = runCatching { Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject }.getOrNull()
            val resolvedType = fixedType ?: run {
                val raw = obj?.get("action")?.jsonPrimitive?.contentOrNull?.uppercase()?.trim().orEmpty()
                AgentActionType.entries.firstOrNull { it.name == raw || it.name.equals("action_$raw", true) }
                    ?: error("Specify a valid 'action' (SET_TIMER, SET_ALARM, CREATE_CALENDAR_EVENT, COMPOSE_EMAIL, SHARE_TEXT, COPY_CLIPBOARD, OPEN_URL, OPEN_SCREEN).")
            }
            val payload = obj?.entries
                ?.filter { it.key != "action" }
                ?.associate { (k, v) -> k to (v.jsonPrimitive.contentOrNull ?: v.toString()) }
                ?: emptyMap()
            val title = obj?.get("title")?.jsonPrimitive?.contentOrNull
                ?: obj?.get("label")?.jsonPrimitive?.contentOrNull
                ?: resolvedType.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
            val outcome = AgentRuntimeHost.dispatchAction(
                AgentActionRequest(
                    type = resolvedType,
                    title = title,
                    payload = payload
                )
            )
            ToolExecutionResult(
                callId = UUID.randomUUID().toString(),
                toolName = definition.name,
                isSuccess = outcome.isSuccess,
                output = outcome.summaryMarkdown,
                error = outcome.error
            )
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }

    companion object {
        fun allBuiltInActionTools(): List<DeviceAgentActionTool> = listOf(
            DeviceAgentActionTool(
                fixedType = AgentActionType.SET_TIMER,
                definition = ToolDefinition(
                    name = "action_set_timer",
                    description = "Sets a real countdown timer in Android Clock.",
                    parameters = listOf(
                        ToolParameter("seconds", "number", "Timer duration in seconds"),
                        ToolParameter("label", "string", "Timer label", isRequired = false)
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.SET_ALARM,
                definition = ToolDefinition(
                    name = "action_set_alarm",
                    description = "Sets an alarm in Android Clock.",
                    parameters = listOf(
                        ToolParameter("hour", "number", "Hour in 24h format (0-23)"),
                        ToolParameter("minute", "number", "Minute (0-59)"),
                        ToolParameter("label", "string", "Alarm label", isRequired = false)
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.CREATE_CALENDAR_EVENT,
                definition = ToolDefinition(
                    name = "action_create_calendar_event",
                    description = "Opens a pre-filled calendar event in Android Calendar.",
                    parameters = listOf(
                        ToolParameter("title", "string", "Event title"),
                        ToolParameter("description", "string", "Notes/details", isRequired = false),
                        ToolParameter("location", "string", "Location", isRequired = false),
                        ToolParameter("duration_minutes", "number", "Duration in minutes (default 30)", isRequired = false)
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.COMPOSE_EMAIL,
                definition = ToolDefinition(
                    name = "action_compose_email",
                    description = "Opens an email draft pre-filled with recipient, subject, and body.",
                    parameters = listOf(
                        ToolParameter("to", "string", "Recipient email address", isRequired = false),
                        ToolParameter("subject", "string", "Email subject", isRequired = false),
                        ToolParameter("body", "string", "Email body", isRequired = false)
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.COPY_CLIPBOARD,
                definition = ToolDefinition(
                    name = "action_copy_clipboard",
                    description = "Copies text, code, or a structured note directly to the device clipboard.",
                    parameters = listOf(
                        ToolParameter("text", "string", "Text to copy"),
                        ToolParameter("label", "string", "Clipboard label", isRequired = false)
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.SHARE_TEXT,
                definition = ToolDefinition(
                    name = "action_share_text",
                    description = "Opens the Android share sheet with generated text or notes.",
                    parameters = listOf(
                        ToolParameter("text", "string", "Content to share"),
                        ToolParameter("title", "string", "Share sheet title", isRequired = false)
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.OPEN_URL,
                definition = ToolDefinition(
                    name = "action_open_url",
                    description = "Opens an https:// web URL in the browser (blocked in LOCAL_ONLY offline HIPAA mode).",
                    parameters = listOf(
                        ToolParameter("url", "string", "HTTP or HTTPS URL")
                    )
                )
            ),
            DeviceAgentActionTool(
                fixedType = AgentActionType.OPEN_SCREEN,
                definition = ToolDefinition(
                    name = "action_open_screen",
                    description = "Navigates inside AgentX (settings, rag, models, agents, teams, profile).",
                    parameters = listOf(
                        ToolParameter("screen", "string", "Target screen key: settings, rag, models, agents, teams, profile")
                    )
                )
            )
        )
    }
}

/** Reads a live resource exposed by any connected MCP server (respecting privacy policy). */
class McpReadResourceTool(
    private val mcpRegistry: McpServerRegistry
) : ToolExecutor {
    override val definition = ToolDefinition(
        name = "mcp_read_resource",
        description = "Reads a resource by URI from a connected MCP server (e.g. agentx://serve/status, agentx://serve/models).",
        parameters = listOf(
            ToolParameter("uri", "string", "Resource URI to read"),
            ToolParameter("server", "string", "Optional MCP server name; auto-detected if omitted", isRequired = false)
        )
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject
            val uri = obj["uri"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: error("Missing 'uri' parameter")
            val explicitServer = obj["server"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val resolvedServer = explicitServer
                ?: mcpRegistry.getAllResources().firstOrNull { (_, res) -> res.uri == uri }?.first
                ?: mcpRegistry.serverDescriptors.value.firstOrNull { !it.isLocal && it.isConnected && !it.isPolicyBlocked }?.name
                ?: error("No connected MCP server offers resource '$uri'")
            val content = mcpRegistry.readResource(resolvedServer, uri).getOrThrow()
            val body = content.text ?: content.blob ?: "(empty resource)"
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, "[MCP $resolvedServer | ${content.uri}]\n$body")
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }
}

/** Fetches a reusable prompt template from a connected MCP server. */
class McpGetPromptTool(
    private val mcpRegistry: McpServerRegistry
) : ToolExecutor {
    override val definition = ToolDefinition(
        name = "mcp_get_prompt",
        description = "Retrieves a named prompt template from a connected MCP server with optional string arguments.",
        parameters = listOf(
            ToolParameter("name", "string", "Prompt name advertised by an MCP server"),
            ToolParameter("server", "string", "Optional MCP server name; auto-detected if omitted", isRequired = false),
            ToolParameter("argumentsJson", "string", "Optional JSON object of string prompt arguments", isRequired = false)
        )
    )

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return runCatching {
            val obj = Json.parseToJsonElement(argumentsJson.ifBlank { "{}" }).jsonObject
            val promptName = obj["name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: error("Missing 'name' parameter")
            val explicitServer = obj["server"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val resolvedServer = explicitServer
                ?: mcpRegistry.getAllPrompts().firstOrNull { (_, prompt) -> prompt.name == promptName }?.first
                ?: mcpRegistry.serverDescriptors.value.firstOrNull { !it.isLocal && it.isConnected && !it.isPolicyBlocked }?.name
                ?: error("No connected MCP server offers prompt '$promptName'")
            val promptArgs = obj["argumentsJson"]?.jsonPrimitive?.contentOrNull
                ?.takeIf { it.isNotBlank() }
                ?.let { raw ->
                    Json.parseToJsonElement(raw).jsonObject.mapNotNull { (k, v) ->
                        v.jsonPrimitive.contentOrNull?.let { k to it }
                    }.toMap()
                }
                ?: emptyMap()
            val messages = mcpRegistry.getPrompt(resolvedServer, promptName, promptArgs).getOrThrow()
            val rendered = messages.joinToString("\n") { msg -> "${msg.role}: ${msg.content}" }
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, true, rendered)
        }.getOrElse { err ->
            ToolExecutionResult(UUID.randomUUID().toString(), definition.name, false, "", err.message)
        }
    }
}

/** Creates the full suite of built-in tools, functions, and agentic actions for [LocalMcpClient]. */
object BuiltInAgentToolkitFactory {
    fun buildCoreExecutors(
        memoryManager: DefaultLongTermMemoryManager? = null,
        ragEngine: RagEngine? = null,
        mcpRegistry: McpServerRegistry? = null
    ): List<ToolExecutor> = buildList {
        add(com.agentx.core.agent.tools.CalculatorTool())
        add(UnitConverterTool())
        add(com.agentx.core.agent.tools.SystemTimeTool())
        add(com.agentx.core.agent.tools.MemoryStatusTool())
        add(LiveDeviceDiagnosticsTool())
        if (memoryManager != null) {
            add(SaveMemoryTool(memoryManager))
            add(RecallMemoryTool(memoryManager))
        }
        if (ragEngine != null) {
            add(RagSearchTool(ragEngine))
        }
        if (mcpRegistry != null) {
            add(McpReadResourceTool(mcpRegistry))
            add(McpGetPromptTool(mcpRegistry))
        }
        addAll(DeviceAgentActionTool.allBuiltInActionTools())
    }
}
