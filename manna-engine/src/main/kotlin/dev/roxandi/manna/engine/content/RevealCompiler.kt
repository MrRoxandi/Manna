// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealMode
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.manna.engine.domain.RevealPlan
import dev.roxandi.manna.engine.domain.RevealSounds
import dev.roxandi.manna.engine.domain.RevealWave
import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.manna.engine.domain.SoundCue
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.value.QDuration

private const val FIRST_INTERVAL_MILLIS = 1_000L
private const val LAST_INTERVAL_MILLIS = 2_000L

/** Turns the tree of a reveal plan (DSL section 5) into a [RevealPlan]; the delays are taken at reveal time. */
internal class RevealCompiler(
    private val reader: NodeReader,
) {
    fun compile(
        id: String?,
        tree: MapNode,
    ): RevealPlan =
        RevealPlan(
            id = id,
            mode = enumValue(reader.requiredText(tree["mode"]), RevealMode.entries, RevealMode.STEPWISE),
            interval = reader.requiredInterval(tree["interval"]),
            firstDelay = reader.interval(tree["first_delay"]),
            order = enumValue(reader.requiredText(tree["order"]), RevealOrder.entries, RevealOrder.RANDOM),
            rareLast = reader.requiredBool(tree["rare_last"]),
            slots = enumValue(reader.requiredText(tree["slots"]), SlotOrder.entries, SlotOrder.RANDOM),
            placeholders = reader.requiredText(tree["placeholders"]),
            waves = reader.list(tree["waves"]).mapNotNull(::wave),
            clock = enumValue(reader.requiredText(tree["clock"]), RevealClock.entries, RevealClock.ALWAYS),
            nearRadius = reader.requiredInt(tree["near_radius"]),
            scale = reader.requiredText(tree["scale"]),
            announceRarities = reader.list(tree["announce_rarities"]).mapNotNull(reader::text),
            sounds = reader.map(tree["sounds"])?.let(::sounds),
            scatterSpread = reader.intOrNull(reader.child(reader.child(tree, "scatter"), "spread")),
            personalShare = reader.numberOrNull(reader.child(reader.child(tree, "personal"), "share")),
        )

    /** The built-in `steady` plan of a drop without `reveal` (DSL section 3). */
    fun steady(): RevealPlan =
        RevealPlan(
            id = null,
            mode = RevealMode.STEPWISE,
            interval =
                Interval.Between(
                    QDuration.ofMillis(FIRST_INTERVAL_MILLIS),
                    QDuration.ofMillis(LAST_INTERVAL_MILLIS),
                ),
            firstDelay = null,
            order = RevealOrder.RANDOM,
            rareLast = false,
            slots = SlotOrder.RANDOM,
            placeholders = "none",
            waves = emptyList(),
            clock = RevealClock.ALWAYS,
            nearRadius = 6,
            scale = "1",
            announceRarities = listOf("rare", "epic", "legendary"),
            sounds = null,
            scatterSpread = null,
            personalShare = null,
        )

    private fun wave(node: RawNode): RevealWave? {
        val count = reader.text(reader.child(node, "count"))
        val pause = reader.child(node, "pause")
        return when {
            pause != null -> RevealWave(null, rest = false, pause = reader.durationOrNull(pause))
            count == null -> null
            count == "rest" -> RevealWave(null, rest = true, pause = null)
            else -> RevealWave(count.toIntOrNull(), rest = false, pause = null)
        }
    }

    private fun sounds(tree: MapNode): RevealSounds = RevealSounds(sound(tree["each"]), sound(tree["rare"]))

    private fun sound(node: RawNode?): SoundCue? {
        val map = reader.map(node)
        val id = map?.let { reader.requiredId(it["s"]) }
        return if (map == null || id == null) {
            null
        } else {
            SoundCue(id, reader.requiredNumber(map["volume"]), reader.requiredNumber(map["pitch"]))
        }
    }
}
