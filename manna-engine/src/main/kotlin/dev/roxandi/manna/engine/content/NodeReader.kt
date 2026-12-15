// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

// A reader has one function per value type of the DSL, like the schema vocabulary of Quill.
@file:Suppress("TooManyFunctions", "MagicNumber")

package dev.roxandi.manna.engine.content

import dev.roxandi.manna.engine.domain.Interval
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.ListNode
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.RawNode
import dev.roxandi.quill.core.ScalarNode
import dev.roxandi.quill.core.ScalarType
import dev.roxandi.quill.core.SourcePos
import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.quill.core.value.QColor
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.QId
import dev.roxandi.quill.core.value.QRange
import dev.roxandi.quill.core.value.Rate
import dev.roxandi.quill.core.value.TimeWindow
import dev.roxandi.quill.core.value.ValueRegistry
import dev.roxandi.quill.core.value.ValueType
import java.time.DayOfWeek
import java.time.Duration

/**
 * Reads the values of a compiled tree. The schema already checked every key and filled its defaults, so a missing or
 * wrong value here means the tree was written by hand; the caller's default is used then.
 */
internal class NodeReader(
    private val values: ValueRegistry,
) {
    fun text(node: RawNode?): String? = (node as? ScalarNode)?.takeIf { it.type != ScalarType.NULL }?.value

    fun text(
        node: RawNode?,
        default: String,
    ): String = text(node) ?: default

    fun bool(
        node: RawNode?,
        default: Boolean,
    ): Boolean = parse(values.boolean, node) ?: default

    fun int(
        node: RawNode?,
        default: Int,
    ): Int = parseInt(node) ?: default

    fun intOrNull(node: RawNode?): Int? = parseInt(node)

    fun numberOrNull(node: RawNode?): Double? = text(node)?.toDoubleOrNull()

    fun duration(
        node: RawNode?,
        default: String,
    ): QDuration = parse(values.duration, node) ?: checkNotNull(parse(values.duration, scalar(default)))

    fun durationOrNull(node: RawNode?): QDuration? = parse(values.duration, node)

    fun id(node: RawNode?): QId? = parse(values.id, node)

    fun durationRange(node: RawNode?): QRange<QDuration>? = parse(values.durationRange, node)

    fun distribution(node: RawNode?): Distribution? = parse(values.distribution, node)

    fun cron(node: RawNode?): CronExpr? = parse(values.cron, node)

    /** The map of a section that the schema fills, such as `carrier` or `phases`. */
    fun requiredMap(node: RawNode?): MapNode = map(node) ?: missing("map")

    fun requiredText(node: RawNode?): String = text(node) ?: missing("text")

    fun requiredBool(node: RawNode?): Boolean = parse(values.boolean, node) ?: missing("true or false")

    fun requiredInt(node: RawNode?): Int = parseInt(node) ?: missing("whole number")

    fun requiredNumber(node: RawNode?): Double = numberOrNull(node) ?: missing("number")

    fun requiredDuration(node: RawNode?): QDuration = parse(values.duration, node) ?: missing("duration")

    fun requiredMillis(node: RawNode?): Duration = parse(values.millis, node) ?: missing("milliseconds")

    fun requiredRange(node: RawNode?): QRange<Double> = parse(values.numberRange, node) ?: missing("range")

    fun requiredId(node: RawNode?): QId = parse(values.id, node) ?: missing("id")

    fun requiredColor(node: RawNode?): QColor = parse(values.color, node) ?: missing("color")

    fun requiredRate(node: RawNode?): Rate = parse(values.rate, node) ?: missing("speed")

    fun timeWindow(node: RawNode?): TimeWindow? = parse(values.timeWindow, node)

    fun dayOfWeek(node: RawNode?): DayOfWeek? = parse(values.dayOfWeek, node)

    /** `interval` of a reveal or `every` of a schedule: one duration, a range of them or a distribution. */
    fun interval(node: RawNode?): Interval? {
        val text = text(node) ?: return null
        return if (".." in text) {
            durationRange(node)?.let { Interval.Between(it.from, it.to) }
        } else {
            distribution(node)?.let(Interval::Random) ?: durationOrNull(node)?.let(Interval::Fixed)
        }
    }

    fun requiredInterval(node: RawNode?): Interval = interval(node) ?: missing("interval")

    /** A whole number or a range of them, such as `4` or `4..6`. */
    fun requiredIntRange(node: RawNode?): IntRange =
        parseInt(node)?.let { it..it }
            ?: parse(values.numberRange, node)?.let { range -> range.from.toInt()..range.to.toInt() }
            ?: missing("whole number or range")

    /** The `announce` block of a drop or a flare; [phaseDuration] is its default duration. */
    fun announce(
        node: RawNode?,
        phaseDuration: QDuration,
    ): dev.roxandi.manna.engine.domain.Announce {
        val tree = map(node)
        return dev.roxandi.manna.engine.domain.Announce(
            enabled = bool(tree?.get("enabled"), true),
            precise = bool(tree?.get("precise"), false),
            area = int(tree?.get("area"), 300),
            duration = duration(tree?.get("duration"), "${phaseDuration.ticks}t"),
        )
    }

    fun list(node: RawNode?): List<RawNode> = (node as? ListNode)?.items.orEmpty()

    fun map(node: RawNode?): MapNode? = node as? MapNode

    fun child(
        node: RawNode?,
        key: String,
    ): RawNode? = (node as? MapNode)?.get(key)

    private fun <T> parse(
        type: ValueType<T>,
        node: RawNode?,
    ): T? = node?.let { type.parse(it, DiagnosticSink()) }

    private fun parseInt(node: RawNode?): Int? = parse(values.integer, node)

    private fun missing(what: String): Nothing =
        throw IllegalStateException("the schema did not fill a $what; compile the content before reading it")

    private fun scalar(text: String): ScalarNode = ScalarNode(text, ScalarType.STRING, DEFAULT_POS)
}

private val DEFAULT_POS = SourcePos("default", 1, 1)

/** The entry of [entries] named [text] ignoring case, or [default] when there is none. */
internal fun <E : Enum<E>> enumValue(
    text: String?,
    entries: List<E>,
    default: E,
): E = entries.firstOrNull { it.name.equals(text, ignoreCase = true) } ?: default
