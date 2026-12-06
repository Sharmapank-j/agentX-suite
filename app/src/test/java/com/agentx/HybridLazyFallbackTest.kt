package com.agentx

import com.agentx.core.inference.CloudInferenceEngine
import com.agentx.core.inference.CloudModelConfig
import com.agentx.core.inference.CloudProvider
import com.agentx.core.inference.GenerationEvent
import com.agentx.core.inference.HybridInferenceEngine
import com.agentx.core.inference.InferenceEngine
import com.agentx.core.inference.InferenceMode
import com.agentx.core.inference.InferenceRequest
import com.agentx.core.inference.ModelConfig
import com.agentx.core.inference.ModelLifecycleState
import com.agentx.core.inference.ModelStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import kotlin.concurrent.thread

class HybridLazyFallbackTest {

    private class FakeLocalEngine : InferenceEngine {
        var generateCalls = 0
        var status = ModelStatus(ModelLifecycleState.NOT_LOADED)

        override suspend fun loadModel(config: ModelConfig) {
            status = ModelStatus(ModelLifecycleState.LOADED, config.modelId, config.modelId)
        }

        override fun generate(request: InferenceRequest): Flow<GenerationEvent> = flow {
            generateCalls++
            emit(GenerationEvent.Token("local-ok"))
            emit(GenerationEvent.Finished(2, 1, 1, 10))
        }

        override suspend fun stopGeneration() {}
        override suspend fun unloadModel() { status = ModelStatus(ModelLifecycleState.NOT_LOADED) }
        override fun getModelStatus(): ModelStatus = status
    }

    @Test
    fun hybridAutoDoesNotInvokeLocalFallbackWhenGatewaySucceeds() = runBlocking {
        val server = ServerSocket(0)
        val port = server.localPort
        val t = thread(isDaemon = true) {
            runCatching {
                server.accept().use { sock ->
                    val reader = sock.getInputStream().bufferedReader()
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (line.isEmpty()) break
                    }
                    val sseBody = "data: {\"choices\":[{\"delta\":{\"content\":\"cloud-ok\"}}]}\n\ndata: [DONE]\n\n"
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/event-stream\r\nContent-Length: ${sseBody.toByteArray().size}\r\nConnection: close\r\n\r\n"
                    sock.getOutputStream().write((headers + sseBody).toByteArray())
                    sock.getOutputStream().flush()
                }
            }
        }
        try {
            val local = FakeLocalEngine()
            val cloud = CloudInferenceEngine(
                CloudModelConfig(
                    provider = CloudProvider.CUSTOM_GATEWAY,
                    customBaseUrl = "http://127.0.0.1:$port/v1",
                    modelName = "test-model"
                )
            )
            val hybrid = HybridInferenceEngine(local, cloud).apply {
                inferenceMode = InferenceMode.HYBRID_AUTO
            }
            var fallbackLoadCalled = false
            hybrid.onBeforeLocalFallback = {
                fallbackLoadCalled = true
                local.loadModel(ModelConfig("m1", "/tmp/m1.gguf"))
            }

            val events = hybrid.generate(InferenceRequest("hello")).toList()
            assertFalse("Local model must NOT be loaded when gateway succeeds", fallbackLoadCalled)
            assertEquals(0, local.generateCalls)
            assertTrue(events.any { it is GenerationEvent.Token && it.text == "cloud-ok" })
        } finally {
            server.close()
            t.join(1000)
        }
    }

    @Test
    fun hybridAutoLazyLoadsLocalModelOnlyWhenCloudFails() = runBlocking {
        // Reserve and immediately close port to guarantee connection refused failure
        val deadPort = ServerSocket(0).use { it.localPort }
        val local = FakeLocalEngine()
        val cloud = CloudInferenceEngine(
            CloudModelConfig(
                provider = CloudProvider.CUSTOM_GATEWAY,
                customBaseUrl = "http://127.0.0.1:$deadPort/v1",
                modelName = "test-model"
            )
        )
        val hybrid = HybridInferenceEngine(local, cloud).apply {
            inferenceMode = InferenceMode.HYBRID_AUTO
        }
        var fallbackLoadCalled = false
        hybrid.onBeforeLocalFallback = {
            fallbackLoadCalled = true
            local.loadModel(ModelConfig("m1", "/tmp/m1.gguf"))
        }

        val events = hybrid.generate(InferenceRequest("hello")).toList()
        assertTrue("Local fallback hook must fire when cloud fails", fallbackLoadCalled)
        assertEquals(1, local.generateCalls)
        assertTrue(events.any { it is GenerationEvent.Token && it.text == "local-ok" })
    }
}
