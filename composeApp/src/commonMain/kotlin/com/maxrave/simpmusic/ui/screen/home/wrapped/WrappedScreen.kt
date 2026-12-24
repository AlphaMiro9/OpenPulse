package com.maxrave.simpmusic.ui.screen.home.wrapped

import androidx.compose.animation.core.withInfiniteAnimationFrameMillis
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.kyant.backdrop.highlight.Highlight
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.saveImageToDevice
import com.maxrave.simpmusic.expect.shareImage
import com.maxrave.simpmusic.expect.ui.PlatformBackdrop
import com.maxrave.simpmusic.expect.ui.layerBackdrop
import com.maxrave.simpmusic.expect.ui.rememberBackdrop
import com.maxrave.simpmusic.expect.ui.rememberSaveImagePermission
import com.maxrave.simpmusic.expect.ui.toPngByteArray
import com.maxrave.simpmusic.extension.LeftToRight
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.LiquidGlassIconButton
import com.maxrave.simpmusic.ui.component.capture.CaptureController
import com.maxrave.simpmusic.ui.component.capture.capturable
import com.maxrave.simpmusic.ui.component.capture.rememberCaptureController
import com.maxrave.simpmusic.ui.component.liquidGlass
import com.maxrave.simpmusic.ui.icon.Close
import com.maxrave.simpmusic.ui.icon.Share
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.VolumeOff
import com.maxrave.simpmusic.ui.icon.VolumeUp
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedBiggestDayCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedClockCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedDecadesCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedEyebrow
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedMinutesCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedOpeningCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedShareCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedTopAlbumsCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedTopArtistsCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedTopTracksCard
import com.maxrave.simpmusic.ui.screen.home.wrapped.cards.WrappedTypeCard
import com.maxrave.simpmusic.viewModel.WrappedCard
import com.maxrave.simpmusic.viewModel.WrappedUiState
import com.maxrave.simpmusic.viewModel.WrappedViewModel
import com.maxrave.simpmusic.viewModel.WrappedYear
import kotlin.random.Random
import kotlinx.coroutines.launch
import multiplatform.network.cmptoast.ToastGravity
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_wrapped_discord_done
import simpmusic.composeapp.generated.resources.op_wrapped_discord_failed
import simpmusic.composeapp.generated.resources.op_wrapped_playlist_done
import simpmusic.composeapp.generated.resources.op_wrapped_playlist_name
import simpmusic.composeapp.generated.resources.share_lyrics_permission_denied
import simpmusic.composeapp.generated.resources.share_lyrics_save_failed
import simpmusic.composeapp.generated.resources.share_lyrics_saved
import simpmusic.composeapp.generated.resources.share_lyrics_saved_desktop
import simpmusic.composeapp.generated.resources.share_lyrics_share_failed
import simpmusic.composeapp.generated.resources.wrapped_share
import simpmusic.composeapp.generated.resources.wrapped_tap_to_begin
import simpmusic.composeapp.generated.resources.wrapped_tap_to_continue
import simpmusic.composeapp.generated.resources.wrapped_year

/**
 * SimpMusic Wrapped: the year told as a story reel.
 *
 * The screen is a shell around cards it does not draw. Everything constant lives here — the
 * progress segments, the year label, the close button, the footer, the timer, the capture — and
 * each card fills the slot between them and does nothing else. That split is what lets ten cards
 * be written to ten different layouts without ten copies of the chrome drifting apart.
 *
 * Nothing here names a colour or builds a text style. Each card runs inside its [WrappedCardTheme],
 * and every surface the shell draws is one of the app's own components.
 */
@Composable
fun WrappedScreen(
    navController: NavController,
    hideNavBar: () -> Unit,
    showNavBar: () -> Unit,
    year: Int? = null,
    wrappedViewModel: WrappedViewModel = koinViewModel(),
) {
    // Before the state is collected, so the reel never starts on another year.
    remember(year) { wrappedViewModel.open(year) }
    val state by wrappedViewModel.uiState.collectAsStateWithLifecycle()
    val canSendToDiscord by wrappedViewModel.canSendToDiscord.collectAsStateWithLifecycle()

    // Once only: a second tap while the reel slides out would also close the page underneath it.
    var closed by remember { mutableStateOf(false) }
    val close = {
        if (!closed) {
            closed = true
            navController.navigateUp()
        }
    }

    // The reel is a takeover, the way the fullscreen player is: the bottom bar would sit across
    // the footer's own hint and share pill, and the mini player rides in the same slot. Restoring
    // it on dispose rather than on the close button covers leaving by the system back gesture too.
    DisposableEffect(Unit) {
        hideNavBar()
        onDispose { showNavBar() }
    }

    WrappedCardTheme(WrappedCard.OPENING) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
        ) {
            when (val current = state) {
                is WrappedUiState.Loading -> CenterLoadingBox(modifier = Modifier.fillMaxSize())

                is WrappedUiState.NotEnoughData ->
                    WrappedFrame(onClose = close) {
                        WrappedNotEnoughDataScreen(
                            state = current,
                            onBack = close,
                        )
                    }

                is WrappedUiState.Ready ->
                    WrappedReel(
                        wrapped = current.wrapped,
                        onClose = close,
                        onSavePlaylist = { title, message -> wrappedViewModel.saveTopSongs(current.wrapped.year, title, message) },
                        sendToDiscord = if (canSendToDiscord) wrappedViewModel::sendToDiscord else null,
                    )
            }
        }
    }
}

/**
 * The reel itself.
 *
 * The pager is the only place the current card is recorded. The timer does not keep an index of
 * its own — it is keyed on [androidx.compose.foundation.pager.PagerState.currentPage] and restarts
 * whenever that moves, so a swipe, a tap and an expiring timer all reach the same card by the same
 * route. Two counters here would drift the moment a swipe and a timeout landed in the same frame.
 */
@Composable
private fun WrappedReel(
    wrapped: WrappedYear,
    onClose: () -> Unit,
    onSavePlaylist: (title: String, savedMessage: String) -> Unit,
    sendToDiscord: (suspend (ByteArray) -> Boolean)?,
) {
    val cards = remember(wrapped) { wrapped.cards }
    val pagerState = rememberPagerState(pageCount = { cards.size })
    val scope = rememberCoroutineScope()

    val page = pagerState.currentPage
    val isShareCard = cards[page] == WrappedCard.SHARE

    // How far through the current card's hold we are, 0..1. Held as a float state and read only
    // inside the segment's progress lambda, so sixty writes a second repaint three pixels of bar
    // instead of recomposing the card on top of them.
    var progress by remember { mutableFloatStateOf(0f) }

    // Set for as long as a finger is down anywhere on the reel. A press pauses; the release
    // resumes. This is the gesture people already expect from every story UI they use.
    var pressed by remember { mutableStateOf(false) }

    // Set while a save or a share is in flight, which also freezes the timer: the reel advancing
    // underneath a share sheet would hand the next card's image to whatever the user picked.
    var busy by remember { mutableStateOf(false) }

    // One for each card: the pager keeps neighbours alive, and two cards on one controller draw into
    // the same layer, which puts one card's picture on the other.
    val captureControllers = cards.map { key(it) { rememberCaptureController() } }
    val share = rememberWrappedShare(wrapped, captureControllers[page], sendToDiscord) { busy = it }
    val playlistTitle = stringResource(Res.string.op_wrapped_playlist_name, wrapped.year.toString())
    val playlistSaved = stringResource(Res.string.op_wrapped_playlist_done)
    val music = rememberWrappedMusic(wrapped)

    // What the close button and the share pill refract. The SOURCE is the card layer below; the
    // two glass surfaces are its SIBLINGS, never its children — nesting a glass surface inside the
    // layer it samples is the render-feedback loop that kills the RuntimeShader. The ground colour
    // is handed to the backdrop itself rather than painted into the source, so the chrome still has
    // something to refract over the header strip, which no card reaches.
    val backdrop = rememberBackdrop(WrappedColors.Ground)

    /**
     * The one way the reel moves. Past the last card is not a page — it is the end of the story,
     * and the reel closes rather than sitting on a card with nothing after it.
     */
    fun goTo(target: Int) {
        when {
            target < 0 -> Unit
            target >= cards.size -> onClose()
            else -> scope.launch { pagerState.animateScrollToPage(target) }
        }
    }

    LaunchedEffect(page, cards) {
        progress = 0f
        val holdMs = if (cards[page] == WrappedCard.SHARE) WrappedTokens.SHARE_CARD_DURATION_MS else WrappedTokens.CARD_DURATION_MS
        var elapsed = 0L
        var lastFrame = 0L
        while (elapsed < holdMs) {
            withInfiniteAnimationFrameMillis { frame ->
                // Frozen time still moves the clock forward, it just does not count: taking the
                // delta from the previous frame regardless is what stops a long press from
                // banking a second's worth of progress and consuming the card on release.
                val delta = if (lastFrame == 0L) 0L else frame - lastFrame
                lastFrame = frame
                if (!pressed && !busy && !pagerState.isScrollInProgress) elapsed += delta
            }
            progress = (elapsed.toFloat() / holdMs).coerceIn(0f, 1f)
        }
        // The last card stays until it is closed: it is the one people save and send.
        if (cards[page] != WrappedCard.SHARE) goTo(page + 1)
    }

    WrappedFrame(
        onPrevious = { goTo(pagerState.targetPage - 1) },
        onNext = { goTo(pagerState.targetPage + 1) },
        onClose = onClose,
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxSize()
                    .pointerInput(cards) {
                        detectTapGestures(
                            onPress = {
                                pressed = true
                                // Returns on the finger lifting AND on the gesture being cancelled —
                                // which is what a drag the pager took over looks like from here — so
                                // the reel can never be left paused with nothing holding it.
                                tryAwaitRelease()
                                pressed = false
                            },
                            // Deliberately empty, and deliberately not absent: supplying it at all is
                            // what makes detectTapGestures treat a long press as its own gesture. With
                            // it null, holding and then releasing arrives as an ordinary tap and the
                            // card the user was pausing to read advances the instant they let go.
                            onLongPress = { },
                            onTap = { offset ->
                                // targetPage, not currentPage: a second tap during the first tap's
                                // animation must step past where that one is going, not re-issue it.
                                val from = pagerState.targetPage
                                goTo(if (offset.x > size.width / 2f) from + 1 else from - 1)
                            },
                        )
                    },
        ) {
            // Everything the glass samples. matchParentSize, so it takes part in no measurement and the
            // chrome above it is laid out against the reel's own bounds.
            Box(modifier = Modifier.matchParentSize().layerBackdrop(backdrop)) {
                // Pages reach over the whole reel, so their ground runs under the header and the footer;
                // each slot keeps its own content clear of both.
                Box(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    // Cards run left-to-right, matching the progress segments and the tap zones (the
                    // right half goes forward); each card keeps the reading direction for its text.
                    val readingDirection = LocalLayoutDirection.current
                    LeftToRight {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxSize(),
                            key = { cards[it].name },
                        ) { index ->
                            CompositionLocalProvider(LocalLayoutDirection provides readingDirection) {
                                WrappedCardTheme(cards[index], onStage = pagerState.settledPage == index) {
                                    WrappedCardSlot(
                                        card = cards[index],
                                        wrapped = wrapped,
                                        captureController = captureControllers[index],
                                        onSave = share.onSave,
                                        onShare = share.onShare,
                                        onSavePlaylist = { onSavePlaylist(playlistTitle, playlistSaved) },
                                        onDiscord = share.onDiscord,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            WrappedHeader(
                year = wrapped.year,
                cardCount = cards.size,
                currentCard = page,
                progress = { progress },
                backdrop = backdrop,
                isPlaying = music.isPlaying,
                onToggleMusic = music.onToggle,
                onClose = onClose,
                modifier = Modifier.align(Alignment.TopCenter),
            )

            WrappedFooter(
                isFirstCard = page == 0,
                // The share card carries its own Save and Share, so the footer stands down entirely
                // there rather than offering a third button and a hint to tap past the thing the user
                // was just invited to act on.
                showActions = !isShareCard,
                backdrop = backdrop,
                onShare = share.onShare,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * One page of the reel.
 *
 * The capture region is the card, never the shell: an image with a progress bar and a close button
 * printed in it is not the card the user meant to send. The share card is the exception, and the
 * reason is the same rule applied one level in — its own Save and Share pills sit inside its slot,
 * so the capture is handed to the poster it draws rather than to the whole page.
 */
@Composable
private fun WrappedCardSlot(
    card: WrappedCard,
    wrapped: WrappedYear,
    captureController: CaptureController,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onSavePlaylist: () -> Unit,
    onDiscord: (() -> Unit)?,
) {
    val isShareCard = card == WrappedCard.SHARE
    val capture = Modifier.capturable(captureController)
    val slot =
        Modifier
            .fillMaxSize()
            // The share card owns the footer band as well, and gets it here rather than from the
            // pager's box so no other page changes size when it arrives. The footer draws nothing
            // over it, so its Save and Share pills land where every other card's footer row sits.
            // Applied BEFORE capture, so it sees the slot's real bounds — after
            // it, a captured card would carry 74dp of empty ground along the bottom.
            .windowInsetsPadding(WindowInsets.systemBars)
            .padding(top = WrappedTokens.HeaderHeight, bottom = if (isShareCard) 0.dp else WrappedTokens.FooterHeight)
            .then(if (isShareCard) Modifier else capture)

    when (card) {
        WrappedCard.OPENING -> WrappedOpeningCard(wrapped = wrapped, modifier = slot)
        WrappedCard.MINUTES -> WrappedMinutesCard(wrapped = wrapped, modifier = slot)
        WrappedCard.TOP_TRACKS -> WrappedTopTracksCard(wrapped = wrapped, modifier = slot)
        WrappedCard.TOP_ARTISTS -> WrappedTopArtistsCard(wrapped = wrapped, modifier = slot)
        WrappedCard.TOP_ALBUMS -> WrappedTopAlbumsCard(wrapped = wrapped, modifier = slot)
        WrappedCard.CLOCK -> WrappedClockCard(wrapped = wrapped, modifier = slot)
        WrappedCard.BIGGEST_DAY -> WrappedBiggestDayCard(wrapped = wrapped, modifier = slot)
        WrappedCard.TYPE -> WrappedTypeCard(wrapped = wrapped, modifier = slot)
        WrappedCard.DECADES -> WrappedDecadesCard(wrapped = wrapped, modifier = slot)
        WrappedCard.SHARE ->
            WrappedShareCard(
                wrapped = wrapped,
                onSave = onSave,
                onShare = onShare,
                onSavePlaylist = onSavePlaylist,
                onDiscord = onDiscord,
                modifier = slot,
                posterModifier = capture,
            )
    }
}

/** Progress segments, the year, and the way out. */
@Composable
private fun WrappedHeader(
    year: Int,
    cardCount: Int,
    currentCard: Int,
    progress: () -> Float,
    backdrop: PlatformBackdrop,
    isPlaying: Boolean,
    onToggleMusic: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .height(WrappedTokens.HeaderHeight),
    ) {
        Spacer(modifier = Modifier.height(SEGMENT_TOP_INSET))
        LeftToRight {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(WrappedTokens.SegmentGap),
            ) {
                repeat(cardCount) { index ->
                    // A real progress indicator rather than a hand-drawn rect, and the same one for all
                    // three states — a spent card is simply a full one. The fraction is read inside the
                    // indicator's own draw, so the sixty writes a second the timer makes never reach
                    // composition; the gap and the stop indicator are turned off because at 3dp they
                    // are the whole segment rather than a detail of it.
                    LinearProgressIndicator(
                        progress = {
                            when {
                                index < currentCard -> 1f
                                index == currentCard -> progress().coerceIn(0f, 1f)
                                else -> 0f
                            }
                        },
                        color = MaterialTheme.colorScheme.onSurface,
                        trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = SEGMENT_TRACK_ALPHA),
                        strokeCap = StrokeCap.Round,
                        gapSize = 0.dp,
                        drawStopIndicator = {},
                        modifier =
                            Modifier
                                .weight(1f)
                                .height(WrappedTokens.SegmentHeight),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(SEGMENT_BOTTOM_INSET))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(CLOSE_BUTTON_SIZE),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The reel's eyebrow, drawn by the cards' own composable rather than restyled here.
            // Matching it by hand is what let the header and the cards drift a scale step apart
            // once already; one definition cannot. `wrapped_year` is rendered nowhere but Wrapped,
            // which is the condition for uppercasing a translated string in code at all.
            WrappedEyebrow(
                text = stringResource(Res.string.wrapped_year, year.toString()),
                modifier = Modifier.weight(1f),
            )
            LiquidGlassIconButton(
                backdrop = backdrop,
                imageVector = if (isPlaying) SimpIcons.VolumeUp else SimpIcons.VolumeOff,
                tint = MaterialTheme.colorScheme.onSurface,
                highlight = Highlight(width = WrappedTokens.GlassRimWidth),
                modifier = Modifier.size(CLOSE_BUTTON_SIZE),
                onClick = onToggleMusic,
            )
            Spacer(modifier = Modifier.width(8.dp))
            LiquidGlassIconButton(
                backdrop = backdrop,
                imageVector = SimpIcons.Close,
                tint = MaterialTheme.colorScheme.onSurface,
                // Round buttons need the rim named: Highlight's default is a DIRECTIONAL sweep that
                // an elongated pill catches along its long edge and a circle barely catches at all.
                highlight = Highlight(width = WrappedTokens.GlassRimWidth),
                modifier = Modifier.size(CLOSE_BUTTON_SIZE),
                onClick = onClose,
            )
        }
    }
}

/** The hint on the left, the way to send this card on the right. */
@Composable
private fun WrappedFooter(
    isFirstCard: Boolean,
    showActions: Boolean,
    backdrop: PlatformBackdrop,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!showActions) return

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.systemBars)
                .height(WrappedTokens.FooterHeight)
                // The row is not centred in the band: the artboard hangs the pill from the top of
                // it with 34dp underneath, which leaves the 40dp pill filling the remainder
                // exactly. Centring it instead drops everything 17dp and closes that gap.
                .padding(start = 24.dp, end = 24.dp, bottom = 34.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text =
                stringResource(
                    if (isFirstCard) Res.string.wrapped_tap_to_begin else Res.string.wrapped_tap_to_continue,
                ),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        // The same glass pill the Analytics day-range trigger is: liquidGlass for the surface, then
        // clip + clickable so the ripple and the hit target follow the same shape. Highlight is left
        // at its directional default here — an elongated pill is exactly the geometry that catches
        // the sweep along its long edge, which is what makes it read as glass rather than as a rim.
        Row(
            modifier =
                Modifier
                    .height(SHARE_PILL_HEIGHT)
                    .liquidGlass(backdrop, RoundedCornerShape(SHARE_PILL_HEIGHT / 2))
                    .clip(RoundedCornerShape(SHARE_PILL_HEIGHT / 2))
                    .clickable(onClick = onShare)
                    .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = SimpIcons.Share,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(15.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(Res.string.wrapped_share),
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

/** The two things the reel can do with the card that is on screen. */
private class WrappedShareActions(
    val onSave: () -> Unit,
    val onShare: () -> Unit,
    /** Null without a Discord login. */
    val onDiscord: (() -> Unit)?,
)

/**
 * Save and share, wired to whichever node currently holds [captureController].
 *
 * Follows [com.maxrave.simpmusic.ui.component.lyrics.ShareLyricsSheet] rather than inventing a
 * second pipeline: the same controller, the same permission gate, the same five result strings —
 * a Wrapped card and a lyric card end up in the same place by the same route, so they say the same
 * thing when they get there.
 */
@Composable
private fun rememberWrappedShare(
    wrapped: WrappedYear,
    captureController: CaptureController,
    sendToDiscord: (suspend (ByteArray) -> Boolean)?,
    onBusy: (Boolean) -> Unit,
): WrappedShareActions {
    val scope = rememberCoroutineScope()

    val savedMessage =
        stringResource(
            if (getPlatform() == Platform.Desktop) Res.string.share_lyrics_saved_desktop else Res.string.share_lyrics_saved,
        )
    val saveFailedMessage = stringResource(Res.string.share_lyrics_save_failed)
    val shareFailedMessage = stringResource(Res.string.share_lyrics_share_failed)
    val permissionDeniedMessage = stringResource(Res.string.share_lyrics_permission_denied)
    val discordSentMessage = stringResource(Res.string.op_wrapped_discord_done)
    val discordFailedMessage = stringResource(Res.string.op_wrapped_discord_failed)
    val chooserTitle = stringResource(Res.string.wrapped_year, wrapped.year.toString())

    // Random suffix for the same reason the lyric card carries one: saving two cards from the same
    // reel must not silently overwrite the first.
    val fileName =
        remember(wrapped.year) {
            "OpenPulse_Wrapped_${wrapped.year}_${Random.nextInt(100_000, 999_999)}.png"
        }

    // Only saving can be refused; sharing goes through the app's own cache and needs nothing. On
    // Android 10 and up, and on Desktop, this grants without a dialog.
    val savePermission =
        rememberSaveImagePermission { granted ->
            if (!granted) {
                showToast(permissionDeniedMessage, ToastGravity.Bottom)
                onBusy(false)
                return@rememberSaveImagePermission
            }
            scope.launch {
                val bytes = captureController.captureAsync().await().toPngByteArray()
                val ok = bytes != null && saveImageToDevice(bytes, fileName)
                showToast(if (ok) savedMessage else saveFailedMessage, ToastGravity.Bottom)
                onBusy(false)
            }
        }

    return remember(savePermission, captureController, fileName, chooserTitle, shareFailedMessage, sendToDiscord) {
        WrappedShareActions(
            onSave = {
                onBusy(true)
                // The save itself lives in the permission callback, which always fires exactly
                // once, so busy is cleared on every path out of it.
                savePermission.requestIfNeeded()
            },
            onShare = {
                onBusy(true)
                scope.launch {
                    val bytes = captureController.captureAsync().await().toPngByteArray()
                    val ok = bytes != null && shareImage(bytes, fileName, chooserTitle)
                    if (!ok) showToast(shareFailedMessage, ToastGravity.Bottom)
                    onBusy(false)
                }
            },
            onDiscord =
                sendToDiscord?.let { send ->
                    {
                        onBusy(true)
                        scope.launch {
                            val bytes = captureController.captureAsync().await().toPngByteArray()
                            val ok = bytes != null && send(bytes)
                            showToast(if (ok) discordSentMessage else discordFailedMessage, ToastGravity.Bottom)
                            onBusy(false)
                        }
                    }
                },
        )
    }
}

/**
 * The header's own rhythm, and it has to add up.
 *
 * 12 + 3 + 9 + 48 is exactly [WrappedTokens.HeaderHeight], which the card slot is also offset by —
 * a taller close button here would be clipped rather than pushing the cards down. 48dp is the size
 * the app's other glass buttons are, and is not free to change: the icon button inside expands to
 * the platform minimum touch target, so a smaller container crops its own ripple.
 */
private val SEGMENT_TOP_INSET = 12.dp
private val SEGMENT_BOTTOM_INSET = 9.dp
private val CLOSE_BUTTON_SIZE = 48.dp

/** Matches the footer band's 40dp remainder after its 34dp bottom inset. */
private val SHARE_PILL_HEIGHT = 40.dp

/** Spent and unspent segments are the same ink; the unspent ones are simply held back. */
private const val SEGMENT_TRACK_ALPHA = 0.24f
