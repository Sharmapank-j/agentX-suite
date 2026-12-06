package com.agentx.core.context

import com.agentx.core.agent.orchestrator.ReActToolSpec
import com.agentx.core.agent.tools.ToolDefinition
import com.agentx.core.agent.tools.ToolExecutionRequest
import com.agentx.core.agent.tools.ToolPermissionLevel
import com.agentx.core.agent.tools.ToolRegistry
import com.agentx.core.agent.tools.mcp.McpServerEndpointConfig
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryType
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Coordinates 3-tier session capability syncing (Instant / Recent / Remote)
 * and dynamic MCP tool bridging into autonomous ReAct execution across apps.
 */
object MemoryAndMcpCoordinator {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encodeMcpEndpoints(endpoints: List<McpServerEndpointConfig>): String =
        json.encodeToString(endpoints)

    fun decodeMcpEndpoints(rawJson: String?): List<McpServerEndpointConfig> {
        if (rawJson.isNullOrBlank()) return emptyList()
        return try {
            json.decodeFromString<List<McpServerEndpointConfig>>(rawJson)
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Reconciles active chat capabilities (mode, RAG attachments, web/literature availability)
     * into [DefaultLongTermMemoryManager] RECENT vs REMOTE tiers.
     * Note: MCP servers are synced separately under `"cap_mcp_"` by [McpServerRegistry].
     */
    suspend fun syncSessionCapabilities(
        memoryManager: DefaultLongTermMemoryManager?,
        ragDocNames: List<String>,
        inferenceModeLabel: String,
        isLocalOnlyMode: Boolean,
        webCapabilityEnabled: Boolean,
        extraActiveCapabilities: List<String> = emptyList()
    ) {
        if (memoryManager == null) return
        val active = mutableListOf<MemoryEntry>()
        val remote = mutableListOf<MemoryEntry>()

        active.add(
            MemoryEntry(
                id = "cap_session_mode",
                type = MemoryType.RECENT,
                key = "cap_session_mode",
                content = "Active Runtime Mode: $inferenceModeLabel.",
                tags = listOf("capability", "runtime"),
                importance = 0.8f,
                source = "runtime_mode",
                isUsableInCurrentChat = true
            )
        )

        if (ragDocNames.isNotEmpty()) {
            active.add(
                MemoryEntry(
                    id = "cap_session_rag",
                    type = MemoryType.RECENT,
                    key = "cap_session_rag",
                    content = "Attached Document Knowledge (${ragDocNames.size}): ${ragDocNames.joinToString(", ")}.",
                    tags = listOf("capability", "rag", "documents"),
                    importance = 0.9f,
                    source = "rag_doc",
                    isUsableInCurrentChat = true
                )
            )
        }

        extraActiveCapabilities.forEachIndexed { idx, cap ->
            active.add(
                MemoryEntry(
                    id = "cap_session_extra_$idx",
                    type = MemoryType.RECENT,
                    key = "cap_session_extra_$idx",
                    content = cap,
                    tags = listOf("capability", "skill"),
                    importance = 0.82f,
                    source = "runtime_mode",
                    isUsableInCurrentChat = true
                )
            )
        }

        if (isLocalOnlyMode) {
            remote.add(
                MemoryEntry(
                    id = "cap_session_web",
                    type = MemoryType.REMOTE,
                    key = "cap_session_web",
                    content = "Live Web / Remote Cloud Tools.",
                    tags = listOf("capability", "remote", "web"),
                    importance = 0.6f,
                    source = "runtime_mode",
                    isUsableInCurrentChat = false,
                    unavailabilityReason = "Disabled in LOCAL_ONLY offline privacy mode"
                )
            )
        } else if (!webCapabilityEnabled) {
            remote.add(
                MemoryEntry(
                    id = "cap_session_web",
                    type = MemoryType.REMOTE,
                    key = "cap_session_web",
                    content = "Live Web Search capability.",
                    tags = listOf("capability", "remote", "web"),
                    importance = 0.5f,
                    source = "runtime_mode",
                    isUsableInCurrentChat = false,
                    unavailabilityReason = "Web search toggle is currently off for this chat"
                )
            )
        } else {
            active.add(
                MemoryEntry(
                    id = "cap_session_web",
                    type = MemoryType.RECENT,
                    key = "cap_session_web",
                    content = "Live Web Search & URL Reader enabled for current chat.",
                    tags = listOf("capability", "web"),
                    importance = 0.85f,
                    source = "runtime_mode",
                    isUsableInCurrentChat = true
                )
            )
        }

        memoryManager.syncCapabilitiesSnapshot(
            activeCapabilities = active,
            remoteCapabilities = remote,
            managedKeyPrefix = "cap_session_"
        )
    }

    /**
     * Merges manual/native tool specs with all active MCP tools registered in [toolRegistry].
     */
    fun mergeReActToolSpecs(
        toolRegistry: ToolRegistry?,
        baseSpecs: List<ReActToolSpec>
    ): List<ReActToolSpec> {
        val mcpSpecs = toolRegistry?.getAllDefinitions()
            ?.filter { it.permissionLevel != ToolPermissionLevel.DANGEROUS }
            ?.map { it.toReActSpec() }
            .orEmpty()
        return (baseSpecs + mcpSpecs).distinctBy { it.id }
    }

    /**
     * Executes a tool from [toolRegistry] (including connected/upgraded MCP servers) if present,
     * falling back to [fallbackExecutor] for app-native ReAct tools.
     */
    suspend fun executeDynamicOrFallbackTool(
        toolRegistry: ToolRegistry?,
        toolId: String,
        argumentsJson: String,
        fallbackExecutor: suspend (String, String) -> String
    ): String {
        val registered = toolRegistry?.get(toolId)
        if (registered != null) {
            val safeArgs = argumentsJson.trim().ifBlank { "{}" }
            val result = toolRegistry.executeCall(
                ToolExecutionRequest(
                    callId = UUID.randomUUID().toString(),
                    toolName = toolId,
                    argumentsJson = safeArgs,
                    requiresApproval = registered.definition.permissionLevel == ToolPermissionLevel.DANGEROUS,
                    isApproved = false
                )
            )
            return if (result.isSuccess) result.output else "Tool '$toolId' error: ${result.error ?: "unknown"}"
        }
        return fallbackExecutor(toolId, argumentsJson)
    }

    /**
     * Immediately reconciles the uploaded RAG knowledge base documents into Tier 2 (RECENT) memory
     * so documents uploaded in Settings ("RAG & connections") are immediately visible and usable.
     */
    suspend fun syncRagCapabilityToMemory(
        memoryManager: DefaultLongTermMemoryManager?,
        ragDocNames: List<String>
    ) {
        if (memoryManager == null) return
        val active = if (ragDocNames.isNotEmpty()) {
            listOf(
                MemoryEntry(
                    id = "cap_session_rag",
                    type = MemoryType.RECENT,
                    key = "cap_session_rag",
                    content = "Knowledge Base RAG Documents (${ragDocNames.size}): ${ragDocNames.joinToString(", ")}.",
                    tags = listOf("capability", "rag", "documents"),
                    importance = 0.9f,
                    source = "rag_doc",
                    isUsableInCurrentChat = true
                )
            )
        } else {
            emptyList()
        }
        memoryManager.syncCapabilitiesSnapshot(
            activeCapabilities = active,
            remoteCapabilities = emptyList(),
            managedKeyPrefix = "cap_session_rag"
        )
    }

    /** Builds the normalized `/mcp` endpoint URL from an AgentX Serve base URL. */
    fun buildServeMcpUrl(gatewayBaseUrl: String): String {
        val cleanBase = gatewayBaseUrl.trim().trimEnd('/')
            .removeSuffix("/v1")
            .trimEnd('/')
        return if (cleanBase.startsWith("http://") || cleanBase.startsWith("https://")) {
            "$cleanBase/mcp"
        } else {
            ""
        }
    }

    /**
     * Connects or auto-upgrades an AgentX Serve LAN hub's `/mcp` endpoint when discovered/configured.
     */
    suspend fun connectOrUpgradeServeHubMcp(
        mcpRegistry: McpServerRegistry?,
        gatewayBaseUrl: String,
        apiKey: String
    ) {
        val registry = mcpRegistry ?: return
        val mcpUrl = buildServeMcpUrl(gatewayBaseUrl)
        if (mcpUrl.isBlank()) return
        val effectiveKey = apiKey.trim().ifBlank { "ax-master-serve-key" }
        registry.registerOrUpgradeEndpoint(
            McpServerEndpointConfig(
                name = "AgentX-Serve-MCP",
                endpointUrl = mcpUrl,
                authToken = effectiveKey,
                autoUpdate = true
            )
        )
    }

    private fun ToolDefinition.toReActSpec(): ReActToolSpec {
        val hint = if (parameters.isEmpty()) {
            "{}"
        } else {
            parameters.joinToString(prefix = "{", postfix = "}") { p ->
                val typeHint = if (p.enumValues.isNotEmpty()) p.enumValues.joinToString("|") else p.type
                "\"${p.name}\": \"<$typeHint>\""
            }
        }
        return ReActToolSpec(
            id = name,
            description = description,
            parametersHint = hint
        )
    }
}
