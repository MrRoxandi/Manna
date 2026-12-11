package dev.roxandi.manna.api.provider

import org.bukkit.Location

/**
 * Pastes and rolls back a schematic around a drop, provided by a WorldEdit bridge (ARCHITECTURE 10).
 */
public interface SchematicProvider {
    /**
     * Pastes [schematic] at [location].
     *
     * @return a handle for [undo], or null when the paste failed.
     */
    public fun paste(
        schematic: String,
        location: Location,
    ): String?

    /** Rolls back what [handle] pasted; returning twice is not an error. */
    public fun undo(handle: String)
}
