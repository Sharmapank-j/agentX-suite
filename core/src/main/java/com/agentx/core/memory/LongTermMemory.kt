package com.agentx.core.memory

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

/**
 * Long-Term Memory Architecture specified in Section H of the Master Architecture.
 *
 * Implements:
 * - Profile memory: User preferences, facts, style.
 * - Episodic memory: Cross-session conversation context.
 * - Project memory: Scoped to specific tasks, codebases, or clinical workflows.
 * - Semantic keyword retrieval with importance weighting.
 * - User review, deletion, and export controls.
 * - Memory compaction and expiration.
 * - Strict offline-first storage preventing privacy leakage.
 */

@Serializable
enum class MemoryTier(val displayName: String, val roleSummary: String) {
    /** High-signal useful results, numbers, decisions, and outcomes of the current chat. */
    INSTANT(
        displayName = "Instant",
        roleSummary = "Useful results and settled conclusions from the current chat"
    ),
    /** Active tools, skills, profile traits, documents, and recent patterns usable in this chat. */
    RECENT(
        displayName = "Recent",
        roleSummary = "All capabilities, profile facts, and workflows usable in the current chat"
    ),
    /** External-peer, offline, gated, or parked context NOT usable at present. */
    REMOTE(
        displayName = "Remote",
        roleSummary = "Standby, offline, or restricted context not usable at present"
    )
}

@Serializable
enum class MemoryType {
    /** Useful outcomes and key findings distilled from the active chat session */
    INSTANT,
    /** Capabilities, tools, profile traits, and recent workflow skills usable in this chat */
    RECENT,
    /** Standby, offline, external-peer, or restricted context not usable at present */
    REMOTE,
    /** Durable user attributes, preferences, background, and stylistic requirements */
    PROFILE,
    /** Semantic summaries of past conversations, decisions, and outcomes */
    EPISODIC,
    /** Scoped context for specific projects, domains, or workspaces */
    PROJECT,
    /** Procedural memory: Reusable skills, agent recipes, and verified workflow patterns */
    PROCEDURAL,
    /** Working memory: Short-term scratchpad buffer for active multi-agent reasoning */
    WORKING
}

@Serializable
data class MemoryEntry(
    val id: String = UUID.randomUUID().toString(),
    val type: MemoryType,
    val key: String,
    val content: String,
    val tags: List<String> = emptyList(),
    val importance: Float = 0.5f, // 0.0 (trivial) to 1.0 (vital)
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastAccessedAtMs: Long = System.currentTimeMillis(),
    val accessCount: Int = 0,
    val expiresAtMs: Long? = null,
    val isPinned: Boolean = false,
    val conversationId: String? = null,
    val source: String = "local",
    val isUsableInCurrentChat: Boolean = type != MemoryType.REMOTE,
    val unavailabilityReason: String? = null
) {
    val isExpired: Boolean
        get() = expiresAtMs != null && System.currentTimeMillis() > expiresAtMs

    val resolvedTier: MemoryTier
        get() = when {
            type == MemoryType.REMOTE || !isUsableInCurrentChat -> MemoryTier.REMOTE
            type == MemoryType.INSTANT || type == MemoryType.WORKING -> MemoryTier.INSTANT
            else -> MemoryTier.RECENT
        }
}

@Serializable
data class MemoryQuery(
    val query: String = "",
    val types: Set<MemoryType> = MemoryType.entries.toSet(),
    val tiers: Set<MemoryTier>? = null,
    val conversationId: String? = null,
    val tags: List<String> = emptyList(),
    val minImportance: Float = 0.0f,
    val limit: Int = 5
)

@Serializable
data class ThreeTierMemorySnapshot(
    val instantMemories: List<MemoryEntry> = emptyList(),
    val recentCapabilities: List<MemoryEntry> = emptyList(),
    val remoteStandbyMemories: List<MemoryEntry> = emptyList()
) {
    val totalCount: Int
        get() = instantMemories.size + recentCapabilities.size + remoteStandbyMemories.size
}

interface LongTermMemoryStore {
    suspend fun store(entry: MemoryEntry): MemoryEntry
    suspend fun get(id: String): MemoryEntry?
    suspend fun findByKey(key: String, type: MemoryType): MemoryEntry?
    suspend fun search(query: MemoryQuery): List<MemoryEntry>
    suspend fun listByType(type: MemoryType): List<MemoryEntry>
    suspend fun getAll(): List<MemoryEntry>
    suspend fun delete(id: String): Boolean
    suspend fun deleteByType(type: MemoryType): Int
    suspend fun clearAll(): Int
    suspend fun pruneExpiredAndLowImportance(maxEntries: Int = 500): Int
    suspend fun exportJson(): String
    suspend fun importJson(jsonString: String): Int
}

class DefaultLongTermMemoryManager(
    private val maxCapacity: Int = 500,
    private val persistenceBridge: MemoryPersistenceBridge? = null
) : LongTermMemoryStore {

    private val lock = Any()
    private val memoryMap = LinkedHashMap<String, MemoryEntry>()
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true }
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    suspend fun initializeFromStore() {
        val bridge = persistenceBridge ?: return
        val restored = runCatching { bridge.loadAll() }.getOrDefault(emptyList())
        synchronized(lock) {
            restored.forEach { entry ->
                if (!entry.isExpired && !memoryMap.containsKey(entry.id)) {
                    memoryMap[entry.id] = entry
                }
            }
            if (memoryMap.size > maxCapacity) {
                pruneInternal(maxCapacity)
            }
        }
    }

    override suspend fun store(entry: MemoryEntry): MemoryEntry {
        val normalized = synchronized(lock) {
            val item = entry.copy(lastAccessedAtMs = System.currentTimeMillis())
            memoryMap[item.id] = item
            if (memoryMap.size > maxCapacity) {
                pruneInternal(maxCapacity)
            }
            item
        }
        persistenceBridge?.let { bridge ->
            persistScope.launch { runCatching { bridge.save(normalized) } }
        }
        return normalized
    }

    override suspend fun get(id: String): MemoryEntry? = synchronized(lock) {
        val entry = memoryMap[id] ?: return null
        if (entry.isExpired) {
            memoryMap.remove(id)
            return null
        }
        val accessed = entry.copy(
            lastAccessedAtMs = System.currentTimeMillis(),
            accessCount = entry.accessCount + 1
        )
        memoryMap[id] = accessed
        accessed
    }

    override suspend fun findByKey(key: String, type: MemoryType): MemoryEntry? = synchronized(lock) {
        val match = memoryMap.values.firstOrNull { it.type == type && it.key.equals(key, ignoreCase = true) }
        if (match != null && match.isExpired) {
            memoryMap.remove(match.id)
            return null
        }
        match
    }

    override suspend fun search(query: MemoryQuery): List<MemoryEntry> = synchronized(lock) {
        val queryTokens = tokenizeQuery(query.query)
        val now = System.currentTimeMillis()

        // Clean expired on read
        val activeEntries = memoryMap.values.filter { !it.isExpired }

        activeEntries
            .filter { entry ->
                val matchesType = entry.type in query.types
                val matchesTier = query.tiers == null || entry.resolvedTier in query.tiers
                val matchesConversation = query.conversationId == null ||
                    entry.resolvedTier != MemoryTier.INSTANT ||
                    entry.conversationId == null ||
                    entry.conversationId == query.conversationId
                matchesType &&
                    matchesTier &&
                    matchesConversation &&
                    entry.importance >= query.minImportance &&
                    (query.tags.isEmpty() || query.tags.any { tag -> entry.tags.contains(tag) })
            }
            .map { entry ->
                val score = computeRelevanceScore(entry, queryTokens, now)
                entry to score
            }
            .filter { if (queryTokens.isNotEmpty()) it.second > 0f else true }
            .sortedByDescending { it.second }
            .take(query.limit)
            .map { (entry, _) ->
                // Update access metadata
                val updated = entry.copy(
                    lastAccessedAtMs = now,
                    accessCount = entry.accessCount + 1
                )
                memoryMap[entry.id] = updated
                updated
            }
    }

    fun listByTier(tier: MemoryTier, conversationId: String? = null): List<MemoryEntry> = synchronized(lock) {
        memoryMap.values
            .filter { entry ->
                !entry.isExpired &&
                    entry.resolvedTier == tier &&
                    (tier != MemoryTier.INSTANT || conversationId == null || entry.conversationId == conversationId)
            }
            .sortedByDescending { it.lastAccessedAtMs }
    }

    suspend fun queryThreeTierContext(
        query: String,
        conversationId: String?,
        instantLimit: Int = 4,
        recentLimit: Int = 6,
        remoteLimit: Int = 3
    ): ThreeTierMemorySnapshot {
        val queryTokens = tokenizeQuery(query)
        val now = System.currentTimeMillis()

        return synchronized(lock) {
            val activeEntries = memoryMap.values.filter { !it.isExpired }

            // Tier 1: INSTANT — useful results from *this* active conversation
            val instantPool = if (conversationId.isNullOrBlank()) {
                emptyList()
            } else {
                activeEntries.filter {
                    it.resolvedTier == MemoryTier.INSTANT && it.conversationId == conversationId
                }
            }
            val instantRanked = instantPool
                .map { entry ->
                    val score = if (queryTokens.isEmpty()) 1f else computeRelevanceScore(entry, queryTokens, now)
                    entry to score
                }
                .sortedWith(compareByDescending<Pair<MemoryEntry, Float>> { it.second > 0f }.thenByDescending { it.first.lastAccessedAtMs })
                .take(instantLimit)
                .map { it.first }

            // Tier 2: RECENT — usable capabilities (tools/docs), user profile, and relevant skills/episodics
            val recentPool = activeEntries.filter { it.resolvedTier == MemoryTier.RECENT && it.isUsableInCurrentChat }
            val pinnedOrCoreCapabilities = recentPool.filter {
                it.isPinned || it.source == "mcp_registry" || it.source == "rag_doc" || it.source == "runtime_mode" || it.type == MemoryType.PROFILE
            }.sortedByDescending { it.importance }
            val queryMatchedRecent = recentPool
                .map { it to computeRelevanceScore(it, queryTokens, now) }
                .filter { if (queryTokens.isNotEmpty()) it.second > 0f else true }
                .sortedByDescending { it.second }
                .map { it.first }
            val recentSelected = (queryMatchedRecent + pinnedOrCoreCapabilities)
                .distinctBy { it.id }
                .take(recentLimit)

            // Tier 3: REMOTE — standby/offline/gated context NOT usable at present
            val remotePool = activeEntries.filter { it.resolvedTier == MemoryTier.REMOTE }
            val remoteMatched = remotePool
                .map { it to computeRelevanceScore(it, queryTokens, now) }
                .sortedWith(compareByDescending<Pair<MemoryEntry, Float>> { it.second }.thenByDescending { it.first.lastAccessedAtMs })
                .take(remoteLimit)
                .map { it.first }

            ThreeTierMemorySnapshot(
                instantMemories = instantRanked,
                recentCapabilities = recentSelected,
                remoteStandbyMemories = remoteMatched
            )
        }
    }

    /**
     * Distills useful outcomes / decisions / numbers / tool results from the current turn
     * into Tier 1 (INSTANT) memory scoped strictly to [conversationId].
     */
    suspend fun captureInstantResult(
        conversationId: String,
        userPrompt: String,
        assistantResponse: String,
        toolSummary: String? = null,
        maxDurationTtlMs: Long = 24L * 60 * 60 * 1000L
    ): MemoryEntry? {
        if (conversationId.isBlank()) return null
        val cleanedResponse = assistantResponse.trim()
        if (cleanedResponse.length < 24 ||
            cleanedResponse.startsWith("⚠️") ||
            cleanedResponse.startsWith("Model Inference Unavailable") ||
            cleanedResponse.startsWith("Clinical Inference Notice")
        ) {
            return null
        }

        val distilled = distillUsefulResult(userPrompt, cleanedResponse, toolSummary)
        if (distilled.isBlank()) return null

        val now = System.currentTimeMillis()
        val entry = MemoryEntry(
            id = "instant_${conversationId}_${now}",
            type = MemoryType.INSTANT,
            key = "chat_result_${now}",
            content = distilled,
            tags = listOf("instant", "conv:$conversationId", if (toolSummary != null) "tool" else "answer"),
            importance = if (toolSummary != null) 0.92f else 0.85f,
            createdAtMs = now,
            lastAccessedAtMs = now,
            expiresAtMs = now + maxDurationTtlMs,
            conversationId = conversationId,
            source = if (toolSummary != null) "tool_result" else "chat_result",
            isUsableInCurrentChat = true
        )

        val stored = store(entry)

        // Cap instant memories per conversation to the latest 12 items so current context stays crisp
        val overflowIds = synchronized(lock) {
            val convEntries = memoryMap.values
                .filter { it.resolvedTier == MemoryTier.INSTANT && it.conversationId == conversationId }
                .sortedByDescending { it.createdAtMs }
            if (convEntries.size > 12) {
                val drop = convEntries.drop(12).map { it.id }
                drop.forEach { memoryMap.remove(it) }
                drop
            } else emptyList()
        }
        if (overflowIds.isNotEmpty()) {
            persistenceBridge?.let { bridge ->
                persistScope.launch { overflowIds.forEach { runCatching { bridge.delete(it) } } }
            }
        }
        return stored
    }

    /**
     * Atomically reconciles managed capability entries between Tier 2 (RECENT - usable now)
     * and Tier 3 (REMOTE - offline/gated/not usable at present).
     */
    suspend fun syncCapabilitiesSnapshot(
        activeCapabilities: List<MemoryEntry>,
        remoteCapabilities: List<MemoryEntry>,
        managedKeyPrefix: String = "cap_"
    ) {
        val now = System.currentTimeMillis()
        val incomingIds = (activeCapabilities.map { it.id } + remoteCapabilities.map { it.id }).toSet()

        val staleIds = synchronized(lock) {
            memoryMap.values
                .filter { it.key.startsWith(managedKeyPrefix) && it.id !in incomingIds }
                .map { it.id }
        }
        staleIds.forEach { delete(it) }

        activeCapabilities.forEach { entry ->
            store(
                entry.copy(
                    type = MemoryType.RECENT,
                    lastAccessedAtMs = now,
                    isUsableInCurrentChat = true,
                    unavailabilityReason = null
                )
            )
        }
        remoteCapabilities.forEach { entry ->
            store(
                entry.copy(
                    type = MemoryType.REMOTE,
                    lastAccessedAtMs = now,
                    isUsableInCurrentChat = false,
                    unavailabilityReason = entry.unavailabilityReason ?: "Unavailable in current session"
                )
            )
        }
    }

    override suspend fun listByType(type: MemoryType): List<MemoryEntry> = synchronized(lock) {
        memoryMap.values.filter { it.type == type && !it.isExpired }
    }

    override suspend fun getAll(): List<MemoryEntry> = synchronized(lock) {
        memoryMap.values.filter { !it.isExpired }.sortedByDescending { it.importance }
    }

    override suspend fun delete(id: String): Boolean {
        val removed = synchronized(lock) { memoryMap.remove(id) != null }
        if (removed) {
            persistenceBridge?.let { bridge ->
                persistScope.launch { runCatching { bridge.delete(id) } }
            }
        }
        return removed
    }

    override suspend fun deleteByType(type: MemoryType): Int {
        val toRemove = synchronized(lock) {
            val ids = memoryMap.values.filter { it.type == type }.map { it.id }
            ids.forEach { memoryMap.remove(it) }
            ids
        }
        if (toRemove.isNotEmpty()) {
            persistenceBridge?.let { bridge ->
                persistScope.launch {
                    toRemove.forEach { id -> runCatching { bridge.delete(id) } }
                }
            }
        }
        return toRemove.size
    }

    override suspend fun clearAll(): Int {
        val size = synchronized(lock) {
            val s = memoryMap.size
            memoryMap.clear()
            s
        }
        if (size > 0) {
            persistenceBridge?.let { bridge ->
                persistScope.launch { runCatching { bridge.deleteAll() } }
            }
        }
        return size
    }

    override suspend fun pruneExpiredAndLowImportance(maxEntries: Int): Int = synchronized(lock) {
        pruneInternal(maxEntries)
    }

    private fun pruneInternal(targetCapacity: Int): Int {
        var removedCount = 0

        // 1. Remove expired
        val expired = memoryMap.values.filter { it.isExpired }.map { it.id }
        expired.forEach {
            memoryMap.remove(it)
            removedCount++
        }

        // 2. If still over target, remove unpinned items with lowest importance
        if (memoryMap.size > targetCapacity) {
            val unpinned = memoryMap.values
                .filter { !it.isPinned }
                .sortedWith(compareBy<MemoryEntry> { it.importance }.thenBy { it.lastAccessedAtMs })

            val excess = memoryMap.size - targetCapacity
            val candidates = unpinned.take(excess)
            candidates.forEach {
                memoryMap.remove(it.id)
                removedCount++
            }
        }
        return removedCount
    }

    override suspend fun exportJson(): String = synchronized(lock) {
        val active = memoryMap.values.filter { !it.isExpired }
        json.encodeToString(active)
    }

    override suspend fun importJson(jsonString: String): Int {
        val imported = json.decodeFromString<List<MemoryEntry>>(jsonString)
        val stored = synchronized(lock) {
            val list = mutableListOf<MemoryEntry>()
            imported.forEach {
                if (!it.isExpired) {
                    memoryMap[it.id] = it
                    list.add(it)
                }
            }
            list
        }
        if (stored.isNotEmpty()) {
            persistenceBridge?.let { bridge ->
                persistScope.launch {
                    stored.forEach { entry -> runCatching { bridge.save(entry) } }
                }
            }
        }
        return stored.size
    }

    /**
     * Heuristic extractor for auto-detecting facts from user statements.
     */
    fun extractFactsFromUserStatement(statement: String): List<MemoryEntry> {
        val text = statement.trim()
        val facts = mutableListOf<MemoryEntry>()

        NAME_REGEX.find(text)?.let {
            val name = it.groupValues[1]
            facts.add(
                MemoryEntry(
                    type = MemoryType.PROFILE,
                    key = "user_name",
                    content = "User's name is $name.",
                    tags = listOf("identity", "name"),
                    importance = 0.9f,
                    isPinned = true
                )
            )
        }

        PREFERENCE_REGEX.find(text)?.let {
            val pref = it.groupValues[1].trim()
            if (pref.length in 3..60) {
                facts.add(
                    MemoryEntry(
                        type = MemoryType.PROFILE,
                        key = "preference_${pref.take(15).replace(" ", "_")}",
                        content = "User preference: $pref.",
                        tags = listOf("preference"),
                        importance = 0.7f
                    )
                )
            }
        }

        STUDY_REGEX.find(text)?.let {
            val subject = it.groupValues[1].trim()
            facts.add(
                MemoryEntry(
                    type = MemoryType.PROFILE,
                    key = "occupation_${subject.take(15).replace(" ", "_")}",
                    content = "User focus/study: $subject.",
                    tags = listOf("background", "study"),
                    importance = 0.8f
                )
            )
        }

        GOAL_REGEX.find(text)?.let {
            val goal = it.groupValues[1].trim()
            facts.add(
                MemoryEntry(
                    type = MemoryType.PROFILE,
                    key = "goal_${goal.take(15).replace(" ", "_")}",
                    content = "User goal: $goal.",
                    tags = listOf("goal"),
                    importance = 0.85f
                )
            )
        }

        TECH_REGEX.find(text)?.let {
            val tech = it.groupValues[1].trim()
            facts.add(
                MemoryEntry(
                    type = MemoryType.PROFILE,
                    key = "tech_stack_${tech.take(15).replace(" ", "_")}",
                    content = "User development stack: $tech.",
                    tags = listOf("technology", "stack"),
                    importance = 0.8f
                )
            )
        }

        return facts
    }

    /**
     * Helper to render memories formatted for inclusion in the attention prompt context.
     */
    fun formatForPrompt(memories: List<MemoryEntry>): String {
        if (memories.isEmpty()) return ""
        return memories.joinToString("\n") { "- ${it.content}" }
    }

    /**
     * Renders distinct perspectives for all 3 memory tiers:
     * 1) Instant (settled results of this chat)
     * 2) Recent (usable capabilities & user/workflow context for this chat)
     * 3) Remote (offline/gated/standby reference not usable at present)
     */
    fun formatThreeTierForPrompt(snapshot: ThreeTierMemorySnapshot): String {
        val parts = mutableListOf<String>()
        if (snapshot.instantMemories.isNotEmpty()) {
            parts.add(
                "### Instant Memory (Current Chat Useful Results):\n" +
                    snapshot.instantMemories.joinToString("\n") { "- ${it.content.trim()}" }
            )
        }
        if (snapshot.recentCapabilities.isNotEmpty()) {
            parts.add(
                "### Recent Memory (Active Capabilities & Context Usable Now):\n" +
                    snapshot.recentCapabilities.joinToString("\n") { "- ${it.content.trim()}" }
            )
        }
        if (snapshot.remoteStandbyMemories.isNotEmpty()) {
            parts.add(
                "### Remote Memory (Standby / Not Usable At Present — Reference Only, Do Not Invoke):\n" +
                    snapshot.remoteStandbyMemories.joinToString("\n") { entry ->
                        val reason = entry.unavailabilityReason?.takeIf { it.isNotBlank() } ?: "Inactive/remote"
                        "- ${entry.content.trim()} [Status: $reason]"
                    }
            )
        }
        return parts.joinToString("\n\n")
    }

    private fun distillUsefulResult(
        userPrompt: String,
        assistantResponse: String,
        toolSummary: String?
    ): String {
        val stripped = assistantResponse
            .replace(CODE_BLOCK_REGEX, " ")
            .replace(STEP_TRACE_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        val bullets = assistantResponse.lines()
            .asSequence()
            .map { it.trim() }
            .filter { (it.startsWith("- ") || it.startsWith("* ") || it.startsWith("• ")) && it.length > 8 }
            .take(2)
            .joinToString(" | ") { it.removePrefix("- ").removePrefix("* ").removePrefix("• ").take(90) }
        val leadSummary = stripped
            .split(SENTENCE_SPLIT_REGEX)
            .filter { it.length >= 12 }
            .take(2)
            .joinToString(" ")
            .ifBlank { stripped }
            .take(200)
        val coreOutcome = when {
            !toolSummary.isNullOrBlank() && leadSummary.isNotBlank() -> "${toolSummary.take(80)} -> $leadSummary"
            bullets.isNotBlank() && leadSummary.length < 140 -> "$leadSummary ($bullets)"
            else -> leadSummary
        }.take(260)
        val promptFocus = userPrompt.trim().replace(WHITESPACE_REGEX, " ").take(65)
        return if (coreOutcome.isBlank()) "" else "Topic '$promptFocus': $coreOutcome"
    }

    private fun tokenizeQuery(query: String): List<String> {
        val raw = TOKEN_SPLIT_REGEX.split(query.lowercase()).filter { it.isNotBlank() }
        if (raw.size <= 1) return raw
        return raw.filter { it !in MEMORY_STOP_WORDS }.distinct().ifEmpty { raw.distinct() }
    }

    private fun computeRelevanceScore(entry: MemoryEntry, queryTokens: List<String>, nowMs: Long): Float {
        var score = entry.importance * 0.4f // Baseline importance weight

        // Slight perspective affinity boost for Instant & active Recent capabilities
        if (entry.resolvedTier == MemoryTier.INSTANT) score += 0.08f
        if (!entry.isUsableInCurrentChat) score *= 0.85f

        if (queryTokens.isEmpty()) return score.coerceIn(0f, 1.0f)

        val entryTokens = TOKEN_SPLIT_REGEX
            .split("${entry.key} ${entry.content} ${entry.tags.joinToString(" ")}".lowercase())
            .filterTo(HashSet()) { it.isNotBlank() }
        val keyLower = entry.key.lowercase()

        var matched = 0
        var exactKeyHits = 0
        for (tok in queryTokens) {
            if (tok in entryTokens) {
                matched++
                if (keyLower.contains(tok)) exactKeyHits++
            }
        }

        if (matched == 0) return 0f

        val matchRatio = matched.toFloat() / queryTokens.size
        score += matchRatio * 0.48f + (exactKeyHits * 0.04f).coerceAtMost(0.12f)

        // Recency boost (up to 0.1 for accessed within last 24h)
        val hoursSinceAccess = ((nowMs - entry.lastAccessedAtMs) / (1000 * 3600)).coerceAtLeast(0)
        val recencyBoost = (1.0f / (1.0f + hoursSinceAccess * 0.05f)) * 0.1f
        score += recencyBoost

        return score.coerceIn(0f, 1.0f)
    }

    private companion object {
        val NAME_REGEX = Regex("(?i)(?:my name is|i am called|call me)\\s+([a-zA-Z]+)")
        val PREFERENCE_REGEX = Regex("(?i)i (?:prefer|like|always use)\\s+([a-zA-Z0-9\\s+#]+?)(?:\\.|,|!|$)")
        val STUDY_REGEX = Regex("(?i)i am (?:studying|a student of|working on)\\s+([a-zA-Z0-9\\s]+?)(?:\\.|,|!|$)")
        val GOAL_REGEX = Regex("(?i)my goal is (?:to\\s+)?([a-zA-Z0-9\\s]+?)(?:\\.|,|!|$)")
        val TECH_REGEX = Regex("(?i)i (?:code|program|develop|write)\\s+(?:in|using)\\s+([a-zA-Z0-9\\s+#]+?)(?:\\.|,|!|$)")
        val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```")
        val STEP_TRACE_REGEX = Regex("^>+\\s*Step \\d+:.*$", RegexOption.MULTILINE)
        val WHITESPACE_REGEX = Regex("\\s+")
        val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
        val TOKEN_SPLIT_REGEX = Regex("[^a-zA-Z0-9]+")
        val MEMORY_STOP_WORDS = setOf(
            "the", "and", "for", "with", "that", "this", "from", "what", "when", "where", "how",
            "are", "was", "were", "have", "has", "can", "will", "not", "you", "your", "my", "our",
            "is", "it", "in", "on", "to", "of", "a", "an"
        )
    }
}
