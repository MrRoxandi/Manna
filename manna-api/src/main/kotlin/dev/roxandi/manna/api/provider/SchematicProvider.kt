// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.api.provider

import org.bukkit.Location

/**
 * Pastes and rolls back a schematic around a drop, provided by a WorldEdit bridge (ARCHITECTURE 10).
 */
public interface SchematicProvider {
    /** Loads a file on a worker thread without accessing the world. */
    public fun load(file: String): Schematic

    /** Decodes a durable snapshot on a worker thread. */
    public fun decode(bytes: ByteArray): Schematic
}

/** A prepared clipboard. Both operations run in the region owning the anchor. */
public interface Schematic {
    /** Captures all affected blocks relative to [at], including block entity data. */
    public fun snapshot(at: Location): ByteArray

    /** Applies the clipboard at [at]. Throws on failure so recovery can retry. */
    public fun paste(at: Location)
}
