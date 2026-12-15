// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

/** A player of a fake world: a name and a position the test can move. */
public class FakePlayer(
    public val name: String,
    public var x: Double,
    public var y: Double,
    public var z: Double,
) {
    public fun moveTo(
        x: Double,
        y: Double,
        z: Double,
    ): FakePlayer =
        apply {
            this.x = x
            this.y = y
            this.z = z
        }
}

/** The online players of a fake world, keyed by name. */
public class FakePlayers {
    private val byName = LinkedHashMap<String, FakePlayer>()

    public val size: Int
        get() = byName.size

    public fun add(
        name: String,
        x: Double,
        y: Double,
        z: Double,
    ): FakePlayer = FakePlayer(name, x, y, z).also { byName[name] = it }

    public operator fun get(name: String): FakePlayer? = byName[name]

    public fun remove(name: String): FakePlayer? = byName.remove(name)

    /** The online players in join order. */
    public fun all(): List<FakePlayer> = byName.values.toList()
}
