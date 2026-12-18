package com.maxrave.simpmusic.ui.navigation.destination.home

import kotlinx.serialization.Serializable

/** The Wrapped reel. Without a [year] the view model picks the one that is current. */
@Serializable
data class WrappedDestination(
    val year: Int? = null,
)
