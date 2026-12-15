// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.testkit

/**
 * A terrain whose height, biome and fluid are whatever the test configured for a coordinate.
 *
 * Heights and biomes are per block column; fluids are per block. An unconfigured lookup returns `null`,
 * so a test notices a coordinate it forgot to set instead of reading a made-up default.
 */
public class FakeTerrain {
    private val heights = HashMap<Column, Int>()
    private val biomes = HashMap<Column, String>()
    private val fluids = HashMap<Block, String>()

    /** The surface height at `x, z`, or `null` when the column was not configured. */
    public fun height(
        x: Int,
        z: Int,
    ): Int? = heights[Column(x, z)]

    /** The biome id at `x, z`, or `null` when the column was not configured. */
    public fun biome(
        x: Int,
        z: Int,
    ): String? = biomes[Column(x, z)]

    /** The fluid id at `x, y, z`, or `null` when the block was not configured. */
    public fun fluid(
        x: Int,
        y: Int,
        z: Int,
    ): String? = fluids[Block(x, y, z)]

    public fun setHeight(
        x: Int,
        z: Int,
        height: Int,
    ): FakeTerrain = apply { heights[Column(x, z)] = height }

    public fun setBiome(
        x: Int,
        z: Int,
        biome: String,
    ): FakeTerrain = apply { biomes[Column(x, z)] = biome }

    public fun setFluid(
        x: Int,
        y: Int,
        z: Int,
        fluid: String,
    ): FakeTerrain = apply { fluids[Block(x, y, z)] = fluid }

    private data class Column(
        val x: Int,
        val z: Int,
    )

    private data class Block(
        val x: Int,
        val y: Int,
        val z: Int,
    )
}
