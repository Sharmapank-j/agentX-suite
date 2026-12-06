package com.agentx.medical.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.agentx.medical.core.agent.execution.ExecutionQueue
import com.agentx.medical.core.agent.execution.ExecutionState
import com.agentx.medical.core.agent.orchestrator.ClinicalSupervisor
import com.agentx.medical.core.inference.ContextBudget
import com.agentx.medical.core.inference.ContextManager
import com.agentx.medical.core.inference.GenerationEvent
import com.agentx.medical.core.inference.InferenceEngine
import com.agentx.medical.core.inference.InferenceRequest
import com.agentx.medical.core.inference.ModelConfig
import com.agentx.medical.core.inference.ModelLifecycleState
import com.agentx.medical.core.inference.ModelStatus
import com.agentx.medical.data.repository.AgentRepository
import com.agentx.medical.data.repository.ConversationRepository
import com.agentx.medical.data.repository.ModelRepository
import com.agentx.medical.domain.models.Agent
import com.agentx.medical.domain.models.AgentRole
import com.agentx.medical.domain.models.Conversation
import com.agentx.medical.domain.models.ExecutionStatus
import com.agentx.medical.domain.models.GGUFModel
import com.agentx.medical.domain.models.Message
import com.agentx.medical.domain.models.MessageRole
import com.agentx.medical.domain.models.MessageStatus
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
import com.agentx.medical.data.local.SettingsPreferencesManager
import com.agentx.medical.intelligence.AnswerDepth
import com.agentx.medical.intelligence.MedicalPromptBuilder
import com.agentx.medical.intelligence.MedicalQueryClassification
import com.agentx.medical.intelligence.MedicalQueryClassifier
import com.agentx.medical.intelligence.ResponseStyle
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
    val currentResponseStyle: ResponseStyle = ResponseStyle.DEFAULT,
    val currentAnswerDepth: AnswerDepth = AnswerDepth.DEFAULT,
    val lastQueryClassification: MedicalQueryClassification? = null,
    val attachedDocuments: List<Pair<String, String>> = emptyList(),
    val drawerSearchQuery: String = "",
    val showArchivedChats: Boolean = false,
    val selectedFolderFilter: String? = null,
    val availableFolders: List<String> = emptyList(),
    val isTemporaryChat: Boolean = false,
    val publicLiteratureSearchEnabled: Boolean = false,
    val autoToolsEnabled: Boolean = true,
    val isLocalOnlyMode: Boolean = true
)

class ChatViewModel(
    private val conversationRepository: ConversationRepository,
    private val agentRepository: AgentRepository,
    private val modelRepository: ModelRepository,
    private val inferenceEngine: InferenceEngine,
    private val clinicalSupervisor: ClinicalSupervisor? = null,
    private val executionQueue: ExecutionQueue? = null,
    private val preferencesManager: SettingsPreferencesManager? = null,
    private val memoryManager: com.agentx.core.memory.DefaultLongTermMemoryManager? = null,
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
    private val _lastClassification = MutableStateFlow<MedicalQueryClassification?>(null)
    private val _selectedResponseStyle = MutableStateFlow<ResponseStyle?>(null)
    private val _selectedAnswerDepth = MutableStateFlow<AnswerDepth?>(null)
    private val _attachedDocuments = MutableStateFlow<List<Pair<String, String>>>(ragEngine.indexedDocuments)
    private val _drawerSearchQuery = MutableStateFlow("")
    private val _showArchivedChats = MutableStateFlow(false)
    private val _selectedFolderFilter = MutableStateFlow<String?>(null)
    private val _isTemporaryChat = MutableStateFlow(false)
    private val _publicLiteratureSearchEnabled = MutableStateFlow(false)
    private val _autoToolsEnabled = MutableStateFlow(true)
    private var generationJob: Job? = null
    private var messagesJob: Job? = null

    private data class DrawerMeta(
        val searchQuery: String,
        val showArchived: Boolean,
        val folderFilter: String?,
        val isTemporary: Boolean,
        val publicLitSearch: Boolean,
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
        combine(_isTemporaryChat, _publicLiteratureSearchEnabled, _autoToolsEnabled) { temp, web, tools -> Triple(temp, web, tools) }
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
                Conversation(id = currentId, title = "Temporary Consult")
            } else {
                conversations.find { it.id == currentId } ?: Conversation(id = currentId, title = "New Clinical Consult")
            }
        } else null
        val activeAgent = agents.find { it.id == selectedAgentId } ?: agents.find { it.id == "agent_assistant" } ?: agents.firstOrNull()
        ConversationDrawerState(visibleConversations, activeConv, agents, activeAgent, meta, allFolders)
    }

    private val modelFlow = combine(
        modelRepository.getActiveModel(),
        modelRepository.getAllModels(),
        _modelStatus
    ) { active, all, status ->
        Triple(active, all, status)
    }

    private val inputFlow = combine(
        _messages,
        _inputText,
        _isStreaming,
        _liveMetrics,
        _lastClassification
    ) { messages, inputText, isStreaming, metrics, classification ->
        InputState(messages, inputText, isStreaming, metrics, classification)
    }

    private val styleDepthFlow = combine(
        _selectedResponseStyle,
        _selectedAnswerDepth,
        ragEngine.indexedDocumentsFlow
    ) { style, depth, docs ->
        Triple(style, depth, docs)
    }

    private data class InputState(
        val messages: List<Message>,
        val inputText: String,
        val isStreaming: Boolean,
        val metrics: LiveInferenceMetrics,
        val classification: MedicalQueryClassification?
    )

    val uiState: StateFlow<ChatUiState> = combine(
        conversationFlow,
        modelFlow,
        inputFlow,
        styleDepthFlow,
        executionFlow
    ) { convState, (activeModel, allModels, modelStatus), inputState, (selStyle, selDepth, attachedDocs), execState ->
        val activeConv = convState.activeConv
        val style = selStyle
            ?: activeConv?.responseStyle?.let { ResponseStyle.fromString(it) }
            ?: preferencesManager?.loadDefaultResponseStyle()
            ?: ResponseStyle.DEFAULT
        val depth = selDepth
            ?: activeConv?.answerDepth?.let { AnswerDepth.fromString(it) }
            ?: preferencesManager?.loadDefaultAnswerDepth()
            ?: AnswerDepth.DEFAULT
        val safeMessages = if (activeConv != null) {
            inputState.messages.filter { it.conversationId == activeConv.id }
        } else {
            emptyList()
        }
        val isLocalOnly = ((inferenceEngine as? com.agentx.medical.core.inference.HybridInferenceEngine)?.inferenceMode
            ?: com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY) == com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY
        ChatUiState(
            conversations = convState.conversations,
            currentConversation = activeConv,
            messages = safeMessages,
            availableAgents = convState.agents,
            selectedAgent = convState.activeAgent,
            inputText = inputState.inputText,
            isStreaming = inputState.isStreaming,
            streamingAgentName = if (inputState.isStreaming) "AgentX Medical" else null,
            activeModel = activeModel,
            allModels = allModels,
            modelStatus = modelStatus,
            activeExecutionState = if (execState.status == ExecutionStatus.RUNNING) execState else null,
            liveMetrics = inputState.metrics,
            currentResponseStyle = style,
            currentAnswerDepth = depth,
            lastQueryClassification = inputState.classification,
            attachedDocuments = attachedDocs,
            drawerSearchQuery = convState.meta.searchQuery,
            showArchivedChats = convState.meta.showArchived,
            selectedFolderFilter = convState.meta.folderFilter,
            availableFolders = convState.availableFolders,
            isTemporaryChat = convState.meta.isTemporary,
            publicLiteratureSearchEnabled = if (isLocalOnly) false else convState.meta.publicLitSearch,
            autoToolsEnabled = convState.meta.autoTools,
            isLocalOnlyMode = isLocalOnly
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState()
    )

    init {
        // On cold start, do not auto-restore last conversation — user starts fresh
        // Prune any legacy empty conversations (0 messages)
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
                        conversationRepository.getMessagesForConversation(convId).collect { list ->
                            val forThisConv = list.filter { it.conversationId == convId }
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
        _selectedResponseStyle.value = null
        _selectedAnswerDepth.value = null
        _inputText.value = ""
        _lastClassification.value = null
        _liveMetrics.value = LiveInferenceMetrics()
    }

    fun startNewConversation() {
        stopGeneration()
        messagesJob?.cancel()
        _currentConversationId.value = null
        _messages.value = emptyList()
        _inputText.value = ""
        _lastClassification.value = null
        _liveMetrics.value = LiveInferenceMetrics()
        _selectedResponseStyle.value = preferencesManager?.loadDefaultResponseStyle() ?: ResponseStyle.DEFAULT
        _selectedAnswerDepth.value = preferencesManager?.loadDefaultAnswerDepth() ?: AnswerDepth.DEFAULT
    }

    fun createNewConversation(title: String = "Clinical Consult") {
        if (title == "Clinical Consult" || title == "New Conversation") {
            startNewConversation()
        } else {
            viewModelScope.launch {
                val newId = UUID.randomUUID().toString()
                val initialStyle = _selectedResponseStyle.value
                    ?: preferencesManager?.loadDefaultResponseStyle()
                    ?: ResponseStyle.DEFAULT
                val initialDepth = _selectedAnswerDepth.value
                    ?: preferencesManager?.loadDefaultAnswerDepth()
                    ?: AnswerDepth.DEFAULT
                val newConv = Conversation(
                    id = newId,
                    title = title,
                    activeAgentId = _selectedAgentId.value,
                    responseStyle = initialStyle.name,
                    answerDepth = initialDepth.name
                )
                conversationRepository.createConversation(newConv)
                _currentConversationId.value = newId
            }
        }
    }

    fun updateCurrentConversationStyle(style: ResponseStyle) {
        _selectedResponseStyle.value = style
        preferencesManager?.saveDefaultResponseStyle(style)
        val conv = uiState.value.currentConversation
        if (conv != null) {
            viewModelScope.launch {
                conversationRepository.updateConversation(conv.copy(responseStyle = style.name))
            }
        }
    }

    fun updateCurrentConversationDepth(depth: AnswerDepth) {
        _selectedAnswerDepth.value = depth
        preferencesManager?.saveDefaultAnswerDepth(depth)
        val conv = uiState.value.currentConversation
        if (conv != null) {
            viewModelScope.launch {
                conversationRepository.updateConversation(conv.copy(answerDepth = depth.name))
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
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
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
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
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

    fun exportConsultNoteMarkdown(): String {
        val conv = uiState.value.currentConversation
        val msgs = uiState.value.messages
        if (msgs.isEmpty()) return ""
        return buildString {
            appendLine("# ${conv?.title ?: "AgentX Medical Consult Note"}")
            appendLine("Style: ${uiState.value.currentResponseStyle.title} | Depth: ${uiState.value.currentAnswerDepth.title}")
            appendLine()
            for (m in msgs) {
                val roleLabel = if (m.role == MessageRole.USER) "**Clinician**" else "**${m.senderName}**"
                appendLine("$roleLabel:")
                appendLine(m.content.trim())
                appendLine()
            }
            appendLine("---")
            appendLine("_Educational clinical reference generated on-device by AgentX Medical. Verify all calculations and clinical decisions before patient care._")
        }.trim()
    }

    fun runClinicalToolDirect(title: String, toolId: String, argumentsJson: String) {
        viewModelScope.launch {
            var convId = _currentConversationId.value
            if (convId == null) {
                convId = UUID.randomUUID().toString()
                val chosenStyle = _selectedResponseStyle.value
                    ?: preferencesManager?.loadDefaultResponseStyle()
                    ?: ResponseStyle.DEFAULT
                val chosenDepth = _selectedAnswerDepth.value
                    ?: preferencesManager?.loadDefaultAnswerDepth()
                    ?: AnswerDepth.DEFAULT
                conversationRepository.createConversation(
                    Conversation(
                        id = convId,
                        title = "Clinical: $title".take(35),
                        activeAgentId = uiState.value.selectedAgent?.id,
                        responseStyle = chosenStyle.name,
                        answerDepth = chosenDepth.name
                    )
                )
                _currentConversationId.value = convId
            }
            val executor = com.agentx.medical.core.agent.tools.ClinicalToolExecutor()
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
                senderName = "Clinician",
                content = "$title ($argumentsJson)",
                status = MessageStatus.COMPLETED
            )
            val assistantMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                senderName = "Clinical Tool • $title",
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
            var convId = _currentConversationId.value
            if (convId == null) {
                convId = UUID.randomUUID().toString()
                persistConversationIfDurable(
                    Conversation(
                        id = convId,
                        title = "Action: $title".take(35),
                        activeAgentId = uiState.value.selectedAgent?.id
                    )
                )
                _currentConversationId.value = convId
            }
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
                senderName = "Clinician",
                content = title,
                status = MessageStatus.COMPLETED
            )
            val assistantMsg = Message(
                id = UUID.randomUUID().toString(),
                conversationId = convId,
                role = MessageRole.ASSISTANT,
                senderName = "AgentX Medical • Agent Action",
                content = outcome.summaryMarkdown,
                status = if (outcome.isSuccess) MessageStatus.COMPLETED else MessageStatus.ERROR
            )
            persistMessageIfDurable(userMsg)
            persistMessageIfDurable(assistantMsg)
            _messages.value = _messages.value.filter { it.conversationId == convId } + userMsg + assistantMsg
        }
    }

    private suspend fun tryHandleClinicalSlashCommand(text: String): String? {
        if (!text.startsWith("/")) return null
        val parts = text.trim().split(Regex("\\s+"))
        val cmd = parts.firstOrNull()?.lowercase() ?: return null
        val rest = text.trim().substringAfter(" ", "").trim()
        return when (cmd) {
            "/help" -> buildString {
                appendLine("""
## ⚕️ Deterministic Bedside Clinical Commands (<2 ms)
Executes locally with peer-reviewed literature citations & zero LLM delay:

- `/egfr <age> <M|F> <cr_mg_dl>` — CKD-EPI 2021 race-free eGFR
- `/cg <age> <M|F> <weight_kg> <cr_mg_dl>` — Cockcroft-Gault CrCl
- `/qtc <qt_ms> <hr_bpm>` — Bazett & Fridericia QTc interval
- `/gap <na> <cl> <hco3> [albumin]` — Anion gap & Delta-Delta
- `/na <measured_na> <glucose_mg_dl>` — Katz Corrected Sodium
- `/ca <calcium_mg_dl> <albumin_g_dl>` — Payne Corrected Calcium
- `/curb65 <confusion_bool> <bun> <rr> <low_bp_bool> <age>` — CURB-65 Pneumonia score
- `/bmi <weight_kg> <height_cm>` — BMI & Mosteller BSA
- `/drug <drug1>, <drug2> ...` — Drug interaction & FDA Black Box check
- `/calc <expr>` — BODMAS arithmetic calculator
                """.trimIndent())
                appendLine()
                append(com.agentx.core.agent.orchestrator.NaturalLanguageAgentRouter.buildHelpCatalog(isMedicalApp = true))
            }.trim()
            "/egfr" -> {
                val age = parts.getOrNull(1)?.toIntOrNull()
                val sex = parts.getOrNull(2)
                val cr = parts.getOrNull(3)?.toDoubleOrNull()
                if (age == null || sex == null || cr == null) "Usage: `/egfr 65 M 1.4`"
                else com.agentx.medical.core.agent.tools.EgfrCalculator.calculate(age, sex, cr)
            }
            "/cg" -> {
                val age = parts.getOrNull(1)?.toIntOrNull()
                val sex = parts.getOrNull(2)
                val wt = parts.getOrNull(3)?.toDoubleOrNull()
                val cr = parts.getOrNull(4)?.toDoubleOrNull()
                if (age == null || sex == null || wt == null || cr == null) "Usage: `/cg 70 M 75 1.3`"
                else com.agentx.medical.core.agent.tools.CockcroftGaultCalculator.calculate(age, wt, cr, sex)
            }
            "/qtc" -> {
                val qt = parts.getOrNull(1)?.toDoubleOrNull()
                val hr = parts.getOrNull(2)?.toIntOrNull()
                val isFemale = parts.getOrNull(3)?.startsWith("F", ignoreCase = true) == true
                if (qt == null || hr == null) "Usage: `/qtc 420 80 [M|F]`"
                else com.agentx.medical.core.agent.tools.QtcCalculator.calculate(qt, hr, isFemale)
            }
            "/gap" -> {
                val na = parts.getOrNull(1)?.toDoubleOrNull()
                val cl = parts.getOrNull(2)?.toDoubleOrNull()
                val hco3 = parts.getOrNull(3)?.toDoubleOrNull()
                val alb = parts.getOrNull(4)?.toDoubleOrNull() ?: 4.0
                if (na == null || cl == null || hco3 == null) "Usage: `/gap 140 100 18 3.5`"
                else com.agentx.medical.core.agent.tools.AnionGapCalculator.calculate(na, cl, hco3, alb)
            }
            "/na" -> {
                val na = parts.getOrNull(1)?.toDoubleOrNull()
                val glu = parts.getOrNull(2)?.toDoubleOrNull()
                if (na == null || glu == null) "Usage: `/na 128 540`"
                else com.agentx.medical.core.agent.tools.CorrectedSodiumCalculator.calculate(na, glu)
            }
            "/ca" -> {
                val ca = parts.getOrNull(1)?.toDoubleOrNull()
                val alb = parts.getOrNull(2)?.toDoubleOrNull()
                if (ca == null || alb == null) "Usage: `/ca 7.8 2.2`"
                else com.agentx.medical.core.agent.tools.CorrectedCalciumCalculator.calculate(ca, alb)
            }
            "/curb65" -> {
                val conf = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: false
                val bunArg = parts.getOrNull(2)
                val rrArg = parts.getOrNull(3)
                val lowBp = parts.getOrNull(4)?.toBooleanStrictOrNull() ?: false
                val ageArg = parts.getOrNull(5)
                val highBun = bunArg?.toBooleanStrictOrNull() ?: ((bunArg?.toDoubleOrNull() ?: -1.0) > 19.0)
                val highRr = rrArg?.toBooleanStrictOrNull() ?: ((rrArg?.toIntOrNull() ?: -1) >= 30)
                val age65 = ageArg?.toBooleanStrictOrNull() ?: ((ageArg?.toIntOrNull() ?: -1) >= 65)
                if (bunArg == null || rrArg == null || ageArg == null) "Usage: `/curb65 false 24 32 false 68`"
                else com.agentx.medical.core.agent.tools.Curb65Calculator.calculate(conf, highBun, highRr, lowBp, age65)
            }
            "/bmi" -> {
                val wt = parts.getOrNull(1)?.toDoubleOrNull()
                val ht = parts.getOrNull(2)?.toDoubleOrNull()
                if (wt == null || ht == null) "Usage: `/bmi 72 175`"
                else com.agentx.medical.core.agent.tools.BmiBsaCalculator.calculate(ht, wt)
            }
            "/drug" -> {
                val drugs = rest.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
                if (drugs.isEmpty()) "Usage: `/drug warfarin, aspirin`"
                else com.agentx.medical.core.agent.tools.DrugSafetyChecker.check(drugs)
            }
            "/calc" -> {
                if (rest.isBlank()) "Usage: `/calc 15 * (4 + 6) / 2`"
                else {
                    try {
                        val res = com.agentx.core.agent.tools.CalculatorTool.evaluateMathExpression(rest)
                        "## Arithmetic Result\n\n• Expression: `$rest`\n• Result: **$res**"
                    } catch (e: Exception) {
                        "Invalid math expression: ${e.message}"
                    }
                }
            }
            else -> null
        }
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

    fun togglePublicLiteratureSearch() {
        val hybrid = inferenceEngine as? com.agentx.medical.core.inference.HybridInferenceEngine
        if (hybrid == null || hybrid.inferenceMode == com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY) {
            _publicLiteratureSearchEnabled.value = false
            return
        }
        val next = !_publicLiteratureSearchEnabled.value
        _publicLiteratureSearchEnabled.value = next
        val updated = hybrid.cloudEngine.config.copy(enableGoogleSearchGrounding = next)
        hybrid.cloudEngine.config = updated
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

    fun sendMessage() {
        val text = _inputText.value.trim()
        if (text.isEmpty()) return
        if (_isStreaming.value) {
            stopGeneration()
        }

        val state = uiState.value
        val agent = state.selectedAgent
        val agentName = agent?.name ?: "AgentX Medical"

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val isNewConv = (_currentConversationId.value == null)
            var convId = _currentConversationId.value
            if (convId == null) {
                val isTemp = _isTemporaryChat.value
                convId = if (isTemp) "temp_${UUID.randomUUID()}" else UUID.randomUUID().toString()
                val chosenStyle = _selectedResponseStyle.value
                    ?: preferencesManager?.loadDefaultResponseStyle()
                    ?: ResponseStyle.DEFAULT
                val chosenDepth = _selectedAnswerDepth.value
                    ?: preferencesManager?.loadDefaultAnswerDepth()
                    ?: AnswerDepth.DEFAULT
                val convTitle = if (text.length > 35) text.take(32) + "..." else text
                persistConversationIfDurable(
                    Conversation(
                        id = convId,
                        title = convTitle.replace("\n", " ").trim(),
                        activeAgentId = agent?.id,
                        responseStyle = chosenStyle.name,
                        answerDepth = chosenDepth.name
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
                senderName = "Clinician",
                content = text,
                status = MessageStatus.COMPLETED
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

            val slashResult = tryHandleClinicalSlashCommand(text)
            if (slashResult != null) {
                val instantMsg = Message(
                    id = UUID.randomUUID().toString(),
                    conversationId = convId,
                    role = MessageRole.ASSISTANT,
                    senderName = "AgentX Medical • Instant Tool",
                    content = slashResult,
                    status = MessageStatus.COMPLETED
                )
                persistMessageIfDurable(instantMsg)
                _messages.value = _messages.value.filter { it.conversationId == convId } + instantMsg
                return@launch
            }

            val routedAction = com.agentx.core.agent.orchestrator.NaturalLanguageAgentRouter.tryRoute(
                rawPrompt = text,
                memoryManager = memoryManager,
                ragEngine = ragEngine,
                isMedicalApp = true
            )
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
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            memoryManager?.captureInstantResult(
                                conversationId = convId,
                                userPrompt = text,
                                assistantResponse = actionMsg.content,
                                toolSummary = routedAction.executedToolId
                            )
                        }
                    }
                }
                return@launch
            }

            if (agent != null && agent.role == com.agentx.medical.domain.models.AgentRole.SUPERVISOR && clinicalSupervisor != null) {
                executeMultiAgentSupervisor(
                    convId = convId,
                    userPrompt = text,
                    agentName = agentName
                )
            } else {
                executeInference(
                    convId = convId,
                    userPrompt = text,
                    agent = agent,
                    agentName = agentName,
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

        // Find the preceding user query
        val userQuery = currentMessages.take(targetIndex).lastOrNull { it.role == MessageRole.USER }?.content
            ?: return

        val convId = _currentConversationId.value ?: return
        val agent = uiState.value.selectedAgent
        val agentName = agent?.name ?: "AgentX Medical"

        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            // Delete the old assistant response
            conversationRepository.deleteMessage(assistantMessageId)

            if (agent != null && agent.role == com.agentx.medical.domain.models.AgentRole.SUPERVISOR && clinicalSupervisor != null) {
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
                    agentName = agentName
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
            content = "Clinical analysis in progress...",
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
                    content = "Unable to complete clinical consult: ${t2.message ?: "Unknown error"}.",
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
        logInfo("ChatViewModel", "executeInference: inserting initial assistantMsg $assistantMsgId for conv $convId")
        persistMessageIfDurable(assistantMsg)
        _messages.value = _messages.value.filter { it.conversationId == convId } + assistantMsg
        _isStreaming.value = true

        val hybrid = inferenceEngine as? com.agentx.medical.core.inference.HybridInferenceEngine
        when (hybrid?.inferenceMode ?: com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY) {
            com.agentx.medical.core.inference.InferenceMode.CLOUD_ONLY -> hybrid?.onBeforeLocalFallback = null
            com.agentx.medical.core.inference.InferenceMode.HYBRID_AUTO -> {
                if (hybrid?.hasCloudConfiguration() == true) {
                    hybrid.onBeforeLocalFallback = { ensureActiveLocalModelReady() }
                } else {
                    hybrid?.onBeforeLocalFallback = null
                    ensureActiveLocalModelReady()
                }
            }
            com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY -> {
                hybrid?.onBeforeLocalFallback = null
                ensureActiveLocalModelReady()
            }
        }

        streamInferenceIntoMessage(convId, userPrompt, agent, assistantMsg, excludeUserMsgId)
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
                    val scanDirs = listOfNotNull(
                        java.io.File("/sdcard/Download"),
                        java.io.File(android.os.Environment.getExternalStorageDirectory(), "Download"),
                        java.io.File(android.os.Environment.getExternalStorageDirectory(), "Documents"),
                        java.io.File("/sdcard/Android/data/com.agentx.medical/files/models"),
                        java.io.File("/data/user/0/com.agentx.medical/files/models")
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
                                capabilityProfile = "clinical-consultant",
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
        excludeUserMsgId: String? = null
    ) {
        var assistantMsg = initialMsg

        // Context Budgeting & Sliding Window Construction: only feed completed non-empty messages
        val historyMessages = conversationRepository.getMessagesForConversation(convId).first()
            .filter { it.id != assistantMsg.id && (excludeUserMsgId == null || it.id != excludeUserMsgId) && it.status == MessageStatus.COMPLETED && it.content.isNotBlank() }

        // 1. Dynamic Medical Query Classification
        val classification = MedicalQueryClassifier.classify(userPrompt)
        _lastClassification.value = classification

        // 2. Resolve Active Conversation Style & Depth
        val activeConv = conversationRepository.getConversationById(convId)
        val style = _selectedResponseStyle.value
            ?: activeConv?.responseStyle?.let { ResponseStyle.fromString(it) }
            ?: preferencesManager?.loadDefaultResponseStyle()
            ?: ResponseStyle.DEFAULT
        val depth = _selectedAnswerDepth.value
            ?: activeConv?.answerDepth?.let { AnswerDepth.fromString(it) }
            ?: preferencesManager?.loadDefaultAnswerDepth()
            ?: AnswerDepth.DEFAULT

        // 3. Build Turn-Stable Clinical System Prompt (preserves llama.cpp prefix KV cache across turns)
        val synthesizedSystemPrompt = MedicalPromptBuilder.buildStableSystemPrompt(
            style = style,
            depth = depth
        )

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

        // HIPAA Guardrail: NEVER execute live web search or remote MCP tools in LOCAL_ONLY mode
        val currentInfMode = (inferenceEngine as? com.agentx.medical.core.inference.HybridInferenceEngine)?.inferenceMode
            ?: com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY
        val isLocalOnlyMode = currentInfMode == com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY

        try {
            com.agentx.core.context.MemoryAndMcpCoordinator.syncSessionCapabilities(
                memoryManager = memoryManager,
                ragDocNames = ragEngine.indexedDocuments.map { it.second },
                inferenceModeLabel = currentInfMode.name,
                isLocalOnlyMode = isLocalOnlyMode,
                webCapabilityEnabled = _publicLiteratureSearchEnabled.value,
                extraActiveCapabilities = buildList {
                    add("Clinical Specialty Focus: ${classification.primaryDiscipline.title}")
                    add("Clinical Response Profile: ${style.title}, Depth: ${depth.title}")
                    if (_autoToolsEnabled.value) add("Autonomous Clinical & MCP Tools enabled")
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

        val webLitBlock = if (!isLocalOnlyMode && _publicLiteratureSearchEnabled.value) {
            _liveMetrics.value = _liveMetrics.value.copy(isLive = true, phaseLabel = "Searching public literature...")
            val citations = com.agentx.core.agent.tools.web.WebSearchTool.search(userPrompt, maxResults = 4)
                .getOrDefault(emptyList())
            if (citations.isNotEmpty()) {
                "Public Literature Search Results (Non-PHI):\n" +
                    com.agentx.core.agent.tools.web.WebSearchTool.formatCitationsMarkdown(citations)
            } else ""
        } else ""

        // Active Model Config for maxContext & output budgets
        val activeModelConfig = modelRepository.getActiveModel().first()
        val extendedConfig = ExtendedModelConfig.parse(activeModelConfig?.capabilityProfile)
        val maxContext = (activeModelConfig?.contextLength ?: 3840).coerceIn(512, 8192)

        // Augment current user prompt with per-turn specialty focus, triage urgency, RAG citations, and style/depth anchors
        val baseUserPrompt = listOf(ragContextBlock, webLitBlock, if (ragContextBlock.isNotBlank() || webLitBlock.isNotBlank()) "Clinical Question: $userPrompt" else userPrompt)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
        val augmentedUserPrompt = MedicalPromptBuilder.augmentUserPrompt(
            userPrompt = baseUserPrompt,
            style = style,
            depth = depth,
            classification = classification
        )

        val estimatedSystemTokens = com.agentx.core.context.ContextAttentionManager.estimateTokens(synthesizedSystemPrompt)
        val estimatedUserTokens = com.agentx.core.context.ContextAttentionManager.estimateTokens(augmentedUserPrompt)
        val maxOutputTokens = MedicalPromptBuilder.computeMaxTokens(
            depth = depth,
            contextLength = maxContext,
            estimatedPromptTokens = estimatedSystemTokens + estimatedUserTokens
        )

        val contextMessages = historyMessages.map { msg ->
            com.agentx.core.context.ContextMessage(
                id = msg.id,
                role = if (msg.role == MessageRole.USER) "user" else "assistant",
                senderName = msg.senderName,
                content = msg.content
            )
        }
        val contextualPrompt = com.agentx.core.context.ContextAttentionManager.buildOptimizedPrompt(
            systemPrompt = null, // System instructions are passed via InferenceRequest.systemPrompt to keep native KV prefix cache intact
            history = contextMessages,
            currentPrompt = augmentedUserPrompt,
            budget = com.agentx.core.context.AttentionBudget(
                maxContextTokens = maxContext,
                maxOutputTokens = maxOutputTokens,
                safetyMarginTokens = 64
            ),
            threeTierSnapshot = threeTierMemories
        ).fullPrompt

        val baseTemp = activeModelConfig?.temperature ?: agent?.temperature ?: 0.7f
        val tunedTemp = when (style) {
            ResponseStyle.RESEARCH -> (baseTemp * 0.7f).coerceIn(0.2f, 1.0f)
            ResponseStyle.QUICK_REFERENCE_VIVA -> (baseTemp * 0.8f).coerceIn(0.3f, 1.0f)
            ResponseStyle.CLINICAL_PROFESSIONAL -> (baseTemp * 0.85f).coerceIn(0.3f, 1.0f)
            ResponseStyle.MEDICAL_STUDENT -> baseTemp
            ResponseStyle.ADVANCED -> baseTemp
        }

        val buffer = StringBuilder()
        var repetitionGuard = com.agentx.core.inference.util.StreamingRepetitionGuard()
        val startTime = System.currentTimeMillis()
        var tokenCount = 0
        var lastDbUpdateTime = System.currentTimeMillis()
        var lastUiUpdateTime = System.currentTimeMillis()
        var lastFinishedEvent: GenerationEvent.Finished? = null
        var lastErrorEvent: GenerationEvent.Error? = null

        val initialStatus = inferenceEngine.getModelStatus()
        _liveMetrics.value = LiveInferenceMetrics(
            isLive = true,
            tokensGenerated = 0,
            tokensPerSecond = 0f,
            elapsedSeconds = 0f,
            memoryUsageMb = initialStatus.memoryUsageBytes / (1024 * 1024),
            phaseLabel = if (_autoToolsEnabled.value) "Clinical agent planning..." else "Evaluating context...",
            engineBanner = initialStatus.engineBanner
        )

        val stopSeqs = (extendedConfig.stopSequences + listOf(
            "<|im_end|>", "<|endoftext|>", "<end_of_turn>", "<|eot_id|>", "<|end|>", "</s>",
            "\nUser:", "\nAssistant:", "\nClinician:"
        )).distinct()

        suspend fun runStreamingStep(
            stepPrompt: String,
            stepSystem: String,
            onRawToken: suspend (String) -> Unit
        ): String {
            val stepRawBuffer = StringBuilder()
            logInfo("ChatViewModel", "Starting inferenceEngine.generate for msg ${assistantMsg.id} with style=$style, depth=$depth, temp=$tunedTemp")
            inferenceEngine.generate(
                InferenceRequest(
                    prompt = extendedConfig.formatPrompt(stepPrompt),
                    systemPrompt = stepSystem,
                    maxTokens = maxOutputTokens,
                    temperature = tunedTemp,
                    topP = activeModelConfig?.topP ?: agent?.topP ?: 0.9f,
                    topK = extendedConfig.topK,
                    minP = preferencesManager?.loadMinP() ?: 0.05f,
                    repeatPenalty = extendedConfig.repetitionPenalty.coerceAtLeast(1.12f),
                    seed = extendedConfig.seed,
                    stopSequences = stopSeqs,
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
                    val current = _messages.value
                    _messages.value = if (current.none { it.id == assistantMsg.id }) {
                        current + assistantMsg
                    } else {
                        current.map { if (it.id == assistantMsg.id) assistantMsg else it }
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
                val baseMedicalTools = buildList {
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_clinical_calc", "Calculate eGFR, CrCl, CHA2DS2-VASc, CURB-65, anion gap, or QTc", "{\"calculation\": \"egfr\", \"age\": 60, \"sex\": \"M\", \"creatinine_mg_dl\": 1.2}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_drug_safety", "Check drug interactions and warnings", "{\"drugs\": [\"warfarin\", \"aspirin\"]}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_lab_interpreter", "Interpret clinical electrolyte/lab panels", "{\"panel\": {\"potassium\": 5.8}}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("unit_convert", "Convert lab and body units (mg/dL <-> mmol/L, kg <-> lb)", "{\"value\": 180, \"from\": \"mg/dL\", \"to\": \"mmol/L\"}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("save_memory", "Save clinical note or preference to persistent memory", "{\"fact\": \"...\"}"))
                    add(com.agentx.core.agent.orchestrator.ReActToolSpec("recall_memory", "Search saved memory", "{\"query\": \"...\"}"))
                    if (ragEngine.indexedDocuments.isNotEmpty()) {
                        add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_rag_search", "Search attached clinical documents", "{\"query\": \"...\"}"))
                    }
                    if (!isLocalOnlyMode && _publicLiteratureSearchEnabled.value) {
                        add(com.agentx.core.agent.orchestrator.ReActToolSpec("tool_public_literature", "Search non-PHI public medical literature", "{\"query\": \"...\"}"))
                    }
                }
                val reactTools = com.agentx.core.context.MemoryAndMcpCoordinator.mergeReActToolSpecs(coreToolRegistry, baseMedicalTools)
                val clinicalExecutor = com.agentx.medical.core.agent.tools.ClinicalToolExecutor()
                val reactResult = com.agentx.core.agent.orchestrator.ReActToolLoop.runStreaming(
                    userPrompt = contextualPrompt,
                    systemPrompt = synthesizedSystemPrompt,
                    tools = reactTools,
                    compactInstructions = (isLocalOnlyMode && maxContext <= 3072),
                    executeTool = { toolId, argsJson ->
                        when (toolId) {
                            "tool_public_literature" -> if (!isLocalOnlyMode && _publicLiteratureSearchEnabled.value) {
                                val q = com.agentx.core.agent.orchestrator.ReActToolLoop.extractStringArg(argsJson, "query", userPrompt)
                                val res = com.agentx.core.agent.tools.web.WebSearchTool.search(q, 4).getOrDefault(emptyList())
                                com.agentx.core.agent.tools.web.WebSearchTool.formatCitationsMarkdown(res)
                            } else {
                                "Blocked: Live web/literature search is disabled in LOCAL_ONLY mode."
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
                                fallbackExecutor = { id, args -> clinicalExecutor.execute(id, args).output }
                            )
                        }
                    },
                    generateStep = { p, sys, onTok -> runStreamingStep(p, sys, onTok) },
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
                runStreamingStep(contextualPrompt, synthesizedSystemPrompt) { tok ->
                    emitVisibleChunk(tok)
                }
            }

            if (lastErrorEvent != null && buffer.isEmpty()) {
                val err = lastErrorEvent!!
                logError("ChatViewModel", "Error event received: ${err.message}")
                _liveMetrics.value = _liveMetrics.value.copy(isLive = false)
                val errorDetail = err.message.orEmpty()
                val diagnostic = when {
                    errorDetail.contains("unauthorized", ignoreCase = true) || errorDetail.contains("401") ->
                        "Authentication failed (HTTP 401). Please check the API Key in Settings -> Cloud Models."
                    errorDetail.contains("connect", ignoreCase = true) || errorDetail.contains("refused", ignoreCase = true) ->
                        "Could not connect to model host ($errorDetail). Verify that AgentX Serve is active on your Wi-Fi network and check the IP in Settings."
                    errorDetail.contains("No model loaded", ignoreCase = true) || errorDetail.contains("No GGUF model", ignoreCase = true) ->
                        "No local GGUF model is loaded. Please import a .gguf model in the Models tab or select an active model."
                    else -> errorDetail.ifBlank { "Clinical inference generation encountered an error" }
                }
                assistantMsg = assistantMsg.copy(
                    content = "⚠️ Connection / Clinical Inference Notice:\n$diagnostic\n\nTip: You can change model providers or configure endpoints in Settings.",
                    status = MessageStatus.ERROR
                )
                if (_currentConversationId.value == convId) {
                    val current = _messages.value
                    _messages.value = if (current.none { it.id == assistantMsg.id }) {
                        current + assistantMsg
                    } else {
                        current.map { if (it.id == assistantMsg.id) assistantMsg else it }
                    }
                }
                updateMessageIfDurable(assistantMsg)
                _isStreaming.value = false
                _modelStatus.value = inferenceEngine.getModelStatus()

                if (!_isTemporaryChat.value) {
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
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
                logInfo("ChatViewModel", "Finished event! totalTokens=${finished?.totalTokens ?: tokenCount}, buffer length=${buffer.length}")
                val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1)
                val count = finished?.completionTokens?.takeIf { it > 0 } ?: tokenCount.coerceAtLeast(finished?.totalTokens ?: 0)
                val finalTps = if ((finished?.tokensPerSecond ?: 0.0) > 0.0) finished!!.tokensPerSecond.toFloat() else (count * 1000f) / elapsedMs
                val promptToks = finished?.promptTokens ?: 0
                val cachedToks = finished?.cachedPromptTokens ?: 0
                val kvHitPct = if (promptToks > 0) ((cachedToks * 100.0) / promptToks).toInt().coerceIn(0, 100) else 0
                _liveMetrics.value = _liveMetrics.value.copy(
                    isLive = false,
                    tokensGenerated = count,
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
                    usedToolSteps.joinToString("\n") { s -> "> Clinical Agent Step ${s.stepIndex}: `${s.toolId}`" } + "\n\n"
                } else ""
                assistantMsg = assistantMsg.copy(
                    content = traceHeader + cleanBody + citationFooter,
                    tokenCount = count,
                    status = MessageStatus.COMPLETED
                )
                if (_currentConversationId.value == convId) {
                    val current = _messages.value
                    _messages.value = if (current.none { it.id == assistantMsg.id }) {
                        current + assistantMsg
                    } else {
                        current.map { if (it.id == assistantMsg.id) assistantMsg else it }
                    }
                }
                updateMessageIfDurable(assistantMsg)
                _isStreaming.value = false
                _modelStatus.value = inferenceEngine.getModelStatus()

                if (!_isTemporaryChat.value) {
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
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
            logInfo("ChatViewModel", "Inference collect finished normally for msg ${assistantMsg.id}")
        } catch (e: Throwable) {
            logError("ChatViewModel", "Inference collect exception for msg ${assistantMsg.id}", e)
            throw e
        } finally {
            logInfo("ChatViewModel", "finally block: status=${assistantMsg.status}, bufferLen=${buffer.length}")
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
                    logWarn("ChatViewModel", "Deleting streaming message ${assistantMsg.id} because buffer is blank!")
                    _messages.value = _messages.value.filter { it.id != assistantMsg.id }
                    conversationRepository.deleteMessage(assistantMsg.id)
                }
            }
        }
    }

    private fun logInfo(tag: String, message: String) {
        try {
            android.util.Log.i(tag, message)
        } catch (_: Throwable) {
            println("[$tag] $message")
        }
    }

    private fun logWarn(tag: String, message: String) {
        try {
            android.util.Log.w(tag, message)
        } catch (_: Throwable) {
            println("[$tag] WARN: $message")
        }
    }

    private fun logError(tag: String, message: String, throwable: Throwable? = null) {
        try {
            if (throwable != null) {
                android.util.Log.e(tag, message, throwable)
            } else {
                android.util.Log.e(tag, message)
            }
        } catch (_: Throwable) {
            System.err.println("[$tag] ERROR: $message ${throwable?.message.orEmpty()}")
        }
    }
}
