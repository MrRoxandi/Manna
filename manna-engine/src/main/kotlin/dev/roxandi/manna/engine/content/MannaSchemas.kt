// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// The keys of every category of the DSL are one function each, and the numbers are the defaults of the document.
@file:Suppress("TooManyFunctions", "MagicNumber")

package dev.roxandi.manna.engine.content

import dev.roxandi.quill.core.SchemaRegistry
import dev.roxandi.quill.core.SchemaScope
import dev.roxandi.quill.core.SchemaType
import dev.roxandi.quill.core.value.ValueRegistry

private val PHASES = listOf("scheduled", "announced", "falling", "landed", "opening", "revealing", "open", "ended")

private fun SchemaScope.millis(values: ValueRegistry): SchemaType = type(values.millis)

/**
 * The schemas of `docs/DSL.md` sections 2-8 and 17 (the keys of `config.yml` and of every category), with the
 * defaults of the document. Quill fills a default into the compiled tree, so a consumer of the snapshot never has
 * to repeat it. A key of a bridge is not marked with `requiresFeature` here: the bridges arrive in later tasks and
 * register their own features then.
 */
public object MannaSchemas {
    /** The value types of Manna: the built-in ones of Quill, among them `millis` and `duration`. */
    public fun values(): ValueRegistry = ValueRegistry()

    /** A fresh registry with every category of Manna. Building it is a setup step, not thread safe. */
    public fun create(carriers: Set<String> = emptySet()): SchemaRegistry {
        val types = values()
        return SchemaRegistry(types).apply {
            define(LOOT_TABLE) { lootTableKeys() }
            define(REVEAL_PLAN) { revealKeys() }
            define(LOCATION) { locationKeys() }
            schema(MannaCategories.CONFIG) { configKeys(types) }
            schema(MannaCategories.DROPS) { dropKeys(types, carriers) }
            schema(MannaCategories.LOOT) { lootTableKeys() }
            schema(MannaCategories.REVEALS) { revealKeys() }
            schema(MannaCategories.SCHEDULES) { scheduleKeys() }
            schema(MannaCategories.LOCATIONS) { locationKeys() }
            schema(MannaCategories.NOTIFY) { notifyKeys() }
            schema(MannaCategories.FLARES) { flareKeys() }
            // lang has no schema: it is a tree of texts for the players (R-CFG-13).
        }
    }

    private const val LOOT_TABLE = "loot-table"
    private const val REVEAL_PLAN = "reveal-plan"
    private const val LOCATION = "location"

    private fun SchemaScope.configKeys(values: ValueRegistry) {
        key("language", text(), default = "en")
        key("timezone", text())
        key("storage", defaults = true) {
            key("type", choice("sqlite", "mariadb", "postgresql"), default = "sqlite")
            key("file", text(), default = "data.db")
            key("host", text())
            key("port", int())
            key("database", text())
            key("user", text())
            key("password", text())
            key("pool", defaults = true) { key("size", int(), default = 4) }
            key("table_prefix", text(), default = "manna_")
            key("flush", duration(), default = "5s")
            key("audit_days", int(), default = 30)
        }
        key("limits", defaults = true) { key("max_active", int(), default = 100) }
        key("checks", defaults = true) {
            key("period", duration(), default = "20t")
            key("schedule_poll", duration(), default = "30s")
        }
        key("perf", defaults = true) { key("soft-limit", millis(values), default = "30ms") }
        key("anomaly", defaults = true) {
            key("fast_ms", millis(values), default = "180ms")
            key("fast_count", int(), default = 3)
            key("denied_count", int(), default = 5)
            key("rhythm_ms", millis(values), default = "15ms")
        }
        key("discord", defaults = true) {
            open("webhooks", text())
            key("rate_limit", rate(), default = "5/s")
            key("stale_after", duration(), default = "30m")
            key("map_url", text())
        }
        key("compass", defaults = true) { key("on_end", text(), default = "next") }
        key("nav", defaults = true) { key("radius", int(), default = 0) }
        key("defaults") { key("anomaly_notify", text()) }
        open("constants")
    }

    private fun SchemaScope.dropKeys(
        types: ValueRegistry,
        carriers: Set<String>,
    ) {
        key("name", text(), required = true)
        key("tier", text(), default = "common")
        key("color", color(), default = "#ffffff")
        key("icon_url", text())
        key("persist", bool(), default = true)
        key("loot", anyOf(text(), ref(LOOT_TABLE)), required = true)
        key("reveal", anyOf(text(), ref(REVEAL_PLAN)))
        key("locations", anyOf(text(), ref(LOCATION)), required = true)
        key("conditions", list(text()), default = emptyList<String>())
        key("limits", defaults = true) {
            key("cooldown", duration(), default = "0s")
            key("max_active", int())
        }
        key("announce", defaults = true) {
            key("enabled", bool(), default = true)
            key("precise", bool(), default = false)
            key("area", int(), default = 300)
            key("duration", duration())
        }
        key("carrier", defaults = true) { carrierKeys(carriers) }
        key("container", defaults = true) { containerKeys(types) }
        key("phases", defaults = true) { phaseKeys(types) }
        key("despawn", list(despawnRule()))
        key("leftover", choice("discard", "drop_ground", "carry_over"), default = "discard")
        key("on", handlers())
    }

    private fun SchemaScope.carrierKeys(carriers: Set<String>) {
        key("type", choice("sky_fall", "appear", *carriers.toTypedArray()), default = "sky_fall")
        key("from_height", int(), default = 120)
        key("speed", rate(), default = "6/s")
        key("update_every", duration(), default = "4t")
        key("brake", defaults = true) {
            key("distance", int(), default = 0)
            key("factor", decimal(), default = 0.3)
        }
        key("visual", defaults = true) {
            key("type", choice("block_display", "item_display", "model"), default = "block_display")
            key("block", id(), default = "minecraft:barrel")
            key("item", id())
            key("model", text())
            key("scale", decimal(), default = 1.0)
            key("fallback", text())
        }
        key("parachute", anyOf(choice("none"), section { parachuteKeys() }), default = "none")
        key("trail", anyOf(choice("none"), section { trailKeys() }), default = "none")
        key("beam", anyOf(choice("none"), section { beamKeys() }), default = "none")
        key("hologram", anyOf(choice("none"), section { hologramKeys() }), default = "none")
    }

    private fun SchemaScope.parachuteKeys() {
        key("type", choice("item_display"), default = "item_display")
        key("item", id())
        key("offset_y", decimal(), default = 1.0)
        key("scale", decimal(), default = 1.0)
    }

    private fun SchemaScope.trailKeys() {
        key("particle", id())
        key("every", duration(), default = "4t")
        key("count", int(), default = 1)
        key("view_distance", int(), default = 64)
    }

    private fun SchemaScope.beamKeys() {
        key("block", id(), default = "minecraft:beacon")
        key("height", int(), default = 64)
        key("glow", bool(), default = true)
        key("while", list(choice(*PHASES.toTypedArray())))
    }

    private fun SchemaScope.hologramKeys() {
        key("text", text(), required = true)
        key("offset_y", decimal(), default = 1.0)
        key("while", list(choice(*PHASES.toTypedArray())))
    }

    private fun SchemaScope.containerKeys(values: ValueRegistry) {
        key("type", choice("virtual", "furniture"), default = "virtual")
        key("furniture", text())
        key("rows", int(1..6), default = 3)
        key("title", text(), default = "{drop.name}")
        key(
            "take_clicks",
            list(choice("left", "right", "shift", "number_keys", "swap_offhand")),
            default = listOf("left", "right"),
        )
        key("take_limit", defaults = true) {
            key("per_second", int(), default = 3)
            key("min_interval", millis(values), default = "150ms")
            key("per_player", int())
            key("min_reaction", millis(values), default = "120ms")
        }
    }

    private fun SchemaScope.phaseKeys(values: ValueRegistry) {
        key("announced", defaults = true) { key("duration", duration(), default = "2m") }
        key("landed", defaults = true) {
            key("lock", duration(), default = "0s")
            key("max_wait", duration(), default = "10m")
            key("lock_until_guards_dead", bool(), default = false)
            key("despawn_guards", bool(), default = true)
        }
        key("opening", defaults = true) {
            key("mode", choice("none", "hold", "clicks"), default = "none")
            key("time", duration(), default = "8s")
            key("radius", int(), default = 4)
            key("look_angle", decimal(), default = 35.0)
            key("require", list(choice("look", "sneak")), default = listOf("look"))
            key(
                "break_on",
                list(choice("damage", "leave", "look_away", "stand_up")),
                default = listOf("damage", "leave"),
            )
            key("reset", bool(), default = true)
            key("contest", choice("ignore", "pause"), default = "ignore")
            key("count", int(), default = 10)
            key("min_interval", millis(values), default = "250ms")
        }
        key("open", defaults = true) { key("timeout", duration(), default = "5m") }
    }

    private fun SchemaScope.despawnRule(): SchemaType =
        section {
            key("idle", duration())
            key("idle_radius", int(), default = 32)
            key("empty_for", duration())
            key("max_age", duration())
            key("when", text())
            key("reason", text())
            key("on_chunk_unload", choice("keep", "discard"))
        }

    private fun SchemaScope.lootTableKeys() {
        key("rolls", anyOf(int(), numberRange()), required = true)
        key("guaranteed", list(lootEntry()), default = emptyList<String>())
        key("pools", list(lootPool()), required = true)
    }

    private fun SchemaScope.lootPool(): SchemaType =
        section {
            key("weight", decimal(), default = 1.0)
            key("when", text())
            key("entries", list(lootEntry()), required = true)
        }

    private fun SchemaScope.lootEntry(): SchemaType =
        section {
            key("item", id())
            key("bytes", text())
            key("table", text())
            key("loot", text())
            key("reward", list(text()))
            key("amount", anyOf(int(), numberRange()), default = 1)
            key("name", text())
            key("lore", list(text()))
            key("enchant", map(int()))
            key("icon", id())
            key("weight", decimal(), default = 1.0)
            key("rarity", text(), default = "common")
            key("unique", bool(), default = false)
            key("max", int())
            key("when", text())
        }

    private fun SchemaScope.revealKeys() {
        key("mode", choice("stepwise", "instant", "scatter", "personal"), default = "stepwise")
        key("interval", anyOf(duration(), durationRange(), distribution()), default = "1s..2s")
        key("first_delay", anyOf(duration(), durationRange(), distribution()))
        key("order", choice("random", "rarity_asc", "rarity_desc", "as_rolled"), default = "random")
        key("rare_last", bool(), default = false)
        key("slots", choice("random", "sequential", "spread"), default = "random")
        key("placeholders", anyOf(choice("none", "gray_pane"), id()), default = "none")
        key(
            "waves",
            list(
                anyOf(
                    section {
                        key("count", anyOf(int(), choice("rest")), required = true)
                    },
                    section { key("pause", duration(), required = true) },
                ),
            ),
        )
        key("clock", choice("always", "while_viewed", "while_near"), default = "always")
        key("near_radius", int(), default = 6)
        key("scale", text(), default = "1")
        key("announce_rarities", list(text()), default = listOf("rare", "epic", "legendary"))
        key("sounds") {
            key("each") { soundKeys() }
            key("rare") { soundKeys() }
        }
        key("scatter") { key("spread", int(), default = 8) }
        key("personal") { key("share", decimal(), default = 1.0) }
    }

    private fun SchemaScope.soundKeys() {
        key("s", id(), required = true)
        key("volume", decimal(), default = 1.0)
        key("pitch", decimal(), default = 1.0)
    }

    private fun SchemaScope.scheduleKeys() {
        key("enabled", bool(), default = true)
        key("every", anyOf(duration(), durationRange()))
        key("cron", cron())
        key("windows", list(timeWindow()))
        key("days", list(dayOfWeek()))
        key("pick", map(anyOf(int(), text())), required = true)
        key("conditions", list(text()), default = emptyList<String>())
        key("limits", defaults = true) {
            key("active_total", int())
            key("active_per_world", int())
            key("active_per_type", int())
            key("cooldown_per_type", duration())
        }
        key("on_fail", text(), default = "retry(5m, 3)")
        key("catch_up", choice("skip", "run_once"), default = "skip")
        key("priority", int(), default = 0)
    }

    private fun SchemaScope.locationKeys() {
        key(
            "provider",
            choice("random_area", "pool", "near_player", "caller", "region", "pregenerated"),
            required = true,
        )
        key("worlds", list(text()), default = listOf("world"))
        key("center", defaults = true) {
            key("x", int(), default = 0)
            key("z", int(), default = 0)
        }
        key("radius", int(), default = 2000)
        key("min", defaults = true) {
            key("x", int(), default = 0)
            key("z", int(), default = 0)
        }
        key("max", defaults = true) {
            key("x", int(), default = 0)
            key("z", int(), default = 0)
        }
        key("pool", text())
        key("pick", text(), default = "weighted")
        key("select", choice("random", "most_players_around", "fewest_recent_drops"), default = "random")
        key("ring", numberRange(), default = "200..600")
        key("permission", text())
        key("offset", numberRange(), default = "0..0")
        key("region", text())
        key("buffer", int(), default = 5)
        key("source", anyOf(text(), ref(LOCATION)))
        key("attempts", int(), default = 30)
        key("min_from_spawn", int(), default = 0)
        key("separation", int(), default = 200)
        key("players_min", int(), default = 0)
        key("biomes", list(text()))
        key("biomes_exclude", list(text()), default = emptyList<String>())
        key("flat", int(), default = 2)
        key("avoid", list(text()), default = listOf("water", "lava", "powder_snow", "#minecraft:leaves"))
        key("require_sky", bool())
        key("avoid_claims", bool(), default = true)
    }

    private fun SchemaScope.notifyKeys() {
        key("type", choice("bossbar", "title", "discord_embed", "discord_summary"), required = true)
        key("text", text())
        key("color", text())
        key("style", text())
        key("progress", text())
        key("audience", text())
        key("title", text())
        key("subtitle", text())
        key("fade_in", duration())
        key("stay", duration())
        key("fade_out", duration())
        key("webhook", text())
        key("username", text())
        key("avatar_url", text())
        key("content", text())
        key("mention") {
            key("roles", list(text()))
            key("when", text())
        }
        key("embed") { embedKeys() }
        key("cron", cron())
        key("period", choice("day", "week"))
    }

    private fun SchemaScope.embedKeys() {
        key("title", text())
        key("description", text())
        key("color", text())
        key("url", text())
        key("thumbnail", text())
        key("image", text())
        key("fields", list(section { embedFieldKeys() }))
        key("footer", text())
        key("timestamp", text())
    }

    private fun SchemaScope.embedFieldKeys() {
        key("name", text(), required = true)
        key("value", text(), required = true)
        key("inline", bool(), default = false)
        key("when", text())
    }

    private fun SchemaScope.flareKeys() {
        key("price", decimal(), default = 0.0)
        key("item", id(), required = true)
        key("name", text())
        key("lore", list(text()))
        key("drop", text(), required = true)
        key("locations", anyOf(text(), ref(LOCATION)))
        key("cooldown", duration(), default = "10m")
        key("worlds", list(text()))
        key("conditions", list(text()), default = emptyList<String>())
        key("announce", defaults = true) {
            key("enabled", bool(), default = true)
            key("precise", bool(), default = false)
            key("area", int(), default = 300)
            key("duration", duration())
        }
        key("on", handlers())
    }
}
