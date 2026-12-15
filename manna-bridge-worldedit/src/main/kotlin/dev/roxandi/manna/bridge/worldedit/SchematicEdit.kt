// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.bridge.worldedit

import com.sk89q.worldedit.extent.Extent
import com.sk89q.worldedit.extent.clipboard.BlockArrayClipboard
import com.sk89q.worldedit.extent.clipboard.Clipboard
import com.sk89q.worldedit.math.BlockVector3
import java.nio.file.Path
import kotlin.io.path.isRegularFile

/** Resolve links before checking containment, including links in intermediate directories. */
internal fun schematicFile(
    directory: Path,
    name: String,
): Path {
    require(!Path.of(name).isAbsolute)
    val root = directory.toRealPath()
    val file = root.resolve(name).toRealPath()
    require(file.startsWith(root) && file.isRegularFile())
    return file
}

/** The same origin translation is used to capture, paste and undo full blocks, including block entity data. */
internal class SchematicEdit(
    private val source: Clipboard,
    at: BlockVector3,
) {
    private val offset = at.subtract(source.origin)

    fun snapshot(world: Extent): Clipboard {
        val original = BlockArrayClipboard(source.region)
        original.origin = source.origin
        for (point in source.region) {
            original.setBlock(point, world.getFullBlock(point.add(offset)))
        }
        return original
    }

    fun paste(world: Extent) {
        for (point in source.region) {
            val target = point.add(offset)
            val block = source.getFullBlock(point)
            // WorldEdit also returns false when the requested block is already present.
            check(world.setBlock(target, block) || world.getFullBlock(target) == block) {
                "Could not set block at $target"
            }
        }
    }
}
