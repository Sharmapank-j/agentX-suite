package com.agentx.core.inference.util

/**
 * Guards streaming LLM output (local GGUF & cloud APIs) against degenerate
 * repetition loops and hallucinated multi-turn continuation prefixes.
 *
 * Uses O(1) amortized trailing-window scanning directly over [buffer] without
 * allocating full-response strings or line lists on every streamed token.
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
        val prevLen = buffer.length
        buffer.append(chunk)
        val len = buffer.length

        // 1. Detect hallucinated turn-continuation markers mid-stream (only near the newly appended tail)
        val markerScanFrom = (prevLen - MAX_TURN_MARKER_LEN).coerceAtLeast(0)
        for (marker in TURN_MARKERS) {
            val idx = buffer.indexOf(marker, markerScanFrom)
            if (idx >= 0) {
                loopDetected = true
                triggerReason = "Hallucinated turn boundary ($marker)"
                trimmedLength = idx
                return false
            }
        }

        // 2. Detect consecutive repeated lines strictly by scanning backwards from the buffer tail
        if (chunk.indexOf('\n') >= 0 || len >= repeatedLineLimit * 14) {
            val repeatedCut = detectRepeatedTailLines()
            if (repeatedCut >= 0) {
                loopDetected = true
                triggerReason = "Repeated line loop"
                trimmedLength = repeatedCut
                return false
            }
        }

        // 3. Detect consecutive repeated character blocks at the tail (no substring allocations)
        val maxSpan = minOf(maxBlockChars, len / consecutiveBlockLimit)
        for (span in minBlockChars..maxSpan) {
            val unitStart = len - span
            if (isRangeBlank(buffer, unitStart, len)) continue
            var matches = 1
            var pos = unitStart
            while (pos >= span && rangesEqual(buffer, pos - span, unitStart, span, ignoreCase = false)) {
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
            val unitStart = len - span
            if (isRangeBlank(buffer, unitStart, len)) continue
            var matches = 1
            var pos = unitStart
            while (pos >= span && rangesEqual(buffer, pos - span, unitStart, span, ignoreCase = false)) {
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

    /**
     * Checks whether the last [repeatedLineLimit] completed lines (excluding an incomplete
     * trailing partial line) are identical non-blank lines >= 12 chars.
     * Returns the start offset of the last repeated line if triggered, or -1 otherwise.
     */
    private fun detectRepeatedTailLines(): Int {
        val lastNl = buffer.lastIndexOf('\n')
        if (lastNl <= 0) return -1

        var lineEnd = lastNl
        var collected = 0
        var refStart = -1
        var refEnd = -1
        var newestRepeatStart = -1

        while (lineEnd >= 0 && collected < repeatedLineLimit) {
            val prevNl = if (lineEnd > 0) buffer.lastIndexOf('\n', lineEnd - 1) else -1
            val rawStart = prevNl + 1
            // Trim leading/trailing whitespace bounds in place
            var s = rawStart
            var e = lineEnd
            while (s < e && buffer[s].isWhitespace()) s++
            while (e > s && buffer[e - 1].isWhitespace()) e--

            if (e - s >= 12) {
                if (collected == 0) {
                    refStart = s
                    refEnd = e
                    newestRepeatStart = rawStart
                } else {
                    val refLen = refEnd - refStart
                    if (e - s != refLen || !rangesEqual(buffer, s, refStart, refLen, ignoreCase = true)) {
                        return -1
                    }
                }
                collected++
            } else if (e > s) {
                // Short non-blank line breaks consecutive identical-line run
                if (collected > 0) return -1
            }

            if (prevNl < 0) break
            lineEnd = prevNl
        }

        return if (collected >= repeatedLineLimit) {
            if (newestRepeatStart > 0) newestRepeatStart else buffer.length
        } else {
            -1
        }
    }

    private companion object {
        val TURN_MARKERS = arrayOf("\nUser:", "\nClinician:", "<|im_end|>", "<end_of_turn>", "<|eot_id|>")
        val MAX_TURN_MARKER_LEN = TURN_MARKERS.maxOf { it.length }

        fun isRangeBlank(cs: CharSequence, start: Int, end: Int): Boolean {
            for (i in start until end) {
                if (!cs[i].isWhitespace()) return false
            }
            return true
        }

        fun rangesEqual(
            cs: CharSequence,
            startA: Int,
            startB: Int,
            length: Int,
            ignoreCase: Boolean
        ): Boolean {
            for (i in 0 until length) {
                if (!cs[startA + i].equals(cs[startB + i], ignoreCase = ignoreCase)) {
                    return false
                }
            }
            return true
        }
    }
}
