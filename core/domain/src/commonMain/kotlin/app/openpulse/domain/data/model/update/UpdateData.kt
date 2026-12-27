package app.openpulse.domain.data.model.update

data class UpdateData(
    val tagName: String,
    val releaseTime: String?,
    val body: String,
    /** Files of the release: file name to download url. Empty when the source has none (F-Droid). */
    val assets: Map<String, String> = emptyMap(),
    /** The release page, for systems the in-app updater cannot install on. */
    val htmlUrl: String = "",
)
