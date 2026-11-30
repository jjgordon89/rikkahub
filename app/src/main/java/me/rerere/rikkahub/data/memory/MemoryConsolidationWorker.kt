package me.rerere.rikkahub.data.memory

import android.content.Context
import android.os.PowerManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import me.rerere.rikkahub.data.safety.EmergencyStopGate
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit
import kotlin.uuid.Uuid

/**
 * R9 — runs [MemoryConsolidator]. Scheduled only while some assistant has automatic memory
 * on, and cancels itself when none does, so there is no wake-up for users who never opt in.
 *
 * Periodic runs need the device charging, on an unmetered network, battery not low, not in
 * battery saver, and the app not on screen. "Run now" from the memory page skips the
 * charging / Wi-Fi / visibility rules but still respects emergency stop and the budget.
 */
class MemoryConsolidationWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val consolidator: MemoryConsolidator by inject()

    override suspend fun doWork(): Result {
        if (EmergencyStopGate.isStopped()) return Result.success()
        val manual = inputData.getBoolean(KEY_MANUAL, false)
        if (consolidator.optedIn().isEmpty()) {
            cancelPeriodic(applicationContext)
            return Result.success()
        }
        if (!manual) {
            val power = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (power?.isPowerSaveMode == true) return Result.success()
            val visible = withContext(Dispatchers.Main) {
                ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            }
            // Don't compete with the user's own chat for the network and the model.
            if (visible) return Result.retry()
        }
        val only = inputData.getString(KEY_ASSISTANT)?.let { runCatching { Uuid.parse(it) }.getOrNull() }
        consolidator.run(only)
        return Result.success()
    }

    companion object {
        private const val PERIODIC_NAME = "memory_consolidation"
        private const val NOW_NAME = "memory_consolidation_now"
        private const val KEY_MANUAL = "manual"
        private const val KEY_ASSISTANT = "assistant"
        private const val INTERVAL_HOURS = 6L

        /** Idempotent. Call when an assistant turns automatic memory on, and at app start. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<MemoryConsolidationWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiresCharging(true)
                        .setRequiredNetworkType(NetworkType.UNMETERED)
                        .setRequiresBatteryNotLow(true)
                        .build()
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun cancelPeriodic(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_NAME)
        }

        fun runNow(context: Context, assistantId: Uuid) {
            val request = OneTimeWorkRequestBuilder<MemoryConsolidationWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf(KEY_MANUAL to true, KEY_ASSISTANT to assistantId.toString()))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(NOW_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
