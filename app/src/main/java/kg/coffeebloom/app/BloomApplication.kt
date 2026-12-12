package kg.coffeebloom.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import android.content.Context
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import kg.coffeebloom.app.worker.BloomMorningWorker
import kg.coffeebloom.app.worker.BloomReadyWorker
import kg.coffeebloom.app.worker.BloomSyncWorker
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class BloomApplication : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(object : WorkerFactory() {
            override fun createWorker(context: Context, className: String, params: WorkerParameters): ListenableWorker? {
                // Existing WorkManager requests persist the former fully qualified name.
                val name = when (className) {
                    "kg.coffeebloom.app.BloomSyncWorker" -> BloomSyncWorker::class.java.name
                    "kg.coffeebloom.app.BloomMorningWorker" -> BloomMorningWorker::class.java.name
                    "kg.coffeebloom.app.BloomReadyWorker" -> BloomReadyWorker::class.java.name
                    else -> className
                }
                return workerFactory.createWorker(context, name, params)
            }
        }).build()
}
