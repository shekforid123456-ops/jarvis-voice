package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AssistantMemoryDao {
    @Query("SELECT * FROM assistant_memories ORDER BY createdAt DESC, id DESC")
    fun observeAllMemories(): Flow<List<AssistantMemoryEntity>>

    @Query("SELECT * FROM assistant_memories ORDER BY createdAt DESC, id DESC")
    suspend fun getAllMemoriesSync(): List<AssistantMemoryEntity>

    @Query("SELECT COUNT(*) FROM assistant_memories WHERE LOWER(content) = LOWER(:content)")
    suspend fun countByContent(content: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: AssistantMemoryEntity): Long

    @Query("DELETE FROM assistant_memories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM assistant_memories WHERE LOWER(content) LIKE '%' || LOWER(:snippet) || '%'")
    suspend fun deleteMatching(snippet: String)

    @Query("DELETE FROM assistant_memories")
    suspend fun clearAll()
}
