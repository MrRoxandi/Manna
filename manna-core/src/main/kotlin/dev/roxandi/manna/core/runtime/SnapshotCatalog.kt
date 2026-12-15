// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.MannaSnapshot
import dev.roxandi.manna.engine.machine.MachineContext
import dev.roxandi.manna.engine.schedule.ScheduleEngine
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode

/** The types of one compiled snapshot with their `on:` handlers. */
internal class SnapshotCatalog(
    private val snapshot: MannaSnapshot,
    private val handlers: Map<String, HandlerSet>,
) : TypeCatalog {
    override fun type(id: String): DropType? = snapshot.drops[id]

    override fun context(type: DropType): MachineContext =
        MachineContext.of(type, handlers[type.id] ?: HandlerSet(emptyList()))

    /** The FNV-1a hash of the compiled tree of [type], without positions: an edit of whitespace keeps it. */
    override fun hash(type: DropType): Long =
        ScheduleEngine.fnv1a(snapshot.trees["drops"]?.get(type.id)?.let(::text) ?: type.id)

    private fun text(node: RawNode): String =
        when (node) {
            is ScalarNode -> {
                node.type.name + ":" + node.value
            }

            is ListNode -> {
                node.items.joinToString(",", "[", "]", transform = ::text)
            }

            is MapNode -> {
                node.entries.toSortedMap().entries.joinToString(",", "{", "}") { (k, e) ->
                    k + "=" +
                        text(e.value)
                }
            }
        }
}
