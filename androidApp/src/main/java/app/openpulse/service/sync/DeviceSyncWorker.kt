package app.openpulse.service.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.openpulse.domain.repository.DeviceSyncRepository
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** One round; a device that is away is simply tried again on the next run. */
class DeviceSyncWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params),
    KoinComponent {
    private val repository: DeviceSyncRepository by inject()

    override suspend fun doWork(): Result {
        repository.syncNow(asked = false)
        return Result.success()
    }
}
