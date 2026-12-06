package com.agentx.admin.server

import android.content.Context
import android.os.Environment
import com.agentx.admin.models.LocalModelStatus
import com.agentx.admin.models.LocalServerModel
import com.agentx.core.inference.engine.InferenceRunStats
import com.agentx.core.inference.engine.LlamaCppInferenceEngine
import com.agentx.core.inference.gguf.GgufMetadataParser
import com.agentx.core.inference.model.GenerationEvent
import com.agentx.core.inference.model.GenerationRequest
import com.agentx.core.inference.model.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * On-Device Local Model Server Engine for AgentX Serve.
 *
 * Provides model discovery and executes user-imported GGUF files through the shared native llama.cpp runtime.
 *
 * Supports both pre-configured curated edge models and user-chosen models stored in phone storage (.gguf).
 */
class LocalModelServerEngine(
    val thermalManager: ThermalBatteryManager? = null
) {

    private val mutex = Mutex()
    private val isCancelled = AtomicBoolean(false)

    val totalCpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
    private var _cpuThreads: Int = (totalCpuCores - 1).coerceAtLeast(1)
    val cpuThreads: Int get() = _cpuThreads

    @Volatile private var _flashAttentionEnabled: Boolean = true
    val flashAttentionEnabled: Boolean get() = _flashAttentionEnabled

    @Volatile private var _kvQuantQ8Enabled: Boolean = true
    val kvQuantQ8Enabled: Boolean get() = _kvQuantQ8Enabled

    @Volatile private var _gpuOffloadEnabled: Boolean = true
    val gpuOffloadEnabled: Boolean get() = _gpuOffloadEnabled

    @Volatile private var _gpuLayers: Int = -1
    val gpuLayers: Int get() = _gpuLayers

    @Volatile private var _defaultContextLength: Int = 4096
    val defaultContextLength: Int get() = _defaultContextLength

    @Volatile private var _defaultMinP: Float = 0.05f
    val defaultMinP: Float get() = _defaultMinP

    @Volatile private var _lastStats: InferenceRunStats = InferenceRunStats()
    val lastStats: InferenceRunStats get() = _lastStats

    private var inferenceEngine = buildEngine()

    val engineBanner: String get() = inferenceEngine.engineBanner
    val isGpuOffloadSupported: Boolean get() = inferenceEngine.isGpuOffloadSupported

    private fun buildEngine(): LlamaCppInferenceEngine = LlamaCppInferenceEngine(
        nThreads = _cpuThreads,
        defaultContextLength = _defaultContextLength,
        gpuLayers = if (_gpuOffloadEnabled) _gpuLayers else 0,
        flashAttention = _flashAttentionEnabled,
        kvQuantQ8 = _kvQuantQ8Enabled
    )

    suspend fun setCpuThreads(threads: Int): Boolean = withContext(Dispatchers.IO) {
        val clamped = threads.coerceIn(1, totalCpuCores)
        if (_cpuThreads == clamped && inferenceEngine.isModelLoaded) return@withContext true
        _cpuThreads = clamped
        if (_activeModel.isLoaded && _activeModel.filePath != null) {
            loadModel(_activeModel.id)
        } else {
            inferenceEngine = buildEngine()
            true
        }
    }

    suspend fun setEngineOptions(
        flashAttention: Boolean = _flashAttentionEnabled,
        kvQuantQ8: Boolean = _kvQuantQ8Enabled,
        contextLength: Int = _defaultContextLength,
        minP: Float = _defaultMinP,
        gpuOffloadEnabled: Boolean = _gpuOffloadEnabled,
        gpuLayers: Int = _gpuLayers
    ): Boolean = withContext(Dispatchers.IO) {
        val clampedCtx = contextLength.coerceIn(1024, 8192)
        val clampedMinP = minP.coerceIn(0f, 0.5f)
        val reloadNeeded = _flashAttentionEnabled != flashAttention ||
            _kvQuantQ8Enabled != kvQuantQ8 ||
            _defaultContextLength != clampedCtx ||
            _gpuOffloadEnabled != gpuOffloadEnabled ||
            _gpuLayers != gpuLayers
        _flashAttentionEnabled = flashAttention
        _kvQuantQ8Enabled = kvQuantQ8
        _defaultContextLength = clampedCtx
        _defaultMinP = clampedMinP
        _gpuOffloadEnabled = gpuOffloadEnabled
        _gpuLayers = gpuLayers
        if (reloadNeeded) {
            if (_activeModel.isLoaded && _activeModel.filePath != null) {
                return@withContext loadModel(_activeModel.id)
            } else {
                inferenceEngine = buildEngine()
            }
        }
        true
    }

    val curatedCatalog = listOf(
        LocalServerModel(
            id = "llama-3.2-3b",
            name = "Llama-3.2-3B-Instruct",
            architecture = "Llama",
            parameterCount = "3.2B",
            quantization = "Q4_K_M",
            contextWindow = 4096,
            memoryFootprintMb = 0L,
            description = "Meta's flagship mobile conversational & reasoning model. Excellent all-rounder for general assistance and tool calling.",
            isLoaded = false,
            isServing = false
        ),
        LocalServerModel(
            id = "deepseek-r1-1.5b",
            name = "DeepSeek-R1-Distill-1.5B",
            architecture = "Qwen2",
            parameterCount = "1.5B",
            quantization = "Q4_K_M",
            contextWindow = 8192,
            memoryFootprintMb = 0L,
            description = "High-efficiency distilled reasoning model specialized in multi-step deduction, math, and code logic.",
            isLoaded = false,
            isServing = false
        ),
        LocalServerModel(
            id = "qwen-2.5-coder-3b",
            name = "Qwen-2.5-Coder-3B",
            architecture = "Qwen2",
            parameterCount = "3.1B",
            quantization = "Q4_K_M",
            contextWindow = 4096,
            memoryFootprintMb = 0L,
            description = "Alibaba's specialized code synthesis engine for Kotlin, Python, TypeScript, and software architecture.",
            isLoaded = false,
            isServing = false
        ),
        LocalServerModel(
            id = "biomistral-7b",
            name = "BioMistral-7B",
            architecture = "Mistral",
            parameterCount = "7.2B",
            quantization = "Q4_K_M",
            contextWindow = 4096,
            memoryFootprintMb = 0L,
            description = "Biomedical foundation model fine-tuned on PubMed Central and clinical practice guidelines.",
            isLoaded = false,
            isServing = false
        ),
        LocalServerModel(
            id = "phi-3.5-mini",
            name = "Phi-3.5-Mini-Instruct",
            architecture = "Phi-3",
            parameterCount = "3.8B",
            quantization = "Q4_K_M",
            contextWindow = 4096,
            memoryFootprintMb = 0L,
            description = "Microsoft's state-of-the-art compact reasoning model with high benchmark scores across math and logic.",
            isLoaded = false,
            isServing = false
        )
    )

    private val _storageModels = mutableListOf<LocalServerModel>()
    val storageModels: List<LocalServerModel>
        get() = synchronized(_storageModels) { _storageModels.toList() }

    val allAvailableModels: List<LocalServerModel>
        get() = (synchronized(_storageModels) { _storageModels.toList() } + curatedCatalog).map { model ->
            if (_activeModel.isLoaded && model.id == _activeModel.id) {
                model.copy(
                    isLoaded = true,
                    isServing = _status == LocalModelStatus.GENERATING,
                    memoryFootprintMb = _activeModel.memoryFootprintMb
                )
            } else {
                model.copy(isLoaded = false, isServing = false)
            }
        }

    private var _activeModel = curatedCatalog.first().copy(isLoaded = false, isServing = false)
    val activeModel: LocalServerModel get() = _activeModel

    private var _status = LocalModelStatus.NOT_LOADED
    val status: LocalModelStatus get() = _status

    private val _activeModelFlow = MutableStateFlow(_activeModel)
    val activeModelFlow: StateFlow<LocalServerModel> = _activeModelFlow.asStateFlow()

    private val _statusFlow = MutableStateFlow(_status)
    val statusFlow: StateFlow<LocalModelStatus> = _statusFlow.asStateFlow()

    private val _storageModelsFlow = MutableStateFlow<List<LocalServerModel>>(emptyList())
    val storageModelsFlow: StateFlow<List<LocalServerModel>> = _storageModelsFlow.asStateFlow()

    private fun emitState() {
        _activeModelFlow.value = _activeModel
        _statusFlow.value = _status
        _storageModelsFlow.value = synchronized(_storageModels) { _storageModels.toList() }
    }

    fun registerStorageModel(
        name: String,
        filePath: String,
        fileSizeBytes: Long,
        mmprojPath: String? = null,
        supportsVision: Boolean = false
    ): LocalServerModel {
        val sanitizedId = "storage_" + name.replace("[^a-zA-Z0-9._-]".toRegex(), "_")
        synchronized(_storageModels) {
            val existing = _storageModels.find { it.id == sanitizedId || it.filePath == filePath }
            if (existing != null) {
                return existing
            }
        }

        val meta = try {
            val f = File(filePath)
            if (f.exists() && f.isFile && f.canRead()) {
                f.inputStream().use { GgufMetadataParser.parse(it) }.takeIf { it.isValid }
            } else null
        } catch (_: Exception) { null }

        val arch = meta?.architecture?.takeIf { it.isNotBlank() && it != "unknown" } ?: detectArchitecture(name)
        val params = detectParameters(name, fileSizeBytes)
        val quant = meta?.quantization?.takeIf { it.isNotBlank() && it != "Unknown" } ?: detectQuantization(name)
        val ctxLen = meta?.contextLength?.coerceIn(512, 8192) ?: _defaultContextLength
        val ramMb = computeLayerStreamingRamMb(fileSizeBytes)

        val newModel = LocalServerModel(
            id = sanitizedId,
            name = meta?.name?.takeIf { it.isNotBlank() && it != "GGUF Model" } ?: name.removeSuffix(".gguf"),
            architecture = arch,
            parameterCount = params,
            quantization = quant,
            contextWindow = ctxLen,
            memoryFootprintMb = ramMb,
            description = if (supportsVision) "Discovered multimodal vision model with paired projector." else "Discovered model file.",
            isLoaded = false,
            isServing = false,
            filePath = filePath,
            fileSizeBytes = fileSizeBytes,
            isCustomStorageModel = true,
            mmprojPath = mmprojPath,
            supportsVision = supportsVision
        )
        synchronized(_storageModels) {
            val again = _storageModels.find { it.id == sanitizedId || it.filePath == filePath }
            if (again != null) return again
            _storageModels.add(0, newModel)
        }
        emitState()
        return newModel
    }

    fun removeStorageModel(modelId: String): Boolean {
        val removed = synchronized(_storageModels) { _storageModels.removeAll { it.id == modelId } }
        if (_activeModel.id == modelId) {
            _activeModel = curatedCatalog.first().copy(isLoaded = false, isServing = false)
        }
        if (removed) emitState()
        return removed
    }

    fun scanStorageForModels(context: Context): List<LocalServerModel> {
        val discovered = mutableListOf<LocalServerModel>()
        val candidateDirs = mutableListOf<File>()

        try {
            val internalModels = File(context.filesDir, "models")
            if (internalModels.exists() && internalModels.isDirectory) {
                candidateDirs.add(internalModels)
            }
        } catch (_: Exception) {}

        try {
            val appModels = File(context.getExternalFilesDir(null), "models")
            if (appModels.exists() && appModels.isDirectory) {
                candidateDirs.add(appModels)
            }
        } catch (_: Exception) {}

        try {
            val downloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (downloads != null && downloads.exists() && downloads.isDirectory) {
                candidateDirs.add(downloads)
            }
        } catch (_: Exception) {}

        try {
            val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
            if (docs != null && docs.exists() && docs.isDirectory) {
                candidateDirs.add(docs)
            }
        } catch (_: Exception) {}

        try {
            val rawDownload = File(Environment.getExternalStorageDirectory(), "Download")
            if (rawDownload.exists() && rawDownload.isDirectory) {
                candidateDirs.add(rawDownload)
            }
        } catch (_: Exception) {}

        try {
            val sdcardDownload = File("/sdcard/Download")
            if (sdcardDownload.exists() && sdcardDownload.isDirectory) {
                candidateDirs.add(sdcardDownload)
            }
        } catch (_: Exception) {}

        for (dir in candidateDirs) {
            try {
                val files = dir.listFiles() ?: continue
                val mmprojFile = files.firstOrNull { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) && it.name.contains("mmproj", ignoreCase = true) }
                files.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) && !it.name.contains("mmproj", ignoreCase = true) }.forEach { file ->
                    val registered = registerStorageModel(
                        file.name,
                        file.absolutePath,
                        file.length(),
                        mmprojPath = mmprojFile?.absolutePath,
                        supportsVision = mmprojFile != null
                    )
                    if (!discovered.any { it.id == registered.id }) {
                        discovered.add(registered)
                    }
                }
            } catch (_: Exception) {}
        }

        if (discovered.isNotEmpty() && (_activeModel.filePath == null || !_activeModel.isLoaded)) {
            _activeModel = discovered.first().copy(isLoaded = false, isServing = false)
        }
        emitState()

        return discovered
    }

    /**
     * Catalog entries are metadata only. Only a selected local GGUF file can be loaded and served.
     */
    suspend fun loadModel(modelId: String): Boolean = withContext(Dispatchers.IO) {
        mutex.withLock {
            val selected = allAvailableModels.firstOrNull {
                it.filePath != null && (
                    it.id == modelId ||
                    it.name.equals(modelId, ignoreCase = true) ||
                    it.name.equals(modelId.removeSuffix(".gguf"), ignoreCase = true) ||
                    it.id.endsWith(modelId, ignoreCase = true) ||
                    it.filePath == modelId
                )
            } ?: allAvailableModels.firstOrNull { it.filePath != null }
              ?: return@withLock false
            val path = selected.filePath ?: return@withLock false
            _status = LocalModelStatus.LOADING
            emitState()
            inferenceEngine = buildEngine()
            val targetCtx = minOf(selected.contextWindow, _defaultContextLength).coerceIn(512, 8192)
            val modelInfo = ModelInfo(
                id = selected.id,
                name = selected.name,
                parameters = selected.parameterCount,
                quantization = selected.quantization,
                contextWindow = targetCtx,
                memoryFootprintMb = selected.memoryFootprintMb,
                isLocal = true,
                providerId = "agentx_serve_local",
                modelPath = path,
                mmprojPath = selected.mmprojPath,
                supportsVision = selected.supportsVision,
                flashAttention = _flashAttentionEnabled,
                kvQuantQ8 = _kvQuantQ8Enabled,
                gpuLayers = if (_gpuOffloadEnabled) _gpuLayers else 0
            )
            val result = inferenceEngine.loadModel(modelInfo)
            if (result.isFailure) {
                _status = LocalModelStatus.NOT_LOADED
                emitState()
                return@withLock false
            }
            val measuredMb = (inferenceEngine.loadedMemoryBytes / (1024L * 1024L))
            _activeModel = selected.copy(
                isLoaded = true,
                isServing = false,
                memoryFootprintMb = if (measuredMb > 0L) measuredMb else selected.memoryFootprintMb,
                mmprojPath = inferenceEngine.loadedModel?.mmprojPath ?: selected.mmprojPath,
                supportsVision = inferenceEngine.loadedModel?.supportsVision ?: selected.supportsVision
            )
            _status = LocalModelStatus.LOADED
            emitState()
            true
        }
    }

    suspend fun stopGeneration() {
        isCancelled.set(true)
        inferenceEngine.cancel("admin-console")
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        mutex.withLock {
            isCancelled.set(true)
            inferenceEngine.unloadModel()
            _activeModel = _activeModel.copy(isLoaded = false, isServing = false)
            _status = LocalModelStatus.NOT_LOADED
            emitState()
        }
    }

    fun generateCompletionStream(
        prompt: String,
        systemPrompt: String? = null,
        temperature: Float = 0.7f,
        maxTokens: Int = 1024,
        imageBase64: String? = null,
        topP: Float = 0.9f,
        topK: Int = 40,
        minP: Float = _defaultMinP,
        repetitionPenalty: Float = 1.1f,
        seed: Int = 0
    ): Flow<String> = flow {
        if (!inferenceEngine.isModelLoaded && _activeModel.filePath != null) {
            loadModel(_activeModel.id)
        }
        check(inferenceEngine.isModelLoaded) { "Load a local GGUF model before serving completions." }
        _status = LocalModelStatus.GENERATING
        try {
            inferenceEngine.generate(
                GenerationRequest(
                    prompt = prompt,
                    systemPrompt = systemPrompt,
                    temperature = temperature.coerceIn(0f, 2f),
                    topP = topP.coerceIn(0.01f, 1.0f),
                    topK = topK.coerceAtLeast(1),
                    minP = minP.coerceIn(0f, 1.0f),
                    repetitionPenalty = repetitionPenalty.coerceAtLeast(1.0f),
                    seed = seed,
                    maxTokens = maxTokens.coerceIn(1, 8192),
                    imageBase64 = imageBase64
                )
            ).collect { event ->
                when (event) {
                    is GenerationEvent.Token -> emit(event.text)
                    is GenerationEvent.Error -> throw IllegalStateException(event.message, event.cause)
                    is GenerationEvent.Finished -> {
                        _lastStats = InferenceRunStats(
                            promptTokens = event.promptTokens,
                            cachedPromptTokens = event.cachedPromptTokens,
                            prefillMs = event.prefillMs,
                            decodeMs = event.decodeMs,
                            generatedTokens = event.completionTokens,
                            decodeTokensPerSecond = event.tokensPerSecond
                        )
                    }
                }
            }
        } finally {
            _status = if (inferenceEngine.isModelLoaded) LocalModelStatus.LOADED else LocalModelStatus.NOT_LOADED
        }
    }

    suspend fun generateCompletionSync(
        prompt: String,
        systemPrompt: String? = null,
        temperature: Float = 0.7f,
        maxTokens: Int = 1024,
        imageBase64: String? = null,
        topP: Float = 0.9f,
        topK: Int = 40,
        minP: Float = _defaultMinP,
        repetitionPenalty: Float = 1.1f,
        seed: Int = 0
    ): String = withContext(Dispatchers.IO) {
        val sb = java.lang.StringBuilder()
        generateCompletionStream(
            prompt = prompt,
            systemPrompt = systemPrompt,
            temperature = temperature,
            maxTokens = maxTokens,
            imageBase64 = imageBase64,
            topP = topP,
            topK = topK,
            minP = minP,
            repetitionPenalty = repetitionPenalty,
            seed = seed
        ).collect { token ->
            sb.append(token)
        }
        sb.toString()
    }

    private val embeddingCache = object : LinkedHashMap<String, FloatArray>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, FloatArray>?): Boolean = size > 256
    }

    suspend fun computeEmbedding(text: String): FloatArray? {
        synchronized(embeddingCache) {
            embeddingCache[text]?.let { return it }
        }
        if (!inferenceEngine.isModelLoaded && _activeModel.filePath != null) {
            loadModel(_activeModel.id)
        }
        val vec = inferenceEngine.computeEmbedding(text) ?: return null
        synchronized(embeddingCache) {
            embeddingCache[text] = vec
        }
        return vec
    }

    companion object {
        private val PARAMS_REGEX = Regex("(\\d+(\\.\\d+)?)[bB]")
        private val QUANT_REGEX = Regex("Q\\d+_[A-Z0-9_]+")

        fun detectArchitecture(fileName: String): String {
            val lower = fileName.lowercase()
            return when {
                lower.contains("llama") -> "Llama"
                lower.contains("mistral") -> "Mistral"
                lower.contains("deepseek") -> "DeepSeek"
                lower.contains("qwen") -> "Qwen"
                lower.contains("phi") -> "Phi"
                lower.contains("gemma") -> "Gemma"
                lower.contains("biomistral") -> "BioMistral"
                lower.contains("starcoder") -> "StarCoder"
                else -> "Transformer"
            }
        }

        fun detectParameters(fileName: String, fileSizeBytes: Long): String {
            val lower = fileName.lowercase()
            val match = PARAMS_REGEX.find(lower)
            if (match != null) {
                return match.groupValues[1] + "B"
            }
            return "Unknown"
        }

        fun detectQuantization(fileName: String): String {
            val upper = fileName.uppercase()
            val match = QUANT_REGEX.find(upper)
            return match?.value ?: if (upper.contains("FP16")) "FP16" else "Unknown"
        }

        fun computeLayerStreamingRamMb(fileSizeBytes: Long): Long = 0L // Unknown until a real runtime measures allocation.

    }
}
