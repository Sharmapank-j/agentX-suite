package com.agentx.core.agent.orchestrator

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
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
) {
    val usedTools: Boolean get() = steps.isNotEmpty()
}

/**
 * Autonomous single-agent ReAct (Reason + Act) tool-calling loop.
 * Detects structured tool invocations (`TOOL_CALL: {...}` or `<tool_call>{...}</tool_call>`),
 * executes the tool/function/action, and feeds the `OBSERVATION:` back to the LLM up to [maxSteps].
 */
object ReActToolLoop {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val TOOL_CALL_PREFIX_REGEX = Regex("""(?:TOOL_CALL\s*:|<tool_call[^>]*>)\s*""", RegexOption.IGNORE_CASE)

    fun buildToolSystemInstruction(
        tools: List<ReActToolSpec>,
        userPrompt: String = "",
        compact: Boolean = false
    ): String {
        if (tools.isEmpty()) return ""
        val selected = if (compact && tools.size > 8) {
            val qLower = userPrompt.lowercase()
            val scored = tools.sortedByDescending { spec ->
                val terms = (spec.id + " " + spec.description).lowercase().split('_', ' ', ',', '.')
                terms.count { t -> t.length >= 3 && qLower.contains(t) }
            }
            scored.take(8)
        } else {
            tools
        }
        val catalog = if (compact) {
            selected.joinToString("\n") { "- `${it.id}`: ${it.description.take(90)} args=${it.parametersHint}" }
        } else {
            selected.joinToString("\n") { "- `${it.id}`: ${it.description} (args: ${it.parametersHint})" }
        }
        return """
            You are an AI Agent with built-in tools, functions, and device actions.
            When live telemetry, exact math/unit/clinical calculation, memory storage, document RAG lookup, web search, or an Android action is helpful, emit ONLY ONE line:
            TOOL_CALL: {"tool": "<tool_id>", "args": {<json_args>}}
            Wait for OBSERVATION before your final answer. If no tool or action is needed, answer directly in plain prose.
            Available tools & actions:
            $catalog
        """.trimIndent()
    }

    /**
     * Extracts a balanced `{ ... }` JSON object starting at the first `{` at or after [startAt],
     * respecting JSON string literals and escaped characters so trailing text never corrupts parsing.
     */
    fun extractBalancedJsonObject(text: String, startAt: Int = 0): String? {
        val openIdx = text.indexOf('{', startAt)
        if (openIdx < 0) return null
        var depth = 0
        var inString = false
        var escaped = false
        for (i in openIdx until text.length) {
            val ch = text[i]
            if (inString) {
                if (escaped) {
                    escaped = false
                } else if (ch == '\\') {
                    escaped = true
                } else if (ch == '"') {
                    inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> depth++
                    '}' -> {
                        depth--
                        if (depth == 0) {
                            return text.substring(openIdx, i + 1)
                        }
                    }
                }
            }
        }
        return null
    }

    /** Safely reads a string or primitive argument from a tool call JSON string. */
    fun extractStringArg(argsJson: String, key: String, fallback: String = ""): String {
        if (argsJson.isBlank()) return fallback
        return try {
            val obj = json.parseToJsonElement(argsJson.trim()).jsonObject
            obj[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: fallback
        } catch (_: Throwable) {
            fallback
        }
    }

    fun parseToolCall(responseText: String): ParsedToolCall? {
        for (match in TOOL_CALL_PREFIX_REGEX.findAll(responseText)) {
            val candidate = extractBalancedJsonObject(responseText, match.range.last + 1) ?: continue
            val parsed = parseCandidateObject(candidate)
            if (parsed != null) return parsed
        }
        // Fallback: bare JSON object when response begins directly with `{"tool":` or `{"name":`
        val trimmed = responseText.trimStart()
        if (trimmed.startsWith("{\"tool\"") || trimmed.startsWith("{ \"tool\"") ||
            trimmed.startsWith("{\"name\"") || trimmed.startsWith("{ \"name\"")
        ) {
            val candidate = extractBalancedJsonObject(trimmed, 0)
            if (candidate != null) return parseCandidateObject(candidate)
        }
        return null
    }

    private fun parseCandidateObject(candidate: String): ParsedToolCall? {
        return try {
            val obj = json.parseToJsonElement(candidate).jsonObject
            val toolId = obj["tool"]?.jsonPrimitive?.contentOrNull
                ?: obj["name"]?.jsonPrimitive?.contentOrNull
                ?: return null
            val argsEl = obj["args"] ?: obj["arguments"]
            val argsJson = argsEl?.toString() ?: "{}"
            ParsedToolCall(toolId = toolId.trim(), argumentsJson = argsJson)
        } catch (_: Throwable) {
            null
        }
    }

    private fun mightBeStartingToolCall(buffer: String): Boolean {
        val t = buffer.trimStart().lowercase()
        if (t.isEmpty()) return true
        val prefixes = listOf("tool_call:", "<tool_call>", "{\"tool\"", "{ \"tool\"")
        return prefixes.any { p ->
            t.startsWith(p) || (t.length < p.length && p.startsWith(t))
        } || t.contains("tool_call:") || t.contains("<tool_call")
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
        return runStreaming(
            userPrompt = userPrompt,
            systemPrompt = systemPrompt,
            tools = tools,
            maxSteps = maxSteps,
            compactInstructions = false,
            executeTool = executeTool,
            generateStep = { p, sys, _ -> generateOnce(p, sys) },
            onStepStatus = onStepStatus
        )
    }

    /**
     * Single-pass streaming ReAct loop: streams direct non-tool answers live without buffering
     * the whole response, executes multi-step `TOOL_CALL` invocations when emitted, and streams
     * the grounded final synthesis without ever running duplicate LLM calls when no tool is used.
     */
    suspend fun runStreaming(
        userPrompt: String,
        systemPrompt: String,
        tools: List<ReActToolSpec>,
        maxSteps: Int = 4,
        compactInstructions: Boolean = false,
        executeTool: suspend (toolId: String, argsJson: String) -> String,
        generateStep: suspend (prompt: String, systemPrompt: String, onToken: suspend (String) -> Unit) -> String,
        onStreamChunk: suspend (String) -> Unit = {},
        onResetStream: suspend () -> Unit = {},
        onStepStatus: (String) -> Unit = {}
    ): ReActResult {
        val toolInstruction = buildToolSystemInstruction(tools, userPrompt, compact = compactInstructions)
        val combinedSystem = listOf(systemPrompt, toolInstruction).filter { it.isNotBlank() }.joinToString("\n\n")
        val transcript = StringBuilder(userPrompt)
        val steps = mutableListOf<ReActStep>()

        for (step in 1..maxSteps) {
            val stepBuffer = StringBuilder()
            var streamingFlushed = false
            var suppressedAsTool = false

            val reply = generateStep(transcript.toString(), combinedSystem) { token ->
                stepBuffer.append(token)
                if (!suppressedAsTool) {
                    val rawSoFar = stepBuffer.toString()
                    val low = rawSoFar.trimStart().lowercase()
                    if (low.contains("tool_call:") || low.contains("<tool_call")) {
                        suppressedAsTool = true
                        if (streamingFlushed) {
                            onResetStream()
                            streamingFlushed = false
                        }
                    } else if (streamingFlushed) {
                        onStreamChunk(token)
                    } else if (!mightBeStartingToolCall(rawSoFar) && rawSoFar.length >= 20) {
                        streamingFlushed = true
                        onStreamChunk(rawSoFar)
                    }
                }
            }

            val call = parseToolCall(reply)
            if (call == null) {
                if (!streamingFlushed && !suppressedAsTool && reply.isNotEmpty()) {
                    onStreamChunk(reply)
                }
                return ReActResult(finalAnswer = reply, steps = steps)
            }

            if (streamingFlushed) {
                onResetStream()
            }
            onStepStatus("Running ${call.toolId} (step $step/$maxSteps)...")
            val observation = try {
                executeTool(call.toolId, call.argumentsJson)
            } catch (t: Throwable) {
                "Tool error: ${t.message ?: "failed"}"
            }
            steps.add(ReActStep(stepIndex = step, toolId = call.toolId, argumentsJson = call.argumentsJson, observation = observation))
            transcript.append("\n\nAssistant: ").append(reply)
            transcript.append("\nOBSERVATION: ").append(observation.take(3000))
            transcript.append("\nNow continue with another TOOL_CALL if needed, or provide your final grounded answer.")
        }

        onStepStatus("Synthesizing answer...")
        onResetStream()
        val finalReply = generateStep(
            transcript.toString() + "\nProvide the final grounded answer based on all observations above.",
            systemPrompt
        ) { token ->
            onStreamChunk(token)
        }
        return ReActResult(finalAnswer = finalReply, steps = steps)
    }
}
