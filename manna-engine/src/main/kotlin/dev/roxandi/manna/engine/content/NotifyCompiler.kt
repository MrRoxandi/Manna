// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.quill.core.MapNode

/** Turns a notification template (DSL section 8) into a [NotifyTemplate]; the texts are rendered in P2-01. */
internal class NotifyCompiler(
    private val reader: NodeReader,
) {
    fun compile(
        id: String,
        tree: MapNode,
    ): NotifyTemplate =
        NotifyTemplate(
            id = id,
            type = enumValue(reader.text(tree["type"]), NotifyType.entries, NotifyType.BOSSBAR),
            webhook = reader.text(tree["webhook"]),
            cron = reader.cron(tree["cron"]),
            period = reader.text(tree["period"]),
            tree = tree,
        )
}
