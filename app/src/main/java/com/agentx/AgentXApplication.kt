package com.agentx

import android.app.Application
import com.agentx.core.agent.orchestrator.ClinicalAgentExecutor
import com.agentx.core.agent.orchestrator.ClinicalSupervisor
import com.agentx.core.agent.prompts.PromptManager
import com.agentx.agent.tools.ClinicalToolDefinitions
import com.agentx.agent.tools.ClinicalToolExecutor
import com.agentx.agent.tools.ToolRegistry
import com.agentx.core.inference.CloudInferenceEngine
import com.agentx.core.inference.HuggingFaceDownloader
import com.agentx.core.inference.HybridInferenceEngine
import com.agentx.core.inference.InferenceEngine
import com.agentx.core.inference.LlamaCppEngine
import com.agentx.data.local.AgentXDatabase
import com.agentx.data.local.ModelFileManager
import com.agentx.data.repository.AgentRepository
import com.agentx.data.repository.AgentRepositoryImpl
import com.agentx.data.repository.ConversationRepository
import com.agentx.data.repository.ConversationRepositoryImpl
import com.agentx.data.repository.ExecutionRepository
import com.agentx.data.repository.ExecutionRepositoryImpl
import com.agentx.data.repository.MemoryRepository
import com.agentx.data.repository.MemoryRepositoryImpl
import com.agentx.data.repository.ModelRepository
import com.agentx.data.repository.ModelRepositoryImpl
import com.agentx.data.repository.ToolRepository
import com.agentx.data.repository.ToolRepositoryImpl
import com.agentx.domain.models.AgentRole
import com.agentx.domain.models.GGUFModel
import com.agentx.core.inference.ModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import android.net.Uri
import android.os.Environment

class AgentXApplication : Application() {

    // ─── Infrastructure ───────────────────────────────────────────────────────

    lateinit var database: AgentXDatabase
        private set

    lateinit var modelRepository: ModelRepository
        private set

    lateinit var modelFileManager: ModelFileManager
        private set

    lateinit var huggingFaceDownloader: HuggingFaceDownloader
        private set

    lateinit var inferenceEngine: InferenceEngine
        private set

    // ─── Settings Preferences ─────────────────────────────────────────────
    lateinit var preferencesManager: com.agentx.data.local.SettingsPreferencesManager
        private set

    lateinit var hybridInferenceEngine: HybridInferenceEngine
        private set

    lateinit var networkMonitor: com.agentx.core.network.NetworkConnectivityMonitor
        private set

    lateinit var gatewayHeartbeatMonitor: com.agentx.core.network.GatewayHeartbeatMonitor
        private set

    // ─── Repositories ─────────────────────────────────────────────────────────

    lateinit var conversationRepository: ConversationRepository
        private set

    lateinit var agentRepository: AgentRepository
        private set

    lateinit var toolRepository: ToolRepository
        private set

    lateinit var executionRepository: ExecutionRepository
        private set

    lateinit var memoryRepository: MemoryRepository
        private set

    // ─── Phase 5 & 6: Agent Runtime & Collaboration ──────────────────────────

    lateinit var toolRegistry: ToolRegistry
        private set

    lateinit var clinicalToolExecutor: ClinicalToolExecutor
        private set

    lateinit var executionQueue: com.agentx.core.agent.execution.ExecutionQueue
        private set

    lateinit var clinicalSupervisor: ClinicalSupervisor
        private set

    lateinit var memoryManager: com.agentx.core.memory.DefaultLongTermMemoryManager
        private set

    lateinit var coreToolRegistry: com.agentx.core.agent.tools.ToolRegistry
        private set

    lateinit var mcpServerRegistry: com.agentx.core.agent.tools.mcp.McpServerRegistry
        private set

    private val appScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    lateinit var nsdDiscovery: com.agentx.core.discovery.GatewayNsdDiscovery
        private set

    lateinit var ragEngine: com.agentx.core.rag.RagEngine
        private set

    override fun onCreate() {
        super.onCreate()

        // Infrastructure
        database = AgentXDatabase.getInstance(this)
        modelFileManager = ModelFileManager(this)
        huggingFaceDownloader = HuggingFaceDownloader(this, modelFileManager)
        preferencesManager = com.agentx.data.local.SettingsPreferencesManager(this)
        com.agentx.core.device.HapticFeedbackHelper.isEnabled = preferencesManager.loadHapticFeedback()

        val savedCloudConfig = preferencesManager.loadCloudConfig()
        val savedMode = preferencesManager.loadInferenceMode()
        val savedBackend = preferencesManager.loadLocalBackend()

        LlamaCppEngine.appContext = this
        val localLlama = LlamaCppEngine()
        val cloudEngine = CloudInferenceEngine(config = savedCloudConfig)

        networkMonitor = com.agentx.core.network.NetworkConnectivityMonitor(this)
        gatewayHeartbeatMonitor = com.agentx.core.network.GatewayHeartbeatMonitor(
            preferencesManager = preferencesManager,
            networkMonitor = networkMonitor,
            inferenceEngine = cloudEngine
        )

        hybridInferenceEngine = HybridInferenceEngine(
            llamaEngine = localLlama,
            cloudEngine = cloudEngine,
            activeLocalBackend = savedBackend
        ).apply {
            inferenceMode = savedMode
        }
        inferenceEngine = hybridInferenceEngine

        // Repositories
        modelRepository = ModelRepositoryImpl(database.modelDao())
        conversationRepository = ConversationRepositoryImpl(database.conversationDao(), database.messageDao())
        agentRepository = AgentRepositoryImpl(database.agentDao(), database.teamDao())
        toolRepository = ToolRepositoryImpl(database.toolDao())
        executionRepository = ExecutionRepositoryImpl(database.executionDao())
        memoryRepository = MemoryRepositoryImpl(database.memoryDao())

        // ── Phase 5: Tool Registry ────────────────────────────────────────────
        toolRegistry = ToolRegistry()
        ClinicalToolDefinitions.all.forEach { toolRegistry.register(it) }

        // ── Phase 5: Tool Executor ────────────────────────────────────────────
        clinicalToolExecutor = ClinicalToolExecutor()

        // ── Phase 5: Per-role ClinicalAgentExecutors ──────────────────────────
        val agentExecutors: Map<AgentRole, ClinicalAgentExecutor> = AgentRole.entries
            .filter { it != AgentRole.SUPERVISOR } // Supervisor is the orchestrator itself
            .associate { role ->
                role to ClinicalAgentExecutor(
                    id = "agent_${role.name.lowercase()}",
                    name = role.title,
                    role = role,
                    systemPrompt = PromptManager.buildAgentSystemPrompt(
                        role = role,
                        tools = ClinicalToolDefinitions.all
                    ),
                    inferenceEngine = inferenceEngine,
                    toolRegistry = toolRegistry,
                    toolExecutor = clinicalToolExecutor
                )
            }

        // ── Phase 6: Multi-Agent Collaboration & Supervisor ──────────────────
        executionQueue = com.agentx.core.agent.execution.ExecutionQueue()

        clinicalSupervisor = ClinicalSupervisor(
            agents = agentExecutors,
            inferenceEngine = inferenceEngine,
            executionRepository = executionRepository,
            executionQueue = executionQueue
        )

        // ── Upgraded Attention, Memory & Model Context Protocol (MCP) ───────
        nsdDiscovery = com.agentx.core.discovery.GatewayNsdDiscovery(this)
        ragEngine = com.agentx.core.rag.RagEngine(
            vectorStore = com.agentx.core.rag.DiskBackedVectorStore(File(filesDir, "rag_vectors.json"))
        )
        memoryManager = com.agentx.core.memory.DefaultLongTermMemoryManager(
            persistenceBridge = com.agentx.data.repository.RoomMemoryPersistenceBridge(database.memoryDao())
        )
        coreToolRegistry = com.agentx.core.agent.tools.ToolRegistry()
        val localMcpClient = com.agentx.core.agent.tools.LocalMcpClient(
            serverName = "AgentX-Embedded-MCP",
            initialTools = listOf(
                com.agentx.core.agent.tools.CalculatorTool(),
                com.agentx.core.agent.tools.SystemTimeTool(),
                com.agentx.core.agent.tools.MemoryStatusTool()
            )
        )
        mcpServerRegistry = com.agentx.core.agent.tools.mcp.McpServerRegistry(
            toolRegistry = coreToolRegistry,
            memoryManager = memoryManager,
            isRemoteExecutionAllowed = { true },
            onEndpointsChanged = { endpoints -> preferencesManager.saveMcpEndpoints(endpoints) }
        )
        mcpServerRegistry.setGlobalAutoUpdate(preferencesManager.loadMcpAutoUpdateEnabled())
        appScope.launch {
            memoryManager.initializeFromStore()
            preferencesManager.loadUserProfile().toMemoryEntries().forEach { entry ->
                memoryManager.store(entry)
            }
            mcpServerRegistry.registerServer(localMcpClient, isLocal = true, autoUpdateEnabled = true)
            preferencesManager.loadMcpEndpoints().forEach { endpoint ->
                mcpServerRegistry.registerOrUpgradeEndpoint(endpoint)
            }
            val cfg = preferencesManager.loadCloudConfig()
            if (cfg.inferenceMode != com.agentx.core.inference.InferenceMode.LOCAL_ONLY &&
                cfg.customBaseUrl.isNotBlank() &&
                cfg.customBaseUrl != "http://192.168.1.100:8080/v1"
            ) {
                com.agentx.core.context.MemoryAndMcpCoordinator.connectOrUpgradeServeHubMcp(
                    mcpRegistry = mcpServerRegistry,
                    gatewayBaseUrl = cfg.customBaseUrl,
                    apiKey = cfg.gatewayApiKey
                )
            }
            mcpServerRegistry.startAutoSyncLoop(appScope, intervalMs = 30_000L)
        }
        appScope.launch {
            nsdDiscovery.discoveredHubs.collect { hubs ->
                val hub = hubs.firstOrNull() ?: return@collect
                if (preferencesManager.loadMcpAutoUpdateEnabled()) {
                    com.agentx.core.context.MemoryAndMcpCoordinator.connectOrUpgradeServeHubMcp(
                        mcpRegistry = mcpServerRegistry,
                        gatewayBaseUrl = hub.url,
                        apiKey = preferencesManager.loadCloudConfig().gatewayApiKey
                    )
                }
            }
        }

        // Automatically scan and register on-device storage models on startup
        CoroutineScope(Dispatchers.IO).launch {
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                val current: List<GGUFModel> = modelRepository.getAllModels().first()
                if (current.isEmpty()) {
                    val candidateDirs = listOfNotNull(
                        File(filesDir, "models"),
                        File(getExternalFilesDir(null), "models"),
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        File(Environment.getExternalStorageDirectory(), "Download"),
                        File("/sdcard/Download")
                    )
                    for (dir in candidateDirs) {
                        if (!dir.exists() || !dir.isDirectory) continue
                        val ggufFiles = dir.listFiles()?.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) } ?: emptyList()
                        for (file in ggufFiles) {
                            val recommendedThreads = com.agentx.core.device.CpuTopologyInspector.inspect().recommendedInferenceThreads
                            val newModel = GGUFModel(
                                id = "storage_" + file.nameWithoutExtension.replace("[^a-zA-Z0-9._-]".toRegex(), "_"),
                                name = file.nameWithoutExtension,
                                filePath = file.absolutePath,
                                uriString = Uri.fromFile(file).toString(),
                                sizeBytes = file.length(),
                                architecture = "Llama",
                                contextLength = 2048,
                                tensorCount = 0,
                                format = "GGUF v3",
                                quantization = "Q5_K_M",
                                capabilityProfile = "general-assistant",
                                isStaged = true,
                                isActive = true,
                                threads = recommendedThreads
                            )
                            modelRepository.addModel(newModel)
                            modelRepository.setActiveModel(newModel.id)
                            inferenceEngine.loadModel(
                                ModelConfig(
                                    modelId = newModel.id,
                                    modelPath = newModel.filePath,
                                    contextLength = preferencesManager.loadContextLength().coerceIn(512, 8192),
                                    threads = preferencesManager.loadThreads().coerceIn(1, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)),
                                    gpuLayers = preferencesManager.effectiveGpuLayers(),
                                    temperature = newModel.temperature,
                                    topP = newModel.topP,
                                    flashAttention = preferencesManager.loadFlashAttention(),
                                    kvQuantQ8 = preferencesManager.loadKvQuantQ8()
                                )
                            )
                            break
                        }
                        if (modelRepository.getAllModels().first().isNotEmpty()) break
                    }
                } else {
                    val active = current.firstOrNull { it.isActive && File(it.filePath).exists() }
                        ?: current.firstOrNull { File(it.filePath).exists() }
                    if (active != null) {
                        modelRepository.setActiveModel(active.id)
                        inferenceEngine.loadModel(
                            ModelConfig(
                                modelId = active.id,
                                modelPath = active.filePath,
                                contextLength = preferencesManager.loadContextLength().coerceIn(512, 8192),
                                threads = preferencesManager.loadThreads().coerceIn(1, Runtime.getRuntime().availableProcessors().coerceAtLeast(1)),
                                gpuLayers = preferencesManager.effectiveGpuLayers(),
                                temperature = active.temperature,
                                topP = active.topP,
                                flashAttention = preferencesManager.loadFlashAttention(),
                                kvQuantQ8 = preferencesManager.loadKvQuantQ8()
                            )
                        )
                    }
                }
            } catch (_: Exception) {}
        }
    }
}
