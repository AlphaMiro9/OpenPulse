package app.openpulse.domain.repository

import app.openpulse.domain.data.entities.NotificationEntity
import app.openpulse.domain.data.model.cookie.CookieItem
import app.openpulse.domain.data.model.library.LibraryOverview
import app.openpulse.domain.data.type.RecentlyType
import app.openpulse.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow

interface CommonRepository {
    fun init(cookiePath: String, dataStoreManager: DataStoreManager, isDevBuild: Boolean = false)

    /** The configured AI provider's model IDs, from its `GET /models`. Fails when it has none to list. */
    suspend fun getAiModels(): Result<List<String>>

    // Database
    fun closeDatabase()

    fun getDatabasePath(): String?

    suspend fun databaseDaoCheckpoint()

    // Recently data
    fun getAllRecentData(): Flow<List<RecentlyType>>

    /** Counts and newest artwork for the Your library cards; re-emits whenever any of them changes. */
    fun getLibraryOverview(): Flow<LibraryOverview>

    // Notifications
    suspend fun insertNotification(notificationEntity: NotificationEntity)

    suspend fun getAllNotifications(): Flow<List<NotificationEntity>?>

    suspend fun isNotificationExists(link: String): Boolean

    suspend fun deleteNotification(id: Long)

    suspend fun writeTextToFile(text: String, filePath: String): Boolean

    suspend fun getCookiesFromInternalDatabase(url: String, packageName: String): CookieItem
}