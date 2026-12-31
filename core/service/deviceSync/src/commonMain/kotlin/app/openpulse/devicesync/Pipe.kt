package app.openpulse.devicesync

import kotlinx.coroutines.withTimeout
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.time.Duration.Companion.seconds

/** Whole messages to and from the other device. */
interface Pipe {
    suspend fun send(message: ByteArray)

    suspend fun receive(): ByteArray
}

private val PATIENCE = 45.seconds

/** Compressed. A page of changes with every row it points at stays far below this. */
internal const val LARGEST = 16 * 1024 * 1024
private const val LARGEST_PLAIN = 64 * 1024 * 1024

/** An introduction is small; nothing longer is read from a device that is not known yet. */
internal const val GREETING = 16 * 1024

/** Each message with its length in front, compressed. */
internal class StreamPipe(
    private val write: suspend (ByteArray) -> Unit,
    private val read: suspend (UInt) -> ByteArray,
) : Pipe {
    var limit = LARGEST

    override suspend fun send(message: ByteArray) {
        val packed = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(message) } }.toByteArray()
        withTimeout(PATIENCE) { write(ByteBuffer.allocate(4 + packed.size).putInt(packed.size).put(packed).array()) }
    }

    override suspend fun receive(): ByteArray =
        withTimeout(PATIENCE) {
            val length = ByteBuffer.wrap(read(4u)).int
            if (length !in 1..limit) throw IOException("message of $length bytes")
            unpack(read(length.toUInt()), if (limit == LARGEST) LARGEST_PLAIN else limit * 4)
        }

    private fun unpack(
        packed: ByteArray,
        largest: Int,
    ): ByteArray =
        GZIPInputStream(ByteArrayInputStream(packed)).use { source ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                if (out.size() + count > largest) throw IOException("message too large")
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        }
}
