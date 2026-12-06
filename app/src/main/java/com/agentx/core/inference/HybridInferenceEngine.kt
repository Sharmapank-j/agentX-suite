package com.agentx.core.inference

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

enum class LocalBackendType {
    @Deprecated("Legacy alias, maps to LLAMA_CPP")
    AIR_LLM,
    LLAMA_CPP     // In-memory mapped GGUF engine via native llama.cpp
}

class HybridInferenceEngine(
    val llamaEngine: InferenceEngine = LlamaCppEngine(),
    val cloudEngine: CloudInferenceEngine = CloudInferenceEngine(),
    var activeLocalBackend: LocalBackendType = LocalBackendType.LLAMA_CPP
) : InferenceEngine {

    // Overload constructor for backwards compatibility with existing test suites
    constructor(
        localEngine: InferenceEngine,
        cloudEngine: CloudInferenceEngine = CloudInferenceEngine()
    ) : this(
        llamaEngine = localEngine,
        cloudEngine = cloudEngine,
        activeLocalBackend = LocalBackendType.LLAMA_CPP
    )

    var inferenceMode: InferenceMode = InferenceMode.LOCAL_ONLY

    /** Optional hook invoked right before local fallback generation when no local model is loaded yet. */
    var onBeforeLocalFallback: (suspend () -> Unit)? = null

    fun hasCloudConfiguration(): Boolean =
        cloudEngine.config.provider == CloudProvider.CUSTOM_GATEWAY ||
            cloudEngine.config.apiKeyFor(CloudProvider.GEMINI).isNotBlank()

    val localEngine: InferenceEngine
        get() = llamaEngine

    override suspend fun loadModel(config: ModelConfig) {
        localEngine.loadModel(config)
    }

    override fun generate(request: InferenceRequest): Flow<GenerationEvent> = flow {
        when (inferenceMode) {
            InferenceMode.LOCAL_ONLY -> {
                localEngine.generate(request).collect { emit(it) }
            }
            InferenceMode.CLOUD_ONLY -> {
                cloudEngine.generate(request).collect { emit(it) }
            }
            InferenceMode.HYBRID_AUTO -> {
                if (hasCloudConfiguration()) {
                    var hasEmittedCloudToken = false
                    var cloudFailed = false
                    var lastCloudError: GenerationEvent.Error? = null

                    try {
                        cloudEngine.generate(request).collect { event ->
                            when (event) {
                                is GenerationEvent.Token -> {
                                    hasEmittedCloudToken = true
                                    emit(event)
                                }
                                is GenerationEvent.Finished -> {
                                    emit(event)
                                }
                                is GenerationEvent.Error -> {
                                    if (!hasEmittedCloudToken) {
                                        cloudFailed = true
                                        lastCloudError = event
                                    } else {
                                        emit(event)
                                    }
                                }
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        if (!hasEmittedCloudToken) {
                            cloudFailed = true
                            lastCloudError = GenerationEvent.Error(e, e.message ?: "Cloud generation failed")
                        } else {
                            emit(GenerationEvent.Error(e, e.message ?: "Cloud generation failed"))
                        }
                    }

                    if (cloudFailed) {
                        var localLoaded = localEngine.getModelStatus().state == ModelLifecycleState.LOADED ||
                            localEngine.getModelStatus().state == ModelLifecycleState.GENERATING
                        if (!localLoaded) {
                            onBeforeLocalFallback?.invoke()
                            localLoaded = localEngine.getModelStatus().state == ModelLifecycleState.LOADED ||
                                localEngine.getModelStatus().state == ModelLifecycleState.GENERATING
                        }
                        if (!localLoaded && lastCloudError != null) {
                            emit(
                                GenerationEvent.Error(
                                    lastCloudError!!.throwable,
                                    "Cloud failed (${lastCloudError!!.message}) and no local GGUF fallback model is loaded."
                                )
                            )
                        } else {
                            localEngine.generate(request).collect { emit(it) }
                        }
                    }
                } else {
                    localEngine.generate(request).collect { emit(it) }
                }
            }
        }
    }

    override suspend fun stopGeneration() {
        cloudEngine.stopGeneration()
        localEngine.stopGeneration()
    }

    override suspend fun unloadModel() {
        cloudEngine.unloadModel()
        localEngine.unloadModel()
    }

    override fun getModelStatus(): ModelStatus {
        return when (inferenceMode) {
            InferenceMode.LOCAL_ONLY -> localEngine.getModelStatus()
            InferenceMode.CLOUD_ONLY -> cloudEngine.getModelStatus()
            InferenceMode.HYBRID_AUTO -> {
                val cloudStat = cloudEngine.getModelStatus()
                if (cloudStat.state == ModelLifecycleState.GENERATING) cloudStat
                else localEngine.getModelStatus()
            }
        }
    }
}
