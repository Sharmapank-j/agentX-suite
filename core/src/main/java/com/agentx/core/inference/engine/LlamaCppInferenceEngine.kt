package com.agentx.core.inference.engine

import com.agentx.core.device.CpuTopologyInspector
import com.agentx.core.inference.llamacpp.LlamaCppNativeBridge
import com.agentx.core.inference.model.GenerationEvent
import com.agentx.core.inference.model.GenerationRequest
import com.agentx.core.inference.model.ModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/** Snapshot of native timing and KV-cache prefix reuse metrics for the latest generation run. */
data class InferenceRunStats(
    val promptTokens: Int = 0,
    val cachedPromptTokens: Int = 0,
    val prefillMs: Long = 0L,
    val decodeMs: Long = 0L,
    val generatedTokens: Int = 0,
    val decodeTokensPerSecond: Double = 0.0
) {
    val kvCacheHitPercent: Int
        get() = if (promptTokens > 0) ((cachedPromptTokens * 100.0) / promptTokens).toInt().coerceIn(0, 100) else 0
}

/**
 * Executes GGUF weights with upstream llama.cpp through the shared JNI runtime.
 * The native library is built for each configured Android ABI by CMake/NDK.
 */
class LlamaCppInferenceEngine(
    private val nThreads: Int = CpuTopologyInspector.inspect().recommendedInferenceThreads,
    private val defaultContextLength: Int = 4096,
    private val gpuLayers: Int = -1,
    private val flashAttention: Boolean = true,
    private val kvQuantQ8: Boolean = true,
    private val warmupOnLoad: Boolean = false
) : InferenceEngine {
    override val engineName = "llama.cpp"
    private val handle = AtomicLong(0L)
    private val cancelled = AtomicBoolean(false)
    private val loadMutex = Mutex()
    @Volatile private var currentModel: ModelInfo? = null
    @Volatile private var loadedSignature: String? = null
    @Volatile var loadedMemoryBytes: Long = 0L
        private set
    @Volatile var lastStats: InferenceRunStats? = null
        private set

    val engineBanner: String
        get() = if (LlamaCppNativeBridge.isNativeLoaded) {
            try {
                LlamaCppNativeBridge.nativeGetEngineBanner()
            } catch (_: Throwable) {
                "llama.cpp JNI"
            }
        } else {
            "llama.cpp JNI unavailable"
        }

    val isGpuOffloadSupported: Boolean
        get() = if (LlamaCppNativeBridge.isNativeLoaded) {
            try {
                LlamaCppNativeBridge.nativeIsGpuOffloadSupported()
            } catch (_: Throwable) {
                false
            }
        } else {
            false
        }

    override val isModelLoaded: Boolean get() = handle.get() != 0L
    override val loadedModel: ModelInfo? get() = currentModel

    override suspend fun loadModel(model: ModelInfo): Result<Unit> = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            runCatching {
                val targetContext = minOf(model.contextWindow.takeIf { it > 0 } ?: defaultContextLength, 8192).coerceAtLeast(512)
                val maxAvailableCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
                val targetThreads = nThreads.coerceIn(1, maxAvailableCores)
                val effectiveGpuLayers = if (model.gpuLayers >= 0) model.gpuLayers else gpuLayers
                val effectiveFa = model.flashAttention && flashAttention
                val effectiveKvQ8 = model.kvQuantQ8 && kvQuantQ8
                val effectiveWarmup = model.warmupOnLoad || warmupOnLoad
                val sig = "${model.modelPath}|$targetContext|$targetThreads|$effectiveGpuLayers|$effectiveFa|$effectiveKvQ8"

                if (handle.get() != 0L && loadedSignature == sig) {
                    return@runCatching
                }
                require(LlamaCppNativeBridge.isNativeLoaded) {
                    "The native llama.cpp library is unavailable for this device ABI."
                }
                val path = File(model.modelPath ?: "")
                require(path.exists() && path.isFile && path.extension.equals("gguf", true)) {
                    "Select a readable local .gguf file before loading the model: ${model.modelPath}"
                }
                unloadModelInternal()
                val nativeHandle = LlamaCppNativeBridge.nativeLoadModelWithOptions(
                    modelPath = path.absolutePath,
                    contextLength = targetContext,
                    nThreads = targetThreads,
                    gpuLayers = effectiveGpuLayers,
                    flashAttention = effectiveFa,
                    kvQuantQ8 = effectiveKvQ8,
                    warmup = effectiveWarmup
                )
                check(nativeHandle != 0L) {
                    "llama.cpp could not load this GGUF model. Check model integrity, RAM, and supported architecture."
                }
                handle.set(nativeHandle)
                loadedSignature = sig
                loadedMemoryBytes = LlamaCppNativeBridge.nativeGetMemoryUsage(nativeHandle)

                // Locate and load multimodal vision projector if present
                val projFile = model.mmprojPath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
                    ?: path.parentFile?.listFiles()?.firstOrNull { f ->
                        f.isFile && f.extension.equals("gguf", true) && f.name.contains("mmproj", ignoreCase = true)
                    }
                var visionLoaded = false
                if (projFile != null) {
                    visionLoaded = LlamaCppNativeBridge.nativeLoadVisionProjector(nativeHandle, projFile.absolutePath)
                }
                val supportsVision = visionLoaded || LlamaCppNativeBridge.nativeSupportsVision(nativeHandle)

                currentModel = model.copy(
                    contextWindow = targetContext,
                    mmprojPath = projFile?.absolutePath,
                    supportsVision = supportsVision,
                    gpuLayers = effectiveGpuLayers
                )
            }
        }
    }

    override suspend fun generate(request: GenerationRequest): Flow<GenerationEvent> = channelFlow {
        val nativeHandle = handle.get()
        if (nativeHandle == 0L) {
            send(GenerationEvent.Error(IllegalStateException("No GGUF model is loaded"), "No GGUF model is loaded"))
            return@channelFlow
        }
        cancelled.set(false)
        val started = System.currentTimeMillis()
        var firstTokenTime = 0L
        var emitted = 0
        try {
            val imageBytes = request.imageBase64?.let {
                try {
                    android.util.Base64.decode(it, android.util.Base64.DEFAULT)
                } catch (_: Throwable) { null }
            }
            val hasVision = imageBytes != null && (currentModel?.supportsVision == true || currentModel?.mmprojPath != null)

            emitted = withContext(Dispatchers.IO) {
                if (hasVision) {
                    LlamaCppNativeBridge.nativeGenerateMultimodalWithSampling(
                        contextHandle = nativeHandle,
                        systemPrompt = request.systemPrompt,
                        userPrompt = request.prompt,
                        imageBytes = imageBytes,
                        maxTokens = request.maxTokens.coerceIn(1, 4096),
                        temperature = request.temperature.coerceIn(0f, 2f),
                        topP = request.topP.coerceIn(0.01f, 1.0f),
                        topK = request.topK.coerceAtLeast(1),
                        minP = request.minP.coerceIn(0f, 1f),
                        repetitionPenalty = request.repetitionPenalty.coerceAtLeast(1.0f),
                        seed = request.seed,
                        stopSequences = if (request.stopSequences.isNotEmpty()) request.stopSequences.toTypedArray() else null,
                        callback = LlamaCppNativeBridge.TokenCallback { token ->
                            if (cancelled.get()) {
                                false
                            } else {
                                if (firstTokenTime == 0L) {
                                    firstTokenTime = System.currentTimeMillis()
                                }
                                trySend(GenerationEvent.Token(token))
                                !cancelled.get()
                            }
                        }
                    )
                } else if (!request.grammar.isNullOrBlank()) {
                    LlamaCppNativeBridge.nativeGenerateWithGrammar(
                        contextHandle = nativeHandle,
                        systemPrompt = request.systemPrompt,
                        userPrompt = request.prompt,
                        maxTokens = request.maxTokens.coerceIn(1, 8192),
                        temperature = request.temperature.coerceIn(0f, 2f),
                        topP = request.topP.coerceIn(0.01f, 1.0f),
                        topK = request.topK.coerceAtLeast(1),
                        minP = request.minP.coerceIn(0f, 1f),
                        repetitionPenalty = request.repetitionPenalty.coerceAtLeast(1.0f),
                        seed = request.seed,
                        stopSequences = if (request.stopSequences.isNotEmpty()) request.stopSequences.toTypedArray() else null,
                        grammar = request.grammar,
                        callback = LlamaCppNativeBridge.TokenCallback { token ->
                            if (cancelled.get()) {
                                false
                            } else {
                                if (firstTokenTime == 0L) {
                                    firstTokenTime = System.currentTimeMillis()
                                }
                                trySend(GenerationEvent.Token(token))
                                !cancelled.get()
                            }
                        }
                    )
                } else {
                    LlamaCppNativeBridge.nativeGenerateWithSampling(
                        contextHandle = nativeHandle,
                        systemPrompt = request.systemPrompt,
                        userPrompt = request.prompt,
                        maxTokens = request.maxTokens.coerceIn(1, 8192),
                        temperature = request.temperature.coerceIn(0f, 2f),
                        topP = request.topP.coerceIn(0.01f, 1.0f),
                        topK = request.topK.coerceAtLeast(1),
                        minP = request.minP.coerceIn(0f, 1.0f),
                        repetitionPenalty = request.repetitionPenalty.coerceAtLeast(1.0f),
                        seed = request.seed,
                        stopSequences = if (request.stopSequences.isNotEmpty()) request.stopSequences.toTypedArray() else null,
                        callback = LlamaCppNativeBridge.TokenCallback { token ->
                            if (cancelled.get()) {
                                false
                            } else {
                                if (firstTokenTime == 0L) {
                                    firstTokenTime = System.currentTimeMillis()
                                }
                                trySend(GenerationEvent.Token(token))
                                !cancelled.get()
                            }
                        }
                    )
                }
            }
            check(emitted >= 0) { "llama.cpp failed during prompt evaluation or token generation." }
            if (!cancelled.get()) {
                val durationMs = System.currentTimeMillis() - started
                val statsArr = try {
                    LlamaCppNativeBridge.nativeGetLastStats(nativeHandle)
                } catch (_: Throwable) { LongArray(0) }
                val promptTokens = statsArr.getOrNull(0)?.toInt()?.coerceAtLeast(0) ?: 0
                val cachedTokens = statsArr.getOrNull(1)?.toInt()?.coerceAtLeast(0) ?: 0
                val prefillMs = statsArr.getOrNull(2)?.coerceAtLeast(0L) ?: 0L
                val decodeMs = statsArr.getOrNull(3)?.coerceAtLeast(0L) ?: 0L
                val generatedTokens = statsArr.getOrNull(4)?.toInt()?.coerceAtLeast(emitted) ?: emitted
                val ttft = when {
                    firstTokenTime > 0L -> firstTokenTime - started
                    prefillMs > 0L -> prefillMs
                    else -> durationMs
                }
                val rateWindowMs = decodeMs.takeIf { it > 0L } ?: durationMs.coerceAtLeast(1L)
                val tokPerSec = if (rateWindowMs > 0L) (generatedTokens * 1000.0) / rateWindowMs else 0.0
                lastStats = InferenceRunStats(
                    promptTokens = promptTokens,
                    cachedPromptTokens = cachedTokens,
                    prefillMs = prefillMs,
                    decodeMs = decodeMs,
                    generatedTokens = generatedTokens,
                    decodeTokensPerSecond = tokPerSec
                )
                send(GenerationEvent.Finished(
                    totalTokens = promptTokens + generatedTokens,
                    promptTokens = promptTokens,
                    completionTokens = generatedTokens,
                    durationMs = durationMs,
                    providerId = "llama_cpp",
                    modelId = currentModel?.id ?: "unknown",
                    tokensPerSecond = tokPerSec,
                    ttftMs = ttft,
                    cachedPromptTokens = cachedTokens,
                    prefillMs = prefillMs,
                    decodeMs = decodeMs
                ))
            }
        } catch (error: Throwable) {
            send(GenerationEvent.Error(error, error.message ?: "llama.cpp generation failed"))
        }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)

    suspend fun computeEmbedding(text: String): FloatArray? = withContext(Dispatchers.IO) {
        val nativeHandle = handle.get()
        if (nativeHandle == 0L || text.isBlank()) return@withContext null
        try {
            LlamaCppNativeBridge.nativeComputeEmbedding(nativeHandle, text)
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun cancel(requestId: String) {
        cancelled.set(true)
        handle.get().takeIf { it != 0L }?.let(LlamaCppNativeBridge::nativeCancel)
    }

    private fun unloadModelInternal() {
        cancelled.set(true)
        val old = handle.getAndSet(0L)
        if (old != 0L) {
            LlamaCppNativeBridge.nativeCancel(old)
            LlamaCppNativeBridge.nativeFree(old)
        }
        loadedMemoryBytes = 0L
        loadedSignature = null
        currentModel = null
    }

    override suspend fun unloadModel(): Result<Unit> = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            runCatching {
                unloadModelInternal()
            }
        }
    }
}
