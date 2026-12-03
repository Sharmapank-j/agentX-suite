package com.agentx.data.repository

import com.agentx.data.local.dao.AgentDao
import com.agentx.data.local.dao.ConversationDao
import com.agentx.data.local.dao.ExecutionDao
import com.agentx.data.local.dao.MemoryDao
import com.agentx.data.local.dao.MessageDao
import com.agentx.data.local.dao.ModelDao
import com.agentx.data.local.dao.TeamDao
import com.agentx.data.local.dao.ToolDao
import com.agentx.data.local.entity.AgentEntity
import com.agentx.data.local.entity.AgentTeamEntity
import com.agentx.data.local.entity.ConversationEntity
import com.agentx.data.local.entity.ExecutionEntity
import com.agentx.data.local.entity.MemoryEntity
import com.agentx.data.local.entity.MessageEntity
import com.agentx.data.local.entity.ModelEntity
import com.agentx.data.local.entity.TeamMemberEntity
import com.agentx.data.local.entity.ToolEntity
import com.agentx.data.local.entity.ToolPermissionEntity
import com.agentx.domain.models.Agent
import com.agentx.domain.models.AgentRole
import com.agentx.domain.models.AgentTeam
import com.agentx.domain.models.Conversation
import com.agentx.domain.models.ExecutionLog
import com.agentx.domain.models.ExecutionStatus
import com.agentx.domain.models.GGUFModel
import com.agentx.domain.models.Memory
import com.agentx.domain.models.Message
import com.agentx.domain.models.MessageRole
import com.agentx.domain.models.MessageStatus
import com.agentx.domain.models.Tool
import com.agentx.domain.models.ToolPermission
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

// --- Model Repository ---
interface ModelRepository {
    fun getAllModels(): Flow<List<GGUFModel>>
    fun getActiveModel(): Flow<GGUFModel?>
    suspend fun getModelById(id: String): GGUFModel?
    suspend fun addModel(model: GGUFModel)
    suspend fun updateModel(model: GGUFModel)
    suspend fun setActiveModel(id: String)
    suspend fun deleteModel(id: String)
}

class ModelRepositoryImpl(private val modelDao: ModelDao) : ModelRepository {
    override fun getAllModels(): Flow<List<GGUFModel>> =
        modelDao.getAllModels().map { list ->
            list.map { it.toDomain() }
        }

    override fun getActiveModel(): Flow<GGUFModel?> =
        modelDao.getActiveModel().map { it?.toDomain() }

    override suspend fun getModelById(id: String): GGUFModel? =
        modelDao.getModelById(id)?.toDomain()

    override suspend fun addModel(model: GGUFModel) {
        modelDao.insertModel(model.toEntity())
    }

    override suspend fun updateModel(model: GGUFModel) {
        modelDao.updateModel(model.toEntity())
    }

    override suspend fun setActiveModel(id: String) {
        modelDao.setActiveModel(id)
    }

    override suspend fun deleteModel(id: String) {
        modelDao.getModelById(id)?.let { modelDao.deleteModel(it) }
    }

    private fun ModelEntity.toDomain() = GGUFModel(
        id = id,
        name = name,
        filePath = filePath,
        uriString = uriString,
        sizeBytes = sizeBytes,
        architecture = architecture,
        contextLength = contextLength,
        tensorCount = tensorCount,
        format = format,
        quantization = quantization,
        capabilityProfile = capabilityProfile,
        isStaged = isStaged,
        isActive = isActive,
        threads = threads,
        temperature = temperature,
        topP = topP,
        mmprojPath = mmprojPath,
        supportsVision = supportsVision,
        createdAt = createdAt
    )

    private fun GGUFModel.toEntity() = ModelEntity(
        id = id,
        name = name,
        filePath = filePath,
        uriString = uriString,
        sizeBytes = sizeBytes,
        architecture = architecture,
        contextLength = contextLength,
        tensorCount = tensorCount,
        format = format,
        quantization = quantization,
        capabilityProfile = capabilityProfile,
        isStaged = isStaged,
        isActive = isActive,
        threads = threads,
        temperature = temperature,
        topP = topP,
        mmprojPath = mmprojPath,
        supportsVision = supportsVision,
        createdAt = createdAt
    )
}

// --- Conversation & Message Repository ---
interface ConversationRepository {
    fun getAllConversations(): Flow<List<Conversation>>
    fun searchConversations(query: String): Flow<List<Conversation>>
    suspend fun getConversationById(id: String): Conversation?
    suspend fun createConversation(conversation: Conversation)
    suspend fun updateConversation(conversation: Conversation)
    suspend fun setPinned(id: String, pinned: Boolean)
    suspend fun setArchived(id: String, archived: Boolean)
    suspend fun setFolder(id: String, folderName: String?)
    suspend fun deleteConversation(id: String)
    fun getMessagesForConversation(conversationId: String): Flow<List<Message>>
    suspend fun sendMessage(message: Message)
    suspend fun updateMessage(message: Message)
    suspend fun deleteMessage(id: String)
    suspend fun clearMessagesForConversation(conversationId: String)
}

class ConversationRepositoryImpl(
    private val conversationDao: ConversationDao,
    private val messageDao: MessageDao
) : ConversationRepository {
    override fun getAllConversations(): Flow<List<Conversation>> =
        conversationDao.getAllConversations().map { list ->
            list.map { it.toDomain() }
        }

    override fun searchConversations(query: String): Flow<List<Conversation>> =
        conversationDao.searchConversations(query).map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun getConversationById(id: String): Conversation? =
        conversationDao.getConversationById(id)?.toDomain()

    override suspend fun createConversation(conversation: Conversation) {
        conversationDao.insertConversation(conversation.toEntity())
    }

    override suspend fun updateConversation(conversation: Conversation) {
        conversationDao.updateConversation(conversation.toEntity())
    }

    override suspend fun setPinned(id: String, pinned: Boolean) {
        conversationDao.setPinned(id, pinned)
    }

    override suspend fun setArchived(id: String, archived: Boolean) {
        conversationDao.setArchived(id, archived)
    }

    override suspend fun setFolder(id: String, folderName: String?) {
        conversationDao.setFolder(id, folderName)
    }

    override suspend fun deleteConversation(id: String) {
        messageDao.deleteMessagesForConversation(id)
        conversationDao.deleteConversationById(id)
    }

    override fun getMessagesForConversation(conversationId: String): Flow<List<Message>> =
        messageDao.getMessagesForConversation(conversationId).map { list ->
            list.map { it.toDomain() }
        }

    override suspend fun sendMessage(message: Message) {
        messageDao.insertMessage(message.toEntity())
    }

    override suspend fun updateMessage(message: Message) {
        messageDao.updateMessage(message.toEntity())
    }

    override suspend fun deleteMessage(id: String) {
        messageDao.deleteMessageById(id)
    }

    override suspend fun clearMessagesForConversation(conversationId: String) {
        messageDao.deleteMessagesForConversation(conversationId)
    }

    private fun ConversationEntity.toDomain() = Conversation(
        id = id,
        title = title,
        createdAt = createdAt,
        updatedAt = updatedAt,
        activeAgentId = activeAgentId,
        activeTeamId = activeTeamId,
        isPinned = isPinned,
        folderName = folderName,
        isArchived = isArchived
    )

    private fun Conversation.toEntity() = ConversationEntity(
        id = id,
        title = title,
        createdAt = createdAt,
        updatedAt = updatedAt,
        activeAgentId = activeAgentId,
        activeTeamId = activeTeamId,
        isPinned = isPinned,
        folderName = folderName,
        isArchived = isArchived
    )

    private fun MessageEntity.toDomain() = Message(
        id = id,
        conversationId = conversationId,
        role = try { MessageRole.valueOf(role) } catch (_: Exception) { MessageRole.ASSISTANT },
        senderName = senderName,
        content = content,
        timestamp = timestamp,
        agentId = agentId,
        tokenCount = tokenCount,
        status = try { MessageStatus.valueOf(status) } catch (_: Exception) { MessageStatus.COMPLETED },
        attachmentUri = attachmentUri,
        attachmentMimeType = attachmentMimeType,
        ttftMs = ttftMs,
        tokensPerSecond = tokensPerSecond
    )

    private fun Message.toEntity() = MessageEntity(
        id = id,
        conversationId = conversationId,
        role = role.name,
        senderName = senderName,
        content = content,
        timestamp = timestamp,
        agentId = agentId,
        tokenCount = tokenCount,
        status = status.name,
        attachmentUri = attachmentUri,
        attachmentMimeType = attachmentMimeType,
        ttftMs = ttftMs,
        tokensPerSecond = tokensPerSecond
    )
}

// --- Agent & Team Repository ---
interface AgentRepository {
    fun getAllAgents(): Flow<List<Agent>>
    suspend fun getAgentById(id: String): Agent?
    suspend fun saveAgent(agent: Agent)
    suspend fun deleteAgent(id: String)
    fun getAllTeams(): Flow<List<AgentTeam>>
    suspend fun getTeamById(id: String): AgentTeam?
    suspend fun saveTeam(team: AgentTeam)
    suspend fun deleteTeam(id: String)
}

class AgentRepositoryImpl(
    private val agentDao: AgentDao,
    private val teamDao: TeamDao
) : AgentRepository {
    override fun getAllAgents(): Flow<List<Agent>> =
        agentDao.getAllAgents().map { list -> list.map { it.toDomain() } }

    override suspend fun getAgentById(id: String): Agent? =
        agentDao.getAgentById(id)?.toDomain()

    override suspend fun saveAgent(agent: Agent) {
        agentDao.insertAgent(agent.toEntity())
    }

    override suspend fun deleteAgent(id: String) {
        agentDao.getAgentById(id)?.let { agentDao.deleteAgent(it) }
    }

    override fun getAllTeams(): Flow<List<AgentTeam>> =
        combine(teamDao.getAllTeams(), agentDao.getAllAgents()) { teams, _ ->
            teams.map { it.toDomain(emptyList()) }
        }

    override suspend fun getTeamById(id: String): AgentTeam? =
        teamDao.getTeamById(id)?.toDomain(emptyList())

    override suspend fun saveTeam(team: AgentTeam) {
        teamDao.insertTeam(team.toEntity())
        teamDao.deleteTeamMembers(team.id)
        val memberEntities = team.memberAgentIds.mapIndexed { index, agentId ->
            TeamMemberEntity(
                id = "${team.id}_$agentId",
                teamId = team.id,
                agentId = agentId,
                executionOrder = index
            )
        }
        teamDao.insertTeamMembers(memberEntities)
    }

    override suspend fun deleteTeam(id: String) {
        teamDao.getTeamById(id)?.let { teamDao.deleteTeam(it) }
    }

    private fun AgentEntity.toDomain() = Agent(
        id = id,
        name = name,
        role = try { AgentRole.valueOf(role) } catch (_: Exception) { AgentRole.ANALYST },
        systemPrompt = systemPrompt,
        modelId = modelId,
        temperature = temperature,
        topP = topP,
        maxTokens = maxTokens,
        assignedToolIds = emptyList(),
        isDefault = isDefault,
        icon = icon
    )

    private fun Agent.toEntity() = AgentEntity(
        id = id,
        name = name,
        role = role.name,
        systemPrompt = systemPrompt,
        modelId = modelId,
        temperature = temperature,
        topP = topP,
        maxTokens = maxTokens,
        assignedToolsJson = "[]",
        isDefault = isDefault,
        icon = icon
    )

    private fun AgentTeamEntity.toDomain(memberIds: List<String>) = AgentTeam(
        id = id,
        name = name,
        description = description,
        supervisorAgentId = supervisorAgentId,
        memberAgentIds = memberIds,
        createdAt = createdAt
    )

    private fun AgentTeam.toEntity() = AgentTeamEntity(
        id = id,
        name = name,
        description = description,
        supervisorAgentId = supervisorAgentId,
        createdAt = createdAt
    )
}

// --- Tool Repository ---
interface ToolRepository {
    fun getAllTools(): Flow<List<Tool>>
    fun getAllPermissions(): Flow<List<ToolPermission>>
    suspend fun getToolById(id: String): Tool?
    suspend fun updatePermission(permission: ToolPermission)
}

class ToolRepositoryImpl(private val toolDao: ToolDao) : ToolRepository {
    override fun getAllTools(): Flow<List<Tool>> =
        toolDao.getAllTools().map { list -> list.map { it.toDomain() } }

    override fun getAllPermissions(): Flow<List<ToolPermission>> =
        toolDao.getAllPermissions().map { list -> list.map { it.toDomain() } }

    override suspend fun getToolById(id: String): Tool? =
        toolDao.getToolById(id)?.toDomain()

    override suspend fun updatePermission(permission: ToolPermission) {
        toolDao.setPermission(
            ToolPermissionEntity(
                id = permission.toolId,
                toolId = permission.toolId,
                granted = permission.granted,
                grantedAt = permission.grantedAt,
                autoApprove = permission.autoApprove
            )
        )
    }

    private fun ToolEntity.toDomain() = Tool(
        id = id,
        name = name,
        description = description,
        category = category,
        requiresPermission = requiresPermission,
        schemaJson = schemaJson
    )

    private fun ToolPermissionEntity.toDomain() = ToolPermission(
        toolId = toolId,
        granted = granted,
        grantedAt = grantedAt,
        autoApprove = autoApprove
    )
}

// --- Execution & Memory Repositories ---
interface ExecutionRepository {
    fun getExecutionsForConversation(conversationId: String): Flow<List<ExecutionLog>>
    fun getRecentExecutions(): Flow<List<ExecutionLog>>
    suspend fun logExecution(log: ExecutionLog)
    suspend fun updateExecution(log: ExecutionLog)
}

class ExecutionRepositoryImpl(private val executionDao: ExecutionDao) : ExecutionRepository {
    override fun getExecutionsForConversation(conversationId: String): Flow<List<ExecutionLog>> =
        executionDao.getExecutionsForConversation(conversationId).map { list -> list.map { it.toDomain() } }

    override fun getRecentExecutions(): Flow<List<ExecutionLog>> =
        executionDao.getRecentExecutions().map { list -> list.map { it.toDomain() } }

    override suspend fun logExecution(log: ExecutionLog) {
        executionDao.insertExecution(log.toEntity())
    }

    override suspend fun updateExecution(log: ExecutionLog) {
        executionDao.updateExecution(log.toEntity())
    }

    private fun ExecutionEntity.toDomain() = ExecutionLog(
        id = id,
        conversationId = conversationId,
        agentId = agentId,
        taskId = taskId,
        status = try { ExecutionStatus.valueOf(status) } catch (_: Exception) { ExecutionStatus.FAILED },
        inputContext = inputContext,
        outputResult = outputResult,
        toolCallsJson = toolCallsJson,
        tokenUsage = tokenUsage,
        executionTimeMs = executionTimeMs,
        errorDetails = errorDetails,
        startedAt = startedAt,
        completedAt = completedAt
    )

    private fun ExecutionLog.toEntity() = ExecutionEntity(
        id = id,
        conversationId = conversationId,
        agentId = agentId,
        taskId = taskId,
        status = status.name,
        inputContext = inputContext,
        outputResult = outputResult,
        toolCallsJson = toolCallsJson,
        tokenUsage = tokenUsage,
        executionTimeMs = executionTimeMs,
        errorDetails = errorDetails,
        startedAt = startedAt,
        completedAt = completedAt
    )
}

interface MemoryRepository {
    fun getActiveMemories(): Flow<List<Memory>>
    suspend fun saveMemory(memory: Memory)
    suspend fun deleteMemory(id: String)
}

class MemoryRepositoryImpl(private val memoryDao: MemoryDao) : MemoryRepository {
    override fun getActiveMemories(): Flow<List<Memory>> =
        memoryDao.getActiveMemories().map { list -> list.map { it.toDomain() } }

    override suspend fun saveMemory(memory: Memory) {
        memoryDao.insertMemory(
            MemoryEntity(
                id = memory.id,
                category = memory.category,
                content = memory.content,
                createdAt = memory.createdAt,
                updatedAt = memory.updatedAt,
                isArchived = memory.isArchived
            )
        )
    }

    override suspend fun deleteMemory(id: String) {
        memoryDao.deleteMemory(id)
    }

    private fun MemoryEntity.toDomain() = Memory(
        id = id,
        category = category,
        content = content,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isArchived = isArchived
    )
}

/**
 * Room-backed [com.agentx.core.memory.MemoryPersistenceBridge] for durable cross-restart
 * storage of [com.agentx.core.memory.MemoryEntry] items.
 */
class RoomMemoryPersistenceBridge(
    private val memoryDao: MemoryDao
) : com.agentx.core.memory.MemoryPersistenceBridge {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    override suspend fun loadAll(): List<com.agentx.core.memory.MemoryEntry> =
        memoryDao.getAllActiveMemoriesList().mapNotNull { entity ->
            try {
                json.decodeFromString(com.agentx.core.memory.MemoryEntry.serializer(), entity.content)
            } catch (_: Exception) {
                val type = try {
                    com.agentx.core.memory.MemoryType.valueOf(entity.category)
                } catch (_: Exception) {
                    com.agentx.core.memory.MemoryType.PROFILE
                }
                com.agentx.core.memory.MemoryEntry(
                    id = entity.id,
                    type = type,
                    key = entity.id,
                    content = entity.content,
                    createdAtMs = entity.createdAt,
                    lastAccessedAtMs = entity.updatedAt
                )
            }
        }

    override suspend fun save(entry: com.agentx.core.memory.MemoryEntry) {
        val serialized = json.encodeToString(com.agentx.core.memory.MemoryEntry.serializer(), entry)
        memoryDao.insertMemory(
            MemoryEntity(
                id = entry.id,
                category = entry.type.name,
                content = serialized,
                createdAt = entry.createdAtMs,
                updatedAt = entry.lastAccessedAtMs,
                isArchived = false
            )
        )
    }

    override suspend fun delete(id: String) {
        memoryDao.deleteMemory(id)
    }

    override suspend fun deleteAll() {
        memoryDao.clearAllMemories()
    }
}
