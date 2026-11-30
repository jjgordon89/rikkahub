package me.rerere.rikkahub.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import me.rerere.rikkahub.data.db.entity.MemoryConsolidationEntity

@Dao
interface MemoryConsolidationDAO {
    @Query("SELECT * FROM memory_consolidation WHERE conversation_id = :conversationId")
    suspend fun get(conversationId: String): MemoryConsolidationEntity?

    @Upsert
    suspend fun upsert(entity: MemoryConsolidationEntity)

    @Query("DELETE FROM memory_consolidation")
    suspend fun clear()
}
