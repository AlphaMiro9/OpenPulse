package com.simpmusic.media_jvm

import java.io.File

/** The app's folder in the home directory: ~/.openpulse, or OpenPulse Dev's own (-Dopenpulse.dataDir). */
internal fun appDataDir(): String =
    System.getProperty("user.home") + File.separator +
        (System.getProperty("openpulse.dataDir")?.takeIf { it.isNotBlank() } ?: ".openpulse")
