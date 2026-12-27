// Android remembers what the user put on the screen by class name: a quick settings tile
// from before the move to app.openpulse would vanish with the update if these names were gone.
@file:Suppress("PackageDirectoryMismatch")

package com.maxrave.simpmusic.service

class RecognitionTileService : app.openpulse.service.RecognitionTileService()
