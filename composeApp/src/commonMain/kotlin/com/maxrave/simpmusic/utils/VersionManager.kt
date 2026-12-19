package com.maxrave.simpmusic.utils

import com.maxrave.simpmusic.BuildKonfig

object VersionManager {
    private var versionName: String? = null

    fun initialize() {
        if (versionName == null) {
            versionName =
                try {
                    BuildKonfig.versionName
                } catch (_: Exception) {
                    String()
                }
        }
    }

    fun getVersionName(): String = removeDevSuffix(versionName ?: String())

    /** OpenPulse Dev: follows the dev builds of main instead of the releases. */
    val isDevBuild: Boolean
        get() =
            try {
                BuildKonfig.updateChannel == "dev"
            } catch (_: Exception) {
                false
            }

    /** What the app calls itself: OpenPulse Dev stands apart from the normal app in titles and the tray. */
    /** Started from the source code on a PC: named like the Android debug build, so it is not mistaken for the installed app. */
    var isDebugRun: Boolean = false

    val appName: String
        get() =
            when {
                isDebugRun -> "OpenPulse Debug"
                isDevBuild -> "OpenPulse Dev"
                else -> "OpenPulse"
            }

    /**
     * True when [tag] names a newer build than this one: a newer release, or for OpenPulse Dev a
     * newer dev build ("1.0.6-dev.42", from the dev release's name).
     */
    fun isBehind(tag: String): Boolean =
        if (isDevBuild) {
            isNewerDevBuild(current = getVersionName(), name = tag)
        } else {
            isNewerRelease(current = getVersionName(), tag = tag)
        }

    private fun removeDevSuffix(versionName: String): String {
        return if (versionName.endsWith("-dev")) {
            versionName.replace("-dev", "")
        } else {
            versionName
        }
    }
}

/**
 * True when release [tag] should be offered to a build running [current]. GitHub tags carry a leading
 * "v" ("v2.3.0") and F-Droid's do not ("2.3.0"). It is offered unless it is this very version or this
 * build is already ahead of it (dev and beta builds run ahead of the latest release). A hotfix
 * ("2.3.0-hf") has the same numbers as the release it fixes, so only its name tells it apart.
 */
internal fun isNewerRelease(
    current: String,
    tag: String,
): Boolean {
    val release = tag.trim().removePrefix("v")
    return release != current && compareVersions(current, release) <= 0
}

/** True when dev build [name] ("OpenPulse Dev 1.0.6-dev.42") is newer than [current] ("1.0.6-dev.41"). */
internal fun isNewerDevBuild(
    current: String,
    name: String,
): Boolean {
    val number = Regex("""-dev\.(\d+)""")
    val latest = number.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: return false
    val own = number.find(current)?.groupValues?.get(1)?.toIntOrNull() ?: return true
    return latest > own
}

/** Dotted versions compared number by number, so "2.10.0" is newer than "2.9.0". A suffix such as "-hf" is ignored. */
internal fun compareVersions(
    a: String,
    b: String,
): Int {
    val x = versionNumbers(a)
    val y = versionNumbers(b)
    for (i in 0 until maxOf(x.size, y.size)) {
        val diff = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

private fun versionNumbers(version: String): List<Int> = version.substringBefore('-').split('.').map { it.trim().toIntOrNull() ?: 0 }
