// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapEntry
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.QRange
import dev.roxandi.quill.core.value.ValueRegistry
import io.kotest.matchers.shouldBe
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import java.time.DayOfWeek
import java.time.Duration

class NodeReaderTest {
    private val reader = NodeReader(ValueRegistry())
    private val pos = SourcePos("test.yml", 1, 1)

    @Test
    @Tag("R-VAL-01")
    fun `a required value is read or fails loudly`() {
        reader.requiredText(text("x")) shouldBe "x"
        reader.requiredBool(bool("true")) shouldBe true
        reader.requiredInt(number("3", ScalarType.INT)) shouldBe 3
        reader.requiredNumber(number("0.5", ScalarType.FLOAT)) shouldBe 0.5
        reader.requiredDuration(text("2s")) shouldBe QDuration.ofMillis(2_000)
        reader.requiredMillis(text("120ms")) shouldBe Duration.ofMillis(120)
        reader.requiredRange(text("2..4")) shouldBe QRange(2.0, 4.0)
        reader.requiredId(text("minecraft:barrel")).format() shouldBe "minecraft:barrel"
        reader.requiredColor(text("#ffffff")).format() shouldBe "#ffffff"
        reader.requiredRate(text("6/s")).amount shouldBe 6.0
        reader.requiredIntRange(number("3", ScalarType.INT)) shouldBe 3..3
        reader.requiredIntRange(text("2..4")) shouldBe 2..4
        reader.requiredMap(map("x" to text("y")))["x"]?.let { reader.text(it) } shouldBe "y"
        reader.requiredInterval(text("2s")) shouldBe Interval.Fixed(QDuration.ofMillis(2_000))
        reader.requiredInterval(text("1s..2s")) shouldBe
            Interval.Between(QDuration.ofMillis(1_000), QDuration.ofMillis(2_000))
        (reader.requiredInterval(text("normal(1.0, 0.1)")) is Interval.Random) shouldBe true

        assertThrows(IllegalStateException::class.java) { reader.requiredText(null) }
        assertThrows(IllegalStateException::class.java) { reader.requiredBool(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredInt(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredNumber(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredDuration(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredMillis(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredRange(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredId(text(" ")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredColor(text(" ")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredRate(text("x")) }
        assertThrows(IllegalStateException::class.java) { reader.requiredIntRange(null) }
        assertThrows(IllegalStateException::class.java) { reader.requiredMap(null) }
        assertThrows(IllegalStateException::class.java) { reader.requiredInterval(null) }
    }

    @Test
    @Tag("R-VAL-01")
    fun `an optional value is null when it is absent or wrong`() {
        reader.text(null) shouldBe null
        reader.text(ScalarNode("~", ScalarType.NULL, pos)) shouldBe null
        reader.numberOrNull(null) shouldBe null
        reader.numberOrNull(text("x")) shouldBe null
        reader.intOrNull(null) shouldBe null
        reader.durationOrNull(text("x")) shouldBe null
        reader.interval(null) shouldBe null
        reader.interval(text("x")) shouldBe null
        reader.cron(text("x")) shouldBe null
        reader.timeWindow(text("18:00-23:00"))!!.start.hour shouldBe 18
        reader.dayOfWeek(text("MON")) shouldBe DayOfWeek.MONDAY
        reader.list(null) shouldBe emptyList()
        reader.list(ListNode(emptyList(), pos)) shouldBe emptyList()
        reader.map(text("x")) shouldBe null
        reader.child(null, "x") shouldBe null
    }

    @Test
    @Tag("R-CFG-10")
    fun `the announce duration falls back to the phase duration`() {
        val announce = reader.announce(map("enabled" to bool("true")), QDuration.ofMillis(60_000))
        announce.enabled shouldBe true
        announce.duration shouldBe QDuration.ofMillis(60_000)
        reader.announce(map("duration" to text("5s")), QDuration.ofMillis(60_000)).duration shouldBe
            QDuration.ofMillis(5_000)
        reader.announce(null, QDuration.ofMillis(60_000)).enabled shouldBe true
    }

    private fun text(value: String) = ScalarNode(value, ScalarType.STRING, pos)

    private fun bool(value: String) = ScalarNode(value, ScalarType.BOOL, pos)

    private fun number(
        value: String,
        type: ScalarType,
    ) = ScalarNode(value, type, pos)

    private fun map(vararg entries: Pair<String, ScalarNode>) =
        MapNode(
            entries.associate { (name, value) ->
                name to MapEntry(ScalarNode(name, ScalarType.STRING, pos), value)
            },
            pos,
        )
}
