package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface InboxEventDao {
    @Query("SELECT * FROM inbox_events ORDER BY timestamp DESC")
    fun observeAllEvents(): Flow<List<InboxEventEntity>>

    @Query("SELECT COUNT(*) FROM inbox_events WHERE isRead = 0")
    fun observeUnreadCount(): Flow<Int>

    @Query("SELECT * FROM inbox_events WHERE isRead = 0 ORDER BY timestamp DESC LIMIT 20")
    suspend fun getUnreadEventsSync(): List<InboxEventEntity>

    @Query("SELECT * FROM inbox_events ORDER BY timestamp DESC LIMIT 20")
    suspend fun getRecentEventsSync(): List<InboxEventEntity>

    @Query("SELECT * FROM inbox_events WHERE id IN (:ids)")
    suspend fun getEventsByIds(ids: List<Long>): List<InboxEventEntity>

    @Query(
        "SELECT COUNT(*) FROM inbox_events WHERE packageName = :pkg AND senderName = :sender AND messageBody = :body AND timestamp >= :sinceMs"
    )
    suspend fun countRecentDuplicate(
        pkg: String,
        sender: String,
        body: String,
        sinceMs: Long
    ): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEvent(event: InboxEventEntity): Long

    @Query("UPDATE inbox_events SET isRead = 1 WHERE id IN (:ids)")
    suspend fun markAsRead(ids: List<Long>)

    @Query("UPDATE inbox_events SET isRead = 1")
    suspend fun markAllRead()

    @Query("DELETE FROM inbox_events WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM inbox_events")
    suspend fun clearAll()
}
