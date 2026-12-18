package com.maxrave.simpmusic

import com.maxrave.data.player.handleBackgroundDownloadEvents
import com.maxrave.domain.data.player.AppOnScreen
import com.maxrave.domain.utils.Telemetry
import com.maxrave.domain.utils.TelemetrySink
import com.maxrave.data.io.migrateIosStorage
import com.maxrave.simpmusic.background.IosBackgroundWork
import org.koin.mp.KoinPlatform
import platform.WebKit.WKNavigationDelegateProtocol
import kotlin.experimental.ExperimentalObjCName
import kotlin.native.ObjCName

/**
 * From SimpMusicApp.init(): background tasks must be registered before launch finishes. The storage
 * move runs first, since this is the earliest Kotlin code of a launch and a background refresh or a
 * download session can touch the app's files before the UI exists.
 */
fun iosAppDidLaunch() {
    migrateIosStorage()
    IosBackgroundWork.register()
}

/** Every time the scene becomes active, as Android's MainActivity.onStart. */
fun iosAppDidBecomeActive() {
    AppOnScreen.set(true)
    if (KoinPlatform.getKoinOrNull() == null) return
    IosBackgroundWork.onForeground()
}

/** Nothing is drawn until the next activation; audio keeps playing. */
fun iosAppDidEnterBackground() = AppOnScreen.set(false)

/** From the app delegate, for downloads that finished while the app was suspended or not running. */
fun iosHandleBackgroundSessionEvents(
    identifier: String,
    completion: () -> Unit,
) = handleBackgroundDownloadEvents(identifier, completion)

/** From the app delegate once GoogleCast's context exists. */
fun iosSetCastBridge(bridge: com.maxrave.simpmusic.cast.CastBridge) = com.maxrave.simpmusic.cast.installCastBridge(bridge)

/**
 * Keeps the in-app login WebViews (Cookies.ios.kt) from handing universal links to installed apps: after
 * Google's sign-in, `www.youtube.com/signin` opened the YouTube app and left the WebView blank. Implemented
 * in Swift (SimpMusicApp.swift) because the fix is WebKit's `_WKNavigationActionPolicyAllowWithoutTryingAppLink`
 * (`WKNavigationActionPolicyAllow + 2`, WKNavigationDelegatePrivate.h), and Kotlin/Native imports
 * WKNavigationActionPolicy as a strict enum that cannot carry that value. [wrap] returns a delegate that answers
 * every navigation with it and forwards every other callback to [delegate] unchanged.
 */
@OptIn(ExperimentalObjCName::class)
@ObjCName("WebViewLinkBridge", exact = true)
interface WebViewLinkBridge {
    fun wrap(delegate: WKNavigationDelegateProtocol): WKNavigationDelegateProtocol
}

/** Set by the app delegate before any screen exists; without it the WebViews use their own delegate. */
internal var webViewLinkBridge: WebViewLinkBridge? = null

/** From the app delegate. */
fun iosSetWebViewLinkBridge(bridge: WebViewLinkBridge) {
    webViewLinkBridge = bridge
}
