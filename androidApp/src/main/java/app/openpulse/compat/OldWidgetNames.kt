// Android remembers what the user put on the screen by class name: a widget
// from before the move to app.openpulse would vanish with the update if these names were gone.
@file:Suppress("PackageDirectoryMismatch")

package com.maxrave.simpmusic.ui.widget

class TurntableWidgetReceiver : app.openpulse.ui.widget.TurntableWidgetReceiver()

class PlaylistsWidgetReceiver : app.openpulse.ui.widget.PlaylistsWidgetReceiver()

class ListeningInsightsWidgetReceiver : app.openpulse.ui.widget.ListeningInsightsWidgetReceiver()
