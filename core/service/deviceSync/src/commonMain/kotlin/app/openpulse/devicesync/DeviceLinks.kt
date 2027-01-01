package app.openpulse.devicesync

import app.openpulse.domain.data.model.devicesync.ClocksApartException
import app.openpulse.domain.data.model.devicesync.DeviceConnections
import app.openpulse.domain.data.model.devicesync.LinkHost
import app.openpulse.domain.data.model.devicesync.LinkState
import app.openpulse.domain.data.model.devicesync.LinkTrouble
import app.openpulse.domain.data.model.devicesync.LinkedDevice
import app.openpulse.domain.data.model.devicesync.Pipe
import app.openpulse.logger.Logger
import computer.iroh.Connection
import computer.iroh.Endpoint
import computer.iroh.EndpointOptions
import computer.iroh.KeyExchange
import computer.iroh.RelayMode
import computer.iroh.presetMinimal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.security.SecureRandom

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TAG = "DeviceLinks"

/** Goes up when the conversation changes so that older apps would no longer understand it. */
private val PROTOCOL = "openpulse/sync/1".encodeToByteArray()

/** How long a QR code works. */
private val INVITE = 5.minutes

/** How long finding the other device may take. */
private val FIND = 15.seconds

/** After a change, wait whether another one follows. */
private val CALM = 3.seconds

/** Without a change too: the other device may have come back meanwhile. */
private val AGAIN = 10.minutes
private const val NAME = 40

/**
 * The connections between one person's devices, over iroh, after SwissEcho's sync. A relay helps them
 * find each other and passes on what it cannot read. The key exchange is X25519MLKEM768 only, so
 * recorded traffic stays closed to a later quantum computer. Nothing is on the network until a device
 * is paired or being paired.
 */
class DeviceLinks(
    /** Holds this device's private key: never in a backup, or a second device could pose as this one. */
    private val file: File,
    name: String,
    private val os: String,
    private val host: LinkHost,
    private val now: () -> Long = System::currentTimeMillis,
    /** Tests on one machine need no relay. */
    private val relays: Boolean = true,
) : DeviceConnections {
    private val name = clean(name)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Guards everything below; never held while waiting for the network.
    private val lock = Any()
    private var identity = load()
    private var endpoint: Endpoint? = null
    private var invite: Invite? = null
    private var busy = 0

    /** Calls of others being answered and goodbyes on their way; the line stays up until they are through. */
    private var calls = 0
    private var trouble: LinkTrouble? = null
    private var held = false
    private var due = 0L

    private val binding = Mutex()

    /** One call after the other, or both sides would ring each other several times over. */
    private val turn = Mutex()
    private val writing = Any()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private var inviting: Job? = null

    private val _state = MutableStateFlow(view())
    override val state: StateFlow<LinkState> = _state.asStateFlow()

    init {
        scope.launch { beat() }
    }

    // ===== For the app =====

    /** Makes a new QR code; it shows up in [state]. */
    override fun invite() {
        inviting?.cancel()
        inviting =
            scope.launch {
                val made =
                    work {
                        val endpoint = endpoint()
                        // Without the relay the code would work in the same network only.
                        if (!online(endpoint) && endpoint.addr().directAddresses().isEmpty()) throw Trouble(LinkTrouble.OFFLINE)
                        val secret = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
                        val link = PairLink(endpoint.id().toString(), endpoint.addr().places(), secret).write()
                        synchronized(lock) { invite = Invite(secret, link, clock() + INVITE.inWholeMilliseconds) }
                    }
                if (!made) return@launch
                delay(INVITE)
                synchronized(lock) { invite = null }
                tell()
                rest()
            }
    }

    override fun endInvite() {
        inviting?.cancel()
        synchronized(lock) { invite = null }
        tell()
        scope.launch { rest() }
    }

    /** Whether a scanned code is one of ours; the camera ignores every other. */
    override fun isInvite(text: String): Boolean = PairLink.read(text) != null

    /** Pairs with the device that shows [text] and runs the first round. Returns whether it worked. */
    override suspend fun join(text: String): Boolean =
        work {
            val link = PairLink.read(text) ?: throw Trouble(LinkTrouble.CODE)
            val endpoint = endpoint()
            if (link.id == endpoint.id().toString()) throw Trouble(LinkTrouble.CODE)
            online(endpoint)
            turn.withLock {
                try {
                    call(endpoint, link.id, link.places, link.secret)
                } catch (e: Trouble) {
                    throw if (e.kind == LinkTrouble.PARTED) Trouble(LinkTrouble.CODE) else e
                }
            }
        }

    /**
     * What was exchanged stays; the device is not let in again without a new code. It is told at once
     * if it can be reached, otherwise when it next calls.
     */
    override suspend fun part(id: String) {
        val peer = peer(id) ?: return
        synchronized(lock) { calls++ }
        scope.launch {
            try {
                guarded("saying goodbye") {
                    turn.withLock { call(endpoint(), id, peer.places, secret = null, leaving = true) }
                }
            } finally {
                synchronized(lock) { calls-- }
                rest()
            }
        }
        forget(id)
    }

    /** Something changed here and should reach the other devices. */
    override fun touch() {
        synchronized(lock) { due = minOf(due, clock() + CALM.inWholeMilliseconds) }
        wake.trySend(Unit)
    }

    /** At once, because the user asked, or because Android gave the app a moment in the background. */
    override suspend fun syncNow(asked: Boolean) = round(asked)

    /** The network changed. While [held], nothing goes out by itself: it would cost mobile data. */
    override fun network(held: Boolean) {
        val current =
            synchronized(lock) {
                this.held = held
                due = 0
                endpoint
            }
        scope.launch {
            // Android tells the app only, not the library.
            runCatching { current?.networkChange() }
            wake.trySend(Unit)
        }
    }

    override fun reach(anywhere: Boolean) {
        synchronized(lock) {
            if (identity.anywhere == anywhere) return
            identity = identity.copy(anywhere = anywhere)
            due = 0
        }
        store()
        tell()
        scope.launch {
            turn.withLock { leave() }
            wake.trySend(Unit)
        }
    }

    suspend fun close() {
        leave()
        scope.cancel()
    }

    // ===== State =====

    private class Invite(
        val secret: String,
        val link: String,
        val until: Long,
    )

    private class Trouble(
        val kind: LinkTrouble,
        cause: Throwable? = null,
    ) : IOException(kind.name, cause)

    @Serializable
    private data class Peer(
        val id: String,
        val name: String = "",
        val os: String = "",
        val places: List<String> = emptyList(),
        val syncedAt: Long? = null,
    ) {
        fun device() = LinkedDevice(id, name, os, syncedAt)
    }

    @Serializable
    private data class Identity(
        val key: List<Byte>,
        /** Stays the same, so the address the others remember still holds after a restart. */
        val port: Int = 0,
        val anywhere: Boolean = true,
        val peers: List<Peer> = emptyList(),
    )

    /** How a device introduces itself. */
    @Serializable
    private data class Hello(
        val name: String = "",
        val os: String = "",
        val places: List<String> = emptyList(),
        /** Only when pairing: the number from the QR code. */
        val secret: String? = null,
        /** The caller is not paired here, or its code does not work. */
        val refused: Boolean = false,
        /** The caller no longer wants to be paired. */
        val leaving: Boolean = false,
    )

    private fun load(): Identity =
        runCatching { json.decodeFromString(Identity.serializer(), file.readText()) }
            .getOrNull()
            ?.takeIf { it.key.size == 32 }
            ?: Identity(ByteArray(32).also(random::nextBytes).toList())

    /** Written beside the file and then swapped in; only this user may read it. */
    private fun store() =
        synchronized(writing) {
            val text = json.encodeToString(Identity.serializer(), synchronized(lock) { identity })
            try {
                file.absoluteFile.parentFile.mkdirs()
                val part = File(file.absolutePath + ".new")
                part.delete()
                part.createNewFile()
                part.setReadable(false, false)
                part.setReadable(true, true)
                part.writeText(text)
                Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (e: IOException) {
                Logger.e(TAG, "could not keep the paired devices", e)
            }
        }

    private fun view(): LinkState =
        synchronized(lock) {
            LinkState(
                devices = identity.peers.map { it.device() },
                invite = invite?.takeIf { it.until > clock() }?.link,
                anywhere = identity.anywhere,
                busy = busy > 0,
                trouble = trouble,
            )
        }

    private fun tell() = _state.update { view() }

    /** Runs [block] as something the user waits for: busy meanwhile, and what went wrong afterwards. */
    private suspend fun work(block: suspend () -> Unit): Boolean {
        synchronized(lock) {
            busy++
            trouble = null
        }
        tell()
        var wrong: LinkTrouble? = null
        try {
            block()
        } catch (e: Trouble) {
            Logger.w(TAG, "${e.kind}: ${e.cause}")
            wrong = e.kind
        } finally {
            synchronized(lock) {
                busy--
                trouble = wrong
            }
            tell()
        }
        return wrong == null
    }

    private fun peer(id: String): Peer? = synchronized(lock) { identity.peers.firstOrNull { it.id == id } }

    private suspend fun forget(id: String) {
        synchronized(lock) { identity = identity.copy(peers = identity.peers.filterNot { it.id == id }) }
        store()
        tell()
        host.parted(id)
    }

    /** Remembers where the device is found; a new one is added. */
    private fun know(
        id: String,
        hello: Hello,
    ): LinkedDevice {
        val peer =
            synchronized(lock) {
                val old = identity.peers.firstOrNull { it.id == id } ?: Peer(id)
                val new =
                    old.copy(
                        name = clean(hello.name),
                        os = hello.os.take(NAME),
                        places = hello.places.take(PLACES).ifEmpty { old.places },
                    )
                identity = identity.copy(peers = if (old in identity.peers) identity.peers.map { if (it.id == id) new else it } else identity.peers + new)
                new
            }
        store()
        tell()
        return peer.device()
    }

    private fun synced(id: String) {
        synchronized(lock) { identity = identity.copy(peers = identity.peers.map { if (it.id == id) it.copy(syncedAt = now()) else it }) }
        store()
        tell()
    }

    // ===== Network =====

    private suspend fun endpoint(): Endpoint =
        binding.withLock {
            synchronized(lock) { endpoint }?.let { return it }
            val mine = synchronized(lock) { identity }
            val made =
                try {
                    bind(mine, mine.port)
                } catch (e: Exception) {
                    if (e is CancellationException) throw e
                    // Another program has the usual port.
                    try {
                        bind(mine, 0)
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        throw Trouble(LinkTrouble.OFFLINE, e)
                    }
                }
            val port =
                made
                    .boundSockets()
                    .firstOrNull { !it.startsWith("[") }
                    ?.substringAfterLast(':')
                    ?.toIntOrNull()
            synchronized(lock) {
                identity = identity.copy(port = port ?: identity.port)
                endpoint = made
            }
            // The key has to last before anyone learns it.
            store()
            scope.launch { listen(made) }
            made
        }

    // The minimal preset leaves out iroh's public address book: the devices know each other from the code.
    private suspend fun bind(
        mine: Identity,
        port: Int,
    ) = Endpoint.bind(
        EndpointOptions(
            preset = presetMinimal(),
            bindAddr = "0.0.0.0:$port",
            secretKey = mine.key.toByteArray(),
            alpns = listOf(PROTOCOL),
            relayMode = if (relays && mine.anywhere) RelayMode.defaultMode() else RelayMode.disabled(),
            keyExchange = KeyExchange.REQUIRE_POST_QUANTUM,
        ),
    )

    private suspend fun listen(endpoint: Endpoint) {
        while (true) {
            val incoming = guarded("listening") { endpoint.acceptNext() } ?: return
            scope.launch {
                guarded("a call") {
                    synchronized(lock) { calls++ }
                    try {
                        val line = withTimeout(FIND) { incoming.accept().connect() }
                        var done = false
                        try {
                            answer(endpoint, line)
                            done = true
                        } finally {
                            // Tells a caller whose round broke here from one whose line just went down.
                            runCatching { line.close(if (done) 0 else BROKEN, ByteArray(0)) }
                        }
                    } finally {
                        synchronized(lock) { calls-- }
                        rest()
                    }
                }
            }
        }
    }

    /** Null when it failed; a caller that hangs up must not take anything else down with it. */
    private suspend fun <T> guarded(
        what: String,
        block: suspend () -> T,
    ): T? =
        try {
            block()
        } catch (e: TimeoutCancellationException) {
            Logger.i(TAG, "$what took too long")
            null
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Logger.i(TAG, "$what ended: ${e.message}")
            null
        }

    /** Waits a moment for the relay. Without it, devices in the same network still find each other. */
    private suspend fun online(endpoint: Endpoint): Boolean =
        !relays || !synchronized(lock) { identity.anywhere } || withTimeoutOrNull(8.seconds) { endpoint.online() } != null

    /** With nothing paired and no code shown, the app leaves the network again. */
    private suspend fun rest() {
        val needed = synchronized(lock) { (!held && identity.peers.isNotEmpty()) || invite != null || busy + calls > 0 }
        if (!needed) leave()
    }

    private suspend fun leave() =
        binding.withLock {
            val old = synchronized(lock) { endpoint.also { endpoint = null } } ?: return@withLock
            runCatching { withTimeoutOrNull(3.seconds) { old.shutdown() } }
        }

    private suspend fun beat() {
        while (true) {
            val (wait, idle) = synchronized(lock) { (due - clock()) to (held || identity.peers.isEmpty()) }
            when {
                idle -> {
                    rest()
                    wake.receive()
                }

                wait > 0 -> withTimeoutOrNull(wait.milliseconds) { wake.receive() }

                else -> guarded("a round") { round(asked = false) }
            }
        }
    }

    /** Once to every paired device. Only a user who asked is told that one was not there. */
    private suspend fun round(asked: Boolean) {
        turn.withLock {
            val peers =
                synchronized(lock) {
                    due = clock() + AGAIN.inWholeMilliseconds
                    if (held && !asked) emptyList() else identity.peers
                }
            if (peers.isEmpty()) return
            var quiet: LinkTrouble? = null
            work {
                val endpoint = endpoint()
                val online = online(endpoint)
                var wrong: Trouble? = null
                peers.forEach { peer ->
                    try {
                        call(endpoint, peer.id, peer.places, null)
                    } catch (e: Trouble) {
                        if (e.kind == LinkTrouble.PARTED) forget(peer.id)
                        val kind = if (e.kind == LinkTrouble.AWAY && !online) LinkTrouble.OFFLINE else e.kind
                        if (asked || kind == LinkTrouble.PARTED || kind == LinkTrouble.CLOCK || kind == LinkTrouble.FAILED) wrong = Trouble(kind, e.cause) else quiet = kind
                    }
                }
                wrong?.let { throw it }
            }
            quiet?.let { Logger.i(TAG, "nobody there: $it") }
        }
    }

    private fun hello(
        endpoint: Endpoint,
        secret: String? = null,
    ) = Hello(name, os, endpoint.addr().places(), secret)

    private suspend fun call(
        endpoint: Endpoint,
        id: String,
        places: List<String>,
        secret: String?,
        leaving: Boolean = false,
    ) {
        val line =
            try {
                withTimeout(FIND) { endpoint.connect(addressOf(id, places), PROTOCOL) }
            } catch (e: TimeoutCancellationException) {
                throw Trouble(LinkTrouble.AWAY, e)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                throw Trouble(LinkTrouble.AWAY, e)
            }
        try {
            val stream = line.openBi()
            val pipe = pipe(stream.send()::writeAll, stream.recv()::readExact)
            pipe.say(if (leaving) Hello(leaving = true) else hello(endpoint, secret))
            pipe.limit = GREETING
            val theirs = pipe.hear()
            if (leaving) return
            if (theirs.refused) throw Trouble(LinkTrouble.PARTED)
            pipe.limit = LARGEST
            val device = know(id, theirs)
            host.talk(device, pipe, calling = true)
            // The other side has everything too.
            pipe.receive()
            synced(id)
        } catch (e: Trouble) {
            throw e
        } catch (e: ClocksApartException) {
            throw Trouble(LinkTrouble.CLOCK, e)
        } catch (e: TimeoutCancellationException) {
            throw Trouble(LinkTrouble.AWAY, e)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            // The line went down, say because the other app was closed: it is away, nothing is broken.
            val reason = line.closeReason().orEmpty()
            throw Trouble(if (reason.isEmpty() || "error_code: $BROKEN" in reason) LinkTrouble.FAILED else LinkTrouble.AWAY, e)
        } finally {
            runCatching { line.close(0, ByteArray(0)) }
        }
    }

    private suspend fun answer(
        endpoint: Endpoint,
        line: Connection,
    ) {
        val id = line.remoteId().toString()
        val stream = withTimeout(FIND) { line.acceptBi() }
        val pipe = pipe(stream.send()::writeAll, stream.recv()::readExact)
        pipe.limit = GREETING
        val theirs = pipe.hear()
        if (theirs.leaving) {
            if (peer(id) != null) {
                synchronized(lock) { trouble = LinkTrouble.PARTED }
                forget(id)
            }
            pipe.say(Hello())
            withTimeoutOrNull(5.seconds) { line.closed() }
            rest()
            return
        }
        if (peer(id) == null && !redeem(theirs.secret)) {
            pipe.say(Hello(refused = true))
            withTimeoutOrNull(5.seconds) { line.closed() }
            return
        }
        pipe.limit = LARGEST
        val device = know(id, theirs)
        pipe.say(hello(endpoint))
        host.talk(device, pipe, calling = false)
        pipe.send(DONE)
        synced(id)
        // Only once the caller hangs up has the last message surely arrived.
        withTimeoutOrNull(5.seconds) { line.closed() }
        wake.trySend(Unit)
    }

    /** The number in the code works once, and comparing it does not tell how much of it was right. */
    private fun redeem(secret: String?): Boolean {
        val right =
            synchronized(lock) {
                val open = invite?.takeIf { it.until > clock() } ?: return false
                val same = secret != null && MessageDigest.isEqual(secret.encodeToByteArray(), open.secret.encodeToByteArray())
                if (same) invite = null
                same
            }
        if (right) {
            inviting?.cancel()
            tell()
        }
        return right
    }

    private fun pipe(
        write: suspend (ByteArray) -> Unit,
        read: suspend (UInt) -> ByteArray,
    ) = StreamPipe(write, read)

    private suspend fun Pipe.say(hello: Hello) = send(json.encodeToString(Hello.serializer(), hello).encodeToByteArray())

    private suspend fun Pipe.hear(): Hello = json.decodeFromString(Hello.serializer(), receive().decodeToString())

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
        val random = SecureRandom()
        const val BROKEN = 1L
        val DONE = "done".encodeToByteArray()

        /** Does not jump when the clock is set. */
        fun clock(): Long = System.nanoTime() / 1_000_000

        fun clean(name: String): String = name.filterNot { it.isISOControl() }.take(NAME).trim()
    }
}
