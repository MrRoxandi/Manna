// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.worldedit

import com.sk89q.worldedit.extent.clipboard.Clipboard
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader
import com.sk89q.worldedit.extent.clipboard.io.ClipboardWriter
import com.sk89q.worldedit.math.BlockVector3
import com.sk89q.worldedit.regions.CuboidRegion
import com.sk89q.worldedit.world.block.BaseBlock
import dev.roxandi.manna.api.MannaService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.verify
import org.bukkit.Location
import org.bukkit.World
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.OutputStream
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile

class WorldEditBridgeTest {
    private val service = mockk<MannaService>(relaxed = true)
    private val plugin = mockk<Plugin>()
    private val bridge = WorldEditBridge(plugin, service)

    @Test
    fun `registration keeps file access below the plugin schematic folder`(
        @TempDir root: Path,
    ) {
        every { plugin.dataFolder } returns root.toFile()
        root.resolve("schematics").createDirectories()
        root.resolve("outside.schem").createFile()
        bridge.enable()
        verify { service.registerSchematicProvider(bridge) }
        shouldThrow<IllegalArgumentException> { bridge.load("../outside.schem") }
    }

    @Test
    fun `a decoded clipboard snapshots and pastes at the integer anchor`() {
        val world = mockk<World>()
        val extent = mockk<com.sk89q.worldedit.world.World>()
        val at = Location(world, -0.5, 65.2, 1.1)
        val point = BlockVector3.at(-1, 65, 1)
        val source = mockk<Clipboard>()
        val block = mockk<BaseBlock>()
        every { source.origin } returns point
        every { source.region } returns CuboidRegion(point, point)
        every { source.getFullBlock(point) } returns block
        every { extent.getFullBlock(point) } returns block
        every { block.toBaseBlock() } returns block
        every { extent.setBlock(point, block) } returns true
        val format = BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC
        val reader = mockk<ClipboardReader>(relaxed = true)
        val writer = mockk<ClipboardWriter>(relaxed = true)
        every { reader.read() } returns source
        mockkObject(format) {
            every { format.getReader(any()) } returns reader
            every { format.getWriter(any()) } answers {
                firstArg<OutputStream>().write(42)
                writer
            }
            bridge.decode(byteArrayOf(42))
            verify { reader.read() }
            val edit = Blocks(source) { extent }
            edit.snapshot(at).single().toInt() shouldBe 42
            edit.paste(at)
            verify { writer.write(any()) }
            verify { extent.setBlock(point, block) }
        }
    }
}
