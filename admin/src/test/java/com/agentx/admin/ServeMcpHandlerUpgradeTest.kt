package com.agentx.admin

import com.agentx.admin.models.ServerTelemetry
import com.agentx.admin.models.ServingMode
import com.agentx.admin.server.CloudGeminiGateway
import com.agentx.admin.server.LocalModelServerEngine
import com.agentx.admin.server.ServeMcpHandler
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServeMcpHandlerUpgradeTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun buildHandler(): ServeMcpHandler = ServeMcpHandler(
        localEngine = LocalModelServerEngine(),
        cloudGateway = CloudGeminiGateway(),
        servingModeProvider = { ServingMode.LOCAL_MODEL },
        telemetryProvider = { ServerTelemetry(requestsServed = 12, tokensEmitted = 340, lastTokensPerSec = 18.5, lastKvCacheHitPct = 82) }
    )

    @Test
    fun `serve mcp exposes tools with enum parameters, multi-resources, templates and prompt args`() = runBlocking {
        val handler = buildHandler()

        // 1. Notifications accepted cleanly with 202
        val (notifCode, _) = handler.handleRpc("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}")
        assertEquals(202, notifCode)

        // 2. Tools list includes serve_list_models (with enum) and serve_run_completion
        val (toolsCode, toolsBody) = handler.handleRpc("{\"jsonrpc\":\"2.0\",\"id\":\"t1\",\"method\":\"tools/list\",\"params\":{}}")
        assertEquals(200, toolsCode)
        val toolsArray = json.parseToJsonElement(toolsBody).jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
        val toolNames = toolsArray.map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue(toolNames.contains("serve_list_models"))
        assertTrue(toolNames.contains("serve_run_completion"))

        val listModelsTool = toolsArray.first { it.jsonObject["name"]!!.jsonPrimitive.content == "serve_list_models" }.jsonObject
        val enumArr = listModelsTool["inputSchema"]!!.jsonObject["properties"]!!.jsonObject["filter"]!!.jsonObject["enum"]!!.jsonArray
        assertEquals(listOf("all", "loaded", "downloaded"), enumArr.map { it.jsonPrimitive.content })

        // 3. Call serve_list_models & unloaded serve_run_completion safely
        val (_, callListBody) = handler.handleRpc(
            "{\"jsonrpc\":\"2.0\",\"id\":\"c1\",\"method\":\"tools/call\",\"params\":{\"name\":\"serve_list_models\",\"arguments\":{\"filter\":\"all\"}}}"
        )
        val callListText = json.parseToJsonElement(callListBody).jsonObject["result"]!!.jsonObject["content"]!!.jsonArray.first().jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(callListText.isNotBlank())

        val (_, callCompBody) = handler.handleRpc(
            "{\"jsonrpc\":\"2.0\",\"id\":\"c2\",\"method\":\"tools/call\",\"params\":{\"name\":\"serve_run_completion\",\"arguments\":{\"prompt\":\"hello\"}}}"
        )
        val compObj = json.parseToJsonElement(callCompBody).jsonObject["result"]!!.jsonObject
        assertFalse(compObj["isError"]!!.jsonPrimitive.content.toBoolean())
        val compText = compObj["content"]!!.jsonArray.first().jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(compText.contains("No local GGUF model"))

        // 4. Resources list, template list, read JSON resources, and unknown URI error
        val (_, resListBody) = handler.handleRpc("{\"jsonrpc\":\"2.0\",\"id\":\"r1\",\"method\":\"resources/list\",\"params\":{}}")
        val resUris = json.parseToJsonElement(resListBody).jsonObject["result"]!!.jsonObject["resources"]!!.jsonArray
            .map { it.jsonObject["uri"]!!.jsonPrimitive.content }
        assertEquals(listOf("agentx://serve/status", "agentx://serve/models", "agentx://serve/metrics"), resUris)

        val (_, tmplBody) = handler.handleRpc("{\"jsonrpc\":\"2.0\",\"id\":\"rt1\",\"method\":\"resources/templates/list\",\"params\":{}}")
        val tmpls = json.parseToJsonElement(tmplBody).jsonObject["result"]!!.jsonObject["resourceTemplates"]!!.jsonArray
        assertEquals("agentx://serve/models/{id}", tmpls.first().jsonObject["uriTemplate"]!!.jsonPrimitive.content)

        val (_, metricsReadBody) = handler.handleRpc(
            "{\"jsonrpc\":\"2.0\",\"id\":\"rr1\",\"method\":\"resources/read\",\"params\":{\"uri\":\"agentx://serve/metrics\"}}"
        )
        val metricsText = json.parseToJsonElement(metricsReadBody).jsonObject["result"]!!.jsonObject["contents"]!!.jsonArray.first().jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(metricsText.contains("\"requestsServed\":12"))

        val (_, missingModelBody) = handler.handleRpc(
            "{\"jsonrpc\":\"2.0\",\"id\":\"rr2\",\"method\":\"resources/read\",\"params\":{\"uri\":\"agentx://serve/models/missing-gguf\"}}"
        )
        val rpcErr = json.parseToJsonElement(missingModelBody).jsonObject["error"]
        assertNotNull(rpcErr)
        assertEquals(-32602, rpcErr!!.jsonObject["code"]!!.jsonPrimitive.contentOrNull?.toInt())

        // 5. Prompts list and parameterized prompts/get
        val (_, pListBody) = handler.handleRpc("{\"jsonrpc\":\"2.0\",\"id\":\"p1\",\"method\":\"prompts/list\",\"params\":{}}")
        val pNames = json.parseToJsonElement(pListBody).jsonObject["result"]!!.jsonObject["prompts"]!!.jsonArray
            .map { it.jsonObject["name"]!!.jsonPrimitive.content }
        assertTrue(pNames.contains("serve_model_routing_advice"))

        val (_, pGetBody) = handler.handleRpc(
            "{\"jsonrpc\":\"2.0\",\"id\":\"p2\",\"method\":\"prompts/get\",\"params\":{\"name\":\"serve_model_routing_advice\",\"arguments\":{\"workload\":\"cardiology\"}}}"
        )
        val msgText = json.parseToJsonElement(pGetBody).jsonObject["result"]!!.jsonObject["messages"]!!.jsonArray.first()
            .jsonObject["content"]!!.jsonObject["text"]!!.jsonPrimitive.content
        assertTrue(msgText.contains("cardiology"))
    }
}
