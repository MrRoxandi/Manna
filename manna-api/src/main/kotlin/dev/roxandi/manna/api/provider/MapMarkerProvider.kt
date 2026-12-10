package dev.roxandi.manna.api.provider

import dev.roxandi.manna.api.DropId
import org.bukkit.Location

/**
 * Places a marker of a drop on a web map (R-BRG-06).
 *
 * The marker is removed with the drop on cleanup (R-DESP-05).
 */
public interface MapMarkerProvider {
    /**
     * Adds the marker of [dropId].
     *
     * @param icon the icon id the map understands, from `map_marker{icon}`.
     * @param label the marker label.
     * @param precise true for the exact point, false for the announced area.
     * @return true when the marker is visible.
     */
    public fun add(
        dropId: DropId,
        location: Location,
        icon: String,
        label: String,
        precise: Boolean,
    ): Boolean

    /** Removes the marker of [dropId]; removing twice is not an error. */
    public fun remove(dropId: DropId)
}
