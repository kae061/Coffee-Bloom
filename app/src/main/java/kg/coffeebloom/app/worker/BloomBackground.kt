package kg.coffeebloom.app.worker

import kg.coffeebloom.app.*
import kg.coffeebloom.app.R
import kg.coffeebloom.app.data.BloomPreferences
import kg.coffeebloom.app.data.BloomSettings
import kg.coffeebloom.app.data.BloomRepository
import androidx.hilt.work.HiltWorker
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.flow.first

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.work.*
import java.time.Duration
import java.time.Instant
import java.util.concurrent.TimeUnit

internal object BloomBackground {
    fun configure(context: Context, settings: BloomSettings) {
        val work = WorkManager.getInstance(context)
        if (settings.backgroundSync) {
            work.enqueueUniquePeriodicWork("bloom-catalog", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BloomSyncWorker>(6, TimeUnit.HOURS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS).build())
        } else work.cancelUniqueWork("bloom-catalog")
        if (settings.morningReminder) {
            val now = Instant.now().atZone(shopZone)
            var next = now.toLocalDate().atTime(9, 0).atZone(shopZone)
            if (!next.isAfter(now)) next = next.plusDays(1)
            work.enqueueUniquePeriodicWork("bloom-morning", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BloomMorningWorker>(24, TimeUnit.HOURS)
                    .setInitialDelay(Duration.between(now, next)).build())
        } else work.cancelUniqueWork("bloom-morning")
        if (!settings.orderReminders) work.cancelAllWorkByTag("bloom-order")
    }

    fun scheduleOrder(context: Context, order: Order) {
        WorkManager.getInstance(context).enqueueUniqueWork("bloom-ready-${order.id}", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<BloomReadyWorker>().addTag("bloom-order")
                .setInputData(workDataOf("order_id" to order.id))
                .setInitialDelay((order.readyAt - System.currentTimeMillis()).coerceAtLeast(0), TimeUnit.MILLISECONDS).build())
    }

    fun notify(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        manager.createNotificationChannel(NotificationChannel("bloom-reminders", "Кофе и заказы", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = PendingIntent.getActivity(context, id, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        manager.notify(id, Notification.Builder(context, "bloom-reminders").setSmallIcon(R.drawable.bloom_icon)
            .setContentTitle(title).setContentText(body).setContentIntent(intent).setAutoCancel(true).build())
    }
}

@HiltWorker
internal class BloomSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val preferences: BloomPreferences,
    private val repository: BloomRepository
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!preferences.settings.first().backgroundSync) return Result.success()
        return try {
            repository.initialize()
            repository.syncCatalog()
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
    }
}

@HiltWorker
internal class BloomMorningWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val preferences: BloomPreferences
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (preferences.settings.first().morningReminder) {
            val hour = Instant.now().atZone(shopZone).hour
            if (hour in 8..11) BloomBackground.notify(applicationContext, 1001, "Время для маленькой паузы", "Ваш любимый кофе ждёт в Coffee Bloom.")
        }
        return Result.success()
    }
}

@HiltWorker
internal class BloomReadyWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val preferences: BloomPreferences,
    private val repository: BloomRepository
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        if (!preferences.settings.first().orderReminders) return Result.success()
        val id = inputData.getString("order_id") ?: return Result.failure()
        return try {
            val data = repository.initialize()
            val order = data.customer?.orders?.firstOrNull { it.id == id }
            if (order != null && !order.completed && order.isReady(System.currentTimeMillis())) {
                BloomBackground.notify(applicationContext, id.hashCode(), "Время вашего заказа", "Демо-заказ #${order.number}: время получения наступило.")
            }
            Result.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
        catch (_: Exception) { if (runAttemptCount < 3) Result.retry() else Result.failure() }
    }
}
