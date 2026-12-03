package com.agentx.core

import com.agentx.core.inference.engine.InferenceRunStats
import com.agentx.core.inference.util.ReasoningContentParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningAndStatsTest {

    @Test
    fun parseClosedThinkBlockSeparatesTraceAndMainAnswer() {
        val raw = "<think>\nStep 1: check potassium\nStep 2: verify ECG\n</think>\nNormal sinus rhythm."
        val parsed = ReasoningContentParser.parse(raw, isStreamingMessage = false)
        assertEquals("Step 1: check potassium\nStep 2: verify ECG", parsed.thinkingText)
        assertEquals("Normal sinus rhythm.", parsed.mainContent)
        assertFalse(parsed.isThinkingInProgress)
    }

    @Test
    fun parseOpenThinkBlockMarksStreamingInProgress() {
        val raw = "<THINK>Calculating renal dosing..."
        val parsed = ReasoningContentParser.parse(raw, isStreamingMessage = true)
        assertEquals("Calculating renal dosing...", parsed.thinkingText)
        assertEquals("", parsed.mainContent)
        assertTrue(parsed.isThinkingInProgress)
    }

    @Test
    fun parsePlainContentLeavesThinkingNull() {
        val parsed = ReasoningContentParser.parse("Direct clinical response.", isStreamingMessage = false)
        assertNull(parsed.thinkingText)
        assertEquals("Direct clinical response.", parsed.mainContent)
        assertFalse(parsed.isThinkingInProgress)
    }

    @Test
    fun inferenceRunStatsComputesKvCacheHitPercentageSafely() {
        assertEquals(0, InferenceRunStats(promptTokens = 0, cachedPromptTokens = 50).kvCacheHitPercent)
        assertEquals(75, InferenceRunStats(promptTokens = 400, cachedPromptTokens = 300).kvCacheHitPercent)
        assertEquals(100, InferenceRunStats(promptTokens = 100, cachedPromptTokens = 150).kvCacheHitPercent)
    }
}
