package com.maxrave.simpmusic.expect

import android.content.Intent
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.koin.mp.KoinPlatform.getKoin
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_download_incomplete

actual fun pickUpdateAsset(assets: Map<String, String>): Pair<String, String>? {
    val apks = assets.filterKeys { it.endsWith(".apk") }
    // The APK built for this phone's main ABI is the smallest; the universal one fits every phone.
    val abi = Build.SUPPORTED_ABIS.firstOrNull()
    return apks.entries.firstOrNull { abi != null && it.key.endsWith("-android-$abi.apk") }?.toPair()
        ?: apks.entries.firstOrNull { it.key.endsWith("-android-universal.apk") }?.toPair()
}

actual suspend fun downloadAndInstallUpdate(
    fileName: String,
    url: String,
    onProgress: (Float) -> Unit,
) {
    val activity: AppCompatActivity = getKoin().get()
    val file =
        withContext(Dispatchers.IO) {
            val dir = File(activity.cacheDir, "updates").apply { mkdirs() }
            // Older downloads are of no use once a new one starts.
            dir.listFiles()?.forEach { it.delete() }
            File(dir, fileName).also { download(url, it, onProgress) }
        }
    val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.FileProvider", file)
    val install =
        Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    // Android asks once whether OpenPulse may install apps, then shows its installer.
    withContext(Dispatchers.Main) { activity.startActivity(install) }
}

private fun download(
    url: String,
    target: File,
    onProgress: (Float) -> Unit,
) {
    val connection = URL(url).openConnection() as HttpURLConnection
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
