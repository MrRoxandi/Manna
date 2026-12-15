// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.worldedit

import com.sk89q.worldedit.extent.Extent
import com.sk89q.worldedit.extent.clipboard.Clipboard
import com.sk89q.worldedit.math.BlockVector3
import com.sk89q.worldedit.regions.CuboidRegion
import com.sk89q.worldedit.world.block.BaseBlock
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile

class SchematicEditTest {
    @Test
    fun `the saved clipboard restores full blocks after the original edit is gone`() {
        val source = mockk<Clipboard>()
        val world = mockk<Extent>()
        val origin = BlockVector3.at(4, 5, 6)
        val at = BlockVector3.at(-3, 70, 10)
        val left = at.subtract(1, 0, 0)
        val region = CuboidRegion(origin.subtract(1, 0, 0), origin)
        every { source.region } returns region
        every { source.origin } returns origin
        val original = mapOf(left to mockk<BaseBlock>(), at to mockk<BaseBlock>())
        original.values.forEach { block -> every { block.toBaseBlock() } returns block }
        val blocks = original.toMutableMap()
        val replacement = mockk<BaseBlock>()
        every { source.getFullBlock(any()) } returns replacement
        every { world.getFullBlock(any()) } answers { blocks.getValue(firstArg()) }
        every { world.setBlock(any(), any<BaseBlock>()) } answers {
            blocks[firstArg()] = secondArg()
            true
        }

        val snapshot = SchematicEdit(source, at).snapshot(world)
        blocks shouldBe original
        SchematicEdit(source, at).paste(world)
        blocks shouldBe mapOf(left to replacement, at to replacement)
        SchematicEdit(snapshot, at).paste(world)
        blocks shouldBe original
        every { world.setBlock(any(), any<BaseBlock>()) } returns false
        SchematicEdit(snapshot, at).paste(world)
        blocks shouldBe original
        shouldThrow<IllegalStateException> { SchematicEdit(source, at).paste(world) }
    }

    @Test
    fun `only regular files below the schematic directory can be loaded`(
        @TempDir root: Path,
    ) {
        val folder = root.resolve("schematics").createDirectories()
        val file = folder.resolve("crate.schem").createFile()
        root.resolve("outside.schem").createFile()
        schematicFile(folder, "crate.schem") shouldBe file.toRealPath()
        shouldThrow<IllegalArgumentException> { schematicFile(folder, "../outside.schem") }
        shouldThrow<IllegalArgumentException> { schematicFile(folder, ".") }
        shouldThrow<IllegalArgumentException> { schematicFile(folder, file.toString()) }
    }
}
