package com.maxrave.simpmusic.expect

import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.utils.WindowIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatform.getKoin

/** Where Desktop keeps the chosen icon. */
const val DESKTOP_APP_ICON_KEY = "desktop_app_icon"

actual fun currentAppIcon(): AppIconStyle? = WindowIcon.style

/**
 * Changes the window, taskbar and tray icon at once. Shortcuts and the installed program keep the
 * packaged icon.
 */
actual fun setAppIcon(style: AppIconStyle) {
    WindowIcon.style = style
    CoroutineScope(Dispatchers.IO).launch {
        getKoin().get<DataStoreManager>().putString(DESKTOP_APP_ICON_KEY, style.name)
    }
}
