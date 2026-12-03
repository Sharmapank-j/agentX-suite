package com.agentx.core.inference.util

/**
 * Guards streaming LLM output (local GGUF & cloud APIs) against degenerate
 * repetition loops and hallucinated multi-turn continuation prefixes.
 */
class StreamingRepetitionGuard(
    private val minBlockChars: Int = 36,
    private val maxBlockChars: Int = 280,
    private val consecutiveBlockLimit: Int = 3,
    private val shortPhraseLimit: Int = 5,
    private val repeatedLineLimit: Int = 4
) {
    private val buffer = StringBuilder()
    var loopDetected: Boolean = false
        private set
    var triggerReason: String? = null
        private set
    private var trimmedLength: Int = -1

    fun append(chunk: String): Boolean {
        if (loopDetected || chunk.isEmpty()) return !loopDetected
        buffer.append(chunk)
        val text = buffer.toString()

        // 1. Detect hallucinated turn-continuation markers mid-stream
        val turnMarkers = listOf("\nUser:", "\nClinician:", "<|im_end|>", "<end_of_turn>", "<|eot_id|>")
        for (marker in turnMarkers) {
            val idx = text.indexOf(marker)
            if (idx >= 0) {
                loopDetected = true
                triggerReason = "Hallucinated turn boundary ($marker)"
                trimmedLength = idx
                return false
            }
        }

        // 2. Detect consecutive repeated lines (e.g., bullet or sentence repeated 4+ times)
        val lines = text.lines()
        if (lines.size >= repeatedLineLimit) {
            val nonBlankTail = lines.dropLast(1).filter { it.trim().length >= 12 }
            if (nonBlankTail.size >= repeatedLineLimit) {
                val tail = nonBlankTail.takeLast(repeatedLineLimit)
                val firstNorm = tail.first().trim()
                if (tail.all { it.trim().equals(firstNorm, ignoreCase = true) }) {
                    val lastRepeatStart = text.lastIndexOf(tail.last())
                    loopDetected = true
                    triggerReason = "Repeated line loop"
                    trimmedLength = if (lastRepeatStart > 0) lastRepeatStart else text.length
                    return false
                }
            }
        }

        // 3. Detect consecutive repeated character blocks at the tail
        val len = text.length
        val maxSpan = minOf(maxBlockChars, len / consecutiveBlockLimit)
        for (span in minBlockChars..maxSpan) {
            val unit = text.substring(len - span, len)
            if (unit.isBlank()) continue
            var matches = 1
            var pos = len - span
            while (pos >= span && text.regionMatches(pos - span, unit, 0, span)) {
                matches++
                pos -= span
                if (matches >= consecutiveBlockLimit) {
                    loopDetected = true
                    triggerReason = "Repeated block loop ($span chars x$matches)"
                    // Keep the first occurrence, trim the redundant trailing copies
                    trimmedLength = pos + span
                    return false
                }
            }
        }

        // 4. Detect shorter phrase loops (14..35 chars repeated 5+ times consecutively)
        val shortMax = minOf(minBlockChars - 1, len / shortPhraseLimit)
        for (span in 14..shortMax) {
            val unit = text.substring(len - span, len)
            if (unit.isBlank()) continue
            var matches = 1
            var pos = len - span
            while (pos >= span && text.regionMatches(pos - span, unit, 0, span)) {
                matches++
                pos -= span
                if (matches >= shortPhraseLimit) {
                    loopDetected = true
                    triggerReason = "Repeated phrase loop ($span chars x$matches)"
                    trimmedLength = pos + span
                    return false
                }
            }
        }

        return true
    }

    fun cleanText(): String {
        val raw = buffer.toString()
        val cut = if (loopDetected && trimmedLength in 0..raw.length) {
            raw.substring(0, trimmedLength)
        } else {
            raw
        }
        return cut.trimEnd()
    }
}
