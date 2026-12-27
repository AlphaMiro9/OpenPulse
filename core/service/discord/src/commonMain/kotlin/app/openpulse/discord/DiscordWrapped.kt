package app.openpulse.discord

import app.openpulse.ktorext.getEngine
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlin.coroutines.cancellation.CancellationException

/**
 * Hands a Wrapped picture to the OpenPulse bot (scripts/discord-befehle.mjs), which posts it when
 * its owner types /wrapped on Discord. The login goes along so the bot knows whose picture it is;
 * the picture is deleted there after 30 days.
 */
object DiscordWrapped {
    private const val URL = "https://openpulse-discord.openpulse-app.workers.dev/wrapped"

    private val client by lazy {
        HttpClient(getEngine()) {
            install(HttpTimeout) {
                requestTimeoutMillis = 60_000
            }
            expectSuccess = false
        }
    }

    suspend fun send(
        accessToken: String,
        png: ByteArray,
    ): Boolean =
        try {
            client
                .put(URL) {
                    header(HttpHeaders.Authorization, "Bearer $accessToken")
                    contentType(ContentType.Image.PNG)
                    setBody(png)
                }.status
                .isSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
}
