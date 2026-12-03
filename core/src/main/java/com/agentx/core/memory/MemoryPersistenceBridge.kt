package com.agentx.core.memory

/**
 * Persistence bridge allowing [DefaultLongTermMemoryManager] to hydrate from and sync to
 * an application's durable database (e.g., Room MemoryDao) without coupling :core to Room.
 */
interface MemoryPersistenceBridge {
    suspend fun loadAll(): List<MemoryEntry>
    suspend fun save(entry: MemoryEntry)
    suspend fun delete(id: String)
    suspend fun deleteAll()
}
