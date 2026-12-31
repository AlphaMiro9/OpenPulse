package app.openpulse.service.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import app.openpulse.domain.repository.DeviceSyncRepository
import app.openpulse.logger.Logger
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

/**
 * Runs a sync round in the background while other devices are paired.
 * Fifteen minutes is the shortest interval WorkManager allows; opening the app and "Sync now" fill in
 * between. Also tells the connection when the network changes, which Android says to apps only.
 */
class DeviceSyncScheduler(
    private val context: Context,
    private val repository: DeviceSyncRepository,
) {
    /** Mobile data and other paid networks are left alone unless the user allows them. */
    fun watchNetwork() {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return
        manager.registerDefaultNetworkCallback(
            object : ConnectivityManager.NetworkCallback() {
                private var last: Pair<Network, Boolean>? = null

                override fun onCapabilitiesChanged(
                    network: Network,
                    capabilities: NetworkCapabilities,
                ) {
                    val metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    // Reported again with every change in signal strength.
                    if (last == network to metered) return
                    last = network to metered
                    repository.network(metered)
                }
            },
        )
    }

    /** Call from a scope that lives as long as the application. */
    suspend fun observeAndSchedule() {
        var wasPaired = false
        repository.state
            .map { it.paired }
            .distinctUntilChanged()
            .collect { paired ->
                val workManager = WorkManager.getInstance(context)
                if (paired) {
                    val request =
                        PeriodicWorkRequestBuilder<DeviceSyncWorker>(15, TimeUnit.MINUTES)
                            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                            .build()
                    // KEEP: a launch must not restart the period, or cancel the job that woke the process.
                    workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
                    Logger.i(TAG, "background sync scheduled")
                } else if (wasPaired) {
                    // Only a real unpairing cancels it. The first value is "not paired" until the
                    // pairing file has been read, and acting on it would cancel a job that is running.
                    workManager.cancelUniqueWork(WORK_NAME)
                    Logger.i(TAG, "background sync cancelled")
                }
                wasPaired = paired
            }
    }

    private companion object {
        const val TAG = "DeviceSync"
        const val WORK_NAME = "DeviceSyncWorker"
    }
}
