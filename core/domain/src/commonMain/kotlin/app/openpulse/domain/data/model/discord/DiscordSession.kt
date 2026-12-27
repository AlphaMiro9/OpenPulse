package app.openpulse.domain.data.model.discord

import kotlinx.serialization.Serializable

/**
 * A Discord login made through OAuth (Full builds). The access token only covers presence; Discord
 * expires it after about a week, and [refreshToken] gets a new one without asking the user again.
 * Several can be kept at once: the presence then shows on every one of these accounts.
 */
@Serializable
data class DiscordSession(
    val accessToken: String,
    val refreshToken: String,
    val expiresAtMs: Long,
    /** The Discord user id; empty for a login saved before accounts were told apart. */
    val userId: String = "",
    /** The name shown in Settings: the display name, else the username. */
    val name: String = "",
) {
    /** Stable key of the account, also for an old login without a user id. */
    val accountId: String get() = userId.ifEmpty { "legacy" }
}
