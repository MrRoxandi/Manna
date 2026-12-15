// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.placeholderapi

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.placeholder.PlaceholderQuery
import me.clip.placeholderapi.PlaceholderAPI
import me.clip.placeholderapi.expansion.PlaceholderExpansion
import org.bukkit.OfflinePlayer
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin

/**
 * The bridge to PlaceholderAPI (R-BRG-03): the expansion `manna` answers `%manna_…%` from the values of Manna (DSL
 * section 15), and `papi('%…%')` in a condition is evaluated by PlaceholderAPI.
 */
public class PlaceholderApiBridge internal constructor(
    private val plugin: Plugin,
    private val service: MannaService,
    private val create: (Plugin, MannaService) -> MannaExpansion,
) {
    public constructor(plugin: Plugin, service: MannaService) : this(plugin, service, ::MannaExpansion)

    private var expansion: MannaExpansion? = null

    /** Registers the expansion and the query of the conditions. */
    public fun enable() {
        val created = create(plugin, service)
        created.register()
        expansion = created
        service.registerPlaceholderQuery(PapiQuery)
    }

    /** Withdraws the expansion. */
    public fun disable() {
        expansion?.unregister()
        expansion = null
    }

    internal object PapiQuery : PlaceholderQuery {
        override val word: String = "papi"

        override fun query(
            text: String,
            player: Player?,
        ): String = PlaceholderAPI.setPlaceholders(player, text)
    }
}

/** `%manna_<key>%`; the key is the placeholder of DSL section 15 without the prefix. */
internal class MannaExpansion(
    private val plugin: Plugin,
    private val service: MannaService,
) : PlaceholderExpansion() {
    override fun getIdentifier(): String = "manna"

    override fun getAuthor(): String = plugin.pluginMeta.authors.firstOrNull() ?: "Roxandi"

    override fun getVersion(): String = plugin.pluginMeta.version

    // The expansion stays registered when PlaceholderAPI reloads.
    override fun persist(): Boolean = true

    override fun onRequest(
        player: OfflinePlayer?,
        params: String,
    ): String? = service.placeholders.resolve(params, player?.player)
}
