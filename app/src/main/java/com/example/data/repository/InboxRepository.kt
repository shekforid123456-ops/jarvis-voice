package com.example.data.repository

import com.example.data.local.EventType
import com.example.data.local.InboxEventDao
import com.example.data.local.InboxEventEntity
import com.example.service.NotificationLiveBus
import kotlinx.coroutines.flow.Flow

class InboxRepository(private val dao: InboxEventDao) {
    val allEvents: Flow<List<InboxEventEntity>> = dao.observeAllEvents()
    val unreadCount: Flow<Int> = dao.observeUnreadCount()

    suspend fun recordNotificationEvent(
        type: EventType,
        senderName: String,
        appLabel: String,
        packageName: String,
        messageBody: String,
        timestamp: Long = System.currentTimeMillis(),
        isRead: Boolean = false,
        emitLive: Boolean = true
    ): InboxEventEntity? {
        val cleanSender = senderName.trim().ifEmpty { "Unknown" }
        val cleanBody = messageBody.trim()
        val recentDupes = dao.countRecentDuplicate(
            pkg = packageName,
            sender = cleanSender,
            body = cleanBody,
            sinceMs = timestamp - 10_000L
        )
        if (recentDupes > 0) return null

        val entity = InboxEventEntity(
            type = type.name,
            senderName = cleanSender,
            appLabel = appLabel,
            packageName = packageName,
            messageBody = cleanBody,
            timestamp = timestamp,
            isRead = isRead
        )
        val rowId = dao.insertEvent(entity)
        val saved = entity.copy(id = rowId)
        if (emitLive && !isRead) {
            NotificationLiveBus.emit(saved)
        }
        return saved
    }

    suspend fun getUnreadEvents(): List<InboxEventEntity> = dao.getUnreadEventsSync()

    suspend fun getRecentEvents(): List<InboxEventEntity> = dao.getRecentEventsSync()

    suspend fun getEventsByIds(ids: List<Long>): List<InboxEventEntity> {
        if (ids.isEmpty()) return emptyList()
        return dao.getEventsByIds(ids)
    }

    suspend fun markAsRead(ids: List<Long>) {
        if (ids.isNotEmpty()) {
            dao.markAsRead(ids)
        }
    }

    suspend fun markAllRead() = dao.markAllRead()

    suspend fun deleteById(id: Long) = dao.deleteById(id)

    suspend fun clearAll() = dao.clearAll()
}
