package com.agentx.medical

import android.app.Application
import android.content.ComponentCallbacks2
import com.agentx.medical.core.inference.ModelLifecycleState
import com.agentx.medical.core.agent.orchestrator.ClinicalAgentExecutor
import com.agentx.medical.core.agent.orchestrator.ClinicalSupervisor
import com.agentx.medical.core.agent.prompts.PromptManager
import com.agentx.medical.core.agent.tools.ClinicalToolDefinitions
import com.agentx.medical.core.agent.tools.ClinicalToolExecutor
import com.agentx.medical.core.agent.tools.ToolRegistry
import com.agentx.medical.core.inference.CloudInferenceEngine
import com.agentx.medical.core.inference.HuggingFaceDownloader
import com.agentx.medical.core.inference.HybridInferenceEngine
import com.agentx.medical.core.inference.InferenceEngine
import com.agentx.medical.core.inference.LlamaCppEngine
import com.agentx.medical.data.local.AgentXMedicalDatabase
import com.agentx.medical.data.local.ModelFileManager
import com.agentx.medical.data.repository.AgentRepository
import com.agentx.medical.data.repository.AgentRepositoryImpl
import com.agentx.medical.data.repository.ConversationRepository
import com.agentx.medical.data.repository.ConversationRepositoryImpl
import com.agentx.medical.data.repository.ExecutionRepository
import com.agentx.medical.data.repository.ExecutionRepositoryImpl
import com.agentx.medical.data.repository.MemoryRepository
import com.agentx.medical.data.repository.MemoryRepositoryImpl
import com.agentx.medical.data.repository.ModelRepository
import com.agentx.medical.data.repository.ModelRepositoryImpl
import com.agentx.medical.data.repository.ToolRepository
import com.agentx.medical.data.repository.ToolRepositoryImpl
import com.agentx.medical.domain.models.AgentRole
import com.agentx.medical.domain.models.GGUFModel
import com.agentx.medical.core.inference.ModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import android.net.Uri
import android.os.Environment

class AgentXMedicalApplication : Application() {

    // ─── Infrastructure ───────────────────────────────────────────────────────

    lateinit var database: AgentXMedicalDatabase
        private set

    lateinit var modelRepository: ModelRepository
        private set

    lateinit var modelFileManager: ModelFileManager
        private set

    lateinit var huggingFaceDownloader: HuggingFaceDownloader
        private set

    lateinit var inferenceEngine: InferenceEngine
        private set

    lateinit var preferencesManager: com.agentx.medical.data.local.SettingsPreferencesManager
        private set

    lateinit var hybridInferenceEngine: HybridInferenceEngine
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

    lateinit var otaRegistry: com.agentx.core.ota.OtaComponentRegistry
        private set

    lateinit var otaUpdateManager: com.agentx.core.ota.OtaUpdateManager
        private set

    lateinit var toolRegistry: ToolRegistry
        private set

    lateinit var clinicalToolExecutor: ClinicalToolExecutor
        private set

    lateinit var executionQueue: com.agentx.medical.core.agent.execution.ExecutionQueue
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

    lateinit var nsdDiscovery: com.agentx.medical.core.discovery.GatewayNsdDiscovery
        private set

    lateinit var ragEngine: com.agentx.core.rag.RagEngine
        private set

    override fun onCreate() {
        super.onCreate()

        // Infrastructure
        val otaDir = File(filesDir, "ota_components")
        otaRegistry = com.agentx.core.ota.OtaComponentRegistry(otaDir)
        otaUpdateManager = com.agentx.core.ota.OtaUpdateManager(
            registry = otaRegistry,
            currentAppVersionCode = 100
        )
        otaUpdateManager.defaultManifestUrl = "http://127.0.0.1:8080/ota/manifest.json"

        // Live Hot-Reload Listeners for Medical Intelligence & Guidelines
        otaUpdateManager.addHotReloadListener(com.agentx.core.ota.ComponentType.INTELLIGENCE_PACK) { comp ->
            com.agentx.medical.intelligence.DynamicMedicalKnowledgeManager.loadFromComponent(comp)
        }
        otaUpdateManager.addHotReloadListener(com.agentx.core.ota.ComponentType.CLINICAL_GUIDELINES) { comp ->
            com.agentx.medical.intelligence.DynamicMedicalKnowledgeManager.loadFromComponent(comp)
        }

        // Initialize active pack from disk if already installed
        otaRegistry.getInstalled("medical-intelligence-pack")?.let { comp ->
            com.agentx.medical.intelligence.DynamicMedicalKnowledgeManager.loadFromComponent(comp)
        }

        // Start background auto-update periodic check
        otaUpdateManager.startPeriodicCheck()

        database = AgentXMedicalDatabase.getInstance(this)
        modelFileManager = ModelFileManager(this)
        huggingFaceDownloader = HuggingFaceDownloader(this, modelFileManager)
        preferencesManager = com.agentx.medical.data.local.SettingsPreferencesManager(this)
        com.agentx.core.device.HapticFeedbackHelper.isEnabled = preferencesManager.loadHapticFeedback()

        val savedCloudConfig = preferencesManager.loadCloudConfig()
        val savedMode = preferencesManager.loadInferenceMode()
        val savedBackend = preferencesManager.loadLocalBackend()
        LlamaCppEngine.appContext = this
        val localLlama = LlamaCppEngine()
        val cloudEngine = CloudInferenceEngine(config = savedCloudConfig)
        hybridInferenceEngine = HybridInferenceEngine(
            llamaEngine = localLlama,
            cloudEngine = cloudEngine,
            activeLocalBackend = savedBackend
        )
        hybridInferenceEngine.inferenceMode = savedMode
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
        executionQueue = com.agentx.medical.core.agent.execution.ExecutionQueue()

        clinicalSupervisor = ClinicalSupervisor(
            agents = agentExecutors,
            inferenceEngine = inferenceEngine,
            executionRepository = executionRepository,
            executionQueue = executionQueue
        )

        nsdDiscovery = com.agentx.medical.core.discovery.GatewayNsdDiscovery(this)
        ragEngine = com.agentx.core.rag.RagEngine(
            vectorStore = com.agentx.core.rag.DiskBackedVectorStore(File(filesDir, "rag_vectors.json"))
        )
        memoryManager = com.agentx.core.memory.DefaultLongTermMemoryManager(
            persistenceBridge = com.agentx.medical.data.repository.RoomMemoryPersistenceBridge(database.memoryDao())
        )
        com.agentx.core.agent.actions.AgentRuntimeHost.telemetryProvider = {
            com.agentx.core.agent.actions.AndroidTelemetryProvider(this).snapshot()
        }
        com.agentx.core.agent.actions.AgentRuntimeHost.actionHandler = { req ->
            com.agentx.core.agent.actions.AndroidAgentActionHandler(
                context = this,
                isRemoteActionAllowed = {
                    hybridInferenceEngine.inferenceMode != com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY
                }
            ).handle(req)
        }
        coreToolRegistry = com.agentx.core.agent.tools.ToolRegistry()
        mcpServerRegistry = com.agentx.core.agent.tools.mcp.McpServerRegistry(
            toolRegistry = coreToolRegistry,
            memoryManager = memoryManager,
            isRemoteExecutionAllowed = {
                hybridInferenceEngine.inferenceMode != com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY
            },
            onEndpointsChanged = { endpoints -> preferencesManager.saveMcpEndpoints(endpoints) }
        )
        val localMcpClient = com.agentx.core.agent.tools.LocalMcpClient(
            serverName = "AgentX-Medical-Embedded-MCP",
            initialTools = com.agentx.core.agent.actions.BuiltInAgentToolkitFactory.buildCoreExecutors(
                memoryManager = memoryManager,
                ragEngine = ragEngine,
                mcpRegistry = mcpServerRegistry
            )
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
            if (hybridInferenceEngine.inferenceMode != com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY &&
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
                if (hybridInferenceEngine.inferenceMode != com.agentx.medical.core.inference.InferenceMode.LOCAL_ONLY &&
                    preferencesManager.loadMcpAutoUpdateEnabled()
                ) {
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
                                capabilityProfile = "clinical-consultant",
                                isStaged = true,
                                isActive = true,
                                threads = recommendedThreads
                            )
                            modelRepository.addModel(newModel)
                            modelRepository.setActiveModel(newModel.id)
                            // Defer heavyweight native GGUF weight loading until local inference actually runs.
                            break
                        }
                        if (modelRepository.getAllModels().first().isNotEmpty()) break
                    }
                } else {
                    val active = current.firstOrNull { it.isActive && File(it.filePath).exists() }
                        ?: current.firstOrNull { File(it.filePath).exists() }
                    if (active != null) {
                        modelRepository.setActiveModel(active.id)
                    }
                }
            } catch (_: Exception) {}
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // 10/15 = RUNNING_LOW/RUNNING_CRITICAL (checked by value to avoid API 34 deprecation warnings).
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level == 10 || level == 15) {
            unloadIdleLocalModel()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        unloadIdleLocalModel()
    }

    private fun unloadIdleLocalModel() {
        if (!::inferenceEngine.isInitialized) return
        val state = inferenceEngine.getModelStatus().state
        if (state == ModelLifecycleState.LOADED || state == ModelLifecycleState.ERROR) {
            appScope.launch {
                try {
                    val latest = inferenceEngine.getModelStatus().state
                    if (latest == ModelLifecycleState.LOADED || latest == ModelLifecycleState.ERROR) {
                        inferenceEngine.unloadModel()
                    }
                } catch (_: Throwable) {}
            }
        }
    }
}
