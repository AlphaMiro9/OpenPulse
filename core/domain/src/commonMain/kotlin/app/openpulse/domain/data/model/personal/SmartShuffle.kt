package app.openpulse.domain.data.model.personal

import app.openpulse.domain.data.entities.SongEntity
import app.openpulse.domain.data.model.browse.album.Track
import kotlin.concurrent.Volatile
import kotlin.math.ln
import kotlin.random.Random

/** How early songs and artists tend to come when shuffling; 1 is a song nothing is known about. */
class ShuffleTaste(
    val songs: Map<String, Double>,
    /** By name, as [SmartShuffle.artistKey] writes it: the player's queue knows no channel ids. */
    val artists: Map<String, Double>,
)

/**
 * Shuffling that knows the listener: favourites tend to come early, what was heard just now or keeps
 * being skipped comes late, and an artist never follows themselves while there is another choice.
 * Every song still gets its turn exactly once, and no two shuffles are alike.
 *
 * The players shuffle synchronously, so what is known is kept ready here instead of being looked up.
 */
object SmartShuffle {
    /** Null while switched off or nothing is known: then this is a plain shuffle. */
    @Volatile
    var taste: ShuffleTaste? = null

    /** [after] is the artist playing now, who should not come first again. */
    fun <T> order(
        items: List<T>,
        id: (T) -> String?,
        artist: (T) -> String?,
        after: String? = null,
        random: Random = Random,
    ): List<T> {
        val taste = taste ?: return items.shuffled(random)
        val drawn =
            items
                .map { item ->
                    val weight = taste.songs[id(item)] ?: taste.artists[artistKey(artist(item))] ?: 1.0
                    item to ln(random.nextDouble().coerceAtLeast(1e-12)) / weight.coerceAtLeast(0.01)
                }.sortedByDescending { it.second }
                .map { it.first }
        return apart(drawn, { artistKey(artist(it)) }, artistKey(after))
    }

    /**
     * Keeps entries of one [group] from following each other, changing the order as little as that
     * takes. An entry without a group fits anywhere.
     */
    fun <T> apart(
        items: List<T>,
        group: (T) -> String?,
        after: String? = null,
    ): List<T> {
        val left = items.mapTo(ArrayList(items.size)) { it to group(it) }
        val counts = HashMap<String, Int>()
        left.forEach { (_, name) -> if (name != null) counts[name] = (counts[name] ?: 0) + 1 }
        val result = ArrayList<T>(items.size)
        var last = after
        while (left.isNotEmpty()) {
            // An artist with more than half of what is left has to come now, or they end up in a row.
            val crowded = counts.entries.firstOrNull { it.value * 2 > left.size && it.key != last }?.key
            val at =
                left
                    .indexOfFirst { (_, name) -> if (crowded != null) name == crowded else name == null || name != last }
                    .coerceAtLeast(0)
            val (item, name) = left.removeAt(at)
            if (name != null) counts[name] = counts.getValue(name) - 1
            result += item
            last = name
        }
        return result
    }

    /** The first of the credited artists, however the names are joined. */
    fun artistKey(names: String?): String? =
        names
            ?.substringBefore(',')
            ?.substringBefore(" & ")
            ?.trim()
            ?.lowercase()
            ?.takeIf { it.isNotEmpty() }
}

fun List<Track>.smartShuffled(): List<Track> = SmartShuffle.order(this, { it.videoId }, { it.artists?.firstOrNull()?.name })

fun List<SongEntity>.smartShuffledSongs(): List<SongEntity> = SmartShuffle.order(this, { it.videoId }, { it.artistName?.firstOrNull() })
