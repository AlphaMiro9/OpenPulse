package app.openpulse.devicesync

import computer.iroh.EndpointAddr
import computer.iroh.EndpointId

/** What a pairing QR code says: which device, where to look for it, and a number that works once. */
internal data class PairLink(
    val id: String,
    val places: List<String>,
    val secret: String,
) {
    fun write(): String = START + (listOf(id, secret) + places.map { it.replace("https://", "~").replace("/", "") }).joinToString("/")

    companion object {
        const val START = "openpulse://pair/1/"
        private val SECRET = Regex("[0-9a-f]{32}")
        private val ID = Regex("[0-9a-f]{64}")

        fun read(text: String): PairLink? {
            val clean = text.trim()
            if (!clean.startsWith(START)) return null
            val parts = clean.removePrefix(START).split('/')
            if (parts.size < 2 || !ID.matches(parts[0]) || !SECRET.matches(parts[1])) return null
            return PairLink(parts[0], parts.drop(2).map { it.replace("~", "https://") }.take(PLACES), parts[1])
        }
    }
}

/** As many addresses as fit in a code every camera can read. */
internal const val PLACES = 6

/** The relay first, then the home network's addresses, since not all of them fit. */
internal fun EndpointAddr.places(): List<String> =
    (listOfNotNull(relayUrl()) + directAddresses().sortedBy(::rank)).take(PLACES)

private fun rank(address: String): Int =
    when {
        address.startsWith("192.168.") -> 0
        address.startsWith("10.") || Regex("172\\.(1[6-9]|2\\d|3[01])\\..*").matches(address) -> 1
        !address.startsWith("[") -> 2
        else -> 3
    }

/** Anything unreadable is left out by iroh or here; it may come from a newer app. */
internal fun addressOf(
    id: String,
    places: List<String>,
): EndpointAddr {
    val direct = places.filter { !it.startsWith("https://") && ADDRESS.matches(it) }
    return EndpointAddr(EndpointId.fromString(id), places.firstOrNull { it.startsWith("https://") }, direct)
}

private val ADDRESS = Regex("(\\d{1,3}(\\.\\d{1,3}){3}|\\[[0-9a-fA-F:]+]):\\d{1,5}")
