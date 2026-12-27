package app.openpulse.data.io

import java.io.File

/**
 * The app's folder in the home directory. OpenPulse Dev's launcher sets -Dopenpulse.dataDir, so it
 * keeps its own database, settings and logins and never touches the normal app's.
 */
val APP_DATA_DIR: String = System.getProperty("openpulse.dataDir")?.takeIf { it.isNotBlank() } ?: ".openpulse"

fun getHomeFolderPath(
    additionalPath: List<String>
): String = System.getProperty("user.home").let {
    if (additionalPath.isEmpty()) {
        it
    } else {
        buildString {
            append(it)
            additionalPath.forEach { path ->
                append(File.separator).append(path)
            }
        }
    }
}