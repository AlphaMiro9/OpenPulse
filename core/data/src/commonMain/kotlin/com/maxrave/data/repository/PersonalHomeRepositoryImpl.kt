package com.maxrave.data.repository

import com.maxrave.data.db.datasource.LocalDataSource
import com.maxrave.data.extension.getFullDataFromDB
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.data.model.browse.artist.ArtistBrowse
import com.maxrave.domain.data.model.home.Content
import com.maxrave.domain.data.model.personal.HiddenTaste
import com.maxrave.domain.data.model.personal.LearnedTaste
import com.maxrave.domain.data.model.personal.PersonalShelf
import com.maxrave.domain.data.model.personal.PersonalTasteState
import com.maxrave.domain.data.model.personal.RadioTurn
import com.maxrave.domain.data.model.personal.ShuffleTaste
import com.maxrave.domain.data.model.personal.SmartShuffle
import com.maxrave.domain.data.model.personal.SongTaste
import com.maxrave.domain.data.model.personal.TasteArtist
import com.maxrave.domain.data.model.personal.TasteScore
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.data.model.streams.YouTubeWatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import com.maxrave.domain.extension.beforeXDays
import com.maxrave.domain.extension.now
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.ArtistRepository
import com.maxrave.domain.repository.PersonalHomeRepository
import com.maxrave.domain.repository.SongRepository
import com.maxrave.domain.utils.MusicVideoType
import com.maxrave.domain.utils.Resource
import com.maxrave.domain.utils.toTrack
import com.maxrave.logger.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

private const val TAG = "PersonalHome"
private const val STATE_KEY = "personal_taste_state"
private const val ENABLED_KEY = "personal_home_enabled"

private const val LISTENING_KEY = "personal_listening_enabled"

private const val HISTORY_DAYS = 365
private const val QUICK_PICKS = 24

/** How many of them are known songs: fewer the more the listener enjoys new ones. */
private const val FAMILIAR_MOST = 14
private const val FAMILIAR_LEAST = 6
private const val FORGOTTEN = 2
private const val POOL = 40

/** An artist skipped this often on balance is no longer suggested. */
private const val UNWANTED_ARTIST = -1.0
private const val SEEDS = 5
private const val SIMILAR_ROWS = 3
private const val NEW_RELEASE_ARTISTS = 10
private const val IN_CHUNK = 900

internal class PersonalHomeRepositoryImpl(
    private val localDataSource: LocalDataSource,
    private val dataStoreManager: DataStoreManager,
    private val songRepository: SongRepository,
    private val artistRepository: ArtistRepository,
) : PersonalHomeRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val writes = Mutex()

    // A few requests at a time, so opening the start page does not hit YouTube with twenty at once.
    private val requests = Semaphore(4)
    private val related = Answers<Pair<List<Track>, String?>>()
    private val artists = Answers<ArtistBrowse>()
    private var seed = Random.nextInt()

    override val enabled: Flow<Boolean> =
        dataStoreManager.getString(ENABLED_KEY).map { it != DataStoreManager.FALSE }.distinctUntilChanged()

    override suspend fun setEnabled(enabled: Boolean) =
        dataStoreManager.putString(ENABLED_KEY, if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE)

    override val listeningEnabled: Flow<Boolean> =
        dataStoreManager.getString(LISTENING_KEY).map { it != DataStoreManager.FALSE }.distinctUntilChanged()

    override suspend fun setListeningEnabled(enabled: Boolean) {
        dataStoreManager.putString(LISTENING_KEY, if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE)
        refreshShuffle()
    }

    override suspend fun refreshShuffle() {
        SmartShuffle.taste = if (listeningEnabled.first()) taste().forShuffle() else null
    }

    override val state: Flow<PersonalTasteState> =
        dataStoreManager.getString(STATE_KEY).distinctUntilChanged().map { stored ->
            stored?.let { runCatching { json.decodeFromString<PersonalTasteState>(it) }.getOrNull() } ?: PersonalTasteState()
        }

    private suspend fun update(change: (PersonalTasteState) -> PersonalTasteState) =
        writes.withLock { dataStoreManager.putString(STATE_KEY, json.encodeToString(change(state.first()))) }

    override suspend fun shouldAskForArtists(): Boolean = enabled.first() && !state.first().asked && taste().isEmpty

    override suspend fun saveArtists(artists: List<TasteArtist>) = update { it.copy(picked = artists, asked = true) }

    override suspend fun hide(item: HiddenTaste) {
        update { state ->
            state.copy(
                hidden = state.hidden.filterNot { it.id == item.id } + item,
                picked = state.picked.filterNot { it.channelId == item.id },
            )
        }
        refreshShuffle()
    }

    override suspend fun unhide(id: String) {
        update { state -> state.copy(hidden = state.hidden.filterNot { it.id == id }) }
        refreshShuffle()
    }

    override suspend fun reset() {
        related.clear()
        artists.clear()
        localDataSource.deleteAllSongSkips()
        update { PersonalTasteState(since = now()) }
        refreshShuffle()
    }

    override suspend fun learned(): LearnedTaste =
        withContext(Dispatchers.IO) {
            val taste = taste()
            // A picture we already have: the artist's own, or the cover of their best song.
            val artists =
                taste.artists.take(30).map { artist ->
                    artist.copy(
                        thumbnail =
                            artist.thumbnail
                                ?: artists.kept(artist.channelId)?.thumbnails?.lastOrNull()?.url
                                ?: taste.songs.firstOrNull { artist.channelId in it.artistIds }?.track?.thumbnails?.lastOrNull()?.url,
                    )
                }
            LearnedTaste(artists, taste.songs.take(30).map { it.track })
        }

    override suspend fun shelves(refresh: Boolean): List<PersonalShelf> =
        withContext(Dispatchers.IO) {
            if (!enabled.first()) return@withContext emptyList()
            if (refresh) seed = Random.nextInt()
            val taste = taste()
            if (taste.isEmpty) return@withContext emptyList()
            // The strongest ones, in a different selection each time instead of the same row forever.
            val rowArtists =
                TasteScore
                    .draw(taste.artists.take(SIMILAR_ROWS * 4), seed, { it.channelId }) { taste.artistScores.getValue(it.channelId) }
                    .take(SIMILAR_ROWS)
            coroutineScope {
                val quickPicks = async { quickPicks(taste) }
                val similar = rowArtists.map { async { similarTo(it, taste) } }
                val fresh = async { newReleases(taste) }
                listOfNotNull(quickPicks.await()) + similar.awaitAll().filterNotNull().let { rows ->
                    rows.take(1) + listOfNotNull(fresh.await()) + rows.drop(1)
                }
            }
        }

    // ===== What is known about the listener =====

    private class KnownSong(
        val track: Track,
        val artistIds: List<String>,
        val taste: SongTaste,
    )

    private class Taste(
        val songs: List<KnownSong>,
        val artists: List<TasteArtist>,
        val artistScores: Map<String, Double>,
        /** Songs and artists hidden by the listener or skipped again and again. */
        val avoided: Set<String>,
        /** Skipped today: nowhere on the page until tomorrow. */
        val resting: Set<String>,
        val songTastes: Map<String, SongTaste>,
        val names: Map<String, TasteArtist>,
        val openness: Double,
    ) {
        val isEmpty get() = songs.isEmpty() && artists.isEmpty()

        fun allows(track: Track) = track.videoId !in avoided && track.videoId !in resting && track.artists.orEmpty().none { it.id in avoided }
    }

    private suspend fun taste(): Taste =
        withContext(Dispatchers.IO) {
            val state = state.first()
            val now = now()
            val liked = getFullDataFromDB { limit, offset -> localDataSource.getLikedSongs(limit, offset) }
            val from = now.beforeXDays(HISTORY_DAYS)
            localDataSource.deleteSongSkipsBefore(from)
            val plays = localDataSource.getAllSongPlaysSince(from) + localDataSource.getSongSkipsSince(from)
            val scores =
                TasteScore.songs(
                    plays = plays,
                    likes = liked.associate { it.videoId to it.favoriteAt },
                    now = now,
                    since = state.since,
                )
            val entities =
                scores.keys
                    .chunked(IN_CHUNK)
                    .flatMap { localDataSource.getSongByListVideoIdFull(it) }
                    .filter { it.isMusic() }
                    .associateBy { it.videoId }
            val known = scores.filterKeys { it in entities }
            val followed =
                getFullDataFromDB { limit, offset -> localDataSource.getFollowedArtists(limit, offset) }
                    .map { TasteArtist(it.channelId, it.name, it.thumbnails) }
            val hidden = state.hidden.mapTo(HashSet()) { it.id }
            val artistScores =
                TasteScore.artists(
                    songs = known,
                    artistsOf = { entities.getValue(it).channelIds() },
                    picked = state.picked.map { it.channelId },
                    followed = followed.map { it.channelId },
                )
            val avoided =
                hidden + known.filterValues { it.unwanted }.keys + artistScores.filterValues { it <= UNWANTED_ARTIST }.keys
            val names = HashMap<String, TasteArtist>()
            entities.values.forEach { song ->
                song.artistId.orEmpty().zip(song.artistName.orEmpty()).forEach { (id, name) -> names[id] = TasteArtist(id, name) }
            }
            (followed + state.picked).forEach { names[it.channelId] = it }
            Taste(
                songs =
                    known.entries
                        .filter { it.value.value > 0 }
                        .sortedByDescending { it.value.value }
                        .map { entities.getValue(it.key) }
                        .filter { song -> song.videoId !in avoided && song.channelIds().none { it in avoided } }
                        .mapNotNull { song ->
                            // A row whose artist lists do not match in length cannot be turned into a track.
                            runCatching { KnownSong(song.toTrack(), song.channelIds(), known.getValue(song.videoId)) }.getOrNull()
                        },
                artists =
                    artistScores.entries
                        .filter { it.value > 0 && it.key !in avoided }
                        .sortedByDescending { it.value }
                        .mapNotNull { names[it.key] },
                artistScores = artistScores,
                avoided = avoided,
                resting = known.filterValues { it.lastSkipped != null && TasteScore.rested(it, now) == 0.0 }.keys,
                songTastes = known,
                names = names,
                openness = TasteScore.openness(plays.filter { it.videoId in entities }, state.since),
            )
        }

    private fun SongEntity.channelIds() = artistId.orEmpty().filter { it.startsWith("UC") }

    /** The history also holds podcasts and ordinary videos; neither says anything about music. */
    private fun SongEntity.isMusic() =
        MusicVideoType.isAudio(videoType) || videoType == MUSIC_VIDEO_TYPE_OMV || albumId != null ||
            (liked && !videoType.contains("PODCAST"))

    // ===== While listening =====

    private fun Taste.forShuffle(): ShuffleTaste? {
        if (isEmpty) return null
        val now = now()
        return ShuffleTaste(
            songs =
                songTastes.mapValues { (id, song) ->
                    // Shuffling leaves nothing out, so what does not suit now only moves back.
                    val fits = if (id in avoided) 0.2 else TasteScore.rested(song, now).coerceAtLeast(0.15)
                    (1 + ln(1 + song.value)) * fits
                },
            artists =
                artistScores.entries
                    .mapNotNull { (id, score) ->
                        SmartShuffle.artistKey(names[id]?.name)?.let { it to if (id in avoided) 0.2 else liftedBy(score) }
                    }.toMap(),
        )
    }

    /** Around 1: above for an artist who is liked, below for one who tends to be skipped. */
    private fun liftedBy(artistScore: Double) = if (artistScore >= 0) 1 + ln(1 + artistScore) / 2 else 1 / (1 - artistScore)

    override suspend fun polishRadio(
        tracks: List<Track>,
        queued: List<Track>,
        last: Track?,
    ): List<Track> =
        withContext(Dispatchers.IO) {
            val taste = taste()
            val fitting = tracks.filter { taste.allows(it) }.notIn(queued)
            // A radio that would dry up is worse than one that repeats itself.
            if (fitting.size < minOf(5, tracks.size)) tracks else apart(fitting, last)
        }

    override suspend fun favourite(
        skippedArtists: Set<String>,
        queued: List<Track>,
    ): Track? = withContext(Dispatchers.IO) { favourites(taste(), skippedArtists, queued).firstOrNull() }

    /** Known songs that suit now, in a new order each time, the best liked tending to come first. */
    private fun favourites(
        taste: Taste,
        skippedArtists: Set<String>,
        queued: List<Track>,
    ): List<Track> {
        val now = now()
        val fitting =
            taste.songs.filter { song ->
                song.taste.value >= 0.5 && song.artistIds.none { it in skippedArtists }
            }
        return TasteScore
            .draw(fitting.take(POOL), Random.nextInt(), { it.track.videoId }) { it.taste.value * TasteScore.rested(it.taste, now) }
            .map { it.track }
            .notIn(queued)
    }

    override suspend fun otherDirection(
        skippedArtists: Set<String>,
        queued: List<Track>,
        enjoyed: String?,
    ): RadioTurn? =
        withContext(Dispatchers.IO) {
            val taste = taste()
            val favourites = favourites(taste, skippedArtists, queued)
            // What was enjoyed in this very radio shows the mood best; without it, a favourite does.
            val seed = enjoyed ?: favourites.firstOrNull()?.videoId ?: return@withContext null
            val (songs, continuation) = relatedPage(seed) ?: return@withContext null
            val fresh =
                TasteScore.atMost(
                    2,
                    songs.filter { track ->
                        track.videoId != seed && taste.allows(track) && track.artists.orEmpty().none { it.id in skippedArtists }
                    }.notIn(queued),
                ) { it.artists?.firstOrNull()?.id }
            if (fresh.size < 3) return@withContext null
            // A favourite first to win the listener back, another a few songs on.
            val tracks = favourites.take(1) + fresh.take(3) + favourites.drop(1).take(1) + fresh.drop(3).take(5)
            RadioTurn(apart(tracks.notIn(emptyList()), null), "RDAMVM$seed", continuation)
        }

    /** Album version, single and video are different ids of the same song. */
    private fun Track.song() = title.substringBefore(" (").trim().lowercase() to firstArtist()

    /** Each song once, and none that is [queued] already in any of its versions. */
    private fun List<Track>.notIn(queued: List<Track>): List<Track> {
        val ids = queued.mapTo(HashSet()) { it.videoId }
        val songs = queued.mapTo(HashSet()) { it.song() }
        return filter { ids.add(it.videoId) && songs.add(it.song()) }
    }

    private fun apart(
        tracks: List<Track>,
        last: Track?,
    ) = SmartShuffle.apart(tracks, { it.firstArtist() }, last?.firstArtist())

    private fun Track.firstArtist() = SmartShuffle.artistKey(artists?.firstOrNull()?.name)

    // ===== The shelves =====

    private suspend fun quickPicks(taste: Taste): PersonalShelf? =
        coroutineScope {
            val now = now()
            val drawn =
                TasteScore.draw(taste.songs.take(POOL), seed, { it.track.videoId }) { it.taste.value * TasteScore.rested(it.taste, now) }
            // One or two that were loved once and dropped out of sight.
            val forgotten =
                TasteScore
                    .draw(taste.songs.filter { TasteScore.forgotten(it.taste, now) }, seed, { it.track.videoId }) { it.taste.lasting }
                    .take(FORGOTTEN)
            val share = (FAMILIAR_MOST - (FAMILIAR_MOST - FAMILIAR_LEAST) * taste.openness).roundToInt()
            val familiar = (drawn.take(share - forgotten.size) + forgotten).distinctBy { it.track.videoId }
            // Seeds of different artists, so one favourite does not decide the whole row.
            val seeds = TasteScore.atMost(1, drawn) { it.artistIds.firstOrNull() }.take(SEEDS).map { it.track.videoId }
            // Little heard yet, or artists only just picked: their own best songs stand in as seeds.
            val fromArtists =
                if (seeds.size >= SEEDS) {
                    emptyList()
                } else {
                    taste.artists.take(SEEDS * 2).map { async { artist(it.channelId)?.topSongs().orEmpty() } }.awaitAll()
                }
            val extraSeeds = fromArtists.mapNotNull { it.firstOrNull()?.videoId }
            val radios =
                (seeds + extraSeeds)
                    .distinct()
                    .take(SEEDS)
                    .map { async { related(it).orEmpty() } }
                    .awaitAll()
            val known = taste.songs.mapTo(HashSet()) { it.track.videoId }
            // What several radios name comes first, and more so by an artist who is liked.
            val fresh =
                TasteScore.agree(fromArtists + radios, { it.videoId }) { track ->
                    if (track.videoId in known || !taste.allows(track)) {
                        0.0
                    } else {
                        val artist = track.artists?.firstOrNull()?.id?.let { taste.artistScores[it] } ?: 0.0
                        if (artist >= 0) 1 + ln(1 + artist) else 1 / (1 - artist)
                    }
                }
            // A song's album version, single and video are different ids of the same song.
            val mixed =
                TasteScore.inTurn(listOf(familiar.map { it.track }, fresh)) { it.song() }
            val tracks =
                TasteScore
                    .atMost(3, mixed) { track -> track.artists?.firstOrNull()?.let { it.id ?: it.name } }
                    .take(QUICK_PICKS)
            val cards = tracks.mapNotNull { it.toCard() }
            if (cards.isEmpty()) null else PersonalShelf.QuickPicks(cards)
        }

    private suspend fun similarTo(
        artist: TasteArtist,
        taste: Taste,
    ): PersonalShelf? =
        coroutineScope {
            val page = artist(artist.channelId) ?: return@coroutineScope null
            val alike =
                page.related
                    ?.results
                    .orEmpty()
                    .filter { it.browseId.startsWith("UC") && it.browseId !in taste.avoided }
            val songSeed = page.songs?.results?.firstOrNull()?.videoId
            val songs = async { songSeed?.let { related(it) }.orEmpty() }
            val albums =
                alike.take(3).map { other ->
                    async {
                        artist(other.browseId)?.albums?.results?.firstOrNull()?.let {
                            albumCard(it.browseId, it.title, it.thumbnails, other.title, it.year)
                        }
                    }
                }
            val songCards =
                TasteScore
                    .atMost(
                        2,
                        songs.await().filter { track ->
                            taste.allows(track) && track.artists.orEmpty().none { it.id == artist.channelId }
                        },
                    ) { track -> track.artists?.firstOrNull()?.id }
                    .take(10)
                    .mapNotNull { it.toCard() }
            val artistCards = alike.take(6).map { artistCard(it.browseId, it.title, it.thumbnails) }
            val cards = TasteScore.inTurn(listOf(songCards, artistCards, albums.awaitAll().filterNotNull())) { it.videoId ?: it.browseId ?: it }
            if (cards.size < 4) null else PersonalShelf.SimilarTo(artist.copy(thumbnail = page.thumbnails?.lastOrNull()?.url), cards)
        }

    private suspend fun newReleases(taste: Taste): PersonalShelf? =
        coroutineScope {
            val today = now()
            // Early in the year last year's releases are still the new ones.
            val from = if (today.monthNumber <= 2) today.year - 1 else today.year
            val perArtist =
                taste.artists
                    .take(NEW_RELEASE_ARTISTS)
                    .map { artist ->
                        async {
                            val page = artist(artist.channelId) ?: return@async emptyList()
                            val albums = page.albums?.results.orEmpty().map { albumCard(it.browseId, it.title, it.thumbnails, artist.name, it.year) to it.year }
                            val singles = page.singles?.results.orEmpty().map { albumCard(it.browseId, it.title, it.thumbnails, artist.name, it.year) to it.year }
                            (albums + singles)
                                .mapNotNull { (card, year) -> YEAR.find(year)?.value?.toInt()?.let { card to it } }
                                .filter { it.second >= from }
                                .sortedByDescending { it.second }
                                .take(3)
                                .map { it.first }
                        }
                    }.awaitAll()
            val cards = TasteScore.inTurn(perArtist) { it.browseId ?: it }.take(20)
            if (cards.isEmpty()) null else PersonalShelf.NewFromArtists(cards)
        }

    // ===== YouTube Music, asked about one song or one artist at a time =====

    private suspend fun related(videoId: String): List<Track>? = relatedPage(videoId)?.first

    /** What goes with a song, and where that radio goes on. */
    private suspend fun relatedPage(videoId: String): Pair<List<Track>, String?>? =
        related.get(videoId) {
            request { songRepository.getRelatedData(videoId).firstOrNull() }?.let { answer ->
                (answer as? Resource.Success)?.data?.let { (tracks, continuation) ->
                    tracks.filter { !it.artists.isNullOrEmpty() } to continuation
                }
            }
        }

    private suspend fun artist(channelId: String): ArtistBrowse? =
        artists.get(channelId) {
            (request { artistRepository.getArtistData(channelId).firstOrNull() } as? Resource.Success)?.data
        }

    private suspend fun <T> request(block: suspend () -> T?): T? =
        requests.withPermit { withTimeoutOrNull(6.seconds) { block() } }
            .also { if (it == null) Logger.w(TAG, "no answer from YouTube Music") }

    private fun ArtistBrowse.topSongs(): List<Track> = songs?.results.orEmpty().map { it.toTrack() }

    private fun Track.toCard(): Content? {
        val cover = thumbnails?.lastOrNull() ?: return null
        return Content(
            album = album,
            artists = artists,
            description = null,
            isExplicit = isExplicit,
            playlistId = null,
            browseId = null,
            thumbnails = listOf(cover),
            title = title,
            videoId = videoId,
            views = null,
            durationSeconds = durationSeconds,
            videoType = videoType,
        )
    }

    private fun albumCard(
        browseId: String,
        title: String,
        thumbnails: List<Thumbnail>,
        artist: String,
        year: String,
    ) = card(browseId, title, thumbnails, listOfNotNull(artist, YEAR.find(year)?.value).joinToString(" • "), listOf(Artist(null, artist)))

    private fun artistCard(
        channelId: String,
        name: String,
        thumbnails: List<Thumbnail>,
    ) = card(channelId, name, thumbnails, null, null)

    private fun card(
        browseId: String,
        title: String,
        thumbnails: List<Thumbnail>,
        description: String?,
        artists: List<Artist>?,
    ) = Content(
        album = null,
        artists = artists,
        description = description,
        isExplicit = false,
        playlistId = null,
        browseId = browseId,
        thumbnails = thumbnails,
        title = title,
        videoId = null,
        views = null,
    )

    /** Answers kept in memory for a while, so going back to the start page asks nothing again. */
    private class Answers<T : Any> {
        private val kept = LinkedHashMap<String, Pair<TimeMark, T>>()
        private val lock = Mutex()

        suspend fun get(
            key: String,
            ask: suspend () -> T?,
        ): T? {
            kept(key)?.let { return it }
            val answer = ask() ?: return null
            lock.withLock {
                kept[key] = TimeSource.Monotonic.markNow() to answer
                if (kept.size > 100) kept.remove(kept.keys.first())
            }
            return answer
        }

        suspend fun kept(key: String): T? = lock.withLock { kept[key]?.takeIf { it.first.elapsedNow() < 6.hours }?.second }

        suspend fun clear() = lock.withLock { kept.clear() }
    }

    private companion object {
        val YEAR = Regex("""\b(19|20)\d{2}\b""")
    }
}
