package com.agentx.core.inference

import com.agentx.core.inference.llamacpp.LlamaCppNativeBridge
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

/** App-facing adapter over the shared upstream llama.cpp JNI runtime. */
class LlamaCppEngine : InferenceEngine {
    private val handle = AtomicLong(0L)
    private val cancelled = AtomicBoolean(false)
    private val loadMutex = Mutex()
    @Volatile private var loadedSignature: String? = null
    @Volatile private var status = ModelStatus(ModelLifecycleState.NOT_LOADED)

    override suspend fun loadModel(config: ModelConfig) = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            val targetContext = minOf(config.contextLength, 8192).coerceAtLeast(512)
            val targetThreads = config.threads.coerceIn(1, Runtime.getRuntime().availableProcessors().coerceAtMost(8))
            val sig = "${config.modelId}|${config.modelPath}|$targetContext|$targetThreads|${config.gpuLayers}|${config.flashAttention}|${config.kvQuantQ8}"
            if (handle.get() != 0L && loadedSignature == sig &&
                (status.state == ModelLifecycleState.LOADED || status.state == ModelLifecycleState.GENERATING)) {
                return@withLock
            }
            status = ModelStatus(ModelLifecycleState.LOADING, activeModelId = config.modelId)
            try {
                check(LlamaCppNativeBridge.isNativeLoaded) { "Native llama.cpp is unavailable for this device ABI." }
                val file = File(config.modelPath)
                require(file.exists() && file.isFile && file.extension.equals("gguf", true)) {
                    "Choose a readable local .gguf model file: ${config.modelPath}"
                }
                unloadModelInternal()
                val loaded = LlamaCppNativeBridge.nativeLoadModelWithOptions(
                    modelPath = file.absolutePath,
                    contextLength = targetContext,
                    nThreads = targetThreads,
                    gpuLayers = config.gpuLayers,
                    flashAttention = config.flashAttention,
                    kvQuantQ8 = config.kvQuantQ8,
                    warmup = config.warmupOnLoad
                )
                check(loaded != 0L) { "llama.cpp failed to load the GGUF model. Check RAM, file integrity, and model architecture." }
                handle.set(loaded)
                loadedSignature = sig

                // Locate and load multimodal vision projector if available
                val projFile = config.mmprojPath?.let { File(it) }?.takeIf { it.exists() && it.isFile }
                    ?: file.parentFile?.listFiles()?.firstOrNull { f ->
                        f.isFile && f.extension.equals("gguf", true) && f.name.contains("mmproj", ignoreCase = true)
                    }
                var visionLoaded = false
                if (projFile != null) {
                    visionLoaded = LlamaCppNativeBridge.nativeLoadVisionProjector(loaded, projFile.absolutePath)
                }
                val supportsVision = visionLoaded || LlamaCppNativeBridge.nativeSupportsVision(loaded)
                val banner = try { LlamaCppNativeBridge.nativeGetEngineBanner() } catch (_: Throwable) { "" }
                val gpuSupported = try { LlamaCppNativeBridge.nativeIsGpuOffloadSupported() } catch (_: Throwable) { false }

                status = ModelStatus(
                    state = ModelLifecycleState.LOADED,
                    activeModelId = config.modelId,
                    activeModelName = file.name,
                    memoryUsageBytes = LlamaCppNativeBridge.nativeGetMemoryUsage(loaded),
                    supportsVision = supportsVision,
                    mmprojPath = projFile?.absolutePath,
                    engineBanner = banner,
                    gpuOffloadSupported = gpuSupported
                )
            } catch (error: Throwable) {
                status = ModelStatus(ModelLifecycleState.ERROR, config.modelId, errorMessage = error.message)
                throw error
            }
        }
    }

    companion object {
        @Volatile var appContext: android.content.Context? = null
    }

    override fun generate(request: InferenceRequest): Flow<GenerationEvent> = channelFlow {
        val nativeHandle = handle.get()
        if (nativeHandle == 0L) {
            send(GenerationEvent.Error(IllegalStateException("No GGUF model is loaded"), "No GGUF model is loaded"))
            return@channelFlow
        }
        cancelled.set(false)
        status = status.copy(state = ModelLifecycleState.GENERATING)
        val started = System.currentTimeMillis()
        var firstTokenTime = 0L
        var count = 0
        val wakeLock = appContext?.let { ctx ->
            try {
                val pm = ctx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                pm?.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "agentx:inference_wakelock")?.apply {
                    setReferenceCounted(false)
                    acquire(10 * 60 * 1000L) // 10 minutes max generation safeguard
                }
            } catch (_: Throwable) { null }
        }
        try {
            val imageBytes = request.imageBase64?.let {
                try {
                    android.util.Base64.decode(it, android.util.Base64.DEFAULT)
                } catch (_: Throwable) { null }
            }
            val hasVision = imageBytes != null && (status.supportsVision || status.mmprojPath != null)

            count = withContext(Dispatchers.IO) {
                if (hasVision) {
                    LlamaCppNativeBridge.nativeGenerateMultimodalWithSampling(
                        contextHandle = nativeHandle,
                        systemPrompt = request.systemPrompt,
                        userPrompt = request.prompt,
                        imageBytes = imageBytes,
                        maxTokens = request.maxTokens.coerceIn(1, 8192),
                        temperature = request.temperature.coerceIn(0f, 2f),
                        topP = request.topP.coerceIn(0.01f, 1.0f),
                        topK = request.topK.coerceAtLeast(1),
                        minP = request.minP.coerceIn(0f, 1f),
                        repetitionPenalty = request.repeatPenalty.coerceAtLeast(1.0f),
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
                        repetitionPenalty = request.repeatPenalty.coerceAtLeast(1.0f),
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
                        repetitionPenalty = request.repeatPenalty.coerceAtLeast(1.0f),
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
            if (count < 0) throw IllegalStateException("llama.cpp failed during prompt evaluation or token generation.")
            if (!cancelled.get()) {
                val durationMs = System.currentTimeMillis() - started
                val statsArr = try { LlamaCppNativeBridge.nativeGetLastStats(nativeHandle) } catch (_: Throwable) { LongArray(0) }
                val promptTokens = statsArr.getOrNull(0)?.toInt()?.coerceAtLeast(0) ?: 0
                val cachedTokens = statsArr.getOrNull(1)?.toInt()?.coerceAtLeast(0) ?: 0
                val prefillMs = statsArr.getOrNull(2)?.coerceAtLeast(0L) ?: 0L
                val decodeMs = statsArr.getOrNull(3)?.coerceAtLeast(0L) ?: 0L
                val generatedTokens = statsArr.getOrNull(4)?.toInt()?.coerceAtLeast(count) ?: count
                val ttft = when {
                    firstTokenTime > 0L -> firstTokenTime - started
                    prefillMs > 0L -> prefillMs
                    else -> durationMs
                }
                val rateWindowMs = decodeMs.takeIf { it > 0L } ?: durationMs.coerceAtLeast(1L)
                val tokPerSec = if (rateWindowMs > 0L) (generatedTokens * 1000.0) / rateWindowMs else 0.0
                send(GenerationEvent.Finished(
                    totalTokens = promptTokens + generatedTokens,
                    promptTokens = promptTokens,
                    completionTokens = generatedTokens,
                    durationMs = durationMs,
                    tokensPerSecond = tokPerSec,
                    ttftMs = ttft,
                    cachedPromptTokens = cachedTokens,
                    prefillMs = prefillMs,
                    decodeMs = decodeMs
                ))
            }
        } catch (error: Throwable) {
            send(GenerationEvent.Error(error, error.message ?: "Native inference failed"))
        } finally {
            try {
                if (wakeLock?.isHeld == true) wakeLock.release()
            } catch (_: Throwable) { }
            status = status.copy(state = if (handle.get() == 0L) ModelLifecycleState.NOT_LOADED else ModelLifecycleState.LOADED)
        }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)

    override suspend fun stopGeneration() {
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
        loadedSignature = null
        status = ModelStatus(ModelLifecycleState.NOT_LOADED)
    }

    override suspend fun unloadModel() = withContext(Dispatchers.IO) {
        loadMutex.withLock {
            unloadModelInternal()
        }
    }

    override suspend fun computeEmbedding(text: String): FloatArray? = withContext(Dispatchers.IO) {
        val nativeHandle = handle.get()
        if (nativeHandle == 0L || text.isBlank()) return@withContext null
        try {
            LlamaCppNativeBridge.nativeComputeEmbedding(nativeHandle, text)
        } catch (_: Throwable) {
            null
        }
    }

    override fun getModelStatus(): ModelStatus = status
}
