// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.carrier

import dev.roxandi.manna.engine.domain.DropCarrier

/**
 * The vertical path of a `sky_fall` carrier (R-CAR-02): [height] blocks at [blocksPerMilli], the last
 * [brakeDistance] blocks at the speed times [brakeFactor]. Pure, so the machine and the displays agree on the time.
 */
public class FallPath(
    public val height: Double,
    private val blocksPerMilli: Double,
    brakeDistance: Double,
    brakeFactor: Double,
) {
    private val brake = brakeDistance.coerceIn(0.0, height.coerceAtLeast(0.0))
    private val slow = blocksPerMilli * brakeFactor.coerceIn(MIN_FACTOR, 1.0)
    private val fastMillis = if (blocksPerMilli > 0) (height - brake) / blocksPerMilli else 0.0

    /** How long the fall takes, in milliseconds. */
    public val millis: Long =
        if (height <= 0 || blocksPerMilli <= 0) 0 else (fastMillis + brake / slow).toLong()

    /** Blocks above the landing point [elapsed] milliseconds after the fall began; 0 once landed. */
    public fun heightAt(elapsed: Long): Double {
        if (millis == 0L || elapsed >= millis) return 0.0
        val t = elapsed.coerceAtLeast(0).toDouble()
        return if (t <=
            fastMillis
        ) {
            height - t * blocksPerMilli
        } else {
            (brake - (t - fastMillis) * slow).coerceAtLeast(0.0)
        }
    }

    public companion object {
        private const val MIN_FACTOR = 0.01

        /** The path of a compiled carrier, started [height] blocks up (the runtime may lower it under the roof). */
        public fun of(
            carrier: DropCarrier,
            height: Double = carrier.fromHeight.toDouble(),
        ): FallPath {
            val speed = carrier.speed
            val perMilli = if (speed.per.millis > 0) speed.amount / speed.per.millis else 0.0
            return FallPath(height, perMilli, carrier.brakeDistance.toDouble(), carrier.brakeFactor)
        }
    }
}
