package dev.roxandi.manna.api.provider

import dev.roxandi.manna.api.DropId
import org.bukkit.Location

/**
 * Spawns and counts drop guards through another plugin (R-BRG-05).
 *
 * Every spawned guard is tagged with the drop id, so `guards_alive()` and
 * `landed.lock_until_guards_dead` can follow it.
 */
public interface MobProvider {
    /**
     * Spawns guards around [location] and tags them with [dropId].
     *
     * @param mythicId the mob id from `spawn_mob{mythic}`.
     * @param count how many guards to spawn.
     * @param radius the radius around [location] to spread them over.
     * @return how many guards were spawned.
     */
    public fun spawnGuards(
        dropId: DropId,
        mythicId: String,
        count: Int,
        location: Location,
        radius: Int,
    ): Int

    /** The number of live guards tagged with [dropId]. */
    public fun guardsAlive(dropId: DropId): Int
}
