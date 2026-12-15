// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.worldedit

import com.sk89q.worldedit.bukkit.BukkitAdapter
import com.sk89q.worldedit.extent.Extent
import com.sk89q.worldedit.extent.clipboard.Clipboard
import com.sk89q.worldedit.extent.clipboard.io.BuiltInClipboardFormat
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats
import com.sk89q.worldedit.math.BlockVector3
import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.provider.Schematic
import dev.roxandi.manna.api.provider.SchematicProvider
import org.bukkit.Location
import org.bukkit.plugin.Plugin
import java.io.ByteArrayOutputStream
import java.nio.file.Files

/** Loads schematics below Manna's data directory. */
public class WorldEditBridge(
    private val plugin: Plugin,
    private val service: MannaService,
) : SchematicProvider {
    public fun enable() {
        service.registerSchematicProvider(this)
    }

    override fun load(file: String): Schematic {
        val path = schematicFile(plugin.dataFolder.toPath().resolve("schematics"), file)
        val format = requireNotNull(ClipboardFormats.findByFile(path.toFile())) { "Unknown schematic: $file" }
        return Files.newInputStream(path).use { input -> format.getReader(input).use { Blocks(it.read()) } }
    }

    override fun decode(bytes: ByteArray): Schematic =
        BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getReader(bytes.inputStream()).use { Blocks(it.read()) }
}

internal class Blocks(
    private val clipboard: Clipboard,
    private val world: (Location) -> Extent = { BukkitAdapter.adapt(it.world) },
) : Schematic {
    private fun edit(at: Location) = SchematicEdit(clipboard, BlockVector3.at(at.blockX, at.blockY, at.blockZ))

    override fun snapshot(at: Location): ByteArray {
        val saved = edit(at).snapshot(world(at))
        val bytes = ByteArrayOutputStream()
        BuiltInClipboardFormat.SPONGE_V3_SCHEMATIC.getWriter(bytes).use { it.write(saved) }
        return bytes.toByteArray()
    }

    override fun paste(at: Location) {
        edit(at).paste(world(at))
    }
}
