// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.quill.core.SeededRandom
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

@Tag("R-REV-21")
class PersonalSharesTest {
    @Test
    fun `whole entries are assigned once with a seeded remainder`() {
        val players = listOf("a", "b", "c")
        for (size in 1..40) {
            val owners = personalShares(size, players, SeededRandom(42))
            owners.size shouldBe size
            owners shouldBe personalShares(size, players.reversed(), SeededRandom(42))
            players.forEach { id ->
                (owners.count { it == id } in size / 3..(size + 2) / 3) shouldBe true
            }
        }
        personalShares(4, emptyList(), SeededRandom(42)) shouldBe emptyList()
    }
}
