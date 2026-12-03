package com.agentx.core.agent.orchestrator

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class ReActToolSpec(
    val id: String,
    val description: String,
    val parametersHint: String
)

data class ParsedToolCall(
    val toolId: String,
    val argumentsJson: String
)

data class ReActStep(
    val stepIndex: Int,
    val toolId: String,
    val argumentsJson: String,
    val observation: String
)

data class ReActResult(
    val finalAnswer: String,
    val steps: List<ReActStep>
)

/**
 * Autonomous single-agent ReAct (Reason + Act) tool-calling loop.
 * Detects structured tool invocations (`TOOL_CALL: {...}` or `<tool_call>{...}</tool_call>`),
 * executes the tool, and feeds the `OBSERVATION:` back to the LLM up to [maxSteps].
 */
object ReActToolLoop {

    private val json = Json { ignoreUnknownKeys = true }

    fun buildToolSystemInstruction(tools: List<ReActToolSpec>): String {
        if (tools.isEmpty()) return ""
        val catalog = tools.joinToString("\n") { "- `${it.id}`: ${it.description} (args: ${it.parametersHint})" }
        return """
            You have access to autonomous tools. When you need live data, calculation, or document lookup, emit a single line:
            TOOL_CALL: {"tool": "<tool_id>", "args": {<json_args>}}
            Wait for OBSERVATION before giving your final answer. If no tool is needed, answer directly.
            Available tools:
            $catalog
        """.trimIndent()
    }

    fun parseToolCall(responseText: String): ParsedToolCall? {
        val markerJson = Regex("""TOOL_CALL:\s*(\{[\s\S]*\})""").find(responseText)?.groupValues?.get(1)
            ?: Regex("""<tool_call>\s*(\{[\s\S]*?\})\s*</tool_call>""").find(responseText)?.groupValues?.get(1)
            ?: return null

        return try {
            val obj = json.parseToJsonElement(markerJson.trim()).jsonObject
            val toolId = obj["tool"]?.jsonPrimitive?.content
                ?: obj["name"]?.jsonPrimitive?.content
                ?: return null
            val argsEl = obj["args"] ?: obj["arguments"]
            val argsJson = argsEl?.toString() ?: "{}"
            ParsedToolCall(toolId = toolId.trim(), argumentsJson = argsJson)
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun run(
        userPrompt: String,
        systemPrompt: String,
        tools: List<ReActToolSpec>,
        maxSteps: Int = 4,
        executeTool: suspend (toolId: String, argsJson: String) -> String,
        generateOnce: suspend (prompt: String, systemPrompt: String) -> String,
        onStepStatus: (String) -> Unit = {}
    ): ReActResult {
        val toolInstruction = buildToolSystemInstruction(tools)
        val combinedSystem = listOf(systemPrompt, toolInstruction).filter { it.isNotBlank() }.joinToString("\n\n")
        val transcript = StringBuilder(userPrompt)
        val steps = mutableListOf<ReActStep>()

        for (step in 1..maxSteps) {
            val reply = generateOnce(transcript.toString(), combinedSystem)
            val call = parseToolCall(reply) ?: return ReActResult(finalAnswer = reply, steps = steps)

            onStepStatus("Running ${call.toolId} (step $step/$maxSteps)...")
            val observation = try {
                executeTool(call.toolId, call.argumentsJson)
            } catch (t: Throwable) {
                "Tool error: ${t.message ?: "failed"}"
            }
            steps.add(ReActStep(stepIndex = step, toolId = call.toolId, argumentsJson = call.argumentsJson, observation = observation))
            transcript.append("\n\nAssistant: ").append(reply)
            transcript.append("\nOBSERVATION: ").append(observation.take(3000))
            transcript.append("\nNow continue reasoning or provide your final grounded answer.")
        }

        val finalReply = generateOnce(
            transcript.toString() + "\nProvide the final answer based on all observations above.",
            systemPrompt
        )
        return ReActResult(finalAnswer = finalReply, steps = steps)
    }
}
