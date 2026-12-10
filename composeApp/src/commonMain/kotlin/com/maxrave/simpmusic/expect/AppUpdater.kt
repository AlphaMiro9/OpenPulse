package com.maxrave.simpmusic.expect

/**
 * In-app updater: picks the file of a GitHub release that fits this device, downloads it and hands
 * it to the system installer (Android: package installer, Windows: msiexec, macOS: the disk image).
 */

/** Name and url of this device's file among [assets] (file name to url); null when none fits. */
expect fun pickUpdateAsset(assets: Map<String, String>): Pair<String, String>?

/**
 * Downloads [url] as [fileName], reporting progress from 0 to 1 (negative while the size is
 * unknown), then starts the installer. Throws on a failed download.
 */
expect suspend fun downloadAndInstallUpdate(
    fileName: String,
    url: String,
    onProgress: (Float) -> Unit,
)
