package com.agentx.core.inference.util

/**
 * Splits a model response into an optional `<think>...</think>` reasoning trace
 * and the user-facing final Markdown answer. Handles streaming partial responses
 * where `</think>` has not yet been emitted.
 */
data class ParsedReasoningContent(
    val thinkingText: String?,
    val mainContent: String,
    val isThinkingInProgress: Boolean
)

object ReasoningContentParser {
    private const val OPEN_TAG = "<think>"
    private const val CLOSE_TAG = "</think>"

    fun parse(rawContent: String, isStreamingMessage: Boolean = false): ParsedReasoningContent {
        val openIdx = rawContent.indexOf(OPEN_TAG, ignoreCase = true)
        if (openIdx < 0) {
            return ParsedReasoningContent(
                thinkingText = null,
                mainContent = rawContent,
                isThinkingInProgress = false
            )
        }
        val afterOpen = rawContent.substring(openIdx + OPEN_TAG.length)
        val closeIdx = afterOpen.indexOf(CLOSE_TAG, ignoreCase = true)
        return if (closeIdx >= 0) {
            val thinking = afterOpen.substring(0, closeIdx).trim().ifBlank { null }
            val prefix = rawContent.substring(0, openIdx).trim()
            val suffix = afterOpen.substring(closeIdx + CLOSE_TAG.length).trim()
            val main = listOf(prefix, suffix).filter { it.isNotBlank() }.joinToString("\n\n")
            ParsedReasoningContent(
                thinkingText = thinking,
                mainContent = main,
                isThinkingInProgress = false
            )
        } else {
            val thinking = afterOpen.trim().ifBlank { null }
            val prefix = rawContent.substring(0, openIdx).trim()
            ParsedReasoningContent(
                thinkingText = thinking,
                mainContent = prefix,
                isThinkingInProgress = isStreamingMessage
            )
        }
    }
}
