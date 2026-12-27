package app.openpulse.compat

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters

private const val OLD_PACKAGE = "com.maxrave.simpmusic."

/** WorkManager stores jobs by class name; a job queued up to 1.0.31 still asks for the old package. */
class OldWorkerNames : WorkerFactory() {
    override fun createWorker(
        appContext: Context,
        workerClassName: String,
        workerParameters: WorkerParameters,
    ): ListenableWorker? {
        // Null hands every other name to WorkManager's own factory.
        if (!workerClassName.startsWith(OLD_PACKAGE)) return null
        return runCatching {
            Class
                .forName("app.openpulse." + workerClassName.removePrefix(OLD_PACKAGE))
                .asSubclass(ListenableWorker::class.java)
                .getDeclaredConstructor(Context::class.java, WorkerParameters::class.java)
                .newInstance(appContext, workerParameters)
        }.getOrNull()
    }
}
