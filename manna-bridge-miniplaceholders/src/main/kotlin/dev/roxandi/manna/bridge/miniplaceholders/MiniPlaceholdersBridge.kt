// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.miniplaceholders

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.placeholder.PlaceholderQuery
import io.github.miniplaceholders.api.Expansion
import io.github.miniplaceholders.api.MiniPlaceholders
import net.kyori.adventure.audience.Audience
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.entity.Player

/**
 * The bridge to MiniPlaceholders (R-BRG-03): the expansion `manna` answers `<manna_…>` from the values of Manna (DSL
 * section 15), and `placeholder('<…>')` in a condition is evaluated by MiniPlaceholders.
 */
public class MiniPlaceholdersBridge(
    private val service: MannaService,
    private val build: (MannaService) -> Expansion = ::expansionOf,
) {
    private var expansion: Expansion? = null

    /** Registers the expansion and the query of the conditions. */
    public fun enable() {
        val created = build(service)
        created.register()
        expansion = created
        service.registerPlaceholderQuery(MiniQuery)
    }

    /** Withdraws the expansion. */
    public fun disable() {
        expansion?.unregister()
        expansion = null
    }

    internal object MiniQuery : PlaceholderQuery {
        override val word: String = "placeholder"

        override fun query(
            text: String,
            player: Player?,
        ): String {
            val resolver =
                if (player !=
                    null
                ) {
                    MiniPlaceholders.getAudienceGlobalPlaceholders(player)
                } else {
                    MiniPlaceholders.getGlobalPlaceholders()
                }
            return PlainTextComponentSerializer.plainText().serialize(
                MiniMessage.miniMessage().deserialize(text, resolver),
            )
        }
    }
}

internal fun expansionOf(service: MannaService): Expansion {
    val builder = Expansion.builder("manna")
    GLOBAL.forEach { key ->
        builder.globalPlaceholder(key) { _, _ -> tag(service.placeholders.resolve(key, null)) }
    }
    // `<manna_active:1:name>`: the arguments are the number and the field.
    builder.globalPlaceholder("active") { arguments, _ ->
        val index = arguments.popOr("an index is needed").value()
        val field = arguments.popOr("a field is needed").value()
        tag(service.placeholders.resolve("active_${index}_$field", null))
    }
    PLAYER.forEach { key ->
        builder.audiencePlaceholder(
            key,
        ) { audience, _, _ -> tag(service.placeholders.resolve(key, audience.player())) }
    }
    return builder.author("Roxandi").build()
}

private fun tag(text: String?): Tag = Tag.preProcessParsed(text.orEmpty())

private fun Audience.player(): Player? = this as? Player

private val GLOBAL = listOf("next_in", "next_type", "active_count")
private val PLAYER = listOf("nearest_distance", "nearest_direction", "player_looted_today")
