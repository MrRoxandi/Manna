// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// A compiler of a drop has one function per section of its schema.
@file:Suppress("MagicNumber", "TooManyFunctions")

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.Announce
import dev.roxandi.manna.engine.domain.CarrierBeam
import dev.roxandi.manna.engine.domain.CarrierHologram
import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.CarrierParachute
import dev.roxandi.manna.engine.domain.CarrierTrail
import dev.roxandi.manna.engine.domain.CarrierVisual
import dev.roxandi.manna.engine.domain.ContainerKind
import dev.roxandi.manna.engine.domain.DespawnRule
import dev.roxandi.manna.engine.domain.DropCarrier
import dev.roxandi.manna.engine.domain.DropContainer
import dev.roxandi.manna.engine.domain.DropLimits
import dev.roxandi.manna.engine.domain.DropPhases
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.LandedPhase
import dev.roxandi.manna.engine.domain.Leftover
import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.manna.engine.domain.LootTable
import dev.roxandi.manna.engine.domain.OpenPhase
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.manna.engine.domain.OpeningPhase
import dev.roxandi.manna.engine.domain.RevealPlan
import dev.roxandi.manna.engine.domain.TakeLimit
import dev.roxandi.manna.engine.domain.VisualKind
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.Rate

/** Turns the tree of a drop file (DSL section 3) into a [DropType], with its loot, reveal and points resolved. */
internal class DropCompiler(
    private val reader: NodeReader,
    private val loot: Map<String, LootTable>,
    private val lootCompiler: LootCompiler,
    private val reveals: Map<String, RevealPlan>,
    private val revealCompiler: RevealCompiler,
    private val locations: Map<String, LocationDef>,
    private val locationCompiler: LocationCompiler,
) {
    fun compile(
        id: String,
        tree: MapNode,
    ): DropType {
        val phases = phases(reader.requiredMap(tree["phases"]))
        return DropType(
            id = id,
            name = reader.requiredText(tree["name"]),
            tier = reader.requiredText(tree["tier"]),
            color = reader.requiredColor(tree["color"]),
            iconUrl = reader.text(tree["icon_url"]),
            persist = reader.requiredBool(tree["persist"]),
            loot = table(tree["loot"]),
            reveal = plan(tree["reveal"]),
            locations = points(tree["locations"]),
            conditions = reader.list(tree["conditions"]).mapNotNull(reader::text),
            limits = limits(reader.requiredMap(tree["limits"])),
            announce = reader.announce(tree["announce"], phases.announced),
            carrier = carrier(reader.requiredMap(tree["carrier"])),
            container = container(reader.requiredMap(tree["container"])),
            phases = phases,
            despawn = reader.list(tree["despawn"]).mapNotNull { reader.map(it)?.let(::rule) },
            leftover = enumValue(reader.text(tree["leftover"]), Leftover.entries, Leftover.DISCARD),
            on = reader.map(tree["on"]),
        )
    }

    private fun table(node: RawNode?): LootTable {
        val tree = reader.map(node)
        if (tree != null) return lootCompiler.compile(null, tree)
        return loot.getValue(reader.text(node, ""))
    }

    private fun plan(node: RawNode?): RevealPlan {
        val tree = reader.map(node)
        val named = reader.text(node)?.let(reveals::get)
        // No key means the built-in steady plan (DSL section 3).
        return tree?.let { revealCompiler.compile(null, it) } ?: named ?: revealCompiler.steady()
    }

    private fun points(node: RawNode?): LocationDef {
        val tree = reader.map(node)
        if (tree != null) return locationCompiler.compile(null, tree) { locations[it] }
        return locations.getValue(reader.text(node, ""))
    }

    private fun limits(tree: MapNode): DropLimits =
        DropLimits(
            cooldown = reader.requiredDuration(tree["cooldown"]),
            maxActive = reader.intOrNull(tree["max_active"]),
        )

    private fun carrier(tree: MapNode): DropCarrier =
        DropCarrier(
            type = enumValue(reader.text(tree["type"]), CarrierKind.entries, CarrierKind.SKY_FALL),
            fromHeight = reader.requiredInt(tree["from_height"]),
            speed = reader.requiredRate(tree["speed"]),
            updateEvery = reader.requiredDuration(tree["update_every"]),
            brakeDistance = reader.requiredInt(reader.child(tree["brake"], "distance")),
            brakeFactor = reader.requiredNumber(reader.child(tree["brake"], "factor")),
            visual = visual(reader.requiredMap(tree["visual"])),
            parachute = reader.map(tree["parachute"])?.let(::parachute),
            trail = reader.map(tree["trail"])?.let(::trail),
            beam = reader.map(tree["beam"])?.let(::beam),
            hologram = reader.map(tree["hologram"])?.let(::hologram),
            motion = reader.text(tree["type"])?.takeIf { id -> CarrierKind.entries.none { it.name.equals(id, true) } },
        )

    private fun visual(tree: MapNode): CarrierVisual =
        CarrierVisual(
            type = enumValue(reader.text(tree["type"]), VisualKind.entries, VisualKind.BLOCK_DISPLAY),
            block = reader.id(tree["block"]),
            item = reader.id(tree["item"]),
            model = reader.text(tree["model"]),
            scale = reader.requiredNumber(tree["scale"]),
            fallback = reader.text(tree["fallback"]),
        )

    private fun parachute(tree: MapNode): CarrierParachute =
        CarrierParachute(
            item = reader.id(tree["item"]),
            offsetY = reader.requiredNumber(tree["offset_y"]),
            scale = reader.requiredNumber(tree["scale"]),
        )

    private fun trail(tree: MapNode): CarrierTrail =
        CarrierTrail(
            particle = reader.id(tree["particle"]),
            every = reader.requiredDuration(tree["every"]),
            count = reader.requiredInt(tree["count"]),
            viewDistance = reader.requiredInt(tree["view_distance"]),
        )

    private fun beam(tree: MapNode): CarrierBeam =
        CarrierBeam(
            block = reader.id(tree["block"]),
            height = reader.requiredInt(tree["height"]),
            glow = reader.requiredBool(tree["glow"]),
            whilePhases = reader.list(tree["while"]).mapNotNull(reader::text),
        )

    private fun hologram(tree: MapNode): CarrierHologram =
        CarrierHologram(
            text = reader.requiredText(tree["text"]),
            offsetY = reader.requiredNumber(tree["offset_y"]),
            whilePhases = reader.list(tree["while"]).mapNotNull(reader::text),
        )

    private fun container(tree: MapNode): DropContainer =
        DropContainer(
            type = enumValue(reader.text(tree["type"]), ContainerKind.entries, ContainerKind.VIRTUAL),
            rows = reader.requiredInt(tree["rows"]),
            title = reader.requiredText(tree["title"]),
            takeClicks = reader.list(tree["take_clicks"]).mapNotNull(reader::text),
            takeLimit = takeLimit(reader.requiredMap(tree["take_limit"])),
            furniture = reader.text(tree["furniture"]),
        )

    private fun takeLimit(tree: MapNode): TakeLimit =
        TakeLimit(
            perSecond = reader.requiredInt(tree["per_second"]),
            minInterval = reader.requiredMillis(tree["min_interval"]),
            perPlayer = reader.intOrNull(tree["per_player"]),
            minReaction = reader.requiredMillis(tree["min_reaction"]),
        )

    private fun phases(tree: MapNode): DropPhases =
        DropPhases(
            announced = reader.requiredDuration(reader.child(reader.requiredMap(tree["announced"]), "duration")),
            landed =
                LandedPhase(
                    lock = reader.requiredDuration(reader.child(reader.requiredMap(tree["landed"]), "lock")),
                    maxWait = reader.requiredDuration(reader.child(reader.requiredMap(tree["landed"]), "max_wait")),
                    lockUntilGuardsDead =
                        reader.requiredBool(
                            reader.child(reader.requiredMap(tree["landed"]), "lock_until_guards_dead"),
                        ),
                    despawnGuards =
                        reader.requiredBool(reader.child(reader.requiredMap(tree["landed"]), "despawn_guards")),
                ),
            opening = opening(reader.requiredMap(tree["opening"])),
            open = OpenPhase(reader.requiredDuration(reader.child(reader.requiredMap(tree["open"]), "timeout"))),
        )

    private fun opening(tree: MapNode): OpeningPhase =
        OpeningPhase(
            mode = enumValue(reader.text(tree["mode"]), OpeningMode.entries, OpeningMode.NONE),
            time = reader.requiredDuration(tree["time"]),
            radius = reader.requiredInt(tree["radius"]),
            lookAngle = reader.requiredNumber(tree["look_angle"]),
            require = reader.list(tree["require"]).mapNotNull(reader::text),
            breakOn = reader.list(tree["break_on"]).mapNotNull(reader::text),
            reset = reader.requiredBool(tree["reset"]),
            contest = reader.requiredText(tree["contest"]),
            clicks = reader.requiredInt(tree["count"]),
            minInterval = reader.requiredMillis(tree["min_interval"]),
        )

    private fun rule(tree: MapNode): DespawnRule =
        DespawnRule(
            idle = reader.durationOrNull(tree["idle"]),
            idleRadius = reader.requiredInt(tree["idle_radius"]),
            emptyFor = reader.durationOrNull(tree["empty_for"]),
            maxAge = reader.durationOrNull(tree["max_age"]),
            whenCondition = reader.text(tree["when"]),
            reason = reader.text(tree["reason"]),
            onChunkUnload = reader.text(tree["on_chunk_unload"]),
        )
}
