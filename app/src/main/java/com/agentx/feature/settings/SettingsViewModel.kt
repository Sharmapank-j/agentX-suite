package com.agentx.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agentx.core.discovery.DiscoveredGatewayHub
import com.agentx.core.discovery.GatewayNsdDiscovery
import com.agentx.core.agent.execution.ExecutionQueue
import com.agentx.core.agent.execution.ExecutionState
import com.agentx.core.inference.CloudModelConfig
import com.agentx.core.inference.CloudProvider
import com.agentx.core.inference.GatewayEndpoints
import com.agentx.core.inference.GatewayUrlNormalizer
import com.agentx.core.inference.HybridInferenceEngine
import com.agentx.core.inference.InferenceMode
import com.agentx.data.repository.ExecutionRepository
import com.agentx.data.repository.ToolRepository
import com.agentx.domain.models.ExecutionLog
import com.agentx.domain.models.ExecutionStatus
import com.agentx.domain.models.Tool
import com.agentx.domain.models.ToolPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL

import com.agentx.core.agent.tools.mcp.HttpMcpClient
import com.agentx.core.agent.tools.mcp.McpServerDescriptor
import com.agentx.core.agent.tools.mcp.McpServerEndpointConfig
import com.agentx.core.agent.tools.mcp.McpServerRegistry
import com.agentx.core.agent.tools.mcp.McpSyncEvent
import com.agentx.core.inference.InferenceEngine
import com.agentx.core.inference.ModelConfig
import com.agentx.core.inference.ModelLifecycleState
import com.agentx.core.inference.ModelStatus
import com.agentx.core.memory.DefaultLongTermMemoryManager
import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.MemoryTier
import com.agentx.data.repository.ModelRepository
import com.agentx.domain.models.GGUFModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf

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
    val activeModel: GGUFModel? = null,
    val allModels: List<GGUFModel> = emptyList(),
    val modelStatus: ModelStatus = ModelStatus(ModelLifecycleState.NOT_LOADED),
    val multimodalQuality: String = "BALANCED",
    val multimodalInputEnabled: Boolean = true,
    val mcpServers: List<McpServerDescriptor> = emptyList(),
    val mcpSyncEvents: List<McpSyncEvent> = emptyList(),
    val isMcpAutoUpdateEnabled: Boolean = true,
    val isMcpSyncing: Boolean = false,
    val mcpPreviewText: String? = null,
    val storedMemories: List<MemoryEntry> = emptyList(),
    val pairingCodeInput: String = "",
    val isPairing: Boolean = false,
    val pairingMessage: String? = null,
    val isPairingSuccess: Boolean = false,
    val pairedServerName: String? = null,
    val userProfile: com.agentx.core.profile.UserProfile = com.agentx.core.profile.UserProfile(),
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
    private val preferencesManager: com.agentx.data.local.SettingsPreferencesManager? = null,
    private val modelRepository: ModelRepository? = null,
    private val inferenceEngine: InferenceEngine? = null,
    private val memoryManager: DefaultLongTermMemoryManager? = null,
    private val mcpRegistry: McpServerRegistry? = null,
    private val conversationRepository: com.agentx.data.repository.ConversationRepository? = null,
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
    private val _multimodalQuality = MutableStateFlow(preferencesManager?.loadMultimodalQuality() ?: "BALANCED")
    private val _multimodalInputEnabled = MutableStateFlow(preferencesManager?.loadMultimodalInputEnabled() ?: true)
    private val _modelStatus = MutableStateFlow(inferenceEngine?.getModelStatus() ?: ModelStatus(ModelLifecycleState.NOT_LOADED))
    private val _storedMemories = MutableStateFlow<List<MemoryEntry>>(emptyList())
    private val _isMcpSyncing = MutableStateFlow(false)
    private val _mcpPreviewText = MutableStateFlow<String?>(null)
    private val _isIngestingRagDoc = MutableStateFlow(false)
    private val _ragStatusMessage = MutableStateFlow<String?>(null)
    private val _cloudConfig = MutableStateFlow(
        preferencesManager?.loadCloudConfig() ?: hybridInferenceEngine?.cloudEngine?.config ?: CloudModelConfig()
    )
    private val _cloudTestResult = MutableStateFlow<String?>(null)
    private val _isTestingConnection = MutableStateFlow(false)
    private val _isFetchingModels = MutableStateFlow(false)
    private val _availableGatewayModels = MutableStateFlow<List<String>>(emptyList())
    private val _serverDetails = MutableStateFlow<GatewayServerInfo?>(null)

    private val _pairingCodeInput = MutableStateFlow("")
    private val _isPairing = MutableStateFlow(false)
    private val _pairingMessage = MutableStateFlow<String?>(null)
    private val _isPairingSuccess = MutableStateFlow(false)
    private val _pairedServerName = MutableStateFlow(preferencesManager?.loadPairedServerName())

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
        engineTuningFlow
    ) { args ->
        val enginePrefs = args[6] as EngineTuningPrefs
        SettingsPreferences(
            darkTheme = args[0] as Boolean,
            hapticFeedback = args[1] as Boolean,
            threads = args[2] as Int,
            mlock = args[3] as Boolean,
            cloudConfig = args[4] as CloudModelConfig,
            cloudTestResult = args[5] as? String,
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
        val flashAttention: Boolean,
        val kvQuantQ8: Boolean,
        val minP: Float,
        val contextLength: Int,
        val gpuOffloadEnabled: Boolean,
        val gpuLayers: Int
    )

    private val executionFlow: StateFlow<ExecutionState> =
        executionQueue?.state ?: MutableStateFlow(ExecutionState())

    private data class CoreSettingsData(
        val tools: List<Tool>,
        val permissions: List<ToolPermission>,
        val executions: List<ExecutionLog>,
        val activeExecutionState: ExecutionState?
    )

    private val coreDataFlow = combine(
        toolRepository.getAllTools(),
        toolRepository.getAllPermissions(),
        executionRepository.getRecentExecutions(),
        executionFlow
    ) { tools, permissions, executions, execState ->
        CoreSettingsData(
            tools = tools,
            permissions = permissions,
            executions = executions,
            activeExecutionState = if (execState.status == ExecutionStatus.RUNNING) execState else null
        )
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

    private data class RuntimeSubsystemState(
        val activeModel: GGUFModel?,
        val allModels: List<GGUFModel>,
        val modelStatus: ModelStatus,
        val multimodalQuality: String,
        val multimodalInputEnabled: Boolean,
        val mcpUi: McpUiState,
        val memories: List<MemoryEntry>,
        val userProfile: com.agentx.core.profile.UserProfile
    )

    private val _userProfile = MutableStateFlow(
        preferencesManager?.loadUserProfile() ?: com.agentx.core.profile.UserProfile()
    )

    private val runtimeSubsystemFlow = combine(
        combine(
            modelRepository?.getActiveModel() ?: flowOf(null),
            modelRepository?.getAllModels() ?: flowOf(emptyList()),
            _modelStatus
        ) { a, b, c -> Triple(a, b, c) },
        combine(_multimodalQuality, _multimodalInputEnabled) { q, i -> q to i },
        mcpUiFlow,
        _storedMemories,
        _userProfile
    ) { (activeModel, allModels, modelStatus), (quality, inputEnabled), mcpUi, memList, userProfile ->
        RuntimeSubsystemState(
            activeModel = activeModel,
            allModels = allModels,
            modelStatus = modelStatus,
            multimodalQuality = quality,
            multimodalInputEnabled = inputEnabled,
            mcpUi = mcpUi,
            memories = memList,
            userProfile = userProfile
        )
    }

    private val ragUiFlow = combine(
        ragEngine?.documentsFlow ?: flowOf(emptyList()),
        _isIngestingRagDoc,
        _ragStatusMessage
    ) { docs, ingesting, msg ->
        Triple(docs, ingesting, msg)
    }

    val uiState: StateFlow<SettingsUiState> = combine(
        coreDataFlow,
        preferencesFlow,
        gatewayFlow,
        runtimeSubsystemFlow,
        ragUiFlow
    ) { core, prefs, gw, runtime, ragUi ->
        SettingsUiState(
            tools = core.tools,
            userProfile = runtime.userProfile,
            ragDocuments = ragUi.first,
            isIngestingRagDoc = ragUi.second,
            ragStatusMessage = ragUi.third,
            permissions = core.permissions,
            executions = core.executions,
            activeExecutionState = core.activeExecutionState,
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
            gpuOffloadSupported = runtime.modelStatus.gpuOffloadSupported || (
                com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.isNativeLoaded &&
                    runCatching { com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.nativeIsGpuOffloadSupported() }.getOrDefault(false)
                ),
            engineBanner = runtime.modelStatus.engineBanner.ifBlank {
                if (com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.isNativeLoaded) {
                    try { com.agentx.core.inference.llamacpp.LlamaCppNativeBridge.nativeGetEngineBanner() } catch (_: Throwable) { "" }
                } else ""
            },
            cloudConfig = prefs.cloudConfig,
            cloudTestResult = prefs.cloudTestResult,
            isTestingConnection = gw.isTesting,
            isFetchingModels = gw.isFetching,
            availableGatewayModels = gw.models,
            serverDetails = gw.serverInfo,
            discoveredHubs = gw.discoveredHubs,
            activeModel = runtime.activeModel,
            allModels = runtime.allModels,
            modelStatus = runtime.modelStatus,
            multimodalQuality = runtime.multimodalQuality,
            multimodalInputEnabled = runtime.multimodalInputEnabled,
            mcpServers = runtime.mcpUi.servers,
            mcpSyncEvents = runtime.mcpUi.events,
            isMcpAutoUpdateEnabled = runtime.mcpUi.autoUpdate,
            isMcpSyncing = runtime.mcpUi.isSyncing,
            mcpPreviewText = runtime.mcpUi.previewText,
            storedMemories = runtime.memories,
            pairingCodeInput = _pairingCodeInput.value,
            isPairing = _isPairing.value,
            pairingMessage = _pairingMessage.value,
            isPairingSuccess = _isPairingSuccess.value,
            pairedServerName = _pairedServerName.value
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SettingsUiState()
    )

    init {
        nsdDiscovery?.startDiscovery()
        refreshMemories()
    }

    fun refreshMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            val list = memoryManager?.getAll() ?: emptyList()
            _storedMemories.value = list
        }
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

    fun clearAllMemories() {
        viewModelScope.launch(Dispatchers.IO) {
            memoryManager?.clearAll()
            _storedMemories.value = emptyList()
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            memoryManager?.delete(id)
            refreshMemories()
        }
    }

    fun setMultimodalQuality(quality: String) {
        _multimodalQuality.value = quality
        preferencesManager?.saveMultimodalQuality(quality)
    }

    fun setMultimodalInputEnabled(enabled: Boolean) {
        _multimodalInputEnabled.value = enabled
        preferencesManager?.saveMultimodalInputEnabled(enabled)
    }

    fun loadActiveModelIntoRam() {
        viewModelScope.launch(Dispatchers.IO) {
            val model = modelRepository?.getActiveModel()?.first() ?: return@launch
            try {
                inferenceEngine?.loadModel(
                    ModelConfig(
                        modelId = model.id,
                        modelPath = model.filePath,
                        contextLength = _contextLength.value.coerceIn(512, 8192),
                        threads = _threads.value,
                        gpuLayers = if (_gpuOffloadEnabled.value) _gpuLayers.value else 0,
                        flashAttention = _flashAttention.value,
                        kvQuantQ8 = _kvQuantQ8.value
                    )
                )
            } catch (_: Exception) {}
            _modelStatus.value = inferenceEngine?.getModelStatus() ?: ModelStatus(ModelLifecycleState.LOADED)
        }
    }

    fun unloadActiveModelFromRam() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                inferenceEngine?.unloadModel()
            } catch (_: Exception) {}
            _modelStatus.value = inferenceEngine?.getModelStatus() ?: ModelStatus(ModelLifecycleState.NOT_LOADED)
        }
    }

    fun switchActiveModel(modelId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            modelRepository?.setActiveModel(modelId)
            loadActiveModelIntoRam()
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
                refreshMemoriesNow()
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
                refreshMemoriesNow()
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
                refreshMemoriesNow()
            } finally {
                _isMcpSyncing.value = false
            }
        }
    }

    fun unregisterMcpServer(serverName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            mcpRegistry?.unregisterServer(serverName)
            refreshMemoriesNow()
        }
    }

    fun toggleMcpAutoUpdate(enabled: Boolean) {
        preferencesManager?.saveMcpAutoUpdateEnabled(enabled)
        mcpRegistry?.setGlobalAutoUpdate(enabled)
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
                refreshMemoriesNow()
                _ragStatusMessage.value = when {
                    ingestedCount > 0 && lastError == null ->
                        "Indexed $ingestedCount document(s) ($totalChunksAdded chunks) for active RAG."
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
            refreshMemoriesNow()
            _ragStatusMessage.value = "Removed document from RAG knowledge base."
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
            refreshMemoriesNow()
            _ragStatusMessage.value = "Cleared all RAG documents."
        }
    }

    private suspend fun refreshMemoriesNow() {
        _storedMemories.value = memoryManager?.getAll() ?: emptyList()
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
            refreshMemoriesNow()
        }
    }

    fun applyCloudPreset(preset: com.agentx.core.inference.CloudProviderPreset) {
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
        if (_modelStatus.value.state == ModelLifecycleState.LOADED) {
            loadActiveModelIntoRam()
        }
    }

    fun setKvQuantQ8Enabled(enabled: Boolean) {
        _kvQuantQ8.value = enabled
        preferencesManager?.saveKvQuantQ8(enabled)
        if (_modelStatus.value.state == ModelLifecycleState.LOADED) {
            loadActiveModelIntoRam()
        }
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
        if (_modelStatus.value.state == ModelLifecycleState.LOADED) {
            loadActiveModelIntoRam()
        }
    }

    fun setGpuOffloadEnabled(enabled: Boolean) {
        _gpuOffloadEnabled.value = enabled
        preferencesManager?.saveGpuOffloadEnabled(enabled)
        if (_modelStatus.value.state == ModelLifecycleState.LOADED) {
            loadActiveModelIntoRam()
        }
    }

    fun setGpuLayers(layers: Int) {
        _gpuLayers.value = layers
        preferencesManager?.saveGpuLayers(layers)
        if (_gpuOffloadEnabled.value && _modelStatus.value.state == ModelLifecycleState.LOADED) {
            loadActiveModelIntoRam()
        }
    }

    fun onPairingCodeInputChanged(code: String) {
        _pairingCodeInput.value = code
    }

    fun clearPairingMessage() {
        _pairingMessage.value = null
    }

    fun pairWith6DigitCode(code: String) {
        val sanitized = code.trim().replace("-", "").replace(" ", "")
        if (sanitized.length != 6) {
            _pairingMessage.value = "Please enter a valid 6-digit pairing code."
            _isPairingSuccess.value = false
            return
        }

        viewModelScope.launch {
            _isPairing.value = true
            _pairingMessage.value = "Resolving pairing code $sanitized from Cloud Rendezvous..."
            val rendezvous = com.agentx.core.protocol.pairing.RendezvousService()
            val payload = rendezvous.resolve(sanitized)
            if (payload != null) {
                applyPairingPayload(payload)
            } else {
                _pairingMessage.value = "Could not find server with code $sanitized. Ensure Serve app is running or scan the QR code."
                _isPairingSuccess.value = false
                _isPairing.value = false
            }
        }
    }

    fun pairWithQrString(qrString: String) {
        val trimmed = qrString.trim()
        if (trimmed.isBlank()) return

        viewModelScope.launch {
            _isPairing.value = true
            _pairingMessage.value = "Parsing QR pairing coordinates..."
            val payload = com.agentx.core.protocol.pairing.PairingPayload.fromQrString(trimmed)
            if (payload != null) {
                applyPairingPayload(payload)
            } else {
                _pairingMessage.value = "Unrecognized QR format. Please scan an AgentX Serve pairing code."
                _isPairingSuccess.value = false
                _isPairing.value = false
            }
        }
    }

    private suspend fun applyPairingPayload(payload: com.agentx.core.protocol.pairing.PairingPayload) {
        val targetEndpoint = payload.preferredEndpoint()
        val currentCfg = _cloudConfig.value
        val updatedCfg = currentCfg.copy(
            provider = CloudProvider.CUSTOM_GATEWAY,
            customBaseUrl = targetEndpoint,
            gatewayApiKey = payload.apiKey,
            modelName = payload.activeModel.ifBlank { currentCfg.modelName.ifBlank { "medimind-v2-q5_k_m" } },
            inferenceMode = InferenceMode.CLOUD_ONLY,
            isEnabled = true
        )

        _cloudConfig.value = updatedCfg
        preferencesManager?.saveCloudConfig(updatedCfg)
        preferencesManager?.saveSavedPairingCode(payload.code)
        preferencesManager?.savePairedServerName(payload.serverName)
        _pairedServerName.value = payload.serverName

        hybridInferenceEngine?.cloudEngine?.config = updatedCfg
        hybridInferenceEngine?.inferenceMode = InferenceMode.CLOUD_ONLY

        // Attempt direct P2P DataChannel connection if candidate ticket is provided
        payload.p2pTicket?.let { ticket ->
            if (ticket.startsWith("udp:")) {
                val parts = ticket.removePrefix("udp:").split(":")
                if (parts.size == 2) {
                    try {
                        val p2p = com.agentx.core.protocol.p2p.P2PDataChannel()
                        p2p.connectToPeer(parts[0], parts[1].toIntOrNull() ?: 49152)
                        hybridInferenceEngine?.cloudEngine?.p2pChannel = p2p
                    } catch (_: Exception) {}
                }
            }
        }

        _isPairingSuccess.value = true
        _pairingMessage.value = "Paired to ${payload.serverName}! Verifying gateway..."
        _isPairing.value = false
        testCloudConnection()
    }

    @kotlinx.serialization.Serializable
    private data class BackupBundle(
        val app: String = "AgentX",
        val exportedAtMs: Long = System.currentTimeMillis(),
        val memoriesJson: String = "[]",
        val conversations: List<com.agentx.domain.models.Conversation> = emptyList(),
        val messages: List<com.agentx.domain.models.Message> = emptyList()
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
            _storedMemories.value = memoryManager?.getAll() ?: emptyList()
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
                _storedMemories.value = memoryManager.getAll()
            }
            bundle.conversations.forEach { conversationRepository?.createConversation(it) }
            bundle.messages.forEach { conversationRepository?.sendMessage(it) }
            "Restored ${bundle.conversations.size} chats, ${bundle.messages.size} messages, $memCount memories."
        }
    }
}
