package app.openpulse.domain.repository

import kotlinx.coroutines.flow.Flow

/** One Discord account the presence shows on. */
data class DiscordAccount(
    val id: String,
    /** Empty when Discord did not name it (a login saved before accounts were told apart). */
    val name: String,
)

/** A finished OAuth login: the account, and whether it was logged in here already. */
data class DiscordLoginResult(
    val account: DiscordAccount,
    val alreadyAdded: Boolean,
)

/**
 * The Discord login behind Rich Presence. A Full build logs in through Discord's OAuth page and can
 * keep several accounts at once, the presence then showing on each; a FOSS build carries no Discord
 * application and keeps the token its WebView login stored, used by kizzy.
 */
interface DiscordRepository {
    /** True when this build logs in through OAuth, false when it uses kizzy's token. */
    val isOAuth: Boolean

    val loggedIn: Flow<Boolean>

    /** One event per finished OAuth login, wherever the redirect arrived. */
    val loginResults: Flow<DiscordLoginResult>

    /** The accounts logged in, the first one added first. Empty for kizzy's token. */
    val accounts: Flow<List<DiscordAccount>>

    /**
     * The Discord page to open for an OAuth login, or null when this build has no OAuth. Finishing
     * it adds that account, or renews it when it is already there.
     */
    fun startLogin(): String?

    /**
     * Finishes the OAuth login from the link Discord redirected to, whether it arrived through the
     * `openpulse://discord-auth` callback or was pasted by hand. False when it cannot be completed.
     */
    suspend fun completeLogin(callbackUrl: String): Boolean

    /**
     * The token the gateway identifies with: the OAuth access token of the first account, refreshed
     * first when [forceRefresh] is set or it is about to expire, or kizzy's token. Null when logged out.
     */
    suspend fun accessToken(forceRefresh: Boolean = false): String?

    /** As [accessToken], for the account [accountId]. */
    suspend fun accessToken(
        accountId: String,
        forceRefresh: Boolean,
    ): String?

    /**
     * Leaves a Wrapped picture with the OpenPulse bot, for each account to post with /wrapped.
     * False when no account took it.
     */
    suspend fun sendWrapped(png: ByteArray): Boolean

    /** Logs one account out; the others keep showing the presence. */
    suspend fun removeAccount(accountId: String)

    /** Logs every account out. */
    suspend fun logout()
}
