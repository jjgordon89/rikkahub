package me.rerere.rikkahub.data.memory

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import kotlinx.coroutines.flow.first
import me.rerere.ai.core.MessageRole
import me.rerere.ai.provider.ProviderManager
import me.rerere.ai.provider.TextGenerationParams
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.tools.HeadlessConversations
import me.rerere.rikkahub.data.ai.tools.MemoryContentGuard
import me.rerere.rikkahub.data.datastore.SettingsStore
import me.rerere.rikkahub.data.datastore.findProvider
import me.rerere.rikkahub.data.db.dao.MemoryConsolidationDAO
import me.rerere.rikkahub.data.db.entity.MemoryConsolidationEntity
import me.rerere.rikkahub.data.model.Assistant
import me.rerere.rikkahub.data.repository.ConversationRepository
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.service.resolveCompressionModel
import kotlin.uuid.Uuid

private const val TAG = "MemoryConsolidator"

/** One assistant's result, also persisted for the memory page. */
data class MemoryRunReport(
    val scope: String,
    val finishedAt: Long,
    val added: Int = 0,
    val updated: Int = 0,
    val deleted: Int = 0,
    val rejected: Int = 0,
    val conversations: Int = 0,
    val error: String? = null,
)

/** SharedPreferences for the budget counter and per-scope last-run status. */
class MemoryConsolidationPrefs(context: Context) : BudgetStore {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("memory_consolidation", Context.MODE_PRIVATE)

    override fun get(key: String): Long = prefs.getLong(key, 0L)
    override fun put(key: String, value: Long) = prefs.edit().putLong(key, value).apply()

    fun saveReport(report: MemoryRunReport) {
        prefs.edit().putString(
            "report_${report.scope}",
            listOf(
                report.finishedAt, report.added, report.updated, report.deleted,
                report.rejected, report.conversations, report.error.orEmpty().replace('|', ' '),
            ).joinToString("|"),
        ).apply()
    }

    fun lastReport(scope: String): MemoryRunReport? {
        val raw = prefs.getString("report_$scope", null) ?: return null
        val p = raw.split('|', limit = 7)
        if (p.size < 7) return null
        return MemoryRunReport(
            scope = scope,
            finishedAt = p[0].toLongOrNull() ?: return null,
            added = p[1].toIntOrNull() ?: 0,
            updated = p[2].toIntOrNull() ?: 0,
            deleted = p[3].toIntOrNull() ?: 0,
            rejected = p[4].toIntOrNull() ?: 0,
            conversations = p[5].toIntOrNull() ?: 0,
            error = p[6].ifBlank { null },
        )
    }
}

class MemoryConsolidator(
    private val settingsStore: SettingsStore,
    private val conversationRepo: ConversationRepository,
    private val memoryRepository: MemoryRepository,
    private val progress: MemoryConsolidationDAO,
    private val providerManager: ProviderManager,
    private val prefs: MemoryConsolidationPrefs,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val budget = MemoryBudget(prefs, clock)

    /** Assistants that opted in. Automatic memory needs memory itself to be on. */
    suspend fun optedIn(): List<Assistant> =
        settingsStore.settingsFlow.first().assistants.filter { it.enableMemory && it.autoMemory }

    suspend fun run(onlyAssistant: Uuid? = null): List<MemoryRunReport> {
        val reports = mutableListOf<MemoryRunReport>()
        for (assistant in optedIn().filter { onlyAssistant == null || it.id == onlyAssistant }) {
            val scope = if (assistant.useGlobalMemory) MemoryRepository.GLOBAL_MEMORY_ID else assistant.id.toString()
            val report = runCatching { runOne(assistant, scope) }
                .getOrElse { MemoryRunReport(scope, clock(), error = it.message ?: it::class.simpleName) }
            prefs.saveReport(report)
            reports += report
            if (report.error == ERROR_BUDGET) break
        }
        return reports
    }

    private suspend fun runOne(assistant: Assistant, scope: String): MemoryRunReport {
        if (!budget.canSpend()) return MemoryRunReport(scope, clock(), error = ERROR_BUDGET)
        val now = clock()

        val pending = conversationRepo
            .getRecentConversations(assistant.id, MemoryConsolidation.MAX_SCANNED_CONVERSATIONS)
            .filterNot { it.title.startsWith("[Sub-agent]") || HeadlessConversations.isHeadless(it.id) }
            .mapNotNull { conversation ->
                val since = progress.get(conversation.id.toString())?.consolidatedUntil ?: 0L
                val messages = MemoryConsolidation.pendingMessages(conversation.currentMessages, since, now)
                if (messages.isEmpty()) null
                else MemoryConsolidation.PendingConversation(conversation.id.toString(), conversation.title, messages)
            }
        if (pending.isEmpty()) return MemoryRunReport(scope, now)

        val transcript = MemoryConsolidation.buildTranscript(pending)
        if (transcript.includedUntil.isEmpty()) return MemoryRunReport(scope, now)

        val settings = settingsStore.settingsFlow.first()
        val model = resolveCompressionModel(settings) ?: return MemoryRunReport(scope, now, error = "no usable model")
        val provider = model.findProvider(settings.providers) ?: return MemoryRunReport(scope, now, error = "no provider")
        val existing = memoryRepository.getMemoriesOfAssistant(scope)
        val system = MemoryConsolidation.systemPrompt(existing)

        val result = providerManager.getProviderByType(provider).generateText(
            providerSetting = provider,
            messages = listOf(
                UIMessage(role = MessageRole.SYSTEM, parts = listOf(UIMessagePart.Text(system))),
                UIMessage.user(transcript.text),
            ),
            params = TextGenerationParams(model = model, maxTokens = 1_500),
        )
        val reply = result.message.parts.filterIsInstance<UIMessagePart.Text>().joinToString("\n") { it.text }
        budget.record(
            result.usage?.totalTokens?.toLong()?.takeIf { it > 0 }
                ?: ((system.length + transcript.text.length + reply.length) / 3L),
        )

        val edits = MemoryConsolidation.parseEdits(reply)
            ?: return MemoryRunReport(scope, now, error = "reply was not valid JSON; will retry next run")
        val validated = MemoryConsolidation.validate(edits, existing) { MemoryContentGuard.rejectionReason(it) }

        var deleted = 0
        var updated = 0
        var added = 0
        validated.edits.delete.forEach { id -> if (runCatching { memoryRepository.deleteMemory(id) }.isSuccess) deleted++ }
        validated.edits.update.forEach { edit ->
            if (runCatching { memoryRepository.updateContent(edit.id, edit.content) }.isSuccess) updated++
        }
        validated.edits.add.forEach { text -> if (runCatching { memoryRepository.addMemory(scope, text) }.isSuccess) added++ }

        // Advance only after the edits are applied, so a crash above re-reads the same turns.
        transcript.includedUntil.forEach { (conversationId, until) ->
            progress.upsert(MemoryConsolidationEntity(conversationId, until, now))
        }
        Log.i(TAG, "scope=$scope conversations=${transcript.includedUntil.size} +$added ~$updated -$deleted rejected=${validated.rejected}")
        return MemoryRunReport(
            scope = scope,
            finishedAt = now,
            added = added,
            updated = updated,
            deleted = deleted,
            rejected = validated.rejected,
            conversations = transcript.includedUntil.size,
        )
    }

    fun budgetUsed(): Long = budget.used()
    val budgetLimit: Long get() = budget.monthlyLimit

    companion object {
        const val ERROR_BUDGET = "monthly token budget reached"
    }
}
