// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.reveal

import dev.roxandi.manna.engine.domain.DropContainer
import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.manna.engine.domain.RevealClock
import dev.roxandi.manna.engine.domain.RevealOrder
import dev.roxandi.manna.engine.domain.SlotOrder
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.manna.engine.domain.RevealMode as ConfigRevealMode
import dev.roxandi.manna.engine.domain.RevealPlan as ConfigRevealPlan

/**
 * The delay before an item of the plan (R-REV-02): a number, a range as `1s..2s`, or a distribution in milliseconds,
 * such as `normal(1500, 200)` or `weighted{800: 3, 2500: 1}`.
 */
public sealed interface IntervalSpec {
    public data class Fixed(
        public val millis: Long,
    ) : IntervalSpec

    /** Both ends included; a reversed range is read with its ends in order. */
    public data class Between(
        public val from: Long,
        public val to: Long,
    ) : IntervalSpec

    /** Drawn in milliseconds; a weighted distribution picks one of its names, which is a number of milliseconds. */
    public data class Distributed(
        public val distribution: Distribution,
    ) : IntervalSpec
}

/** The speed when no formula changes it (R-REV-07). */
public const val SCALE_FALLBACK: Double = 1.0

/**
 * The settings of [RevealPlanner], in milliseconds (DSL section 5). [of] derives them from a compiled plan and its
 * container; a test may build one directly.
 */
public data class RevealSettings(
    public val mode: RevealMode = RevealMode.STEPWISE,
    public val interval: IntervalSpec = IntervalSpec.Between(DEFAULT_INTERVAL_FROM, DEFAULT_INTERVAL_TO),
    /** Null means [interval] (R-REV-02). */
    public val firstDelay: IntervalSpec? = null,
    public val order: RevealOrder = RevealOrder.RANDOM,
    public val rareLast: Boolean = false,
    public val slots: SlotOrder = SlotOrder.RANDOM,
    /** `none`, a color pane such as `gray_pane` or an item id (R-REV-04). */
    public val placeholders: String = "none",
    public val waves: List<RevealWave> = emptyList(),
    public val clock: RevealClock = RevealClock.ALWAYS,
    /** The formula of `scale` without the leading `=`. */
    public val scale: String = "1",
    /** The slots of the container, as `container.rows * 9`. */
    public val slotsTotal: Int = DEFAULT_SLOTS,
    /** The first slot of the container; a chest starts at zero. */
    public val firstSlot: Int = 0,
    /** The radius of `clock: while_near` (DSL section 5). */
    public val nearRadius: Int = DEFAULT_NEAR_RADIUS,
) {
    /** The slots the plan may use. */
    public val slotRange: IntRange get() = firstSlot until firstSlot + slotsTotal

    public companion object {
        private const val DEFAULT_INTERVAL_FROM = 1_000L
        private const val DEFAULT_INTERVAL_TO = 2_000L
        private const val DEFAULT_SLOTS = 27
        private const val DEFAULT_NEAR_RADIUS = 6

        /** The rows of a container are nine slots; the compiler holds it to six. */
        public const val SLOTS_PER_ROW: Int = 9

        /** The settings of a compiled plan in a container. */
        public fun of(
            reveal: ConfigRevealPlan,
            container: DropContainer,
        ): RevealSettings =
            RevealSettings(
                mode = reveal.mode.planMode(),
                interval = spec(reveal.interval),
                firstDelay = reveal.firstDelay?.let(::spec),
                order = reveal.order,
                rareLast = reveal.rareLast,
                slots = reveal.slots,
                placeholders = reveal.placeholders,
                waves = reveal.waves.map { RevealWave(it.count, it.rest, it.pause?.millis) },
                clock = reveal.clock,
                scale = reveal.scale.removePrefix("=").trim(),
                slotsTotal = container.rows * SLOTS_PER_ROW,
                nearRadius = reveal.nearRadius,
            )

        private fun ConfigRevealMode.planMode(): RevealMode =
            when (this) {
                ConfigRevealMode.STEPWISE -> RevealMode.STEPWISE

                ConfigRevealMode.INSTANT -> RevealMode.INSTANT

                // v0.4 modes have no runtime yet; compiled content with one is revealed stepwise (R-REV-09).
                ConfigRevealMode.SCATTER, ConfigRevealMode.PERSONAL -> RevealMode.STEPWISE
            }

        private fun spec(interval: Interval): IntervalSpec =
            when (interval) {
                is Interval.Fixed -> IntervalSpec.Fixed(interval.value.millis)
                is Interval.Between -> IntervalSpec.Between(interval.from.millis, interval.to.millis)
                is Interval.Random -> IntervalSpec.Distributed(interval.distribution)
            }
    }
}

/** One item of `waves`: [count] items, everything left, or only [pause] (DSL section 5, R-REV-05). */
public data class RevealWave(
    public val count: Int? = null,
    public val rest: Boolean = false,
    public val pause: Long? = null,
)

/** Timing of the plan: scatter and personal use stepwise timing with a different delivery mode. */
public enum class RevealMode { STEPWISE, INSTANT }
