package app.openpulse.devicesync

import app.openpulse.domain.data.model.devicesync.LinkHost
import app.openpulse.domain.data.model.devicesync.LinkTrouble
import app.openpulse.domain.data.model.devicesync.LinkedDevice
import app.openpulse.domain.data.model.devicesync.Pipe
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DeviceLinksTest {
    private class Notes(
        private val mine: String,
    ) : LinkHost {
        val got = mutableListOf<String>()
        val gone = mutableListOf<String>()

        override suspend fun talk(
            device: LinkedDevice,
            pipe: Pipe,
            calling: Boolean,
        ) {
            if (calling) pipe.send(mine.encodeToByteArray())
            got += "${device.name}:${pipe.receive().decodeToString()}"
            if (!calling) pipe.send(mine.encodeToByteArray())
        }

        override suspend fun parted(id: String) {
            gone += id
        }
    }

    private val folder: File = Files.createTempDirectory("links").toFile()

    private fun links(
        name: String,
        host: LinkHost,
    ) = DeviceLinks(File(folder, "$name.json"), name, "Test", host, relays = false)

    private suspend fun DeviceLinks.code(): String {
        invite()
        return withTimeout(20_000) { state.first { it.invite != null } }.invite!!
    }

    @Test
    fun pairTalkRestartAndPart() =
        runBlocking {
            val a = Notes("from a")
            val b = Notes("from b")
            val phone = links("Phone", a)
            var pc = links("Computer", b)
            val code = pc.code()
            assertTrue(phone.isInvite(code))
            assertTrue(phone.join(code), "${phone.state.value}")
            assertEquals("Computer:from b", a.got.first())
            assertEquals("Phone:from a", b.got.first())
            assertNotNull(phone.state.value.devices.single().syncedAt)
            assertNull(pc.state.value.invite)

            // The code worked once and never again.
            val stranger = links("Stranger", Notes("x"))
            assertFalse(stranger.join(code))
            assertEquals(LinkTrouble.CODE, stranger.state.value.trouble)
            assertEquals(1, pc.state.value.devices.size)

            // Both still know each other after a restart, at the same address.
            pc.close()
            pc = links("Computer", b)
            withTimeout(30_000) { pc.state.first { it.devices.single().syncedAt != null && !it.busy } }
            val before = a.got.size
            phone.syncNow()
            assertNull(phone.state.value.trouble)
            assertTrue(a.got.size > before)

            // Removed on one side, the other hears of it.
            pc.part(pc.state.value.devices.single().id)
            withTimeout(20_000) { phone.state.first { it.devices.isEmpty() } }
            assertEquals(LinkTrouble.PARTED, phone.state.value.trouble)
            withTimeout(5_000) { while (a.gone.isEmpty()) kotlinx.coroutines.delay(20) }
            listOf(phone, pc, stranger).forEach { it.close() }
        }

    /** A phone on mobile data shows the code: the first round still has to come through. */
    @Test
    fun aHeldDeviceFinishesThePairing() =
        runBlocking {
            val a = Notes("from a")
            val b =
                object : LinkHost {
                    lateinit var links: DeviceLinks

                    override suspend fun talk(
                        device: LinkedDevice,
                        pipe: Pipe,
                        calling: Boolean,
                    ) {
                        // The page with the code closes as soon as the new device is there.
                        links.endInvite()
                        kotlinx.coroutines.delay(1_000)
                        pipe.receive()
                        pipe.send("from b".encodeToByteArray())
                    }

                    override suspend fun parted(id: String) = Unit
                }
            val phone = links("Phone", b)
            b.links = phone
            phone.network(held = true)
            val pc = links("Computer", a)
            assertTrue(pc.join(phone.code()), "${pc.state.value}")
            assertEquals(listOf("Phone:from b"), a.got)
            // Afterwards it keeps off the network, which is no fault to report unasked.
            kotlinx.coroutines.delay(1_000)
            assertNull(pc.state.value.trouble)
            listOf(phone, pc).forEach { it.close() }
        }

    @Test
    fun codesOfOthersAreIgnored() {
        val good = PairLink("ab".repeat(32), listOf("https://use1-1.relay.n0.iroh.link./", "192.168.1.20:4711"), "0123456789abcdef".repeat(2))
        val read = assertNotNull(PairLink.read(" ${good.write()}\n"))
        assertEquals(good.id to good.secret, read.id to read.secret)
        assertEquals("192.168.1.20:4711", read.places[1])
        assertTrue(good.write().length < 260)
        listOf("", "https://example.org", "openpulse://pair/2/x/y", good.write().take(80)).forEach { assertNull(PairLink.read(it), it) }
    }
}
