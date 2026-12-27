package app.openpulse.data.repository

import app.openpulse.data.db.datasource.LocalDataSource
import app.openpulse.data.extension.getFullDataFromDB
import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.data.model.browse.album.Track
import app.openpulse.domain.data.model.browse.artist.ArtistBrowse
import app.openpulse.domain.data.model.home.Content
import app.openpulse.domain.data.model.personal.HiddenTaste
import app.openpulse.domain.data.model.personal.LearnedTaste
import app.openpulse.domain.data.model.personal.Likings
import app.openpulse.domain.data.model.personal.OpenedPlace
import app.openpulse.domain.data.model.personal.OwnMatches
import app.openpulse.domain.data.model.personal.PersonalMix
import app.openpulse.domain.data.model.personal.PersonalMixKind
import app.openpulse.domain.data.model.personal.PersonalOrder
import app.openpulse.domain.data.model.personal.PersonalShelf
import app.openpulse.domain.data.model.personal.SuggestionReason
import app.openpulse.domain.data.model.personal.VideoLikings
import app.openpulse.domain.data.model.personal.PersonalTasteState
import app.openpulse.domain.data.model.personal.RadioTurn
import app.openpulse.domain.data.model.personal.ShuffleTaste
import app.openpulse.domain.data.model.personal.SmartShuffle
import app.openpulse.domain.data.model.personal.SongTaste
import app.openpulse.domain.data.model.personal.TasteArtist
import app.openpulse.domain.data.model.personal.TasteScore
import app.openpulse.domain.data.model.searchResult.songs.Artist
import app.openpulse.domain.data.model.searchResult.songs.Thumbnail
import app.openpulse.domain.data.model.streams.YouTubeWatchEndpoint.WatchEndpointMusicSupportedConfigs.WatchEndpointMusicConfig.Companion.MUSIC_VIDEO_TYPE_OMV
import app.openpulse.domain.extension.beforeXDays
import app.openpulse.domain.extension.now
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.domain.repository.ArtistRepository
import app.openpulse.domain.repository.PersonalHomeRepository
import app.openpulse.domain.repository.SongRepository
import app.openpulse.domain.utils.MusicVideoType
import app.openpulse.domain.utils.Resource
import app.openpulse.domain.utils.toTrack
import app.openpulse.logger.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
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
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.math.ln
import kotlin.math.pow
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

private const val ORDER_KEY = "personal_order_enabled"
private const val PLACES_KEY = "personal_opened_places"
private const val NEW_MIX_KEY = "personal_new_mix"

/** How many known songs a mix for a time of day takes, and how many new ones go in between. */
private const val MOMENT_KNOWN = 24
private const val MOMENT_FRESH = 16
private const val MOMENT_LEAST_KNOWN = 5
private const val MOMENT_SEEDS = 4
private const val REDISCOVER_SONGS = 30
private const val REDISCOVER_LEAST = 6
private const val NEW_SONGS = 30
private const val NEW_LEAST = 10
private const val NEW_SEEDS = 8
private const val USUAL_PLACES = 6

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

    // Outlives the page that asked: the weekly mix is worth finishing even when nobody waits for it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mixes = HashMap<String, PersonalMix>()
    private val mixLock = Mutex()
    private val weekly = Mutex()
    private var reasons: Map<String, SuggestionReason> = emptyMap()
    private var kept: Pair<TimeMark, Taste>? = null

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
        kept = null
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
        mixLock.withLock { mixes.clear() }
        dataStoreManager.putString(NEW_MIX_KEY, "")
        forgetOpened()
        kept = null
        reasons = emptyMap()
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
                val mixes = async { mixShelf(taste) }
                listOfNotNull(quickPicks.await(), mixes.await()) + similar.awaitAll().filterNotNull().let { rows ->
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
        /** For each part of the day it is now: how much more than usual a song is heard then. */
        val leanings: Map<PersonalMixKind, Map<String, Double>>,
    ) {
        val isEmpty get() = songs.isEmpty() && artists.isEmpty()

        fun allows(track: Track) = track.videoId !in avoided && track.videoId !in resting && track.artists.orEmpty().none { it.id in avoided }
    }

    /** The taste as of a moment ago, for what asks again with every letter typed. */
    private suspend fun recentTaste(): Taste =
        kept?.takeIf { it.first.elapsedNow() < 30.seconds }?.second
            ?: taste().also { kept = TimeSource.Monotonic.markNow() to it }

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
                leanings =
                    PersonalMixKind.momentsAt(now).associateWith { moment ->
                        TasteScore.leanings(plays.filter { it.videoId in entities }, moment, now, state.since)
                    },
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
            explain(
                familiar.associate { it.track.videoId to reasonFor(it, taste) } +
                    freshReasons(fresh, (seeds + extraSeeds).distinct().take(SEEDS).zip(radios), fromArtists, taste),
            )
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
            explain(songCards.mapNotNull { it.videoId }.associateWith { SuggestionReason.SimilarTo(artist.name) })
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

    // ===== The mixes =====

    private suspend fun mixShelf(taste: Taste): PersonalShelf? =
        coroutineScope {
            val moments = PersonalMixKind.momentsAt(now()).map { async { mix(it, taste) } }
            val forgotten = async { mix(PersonalMixKind.REDISCOVER, taste) }
            // New once a week with quite a few questions to YouTube Music: the page does not wait for it.
            val new = scope.async { mix(PersonalMixKind.NEW_FOR_YOU, taste) }
            val found = moments.awaitAll() + withTimeoutOrNull(3.seconds) { new.await() } + forgotten.await()
            found.filterNotNull().ifEmpty { null }?.let { PersonalShelf.Mixes(it) }
        }

    override suspend fun mix(kind: PersonalMixKind): PersonalMix? = withContext(Dispatchers.IO) { mix(kind, taste()) }

    /** The same mix all day, or all week, so what was on the card is what opens. */
    private suspend fun mix(
        kind: PersonalMixKind,
        taste: Taste,
    ): PersonalMix? {
        if (taste.isEmpty) return null
        val today = now().date
        val monday = today.minus(today.dayOfWeek.ordinal, DateTimeUnit.DAY).toString()
        val key = kind.name + if (kind.isMoment) today.toString() else monday
        val mix =
            mixLock.withLock { mixes[key] } ?: when (kind) {
                PersonalMixKind.REDISCOVER -> rediscover(taste, key.hashCode())
                PersonalMixKind.NEW_FOR_YOU -> weekly.withLock { newForYou(taste, monday, key.hashCode()) }
                else -> momentMix(kind, taste, key.hashCode())
            }?.let { tracks -> PersonalMix(kind, tracks) }
                ?.also { mixLock.withLock { mixes[key] = it } }
        // Hidden or skipped again and again since then.
        return mix?.copy(tracks = mix.tracks.filter { it.isWanted(taste) })?.takeIf { it.tracks.isNotEmpty() }
    }

    private fun Track.isWanted(taste: Taste) = videoId !in taste.avoided && artists.orEmpty().none { it.id in taste.avoided }

    private suspend fun momentMix(
        moment: PersonalMixKind,
        taste: Taste,
        seed: Int,
    ): List<Track>? {
        val now = now()
        val leanings = taste.leanings[moment].orEmpty()

        fun leaning(song: KnownSong) = leanings[song.track.videoId] ?: 1.0
        val drawn =
            TasteScore.draw(taste.songs.take(POOL * 3), seed, { it.track.videoId }) { song ->
                song.taste.value * leaning(song).pow(1.5) * TasteScore.rested(song.taste, now)
            }
        val known = TasteScore.atMost(3, drawn) { it.artistIds.firstOrNull() }.take(MOMENT_KNOWN)
        if (known.size < MOMENT_LEAST_KNOWN) return null
        val seeds = TasteScore.atMost(1, known) { it.artistIds.firstOrNull() }.take(MOMENT_SEEDS).map { it.track.videoId }
        val radios = radiosOf(seeds)
        val fresh = TasteScore.atMost(2, unknown(radios, taste)) { it.artists?.firstOrNull()?.id }.take(MOMENT_FRESH)
        explain(
            known.associate { song ->
                song.track.videoId to if (leaning(song) > 1.2) SuggestionReason.FitsMoment(moment) else reasonFor(song, taste)
            } + freshReasons(fresh, seeds.zip(radios), emptyList(), taste),
        )
        // Three songs in five are known ones, so the mix feels like home and still brings something new.
        val tracks = known.map { it.track }.chunked(3).zipLongest(fresh.chunked(2))
        return apart(tracks.notIn(emptyList()), null)
    }

    private fun <T> List<List<T>>.zipLongest(other: List<List<T>>): List<T> =
        (0 until maxOf(size, other.size)).flatMap { getOrNull(it).orEmpty() + other.getOrNull(it).orEmpty() }

    private suspend fun rediscover(
        taste: Taste,
        seed: Int,
    ): List<Track>? {
        val now = now()
        val songs =
            TasteScore
                .atMost(
                    3,
                    TasteScore.draw(taste.songs.filter { TasteScore.forgotten(it.taste, now) }, seed, { it.track.videoId }) { it.taste.lasting },
                ) { it.artistIds.firstOrNull() }
                .take(REDISCOVER_SONGS)
        if (songs.size < REDISCOVER_LEAST) return null
        explain(songs.associate { it.track.videoId to reasonFor(it, taste) })
        return apart(songs.map { it.track }.notIn(emptyList()), null)
    }

    @Serializable
    private class StoredMix(
        val week: String,
        val tracks: List<Track>,
        /** For each song the one it goes with. */
        val because: Map<String, String> = emptyMap(),
    )

    private suspend fun newForYou(
        taste: Taste,
        week: String,
        seed: Int,
    ): List<Track>? {
        val stored =
            dataStoreManager
                .getString(NEW_MIX_KEY)
                .first()
                ?.takeIf { it.isNotEmpty() }
                ?.let { runCatching { json.decodeFromString<StoredMix>(it) }.getOrNull() }
        if (stored?.week == week) {
            explain(stored.because.mapValues { SuggestionReason.GoesWith(it.value) })
            return stored.tracks
        }
        val drawn = TasteScore.draw(taste.songs.take(POOL), seed, { it.track.videoId }) { it.taste.value }
        val seeds = TasteScore.atMost(1, drawn) { it.artistIds.firstOrNull() }.take(NEW_SEEDS).map { it.track.videoId }
        val radios = radiosOf(seeds)
        // Too few answers, offline for one: asked again next time instead of keeping a thin mix all week.
        if (radios.count { it.isNotEmpty() } * 2 < seeds.size) return null
        val tracks =
            TasteScore.atMost(2, unknown(radios, taste)) { it.artists?.firstOrNull()?.id }.take(NEW_SONGS)
        if (tracks.size < NEW_LEAST) return null
        val why = freshReasons(tracks, seeds.zip(radios), emptyList(), taste)
        explain(why)
        val mix = apart(tracks, null)
        dataStoreManager.putString(
            NEW_MIX_KEY,
            json.encodeToString(StoredMix(week, mix, why.mapNotNull { (id, reason) -> (reason as? SuggestionReason.GoesWith)?.let { id to it.title } }.toMap())),
        )
        return mix
    }

    private suspend fun radiosOf(seeds: List<String>): List<List<Track>> =
        coroutineScope { seeds.map { async { related(it).orEmpty() } }.awaitAll() }

    /** Songs from [radios] the listener has never met in any version, what several of them name first. */
    private fun unknown(
        radios: List<List<Track>>,
        taste: Taste,
    ): List<Track> {
        val met = taste.songTastes.keys
        return TasteScore
            .agree(radios, { it.videoId }) { track ->
                if (track.videoId in met || !taste.allows(track)) {
                    0.0
                } else {
                    liftedBy(track.artists?.firstOrNull()?.id?.let { taste.artistScores[it] } ?: 0.0)
                }
            }.notIn(taste.songs.map { it.track })
    }

    // ===== Why it is suggested =====

    override fun reason(videoId: String): SuggestionReason? = reasons[videoId]

    private suspend fun explain(more: Map<String, SuggestionReason>) = mixLock.withLock { reasons = reasons + more }

    private fun reasonFor(
        song: KnownSong,
        taste: Taste,
    ): SuggestionReason {
        val now = now()
        val moment = taste.leanings.entries.firstOrNull { (it.value[song.track.videoId] ?: 0.0) > 1.4 }?.key
        val lastHeard = song.taste.lastHeard
        return when {
            lastHeard != null && TasteScore.forgotten(song.taste, now) -> SuggestionReason.LongAgo(TasteScore.weeksSince(lastHeard, now))
            song.taste.liking >= 3 -> SuggestionReason.HeardOften
            moment != null -> SuggestionReason.FitsMoment(moment)
            else -> SuggestionReason.HeardGladly
        }
    }

    /** A new song is there because of the first radio that names it, or as one of a liked artist's best. */
    private fun freshReasons(
        tracks: List<Track>,
        radios: List<Pair<String, List<Track>>>,
        fromArtists: List<List<Track>>,
        taste: Taste,
    ): Map<String, SuggestionReason> {
        val because = HashMap<String, SuggestionReason>()
        val titles = taste.songs.associate { it.track.videoId to it.track.title } + fromArtists.flatten().associate { it.videoId to it.title }
        radios.forEach { (seed, songs) ->
            val title = titles[seed] ?: return@forEach
            songs.forEach { song -> if (song.videoId !in because) because[song.videoId] = SuggestionReason.GoesWith(title) }
        }
        fromArtists.flatten().forEach { song ->
            song.artists?.firstOrNull()?.name?.let { because[song.videoId] = SuggestionReason.ByArtist(it) }
        }
        return tracks.mapNotNull { track -> because[track.videoId]?.let { track.videoId to it } }.toMap()
    }

    // ===== Search, videos and library =====

    override val orderEnabled: Flow<Boolean> =
        dataStoreManager.getString(ORDER_KEY).map { it != DataStoreManager.FALSE }.distinctUntilChanged()

    override suspend fun setOrderEnabled(enabled: Boolean) =
        dataStoreManager.putString(ORDER_KEY, if (enabled) DataStoreManager.TRUE else DataStoreManager.FALSE)

    override suspend fun ownMatches(query: String): OwnMatches =
        withContext(Dispatchers.IO) {
            if (query.isBlank() || !orderEnabled.first()) return@withContext OwnMatches()
            val taste = recentTaste()
            val found =
                taste.songs.map { it.track }.filter { track ->
                    PersonalOrder.matches(query, track.title + " " + track.artists.orEmpty().joinToString(" ") { it.name })
                }
            OwnMatches(
                artists =
                    taste.artists
                        .filter { PersonalOrder.matches(query, it.name) }
                        .take(2)
                        .map { artist -> artist.copy(thumbnail = artist.thumbnail ?: artists.kept(artist.channelId)?.thumbnails?.lastOrNull()?.url) },
                songs = found.notIn(emptyList()).take(3),
            )
        }

    override suspend fun likings(): Likings? =
        withContext(Dispatchers.IO) {
            if (!orderEnabled.first()) return@withContext null
            val taste = recentTaste()
            // Typed by name, so nothing hidden or skipped is pushed down here, only what is liked goes up.
            if (taste.isEmpty) null else Likings(taste.songTastes.mapValues { it.value.value }, taste.artistScores.filterValues { it > 0 })
        }

    override suspend fun videoLikings(): VideoLikings? =
        withContext(Dispatchers.IO) {
            if (!orderEnabled.first()) return@withContext null
            val now = now()
            val since = state.first().since
            val from = now.beforeXDays(HISTORY_DAYS)
            val plays = (localDataSource.getAllSongPlaysSince(from) + localDataSource.getSongSkipsSince(from)).filter { since == null || it.timestamp >= since }
            val videos =
                plays
                    .map { it.videoId }
                    .distinct()
                    .chunked(IN_CHUNK)
                    .flatMap { localDataSource.getSongByListVideoIdFull(it) }
                    .filter { !MusicVideoType.isAudio(it.videoType) }
                    .associateBy { it.videoId }
            if (videos.isEmpty()) return@withContext null
            val watched = plays.filter { it.videoId in videos }
            val channels =
                TasteScore.artists(
                    songs = TasteScore.songs(watched, emptyMap(), now, since),
                    artistsOf = { videos.getValue(it).channelIds() },
                    picked = emptyList(),
                    followed = emptyList(),
                )
            val byName =
                videos.values
                    .mapNotNull { video ->
                        val score = channels[video.channelIds().firstOrNull()] ?: return@mapNotNull null
                        video.artistName?.firstOrNull()?.lowercase()?.let { it to score }
                    }.toMap()
            VideoLikings(channels + byName, TasteScore.finished(watched))
        }

    private val places: Flow<List<OpenedPlace>> =
        dataStoreManager.getString(PLACES_KEY).distinctUntilChanged().map { stored ->
            stored?.takeIf { it.isNotEmpty() }?.let { runCatching { json.decodeFromString<List<OpenedPlace>>(it) }.getOrNull() }.orEmpty()
        }

    override suspend fun opened(place: OpenedPlace) {
        // Part of the listening history: without that, nothing about opening is kept either.
        if (!orderEnabled.first() || dataStoreManager.localTrackingEnabled.first() != DataStoreManager.TRUE) return
        writes.withLock {
            val before = places.first()
            val after = PersonalOrder.opened(before, place, now())
            if (after != before) dataStoreManager.putString(PLACES_KEY, json.encodeToString(after))
        }
    }

    override val usualPlaces: Flow<List<OpenedPlace>> =
        combine(orderEnabled, places) { enabled, places ->
            if (enabled) PersonalOrder.usualNow(places, now(), USUAL_PLACES) else emptyList()
        }

    override suspend fun forgetOpened() = writes.withLock { dataStoreManager.putString(PLACES_KEY, "") }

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
