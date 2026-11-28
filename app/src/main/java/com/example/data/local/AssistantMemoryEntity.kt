package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MemoryCategory {
    USER_FACT,
    CORRECTION_RULE,
    REMINDER_NOTE
}

@Entity(tableName = "assistant_memories")
data class AssistantMemoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val category: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis()
) {
    val memoryCategory: MemoryCategory
        get() = runCatching { MemoryCategory.valueOf(category) }
            .getOrDefault(MemoryCategory.USER_FACT)
}
