package ua.edu.mobile.smartlife.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.flow.first
import ua.edu.mobile.smartlife.SmartLifeApplication
import ua.edu.mobile.smartlife.data.model.toDailySummary

/**
 * Щоденна фонова задача, яка о 21:00 показує сповіщення з підсумком дня (вода, пульс, сон).
 */
class DailySummaryWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val container = (applicationContext as SmartLifeApplication).container
        return try {
            val records = container.recordRepository.observeRecords().first()
            val summary = records.toDailySummary()

            Log.d(
                TAG,
                "Підсумок дня: вода=${summary.waterLiters} л, пульс=${summary.lastPulse}, сон=${summary.lastSleep}"
            )
            container.notificationHelper.showDailySummary(
                waterLiters = summary.waterLiters,
                lastPulse = summary.lastPulse,
                lastSleep = summary.lastSleep
            )
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Помилка задачі підсумку дня", e)
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val TAG = "DailySummaryWorker"
    }
}
