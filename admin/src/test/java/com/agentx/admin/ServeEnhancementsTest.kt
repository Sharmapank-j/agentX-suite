package com.agentx.admin

import com.agentx.admin.models.ServerTelemetry
import com.agentx.admin.models.ServingMode
import com.agentx.admin.server.ClientManager
import com.agentx.admin.server.CloudGeminiGateway
import com.agentx.admin.server.EmbeddedWebChatClient
import com.agentx.admin.server.KtorAgentXServer
import com.agentx.admin.server.LocalModelServerEngine
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URL

class ServeEnhancementsTest {

    @Test
    fun telemetryAndLocalEngineDefaultToGpuAutoOffload() = runTest {
        val telemetry = ServerTelemetry()
        assertTrue(telemetry.gpuOffloadEnabled)
        assertEquals(-1, telemetry.gpuLayers)

        val engine = LocalModelServerEngine()
        assertTrue(engine.gpuOffloadEnabled)
        assertEquals(-1, engine.gpuLayers)

        engine.setEngineOptions(gpuOffloadEnabled = false, gpuLayers = 16)
        assertFalse(engine.gpuOffloadEnabled)
        assertEquals(16, engine.gpuLayers)
    }

    @Test
    fun embeddedWebChatContainsControlsAndMarkdownExport() {
        val html = EmbeddedWebChatClient.HTML
        assertTrue(html.contains("id=\"tempInput\""))
        assertTrue(html.contains("id=\"minPInput\""))
        assertTrue(html.contains("id=\"exportBtn\""))
    }

    @Test
    fun ktorAgentExecuteAndEmbeddingsAreNot501() = runBlocking {
        withTimeout(10_000) {
            val port = ServerSocket(0).use { it.localPort }
            val clients = ClientManager()
            val key = clients.createApiKey("TestSuite").key
            val server = KtorAgentXServer(
                clientManager = clients,
                cloudGateway = CloudGeminiGateway(),
                localEngine = LocalModelServerEngine()
            )
            server.setServingMode(ServingMode.LOCAL_MODEL)
            assertTrue(server.start(port = port, enableLan = false))
            try {
                // 1. /v1/agents/execute validation check (missing prompt -> 400, not 501)
                val badExecConn = (URL("http://127.0.0.1:$port/v1/agents/execute").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 2000
                    readTimeout = 2000
                    doOutput = true
                    setRequestProperty("Connection", "close")
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Content-Type", "application/json")
                }
                badExecConn.outputStream.use {
                    it.write("""{"role":"REVIEWER"}""".toByteArray(Charsets.UTF_8))
                }
                assertEquals(400, badExecConn.responseCode)
                badExecConn.disconnect()

                // 2. /v1/agents/execute backend readiness check (no model/cloud -> 503 no_inference_backend, not 501)
                val execConn = (URL("http://127.0.0.1:$port/v1/agents/execute").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 2000
                    readTimeout = 2000
                    doOutput = true
                    setRequestProperty("Connection", "close")
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Content-Type", "application/json")
                }
                execConn.outputStream.use {
                    it.write("""{"role":"REVIEWER","prompt":"Verify checklist"}""".toByteArray(Charsets.UTF_8))
                }
                assertEquals(503, execConn.responseCode)
                val execBody = execConn.errorStream.bufferedReader().readText()
                execConn.disconnect()
                assertTrue(execBody.contains("no_inference_backend"))

                // 3. /v1/embeddings enforces loaded local model with clear 503 JSON instead of 501 NotImplemented
                val embConn = (URL("http://127.0.0.1:$port/v1/embeddings").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 2000
                    readTimeout = 2000
                    doOutput = true
                    setRequestProperty("Connection", "close")
                    setRequestProperty("Authorization", "Bearer $key")
                    setRequestProperty("Content-Type", "application/json")
                }
                embConn.outputStream.use {
                    it.write("""{"model":"default","input":"AgentX Serve"}""".toByteArray(Charsets.UTF_8))
                }
                assertEquals(503, embConn.responseCode)
                val embBody = embConn.errorStream.bufferedReader().readText()
                embConn.disconnect()
                assertTrue(embBody.contains("model_not_loaded"))
            } finally {
                server.stop()
            }
        }
    }

    @Test
    fun ktorServeMcpEndpointInitializesExecutesAndAutoUpgrades() = runBlocking {
        withTimeout(10_000) {
            val port = ServerSocket(0).use { it.localPort }
            val clients = ClientManager()
            val key = clients.createApiKey("McpClient").key
            val cloudGateway = CloudGeminiGateway()
            val server = KtorAgentXServer(
                clientManager = clients,
                cloudGateway = cloudGateway,
                localEngine = LocalModelServerEngine()
            )
            server.setServingMode(ServingMode.LOCAL_MODEL)
            assertTrue(server.start(port = port, enableLan = false))
            try {
                val memoryManager = com.agentx.core.memory.DefaultLongTermMemoryManager()
                val toolRegistry = com.agentx.core.agent.tools.ToolRegistry()
                val mcpRegistry = com.agentx.core.agent.tools.mcp.McpServerRegistry(
                    toolRegistry = toolRegistry,
                    memoryManager = memoryManager
                )
                val client = com.agentx.core.agent.tools.mcp.HttpMcpClient(
                    serverName = "AgentX-Serve-MCP",
                    endpointUrl = "http://127.0.0.1:$port/mcp",
                    authToken = key
                )
                val initial = mcpRegistry.registerServer(client, endpointUrl = "http://127.0.0.1:$port/mcp", isLocal = false)
                assertTrue("MCP register failed: ${initial.exceptionOrNull()}", initial.isSuccess)
                val initialTools = initial.getOrThrow()
                assertTrue(initialTools.any { it.name == "serve_model_status" })
                assertFalse(initialTools.any { it.name == "serve_cloud_route" })

                // Execute live Serve MCP tool through ToolRegistry
                val toolRes = toolRegistry.get("serve_model_status")!!.execute("{}")
                assertTrue(toolRes.isSuccess)
                assertTrue(toolRes.output.contains("AgentX Serve"))

                // Dynamically upgrade Serve capabilities by enabling Cloud Gateway
                cloudGateway.geminiApiKey = "AIzaTestKeyForUpgrade"
                val synced = mcpRegistry.syncServer("AgentX-Serve-MCP").getOrThrow()
                assertEquals(2, synced.revision)
                assertTrue(synced.toolNames.contains("serve_cloud_route"))
                assertTrue("Should record auto-upgrade event", mcpRegistry.syncEvents.value.isNotEmpty())
            } finally {
                server.stop()
            }
        }
    }
}
