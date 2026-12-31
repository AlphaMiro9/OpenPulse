package app.openpulse.devicesync

import computer.iroh.Endpoint
import computer.iroh.EndpointAddr
import computer.iroh.EndpointOptions
import computer.iroh.KeyExchange
import computer.iroh.RelayMode
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertContentEquals

/** Both ends allow only X25519MLKEM768, so a connection at all means it was used. */
class PostQuantumTest {
    private val alpn = "openpulse/test".encodeToByteArray()

    private suspend fun endpoint(relay: RelayMode) =
        Endpoint.bind(EndpointOptions(alpns = listOf(alpn), relayMode = relay, keyExchange = KeyExchange.REQUIRE_POST_QUANTUM))

    private suspend fun talk(
        relay: () -> RelayMode,
        address: (EndpointAddr) -> EndpointAddr,
    ) = coroutineScope {
        val a = endpoint(relay())
        val b = endpoint(relay())
        println("PQ relay a=${withTimeoutOrNull(15_000) { a.online() } != null} b=${withTimeoutOrNull(15_000) { b.online() } != null} url=${b.addr().relayUrl()}")
        val got =
            async {
                val line = b.acceptNext()!!.accept().connect()
                line.acceptBi().recv().readToEnd(100u).also { line.close(0, byteArrayOf()) }
            }
        withTimeout(30_000) {
            val line = a.connect(address(b.addr()), alpn)
            val out = line.openBi().send()
            out.writeAll("hallo".encodeToByteArray())
            out.finish()
            assertContentEquals("hallo".encodeToByteArray(), got.await())
            println("PQ paths ${line.paths()}")
        }
        a.shutdown()
        b.shutdown()
    }

    @Test
    fun direct() = runBlocking { talk({ RelayMode.disabled() }) { it } }

    @Test
    fun throughTheRelay() =
        runBlocking { talk({ RelayMode.defaultMode() }) { EndpointAddr(it.id(), it.relayUrl(), emptyList()) } }
}
