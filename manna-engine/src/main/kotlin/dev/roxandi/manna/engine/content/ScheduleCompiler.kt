// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.PickWeight
import dev.roxandi.manna.engine.domain.ScheduleDef
import dev.roxandi.manna.engine.domain.ScheduleLimits
import dev.roxandi.quill.core.MapNode

/** Turns the tree of a schedule (DSL section 6) into a [ScheduleDef]; the clock and the limits come in P0-07. */
internal class ScheduleCompiler(
    private val reader: NodeReader,
) {
    fun compile(
        id: String,
        tree: MapNode,
    ): ScheduleDef =
        ScheduleDef(
            id = id,
            enabled = reader.requiredBool(tree["enabled"]),
            every = reader.interval(tree["every"]),
            cron = reader.cron(tree["cron"]),
            windows = reader.list(tree["windows"]).mapNotNull(reader::timeWindow),
            days = reader.list(tree["days"]).mapNotNull(reader::dayOfWeek),
            pick = pick(reader.requiredMap(tree["pick"])),
            conditions = reader.list(tree["conditions"]).mapNotNull(reader::text),
            limits = limits(reader.requiredMap(tree["limits"])),
            onFail = reader.requiredText(tree["on_fail"]),
            catchUp = reader.requiredText(tree["catch_up"]),
            priority = reader.requiredInt(tree["priority"]),
        )

    private fun pick(tree: MapNode): Map<String, PickWeight> =
        tree.entries.mapValues { (_, entry) -> weight(reader.requiredText(entry.value)) }.toMap()

    private fun weight(text: String): PickWeight {
        val number = text.toDoubleOrNull()
        return if (number == null) PickWeight.Formula(text) else PickWeight.Fixed(number)
    }

    private fun limits(tree: MapNode): ScheduleLimits =
        ScheduleLimits(
            activeTotal = reader.intOrNull(tree["active_total"]),
            activePerWorld = reader.intOrNull(tree["active_per_world"]),
            activePerType = reader.intOrNull(tree["active_per_type"]),
            cooldownPerType = reader.durationOrNull(tree["cooldown_per_type"]),
        )
}
