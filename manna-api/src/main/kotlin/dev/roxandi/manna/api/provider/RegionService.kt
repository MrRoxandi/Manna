package dev.roxandi.manna.api.provider

import dev.roxandi.manna.api.DropId
import org.bukkit.Location

/**
 * Keeps a temporary region around a drop, created by the `wg_region` action and removed on cleanup
 * (R-BRG-02, R-DESP-05).
 */
public interface RegionService {
    /**
     * Creates the region of [dropId] around [location].
     *
     * @param radius the region radius in blocks.
     * @return true when the region exists; false keeps the drop running without protection.
     */
    public fun create(
        dropId: DropId,
        location: Location,
        radius: Int,
    ): Boolean

    /** Removes the region of [dropId]; removing twice is not an error. */
    public fun remove(dropId: DropId)
}
