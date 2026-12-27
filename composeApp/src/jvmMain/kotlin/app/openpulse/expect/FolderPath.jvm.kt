package app.openpulse.expect

actual fun getDownloadFolderPath(): String = System.getProperty("user.home") + "/Downloads"