// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.audit

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.storage.AuditRow
import dev.roxandi.manna.engine.limit.AnomalyDetector
import dev.roxandi.manna.engine.limit.AnomalySettings
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class AnomaliesTest {
    private val rows = mutableListOf<AuditRow>()
    private val raised = mutableListOf<String>()
    private val id = DropId("d")

    private fun anomalies() =
        Anomalies(
            AnomalyDetector(AnomalySettings(fastCount = 2, fastMs = 180, deniedCount = 2, rhythmMs = 15)),
            rows::add,
        ) {
            _,
            player,
            flag,
            _,
            ->
            raised += "$player $flag"
        }

    @Test
    @Tag("R-AUD-02")
    @Tag("R-AUD-03")
    fun `a flag is written and raised once for a player and a drop`() {
        val anomalies = anomalies()
        listOf(100L, 200L, 300L).forEach { anomalies.take(id, "Alex", 100, it) }

        raised shouldBe listOf("Alex fast_reaction")
        rows.single().action shouldBe "anomaly"
        rows.single().flags shouldBe "fast_reaction"
        rows.single().summary shouldBe "2 fast takes"
    }

    @Test
    @Tag("R-AUD-02")
    fun `refusals and a steady rhythm raise their own flags, per player`() {
        val anomalies = anomalies()
        repeat(2) { anomalies.denied(id, "Steve", 1) }
        anomalies.denied(id, "Alex", 1)
        (0..5).forEach { anomalies.take(id, "Bot", 500, it * 100L) }

        raised shouldBe listOf("Steve rate_limited", "Bot steady_rhythm")
        rows.map { it.summary } shouldBe listOf("2 refusals", "6 takes, steady gaps")
    }

    @Test
    fun `a finished drop forgets its histories, so a flag can come again in another one`() {
        val anomalies = anomalies()
        repeat(2) { anomalies.denied(id, "Steve", 1) }
        anomalies.forget(id)
        repeat(2) { anomalies.denied(id, "Steve", 2) }

        raised shouldBe listOf("Steve rate_limited", "Steve rate_limited")
    }
}
