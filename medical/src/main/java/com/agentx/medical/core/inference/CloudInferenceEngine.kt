package com.agentx.medical.core.inference

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class CloudInferenceEngine(
    var config: CloudModelConfig = CloudModelConfig()
) : InferenceEngine {

    private val tag = "CloudInferenceEngine"

    private companion object {
        val sharedJson = Json { ignoreUnknownKeys = true; isLenient = true }
    }

    @Volatile
    private var activeConnection: HttpURLConnection? = null

    @Volatile
    private var isStopRequested: Boolean = false

    @Volatile
    private var currentStatus: ModelStatus = ModelStatus(
        state = ModelLifecycleState.NOT_LOADED,
        activeModelId = "cloud_${config.modelName}",
        activeModelName = config.modelName
    )

    override suspend fun loadModel(config: ModelConfig) {
        // Cloud models are hosted remotely and ready on-demand
        currentStatus = ModelStatus(
            state = ModelLifecycleState.LOADED,
            activeModelId = "cloud_${this.config.modelName}",
            activeModelName = "${this.config.provider.displayName} (${this.config.modelName})"
        )
    }

    override fun generate(request: InferenceRequest): Flow<GenerationEvent> = channelFlow {
        isStopRequested = false
        currentStatus = currentStatus.copy(state = ModelLifecycleState.GENERATING)
        val startTime = System.currentTimeMillis()
        var totalTokens = 0

        android.util.Log.i(tag, "generate started. Provider=${config.provider}, model=${config.modelName}")

        try {
            when (config.provider) {
                CloudProvider.GEMINI -> {
                    generateGeminiSse(request, onToken = { token ->
                        totalTokens++
                        send(GenerationEvent.Token(token))
                    })
                }
                CloudProvider.CUSTOM_GATEWAY -> {
                    generateOpenAiCompatible(request, onToken = { token ->
                        totalTokens++
                        send(GenerationEvent.Token(token))
                    })
                }
            }

            val duration = System.currentTimeMillis() - startTime
            val promptEstTokens = (request.prompt.length / 4) + ((request.systemPrompt?.length ?: 0) / 4)
            android.util.Log.i(tag, "generate finished successfully. Emitted $totalTokens tokens in ${duration}ms")
            send(
                GenerationEvent.Finished(
                    totalTokens = promptEstTokens + totalTokens,
                    promptTokens = promptEstTokens,
                    completionTokens = totalTokens,
                    durationMs = duration
                )
            )
            currentStatus = currentStatus.copy(state = ModelLifecycleState.LOADED)
        } catch (e: CancellationException) {
            android.util.Log.i(tag, "generate cancelled by user")
            throw e
        } catch (e: Exception) {
            android.util.Log.e(tag, "generate encountered error: ${e.message}", e)
            currentStatus = currentStatus.copy(state = ModelLifecycleState.ERROR, errorMessage = e.message)
            send(GenerationEvent.Error(e, e.message ?: "Cloud generation failed"))
        } finally {
            activeConnection?.disconnect()
            activeConnection = null
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun generateGeminiSse(
        request: InferenceRequest,
        onToken: suspend (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val apiKey = config.apiKeyFor(CloudProvider.GEMINI)
        if (apiKey.isBlank()) {
            throw IllegalStateException("Google Gemini API Key is missing. Please configure your API key in Settings -> Cloud Models.")
        }

        val urlString = "https://generativelanguage.googleapis.com/v1beta/models/${config.modelName}:streamGenerateContent?alt=sse&key=$apiKey"
        val url = URL(urlString)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "text/event-stream")
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
        }
        activeConnection = conn

        // Build Gemini JSON Request payload
        val escapedPrompt = escapeJson(request.prompt)
        val escapedSystem = request.systemPrompt?.let { escapeJson(it) }

        val systemBlock = if (!escapedSystem.isNullOrBlank()) {
            """
            "systemInstruction": {
                "parts": [{"text": "$escapedSystem"}]
            },
            """.trimIndent()
        } else ""

        val groundingBlock = if (config.enableGoogleSearchGrounding) {
            """
            "tools": [{"googleSearch": {}}],
            """.trimIndent()
        } else ""

        val stopsBlock = if (request.stopSequences.isNotEmpty()) {
            val encodedStops = request.stopSequences.take(5).joinToString(",") { "\"${escapeJson(it)}\"" }
            ",\n                    \"stopSequences\": [$encodedStops]"
        } else ""

        val payload = """
            {
                $systemBlock
                $groundingBlock
                "contents": [
                    {
                        "role": "user",
                        "parts": [{"text": "$escapedPrompt"}]
                    }
                ],
                "generationConfig": {
                    "temperature": ${request.temperature},
                    "topP": ${request.topP},
                    "topK": ${request.topK.coerceAtLeast(1)},
                    "maxOutputTokens": ${request.maxTokens}$stopsBlock
                }
            }
        """.trimIndent()

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload)
            writer.flush()
        }

        val responseCode = conn.responseCode
        if (responseCode !in 200..299) {
            val errorBody = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
            throw IllegalStateException("Gemini API Error ($responseCode): $errorBody")
        }

        val groundedCitations = linkedMapOf<String, String>()
        BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                currentCoroutineContext().ensureActive()
                if (isStopRequested) break

                val trimmed = line!!.trim()
                if (trimmed.startsWith("data:")) {
                    val jsonStr = trimmed.removePrefix("data:").trim()
                    if (jsonStr.isNotBlank() && jsonStr != "[DONE]") {
                        try {
                            val parsed = sharedJson.parseToJsonElement(jsonStr).jsonObject
                            val candidates = parsed["candidates"]?.jsonArray
                            val firstCand = candidates?.firstOrNull()?.jsonObject
                            val parts = firstCand
                                ?.get("content")?.jsonObject
                                ?.get("parts")?.jsonArray

                            parts?.forEach { partEl ->
                                val partObj = partEl.jsonObject
                                val isThought = partObj["thought"]?.jsonPrimitive?.booleanOrNull == true
                                val text = partObj["text"]?.jsonPrimitive?.contentOrNull
                                if (!isThought && !text.isNullOrEmpty()) {
                                    onToken(text)
                                }
                            }
                            firstCand?.get("groundingMetadata")?.jsonObject
                                ?.get("groundingChunks")?.jsonArray
                                ?.forEach { chunkEl ->
                                    val webObj = chunkEl.jsonObject["web"]?.jsonObject
                                    val uri = webObj?.get("uri")?.jsonPrimitive?.content
                                    val title = webObj?.get("title")?.jsonPrimitive?.content ?: uri
                                    if (!uri.isNullOrBlank() && !title.isNullOrBlank()) {
                                        groundedCitations[uri] = title
                                    }
                                }
                        } catch (_: Exception) {
                            // Non-fatal chunk parsing error
                        }
                    }
                }
            }
        }
        if (groundedCitations.isNotEmpty()) {
            val footer = buildString {
                append("\n\n---\n**Web Grounding Sources:**\n")
                groundedCitations.entries.take(5).forEachIndexed { i, (uri, title) ->
                    append("- [${i + 1}] [$title]($uri)\n")
                }
            }
            onToken(footer)
        }
    }

    private suspend fun generateOpenAiCompatible(
        request: InferenceRequest,
        onToken: suspend (String) -> Unit
    ) = withContext(Dispatchers.IO) {
        val endpoints = GatewayUrlNormalizer.normalize(config.customBaseUrl)
        val url = URL(endpoints.chatCompletionsUrl)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json, text/event-stream")
            val gatewayApiKey = config.apiKeyFor(CloudProvider.CUSTOM_GATEWAY)
            val effectiveKey = gatewayApiKey.ifBlank { "ax-master-serve-key" }
            setRequestProperty("Authorization", "Bearer $effectiveKey")
            setRequestProperty("X-API-Key", effectiveKey)
            connectTimeout = 15_000
            readTimeout = 60_000
            doOutput = true
        }
        activeConnection = conn

        val escapedPrompt = escapeJson(request.prompt)
        val escapedSystem = request.systemPrompt?.let { escapeJson(it) } ?: "You are a clinical decision support assistant."

        val payload = """
            {
                "model": "${config.modelName}",
                "messages": [
                    {"role": "system", "content": "$escapedSystem"},
                    {"role": "user", "content": "$escapedPrompt"}
                ],
                "stream": true,
                "temperature": ${request.temperature},
                "max_tokens": ${request.maxTokens}
            }
        """.trimIndent()

        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload)
            writer.flush()
        }

        val responseCode = conn.responseCode
        if (responseCode !in 200..299) {
            val errorBody = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: "HTTP $responseCode"
            val friendlyMsg = when (responseCode) {
                401 -> "401 Unauthorized: Invalid or missing API Key. Check the API Key configured in Settings."
                403 -> "403 Forbidden: Client IP has been blocked by the AgentX Serve administrator."
                404 -> "404 Endpoint Not Found: Could not find endpoint at $url. Check your Gateway URL in Settings."
                else -> "Gateway API Error ($responseCode): $errorBody"
            }
            throw IllegalStateException(friendlyMsg)
        }

        val contentType = conn.getHeaderField("Content-Type") ?: ""
        android.util.Log.i(tag, "HTTP $responseCode from $url, Content-Type: $contentType")
        if (contentType.contains("text/event-stream")) {
            // Streaming SSE
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                var line: String?
                var sseChunkCount = 0
                while (reader.readLine().also { line = it } != null) {
                    currentCoroutineContext().ensureActive()
                    if (isStopRequested) break
                    val trimmed = line!!.trim()
                    if (trimmed.startsWith("data:")) {
                        val jsonStr = trimmed.removePrefix("data:").trim()
                        if (jsonStr == "[DONE]") {
                            android.util.Log.i(tag, "Received [DONE] after $sseChunkCount SSE chunks")
                            break
                        }
                        if (jsonStr.isNotBlank()) {
                            try {
                                val parsed = Json.parseToJsonElement(jsonStr).jsonObject
                                val delta = parsed["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                                    ?.get("delta")?.jsonObject
                                val content = delta?.get("content")?.jsonPrimitive?.content
                                if (!content.isNullOrEmpty()) {
                                    sseChunkCount++
                                    onToken(content)
                                }
                            } catch (e: Exception) {
                                android.util.Log.w(tag, "Failed to parse SSE chunk: $jsonStr, error=${e.message}")
                            }
                        }
                    }
                }
            }
        } else {
            // Standard JSON response
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            try {
                val parsed = Json.parseToJsonElement(responseText).jsonObject
                val messageContent = parsed["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                    ?.get("message")?.jsonObject
                    ?.get("content")?.jsonPrimitive?.content

                if (!messageContent.isNullOrEmpty()) {
                    onToken(messageContent)
                } else {
                    val rawOutput = parsed["output"]?.jsonPrimitive?.content
                    if (!rawOutput.isNullOrEmpty()) {
                        onToken(rawOutput)
                    }
                }
            } catch (e: Exception) {
                onToken(responseText)
            }
        }
    }

    override suspend fun stopGeneration() {
        isStopRequested = true
        withContext(Dispatchers.IO) {
            try {
                activeConnection?.disconnect()
            } catch (_: Exception) {}
            activeConnection = null
        }
        currentStatus = currentStatus.copy(state = ModelLifecycleState.LOADED)
    }

    override suspend fun unloadModel() {
        stopGeneration()
        currentStatus = ModelStatus(state = ModelLifecycleState.NOT_LOADED)
    }

    override fun getModelStatus(): ModelStatus = currentStatus

    private fun escapeJson(input: String): String {
        return input
            .replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
