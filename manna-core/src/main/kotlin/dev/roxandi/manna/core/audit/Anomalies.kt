// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.audit

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.engine.limit.AnomalyDetector
import dev.roxandi.manna.engine.limit.AnomalyFlag
import dev.roxandi.manna.engine.limit.PlayerHistory
import dev.roxandi.manna.engine.limit.TakeEvent

/**
 * Feeds the takes and the refusals of the live drops to the [AnomalyDetector] (R-AUD-02). A new flag is written to the
 * audit and raised once for a player and a drop (R-AUD-03); nobody is punished here.
 */
internal class Anomalies(
    private val detector: AnomalyDetector,
    private val audit: (AuditRow) -> Unit,
    /** Raises the `anomaly{flag}` event: drop, player, flag key, details. */
    private val raise: (DropId, String, String, String) -> Unit,
) {
    private val histories = HashMap<Pair<DropId, String>, PlayerHistory>()

    /** [player] took an item [reactionMs] after it appeared. */
    fun take(
        drop: DropId,
        player: String,
        reactionMs: Long,
        at: Long,
    ) {
        update(drop, player, at) { detector.take(it, TakeEvent(at, reactionMs)) }
    }

    /** [player] was refused by the limits. */
    fun denied(
        drop: DropId,
        player: String,
        at: Long,
    ) {
        update(drop, player, at) { detector.denied(it) }
    }

    /** The drop is over; its histories go. */
    fun forget(drop: DropId) {
        histories.keys.removeAll { it.first == drop }
    }

    private fun update(
        drop: DropId,
        player: String,
        at: Long,
        next: (PlayerHistory) -> PlayerHistory,
    ) {
        val key = drop to player
        val before = histories[key] ?: PlayerHistory()
        val after = next(before)
        histories[key] = after
        (after.flags - before.flags).forEach { flag ->
            val details = details(flag, after)
            audit(AuditRow(drop.value, player, "anomaly", details, at, flag.key))
            raise(drop, player, flag.key, details)
        }
    }

    private fun details(
        flag: AnomalyFlag,
        history: PlayerHistory,
    ): String =
        when (flag) {
            AnomalyFlag.FAST_REACTION -> "${history.fastTakes} fast takes"
            AnomalyFlag.RATE_LIMITED -> "${history.denials} refusals"
            AnomalyFlag.STEADY_RHYTHM -> "${history.takes.size} takes, steady gaps"
        }
}
