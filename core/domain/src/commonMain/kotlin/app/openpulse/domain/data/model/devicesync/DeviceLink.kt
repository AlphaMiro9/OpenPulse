package app.openpulse.domain.data.model.devicesync

import kotlinx.coroutines.flow.StateFlow

/** Another device of the same person. */
data class LinkedDevice(
    /** Its public key: it proves with every connection that it is the one paired. */
    val id: String,
    val name: String,
    val os: String,
    /** Epoch milliseconds of the last complete round; null before the first. */
    val syncedAt: Long?,
)

enum class LinkTrouble {
    /** No way into the network. */
    OFFLINE,

    /** The other device does not answer. */
    AWAY,

    /** The code has expired, was used already or is not one of ours. */
    CODE,

    /** The other device removed this one. */
    PARTED,

    /** The two clocks are too far apart to tell which change is the newer one. */
    CLOCK,

    /** The other device speaks another version, or the exchange failed half way. */
    FAILED,
}

data class LinkState(
    val devices: List<LinkedDevice> = emptyList(),
    /** What the QR code says, as long as it works. */
    val invite: String? = null,
    /** Also through the relay, not only within the same network. */
    val anywhere: Boolean = true,
    val busy: Boolean = false,
    val trouble: LinkTrouble? = null,
)

/** Whole messages to and from the other device. */
interface Pipe {
    suspend fun send(message: ByteArray)

    suspend fun receive(): ByteArray
}

/** Thrown by [LinkHost.talk] on both ends when the clocks disagree ([LinkTrouble.CLOCK]). */
class ClocksApartException : Exception("the clocks are too far apart")

/** The app behind the connection: it knows what there is to exchange. */
interface LinkHost {
    /** Once per connection, on both ends; [calling] is true on one of them. Throwing ends the round. */
    suspend fun talk(
        device: LinkedDevice,
        pipe: Pipe,
        calling: Boolean,
    )

    /** The device is no longer paired, whichever side ended it. */
    suspend fun parted(id: String)
}

/** The connections to the user's other devices, whatever carries them. */
interface DeviceConnections {
    val state: StateFlow<LinkState>

    /** Makes a new QR code; it shows up in [state]. */
    fun invite()

    fun endInvite()

    /** Whether a scanned code is one of ours. */
    fun isInvite(text: String): Boolean

    /** Pairs with the device that shows [text] and runs the first round. Returns whether it worked. */
    suspend fun join(text: String): Boolean

    /** What was exchanged stays; the device is not let in again without a new code. */
    suspend fun part(id: String)

    /** Something changed here and should reach the other devices within seconds. */
    fun touch()

    /** One round now; only when [asked] is the user told that nobody was there. */
    suspend fun syncNow(asked: Boolean = true)

    /** The network changed. While [held], nothing goes out by itself: it would cost mobile data. */
    fun network(held: Boolean)

    /** Whether devices also reach each other outside the same network. */
    fun reach(anywhere: Boolean)
}
