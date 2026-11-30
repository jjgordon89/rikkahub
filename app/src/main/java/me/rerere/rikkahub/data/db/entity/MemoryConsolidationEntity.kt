package me.rerere.rikkahub.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * R9: how far automatic memory consolidation has read each conversation. Messages created at
 * or before [consolidatedUntil] are never sent to the consolidation model again.
 *
 * Deliberately no foreign key to `ConversationEntity`: a row for a deleted conversation is a
 * harmless few bytes, while a cascade would make backup reconciliation order-sensitive.
 */
@Entity(tableName = "memory_consolidation")
data class MemoryConsolidationEntity(
    @PrimaryKey
    @ColumnInfo("conversation_id")
    val conversationId: String,
    @ColumnInfo("consolidated_until")
    val consolidatedUntil: Long,
    @ColumnInfo("updated_at")
    val updatedAt: Long,
)
