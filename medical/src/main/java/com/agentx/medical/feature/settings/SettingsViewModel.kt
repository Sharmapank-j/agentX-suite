package com.agentx.medical.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agentx.medical.core.discovery.DiscoveredGatewayHub
import com.agentx.medical.core.discovery.GatewayNsdDiscovery
import com.agentx.medical.core.agent.execution.ExecutionQueue
import com.agentx.medical.core.agent.execution.ExecutionState
import com.agentx.medical.core.inference.CloudModelConfig
import com.agentx.medical.core.inference.CloudProvider
import com.agentx.medical.core.inference.GatewayEndpoints
import com.agentx.medical.core.inference.GatewayUrlNormalizer
import com.agentx.medical.core.inference.HybridInferenceEngine
import com.agentx.medical.core.inference.InferenceMode
import com.agentx.medical.intelligence.AnswerDepth
import com.agentx.medical.intelligence.ResponseStyle
import com.agentx.medical.data.repository.ExecutionRepository
import com.agentx.medical.data.repository.ToolRepository
import com.agentx.medical.domain.models.ExecutionLog
import com.agentx.medical.domain.models.ExecutionStatus
import com.agentx.medical.domain.models.Tool
import com.agentx.medical.domain.models.ToolPermission
import com.agentx.core.agent.tools.mcp.McpServerDescriptor
import com.agentx.core.agent.tools.mcp.McpServerEndpointConfig
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.agent.tools.mcp.McpSyncEvent
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryTier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

data class GatewayServerInfo(
    val status: String = "online",
    val servingMode: String = "LOCAL_MODEL",
    val activeModel: String = "",
    val uptimeSeconds: Long = 0L,
    val latencyMs: Long = 0L,
    val port: Int = 8080
)

data class SettingsUiState(
    val tools: List<Tool> = emptyList(),
    val permissions: List<ToolPermission> = emptyList(),
    val executions: List<ExecutionLog> = emptyList(),
    val activeExecutionState: ExecutionState? = null,
    val darkTheme: Boolean = true,
    val hapticFeedback: Boolean = true,
    val maxCpuThreads: Int = 4,
    val enableMlock: Boolean = false,
    val flashAttentionEnabled: Boolean = true,
    val kvQuantQ8Enabled: Boolean = true,
    val minP: Float = 0.05f,
    val contextLength: Int = 4096,
    val gpuOffloadEnabled: Boolean = true,
    val gpuLayers: Int = -1,
    val gpuOffloadSupported: Boolean = false,
    val engineBanner: String = "",
    val cloudConfig: CloudModelConfig = CloudModelConfig(),
    val cloudTestResult: String? = null,
    val isTestingConnection: Boolean = false,
    val isFetchingModels: Boolean = false,
    val availableGatewayModels: List<String> = emptyList(),
    val serverDetails: GatewayServerInfo? = null,
    val discoveredHubs: List<DiscoveredGatewayHub> = emptyList(),
    val defaultResponseStyle: ResponseStyle = ResponseStyle.DEFAULT,
    val defaultAnswerDepth: AnswerDepth = AnswerDepth.DEFAULT,
    val otaState: com.agentx.core.ota.OtaUpdateState = com.agentx.core.ota.OtaUpdateState.Idle,
    val installedOtaComponents: List<com.agentx.core.ota.InstalledComponent> = emptyList(),
    val isAutoUpdateEnabled: Boolean = true,
    val isWifiOnlyOta: Boolean = true,
    val dynamicKnowledgeVersion: String = "Built-in v1.0",
    val userProfile: com.agentx.core.profile.UserProfile = com.agentx.core.profile.UserProfile(),
    val mcpServers: List<McpServerDescriptor> = emptyList(),
    val mcpSyncEvents: List<McpSyncEvent> = emptyList(),
    val isMcpAutoUpdateEnabled: Boolean = true,
    val isMcpSyncing: Boolean = false,
    val mcpPreviewText: String? = null,
    val storedMemories: List<MemoryEntry> = emptyList(),
    val ragDocuments: List<com.agentx.core.rag.RagDocumentSummary> = emptyList(),
    val isIngestingRagDoc: Boolean = false,
    val ragStatusMessage: String? = null
) {
    val totalRagChunks: Int
        get() = ragDocuments.sumOf { it.chunkCount }

    val instantMemories: List<MemoryEntry>
        get() = storedMemories.filter { it.resolvedTier == MemoryTier.INSTANT }

    val recentMemories: List<MemoryEntry>
        get() = storedMemories.filter { it.resolvedTier == MemoryTier.RECENT }

    val remoteMemories: List<MemoryEntry>
        get() = storedMemories.filter { it.resolvedTier == MemoryTier.REMOTE }
}

class SettingsViewModel(
    private val toolRepository: ToolRepository,
    private val executionRepository: ExecutionRepository,
    private val executionQueue: ExecutionQueue? = null,
    private val hybridInferenceEngine: HybridInferenceEngine? = null,
    private val nsdDiscovery: GatewayNsdDiscovery? = null,
    private val preferencesManager: com.agentx.medical.data.local.SettingsPreferencesManager? = null,
    private val otaUpdateManager: com.agentx.core.ota.OtaUpdateManager? = null,
    private val inferenceEngine: com.agentx.medical.core.inference.InferenceEngine? = null,
    private val memoryManager: com.agentx.core.memory.DefaultLongTermMemoryManager? = null,
    private val mcpRegistry: McpServerRegistry? = null,
    private val conversationRepository: com.agentx.medical.data.repository.ConversationRepository? = null,
    private val ragEngine: com.agentx.core.rag.RagEngine? = null
) : ViewModel() {

    private val _darkTheme = MutableStateFlow(preferencesManager?.loadDarkTheme() ?: true)
    private val _hapticFeedback = MutableStateFlow(preferencesManager?.loadHapticFeedback() ?: true)
    private val _threads = MutableStateFlow(preferencesManager?.loadThreads() ?: 4)
    private val _mlock = MutableStateFlow(preferencesManager?.loadMlock() ?: false)
    private val _flashAttention = MutableStateFlow(preferencesManager?.loadFlashAttention() ?: true)
    private val _kvQuantQ8 = MutableStateFlow(preferencesManager?.loadKvQuantQ8() ?: true)
    private val _minP = MutableStateFlow(preferencesManager?.loadMinP() ?: 0.05f)
    private val _contextLength = MutableStateFlow(preferencesManager?.loadContextLength() ?: 4096)
    private val _gpuOffloadEnabled = MutableStateFlow(preferencesManager?.loadGpuOffloadEnabled() ?: true)
    private val _gpuLayers = MutableStateFlow(preferencesManager?.loadGpuLayers() ?: -1)
    private val _defaultResponseStyle = MutableStateFlow(preferencesManager?.loadDefaultResponseStyle() ?: ResponseStyle.DEFAULT)
    private val _defaultAnswerDepth = MutableStateFlow(preferencesManager?.loadDefaultAnswerDepth() ?: AnswerDepth.DEFAULT)
    private val _cloudConfig = MutableStateFlow(
        preferencesManager?.loadCloudConfig() ?: hybridInferenceEngine?.cloudEngine?.config ?: CloudModelConfig()
    )
    private val _cloudTestResult = MutableStateFlow<String?>(null)
    private val _isTestingConnection = MutableStateFlow(false)
    private val _isFetchingModels = MutableStateFlow(false)
    private val _availableGatewayModels = MutableStateFlow<List<String>>(emptyList())
    private val _serverDetails = MutableStateFlow<GatewayServerInfo?>(null)

    private data class CloudGatewayState(
        val isTesting: Boolean,
        val isFetching: Boolean,
        val models: List<String>,
        val serverInfo: GatewayServerInfo?,
        val discoveredHubs: List<DiscoveredGatewayHub>
    )

    val discoveredHubsFlow: StateFlow<List<DiscoveredGatewayHub>> =
        nsdDiscovery?.discoveredHubs ?: MutableStateFlow(emptyList())

    private val gatewayFlow = combine(
        _isTestingConnection,
        _isFetchingModels,
        _availableGatewayModels,
        _serverDetails,
        discoveredHubsFlow
    ) { testing, fetching, models, info, hubs ->
        CloudGatewayState(testing, fetching, models, info, hubs)
    }

    private data class EngineTuningPrefs(
        val flashAttention: Boolean,
        val kvQuantQ8: Boolean,
        val minP: Float,
        val contextLength: Int,
        val gpuOffloadEnabled: Boolean,
        val gpuLayers: Int
    )

    private val engineTuningFlow = combine(
        combine(_flashAttention, _kvQuantQ8, _minP, _contextLength) { fa, kv, minP, ctx ->
            listOf(fa, kv, minP, ctx)
        },
        _gpuOffloadEnabled,
        _gpuLayers
    ) { base, gpuOn, layers ->
        EngineTuningPrefs(
            flashAttention = base[0] as Boolean,
            kvQuantQ8 = base[1] as Boolean,
            minP = base[2] as Float,
            contextLength = base[3] as Int,
            gpuOffloadEnabled = gpuOn,
            gpuLayers = layers
        )
    }

    private val preferencesFlow = combine(
        _darkTheme,
        _hapticFeedback,
        _threads,
        _mlock,
        _cloudConfig,
        _cloudTestResult,
        _defaultResponseStyle,
        _defaultAnswerDepth,
        engineTuningFlow
    ) { args ->
        val enginePrefs = args[8] as EngineTuningPrefs
        SettingsPreferences(
            darkTheme = args[0] as Boolean,
            hapticFeedback = args[1] as Boolean,
            threads = args[2] as Int,
            mlock = args[3] as Boolean,
            cloudConfig = args[4] as CloudModelConfig,
            cloudTestResult = args[5] as? String,
            defaultResponseStyle = args[6] as ResponseStyle,
            defaultAnswerDepth = args[7] as AnswerDepth,
            flashAttention = enginePrefs.flashAttention,
            kvQuantQ8 = enginePrefs.kvQuantQ8,
            minP = enginePrefs.minP,
            contextLength = enginePrefs.contextLength,
            gpuOffloadEnabled = enginePrefs.gpuOffloadEnabled,
            gpuLayers = enginePrefs.gpuLayers
        )
    }

    private data class SettingsPreferences(
        val darkTheme: Boolean,
        val hapticFeedback: Boolean,
        val threads: Int,
        val mlock: Boolean,
        val cloudConfig: CloudModelConfig,
        val cloudTestResult: String?,
        val defaultResponseStyle: ResponseStyle,
        val defaultAnswerDepth: AnswerDepth,
        val flashAttention: Boolean,
        val kvQuantQ8: Boolean,
        val minP: Float,
        val contextLength: Int,
        val gpuOffloadEnabled: Boolean,
        val gpuLayers: Int
    )

    private val executionFlow: StateFlow<ExecutionState> =
        executionQueue?.state ?: MutableStateFlow(ExecutionState())

    private val otaStateFlow: StateFlow<com.agentx.core.ota.OtaUpdateState> =
        otaUpdateManager?.state ?: MutableStateFlow(com.agentx.core.ota.OtaUpdateState.Idle)

    private val otaInstalledFlow: StateFlow<List<com.agentx.core.ota.InstalledComponent>> =
        otaUpdateManager?.installedComponents ?: MutableStateFlow(emptyList())

    private val _userProfile = MutableStateFlow(
        preferencesManager?.loadUserProfile() ?: com.agentx.core.profile.UserProfile()
    )
    private val _storedMemories = MutableStateFlow<List<MemoryEntry>>(emptyList())
    private val _isMcpSyncing = MutableStateFlow(false)
    private val _mcpPreviewText = MutableStateFlow<String?>(null)
    private val _isIngestingRagDoc = MutableStateFlow(false)
    private val _ragStatusMessage = MutableStateFlow<String?>(null)

    private val ragUiFlow = combine(
        ragEngine?.documentsFlow ?: flowOf(emptyList()),
        _isIngestingRagDoc,
        _ragStatusMessage
    ) { docs, ingesting, msg ->
        Triple(docs, ingesting, msg)
    }

    private data class McpUiState(
        val servers: List<McpServerDescriptor> = emptyList(),
        val events: List<McpSyncEvent> = emptyList(),
        val autoUpdate: Boolean = true,
        val isSyncing: Boolean = false,
        val previewText: String? = null
    )

    private val mcpUiFlow = combine(
        mcpRegistry?.serverDescriptors ?: flowOf(emptyList()),
        mcpRegistry?.syncEvents ?: flowOf(emptyList()),
        mcpRegistry?.isAutoUpdateEnabled ?: flowOf(preferencesManager?.loadMcpAutoUpdateEnabled() ?: true),
        _isMcpSyncing,
        _mcpPreviewText
    ) { servers, events, autoUpd, syncing, preview ->
        McpUiState(servers, events, autoUpd, syncing, preview)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        combine(
            toolRepository.getAllTools(),
            toolRepository.getAllPermissions(),
            executionRepository.getRecentExecutions()
        ) { tools, perms, execs -> Triple(tools, perms, execs) },
        combine(preferencesFlow, gatewayFlow) { prefs, gw -> Pair(prefs, gw) },
        executionFlow,
        combine(otaStateFlow, otaInstalledFlow, _userProfile) { st, inst, prof -> Triple(st, inst, prof) },
        combine(mcpUiFlow, _storedMemories, ragUiFlow) { mcpUi, mems, ragUi -> Triple(mcpUi, mems, ragUi) }
    ) { (tools, permissions, executions), (prefs, gw), execState, (otaSt, otaInst, prof), (mcpUi, mems, ragUi) ->
        SettingsUiState(
            tools = tools,
            permissions = permissions,
            executions = executions,
            activeExecutionState = if (execState.status == ExecutionStatus.RUNNING) execState else null,
            darkTheme = prefs.darkTheme,
            hapticFeedback = prefs.hapticFeedback,
            maxCpuThreads = prefs.threads,
            enableMlock = prefs.mlock,
            flashAttentionEnabled = prefs.flashAttention,
            kvQuantQ8Enabled = prefs.kvQuantQ8,
            minP = prefs.minP,
            contextLength = prefs.contextLength,
            gpuOffloadEnabled = prefs.gpuOffloadEnabled,
            gpuLayers = prefs.gpuLayers,
            gpuOffloadSupported = (inferenceEngine?.getModelStatus()?.gpuOffloadSupported == true) || (
                com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.isNativeLoaded &&
                    runCatching { com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.nativeIsGpuOffloadSupported() }.getOrDefault(false)
                ),
            engineBanner = inferenceEngine?.getModelStatus()?.engineBanner?.ifBlank {
                if (com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.isNativeLoaded) {
                    try { com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.nativeGetEngineBanner() } catch (_: Throwable) { "" }
                } else ""
            } ?: "",
            cloudConfig = prefs.cloudConfig,
            cloudTestResult = prefs.cloudTestResult,
            isTestingConnection = gw.isTesting,
            isFetchingModels = gw.isFetching,
            availableGatewayModels = gw.models,
            serverDetails = gw.serverInfo,
            discoveredHubs = gw.discoveredHubs,
            defaultResponseStyle = prefs.defaultResponseStyle,
            defaultAnswerDepth = prefs.defaultAnswerDepth,
            otaState = otaSt,
            installedOtaComponents = otaInst,
            isAutoUpdateEnabled = otaUpdateManager?.isAutoUpdateEnabled ?: true,
            isWifiOnlyOta = otaUpdateManager?.isWifiOnlyForLargeFiles ?: true,
            dynamicKnowledgeVersion = com.agentx.medical.intelligence.DynamicMedicalKnowledgeManager.currentVersion,
            userProfile = prof,
            mcpServers = mcpUi.servers,
            mcpSyncEvents = mcpUi.events,
            isMcpAutoUpdateEnabled = mcpUi.autoUpdate,
            isMcpSyncing = mcpUi.isSyncing,
            mcpPreviewText = mcpUi.previewText,
            storedMemories = mems,
            ragDocuments = ragUi.first,
            isIngestingRagDoc = ragUi.second,
            ragStatusMessage = ragUi.third
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    fun checkForOtaUpdates(customUrl: String? = null) {
        val targetUrl = customUrl
            ?: GatewayUrlNormalizer.normalize(_cloudConfig.value.customBaseUrl).otaManifestUrl
        viewModelScope.launch {
            otaUpdateManager?.checkForUpdates(targetUrl)
        }
    }

    fun applyOtaUpdate(manifest: com.agentx.core.ota.ComponentManifest) {
        viewModelScope.launch {
            otaUpdateManager?.applyUpdate(manifest)
        }
    }

    fun toggleAutoUpdate(enabled: Boolean) {
        otaUpdateManager?.isAutoUpdateEnabled = enabled
    }

    fun toggleWifiOnlyOta(wifiOnly: Boolean) {
        otaUpdateManager?.isWifiOnlyForLargeFiles = wifiOnly
    }

    fun rollbackOtaComponent(id: String) {
        otaUpdateManager?.rollbackComponent(id)
        if (id == "medical-intelligence-pack") {
            com.agentx.medical.intelligence.DynamicMedicalKnowledgeManager.resetToBuiltIn()
        }
    }


    init {
        nsdDiscovery?.startDiscovery()
        refreshMemories()
    }

    fun refreshMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
        }
    }

    fun clearAllMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            memoryManager?.clearAll()
            _storedMemories.value = emptyList()
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            memoryManager?.delete(id)
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
        }
    }

    fun registerRemoteMcpServer(serverName: String, endpointUrl: String, authToken: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            _isMcpSyncing.value = true
            try {
                mcpRegistry?.registerOrUpgradeEndpoint(
                    McpServerEndpointConfig(
                        name = serverName,
                        endpointUrl = endpointUrl,
                        authToken = authToken?.takeIf { it.isNotBlank() },
                        autoUpdate = true
                    )
                )
                _storedMemories.value = memoryManager?.getAll() ?: emptyList()
            } finally {
                _isMcpSyncing.value = false
            }
        }
    }

    fun syncAllMcpNow() {
        viewModelScope.launch(Dispatchers.IO) {
            _isMcpSyncing.value = true
            try {
                mcpRegistry?.syncAllServers(force = true)
                _storedMemories.value = memoryManager?.getAll() ?: emptyList()
            } finally {
                _isMcpSyncing.value = false
            }
        }
    }

    fun connectServeHubMcp() {
        viewModelScope.launch(Dispatchers.IO) {
            _isMcpSyncing.value = true
            try {
                val cfg = _cloudConfig.value
                com.agentx.core.context.MemoryAndMcpCoordinator.connectOrUpgradeServeHubMcp(
                    mcpRegistry = mcpRegistry,
                    gatewayBaseUrl = cfg.customBaseUrl,
                    apiKey = cfg.gatewayApiKey
                )
                _storedMemories.value = memoryManager?.getAll() ?: emptyList()
            } finally {
                _isMcpSyncing.value = false
            }
        }
    }

    fun unregisterMcpServer(serverName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            mcpRegistry?.unregisterServer(serverName)
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
        }
    }

    fun toggleMcpAutoUpdate(enabled: Boolean) {
        preferencesManager?.saveMcpAutoUpdateEnabled(enabled)
        mcpRegistry?.setGlobalAutoUpdate(enabled)
    }

    fun toggleServerAutoUpdate(serverName: String, enabled: Boolean) {
        mcpRegistry?.setServerAutoUpdate(serverName, enabled)
    }

    fun pingMcpServer(serverName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = mcpRegistry?.pingServer(serverName)
            _mcpPreviewText.value = res?.fold(
                onSuccess = { ms -> "[$serverName] PING OK (${ms}ms)" },
                onFailure = { err -> "[$serverName] PING FAILED: ${err.message}" }
            )
        }
    }

    fun inspectMcpResource(serverName: String, uri: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = mcpRegistry?.readResource(serverName, uri)
            _mcpPreviewText.value = res?.fold(
                onSuccess = { c -> "Resource ${c.uri} (${c.mimeType ?: "text/plain"}):\n${c.text ?: c.blob ?: "(empty)"}" },
                onFailure = { err -> "Resource error ($uri): ${err.message}" }
            )
        }
    }

    fun inspectMcpPrompt(serverName: String, promptName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = mcpRegistry?.getPrompt(serverName, promptName)
            _mcpPreviewText.value = res?.fold(
                onSuccess = { msgs ->
                    "Prompt '$promptName':\n" + msgs.joinToString("\n") { "${it.role}: ${it.content}" }
                },
                onFailure = { err -> "Prompt error ($promptName): ${err.message}" }
            )
        }
    }

    fun dismissMcpPreview() {
        _mcpPreviewText.value = null
    }

    fun ingestRagDocuments(context: android.content.Context, uris: List<android.net.Uri>) {
        if (uris.isEmpty() || ragEngine == null) return
        viewModelScope.launch(Dispatchers.IO) {
            _isIngestingRagDoc.value = true
            var ingestedCount = 0
            var totalChunksAdded = 0
            var lastError: String? = null
            try {
                for (uri in uris) {
                    val res = com.agentx.core.rag.RagDocumentIngestionHelper.ingestUri(
                        context = context,
                        uri = uri,
                        ragEngine = ragEngine,
                        embedder = { chunk -> inferenceEngine?.computeEmbedding(chunk) }
                    )
                    res.onSuccess { summary ->
                        ingestedCount++
                        totalChunksAdded += summary.chunkCount
                    }.onFailure { err ->
                        lastError = err.message
                    }
                }
                com.agentx.core.context.MemoryAndMcpCoordinator.syncRagCapabilityToMemory(
                    memoryManager = memoryManager,
                    ragDocNames = ragEngine.indexedDocuments.map { it.second }
                )
                _storedMemories.value = memoryManager?.getAll() ?: emptyList()
                _ragStatusMessage.value = when {
                    ingestedCount > 0 && lastError == null ->
                        "Indexed $ingestedCount clinical document(s) ($totalChunksAdded chunks) locally for RAG."
                    ingestedCount > 0 ->
                        "Indexed $ingestedCount document(s) ($totalChunksAdded chunks); skipped error: $lastError"
                    else ->
                        "Document indexing failed: ${lastError ?: "Unsupported or unreadable file"}"
                }
            } finally {
                _isIngestingRagDoc.value = false
            }
        }
    }

    fun removeRagDocument(documentId: String) {
        if (ragEngine == null) return
        viewModelScope.launch(Dispatchers.IO) {
            ragEngine.removeDocument(documentId)
            com.agentx.core.context.MemoryAndMcpCoordinator.syncRagCapabilityToMemory(
                memoryManager = memoryManager,
                ragDocNames = ragEngine.indexedDocuments.map { it.second }
            )
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
            _ragStatusMessage.value = "Removed document from local RAG store."
        }
    }

    fun clearAllRagDocuments() {
        if (ragEngine == null) return
        viewModelScope.launch(Dispatchers.IO) {
            ragEngine.clearAllDocuments()
            com.agentx.core.context.MemoryAndMcpCoordinator.syncRagCapabilityToMemory(
                memoryManager = memoryManager,
                ragDocNames = emptyList()
            )
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
            _ragStatusMessage.value = "Cleared all local RAG documents."
        }
    }

    fun startLanDiscovery() {
        nsdDiscovery?.startDiscovery()
    }

    fun stopLanDiscovery() {
        nsdDiscovery?.stopDiscovery()
    }

    override fun onCleared() {
        super.onCleared()
        nsdDiscovery?.stopDiscovery()
    }

    fun setInferenceMode(mode: InferenceMode) {
        val updated = _cloudConfig.value.copy(inferenceMode = mode)
        _cloudConfig.value = updated
        hybridInferenceEngine?.inferenceMode = mode
        hybridInferenceEngine?.cloudEngine?.config = updated
        preferencesManager?.saveCloudConfig(updated)
        viewModelScope.launch(Dispatchers.IO) {
            mcpRegistry?.reconcilePolicyAndMemory()
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
        }
    }

    fun applyCloudPreset(preset: com.agentx.medical.core.inference.CloudProviderPreset) {
        updateCloudConfig(
            provider = preset.provider,
            modelName = preset.defaultModel,
            customBaseUrl = preset.defaultBaseUrl
        )
    }

    fun updateCloudConfig(
        provider: CloudProvider? = null,
        apiKey: String? = null,
        geminiApiKey: String? = null,
        gatewayApiKey: String? = null,
        modelName: String? = null,
        customBaseUrl: String? = null
    ) {
        val current = _cloudConfig.value
        val resolvedProvider = provider ?: current.provider
        val updated = current.copy(
            provider = resolvedProvider,
            geminiApiKey = geminiApiKey
                ?: if (apiKey != null && resolvedProvider == CloudProvider.GEMINI) apiKey else current.geminiApiKey,
            gatewayApiKey = gatewayApiKey
                ?: if (apiKey != null && resolvedProvider == CloudProvider.CUSTOM_GATEWAY) apiKey else current.gatewayApiKey,
            modelName = modelName ?: current.modelName,
            customBaseUrl = customBaseUrl ?: current.customBaseUrl
        )
        _cloudConfig.value = updated
        hybridInferenceEngine?.cloudEngine?.config = updated
        preferencesManager?.saveCloudConfig(updated)
    }

    fun testCloudConnection() {
        viewModelScope.launch {
            _isTestingConnection.value = true
            _cloudTestResult.value = "Testing gateway connectivity..."
            try {
                val config = _cloudConfig.value
                if (config.provider == CloudProvider.GEMINI) {
                    val geminiApiKey = config.apiKeyFor(CloudProvider.GEMINI)
                    if (geminiApiKey.isBlank()) {
                        _cloudTestResult.value = "Error: Gemini API Key is empty. Configure key above."
                        return@launch
                    }
                    val start = System.currentTimeMillis()
                    withContext(Dispatchers.IO) {
                        val pingUrl = URL("https://generativelanguage.googleapis.com/v1beta/models?key=$geminiApiKey")
                        val conn = (pingUrl.openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 8_000
                            readTimeout = 8_000
                        }
                        val code = conn.responseCode
                        val latency = System.currentTimeMillis() - start
                        if (code in 200..299) {
                            _cloudTestResult.value = "Verified! Connected to Gemini (${config.modelName}) • Ping: ${latency}ms"
                        } else {
                            val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                            _cloudTestResult.value = "Gemini Auth Error ($code): $err"
                        }
                    }
                    return@launch
                }

                // CUSTOM_GATEWAY: Real network ping to AgentX Serve
                val endpoints = GatewayUrlNormalizer.normalize(config.customBaseUrl)
                val gatewayApiKey = config.apiKeyFor(CloudProvider.CUSTOM_GATEWAY)
                val (serverInfo, models) = withContext(Dispatchers.IO) {
                    val start = System.currentTimeMillis()
                    val healthUrl = URL(endpoints.healthUrl)
                    val conn = (healthUrl.openConnection() as HttpURLConnection).apply {
                        requestMethod = "GET"
                        connectTimeout = 6_000
                        readTimeout = 6_000
                        if (gatewayApiKey.isNotBlank()) {
                            setRequestProperty("Authorization", "Bearer ${config.apiKey.trim()}")
                            setRequestProperty("X-API-Key", gatewayApiKey)
                        }
                    }

                    val code = conn.responseCode
                    val latency = System.currentTimeMillis() - start

                    if (code in 200..299) {
                        val body = conn.inputStream.bufferedReader().use { it.readText() }
                        val parsed = try {
                            Json.parseToJsonElement(body).jsonObject
                        } catch (_: Exception) { null }

                        val servingMode = parsed?.get("servingMode")?.jsonPrimitive?.content ?: "LOCAL_MODEL"
                        val activeLocal = parsed?.get("activeLocalModel")?.jsonPrimitive?.content
                            ?: parsed?.get("activeCloudModel")?.jsonPrimitive?.content
                            ?: "Active Model"
                        val uptime = parsed?.get("uptimeSeconds")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L

                        val fetchedModels = queryModelsFromGateway(endpoints, gatewayApiKey)

                        val info = GatewayServerInfo(
                            status = "online",
                            servingMode = servingMode,
                            activeModel = activeLocal,
                            uptimeSeconds = uptime,
                            latencyMs = latency
                        )
                        Pair(info, fetchedModels)
                    } else {
                        val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $code"
                        val msg = when (code) {
                            401 -> "401 Unauthorized: Invalid API Key. Check the API Key generated in Serve app."
                            403 -> "403 Forbidden: Client IP has been blocked by Serve administrator."
                            404 -> "404 Endpoint Not Found: Server reachable but endpoint missing. Check Gateway URL."
                            else -> "Gateway Error ($code): $err"
                        }
                        throw IllegalStateException(msg)
                    }
                }

                _serverDetails.value = serverInfo
                if (models.isNotEmpty()) {
                    _availableGatewayModels.value = models
                    if (config.modelName.isBlank() || config.modelName == "gemini-2.5-flash") {
                        val preferred = if (models.contains(serverInfo.activeModel)) serverInfo.activeModel else models.first()
                        updateCloudConfig(modelName = preferred)
                    }
                }
                _cloudTestResult.value = "Verified! Connected to AgentX Serve (${serverInfo.latencyMs}ms) • Active: ${serverInfo.activeModel}"
            } catch (e: Exception) {
                _serverDetails.value = null
                val friendlyMessage = when (e) {
                    is java.net.ConnectException -> "Connection Refused: Make sure AgentX Serve is turned ON and running on port 8080."
                    is java.net.SocketTimeoutException -> "Timed Out (6s): Check Wi-Fi network. Ensure both devices are on the same Wi-Fi subnet."
                    is java.net.MalformedURLException -> "Malformed URL: Enter e.g. http://192.168.1.5:8080"
                    else -> e.message ?: "Connection failed"
                }
                _cloudTestResult.value = "Failed: $friendlyMessage"
            } finally {
                _isTestingConnection.value = false
            }
        }
    }

    fun fetchGatewayModels() {
        viewModelScope.launch {
            _isFetchingModels.value = true
            try {
                val config = _cloudConfig.value
                val endpoints = GatewayUrlNormalizer.normalize(config.customBaseUrl)
                val gatewayApiKey = config.apiKeyFor(CloudProvider.CUSTOM_GATEWAY)
                val models = withContext(Dispatchers.IO) {
                    queryModelsFromGateway(endpoints, gatewayApiKey)
                }
                if (models.isNotEmpty()) {
                    _availableGatewayModels.value = models
                    _cloudTestResult.value = "Fetched ${models.size} models from AgentX Serve Gateway"
                    if (config.modelName.isBlank() || config.modelName == "gemini-2.5-flash" || !models.contains(config.modelName)) {
                        updateCloudConfig(modelName = models.first())
                    }
                } else {
                    _cloudTestResult.value = "Gateway reachable, but no models reported"
                }
            } catch (e: Exception) {
                val msg = when (e) {
                    is java.net.ConnectException -> "Connection Refused: Ensure AgentX Serve is running."
                    is java.net.SocketTimeoutException -> "Timed Out: Verify Wi-Fi network IP."
                    else -> e.message ?: "Fetch failed"
                }
                _cloudTestResult.value = "Fetch error: $msg"
            } finally {
                _isFetchingModels.value = false
            }
        }
    }

    private fun queryModelsFromGateway(endpoints: GatewayEndpoints, apiKey: String): List<String> {
        val modelsUrl = URL(endpoints.modelsUrl)
        val conn = (modelsUrl.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 6_000
            readTimeout = 6_000
            if (apiKey.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                setRequestProperty("X-API-Key", apiKey.trim())
            }
        }
        val code = conn.responseCode
        if (code !in 200..299) return emptyList()
        val body = conn.inputStream.bufferedReader().use { it.readText() }
        val parsed = Json.parseToJsonElement(body).jsonObject
        val data = parsed["data"]?.jsonArray ?: return emptyList()
        return data.mapNotNull { it.jsonObject["id"]?.jsonPrimitive?.content }
    }

    fun clearCloudTestResult() {
        _cloudTestResult.value = null
    }

    fun toggleToolPermission(toolId: String, granted: Boolean) {
        viewModelScope.launch {
            toolRepository.updatePermission(
                ToolPermission(
                    toolId = toolId,
                    granted = granted,
                    grantedAt = System.currentTimeMillis()
                )
            )
        }
    }

    fun setDarkTheme(enabled: Boolean) {
        _darkTheme.value = enabled
        preferencesManager?.saveDarkTheme(enabled)
    }

    fun setHapticFeedback(enabled: Boolean) {
        _hapticFeedback.value = enabled
        preferencesManager?.saveHapticFeedback(enabled)
    }

    fun setCpuThreads(threads: Int) {
        _threads.value = threads
        preferencesManager?.saveThreads(threads)
    }

    fun setMlock(enabled: Boolean) {
        _mlock.value = enabled
        preferencesManager?.saveMlock(enabled)
    }

    fun setFlashAttentionEnabled(enabled: Boolean) {
        _flashAttention.value = enabled
        preferencesManager?.saveFlashAttention(enabled)
    }

    fun setKvQuantQ8Enabled(enabled: Boolean) {
        _kvQuantQ8.value = enabled
        preferencesManager?.saveKvQuantQ8(enabled)
    }

    fun setMinP(value: Float) {
        val clamped = value.coerceIn(0f, 0.5f)
        _minP.value = clamped
        preferencesManager?.saveMinP(clamped)
    }

    fun setContextLength(tokens: Int) {
        val clamped = tokens.coerceIn(1024, 8192)
        _contextLength.value = clamped
        preferencesManager?.saveContextLength(clamped)
    }

    fun setGpuOffloadEnabled(enabled: Boolean) {
        _gpuOffloadEnabled.value = enabled
        preferencesManager?.saveGpuOffloadEnabled(enabled)
    }

    fun setGpuLayers(layers: Int) {
        _gpuLayers.value = layers
        preferencesManager?.saveGpuLayers(layers)
    }

    fun setDefaultResponseStyle(style: ResponseStyle) {
        _defaultResponseStyle.value = style
        preferencesManager?.saveDefaultResponseStyle(style)
    }

    fun setDefaultAnswerDepth(depth: AnswerDepth) {
        _defaultAnswerDepth.value = depth
        preferencesManager?.saveDefaultAnswerDepth(depth)
    }

    @kotlinx.serialization.Serializable
    private data class BackupBundle(
        val app: String = "AgentXMedical",
        val exportedAtMs: Long = System.currentTimeMillis(),
        val memoriesJson: String = "[]",
        val conversations: List<com.agentx.medical.domain.models.Conversation> = emptyList(),
        val messages: List<com.agentx.medical.domain.models.Message> = emptyList()
    )

    fun saveUserProfile(profile: com.agentx.core.profile.UserProfile) {
        val finalized = profile.copy(
            isOnboardingCompleted = true,
            updatedAtMs = System.currentTimeMillis()
        )
        _userProfile.value = finalized
        preferencesManager?.saveUserProfile(finalized)
        viewModelScope.launch(Dispatchers.IO) {
            finalized.toMemoryEntries().forEach { entry ->
                memoryManager?.store(entry)
            }
        }
    }

    suspend fun exportEncryptedBackup(passphrase: String): Result<ByteArray> = withContext(Dispatchers.IO) {
        runCatching {
            val convs = conversationRepository?.getAllConversations()?.first() ?: emptyList()
            val msgs = convs.flatMap { c ->
                conversationRepository?.getMessagesForConversation(c.id)?.first() ?: emptyList()
            }
            val bundle = BackupBundle(
                memoriesJson = memoryManager?.exportJson() ?: "[]",
                conversations = convs,
                messages = msgs
            )
            val payload = Json.encodeToString(BackupBundle.serializer(), bundle)
            com.agentx.core.security.EncryptedBackupCodec.encrypt(payload, passphrase)
        }
    }

    companion object {
        private val backupJson = Json { ignoreUnknownKeys = true; isLenient = true }
    }

    suspend fun importEncryptedBackup(bytes: ByteArray, passphrase: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = com.agentx.core.security.EncryptedBackupCodec.decrypt(bytes, passphrase)
            val bundle = backupJson.decodeFromString(BackupBundle.serializer(), raw)
            var memCount = 0
            if (bundle.memoriesJson.isNotBlank() && memoryManager != null) {
                memCount = memoryManager.importJson(bundle.memoriesJson)
            }
            bundle.conversations.forEach { conversationRepository?.createConversation(it) }
            bundle.messages.forEach { conversationRepository?.sendMessage(it) }
            "Restored ${bundle.conversations.size} consults, ${bundle.messages.size} messages, $memCount memories."
        }
    }
}
