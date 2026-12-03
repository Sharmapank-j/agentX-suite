package com.agentx.core.inference.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingRepetitionGuardTest {

    @Test
    fun stopsAndTrimsConsecutiveRepeatedParagraphBlock() {
        val guard = StreamingRepetitionGuard()
        assertTrue(guard.append("Here is the concise summary.\n"))
        val repeated = "Always verify the dosage before administering medication. "
        assertTrue(guard.append(repeated))
        assertTrue(guard.append(repeated))
        assertFalse(guard.append(repeated))

        assertTrue(guard.loopDetected)
        val cleaned = guard.cleanText()
        assertTrue(cleaned.startsWith("Here is the concise summary."))
        assertTrue(cleaned.endsWith("Always verify the dosage before administering medication."))
        assertEquals(1, cleaned.split("Always verify the dosage").size - 1)
    }

    @Test
    fun stopsOnHallucinatedTurnMarker() {
        val guard = StreamingRepetitionGuard()
        assertTrue(guard.append("The capital of France is Paris."))
        assertFalse(guard.append("\nUser: Tell me more"))

        assertTrue(guard.loopDetected)
        assertEquals("The capital of France is Paris.", guard.cleanText())
    }

    @Test
    fun allowsNormalDiverseStreamingOutput() {
        val guard = StreamingRepetitionGuard()
        val chunks = listOf(
            "1. Check vital signs and airway.\n",
            "2. Obtain baseline ECG and troponin.\n",
            "3. Review medication allergies before prescribing.\n",
            "4. Schedule follow-up within 24 hours."
        )
        chunks.forEach { assertTrue(guard.append(it)) }
        assertFalse(guard.loopDetected)
        assertEquals(chunks.joinToString("").trimEnd(), guard.cleanText())
    }
}
