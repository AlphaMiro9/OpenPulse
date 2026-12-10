package com.maxrave.simpmusic.utils

import com.maxrave.common.Hotfix
import com.maxrave.logger.Logger
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * docs/hotfix.json on GitHub Pages. Pushing a change to it reaches every OpenPulse at its next start,
 * without a new app version. See [Hotfix] for what it may change.
 */
@Serializable
data class HotfixFile(
    /** Shown once per id as a message dialog, e.g. "YouTube hakt gerade, wir arbeiten daran". */
    val notice: HotfixNotice? = null,
    /** Versions below this must update: the update dialog then has no "Abbrechen". */
    val minVersion: String? = null,
    val disabled: List<String> = emptyList(),
    val values: Map<String, String> = emptyMap(),
)

@Serializable
data class HotfixNotice(
    val id: String,
    val title: String,
    val text: String,
    val url: String? = null,
    /** Only versions up to this one see the notice (it usually stops mattering after a fix). */
    val maxVersion: String? = null,
)

object HotfixLoader {
    const val URL = "https://alphamiro9.github.io/OpenPulse/hotfix.json"
    const val CACHE_KEY = "openpulse_hotfix_json"

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String?): HotfixFile? =
        text?.takeIf { it.isNotBlank() }?.let {
            try {
                json.decodeFromString(HotfixFile.serializer(), it)
            } catch (e: Exception) {
                Logger.w("Hotfix", "hotfix.json unreadable: ${e.message}")
                null
            }
        }

    /** Makes the switches and values take effect. */
    fun apply(file: HotfixFile) {
        Hotfix.values = file.values
        Hotfix.disabled = file.disabled.toSet()
    }

    /** The current file as text, or null when offline or the server answers with an error. */
    suspend fun fetch(): String? =
        try {
            HttpClient(CIO) {
                install(HttpTimeout) { requestTimeoutMillis = 10_000 }
                expectSuccess = false
            }.use { client ->
                // The query defeats caches between us and GitHub Pages, so a hotfix applies at once.
                val response = client.get(URL) { parameter("t", kotlin.time.Clock.System.now().toEpochMilliseconds() / 60_000) }
                if (response.status.isSuccess()) response.bodyAsText() else null
            }
        } catch (e: Exception) {
            Logger.w("Hotfix", "hotfix.json not loaded: ${e.message}")
            null
        }
}
