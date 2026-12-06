package com.agentx.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agentx.core.agent.execution.ExecutionQueue
import com.agentx.core.agent.execution.ExecutionState
import com.agentx.core.agent.orchestrator.ClinicalSupervisor
import com.agentx.core.inference.ContextBudget
import com.agentx.core.inference.ContextManager
import com.agentx.core.inference.GenerationEvent
import com.agentx.core.inference.InferenceEngine
import com.agentx.core.inference.InferenceRequest
import com.agentx.core.inference.ModelConfig
import com.agentx.core.inference.ModelLifecycleState
import com.agentx.core.inference.ModelStatus
import com.agentx.data.repository.AgentRepository
import com.agentx.data.repository.ConversationRepository
import com.agentx.data.repository.ModelRepository
import com.agentx.domain.models.Agent
import com.agentx.domain.models.AgentRole
import com.agentx.domain.models.Conversation
import com.agentx.domain.models.ExecutionStatus
import com.agentx.domain.models.GGUFModel
import com.agentx.domain.models.Message
import com.agentx.domain.models.MessageRole
import com.agentx.domain.models.MessageStatus
import com.agentx.core.inference.CloudModelConfig
import com.agentx.core.inference.CloudProvider
import com.agentx.core.inference.HybridInferenceEngine
import com.agentx.core.inference.InferenceMode
import com.agentx.core.multimodal.ImageUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import com.agentx.core.inference.model.ExtendedModelConfig
import java.util.UUID

data class LiveInferenceMetrics(
    val isLive: Boolean = false,
    val tokensGenerated: Int = 0,
    val tokensPerSecond: Float = 0f,
    val elapsedSeconds: Float = 0f,
    val memoryUsageMb: Long = 0L,
    val engineType: String = "Local GGUF",
    val phaseLabel: String = "Idle",
    val promptTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val prefillMs: Long = 0L,
    val kvCacheHitPercent: Int = 0,
    val engineBanner: String = ""
)

data class ChatUiState(
    val conversations: List<Conversation> = emptyList(),
    val currentConversation: Conversation? = null,
    val messages: List<Message> = emptyList(),
    val availableAgents: List<Agent> = emptyList(),
    val selectedAgent: Agent? = null,
    val inputText: String = "",
    val isStreaming: Boolean = false,
    val streamingAgentName: String? = null,
    val activeModel: GGUFModel? = null,
    val allModels: List<GGUFModel> = emptyList(),
    val modelStatus: ModelStatus = ModelStatus(ModelLifecycleState.NOT_LOADED),
    val activeExecutionState: ExecutionState? = null,
    val liveMetrics: LiveInferenceMetrics = LiveInferenceMetrics(),
    val attachedImagePath: String? = null,
    val attachedImageMimeType: String? = null,
    val attachedDocuments: List<Pair<String, String>> = emptyList(),
    val inferenceMode: InferenceMode = InferenceMode.LOCAL_ONLY,
    val cloudConfig: CloudModelConfig = CloudModelConfig(),
    val isMultimodalCapable: Boolean = false,
    val gatewayHealth: com.agentx.core.network.GatewayHeartbeatMonitor.GatewayHealthState? = null,
    val drawerSearchQuery: String = "",
    val showArchivedChats: Boolean = false,
    val selectedFolderFilter: String? = null,
    val availableFolders: List<String> = emptyList(),
    val isTemporaryChat: Boolean = false,
    val webSearchEnabled: Boolean = false,
    val autoToolsEnabled: Boolean = true
)

class ChatViewModel(
    private val conversationRepository: ConversationRepository,
    private val agentRepository: AgentRepository,
    private val modelRepository: ModelRepository,
    private val inferenceEngine: InferenceEngine,
    private val clinicalSupervisor: ClinicalSupervisor? = null,
    private val executionQueue: ExecutionQueue? = null,
    private val memoryManager: com.agentx.core.memory.DefaultLongTermMemoryManager? = null,
    private val gatewayHeartbeatMonitor: com.agentx.core.network.GatewayHeartbeatMonitor? = null,
    private val preferencesManager: com.agentx.data.local.SettingsPreferencesManager? = null,
    private val ragEngine: com.agentx.core.rag.RagEngine = com.agentx.core.rag.RagEngine(),
    private val mcpRegistry: com.agentx.core.agent.tools.mcp.McpServerRegistry? = null,
    private val coreToolRegistry: com.agentx.core.agent.tools.ToolRegistry? = null
) : ViewModel() {

    private val _currentConversationId = MutableStateFlow<String?>(null)
    private val _selectedAgentId = MutableStateFlow<String?>("agent_assistant")
    private val _inputText = MutableStateFlow("")
    private val _isStreaming = MutableStateFlow(false)
    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    private val _modelStatus = MutableStateFlow(inferenceEngine.getModelStatus())
    private val _liveMetrics = MutableStateFlow(LiveInferenceMetrics())
    private val _attachedImagePath = MutableStateFlow<String?>(null)
    private val _attachedImageMimeType = MutableStateFlow<String?>(null)
    private val _attachedDocuments = MutableStateFlow<List<Pair<String, String>>>(ragEngine.indexedDocuments)
    private val _inferenceMode = MutableStateFlow((inferenceEngine as? HybridInferenceEngine)?.inferenceMode ?: InferenceMode.LOCAL_ONLY)
    private val _cloudConfig = MutableStateFlow((inferenceEngine as? HybridInferenceEngine)?.cloudEngine?.config ?: CloudModelConfig())
    private val _drawerSearchQuery = MutableStateFlow("")
    private val _showArchivedChats = MutableStateFlow(false)
    private val _selectedFolderFilter = MutableStateFlow<String?>(null)
    private val _isTemporaryChat = MutableStateFlow(false)
    private val _webSearchEnabled = MutableStateFlow(false)
    private val _autoToolsEnabled = MutableStateFlow(true)
    private var generationJob: Job? = null
    private var messagesJob: Job? = null

    private data class DrawerMeta(
        val searchQuery: String,
        val showArchived: Boolean,
        val folderFilter: String?,
        val isTemporary: Boolean,
        val webSearch: Boolean,
        val autoTools: Boolean
    )

    private data class ConversationDrawerState(
        val conversations: List<Conversation>,
        val activeConv: Conversation?,
        val agents: List<Agent>,
        val activeAgent: Agent?,
        val meta: DrawerMeta,
        val availableFolders: List<String>
    )

    private val executionFlow: StateFlow<ExecutionState> =
        executionQueue?.state ?: MutableStateFlow(ExecutionState())

    private val drawerMetaFlow = combine(
        combine(_drawerSearchQuery, _showArchivedChats, _selectedFolderFilter) { q, arch, folder -> Triple(q, arch, folder) },
        combine(_isTemporaryChat, _webSearchEnabled, _autoToolsEnabled) { temp, web, tools -> Triple(temp, web, tools) }
    ) { (q, arch, folder), (temp, web, tools) ->
        DrawerMeta(q, arch, folder, temp, web, tools)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val filteredConversationsFlow = _drawerSearchQuery.flatMapLatest { query ->
        if (query.isBlank()) conversationRepository.getAllConversations()
        else conversationRepository.searchConversations(query.trim())
    }

    private val conversationFlow = combine(
        filteredConversationsFlow,
        _currentConversationId,
        agentRepository.getAllAgents(),
        _selectedAgentId,
        drawerMetaFlow
    ) { conversations, currentId, agents, selectedAgentId, meta ->
        val allFolders = conversations.mapNotNull { it.folderName?.takeIf(String::isNotBlank) }.distinct().sorted()
        val visibleConversations = conversations.filter { conv ->
            val archiveMatches = if (meta.showArchived) conv.isArchived else !conv.isArchived
            val folderMatches = meta.folderFilter == null || conv.folderName == meta.folderFilter
            archiveMatches && folderMatches
        }
        val activeConv = if (currentId != null) {
            if (meta.isTemporary && currentId.startsWith("temp_")) {
                Conversation(id = currentId, title = "Temporary Chat")
            } else {
                conversations.find { it.id == currentId } ?: Conversation(id = currentId, title = "New Chat")
            }
        } else null
        val activeAgent = agents.find { it.id == selectedAgentId } ?: agents.find { it.id == "agent_assistant" } ?: agents.firstOrNull()
        ConversationDrawerState(visibleConversations, activeConv, agents, activeAgent, meta, allFolders)
    }

    private val modelFlow = combine(
        modelRepository.getActiveModel(),
        modelRepository.getAllModels(),
        _modelStatus,
        ragEngine.indexedDocumentsFlow
    ) { active, all, status, docs ->
        Pair(Triple(active, all, status), docs)
    }

    private val inputFlow = combine(
        _messages,
        _inputText,
        _isStreaming,
        _liveMetrics,
        _attachedImagePath,
        _attachedImageMimeType
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        InputState(
            messages = args[0] as List<Message>,
            inputText = args[1] as String,
            isStreaming = args[2] as Boolean,
            metrics = args[3] as LiveInferenceMetrics,
            attachedImagePath = args[4] as? String,
            attachedImageMimeType = args[5] as? String
        )
    }

    private data class InputState(
        val messages: List<Message>,
        val inputText: String,
        val isStreaming: Boolean,
        val metrics: LiveInferenceMetrics,
        val attachedImagePath: String?,
        val attachedImageMimeType: String?
    )

    val uiState: StateFlow<ChatUiState> = combine(
        conversationFlow,
        modelFlow,
        inputFlow,
        executionFlow,
        _inferenceMode
    ) { convState, (modelTriple, attachedDocs), inputState, execState, infMode ->
        val (activeModel, allModels, modelStatus) = modelTriple
        val currentCloudConfig = _cloudConfig.value
        val isMultimodal = isMultimodalCapable(infMode, currentCloudConfig, activeModel)
        if (!isMultimodal && inputState.attachedImagePath != null) {
            _attachedImagePath.value = null
            _attachedImageMimeType.value = null
        }
        val safeMessages = if (convState.activeConv != null) {
            inputState.messages.filter { it.conversationId == convState.activeConv.id }
        } else {
            emptyList()
        }
        ChatUiState(
            conversations = convState.conversations,
            currentConversation = convState.activeConv,
            messages = safeMessages,
            availableAgents = convState.agents,
            selectedAgent = convState.activeAgent,
            inputText = inputState.inputText,
            isStreaming = inputState.isStreaming,
            streamingAgentName = if (inputState.isStreaming) "AgentX" else null,
            activeModel = activeModel,
            allModels = allModels,
            modelStatus = modelStatus,
            activeExecutionState = if (execState.status == ExecutionStatus.RUNNING) execState else null,
            liveMetrics = inputState.metrics,
            attachedImagePath = if (isMultimodal) inputState.attachedImagePath else null,
            attachedImageMimeType = if (isMultimodal) inputState.attachedImageMimeType else null,
            attachedDocuments = attachedDocs,
            inferenceMode = infMode,
            cloudConfig = currentCloudConfig,
            isMultimodalCapable = isMultimodal,
            gatewayHealth = gatewayHeartbeatMonitor?.healthState?.value,
            drawerSearchQuery = convState.meta.searchQuery,
            showArchivedChats = convState.meta.showArchived,
            selectedFolderFilter = convState.meta.folderFilter,
            availableFolders = convState.availableFolders,
            isTemporaryChat = convState.meta.isTemporary,
            webSearchEnabled = convState.meta.webSearch,
            autoToolsEnabled = convState.meta.autoTools
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState()
    )

    private fun isMultimodalCapable(
        inferenceMode: InferenceMode,
        cloudConfig: CloudModelConfig,
        activeModel: GGUFModel?
    ): Boolean {
        return when (inferenceMode) {
            InferenceMode.CLOUD_ONLY -> {
                if (cloudConfig.provider == CloudProvider.GEMINI) true
                else {
                    val m = cloudConfig.modelName.lowercase()
                    m.contains("vision") || m.contains("vl") || m.contains("llava") || m.contains("gemini") || m.contains("moondream") || m.contains("gpt-4")
                }
            }
            InferenceMode.HYBRID_AUTO -> {
                if (cloudConfig.provider == CloudProvider.GEMINI) true
                else {
                    val m = cloudConfig.modelName.lowercase()
                    val cloudVision = m.contains("vision") || m.contains("vl") || m.contains("llava") || m.contains("gemini") || m.contains("moondream")
                    cloudVision || isModelMultimodal(activeModel)
                }
            }
            InferenceMode.LOCAL_ONLY -> {
                isModelMultimodal(activeModel)
            }
        }
    }

    private fun isModelMultimodal(model: GGUFModel?): Boolean {
        if (model == null) return false
        val lowerName = model.name.lowercase()
        val lowerArch = model.architecture.lowercase()
        val lowerProfile = model.capabilityProfile.lowercase()
        return lowerName.contains("vision") || lowerName.contains("-vl") || lowerName.contains("llava") ||
               lowerName.contains("moondream") || lowerName.contains("minicpm-v") ||
               lowerArch.contains("clip") || lowerArch.contains("vision") ||
               lowerProfile.contains("multimodal") || lowerProfile.contains("vision")
    }

    init {
        // On cold start, do not auto-restore last conversation — user starts fresh
        // User can browse history via the drawer, or a new conversation is auto-created on first message
        viewModelScope.launch {
            conversationRepository.getAllConversations().collect { _ ->
                // Intentionally left blank: conversation is explicitly selected via selectConversation()
                // or auto-created in sendMessage()
            }
        }

        // Prune any legacy empty conversations (0 messages) so users have a clean, ghost-free session list
        viewModelScope.launch {
            try {
                val all = conversationRepository.getAllConversations().first()
                for (c in all) {
                    val msgs = conversationRepository.getMessagesForConversation(c.id).first()
                    if (msgs.isEmpty()) {
                        conversationRepository.deleteConversation(c.id)
                    }
                }
            } catch (_: Exception) {}
        }

        viewModelScope.launch {
            _currentConversationId.collect { convId ->
                messagesJob?.cancel()
                if (convId != null) {
                    messagesJob = viewModelScope.launch {
                        conversationRepository.getMessagesForConversation(convId).collect { msgList ->
                            val forThisConv = msgList.filter { it.conversationId == convId }
                            if (forThisConv.isNotEmpty() || _messages.value.none { it.conversationId == convId }) {
                                _messages.value = forThisConv
                            }
                        }
                    }
                } else {
                    _messages.value = emptyList()
                }
            }
        }

        // Keep model status synced without eagerly preloading multi-GB GGUF weights on cold start
        viewModelScope.launch {
            modelRepository.getActiveModel().collect {
                _modelStatus.value = inferenceEngine.getModelStatus()
            }
        }
    }

    fun loadActiveModelIntoRam() {
        viewModelScope.launch {
            val activeModel = modelRepository.getActiveModel().first() ?: return@launch
            ensureModelLoaded(activeModel)
            _modelStatus.value = inferenceEngine.getModelStatus()
        }
    }

    fun unloadActiveModelFromRam() {
        viewModelScope.launch {
            try {
                inferenceEngine.unloadModel()
                _modelStatus.value = inferenceEngine.getModelStatus()
            } catch (_: Exception) {}
        }
    }

    fun onInputTextChanged(text: String) {
        _inputText.value = text
    }

    fun onAgentSelected(agent: Agent) {
        _selectedAgentId.value = agent.id
    }

    fun selectConversation(conversationId: String) {
        if (_currentConversationId.value == conversationId) return
        stopGeneration()
        messagesJob?.cancel()
        _messages.value = emptyList()
        _currentConversationId.value = conversationId
        _inputText.value = ""
        _attachedImagePath.value = null
        _attachedImageMimeType.value = null
        _liveMetrics.value = LiveInferenceMetrics()
    }

    fun startNewConversation() {
        stopGeneration()
        messagesJob?.cancel()
        _currentConversationId.value = null
        _messages.value = emptyList()
        _inputText.value = ""
        _attachedImagePath.value = null
        _attachedImageMimeType.value = null
        _liveMetrics.value = LiveInferenceMetrics()
    }

    fun createNewConversation(title: String = "New Chat") {
        if (title == "New Chat" || title == "New Conversation") {
            // UI trigger: resets chat view without inserting empty DB ghost row
            startNewConversation()
        } else {
            // Explicit named conversation creation
            viewModelScope.launch {
                val newId = UUID.randomUUID().toString()
                val newConv = Conversation(
                    id = newId,
                    title = title,
                    activeAgentId = _selectedAgentId.value
                )
                conversationRepository.createConversation(newConv)
                _currentConversationId.value = newId
            }
        }
    }

    fun renameConversation(conversationId: String, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            val current = conversationRepository.getConversationById(conversationId)
            if (current != null) {
                conversationRepository.updateConversation(current.copy(title = newTitle.trim()))
            }
        }
    }

    fun deleteConversation(conversationId: String) {
        viewModelScope.launch {
            conversationRepository.deleteConversation(conversationId)
            if (_currentConversationId.value == conversationId) {
                startNewConversation()
            }
        }
    }

    fun clearCurrentConversation() {
        val convId = _currentConversationId.value ?: return
        viewModelScope.launch {
            stopGeneration()
            conversationRepository.clearMessagesForConversation(convId)
            _messages.value = emptyList()
        }
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            conversationRepository.deleteMessage(messageId)
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        _isStreaming.value = false
        viewModelScope.launch {
            try {
                inferenceEngine.stopGeneration()
                _modelStatus.value = inferenceEngine.getModelStatus()
            } catch (_: Exception) {}
        }
    }

    fun switchActiveModel(modelId: String) {
        viewModelScope.launch {
            modelRepository.setActiveModel(modelId)
            val model = modelRepository.getModelById(modelId)
            if (model != null && model.filePath.isNotEmpty()) {
                ensureModelLoaded(model)
            }
            _modelStatus.value = inferenceEngine.getModelStatus()
        }
    }

    private suspend fun ensureModelLoaded(model: GGUFModel) {
        val currentStatus = inferenceEngine.getModelStatus()
        if ((currentStatus.state == ModelLifecycleState.LOADED ||
             currentStatus.state == ModelLifecycleState.GENERATING ||
             currentStatus.state == ModelLifecycleState.LOADING) &&
            currentStatus.activeModelId == model.id) {
            return
        }
        try {
            val prefsCtx = preferencesManager?.loadContextLength() ?: model.contextLength
            val prefsThreads = preferencesManager?.loadThreads() ?: model.threads
            val prefsGpuLayers = preferencesManager?.effectiveGpuLayers() ?: -1
            inferenceEngine.loadModel(
                ModelConfig(
                    modelId = model.id,
                    modelPath = model.filePath,
                    contextLength = prefsCtx.coerceIn(512, 8192),
                    threads = prefsThreads.coerceIn(1, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)),
                    gpuLayers = prefsGpuLayers,
                    temperature = model.temperature,
                    topP = model.topP,
                    flashAttention = preferencesManager?.loadFlashAttention() ?: true,
                    kvQuantQ8 = preferencesManager?.loadKvQuantQ8() ?: true
                )
            )
            _modelStatus.value = inferenceEngine.getModelStatus()
        } catch (_: Exception) {
            _modelStatus.value = inferenceEngine.getModelStatus()
        }
    }

    fun sendPrompt(prompt: String) {
        _inputText.value = prompt
        sendMessage()
    }

    fun attachDocument(context: android.content.Context, uri: android.net.Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = com.agentx.core.rag.RagDocumentIngestionHelper.ingestUri(
                context = context,
                uri = uri,
                ragEngine = ragEngine,
                embedder = { chunk -> inferenceEngine.computeEmbedding(chunk) }
            )
            if (res.isSuccess) {
                val docs = ragEngine.indexedDocuments
                _attachedDocuments.value = docs
                com.agentx.core.context.MemoryAndMcpCoordinator.syncRagCapabilityToMemory(
                    memoryManager = memoryManager,
                    ragDocNames = docs.map { it.second }
                )
            }
        }
    }

    fun removeAttachedDocument(documentId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            ragEngine.removeDocument(documentId)
            val docs = ragEngine.indexedDocuments
            _attachedDocuments.value = docs
            com.agentx.core.context.MemoryAndMcpCoordinator.syncRagCapabilityToMemory(
                memoryManager = memoryManager,
                ragDocNames = docs.map { it.second }
            )
        }
    }

    fun editMessageInComposer(content: String) {
        _inputText.value = content
    }

    fun exportConversationMarkdown(): String {
        val conv = uiState.value.currentConversation
        val msgs = uiState.value.messages
        if (msgs.isEmpty()) return ""
        return buildString {
            appendLine("# ${conv?.title ?: "AgentX Conversation"}")
            appendLine()
            for (m in msgs) {
                val roleLabel = if (m.role == MessageRole.USER) "**User**" else "**${m.senderName}**"
                appendLine("$roleLabel:")
                appendLine(m.content.trim())
                appendLine()
            }
        }.trim()
    }

    fun runDeterministicTool(toolId: String, argumentsJson: String) {
        val label = when (toolId) {
            "tool_math_calc" -> "Calculator"
            "tool_unit_convert", "unit_convert" -> "Unit Converter"
            "tool_json_validator" -> "JSON Validator"
            "tool_datetime" -> "Date & Time"
            "tool_free_storage" -> "Device Storage"
            "tool_memory_status" -> "RAM Status"
            "tool_device_status", "device_diagnostics" -> "Device Telemetry"
            "tool_text_summarizer" -> "Text Summarizer"
            "save_memory" -> "Save Memory"
            "recall_memory" -> "Recall Memory"
            "rag_search" -> "RAG Knowledge Search"
            else -> toolId
        }
        viewModelScope.launch {
            val convId = ensureActiveConversationId("Tool: $label")
            val executor = com.agentx.agent.tools.AutonomousToolExecutor()
            val resultPair: Pair<String, Boolean> = when (toolId) {
                "save_memory", "recall_memory", "rag_search", "unit_convert", "device_diagnostics" -> {
                    val out = com.agentx.core.context.MemoryAndMcpCoordinator.executeDynamicOrFallbackTool(
                        toolRegistry = coreToolRegistry,
                        toolId = toolId,
                        argumentsJson = argumentsJson,
                        fallbackExecutor = { id, args -> executor.execute(id, args).output }
                    )
                    out to !out.startsWith("Tool '")
                }
                else -> {
                    val res = executor.execute(toolId, argumentsJson)
                    res.output to res.isSuccess
                }
            }
            val userMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.USER,
                senderName = "User",
                content = "/${toolId.removePrefix("tool_")} $argumentsJson".trim(),
                status = MessageStatus.COMPLETED
            )
            val assistantMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                senderName = "AgentX • $label",
                content = resultPair.first,
                status = if (resultPair.second) MessageStatus.COMPLETED else MessageStatus.ERROR
            )
            persistMessageIfDurable(userMsg)
            persistMessageIfDurable(assistantMsg)
            _messages.value = _messages.value.filter { it.conversationId == convId } + userMsg + assistantMsg
        }
    }

    fun executeBuiltInAction(
        type: com.agentx.core.agent.actions.AgentActionType,
        title: String,
        payload: Map<String, String> = emptyMap()
    ) {
        viewModelScope.launch {
            val convId = ensureActiveConversationId("Action: $title")
            val outcome = com.agentx.core.agent.actions.AgentRuntimeHost.dispatchAction(
                com.agentx.core.agent.actions.AgentActionRequest(
                    type = type,
                    title = title,
                    payload = payload
                )
            )
            val userMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.USER,
                senderName = "User",
                content = title,
                status = MessageStatus.COMPLETED
            )
            val assistantMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                senderName = "AgentX • Agent Action",
                content = outcome.summaryMarkdown,
                status = if (outcome.isSuccess) MessageStatus.COMPLETED else MessageStatus.ERROR
            )
            persistMessageIfDurable(userMsg)
            persistMessageIfDurable(assistantMsg)
            _messages.value = _messages.value.filter { it.conversationId == convId } + userMsg + assistantMsg
        }
    }

    private suspend fun ensureActiveConversationId(defaultTitle: String): String {
        var convId = _currentConversationId.value
        if (convId == null) {
            convId = UUID.randomUUID().toString()
            val cleanTitle = if (defaultTitle.length > 35) defaultTitle.take(32) + "..." else defaultTitle
            conversationRepository.createConversation(
                Conversation(
                    id = convId,
                    title = cleanTitle.replace("\n", " ").trim(),
                    activeAgentId = uiState.value.selectedAgent?.id
                )
            )
            _currentConversationId.value = convId
        }
        return convId
    }

    private suspend fun tryHandleSlashCommand(promptText: String): String? {
        if (!promptText.startsWith("/")) return null
        val trimmed = promptText.trim()
        val cmd = trimmed.substringBefore(" ").lowercase()
        val arg = trimmed.substringAfter(" ", "").trim()
        val executor = com.agentx.agent.tools.AutonomousToolExecutor()
        return when (cmd) {
            "/help" -> com.agentx.core.agent.orchestrator.NaturalLanguageAgentRouter.buildHelpCatalog(isMedicalApp = false)
            "/calc" -> {
                if (arg.isBlank()) "Usage: `/calc 15 * (4 + 6) / 2`"
                else com.agentx.agent.tools.MathEvaluator.evaluate(arg)
            }
            "/json" -> {
                if (arg.isBlank()) "Usage: `/json {\"key\":\"value\"}`"
                else com.agentx.agent.tools.JsonValidator.validate(arg)
            }
            "/time" -> executor.execute("tool_datetime", "{}").output
            "/storage" -> executor.execute("tool_free_storage", "{}").output
            "/ram" -> executor.execute("tool_memory_status", "{}").output
            "/summary" -> {
                if (arg.isBlank()) "Usage: `/summary <paragraph text>`"
                else com.agentx.agent.tools.TextSummarizer.summarize(arg)
            }
            else -> null
        }
    }

    fun attachImage(path: String, mimeType: String = "image/jpeg") {
        if (!uiState.value.isMultimodalCapable) return
        _attachedImagePath.value = path
        _attachedImageMimeType.value = mimeType
    }

    fun removeAttachment() {
        _attachedImagePath.value = null
        _attachedImageMimeType.value = null
    }

    fun setDrawerSearchQuery(query: String) {
        _drawerSearchQuery.value = query
    }

    fun toggleShowArchivedChats() {
        _showArchivedChats.value = !_showArchivedChats.value
    }

    fun setFolderFilter(folder: String?) {
        _selectedFolderFilter.value = folder
    }

    fun toggleWebSearch() {
        val next = !_webSearchEnabled.value
        _webSearchEnabled.value = next
        val hybrid = inferenceEngine as? HybridInferenceEngine
        if (hybrid != null) {
            val updated = hybrid.cloudEngine.config.copy(enableGoogleSearchGrounding = next)
            hybrid.cloudEngine.config = updated
            _cloudConfig.value = updated
        }
    }

    fun toggleAutoTools() {
        _autoToolsEnabled.value = !_autoToolsEnabled.value
    }

    fun toggleTemporaryChat() {
        val next = !_isTemporaryChat.value
        _isTemporaryChat.value = next
        if (next) {
            stopGeneration()
            messagesJob?.cancel()
            _currentConversationId.value = null
            _messages.value = emptyList()
        }
    }

    fun togglePinConversation(id: String, pinned: Boolean) {
        viewModelScope.launch { conversationRepository.setPinned(id, pinned) }
    }

    fun toggleArchiveConversation(id: String, archived: Boolean) {
        viewModelScope.launch { conversationRepository.setArchived(id, archived) }
    }

    fun setConversationFolder(id: String, folderName: String?) {
        viewModelScope.launch {
            conversationRepository.setFolder(id, folderName?.trim()?.takeIf { it.isNotEmpty() })
        }
    }

    private suspend fun persistConversationIfDurable(conv: Conversation) {
        if (!_isTemporaryChat.value) conversationRepository.createConversation(conv)
    }

    private suspend fun persistMessageIfDurable(msg: Message) {
        if (!_isTemporaryChat.value) conversationRepository.sendMessage(msg)
    }

    private suspend fun updateMessageIfDurable(msg: Message) {
        if (!_isTemporaryChat.value) conversationRepository.updateMessage(msg)
    }

    private suspend fun deleteMessageIfDurable(id: String) {
        if (!_isTemporaryChat.value) conversationRepository.deleteMessage(id)
    }

    fun setInferenceMode(mode: InferenceMode) {
        _inferenceMode.value = mode
        (inferenceEngine as? HybridInferenceEngine)?.inferenceMode = mode
        viewModelScope.launch(Dispatchers.IO) {
            mcpRegistry?.reconcilePolicyAndMemory()
            if (mode != InferenceMode.LOCAL_ONLY) {
                val cfg = _cloudConfig.value
                if (cfg.customBaseUrl.isNotBlank() && cfg.customBaseUrl != "http://192.168.1.100:8080/v1") {
                    com.agentx.core.context.MemoryAndMcpCoordinator.connectOrUpgradeServeHubMcp(
                        mcpRegistry = mcpRegistry,
                        gatewayBaseUrl = cfg.customBaseUrl,
                        apiKey = cfg.gatewayApiKey
                    )
                }
            }
        }
    }

    fun updateCloudConfig(config: CloudModelConfig) {
        _cloudConfig.value = config
        (inferenceEngine as? HybridInferenceEngine)?.cloudEngine?.config = config
        viewModelScope.launch(Dispatchers.IO) {
            if (config.provider == CloudProvider.CUSTOM_GATEWAY &&
                config.customBaseUrl.isNotBlank() &&
                config.customBaseUrl != "http://192.168.1.100:8080/v1"
            ) {
                com.agentx.core.context.MemoryAndMcpCoordinator.connectOrUpgradeServeHubMcp(
                    mcpRegistry = mcpRegistry,
                    gatewayBaseUrl = config.customBaseUrl,
                    apiKey = config.gatewayApiKey
                )
            }
        }
    }

    fun sendMessage() {
        val text = _inputText.value.trim()
        val attachmentPath = _attachedImagePath.value
        val attachmentMime = _attachedImageMimeType.value

        if (text.isEmpty() && attachmentPath == null) return
        if (_isStreaming.value) {
            stopGeneration()
        }

        _attachedImagePath.value = null
        _attachedImageMimeType.value = null

        val promptText = if (text.isBlank() && !attachmentPath.isNullOrBlank()) {
            "Analyze and describe this image in detail."
        } else {
            text
        }

        val state = uiState.value
        val agent = state.selectedAgent
        val agentName = agent?.name ?: "AgentX"

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val isNewConv = (_currentConversationId.value == null)
            var convId = _currentConversationId.value
            if (convId == null) {
                val isTemp = _isTemporaryChat.value
                convId = if (isTemp) "temp_${UUID.randomUUID()}" else UUID.randomUUID().toString()
                val convTitle = if (promptText.length > 35) promptText.take(32) + "..." else promptText
                persistConversationIfDurable(
                    Conversation(
                        id = convId,
                        title = convTitle.replace("\n", " ").trim(),
                        activeAgentId = agent?.id
                    )
                )
                _currentConversationId.value = convId
            }

            // Clean up any stale incomplete streaming messages
            if (!_isTemporaryChat.value) {
                val dirtyMessages = conversationRepository.getMessagesForConversation(convId).first()
                    .filter { it.status == MessageStatus.STREAMING }
                for (dirty in dirtyMessages) {
                    if (dirty.content.isBlank()) {
                        conversationRepository.deleteMessage(dirty.id)
                    } else {
                        conversationRepository.updateMessage(dirty.copy(status = MessageStatus.COMPLETED))
                    }
                }
            }

            val userMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.USER,
                senderName = "User",
                content = promptText,
                status = MessageStatus.COMPLETED,
                attachmentUri = attachmentPath,
                attachmentMimeType = attachmentMime
            )
            persistMessageIfDurable(userMsg)
            _messages.value = if (isNewConv) {
                listOf(userMsg)
            } else {
                _messages.value.filter {
                    it.conversationId == convId && (it.status != MessageStatus.STREAMING || it.content.isNotBlank())
                } + userMsg
            }
            _inputText.value = ""

            val slashResult = if (attachmentPath == null) tryHandleSlashCommand(promptText) else null
            if (slashResult != null) {
                val instantMsg = Message(
                    id = UUID.randomUUID().toString(),
                    conversationId = convId,
                    role = MessageRole.ASSISTANT,
                    senderName = "AgentX • Instant Tool",
                    content = slashResult,
                    status = MessageStatus.COMPLETED
                )
                persistMessageIfDurable(instantMsg)
                _messages.value = _messages.value.filter { it.conversationId == convId } + instantMsg
                return@launch
            }

            val routedAction = if (attachmentPath == null) {
                com.agentx.core.agent.orchestrator.NaturalLanguageAgentRouter.tryRoute(
                    rawPrompt = promptText,
                    memoryManager = memoryManager,
                    ragEngine = ragEngine,
                    isMedicalApp = false
                )
            } else null
            if (routedAction != null) {
                val actionMsg = Message(
                    id = UUID.randomUUID().toString(),
                    conversationId = convId,
                    role = MessageRole.ASSISTANT,
                    senderName = routedAction.senderTitle,
                    content = routedAction.markdownContent,
                    status = MessageStatus.COMPLETED
                )
                persistMessageIfDurable(actionMsg)
                _messages.value = _messages.value.filter { it.conversationId == convId } + actionMsg
                if (!_isTemporaryChat.value) {
                    viewModelScope.launch(Dispatchers.IO) {
                        runCatching {
                            memoryManager?.captureInstantResult(
                                conversationId = convId,
                                userPrompt = promptText,
                                assistantResponse = actionMsg.content,
                                toolSummary = routedAction.executedToolId
                            )
                        }
                    }
                }
                return@launch
            }

            if (agent != null && agent.role == AgentRole.SUPERVISOR && clinicalSupervisor != null) {
                executeMultiAgentSupervisor(
                    convId = convId,
                    userPrompt = promptText,
                    agentName = agentName
                )
            } else {
                executeInference(
                    convId = convId,
                    userPrompt = promptText,
                    agent = agent,
                    agentName = agentName,
                    attachmentPath = attachmentPath,
                    attachmentMime = attachmentMime,
                    excludeUserMsgId = userMsg.id
                )
            }
        }
    }

    fun regenerateResponse(assistantMessageId: String) {
        if (_isStreaming.value) return
        val currentMessages = _messages.value
        val targetIndex = currentMessages.indexOfFirst { it.id == assistantMessageId }
        if (targetIndex == -1) return

        // Find the preceding user query and attachment
        val userMsg = currentMessages.take(targetIndex).lastOrNull { it.role == MessageRole.USER }
        val userQuery = userMsg?.content ?: return
        val attachmentPath = userMsg.attachmentUri
        val attachmentMime = userMsg.attachmentMimeType

        val convId = _currentConversationId.value ?: return
        val agent = uiState.value.selectedAgent
        val agentName = agent?.name ?: "AgentX"

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            // Delete the old assistant response
            conversationRepository.deleteMessage(assistantMessageId)

            if (agent != null && agent.role == AgentRole.SUPERVISOR && clinicalSupervisor != null) {
                executeMultiAgentSupervisor(
                    convId = convId,
                    userPrompt = userQuery,
                    agentName = agentName
                )
            } else {
                executeInference(
                    convId = convId,
                    userPrompt = userQuery,
                    agent = agent,
                    agentName = agentName,
                    attachmentPath = attachmentPath,
                    attachmentMime = attachmentMime
                )
            }
        }
    }

    private suspend fun executeMultiAgentSupervisor(
        convId: String,
        userPrompt: String,
        agentName: String
    ) {
        val assistantMsgId = UUID.randomUUID().toString()
        var assistantMsg = Message(
            id = assistantMsgId,
            conversationId = convId,
            role = MessageRole.ASSISTANT,
            senderName = agentName,
            content = "Thinking...",
            agentId = "agent_supervisor",
            status = MessageStatus.STREAMING
        )
        persistMessageIfDurable(assistantMsg)
        _messages.value = _messages.value.filter { it.conversationId == convId } + assistantMsg
        _isStreaming.value = true

        try {
            val coordResult = clinicalSupervisor?.coordinate(
                userGoal = userPrompt,
                conversationId = convId
            )

            if (coordResult != null && coordResult.output.isNotBlank() && coordResult.output != "[No output generated]") {
                assistantMsg = assistantMsg.copy(
                    content = coordResult.output,
                    tokenCount = coordResult.tokenUsage,
                    status = MessageStatus.COMPLETED
                )
                updateMessageIfDurable(assistantMsg)
                _isStreaming.value = false
                _modelStatus.value = inferenceEngine.getModelStatus()
            } else {
                streamInferenceIntoMessage(convId, userPrompt, null, assistantMsg)
            }
        } catch (_: Throwable) {
            try {
                streamInferenceIntoMessage(convId, userPrompt, null, assistantMsg)
            } catch (t2: Throwable) {
                assistantMsg = assistantMsg.copy(
                    content = "Unable to process request: ${t2.message ?: "Unknown error"}.",
                    status = MessageStatus.ERROR
                )
                updateMessageIfDurable(assistantMsg)
                _isStreaming.value = false
                _modelStatus.value = inferenceEngine.getModelStatus()
            }
        }
    }

    private suspend fun executeInference(
        convId: String,
        userPrompt: String,
        agent: Agent?,
        agentName: String,
        attachmentPath: String? = null,
        attachmentMime: String? = null,
        excludeUserMsgId: String? = null
    ) {
        val assistantMsgId = UUID.randomUUID().toString()
        val assistantMsg = Message(
            id = assistantMsgId,
            conversationId = convId,
            role = MessageRole.ASSISTANT,
            senderName = agentName,
            content = "",
            agentId = agent?.id,
            status = MessageStatus.STREAMING
        )
        persistMessageIfDurable(assistantMsg)
        _messages.value = _messages.value.filter { it.conversationId == convId } + assistantMsg
        _isStreaming.value = true

        val hybrid = inferenceEngine as? HybridInferenceEngine
        when (hybrid?.inferenceMode ?: InferenceMode.LOCAL_ONLY) {
            InferenceMode.CLOUD_ONLY -> hybrid?.onBeforeLocalFallback = null
            InferenceMode.HYBRID_AUTO -> {
                if (hybrid?.hasCloudConfiguration() == true) {
                    hybrid.onBeforeLocalFallback = { ensureActiveLocalModelReady() }
                } else {
                    hybrid?.onBeforeLocalFallback = null
                    ensureActiveLocalModelReady()
                }
            }
            InferenceMode.LOCAL_ONLY -> {
                hybrid?.onBeforeLocalFallback = null
                ensureActiveLocalModelReady()
            }
        }

        streamInferenceIntoMessage(convId, userPrompt, agent, assistantMsg, attachmentPath, attachmentMime, excludeUserMsgId)
    }

    private suspend fun ensureActiveLocalModelReady() {
        try {
            var activeModel = modelRepository.getActiveModel().first()
            if (activeModel == null || !java.io.File(activeModel.filePath).exists()) {
                val candidate = modelRepository.getAllModels().first().firstOrNull { java.io.File(it.filePath).exists() }
                if (candidate != null) {
                    modelRepository.setActiveModel(candidate.id)
                    activeModel = candidate
                } else {
                    val scanDirs = listOf(
                        java.io.File("/data/user/0/com.agentx/files/models"),
                        java.io.File("/sdcard/Download"),
                        java.io.File(android.os.Environment.getExternalStorageDirectory(), "Download"),
                        java.io.File("/sdcard/Android/data/com.agentx/files/models")
                    )
                    for (dir in scanDirs) {
                        val found = dir.listFiles()?.firstOrNull { it.isFile && it.name.endsWith(".gguf", true) }
                        if (found != null && found.exists()) {
                            val autoModel = GGUFModel(
                                id = "storage_" + found.nameWithoutExtension.replace("[^a-zA-Z0-9._-]".toRegex(), "_"),
                                name = found.nameWithoutExtension,
                                filePath = found.absolutePath,
                                uriString = android.net.Uri.fromFile(found).toString(),
                                sizeBytes = found.length(),
                                architecture = "Llama",
                                contextLength = 2048,
                                tensorCount = 0,
                                format = "GGUF v3",
                                quantization = "Q5_K_M",
                                capabilityProfile = "general-assistant",
                                isStaged = true,
                                isActive = true
                            )
                            modelRepository.addModel(autoModel)
                            modelRepository.setActiveModel(autoModel.id)
                            activeModel = autoModel
                            break
                        }
                    }
                }
            }
            if (activeModel != null && activeModel.filePath.isNotEmpty() && java.io.File(activeModel.filePath).exists()) {
                ensureModelLoaded(activeModel)
            }
        } catch (_: Throwable) { }
    }

    private suspend fun streamInferenceIntoMessage(
        convId: String,
        userPrompt: String,
        agent: Agent?,
        initialMsg: Message,
        attachmentPath: String? = null,
        attachmentMime: String? = null,
        excludeUserMsgId: String? = null
    ) {
        var assistantMsg = initialMsg

        // Context Attention & Memory Management: Multi-layer attention allocation
        val historyMessages = conversationRepository.getMessagesForConversation(convId).first()
            .filter { it.id != assistantMsg.id && (excludeUserMsgId == null || it.id != excludeUserMsgId) && it.status == MessageStatus.COMPLETED && it.content.isNotBlank() }

        val activeModelConfig = modelRepository.getActiveModel().first()
        val extendedConfig = ExtendedModelConfig.parse(activeModelConfig?.capabilityProfile)
        val maxContext = (activeModelConfig?.contextLength ?: 4096).coerceIn(512, 8192)
        val effectiveSystemPrompt = extendedConfig.systemPrompt ?: agent?.systemPrompt
        val maxOutputTokens = extendedConfig.maxTokens.takeIf { it > 0 } ?: (agent?.maxTokens ?: 2048)

        val contextMessages = historyMessages.map { msg ->
            com.agentx.core.context.ContextMessage(
                id = msg.id,
                role = if (msg.role == MessageRole.USER) "user" else "assistant",
                senderName = msg.senderName,
                content = msg.content
            )
        }

        val currentInfMode = (inferenceEngine as? HybridInferenceEngine)?.inferenceMode ?: _inferenceMode.value
        try {
            com.agentx.core.context.MemoryAndMcpCoordinator.syncSessionCapabilities(
                memoryManager = memoryManager,
                ragDocNames = ragEngine.indexedDocuments.map { it.second },
                inferenceModeLabel = currentInfMode.name,
                isLocalOnlyMode = currentInfMode == InferenceMode.LOCAL_ONLY,
                webCapabilityEnabled = _webSearchEnabled.value,
                extraActiveCapabilities = buildList {
                    if (_autoToolsEnabled.value) add("Autonomous ReAct + MCP Tool Execution enabled")
                    agent?.name?.let { add("Active Persona: $it") }
                }
            )
        } catch (_: Exception) {}

        val threeTierMemories = try {
            memoryManager?.queryThreeTierContext(
                query = userPrompt,
                conversationId = convId,
                instantLimit = 4,
                recentLimit = 6,
                remoteLimit = 3
            ) ?: com.agentx.core.memory.ThreeTierMemorySnapshot()
        } catch (_: Exception) {
            com.agentx.core.memory.ThreeTierMemorySnapshot()
        }

        val ragCitations = try {
            if (ragEngine.indexedDocuments.isNotEmpty()) {
                ragEngine.retrieveRelevant(
                    query = userPrompt,
                    topK = 3,
                    embedder = { q -> inferenceEngine.computeEmbedding(q) }
                )
            } else {
                emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
        val ragContextBlock = if (ragCitations.isNotEmpty()) {
            ragEngine.formatCitationsForPrompt(ragCitations)
        } else ""

        val webSearchBlock = if (_webSearchEnabled.value) {
            _liveMetrics.value = _liveMetrics.value.copy(isLive = true, phaseLabel = "Searching web...")
            val citations = com.agentx.core.agent.tools.web.WebSearchTool.search(userPrompt, maxResults = 4)
                .getOrDefault(emptyList())
            if (citations.isNotEmpty()) {
                "Live Web Search Results:\n" + com.agentx.core.agent.tools.web.WebSearchTool.formatCitationsMarkdown(citations)
            } else ""
        } else ""

        val effectiveUserTurnPrompt = listOf(ragContextBlock, webSearchBlock, userPrompt)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        val optimizedContext = com.agentx.core.context.ContextAttentionManager.buildOptimizedPrompt(
            systemPrompt = null, // System instructions are passed via InferenceRequest.systemPrompt to avoid duplicate tokens
            history = contextMessages,
            currentPrompt = effectiveUserTurnPrompt,
            budget = com.agentx.core.context.AttentionBudget(
                maxContextTokens = maxContext,
                maxOutputTokens = maxOutputTokens,
                safetyMarginTokens = 48
            ),
            threeTierSnapshot = threeTierMemories
        )
        val contextualPrompt = optimizedContext.fullPrompt

        // Multimodal Image Base64 Encoding
        var imageBase64: String? = null
        if (!attachmentPath.isNullOrBlank()) {
            try {
                val (maxDim, jpegQuality) = when (preferencesManager?.loadMultimodalQuality()) {
                    "HIGH" -> 1024 to 90
                    "FAST", "LOW" -> 256 to 70
                    else -> 512 to 80
                }
                val bitmap = ImageUtils.decodeSampledBitmap(attachmentPath, maxDim, maxDim)
                if (bitmap != null) {
                    imageBase64 = ImageUtils.encodeToBase64(bitmap, quality = jpegQuality)
                }
            } catch (_: Throwable) { }
        }

        val buffer = StringBuilder()
        var repetitionGuard = com.agentx.core.inference.util.StreamingRepetitionGuard()
        val startTime = System.currentTimeMillis()
        var tokenCount = 0
        var lastDbUpdateTime = System.currentTimeMillis()
        var lastUiUpdateTime = System.currentTimeMillis()
        var lastFinishedEvent: GenerationEvent.Finished? = null
        var lastErrorEvent: GenerationEvent.Error? = null

        val currentStatus = inferenceEngine.getModelStatus()
        _liveMetrics.value = LiveInferenceMetrics(
            isLive = true,
            tokensGenerated = 0,
            tokensPerSecond = 0f,
            elapsedSeconds = 0f,
            memoryUsageMb = currentStatus.memoryUsageBytes / (1024 * 1024),
            phaseLabel = if (_autoToolsEnabled.value) "Agent planning..." else "Evaluating prompt...",
            engineBanner = currentStatus.engineBanner
        )

        val stopSeqs = (extendedConfig.stopSequences + listOf(
            "<|im_end|>", "<|endoftext|>", "<end_of_turn>", "<|eot_id|>", "<|end|>", "</s>",
            "\nUser:", "\nAssistant:"
        )).distinct()

        suspend fun runStreamingStep(
            stepPrompt: String,
            stepSystem: String?,
            maxStepTokens: Int,
            onRawToken: suspend (String) -> Unit
        ): String {
            val stepRawBuffer = StringBuilder()
            inferenceEngine.generate(
                InferenceRequest(
                    prompt = extendedConfig.formatPrompt(stepPrompt),
                    systemPrompt = stepSystem,
                    maxTokens = maxStepTokens,
                    temperature = activeModelConfig?.temperature ?: agent?.temperature ?: 0.7f,
                    topP = activeModelConfig?.topP ?: agent?.topP ?: 0.9f,
                    topK = extendedConfig.topK,
                    minP = preferencesManager?.loadMinP() ?: 0.05f,
                    repeatPenalty = extendedConfig.repetitionPenalty.coerceAtLeast(1.12f),
                    seed = extendedConfig.seed,
                    stopSequences = stopSeqs,
                    imageBase64 = imageBase64,
                    imageMimeType = attachmentMime ?: "image/jpeg",
                    grammar = extendedConfig.toGrammar()
                )
            ).collect { event ->
                when (event) {
                    is GenerationEvent.Token -> {
                        stepRawBuffer.append(event.text)
                        onRawToken(event.text)
                    }
                    is GenerationEvent.Finished -> lastFinishedEvent = event
                    is GenerationEvent.Error -> lastErrorEvent = event
                }
            }
            return stepRawBuffer.toString()
        }

        suspend fun emitVisibleChunk(chunk: String) {
            if (chunk.isEmpty() || repetitionGuard.loopDetected) return
            val shouldContinue = repetitionGuard.append(chunk)
            if (shouldContinue) {
                buffer.append(chunk)
            } else {
                buffer.clear()
                buffer.append(repetitionGuard.cleanText())
                runCatching { inferenceEngine.stopGeneration() }
                return
            }
            tokenCount++
            val now = System.currentTimeMillis()
            if (now - lastUiUpdateTime >= 40L || tokenCount <= 3) {
                lastUiUpdateTime = now
                val elapsedMs = (now - startTime).coerceAtLeast(1)
                val tps = (tokenCount * 1000f) / elapsedMs
                val liveStatus = inferenceEngine.getModelStatus()
                _liveMetrics.value = LiveInferenceMetrics(
                    isLive = true,
                    tokensGenerated = tokenCount,
                    tokensPerSecond = tps,
                    elapsedSeconds = elapsedMs / 1000f,
                    memoryUsageMb = liveStatus.memoryUsageBytes / (1024 * 1024),
                    phaseLabel = "Streaming",
                    engineBanner = liveStatus.engineBanner
                )
                assistantMsg = assistantMsg.copy(
                    content = buffer.toString(),
                    tokenCount = tokenCount,
                    status = MessageStatus.STREAMING
                )
                if (_currentConversationId.value == convId) {
                    _messages.value = _messages.value.map {
                        if (it.id == assistantMsg.id) assistantMsg else it
                    }
                }
            }
            if (now - lastDbUpdateTime >= 400L || tokenCount % 20 == 0) {
                lastDbUpdateTime = now
                updateMessageIfDurable(assistantMsg)
            }
        }

        try {
            var usedToolSteps: List<com.agentx.core.agent.orchestrator.ReActStep> = emptyList()
            if (_autoToolsEnabled.value) {
                val baseReactTools = buildList {
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_math_calc", "Evaluate arithmetic expression", "{\"expression\": \"...\"}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("unit_convert", "Convert units & medical labs", "{\"value\": 70, \"from\": \"kg\", \"to\": \"lb\"}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_datetime", "Get current UTC/local date and time", "{}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("device_diagnostics", "Check battery, thermal, network & RAM", "{}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("save_memory", "Save user preference or fact to memory", "{\"fact\": \"...\"}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("recall_memory", "Search saved memory", "{\"query\": \"...\"}"))
                    if (ragEngine.indexedDocuments.isNotEmpty()) {
                        add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_rag_search", "Search uploaded documents", "{\"query\": \"...\"}"))
                    }
                    if (_webSearchEnabled.value) {
                        add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_web_search", "Search the live web", "{\"query\": \"...\"}"))
                        add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_fetch_url", "Fetch readable text from a URL", "{\"url\": \"https://...\"}"))
                    }
                }
                val reactTools = com.agentx.core.context.MemoryAndMcpCoordinator.mergeReActToolSpecs(coreToolRegistry, baseReactTools)
                val executor = com.agentx.agent.tools.AutonomousToolExecutor()
                val reactResult = com.agentx.core.agent.orchestrator.ReActToolLoop.runStreaming(
                    userPrompt = contextualPrompt,
                    systemPrompt = effectiveSystemPrompt.orEmpty(),
                    tools = reactTools,
                    compactInstructions = (currentInfMode == InferenceMode.LOCAL_ONLY && maxContext <= 3072),
                    executeTool = { toolId, argsJson ->
                        when (toolId) {
                            "tool_web_search" -> {
                                val q = com.agentx.core.agent.orchestrator.ReActToolLoop.extractStringArg(argsJson, "query", userPrompt)
                                val res = com.agentx.core.agent.tools.web.WebSearchTool.search(q, 4).getOrDefault(emptyList())
                                com.agentx.core.agent.tools.web.WebSearchTool.formatCitationsMarkdown(res)
                            }
                            "tool_fetch_url" -> {
                                val u = com.agentx.core.agent.orchestrator.ReActToolLoop.extractStringArg(argsJson, "url", "")
                                com.agentx.core.agent.tools.web.WebPageReader.fetchReadableText(u).getOrElse { "Fetch error: ${it.message}" }
                            }
                            "tool_rag_search", "rag_search" -> {
                                val q = com.agentx.core.agent.orchestrator.ReActToolLoop.extractStringArg(argsJson, "query", userPrompt)
                                val hits = ragEngine.retrieveRelevant(q, topK = 3) { inferenceEngine.computeEmbedding(it) }
                                ragEngine.formatCitationsForPrompt(hits)
                            }
                            else -> com.agentx.core.context.MemoryAndMcpCoordinator.executeDynamicOrFallbackTool(
                                toolRegistry = coreToolRegistry,
                                toolId = toolId,
                                argumentsJson = argsJson,
                                fallbackExecutor = { id, args -> executor.execute(id, args).output }
                            )
                        }
                    },
                    generateStep = { p, sys, onTok -> runStreamingStep(p, sys, maxOutputTokens, onTok) },
                    onStreamChunk = { chunk -> emitVisibleChunk(chunk) },
                    onResetStream = {
                        buffer.clear()
                        repetitionGuard = com.agentx.core.inference.util.StreamingRepetitionGuard()
                        tokenCount = 0
                    },
                    onStepStatus = { status -> _liveMetrics.value = _liveMetrics.value.copy(isLive = true, phaseLabel = status) }
                )
                usedToolSteps = reactResult.steps
                if (buffer.isEmpty() && reactResult.finalAnswer.isNotBlank()) {
                    buffer.append(reactResult.finalAnswer)
                }
            } else {
                runStreamingStep(contextualPrompt, effectiveSystemPrompt, maxOutputTokens) { tok ->
                    emitVisibleChunk(tok)
                }
            }

            if (lastErrorEvent != null && buffer.isEmpty()) {
                val err = lastErrorEvent!!
                _liveMetrics.value = _liveMetrics.value.copy(isLive = false)
                val errorDetail = err.message.orEmpty()
                val diagnostic = when {
                    errorDetail.contains("unauthorized", ignoreCase = true) || errorDetail.contains("401") ->
                        "Authentication failed (HTTP 401). Please check the API Key in Settings -> Cloud Models."
                    errorDetail.contains("connect", ignoreCase = true) || errorDetail.contains("refused", ignoreCase = true) ->
                        "Could not connect to model host ($errorDetail). Verify that AgentX Serve is active on your Wi-Fi network and check the IP in Settings."
                    errorDetail.contains("No model loaded", ignoreCase = true) || errorDetail.contains("No GGUF model", ignoreCase = true) ->
                        "No local GGUF model is loaded. Please import a .gguf model in the Models tab or select an active model."
                    else -> errorDetail.ifBlank { "Inference generation encountered an error" }
                }
                assistantMsg = assistantMsg.copy(
                    content = "⚠️ Connection / Inference Notice:\n$diagnostic\n\nTip: You can change model providers or configure endpoints in Settings.",
                    status = MessageStatus.ERROR
                )
                if (_currentConversationId.value == convId) {
                    _messages.value = _messages.value.map {
                        if (it.id == assistantMsg.id) assistantMsg else it
                    }
                }
                updateMessageIfDurable(assistantMsg)
                _isStreaming.value = false
                _modelStatus.value = inferenceEngine.getModelStatus()

                if (!_isTemporaryChat.value) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            val extractedFacts = memoryManager?.extractFactsFromUserStatement(userPrompt) ?: emptyList()
                            for (fact in extractedFacts) {
                                memoryManager?.store(fact)
                            }
                        } catch (_: Exception) {}
                    }
                }
            } else {
                val finished = lastFinishedEvent
                val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1)
                val completedTokens = finished?.completionTokens?.takeIf { it > 0 } ?: tokenCount.coerceAtLeast(finished?.totalTokens ?: 0)
                val finalTps = if ((finished?.tokensPerSecond ?: 0.0) > 0.0) finished!!.tokensPerSecond.toFloat() else (completedTokens * 1000f) / elapsedMs
                val calculatedTtft = finished?.ttftMs?.takeIf { it > 0 } ?: elapsedMs
                val calculatedTps = if ((finished?.tokensPerSecond ?: 0.0) > 0.0) finished!!.tokensPerSecond else finalTps.toDouble()
                val promptToks = finished?.promptTokens ?: 0
                val cachedToks = finished?.cachedPromptTokens ?: 0
                val kvHitPct = if (promptToks > 0) ((cachedToks * 100.0) / promptToks).toInt().coerceIn(0, 100) else 0
                _liveMetrics.value = _liveMetrics.value.copy(
                    isLive = false,
                    tokensGenerated = completedTokens,
                    tokensPerSecond = finalTps,
                    elapsedSeconds = elapsedMs / 1000f,
                    phaseLabel = "Done",
                    promptTokens = promptToks,
                    cachedPromptTokens = cachedToks,
                    prefillMs = finished?.prefillMs ?: 0L,
                    kvCacheHitPercent = kvHitPct
                )
                val citationFooter = com.agentx.core.rag.RagDocumentIngestionHelper.formatCitationFooter(ragCitations)
                val cleanBody = if (repetitionGuard.cleanText().isNotBlank()) repetitionGuard.cleanText() else buffer.toString()
                val traceHeader = if (usedToolSteps.isNotEmpty()) {
                    usedToolSteps.joinToString("\n") { s -> "> Agent Step ${s.stepIndex}: `${s.toolId}`" } + "\n\n"
                } else ""
                assistantMsg = assistantMsg.copy(
                    content = traceHeader + cleanBody + citationFooter,
                    tokenCount = completedTokens,
                    status = MessageStatus.COMPLETED,
                    ttftMs = calculatedTtft,
                    tokensPerSecond = calculatedTps
                )
                if (_currentConversationId.value == convId) {
                    _messages.value = _messages.value.map {
                        if (it.id == assistantMsg.id) assistantMsg else it
                    }
                }
                updateMessageIfDurable(assistantMsg)
                _isStreaming.value = false
                _modelStatus.value = inferenceEngine.getModelStatus()

                if (!_isTemporaryChat.value) {
                    viewModelScope.launch(Dispatchers.IO) {
                        try {
                            memoryManager?.captureInstantResult(
                                conversationId = convId,
                                userPrompt = userPrompt,
                                assistantResponse = assistantMsg.content,
                                toolSummary = usedToolSteps.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.toolId }
                            )
                            val extractedFacts = memoryManager?.extractFactsFromUserStatement(userPrompt) ?: emptyList()
                            for (fact in extractedFacts) {
                                memoryManager?.store(fact)
                            }
                        } catch (_: Exception) {}
                    }
                }
            }
        } finally {
            _isStreaming.value = false
            _liveMetrics.value = _liveMetrics.value.copy(isLive = false)
            _modelStatus.value = inferenceEngine.getModelStatus()
            // If message remained in STREAMING state due to cancellation, finalize it
            if (assistantMsg.status == MessageStatus.STREAMING) {
                val finalContent = buffer.toString()
                if (finalContent.isNotBlank()) {
                    val finalized = assistantMsg.copy(
                        content = finalContent,
                        tokenCount = tokenCount,
                        status = MessageStatus.COMPLETED
                    )
                    _messages.value = _messages.value.map {
                        if (it.id == assistantMsg.id) finalized else it
                    }
                    conversationRepository.updateMessage(finalized)
                } else {
                    _messages.value = _messages.value.filter { it.id != assistantMsg.id }
                    conversationRepository.deleteMessage(assistantMsg.id)
                }
            }
        }
    }
}
