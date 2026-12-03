package com.agentx.core.inference

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
data class ModelConfig(
    val modelId: String,
    val modelPath: String,
    val contextLength: Int = 4096,
    val threads: Int = 4,
    val gpuLayers: Int = -1,
    val batchSize: Int = 512,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val repeatPenalty: Float = 1.1f,
    val seed: Int = 0,
    val mmprojPath: String? = null,
    val flashAttention: Boolean = true,
    val kvQuantQ8: Boolean = true,
    val warmupOnLoad: Boolean = false
)

@Serializable
data class InferenceRequest(
    val prompt: String,
    val systemPrompt: String? = null,
    val maxTokens: Int = 3072,
    val temperature: Float = 0.7f,
    val topP: Float = 0.9f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val seed: Int = 0,
    val stopSequences: List<String> = emptyList(),
    val imageBase64: String? = null,
    val imageMimeType: String? = null,
    val grammar: String? = null
)

sealed interface GenerationEvent {
    data class Token(val text: String) : GenerationEvent
    data class Finished(
        val totalTokens: Int,
        val promptTokens: Int,
        val completionTokens: Int,
        val durationMs: Long,
        val tokensPerSecond: Double = 0.0,
        val ttftMs: Long = 0L,
        val cachedPromptTokens: Int = 0,
        val prefillMs: Long = 0L,
        val decodeMs: Long = 0L
    ) : GenerationEvent
    data class Error(val throwable: Throwable, val message: String) : GenerationEvent
}

@Serializable
enum class ModelLifecycleState {
    NOT_LOADED,
    LOADING,
    LOADED,
    GENERATING,
    ERROR
}

@Serializable
data class ModelStatus(
    val state: ModelLifecycleState,
    val activeModelId: String? = null,
    val activeModelName: String? = null,
    val memoryUsageBytes: Long = 0L,
    val errorMessage: String? = null,
    val supportsVision: Boolean = false,
    val mmprojPath: String? = null,
    val engineBanner: String = "",
    val gpuOffloadSupported: Boolean = false
)

interface InferenceEngine {
    suspend fun loadModel(config: ModelConfig)
    fun generate(request: InferenceRequest): Flow<GenerationEvent>
    suspend fun stopGeneration()
    suspend fun unloadModel()
    fun getModelStatus(): ModelStatus
    suspend fun computeEmbedding(text: String): FloatArray? = null
}
