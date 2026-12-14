package com.maxrave.simpmusic.expect

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import kotlin.system.exitProcess
import org.jetbrains.compose.resources.getString
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_download_incomplete

private val osName = System.getProperty("os.name").orEmpty().lowercase()
private val isArm = System.getProperty("os.arch").orEmpty().lowercase().let { it == "aarch64" || it == "arm64" }

actual fun pickUpdateAsset(assets: Map<String, String>): Pair<String, String>? =
    when {
        osName.contains("win") ->
            assets.entries
                .firstOrNull { it.key.endsWith(".msi") && it.key.endsWith("-arm64.msi") == isArm }
                ?.toPair()
        osName.contains("mac") -> assets.entries.firstOrNull { it.key.endsWith(".dmg") }?.toPair()
        // Linux: no installer in the release; the dialog opens the release page instead.
        else -> null
    }

actual suspend fun downloadAndInstallUpdate(
    fileName: String,
    url: String,
    onProgress: (Float) -> Unit,
) {
    val file =
        withContext(Dispatchers.IO) {
            val dir = File(System.getProperty("java.io.tmpdir"), "openpulse-update").apply { mkdirs() }
            dir.listFiles()?.forEach { it.delete() }
            File(dir, fileName).also { download(url, it, onProgress) }
        }
    withContext(Dispatchers.IO) {
        if (osName.contains("win")) {
            // The installer replaces the running app, so OpenPulse closes right after starting it.
            ProcessBuilder("msiexec", "/i", file.absolutePath).start()
            exitProcess(0)
        } else {
            ProcessBuilder("open", file.absolutePath).start()
        }
    }
}

private fun download(
    url: String,
    target: File,
    onProgress: (Float) -> Unit,
) {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    connection.instanceFollowRedirects = true
    connection.connectTimeout = 20_000
    connection.readTimeout = 30_000
    try {
        if (connection.responseCode !in 200..299) error("HTTP ${connection.responseCode}")
        val total = connection.contentLengthLong
        var done = 0L
        var lastReported = -1
        connection.inputStream.use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (total > 0) {
                        val percent = (done * 100 / total).toInt()
                        if (percent != lastReported) {
                            lastReported = percent
                            onProgress(percent / 100f)
                        }
                    } else {
                        onProgress(-1f)
                    }
                }
            }
        }
        if (total > 0 && done != total) error(runBlocking { getString(Res.string.op_download_incomplete) })
    } finally {
        connection.disconnect()
    }
}
