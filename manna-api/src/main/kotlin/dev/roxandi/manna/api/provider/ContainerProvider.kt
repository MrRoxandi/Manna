package dev.roxandi.manna.api.provider

import org.bukkit.Location

/**
 * Renders a drop container as furniture of another plugin, for `container.type: furniture`
 * (DSL section 3.2).
 *
 * The loot itself stays in Manna's virtual container; the bridge only shows the furniture and
 * forwards its clicks.
 */
public interface ContainerProvider {
    /**
     * Places the furniture at [location].
     *
     * @param rows the container height in rows, 1 to 6.
     * @param title the container title as a MiniMessage string.
     * @return true when the furniture was placed.
     */
    public fun place(
        location: Location,
        rows: Int,
        title: String,
    ): Boolean

    /**
     * Removes the furniture placed at [location].
     *
     * @return true when something was removed; removing twice is not an error.
     */
    public fun remove(location: Location): Boolean
}
