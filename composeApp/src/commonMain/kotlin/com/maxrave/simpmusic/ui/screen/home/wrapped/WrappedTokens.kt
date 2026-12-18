package com.maxrave.simpmusic.ui.screen.home.wrapped

import androidx.compose.ui.unit.dp

/**
 * The only things Wrapped defines for itself: geometry the shell and the cards must agree on, and
 * how long a card holds.
 *
 * Colours are not here: the logo's are in [WrappedColors], handed to the cards as the theme's roles
 * by [WrappedCardTheme]. Cards name roles, never colours, and take their type from
 * `MaterialTheme.typography`, i.e. `typo()` in `ui/theme/Typo.kt`. Anything floating over a card is
 * the app's own glass, anything the user presses a real Material 3 button.
 *
 * A card that needs a size outside the type scale (the one enormous figure a card is built around)
 * takes `MaterialTheme.typography.displayLarge` and copies a font size onto it, so the family, the
 * weight relationship and the colour still come from the theme.
 */
object WrappedTokens {
    /** Chrome geometry the shell owns. Cards get the space between [HeaderHeight] and [FooterHeight]. */
    val ScreenPadding = 20.dp
    val HeaderHeight = 72.dp
    val FooterHeight = 74.dp
    val SegmentHeight = 3.dp
    val SegmentGap = 3.dp

    /**
     * The rim width for the small round glass buttons.
     *
     * `Highlight`'s default is DIRECTIONAL — lit along one angle — which an elongated pill catches
     * along its long edge and a 48dp circle barely catches at all. 1.dp is the smallest step that
     * stays visible without reading as a plain border, and is the value the detail screens settled
     * on; copy it rather than re-deriving it.
     */
    val GlassRimWidth = 1.dp

    /** How long each card holds before the reel advances on its own. */
    const val CARD_DURATION_MS = 7_500L

    /** The share card holds longer — its bar fills slowly, and then it stays. */
    const val SHARE_CARD_DURATION_MS = 30_000L
}
