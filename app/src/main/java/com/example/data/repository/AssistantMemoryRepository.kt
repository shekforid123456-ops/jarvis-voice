package com.example.data.repository

import com.example.data.local.AssistantMemoryDao
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryCategory
import kotlinx.coroutines.flow.Flow

class AssistantMemoryRepository(
    private val chatDao: ChatMessageDao,
    private val memoryDao: AssistantMemoryDao
) {
    val chatMessages: Flow<List<ChatMessageEntity>> = chatDao.observeAllMessages()
    val memories: Flow<List<AssistantMemoryEntity>> = memoryDao.observeAllMemories()

    suspend fun appendChatMessage(
        isUser: Boolean,
        text: String,
        tagLabel: String? = null,
        imagePath: String? = null
    ) {
        val now = System.currentTimeMillis()
        chatDao.insertMessage(
            ChatMessageEntity(
                isUser = isUser,
                text = text,
                tagLabel = tagLabel,
                imagePath = imagePath,
                timestamp = now
            )
        )
        // Retain at least 3 full days (keep 7 days before pruning old history)
        val sevenDaysAgo = now - SEVEN_DAYS_MS
        chatDao.deleteOlderThan(sevenDaysAgo)
    }

    suspend fun getRecentChatHistory(limit: Int = 40): List<ChatMessageEntity> {
        val threeDaysAgo = System.currentTimeMillis() - THREE_DAYS_MS
        return chatDao.getMessagesSinceDesc(threeDaysAgo, limit).reversed()
    }

    suspend fun clearChatHistory() = chatDao.clearAll()

    suspend fun getAllMemories(): List<AssistantMemoryEntity> = memoryDao.getAllMemoriesSync()

    suspend fun saveMemory(category: MemoryCategory, content: String) {
        val clean = content.trim()
        if (clean.isEmpty()) return
        if (memoryDao.countByContent(clean) > 0) return
        memoryDao.insertMemory(
            AssistantMemoryEntity(
                category = category.name,
                content = clean,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun forgetMemory(id: Long) = memoryDao.deleteById(id)

    suspend fun forgetMatching(snippet: String) {
        val clean = snippet.trim()
        if (clean.isNotEmpty()) {
            memoryDao.deleteMatching(clean)
        }
    }

    suspend fun clearAllMemories() = memoryDao.clearAll()

    companion object {
        private const val THREE_DAYS_MS = 3L * 24L * 60L * 60L * 1000L
        private const val SEVEN_DAYS_MS = 7L * 24L * 60L * 60L * 1000L
    }
}
