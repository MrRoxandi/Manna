package dev.roxandi.manna.api.provider

import org.bukkit.Location

/**
 * Answers whether a point may host a drop or be opened (R-LOC-02).
 *
 * The flags `manna-spawn` and `manna-open` of a region map onto the two checks (R-BRG-02); claim
 * plugins answer both with their claim rules (R-BRG-04).
 */
public interface ProtectionProvider {
    /** Whether the drop may spawn at [location]; false rejects the candidate. */
    public fun canSpawn(location: Location): Boolean

    /** Whether players may open a drop at [location]. */
    public fun canOpen(location: Location): Boolean
}
