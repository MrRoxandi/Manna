// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

/**
 * One fake world: its terrain, online players, time and weather. Several instances model a server with
 * several worlds.
 *
 * Weather uses the ids the expressions compare against: `clear`, `rain` and `thunder`.
 */
public class FakeWorld(
    public val name: String = "world",
) {
    public val terrain: FakeTerrain = FakeTerrain()
    public val players: FakePlayers = FakePlayers()

    /** The world time in ticks; 6000 is noon. */
    public var time: Long = 6000L

    public var weather: String = "clear"

    /** Adds an online player at a position. */
    public fun join(
        name: String,
        x: Double,
        y: Double,
        z: Double,
    ): FakePlayer = players.add(name, x, y, z)
}
