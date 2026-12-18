package org.simpmusic.crashlytics

import android.content.Context
import android.util.Log
import com.maxrave.domain.data.player.PlayerError
import io.sentry.Sentry
import io.sentry.android.core.SentryAndroid

// Sent crash to Sentry
fun reportCrash(throwable: Throwable) {
    Sentry.captureException(throwable)
}

private const val APP_OPEN = "app.open"

fun configCrashlytics(
    applicationContext: Context,
    dsn: String,
    isDevBuild: Boolean = false,
) {
    SentryAndroid.init(applicationContext) { options ->
        Log.d("Sentry", "dsn: $dsn")
        options.dsn = dsn
        options.environment = if (isDevBuild) "development" else "production"
        options.isSendDefaultPii = true
        options.setTracesSampler { context -> if (context.transactionContext.name == APP_OPEN) 1.0 else 0.0 }
    }
    Sentry.startTransaction(APP_OPEN, APP_OPEN).finish()
}

// With its stack trace when the player gave one; otherwise the old message, so those issues keep grouping.
fun pushPlayerError(error: PlayerError) {
    val cause = error.cause
    if (cause != null) {
        Sentry.captureException(cause)
    } else {
        Sentry.captureMessage("Player Error: ${error.message}, code: ${error.errorCode}, code name: ${error.errorCodeName}")
    }
}
