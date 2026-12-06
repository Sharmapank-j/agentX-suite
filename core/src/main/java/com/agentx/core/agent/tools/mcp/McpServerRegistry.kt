package com.agentx.core.agent.tools.mcp

import com.agentx.core.agent.tools.McpClient
import com.agentx.core.agent.tools.ToolDefinition
import com.agentx.core.agent.tools.ToolExecutionResult
import com.agentx.core.agent.tools.ToolExecutor
import com.agentx.core.agent.tools.ToolRegistry
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.security.MessageDigest
import java.util.UUID

data class McpServerDescriptor(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val endpointUrl: String,
    val isLocal: Boolean = false,
    val isConnected: Boolean = false,
    val toolCount: Int = 0,
    val toolNames: List<String> = emptyList(),
    val resourceCount: Int = 0,
    val promptCount: Int = 0,
    val resources: List<McpResource> = emptyList(),
    val prompts: List<McpPrompt> = emptyList(),
    val protocolVersion: String = McpProtocolConstants.LATEST_PROTOCOL_VERSION,
    val serverVersion: String = "1.0.0",
    val catalogHash: String = "",
    val revision: Int = 1,
    val autoUpdateEnabled: Boolean = true,
    val isPolicyBlocked: Boolean = false,
    val lastPingMs: Long = 0L,
    val lastSyncedAtMs: Long = 0L,
    val lastUpgradedAtMs: Long? = null,
    val consecutiveFailures: Int = 0,
    val upgradeNote: String? = null,
    val errorMessage: String? = null
)

/**
 * Adapter that exposes any MCP tool as a native AgentX ToolExecutor.
 */
class McpToolExecutorAdapter(
    override val definition: ToolDefinition,
    private val client: McpClient
) : ToolExecutor {

    override suspend fun execute(argumentsJson: String): ToolExecutionResult {
        return try {
            val safeArgs = argumentsJson.trim().ifBlank { "{}" }
            val jsonElement = MCP_ARG_JSON.parseToJsonElement(safeArgs).jsonObject
            client.callTool(definition.name, jsonElement)
        } catch (e: Exception) {
            ToolExecutionResult(
                callId = UUID.randomUUID().toString(),
                toolName = definition.name,
                isSuccess = false,
                output = "",
                error = "Failed to parse arguments for MCP tool '${definition.name}': ${e.message}"
            )
        }
    }

    private companion object {
        val MCP_ARG_JSON = Json { ignoreUnknownKeys = true; isLenient = true }
    }
}

/**
 * Central auto-updating and auto-upgrading registry managing external and embedded
 * Model Context Protocol (MCP) servers, hot-swapping tools into [ToolRegistry] and
 * reconciling live vs unavailable capabilities into [DefaultLongTermMemoryManager] (RECENT vs REMOTE tiers).
 */
class McpServerRegistry(
    private val toolRegistry: ToolRegistry? = null,
    private val memoryManager: DefaultLongTermMemoryManager? = null,
    private val isRemoteExecutionAllowed: () -> Boolean = { true },
    private val onEndpointsChanged: ((List<McpServerEndpointConfig>) -> Unit)? = null
) {
    private val syncMutex = Mutex()
    private val servers = linkedMapOf<String, McpClient>()
    private val endpointMeta = linkedMapOf<String, McpServerEndpointConfig>()

    private val _serverDescriptors = MutableStateFlow<List<McpServerDescriptor>>(emptyList())
    val serverDescriptors: StateFlow<List<McpServerDescriptor>> = _serverDescriptors.asStateFlow()

    private val _syncEvents = MutableStateFlow<List<McpSyncEvent>>(emptyList())
    val syncEvents: StateFlow<List<McpSyncEvent>> = _syncEvents.asStateFlow()

    private val _isAutoUpdateEnabled = MutableStateFlow(true)
    val isAutoUpdateEnabled: StateFlow<Boolean> = _isAutoUpdateEnabled.asStateFlow()

    private var autoSyncJob: Job? = null
    private var autoSyncCycle: Long = 0L

    fun setGlobalAutoUpdate(enabled: Boolean) {
        _isAutoUpdateEnabled.value = enabled
    }

    fun startAutoSyncLoop(scope: CoroutineScope, intervalMs: Long = 30_000L) {
        if (autoSyncJob?.isActive == true) return
        autoSyncJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(intervalMs)
                if (_isAutoUpdateEnabled.value) {
                    autoSyncCycle += 1L
                    runCatching { syncAllServers(force = false) }
                }
            }
        }
    }

    fun stopAutoSyncLoop() {
        autoSyncJob?.cancel()
        autoSyncJob = null
    }

    suspend fun registerServer(
        client: McpClient,
        endpointUrl: String = "in-process",
        isLocal: Boolean = true,
        autoUpdateEnabled: Boolean = true
    ): Result<List<ToolDefinition>> = syncMutex.withLock {
        val existingClient = servers[client.serverName]
        if (existingClient != null && existingClient !== client) {
            runCatching { existingClient.disconnect() }
        }
        servers[client.serverName] = client
        if (!isLocal) {
            endpointMeta[client.serverName] = McpServerEndpointConfig(
                name = client.serverName,
                endpointUrl = endpointUrl,
                authToken = (client as? HttpMcpClient)?.authToken,
                autoUpdate = autoUpdateEnabled
            )
            onEndpointsChanged?.invoke(endpointMeta.values.toList())
        }
        performSyncLocked(client, endpointUrl, isLocal, autoUpdateEnabled)
    }

    suspend fun registerOrUpgradeEndpoint(config: McpServerEndpointConfig): Result<List<ToolDefinition>> {
        val existing = servers[config.name] as? HttpMcpClient
        if (existing != null && existing.endpointUrl == config.endpointUrl && existing.authToken == config.authToken) {
            return syncServer(config.name).map { list ->
                toolRegistry?.getDefinitionsForSource(config.name) ?: emptyList()
            }
        }
        val client = HttpMcpClient(
            serverName = config.name,
            endpointUrl = config.endpointUrl,
            authToken = config.authToken
        )
        return registerServer(
            client = client,
            endpointUrl = config.endpointUrl,
            isLocal = false,
            autoUpdateEnabled = config.autoUpdate
        )
    }

    suspend fun syncServer(serverName: String): Result<McpServerDescriptor> = syncMutex.withLock {
        val client = servers[serverName]
            ?: return Result.failure(IllegalArgumentException("MCP server '$serverName' not registered"))
        val existingDesc = _serverDescriptors.value.firstOrNull { it.name == serverName }
        val endpoint = existingDesc?.endpointUrl ?: (client as? HttpMcpClient)?.endpointUrl ?: "in-process"
        val isLocal = existingDesc?.isLocal ?: (client !is HttpMcpClient)
        val autoUpd = existingDesc?.autoUpdateEnabled ?: true
        val res = performSyncLocked(client, endpoint, isLocal, autoUpd)
        val updatedDesc = _serverDescriptors.value.first { it.name == serverName }
        return if (res.isSuccess) Result.success(updatedDesc)
        else Result.failure(res.exceptionOrNull() ?: Exception(updatedDesc.errorMessage ?: "MCP sync failed"))
    }

    suspend fun syncAllServers(force: Boolean = true): List<McpServerDescriptor> = syncMutex.withLock {
        val snapshot = servers.entries.toList()
        for ((name, client) in snapshot) {
            val existingDesc = _serverDescriptors.value.firstOrNull { it.name == name }
            if (!force && existingDesc != null) {
                if (!existingDesc.autoUpdateEnabled) continue
                if (existingDesc.consecutiveFailures >= 3 && (autoSyncCycle % 3L) != 0L) continue
            }
            val endpoint = existingDesc?.endpointUrl ?: (client as? HttpMcpClient)?.endpointUrl ?: "in-process"
            val isLocal = existingDesc?.isLocal ?: (client !is HttpMcpClient)
            performSyncLocked(client, endpoint, isLocal, existingDesc?.autoUpdateEnabled ?: true)
        }
        _serverDescriptors.value
    }

    /**
     * Re-evaluates capability availability (e.g. when switching LOCAL_ONLY <-> HYBRID in Medical app)
     * and updates ToolRegistry + 3-tier memory accordingly.
     */
    suspend fun reconcilePolicyAndMemory() = syncMutex.withLock {
        val remoteAllowed = isRemoteExecutionAllowed()
        val snapshot = _serverDescriptors.value
        for (desc in snapshot) {
            val blocked = !desc.isLocal && !remoteAllowed
            val client = servers[desc.name]
            if (blocked) {
                toolRegistry?.unregisterBySource(desc.name)
                updateDescriptorLocked(
                    desc.copy(
                        isConnected = false,
                        isPolicyBlocked = true,
                        errorMessage = "Parked in Remote Memory (LOCAL_ONLY privacy mode)"
                    )
                )
            } else if (client != null && (!desc.isConnected || desc.isPolicyBlocked)) {
                // Switching back from LOCAL_ONLY -> HYBRID (or recovering unblocked remote servers):
                // perform full initialize + listTools + catalog upgrade check.
                performSyncLocked(client, desc.endpointUrl, desc.isLocal, desc.autoUpdateEnabled)
            } else if (client != null) {
                updateDescriptorLocked(desc.copy(isPolicyBlocked = false))
            }
        }
        syncMemoryCapabilitiesLocked()
    }

    fun setServerAutoUpdate(serverName: String, enabled: Boolean) {
        val current = _serverDescriptors.value.map {
            if (it.name == serverName) it.copy(autoUpdateEnabled = enabled) else it
        }
        _serverDescriptors.value = current
        endpointMeta[serverName]?.let {
            endpointMeta[serverName] = it.copy(autoUpdate = enabled)
            onEndpointsChanged?.invoke(endpointMeta.values.toList())
        }
    }

    suspend fun unregisterServer(serverName: String) = syncMutex.withLock {
        val client = servers.remove(serverName)
        endpointMeta.remove(serverName)
        runCatching { client?.disconnect() }
        toolRegistry?.unregisterBySource(serverName)
        _serverDescriptors.value = _serverDescriptors.value.filter { it.name != serverName }
        onEndpointsChanged?.invoke(endpointMeta.values.toList())
        syncMemoryCapabilitiesLocked()
    }

    fun getServer(name: String): McpClient? = servers[name]

    fun getAllServers(): List<McpClient> = servers.values.toList()

    fun getPersistedEndpointConfigs(): List<McpServerEndpointConfig> = endpointMeta.values.toList()

    fun getAllResources(): List<Pair<String, McpResource>> =
        _serverDescriptors.value
            .filter { it.isConnected && !it.isPolicyBlocked }
            .flatMap { desc -> desc.resources.map { desc.name to it } }

    fun getAllPrompts(): List<Pair<String, McpPrompt>> =
        _serverDescriptors.value
            .filter { it.isConnected && !it.isPolicyBlocked }
            .flatMap { desc -> desc.prompts.map { desc.name to it } }

    suspend fun pingServer(serverName: String): Result<Long> {
        val client = servers[serverName]
            ?: return Result.failure(IllegalArgumentException("MCP server '$serverName' not registered"))
        val desc = _serverDescriptors.value.firstOrNull { it.name == serverName }
        if (desc != null && !desc.isLocal && !isRemoteExecutionAllowed()) {
            return Result.failure(IllegalStateException("Remote MCP '$serverName' disabled in LOCAL_ONLY mode"))
        }
        val res = client.ping()
        syncMutex.withLock {
            val latest = _serverDescriptors.value.firstOrNull { it.name == serverName }
            if (latest != null) {
                updateDescriptorLocked(
                    res.fold(
                        onSuccess = { ms ->
                            latest.copy(
                                isConnected = true,
                                lastPingMs = ms,
                                consecutiveFailures = 0,
                                errorMessage = null
                            )
                        },
                        onFailure = { err ->
                            latest.copy(
                                isConnected = false,
                                consecutiveFailures = latest.consecutiveFailures + 1,
                                errorMessage = err.message
                            )
                        }
                    )
                )
            }
        }
        return res
    }

    suspend fun readResource(serverName: String, uri: String): Result<McpResourceContent> {
        val client = servers[serverName]
            ?: return Result.failure(IllegalArgumentException("MCP server '$serverName' not registered"))
        val desc = _serverDescriptors.value.firstOrNull { it.name == serverName }
        if (desc != null && !desc.isLocal && !isRemoteExecutionAllowed()) {
            return Result.failure(IllegalStateException("Remote MCP '$serverName' disabled in LOCAL_ONLY mode"))
        }
        return client.readResource(uri)
    }

    suspend fun getPrompt(
        serverName: String,
        promptName: String,
        arguments: Map<String, String> = emptyMap()
    ): Result<List<McpPromptMessage>> {
        val client = servers[serverName]
            ?: return Result.failure(IllegalArgumentException("MCP server '$serverName' not registered"))
        val desc = _serverDescriptors.value.firstOrNull { it.name == serverName }
        if (desc != null && !desc.isLocal && !isRemoteExecutionAllowed()) {
            return Result.failure(IllegalStateException("Remote MCP '$serverName' disabled in LOCAL_ONLY mode"))
        }
        return client.getPrompt(promptName, arguments)
    }

    private suspend fun performSyncLocked(
        client: McpClient,
        endpointUrl: String,
        isLocal: Boolean,
        autoUpdateEnabled: Boolean
    ): Result<List<ToolDefinition>> {
        val prevDesc = _serverDescriptors.value.firstOrNull { it.name == client.serverName }
        val remoteAllowed = isLocal || isRemoteExecutionAllowed()
        val now = System.currentTimeMillis()

        // Respect HIPAA / local-only policy for remote servers without breaking descriptor tracking
        if (!remoteAllowed) {
            toolRegistry?.unregisterBySource(client.serverName)
            val blockedDesc = McpServerDescriptor(
                id = prevDesc?.id ?: UUID.randomUUID().toString(),
                name = client.serverName,
                endpointUrl = endpointUrl,
                isLocal = false,
                isConnected = false,
                toolCount = prevDesc?.toolCount ?: 0,
                toolNames = prevDesc?.toolNames ?: emptyList(),
                resourceCount = prevDesc?.resourceCount ?: 0,
                promptCount = prevDesc?.promptCount ?: 0,
                resources = prevDesc?.resources ?: emptyList(),
                prompts = prevDesc?.prompts ?: emptyList(),
                protocolVersion = prevDesc?.protocolVersion ?: client.protocolVersion,
                serverVersion = prevDesc?.serverVersion ?: client.serverVersion,
                catalogHash = prevDesc?.catalogHash.orEmpty(),
                revision = prevDesc?.revision ?: 1,
                autoUpdateEnabled = autoUpdateEnabled,
                isPolicyBlocked = true,
                lastSyncedAtMs = now,
                lastUpgradedAtMs = prevDesc?.lastUpgradedAtMs,
                consecutiveFailures = 0,
                upgradeNote = prevDesc?.upgradeNote,
                errorMessage = "Parked in Remote Memory (LOCAL_ONLY privacy mode)"
            )
            updateDescriptorLocked(blockedDesc)
            syncMemoryCapabilitiesLocked()
            return Result.failure(IllegalStateException("Remote MCP '${client.serverName}' disabled in LOCAL_ONLY mode"))
        }

        val initResult = client.initialize()
        val pingMs = if (initResult.isSuccess) {
            client.ping().getOrDefault(0L)
        } else 0L
        val isConnected = initResult.isSuccess

        var toolList: List<ToolDefinition> = emptyList()
        var resourceList: List<McpResource> = emptyList()
        var promptList: List<McpPrompt> = emptyList()
        var newHash = prevDesc?.catalogHash.orEmpty()
        var upgradeNote: String? = prevDesc?.upgradeNote
        var newRevision = prevDesc?.revision ?: 1
        var upgradedAt = prevDesc?.lastUpgradedAtMs

        if (isConnected) {
            toolList = runCatching { client.listTools() }.getOrDefault(emptyList())
            resourceList = runCatching { client.listResources() }.getOrDefault(emptyList())
            promptList = runCatching { client.listPrompts() }.getOrDefault(emptyList())
            newHash = computeCatalogHash(
                serverVersion = client.serverVersion,
                protocolVersion = client.protocolVersion,
                tools = toolList,
                resources = resourceList,
                prompts = promptList
            )

            val adapters = toolList.map { McpToolExecutorAdapter(it, client) }
            val diff = toolRegistry?.replaceToolsForSource(client.serverName, adapters) ?: (emptyList<String>() to emptyList())

            if (prevDesc != null && prevDesc.catalogHash.isNotEmpty() && prevDesc.catalogHash != newHash) {
                newRevision = prevDesc.revision + 1
                upgradedAt = now
                val changes = buildList {
                    if (prevDesc.serverVersion != client.serverVersion) {
                        add("server ${prevDesc.serverVersion} -> ${client.serverVersion}")
                    }
                    if (prevDesc.protocolVersion != client.protocolVersion) {
                        add("MCP ${prevDesc.protocolVersion} -> ${client.protocolVersion}")
                    }
                    if (diff.first.isNotEmpty()) add("+${diff.first.size} tools (${diff.first.joinToString()})")
                    if (diff.second.isNotEmpty()) add("-${diff.second.size} tools")
                    if (resourceList.size != prevDesc.resourceCount) add("resources ${prevDesc.resourceCount}->${resourceList.size}")
                    if (promptList.size != prevDesc.promptCount) add("prompts ${prevDesc.promptCount}->${promptList.size}")
                    if (isEmpty()) add("schema/capability refresh")
                }.joinToString(", ")
                upgradeNote = "Upgraded rev $newRevision: $changes"
                recordSyncEventLocked(
                    McpSyncEvent(
                        serverName = client.serverName,
                        previousRevision = prevDesc.revision,
                        newRevision = newRevision,
                        summary = upgradeNote,
                        timestampMs = now
                    )
                )
            }
        } else {
            // Remove dead tool executors so agents never attempt uncallable offline tools
            toolRegistry?.unregisterBySource(client.serverName)
        }

        val descriptor = McpServerDescriptor(
            id = prevDesc?.id ?: UUID.randomUUID().toString(),
            name = client.serverName,
            endpointUrl = endpointUrl,
            isLocal = isLocal,
            isConnected = isConnected,
            toolCount = if (isConnected) toolList.size else (prevDesc?.toolCount ?: 0),
            toolNames = if (isConnected) toolList.map { it.name } else (prevDesc?.toolNames ?: emptyList()),
            resourceCount = if (isConnected) resourceList.size else (prevDesc?.resourceCount ?: 0),
            promptCount = if (isConnected) promptList.size else (prevDesc?.promptCount ?: 0),
            resources = if (isConnected) resourceList else (prevDesc?.resources ?: emptyList()),
            prompts = if (isConnected) promptList else (prevDesc?.prompts ?: emptyList()),
            protocolVersion = client.protocolVersion,
            serverVersion = client.serverVersion,
            catalogHash = newHash,
            revision = newRevision,
            autoUpdateEnabled = autoUpdateEnabled,
            isPolicyBlocked = false,
            lastPingMs = pingMs,
            lastSyncedAtMs = now,
            lastUpgradedAtMs = upgradedAt,
            consecutiveFailures = if (isConnected) 0 else (prevDesc?.consecutiveFailures ?: 0) + 1,
            upgradeNote = upgradeNote,
            errorMessage = initResult.exceptionOrNull()?.message
        )
        updateDescriptorLocked(descriptor)
        syncMemoryCapabilitiesLocked()

        return if (isConnected) Result.success(toolList)
        else Result.failure(initResult.exceptionOrNull() ?: Exception("Failed to connect to MCP server"))
    }

    private suspend fun syncMemoryCapabilitiesLocked() {
        val manager = memoryManager ?: return
        val activeCaps = mutableListOf<MemoryEntry>()
        val remoteCaps = mutableListOf<MemoryEntry>()

        for (desc in _serverDescriptors.value) {
            val safeKey = "cap_mcp_${desc.name.replace(SAFE_KEY_REGEX, "_")}"
            val toolsSummary = if (desc.toolNames.isNotEmpty()) desc.toolNames.joinToString(", ") else "${desc.toolCount} tools"
            val resourcesSummary = if (desc.resources.isNotEmpty()) {
                ", resources [${desc.resources.joinToString { it.uri }}]"
            } else ""
            val promptsSummary = if (desc.prompts.isNotEmpty()) {
                ", prompts [${desc.prompts.joinToString { it.name }}]"
            } else ""
            if (desc.isConnected && !desc.isPolicyBlocked) {
                activeCaps.add(
                    MemoryEntry(
                        id = safeKey,
                        type = MemoryType.RECENT,
                        key = safeKey,
                        content = "Active MCP Server '${desc.name}' (v${desc.serverVersion}, protocol ${desc.protocolVersion}, rev ${desc.revision}): usable tools [$toolsSummary]$resourcesSummary$promptsSummary.",
                        tags = listOf("capability", "mcp", desc.name.lowercase()),
                        importance = if (desc.isLocal) 0.90f else 0.85f,
                        source = "mcp_registry",
                        isUsableInCurrentChat = true
                    )
                )
            } else {
                val reason = when {
                    desc.isPolicyBlocked -> "Blocked by LOCAL_ONLY privacy mode"
                    !desc.errorMessage.isNullOrBlank() -> "Offline (${desc.errorMessage.take(60)})"
                    else -> "Remote endpoint disconnected"
                }
                remoteCaps.add(
                    MemoryEntry(
                        id = safeKey,
                        type = MemoryType.REMOTE,
                        key = safeKey,
                        content = "Remote MCP Server '${desc.name}' (tools: $toolsSummary).",
                        tags = listOf("capability", "mcp", "remote", desc.name.lowercase()),
                        importance = 0.55f,
                        source = "mcp_registry",
                        isUsableInCurrentChat = false,
                        unavailabilityReason = reason
                    )
                )
            }
        }

        manager.syncCapabilitiesSnapshot(
            activeCapabilities = activeCaps,
            remoteCapabilities = remoteCaps,
            managedKeyPrefix = "cap_mcp_"
        )
    }

    private fun computeCatalogHash(
        serverVersion: String,
        protocolVersion: String,
        tools: List<ToolDefinition>,
        resources: List<McpResource>,
        prompts: List<McpPrompt>
    ): String {
        val canonical = buildString {
            append(serverVersion).append('|').append(protocolVersion)
            append("|r=").append(resources.size).append("|p=").append(prompts.size).append('|')
            tools.sortedBy { it.name }.forEach { t ->
                append(t.name).append(':').append(t.description).append(':')
                t.parameters.forEach { p ->
                    append(p.name).append('/').append(p.type)
                    if (p.enumValues.isNotEmpty()) {
                        append('[').append(p.enumValues.joinToString(",")).append(']')
                    }
                    append('/')
                }
                append(';')
            }
            resources.sortedBy { it.uri }.forEach { r -> append(r.uri).append(',') }
            append('|')
            prompts.sortedBy { it.name }.forEach { p -> append(p.name).append(',') }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }

    private fun updateDescriptorLocked(descriptor: McpServerDescriptor) {
        val current = _serverDescriptors.value.toMutableList()
        val index = current.indexOfFirst { it.name == descriptor.name }
        if (index >= 0) {
            current[index] = descriptor
        } else {
            current.add(descriptor)
        }
        _serverDescriptors.value = current
    }

    private fun recordSyncEventLocked(event: McpSyncEvent) {
        _syncEvents.value = (listOf(event) + _syncEvents.value).take(25)
    }

    private companion object {
        val SAFE_KEY_REGEX = Regex("[^a-zA-Z0-9_]")
    }
}
