package com.maxrave.simpmusic

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/**
 * The app's language on Desktop. Compose reads the JVM default locale but doesn't watch it, so a
 * change has to reach the UI through this state as well.
 */
internal object DesktopLocale {
    private var current by mutableStateOf(Locale.getDefault())

    fun set(locale: Locale) {
        Locale.setDefault(locale)
        current = locale
    }

    /**
     * Redraws [content] when the language changes. The local has no readers on purpose: a changed
     * static local recomposes everything below it, which re-reads every string but keeps the state
     * (open page, scroll position, playback). `key(locale)` would throw that state away.
     */
    @Composable
    fun Provide(content: @Composable () -> Unit) = CompositionLocalProvider(LocalDesktopLocale provides current, content = content)
}

private val LocalDesktopLocale = staticCompositionLocalOf { Locale.getDefault() }
