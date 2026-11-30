package me.rerere.rikkahub.data.repository

import me.rerere.rikkahub.data.model.AssistantMemory

/**
 * Top-K memory selection under a character budget. Ranking is term overlap with the
 * current user text, not a full-table injection. FTS5 can replace the scorer later
 * without changing this call site.
 */
object MemoryRetriever {
    const val DEFAULT_BUDGET_CHARS = 6_000
    const val DEFAULT_TOP_K = 12

    /**
     * @param ftsRanking memory ids from [me.rerere.rikkahub.data.db.fts.MemoryFtsIndex], best
     *   first, or null when FTS is unavailable. FTS hits come first; the term-overlap scorer
     *   orders the rest, so FTS can only reorder, never drop a row the scorer would keep.
     */
    fun select(
        memories: List<AssistantMemory>,
        query: String,
        budgetChars: Int = DEFAULT_BUDGET_CHARS,
        topK: Int = DEFAULT_TOP_K,
        ftsRanking: List<Int>? = null,
    ): List<AssistantMemory> {
        if (memories.isEmpty() || budgetChars <= 0) return emptyList()
        val terms = query.lowercase().split(Regex("\\W+")).filter { it.length >= 3 }.toSet()
        val ftsPosition = ftsRanking.orEmpty().withIndex().associate { (index, id) -> id to index }
        val ranked = memories.map { memory ->
            val text = memory.content.lowercase()
            val score = if (terms.isEmpty()) 0 else terms.count { it in text }
            memory to score
        }.sortedWith(
            compareBy<Pair<AssistantMemory, Int>> { ftsPosition[it.first.id] ?: Int.MAX_VALUE }
                .thenByDescending { it.second }
        )
        val picked = ArrayList<AssistantMemory>()
        var used = 0
        for ((memory, _) in ranked) {
            if (picked.size >= topK) break
            val next = memory.content.length + 1
            if (used + next > budgetChars) continue
            picked += memory
            used += next
        }
        return picked
    }
}
