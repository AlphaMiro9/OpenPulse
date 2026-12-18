package com.maxrave.simpmusic.expect

/** iOS installs nothing from inside an app, so the update dialog links to the download instead. */
actual fun pickUpdateAsset(assets: Map<String, String>): Pair<String, String>? = null

actual suspend fun downloadAndInstallUpdate(
    fileName: String,
    url: String,
    onProgress: (Float) -> Unit,
): Unit = error("iOS apps cannot install updates themselves")
