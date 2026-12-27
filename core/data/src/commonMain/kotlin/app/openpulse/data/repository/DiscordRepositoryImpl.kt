package app.openpulse.data.repository

import app.openpulse.domain.data.model.discord.DiscordSession
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.repository.DiscordAccount
import app.openpulse.domain.repository.DiscordLoginResult
import app.openpulse.domain.repository.DiscordRepository
import app.openpulse.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import app.openpulse.discord.DiscordAuthException
import app.openpulse.discord.DiscordLoginRequest
import app.openpulse.discord.DiscordOAuth
import app.openpulse.discord.DiscordTokens
import app.openpulse.discord.DiscordWrapped
import app.openpulse.discord.isDiscordOAuthAvailable
import kotlin.concurrent.Volatile
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

/**
 * Which Discord login a build uses is decided by whether it carries a Discord application id
 * ([isDiscordOAuthAvailable]), which only Full builds do. Startup sets it before Koin creates this.
 */
internal class DiscordRepositoryImpl(
    private val dataStoreManager: DataStoreManager,
) : DiscordRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // One refresh at a time: two callers refreshing together would each spend the same refresh token.
    private val refreshMutex = Mutex()

    // The attempt waiting for Discord's redirect. Memory only: a login the process did not survive
    // simply fails, and the user taps the button again.
    @Volatile private var pendingLogin: DiscordLoginRequest? = null

    override val isOAuth: Boolean = isDiscordOAuthAvailable()

    init {
        if (isOAuth) {
            // The token kizzy's WebView login stored is a full-account token this build no longer uses.
            scope.launch {
                if (dataStoreManager.discordToken.first().isNotEmpty()) {
                    dataStoreManager.setDiscordToken("")
                }
            }
        }
    }

    override val loggedIn: Flow<Boolean> =
        if (isOAuth) {
            dataStoreManager.discordSessions.map { it.isNotEmpty() }
        } else {
            dataStoreManager.discordToken.map { it.isNotBlank() }
        }

    private val _loginResults = MutableSharedFlow<DiscordLoginResult>(extraBufferCapacity = 1)
    override val loginResults: Flow<DiscordLoginResult> = _loginResults.asSharedFlow()

    override val accounts: Flow<List<DiscordAccount>> =
        if (isOAuth) {
            dataStoreManager.discordSessions.map { sessions -> sessions.map { DiscordAccount(it.accountId, it.name) } }
        } else {
            flowOf(emptyList())
        }

    override fun startLogin(): String? {
        if (!isOAuth) return null
        return DiscordOAuth.newLogin().also { pendingLogin = it }.authorizeUrl
    }

    override suspend fun completeLogin(callbackUrl: String): Boolean {
        val request = pendingLogin
        if (request == null) {
            Logger.w("Auth", "Discord: callback without a login in progress")
            return false
        }
        return try {
            val tokens = DiscordOAuth.completeLogin(callbackUrl, request)
            val user = DiscordOAuth.fetchUser(tokens.accessToken)
            val result =
                refreshMutex.withLock {
                    val session = tokens.toSession(userId = user?.id.orEmpty(), name = user?.name.orEmpty())
                    val before = dataStoreManager.discordSessions.first()
                    val others = before.filterNot { it.accountId == session.accountId }
                    dataStoreManager.setDiscordSessions(others + session)
                    DiscordLoginResult(DiscordAccount(session.accountId, session.name), alreadyAdded = others.size != before.size)
                }
            _loginResults.tryEmit(result)
            pendingLogin = null
            Logger.i("Auth", "Discord: logged in through OAuth")
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("Auth", "Discord: login failed: ${e.message}")
            false
        }
    }

    override suspend fun accessToken(forceRefresh: Boolean): String? {
        if (!isOAuth) return dataStoreManager.discordToken.first().ifBlank { null }
        val first = dataStoreManager.discordSessions.first().firstOrNull() ?: return null
        return accessToken(first.accountId, forceRefresh)
    }

    @OptIn(ExperimentalTime::class)
    override suspend fun accessToken(
        accountId: String,
        forceRefresh: Boolean,
    ): String? {
        if (!isOAuth) return dataStoreManager.discordToken.first().ifBlank { null }
        return refreshMutex.withLock {
            val session = dataStoreManager.discordSessions.first().firstOrNull { it.accountId == accountId } ?: return@withLock null
            val now = Clock.System.now().toEpochMilliseconds()
            if (!forceRefresh && session.expiresAtMs - now > REFRESH_MARGIN.inWholeMilliseconds) {
                return@withLock session.accessToken
            }
            try {
                val renewed = DiscordOAuth.refresh(session.refreshToken).toSession(session.userId, session.name)
                replaceSession(accountId) { renewed }
                renewed.accessToken
            } catch (e: CancellationException) {
                throw e
            } catch (e: DiscordAuthException) {
                if (e.invalidGrant) {
                    // The user removed OpenPulse from this Discord account, or the refresh token expired.
                    Logger.w("Auth", "Discord: refresh token rejected, logging this account out")
                    replaceSession(accountId) { null }
                    null
                } else {
                    Logger.w("Auth", "Discord: refreshing the token failed: ${e.message}")
                    session.accessToken.takeIf { session.expiresAtMs > now }
                }
            } catch (e: Exception) {
                Logger.w("Auth", "Discord: refreshing the token failed: ${e.message}")
                session.accessToken.takeIf { session.expiresAtMs > now }
            }
        }
    }

    override suspend fun sendWrapped(png: ByteArray): Boolean {
        if (!isOAuth) return false
        return dataStoreManager.discordSessions
            .first()
            .mapNotNull { accessToken(it.accountId, forceRefresh = false) }
            .count { DiscordWrapped.send(it, png) } > 0
    }

    override suspend fun removeAccount(accountId: String) {
        refreshMutex.withLock { replaceSession(accountId) { null } }
    }

    override suspend fun logout() {
        pendingLogin = null
        if (isOAuth) {
            refreshMutex.withLock { dataStoreManager.setDiscordSessions(emptyList()) }
        } else {
            dataStoreManager.setDiscordToken("")
        }
    }

    /** Replaces (or, given null, drops) one account's session. Called with [refreshMutex] held. */
    private suspend fun replaceSession(
        accountId: String,
        change: (DiscordSession) -> DiscordSession?,
    ) {
        val sessions = dataStoreManager.discordSessions.first()
        dataStoreManager.setDiscordSessions(sessions.mapNotNull { if (it.accountId == accountId) change(it) else it })
    }

    @OptIn(ExperimentalTime::class)
    private fun DiscordTokens.toSession(
        userId: String,
        name: String,
    ) = DiscordSession(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAtMs = Clock.System.now().toEpochMilliseconds() + expiresInSeconds * 1000,
        userId = userId,
        name = name,
    )

    private companion object {
        val REFRESH_MARGIN = 10.minutes
    }
}
