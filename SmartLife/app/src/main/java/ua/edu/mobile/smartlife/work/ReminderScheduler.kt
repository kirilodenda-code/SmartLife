package ua.edu.mobile.smartlife.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Calendar
import java.util.concurrent.TimeUnit

/** Стан періодичної задачі для відображення в UI. */
data class ReminderStatus(
    val state: WorkInfo.State?,        // ENQUEUED, RUNNING, CANCELLED, ...
    val nextRunAt: Long?               // коли WorkManager планує наступний запуск
)

/** Планування та скасування фонових нагадувань через WorkManager. */
class ReminderScheduler(context: Context) {

    private val workManager = WorkManager.getInstance(context)

    /**
     * Періодична задача. Мінімальний інтервал, дозволений Android, — 15 хвилин.
     * enqueueUniquePeriodicWork гарантує, що задача з таким ім'ям існує лише в одному екземплярі.
     */
    fun schedule(intervalMinutes: Long) {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true) // не турбуємо, коли батарея майже розряджена
            .build()
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(intervalMinutes, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .addTag(ReminderWorker.TAG)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE, // якщо вже є — оновити параметри
            request
        )
    }

    /** Повторне нагадування через [delayMinutes] хвилин (для кнопки «Нагадати пізніше»). */
    fun remindLater(delayMinutes: Long = 10) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMinutes, TimeUnit.MINUTES)
            .addTag(ReminderWorker.TAG)
            .build()
        workManager.enqueueUniqueWork(
            SNOOZE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Щоденна задача підсумку дня о 21:00 з початковою затримкою setInitialDelay. */
    fun scheduleDailySummary(hour: Int = DAILY_SUMMARY_HOUR, minute: Int = 0) {
        val initialDelayMillis = calculateInitialDelayMillis(hour, minute)
        val request = PeriodicWorkRequestBuilder<DailySummaryWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMillis, TimeUnit.MILLISECONDS)
            .addTag(DailySummaryWorker.TAG)
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_DAILY_SUMMARY_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel() {
        workManager.cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    /** Одноразовий запуск тієї ж задачі — зручно для перевірки, не чекаючи 15 хвилин. */
    fun runOnceNow() {
        workManager.enqueue(OneTimeWorkRequestBuilder<ReminderWorker>().build())
    }

    /** Одноразовий запуск підсумку дня для швидкої перевірки на емуляторі. */
    fun runDailySummaryNow() {
        workManager.enqueue(OneTimeWorkRequestBuilder<DailySummaryWorker>().build())
    }

    /** Стан задачі як Flow: UI оновлюється сам, коли WorkManager змінює стан. */
    fun observeStatus(): Flow<ReminderStatus> =
        workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME).map { infos ->
            val info = infos.firstOrNull()
            ReminderStatus(
                state = info?.state,
                nextRunAt = info?.nextScheduleTimeMillis?.takeIf { it != Long.MAX_VALUE }
            )
        }

    companion object {
        const val UNIQUE_WORK_NAME = "water_reminder"
        const val SNOOZE_WORK_NAME = "water_reminder_snooze"
        const val UNIQUE_DAILY_SUMMARY_WORK = "daily_summary"
        const val DAILY_SUMMARY_HOUR = 21

        /** Обчислює затримку (мс) до найближчого настання години [hour]:[minute]. */
        fun calculateInitialDelayMillis(
            hour: Int,
            minute: Int,
            nowMillis: Long = System.currentTimeMillis()
        ): Long {
            val target = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            return target.timeInMillis - nowMillis
        }
    }
}
