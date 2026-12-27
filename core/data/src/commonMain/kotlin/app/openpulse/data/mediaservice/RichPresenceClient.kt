package app.openpulse.data.mediaservice

import app.openpulse.common.Hotfix
import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.repository.DiscordRepository
import com.my.kizzy.DiscordRPC
import app.openpulse.discord.DiscordRpc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * The Rich Presence connection a playback handler holds. A Full build talks to Discord through
 * [DiscordRpc] with an OAuth token; a FOSS build keeps kizzy's [DiscordRPC] and the user's token.
 */
internal interface RichPresenceClient {
    suspend fun updateSong(
        progressMs: Long,
        durationMs: Long,
        speed: Float,
        song: SongEntity,
        watching: Boolean,
    ): Result<Unit>

    fun isRpcRunning(): Boolean

    fun closeRPC()
}

/** Null when there is no token to connect with. */
internal suspend fun createRichPresenceClient(discordRepository: DiscordRepository): RichPresenceClient? {
    // Switched off by a hotfix (docs/hotfix.json), e.g. while Discord rejects our presence.
    if (Hotfix.isDisabled("discord")) return null
    if (discordRepository.isOAuth) {
        return MultiAccountPresence(discordRepository)
    }
    val token = discordRepository.accessToken() ?: return null
    val rpc = DiscordRPC(token)
    return object : RichPresenceClient {
        override suspend fun updateSong(
            progressMs: Long,
            durationMs: Long,
            speed: Float,
            song: SongEntity,
            watching: Boolean,
        ) = rpc.updateSong(progressMs, durationMs, speed, song, watching)

        override fun isRpcRunning() = rpc.isRpcRunning()

        override fun closeRPC() = rpc.closeRPC()
    }
}

/**
 * The presence on every Discord account logged in: one gateway connection per account, all sent the
 * same song. Accounts added or removed while music plays are picked up at once, with the song resent
 * at its current position.
 */
private class MultiAccountPresence(
    private val discordRepository: DiscordRepository,
) : RichPresenceClient {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val connections = mutableMapOf<String, DiscordRpc>()

    // The last song sent, with when it was sent, so a newly added account gets it at the right position.
    private var last: LastSong? = null

    private class LastSong(
        val progressMs: Long,
        val durationMs: Long,
        val speed: Float,
        val song: SongEntity,
        val watching: Boolean,
        val sentAtMs: Long,
    )

    init {
        scope.launch {
            discordRepository.accounts
                .map { accounts -> accounts.map { it.id }.toSet() }
                .distinctUntilChanged()
                .collect { ids ->
                    val added = mutex.withLock { sync(ids) }
                    val song = last ?: return@collect
                    if (added.isEmpty()) return@collect
                    val elapsed = ((nowMs() - song.sentAtMs) * song.speed).toLong()
                    added.forEach { rpc ->
                        rpc.updateSong(song.progressMs + elapsed, song.durationMs, song.speed, song.song, song.watching)
                    }
                }
        }
    }

    /** Opens a connection for each new account and closes those of removed ones; returns the new ones. */
    private fun sync(ids: Set<String>): List<DiscordRpc> {
        (connections.keys - ids).forEach { id -> connections.remove(id)?.closeRPC() }
        return (ids - connections.keys).map { id ->
            DiscordRpc { forceRefresh -> discordRepository.accessToken(id, forceRefresh) }.also { connections[id] = it }
        }
    }

    override suspend fun updateSong(
        progressMs: Long,
        durationMs: Long,
        speed: Float,
        song: SongEntity,
        watching: Boolean,
    ): Result<Unit> {
        last = LastSong(progressMs, durationMs, speed, song, watching, nowMs())
        val targets =
            mutex.withLock {
                sync(discordRepository.accounts.first().map { it.id }.toSet())
                connections.values.toList()
            }
        val results =
            coroutineScope {
                targets.map { rpc -> async { rpc.updateSong(progressMs, durationMs, speed, song, watching) } }.awaitAll()
            }
        // One account failing must not count as the presence failing everywhere.
        return results.firstOrNull { it.isSuccess } ?: results.firstOrNull() ?: Result.success(Unit)
    }

    override fun isRpcRunning() = connections.values.any { it.isRpcRunning() }

    override fun closeRPC() {
        scope.cancel()
        connections.values.forEach { it.closeRPC() }
        connections.clear()
        last = null
    }

    @OptIn(ExperimentalTime::class)
    private fun nowMs() = Clock.System.now().toEpochMilliseconds()
}
