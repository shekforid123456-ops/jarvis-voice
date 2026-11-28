package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class EventType {
    CALL,
    SMS,
    MESSAGE
}

@Entity(tableName = "inbox_events")
data class InboxEventEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val type: String,
    val senderName: String,
    val appLabel: String,
    val packageName: String,
    val messageBody: String,
    val timestamp: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
) {
    val eventType: EventType
        get() = runCatching { EventType.valueOf(type) }.getOrDefault(EventType.MESSAGE)
}
