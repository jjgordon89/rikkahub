package me.rerere.rikkahub.data.db.fts

import android.util.Log
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.db.AppDatabase

private const val TAG = "MemoryFtsIndex"

/**
 * FTS5 projection of `MemoryEntity` used for top-K memory retrieval (plan R10).
 *
 * Deliberately NOT a Room migration: like `message_fts`, it is created best-effort in
 * `AppDatabaseFactory`'s onOpen. A device whose SQLite lacks FTS5 (or whose tokenizer
 * extension failed to load) must lose ranked retrieval, not crash-loop inside a migration.
 * The base table is untouched, so dropping this index never loses a memory.
 *
 * Sync is trigger-driven, so every writer of `MemoryEntity` (repository, backup restore,
 * import) stays consistent without code changes.
 */
internal val MEMORY_FTS_SETUP_SQL: List<String> = listOf(
    """
    CREATE VIRTUAL TABLE IF NOT EXISTS memory_fts USING fts5(
        content,
        memory_id UNINDEXED,
        assistant_id UNINDEXED,
        tokenize = 'simple'
    )
    """,
    """
    CREATE TRIGGER IF NOT EXISTS memory_fts_ai AFTER INSERT ON MemoryEntity BEGIN
        INSERT INTO memory_fts(content, memory_id, assistant_id)
        VALUES (new.content, new.id, new.assistant_id);
    END
    """,
    """
    CREATE TRIGGER IF NOT EXISTS memory_fts_ad AFTER DELETE ON MemoryEntity BEGIN
        DELETE FROM memory_fts WHERE memory_id = old.id;
    END
    """,
    """
    CREATE TRIGGER IF NOT EXISTS memory_fts_au AFTER UPDATE ON MemoryEntity BEGIN
        DELETE FROM memory_fts WHERE memory_id = old.id;
        INSERT INTO memory_fts(content, memory_id, assistant_id)
        VALUES (new.content, new.id, new.assistant_id);
    END
    """,
).map { it.trimIndent() }

/**
 * Create the table and triggers, then rebuild the projection from the base table. Memory
 * tables are small (hundreds of rows), so a full rebuild per open is cheap and also repairs
 * any drift from rows written before the triggers existed (the backfill).
 */
internal fun setUpMemoryFts(db: SupportSQLiteDatabase) {
    MEMORY_FTS_SETUP_SQL.forEach(db::execSQL)
    db.execSQL("DELETE FROM memory_fts")
    db.execSQL(
        "INSERT INTO memory_fts(content, memory_id, assistant_id) " +
            "SELECT content, id, assistant_id FROM MemoryEntity"
    )
}

class MemoryFtsIndex(private val database: AppDatabase) {
    private val db get() = database.openHelper.writableDatabase

    /**
     * Memory ids in [assistantId]'s scope ranked by relevance to [query], best first.
     * Scope is exact: `__global__` and assistant-exclusive rows are never merged.
     * Returns null when FTS is unavailable or the query cannot be parsed, so the caller
     * falls back to its own scorer instead of injecting nothing.
     */
    suspend fun rankedIds(assistantId: String, query: String, limit: Int = 50): List<Int>? =
        withContext(Dispatchers.IO) {
            if (query.isBlank()) return@withContext null
            try {
                db.query(
                    """
                    SELECT memory_id FROM memory_fts
                    WHERE content MATCH jieba_query(?) AND assistant_id = ?
                    ORDER BY rank
                    LIMIT ?
                    """.trimIndent(),
                    arrayOf<Any>(query.take(500), assistantId, limit),
                ).use { cursor ->
                    buildList {
                        while (cursor.moveToNext()) {
                            cursor.getString(0)?.toIntOrNull()?.let(::add)
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "rankedIds: FTS unavailable, falling back to term overlap", e)
                null
            }
        }
}
