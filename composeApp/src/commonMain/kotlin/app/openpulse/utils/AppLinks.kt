package app.openpulse.utils

import app.openpulse.common.currentAppLink
import com.eygraber.uri.Uri
import app.openpulse.common.LibraryChipType
import app.openpulse.Platform
import app.openpulse.getPlatform

// Every path the deep-link router in App.kt opens; anything else gets its "link not supported" toast.
// A path added there must be added here too, or no launch banner can point at it.
private val APP_LINK_PATHS = setOf("notification", "watch", "playlist", "channel", "c", "album", "library", "analytics", "recognize", "search", "chart", LISTEN_TOGETHER_APP_PATH)

/**
 * Whether the screen a `openpulse://` link opens exists for this user right now. Analytics and the
 * Wrapped chip exist only while local tracking is on, the YouTube
 * playlists chip only while signed in, and song recognition (`recognize`) only on Android. The router
 * turns such a link away with a toast, and a launch banner pointing at one is not shown, so the two
 * always agree.
 */
fun isAppLinkAvailable(
    appPath: String?,
    libraryTab: LibraryChipType?,
    localTrackingOn: Boolean,
    youTubeLoggedIn: Boolean,
): Boolean =
    when {
        appPath !in APP_LINK_PATHS -> false
        appPath == "analytics" -> localTrackingOn
        appPath == "recognize" -> getPlatform() == Platform.Android
        appPath == "library" && libraryTab == LibraryChipType.WRAPPED -> localTrackingOn
        appPath == "library" && libraryTab == LibraryChipType.YOUTUBE_MUSIC_PLAYLIST -> youTubeLoggedIn
        else -> true
    }

/**
 * [isAppLinkAvailable] for a link written out in full, as a banner carries it: an `https://` page
 * always is, and a link that is neither that nor `openpulse://` never is.
 */
fun isAppLinkAvailable(
    link: String,
    localTrackingOn: Boolean,
    youTubeLoggedIn: Boolean,
): Boolean {
    if (link.startsWith("https://", ignoreCase = true)) return true
    val appLink = currentAppLink(link)
    if (!appLink.startsWith("openpulse://")) return false
    val uri = runCatching { Uri.parse(appLink) }.getOrNull() ?: return false
    return isAppLinkAvailable(uri.host, libraryTabOf(uri), localTrackingOn, youTubeLoggedIn)
}

/** The Library chip a link asks for with `?tab=`. A `?type=` opens one of the lists instead and wins. */
fun libraryTabOf(link: Uri): LibraryChipType? =
    if (link.getQueryParameter("type").isNullOrBlank()) {
        link.getQueryParameter("tab")?.let { LibraryChipType.fromStringValue(it) }
    } else {
        null
    }
