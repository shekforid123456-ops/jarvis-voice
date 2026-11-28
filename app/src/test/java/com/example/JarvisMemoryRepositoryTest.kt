package com.example

import com.example.data.local.AssistantMemoryDao
import com.example.data.local.AssistantMemoryEntity
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.EventType
import com.example.data.local.InboxEventDao
import com.example.data.local.InboxEventEntity
import com.example.data.local.MemoryCategory
import com.example.data.repository.AssistantMemoryRepository
import com.example.data.repository.InboxRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JarvisMemoryRepositoryTest {

    @Test
    fun retainsConversationsFromLastThreeDaysAndPrunesExpired() = runTest {
        val chatDao = FakeChatMessageDao()
        val memDao = FakeAssistantMemoryDao()
        val repo = AssistantMemoryRepository(chatDao, memDao)

        val now = System.currentTimeMillis()
        val twoDaysAgo = now - (2L * 24L * 60L * 60L * 1000L)
        val fourDaysAgo = now - (4L * 24L * 60L * 60L * 1000L)

        chatDao.insertMessage(
            ChatMessageEntity(isUser = true, text = "Two days ago topic", timestamp = twoDaysAgo)
        )
        chatDao.insertMessage(
            ChatMessageEntity(isUser = true, text = "Four days ago topic", timestamp = fourDaysAgo)
        )
        repo.appendChatMessage(isUser = false, text = "Recent reply")

        val threeDayHistory = repo.getRecentChatHistory(limit = 40)
        assertTrue(threeDayHistory.any { it.text == "Two days ago topic" })
        assertTrue(threeDayHistory.any { it.text == "Recent reply" })
        assertTrue(threeDayHistory.none { it.text == "Four days ago topic" })
    }

    @Test
    fun savesSelfImprovementRulesWithoutDuplicates() = runTest {
        val repo = AssistantMemoryRepository(FakeChatMessageDao(), FakeAssistantMemoryDao())

        repo.saveMemory(MemoryCategory.CORRECTION_RULE, "Always keep replies concise")
        repo.saveMemory(MemoryCategory.CORRECTION_RULE, "Always keep replies concise")
        repo.saveMemory(MemoryCategory.USER_FACT, "User name is Farid")

        val memories = repo.getAllMemories()
        assertEquals(2, memories.size)
        assertEquals(1, memories.count { it.memoryCategory == MemoryCategory.CORRECTION_RULE })
    }

    @Test
    fun deduplicatesRepeatedCallNotifications() = runTest {
        val inboxRepo = InboxRepository(FakeInboxEventDao())
        val now = System.currentTimeMillis()

        inboxRepo.recordNotificationEvent(
            type = EventType.CALL,
            senderName = "Rahim",
            appLabel = "Phone",
            packageName = "com.android.dialer",
            messageBody = "1 missed call",
            timestamp = now
        )
        inboxRepo.recordNotificationEvent(
            type = EventType.CALL,
            senderName = "Rahim",
            appLabel = "Phone",
            packageName = "com.android.dialer",
            messageBody = "1 missed call",
            timestamp = now + 2000L
        )

        val events = inboxRepo.allEvents.first()
        assertEquals(1, events.size)
    }

    private class FakeChatMessageDao : ChatMessageDao {
        private val items = MutableStateFlow<List<ChatMessageEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAllMessages(): Flow<List<ChatMessageEntity>> = items

        override suspend fun getMessagesSinceDesc(sinceMs: Long, limit: Int): List<ChatMessageEntity> {
            return items.value
                .filter { it.timestamp >= sinceMs }
                .sortedWith(compareByDescending<ChatMessageEntity> { it.timestamp }.thenByDescending { it.id })
                .take(limit)
        }

        override suspend fun deleteOlderThan(olderThanMs: Long) {
            items.value = items.value.filter { it.timestamp >= olderThanMs }
        }

        override suspend fun insertMessage(message: ChatMessageEntity): Long {
            val id = nextId++
            items.value = items.value + message.copy(id = id)
            return id
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }

    private class FakeAssistantMemoryDao : AssistantMemoryDao {
        private val items = MutableStateFlow<List<AssistantMemoryEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAllMemories(): Flow<List<AssistantMemoryEntity>> = items

        override suspend fun getAllMemoriesSync(): List<AssistantMemoryEntity> = items.value

        override suspend fun countByContent(content: String): Int =
            items.value.count { it.content.equals(content, ignoreCase = true) }

        override suspend fun insertMemory(memory: AssistantMemoryEntity): Long {
            val id = nextId++
            items.value = listOf(memory.copy(id = id)) + items.value
            return id
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun deleteMatching(snippet: String) {
            items.value = items.value.filterNot { it.content.contains(snippet, ignoreCase = true) }
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }

    private class FakeInboxEventDao : InboxEventDao {
        private val items = MutableStateFlow<List<InboxEventEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAllEvents(): Flow<List<InboxEventEntity>> = items

        override fun observeUnreadCount(): Flow<Int> =
            items.map { list -> list.count { !it.isRead } }

        override suspend fun getUnreadEventsSync(): List<InboxEventEntity> =
            items.value.filter { !it.isRead }

        override suspend fun getRecentEventsSync(): List<InboxEventEntity> = items.value

        override suspend fun getEventsByIds(ids: List<Long>): List<InboxEventEntity> =
            items.value.filter { it.id in ids }

        override suspend fun countRecentDuplicate(
            pkg: String,
            sender: String,
            body: String,
            sinceMs: Long
        ): Int = items.value.count {
            it.packageName == pkg &&
                it.senderName == sender &&
                it.messageBody == body &&
                it.timestamp >= sinceMs
        }

        override suspend fun insertEvent(event: InboxEventEntity): Long {
            val id = nextId++
            items.value = listOf(event.copy(id = id)) + items.value
            return id
        }

        override suspend fun markAsRead(ids: List<Long>) {
            items.value = items.value.map { if (it.id in ids) it.copy(isRead = true) else it }
        }

        override suspend fun markAllRead() {
            items.value = items.value.map { it.copy(isRead = true) }
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }
}
