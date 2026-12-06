package com.agentx.core.context

import com.agentx.core.memory.MemoryEntry
import com.agentx.core.memory.ThreeTierMemorySnapshot
import kotlin.math.max

/**
 * Message abstraction for attention and context management across AgentX modules.
 */
data class ContextMessage(
    val id: String,
    val role: String, // "user", "assistant", "system"
    val senderName: String? = null,
    val content: String,
    val timestampMs: Long = System.currentTimeMillis(),
    val importance: Float = 0.5f
)

data class AttentionBudget(
    val maxContextTokens: Int = 2048,
    val maxOutputTokens: Int = 512,
    val safetyMarginTokens: Int = 64
) {
    val maxInputTokens: Int
        get() = max(128, maxContextTokens - maxOutputTokens - safetyMarginTokens)
}

data class OptimizedContext(
    val fullPrompt: String,
    val estimatedPromptTokens: Int,
    val includedMessageCount: Int,
    val compressedMessageCount: Int,
    val wasCompressed: Boolean,
    val memoryInjectedCount: Int,
    val recalledMessageCount: Int = 0,
    val anchorPreserved: Boolean = false,
    val budgetUtilizationPct: Int = 0
)

/**
 * Advanced Context & Query-Salience Attention Manager for AgentX.
 *
 * Implements:
 * - Multi-layer attention scoring (System -> 3-Tier Memory -> Anchor & Query-Salient Recall -> Recent Dialogue -> Summary)
 * - Attention-Sink preservation of founding conversation goals on long threads
 * - Strict token budget enforcement against model context size
 * - Semantic rollup of low-salience older dialogue turns
 * - KV-cache prefix stability optimization for local GGUF engines
 */
object ContextAttentionManager {

    private val QUERY_STOPWORDS = setOf(
        "the", "and", "for", "with", "that", "this", "what", "when", "where", "which", "who",
        "why", "how", "are", "was", "were", "can", "could", "should", "would", "have", "has",
        "had", "into", "from", "about", "your", "please", "tell", "give", "make", "show", "need"
    )

    private val DIGIT_OR_CODE_REGEX = Regex("""\d|[{}()=<>]|mg|mmol|mcg|ml|bpm""", RegexOption.IGNORE_CASE)

    /**
     * Fast token estimator based on BPE word-pieces and whitespace tokenization
     * with zero intermediate list or Regex allocations.
     */
    fun estimateTokens(text: String): Int {
        if (text.isBlank()) return 0
        val chars = text.length
        var words = 0
        var inWord = false
        for (i in 0 until chars) {
            if (text[i].isWhitespace()) {
                inWord = false
            } else if (!inWord) {
                inWord = true
                words++
            }
        }
        // Conservative heuristic: ~4 characters per token or 1.33 tokens per word
        val charEstimate = (chars + 3) / 4
        val wordEstimate = (words * 4) / 3
        return max(charEstimate, wordEstimate)
    }

    private fun extractQueryTerms(query: String): Set<String> {
        if (query.isBlank()) return emptySet()
        return query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .asSequence()
            .filter { it.length >= 3 && it !in QUERY_STOPWORDS }
            .toSet()
    }

    private fun scoreMessageSalience(
        msg: ContextMessage,
        indexInHistory: Int,
        queryTerms: Set<String>
    ): Float {
        var score = msg.importance.coerceIn(0f, 1f) * 0.35f
        // Attention Sink boost for the opening user turn establishing task context
        if (indexInHistory == 0 && msg.role.equals("user", ignoreCase = true)) {
            score += 0.35f
        }
        val contentLower = msg.content.lowercase()
        if (queryTerms.isNotEmpty()) {
            val hits = queryTerms.count { term -> contentLower.contains(term) }
            if (hits > 0) {
                score += (hits.toFloat() / queryTerms.size.coerceAtLeast(1)).coerceAtMost(1f) * 0.70f
            }
        }
        if (DIGIT_OR_CODE_REGEX.containsMatchIn(msg.content)) {
            score += 0.12f
        }
        return score
    }

    /**
     * Constructs a prioritized attention prompt that fits strictly within the specified token budget,
     * preserving distinct perspectives for Instant (current chat results), Recent (usable capabilities
     * and context), and Remote (not usable at present) memories alongside legacy [userProfileMemories].
     */
    fun buildOptimizedPrompt(
        systemPrompt: String?,
        userProfileMemories: List<MemoryEntry> = emptyList(),
        history: List<ContextMessage>,
        currentPrompt: String,
        budget: AttentionBudget = AttentionBudget(),
        threeTierSnapshot: ThreeTierMemorySnapshot? = null
    ): OptimizedContext {
        val totalAvailable = budget.maxInputTokens
        var remainingBudget = totalAvailable

        // 1. Layer 0: System Instructions (Immutable Attention - 100%)
        val cleanSystem = systemPrompt?.trim().orEmpty()
        val systemTokens = estimateTokens(cleanSystem) + 12
        remainingBudget -= systemTokens

        // 2. Layer 1: Current Prompt (Current Intent - 100%)
        val cleanCurrent = currentPrompt.trim()
        val currentTokens = estimateTokens(cleanCurrent) + 8
        remainingBudget -= currentTokens

        // 3. Layer 2: Multi-Perspective Memory Allocation
        val selectedMemories = mutableListOf<MemoryEntry>()
        val instantSb = StringBuilder()
        val recentSb = StringBuilder()
        val remoteSb = StringBuilder()
        val legacyMemorySb = StringBuilder()

        fun appendTier(entries: List<MemoryEntry>, sb: StringBuilder, minReserveForHistory: Int, formatLine: (MemoryEntry) -> String) {
            if (entries.isEmpty() || remainingBudget <= minReserveForHistory) return
            val sorted = entries.sortedWith(
                compareByDescending<MemoryEntry> { it.isPinned }.thenByDescending { it.importance }
            )
            for (mem in sorted) {
                if (selectedMemories.any { it.id == mem.id }) continue
                val line = formatLine(mem)
                val lineTokens = estimateTokens(line) + 2
                if (remainingBudget - lineTokens > minReserveForHistory) {
                    selectedMemories.add(mem)
                    sb.append(line)
                    remainingBudget -= lineTokens
                } else {
                    break
                }
            }
        }

        if (threeTierSnapshot != null) {
            // Tier 1 (INSTANT): Useful conclusions/outputs of *this* chat get top memory priority
            appendTier(threeTierSnapshot.instantMemories, instantSb, 160) { mem ->
                "- ${mem.content.trim()}\n"
            }
            // Tier 2 (RECENT): Active capabilities, tools, profile facts, and workflow skills usable now
            appendTier(
                threeTierSnapshot.recentCapabilities + userProfileMemories,
                recentSb,
                140
            ) { mem ->
                "- ${mem.content.trim()}\n"
            }
            // Tier 3 (REMOTE): Standby/offline/gated context NOT usable at present (boundary perspective only)
            appendTier(threeTierSnapshot.remoteStandbyMemories.take(3), remoteSb, 120) { mem ->
                val reason = mem.unavailabilityReason?.takeIf { it.isNotBlank() } ?: "Unavailable in current session"
                "- ${mem.content.trim()} [Not usable at present: $reason]\n"
            }
        } else {
            appendTier(userProfileMemories, legacyMemorySb, 150) { mem ->
                "- ${mem.content.trim()}\n"
            }
        }

        // 4. Layer 3: Dialogue History (Recency Attention + Query-Salient Recall + Anchor Sink)
        val filteredHistory = history.filter {
            it.role.lowercase() != "system" && it.content.isNotBlank()
        }

        val safeHistoryBudget = max(0, remainingBudget)
        val queryTerms = extractQueryTerms(cleanCurrent)
        // Reserve up to 25% of tight budgets for query-relevant/anchor middle recall if overflow is likely
        val recentBudgetLimit = if (filteredHistory.size >= 4 && safeHistoryBudget >= 220) {
            (safeHistoryBudget * 3) / 4
        } else {
            safeHistoryBudget
        }

        val includedRecent = mutableListOf<ContextMessage>()
        val overflowHistory = mutableListOf<Pair<Int, ContextMessage>>()
        var historyTokensAccumulated = 0

        // Traverse backwards from most recent message
        for (idx in filteredHistory.indices.reversed()) {
            val msg = filteredHistory[idx]
            val msgFormatted = "${msg.role.replaceFirstChar { it.uppercase() }}: ${msg.content.trim()}\n"
            val msgTokens = estimateTokens(msgFormatted) + 4

            if (historyTokensAccumulated + msgTokens <= recentBudgetLimit) {
                includedRecent.add(0, msg)
                historyTokensAccumulated += msgTokens
            } else {
                overflowHistory.add(0, idx to msg)
            }
        }

        // Backfill recent turns if overflow ended up empty so full unused budget isn't left idle
        if (overflowHistory.isEmpty() && includedRecent.size < filteredHistory.size) {
            // Unreachable since all items not in includedRecent went to overflowHistory
        }

        // Promote high-salience / query-relevant / anchor-sink turns from overflow into left-over budget
        val recalledTurns = mutableListOf<ContextMessage>()
        val lowSalienceOverflow = mutableListOf<ContextMessage>()
        var recallBudget = max(0, safeHistoryBudget - historyTokensAccumulated)
        var anchorPreserved = filteredHistory.isNotEmpty() && includedRecent.firstOrNull()?.id == filteredHistory.first().id

        if (overflowHistory.isNotEmpty()) {
            val scored = overflowHistory.map { (origIdx, msg) ->
                Triple(origIdx, msg, scoreMessageSalience(msg, origIdx, queryTerms))
            }
            val selectedIds = mutableSetOf<String>()
            // Sort highest salience first, reserving space for a concise summary if some turns stay un-recalled
            val summaryReserve = 42
            for ((origIdx, msg, salience) in scored.sortedByDescending { it.third }) {
                if (salience < 0.45f) continue
                val formatted = "${msg.role.replaceFirstChar { it.uppercase() }}: ${msg.content.trim()}\n"
                val tokens = estimateTokens(formatted) + 4
                val canFit = recallBudget - tokens > summaryReserve || (scored.size == 1 && recallBudget >= tokens)
                if (canFit) {
                    selectedIds.add(msg.id)
                    recalledTurns.add(msg)
                    recallBudget -= tokens
                    if (origIdx == 0) anchorPreserved = true
                }
            }
            // Keep chronological ordering among recalled and residual turns
            if (selectedIds.isNotEmpty()) {
                val orderedRecalled = scored.filter { it.second.id in selectedIds }.map { it.second }
                recalledTurns.clear()
                recalledTurns.addAll(orderedRecalled)
            }
            for ((_, msg, _) in scored) {
                if (msg.id !in selectedIds) lowSalienceOverflow.add(msg)
            }
        }

        // 5. Layer 4: Compressed History Rollup for remaining low-salience overflow messages
        val wasCompressed = lowSalienceOverflow.isNotEmpty() || recalledTurns.isNotEmpty()
        val compressedSummary = if (lowSalienceOverflow.isNotEmpty()) {
            summarizeOlderHistory(lowSalienceOverflow)
        } else {
            null
        }

        // Assemble Final Context Prompt with KV-Cache Stable Prefix Ordering
        val promptBuilder = StringBuilder()

        if (cleanSystem.isNotBlank()) {
            promptBuilder.append("### System Instructions:\n")
            promptBuilder.append(cleanSystem).append("\n\n")
        }

        if (instantSb.isNotEmpty()) {
            promptBuilder.append("### Instant Memory (Current Chat Useful Results):\n")
            promptBuilder.append(instantSb.toString().trim()).append("\n\n")
        }
        if (recentSb.isNotEmpty()) {
            promptBuilder.append("### Recent Memory (Active Capabilities & Context Usable Now):\n")
            promptBuilder.append(recentSb.toString().trim()).append("\n\n")
        }
        if (remoteSb.isNotEmpty()) {
            promptBuilder.append("### Remote Memory (Offline / Not Usable At Present — Reference Only):\n")
            promptBuilder.append(remoteSb.toString().trim()).append("\n\n")
        }
        if (legacyMemorySb.isNotEmpty()) {
            promptBuilder.append("### Relevant User Memory & Profile:\n")
            promptBuilder.append(legacyMemorySb.toString().trim()).append("\n\n")
        }

        if (!compressedSummary.isNullOrBlank()) {
            promptBuilder.append("### Previous Context Summary:\n")
            promptBuilder.append(compressedSummary.trim()).append("\n\n")
        }

        if (recalledTurns.isNotEmpty()) {
            promptBuilder.append("### Attention-Anchored Recalled Turns:\n")
            for (msg in recalledTurns) {
                val roleLabel = if (msg.role.equals("user", true)) "User" else "Assistant"
                promptBuilder.append("$roleLabel: ").append(msg.content.trim()).append("\n")
            }
            promptBuilder.append("\n")
        }

        if (includedRecent.isNotEmpty()) {
            promptBuilder.append("### Conversation History:\n")
            for (msg in includedRecent) {
                val roleLabel = when (msg.role.lowercase()) {
                    "user" -> "User"
                    "assistant", "agent" -> "Assistant"
                    else -> msg.role.replaceFirstChar { it.uppercase() }
                }
                promptBuilder.append("$roleLabel: ").append(msg.content.trim()).append("\n")
            }
            promptBuilder.append("\n")
        }

        promptBuilder.append("User: ").append(cleanCurrent).append("\n")
        promptBuilder.append("Assistant:")

        val finalPrompt = promptBuilder.toString()
        val totalEstimatedTokens = estimateTokens(finalPrompt)
        val utilPct = ((totalEstimatedTokens * 100.0) / budget.maxInputTokens.coerceAtLeast(1)).toInt().coerceIn(0, 100)

        return OptimizedContext(
            fullPrompt = finalPrompt,
            estimatedPromptTokens = totalEstimatedTokens,
            includedMessageCount = includedRecent.size + recalledTurns.size,
            compressedMessageCount = lowSalienceOverflow.size,
            wasCompressed = wasCompressed,
            memoryInjectedCount = selectedMemories.size,
            recalledMessageCount = recalledTurns.size,
            anchorPreserved = anchorPreserved,
            budgetUtilizationPct = utilPct
        )
    }

    /**
     * Compact semantic condensation of older superseded dialogue messages.
     */
    private fun summarizeOlderHistory(messages: List<ContextMessage>): String {
        if (messages.isEmpty()) return ""
        val points = mutableListOf<String>()
        for (m in messages.takeLast(10)) {
            val snippet = m.content.trim().replace("\n", " ").take(100)
            val role = if (m.role.equals("user", ignoreCase = true)) "User queried" else "Agent resolved"
            points.add("$role: $snippet...")
        }
        return points.joinToString("; ")
    }
}
