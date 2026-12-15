package com.maxrave.kotlinytmusicscraper.extractor

import com.maxrave.kotlinytmusicscraper.models.SongItem
import com.maxrave.kotlinytmusicscraper.models.response.DownloadProgress
import com.maxrave.logger.Logger
import dev.maxrave.pipepipe.extractor.NewPipe
import dev.maxrave.pipepipe.extractor.ServiceList
import dev.maxrave.pipepipe.extractor.services.youtube.YoutubeApiDecoder
import dev.maxrave.pipepipe.extractor.stream.StreamInfo
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read
import kotlin.concurrent.write
import org.schabi.newpipe.extractor.NewPipe as BraveNewPipe
import org.schabi.newpipe.extractor.ServiceList as BraveServiceList
import org.schabi.newpipe.extractor.stream.StreamInfo as BraveStreamInfo

private const val TAG = "Extractor"
private const val LOCAL_TIER = "local"
private const val REMOTE_TIER = "pipepipe.dev"

/** The PipePipe client that asks for the streams with the account's cookie; the default one never does. */
private const val SIGNED_IN_CLIENT = "tv_samsung"

actual class Extractor {
    private var newPipeDownloader = NewPipeDownloaderImpl(proxy = null)
    private var braveNewPipeDownloader = BraveNewPipeDownloaderImpl(proxy = null)
    private val faradayDecoder = FaradayJsDecoder()

    /**
     * The player client and the decoder are global settings of PipePipe. The anonymous tiers may run
     * side by side; the signed-in one needs both settings for itself.
     */
    private val settingsLock = ReentrantReadWriteLock()

    actual fun init() {
        NewPipe.init(newPipeDownloader)
        BraveNewPipe.init(braveNewPipeDownloader)
        YoutubeApiDecoder.setLocalDecoder(faradayDecoder)
    }

    actual fun logIn(cookie: String?) {
        ServiceList.YouTube.tokens = cookie ?: ""
    }

    actual fun newPipePlayer(videoId: String): List<Pair<Int, String>> {
        // Separate attempts on purpose. PipePipe's own local-then-server fallback lives
        // inside a single StreamInfo call and only fires when the local decoder THROWS — but the
        // failure that actually happens is a stale player table, where the signature is well-formed
        // and merely rejected by the CDN. Nothing throws, so the server tier is never asked, and a
        // 403 used to skip straight to BravePipe. Driving the two as separate attempts is what
        // stops that jump.

        settingsLock.read {
            // Tier 1 — ciphers solved locally.
            // Re-registered every time: PipePipe drops the local decoder for good the first time it
            // throws, and the getter is package-private so its state cannot be read from here. Setting
            // it again turns "disabled forever" into "skipped for one track".
            YoutubeApiDecoder.setLocalDecoder(faradayDecoder)
            pipePipeStreams(videoId, LOCAL_TIER)?.let { return it }

            // Tier 2 — same extractor with no local decoder at all, so every challenge is solved at
            // api.pipepipe.dev. This is the tier a 403 from tier 1 must reach.
            //
            // Clearing it is what `setLocalDecoder(null)` does: both call sites read the field and
            // null-check it before use — `decodeBatch` and `getPlayerMetadata` each branch straight to
            // the API path when it is absent (verified in the bytecode of the pinned f8982ca9e7 jar).
            // PipePipe's own `disableLocalDecoder` does exactly this but is private, which is why it
            // cannot simply be called from here.
            YoutubeApiDecoder.setLocalDecoder(null)
            pipePipeStreams(videoId, REMOTE_TIER)?.let { return it }
        }

        // Tier 3 — only with an account: the tiers above ask for the streams anonymously. YouTube can refuse that
        // with "Sign in to confirm you're not a bot" even though the user is signed in. It has to
        // come before BravePipe, whose URLs are not checked and would hide this attempt.
        signedInStreams(videoId)?.let { return it }

        // Tier 4 — a different extractor entirely.
        return braveStreams(videoId)
    }

    actual fun liveHlsUrl(videoId: String): String? {
        // The anonymous tiers of newPipePlayer, in the same order and for the same reasons.
        settingsLock.read {
            YoutubeApiDecoder.setLocalDecoder(faradayDecoder)
            pipePipeLiveHlsUrl(videoId, LOCAL_TIER)?.let { return it }
            YoutubeApiDecoder.setLocalDecoder(null)
            pipePipeLiveHlsUrl(videoId, REMOTE_TIER)?.let { return it }
        }
        return braveLiveHlsUrl(videoId)
    }

    private fun pipePipeLiveHlsUrl(
        videoId: String,
        tier: String,
    ): String? =
        runCatching {
            StreamInfo.getInfo(ServiceList.YouTube, "https://music.youtube.com/watch?v=$videoId").hlsUrl
        }.onFailure {
            Logger.w(TAG, "PipePipe[$tier] live extraction failed for $videoId: ${it.message}")
        }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.also {
                ExtractSource.record(videoId, "PipePipe · $tier · live")
                Logger.d(TAG, "live HLS from PipePipe[$tier] for $videoId")
            }

    private fun braveLiveHlsUrl(videoId: String): String? =
        runCatching {
            BraveStreamInfo.getInfo(BraveServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId").hlsUrl
        }.onFailure {
            Logger.w(TAG, "BravePipe live extraction failed for $videoId: ${it.message}")
        }.getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.also {
                ExtractSource.record(videoId, "BravePipe · live")
                Logger.d(TAG, "live HLS from BravePipe for $videoId")
            }

    /**
     * One PipePipe attempt as the signed-in account. Returns null when nobody is signed in.
     *
     * Only with the local decoder: this client's URLs need one, and the ones api.pipepipe.dev
     * solves for it come back 403.
     */
    private fun signedInStreams(videoId: String): List<Pair<Int, String>>? {
        if (!ServiceList.YouTube.hasTokens()) return null
        return settingsLock.write {
            val anonymousClient = NewPipe.getYoutubePlayerClient()
            NewPipe.setYoutubePlayerClient(SIGNED_IN_CLIENT)
            YoutubeApiDecoder.setLocalDecoder(faradayDecoder)
            try {
                pipePipeStreams(videoId, LOCAL_TIER, signedIn = true)
            } finally {
                NewPipe.setYoutubePlayerClient(anonymousClient)
            }
        }
    }

    /**
     * One PipePipe extraction with whatever decoder is currently registered. Returns null when the
     * attempt produced nothing usable, so the caller moves on to the next tier.
     */
    private fun pipePipeStreams(
        videoId: String,
        tier: String,
        signedIn: Boolean = false,
    ): List<Pair<Int, String>>? {
        val attempt = if (signedIn) "$tier, signed in" else tier
        try {
            val streamInfo =
                StreamInfo.getInfo(ServiceList.YouTube, "https://music.youtube.com/watch?v=$videoId")
            val streamsList = streamInfo.audioStreams + streamInfo.videoStreams + streamInfo.videoOnlyStreams
            val temp =
                streamsList
                    .mapNotNull {
                        (it.itagItem?.id ?: return@mapNotNull null) to it.content
                    }.toMutableList()
            val manifest = streamInfo.dashMpdUrl.takeIf { !it.isNullOrEmpty() } ?: streamInfo.hlsUrl
            if (!manifest.isNullOrEmpty()) temp.add(96 to manifest)
            val pipeResult = temp.toList()
            if (!pipeResult.hasRequiredItags()) {
                Logger.d(TAG, "PipePipe[$attempt] missing required itags for $videoId (got=${pipeResult.map { it.first }})")
                return null
            }
            if (!pipeResult.headCheckRandomStream()) {
                Logger.d(TAG, "PipePipe[$attempt] stream URL HEAD check failed (non 2xx) for $videoId")
                // A rejected URL is the one symptom of a stale player table: the signature is
                // well-formed and still wrong, so nothing threw on the way here. Only the on-device
                // table can go stale, so only that tier is worth invalidating.
                if (tier == LOCAL_TIER) faradayDecoder.invalidate()
                return null
            }
            val label = if (tier == LOCAL_TIER) faradayDecoder.lastOutcomeLabel else REMOTE_TIER
            ExtractSource.record(videoId, if (signedIn) "PipePipe · $label · signed in" else "PipePipe · $label")
            Logger.d(TAG, "extract source=PipePipe[$attempt] itags=${pipeResult.map { it.first }} for $videoId")
            return pipeResult
        } catch (e: Throwable) {
            Logger.w(TAG, "PipePipe[$attempt] extractor failed for $videoId: ${e.message}")
            return null
        }
    }

    private fun braveStreams(videoId: String): List<Pair<Int, String>> =
        runCatching {
            val streamInfo =
                BraveStreamInfo.getInfo(BraveServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
            val streamsList = streamInfo.audioStreams + streamInfo.videoStreams + streamInfo.videoOnlyStreams
            val temp =
                streamsList
                    .mapNotNull {
                        (it.itagItem?.id ?: return@mapNotNull null) to it.content
                    }.toMutableList()
            val manifest = streamInfo.dashMpdUrl.takeIf { !it.isNullOrEmpty() } ?: streamInfo.hlsUrl
            if (!manifest.isNullOrEmpty()) temp.add(96 to manifest)
            ExtractSource.record(videoId, "BravePipe")
            Logger.d(TAG, "extract source=BravePipe itags=${temp.map { it.first }} for $videoId")
            temp.toList()
        }.onFailure {
            Logger.w(TAG, "BravePipe extractor failed for $videoId: ${it.message}")
        }.getOrElse { emptyList() }

    actual fun mergeAudioVideoDownload(filePath: String): DownloadProgress = DownloadProgress.failed("Not supported on JVM")

    actual fun saveAudioWithThumbnail(
        filePath: String,
        track: SongItem,
    ): DownloadProgress = DownloadProgress.AUDIO_DONE
}