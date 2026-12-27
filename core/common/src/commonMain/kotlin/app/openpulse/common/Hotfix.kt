package app.openpulse.common

import kotlin.concurrent.Volatile

/**
 * Hotfixes without a new app version: values from `docs/hotfix.json`, published on the project's
 * GitHub Pages and loaded at every start (HotfixLoader in composeApp; the last copy is kept for
 * offline starts). Only data — switches, texts, server addresses — never code: a downloaded
 * file that could run code would let anyone who gets hold of that file run it on every phone.
 *
 * Features a hotfix can switch off ([isDisabled]): "discord", "listenTogether".
 * Values a hotfix can replace ([value]): "listenTogetherServer", "discordOpenPage".
 */
object Hotfix {
    @Volatile
    var values: Map<String, String> = emptyMap()

    @Volatile
    var disabled: Set<String> = emptySet()

    fun value(
        key: String,
        default: String,
    ): String = values[key]?.takeIf { it.isNotBlank() } ?: default

    fun isDisabled(feature: String): Boolean = feature in disabled
}
