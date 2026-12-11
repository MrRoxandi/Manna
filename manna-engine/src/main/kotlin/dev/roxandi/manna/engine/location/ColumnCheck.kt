package dev.roxandi.manna.engine.location

/**
 * The checks of R-LOC-02 of one loaded column: the biome, the block under the crate, the players around it, the
 * separation from the active drops, the relief of the 3×3 square, the sky and the claim. The checks chain in that
 * order, and [reject] names the first one that fails, or null when the column passes every one of them.
 *
 * @param avoid patterns that match no block under the crate, such as `water` or `#minecraft:leaves`
 * @param active the crates of active drops, for `separation`
 */
internal class ColumnCheck(
    private val terrain: TerrainView,
    private val rules: SamplerRequest,
    private val avoid: Set<String>,
    private val active: List<ActiveDrop>,
) {
    /** The first check that rejects [candidate] with the loaded [column], or null when the column passes. */
    fun reject(
        candidate: Candidate,
        column: Surface,
        flat: Boolean,
    ): RejectionReason? =
        biome(column)
            ?: block(column)
            ?: players(candidate)
            ?: separation(candidate)
            ?: relief(candidate, column, flat)
            ?: sky(candidate, column)
            ?: claim(candidate)

    private fun biome(surface: Surface): RejectionReason? {
        val allowed = rules.biomes?.contains(surface.biome)
        return if (allowed == false || surface.biome in rules.biomesExclude) RejectionReason.BIOME else null
    }

    private fun block(surface: Surface): RejectionReason? = if (surface.block in avoid) RejectionReason.BLOCK else null

    private fun players(candidate: Candidate): RejectionReason? {
        if (rules.playersMin <= 0) return null
        val around = terrain.playersAround(candidate.world, candidate.x, candidate.z, rules.playersMin).guard().join()
        return if (around == null || around > 0) RejectionReason.PLAYERS else null
    }

    /** R-LOC-02: closer than `separation` to the crate of an active drop is rejected. */
    private fun separation(candidate: Candidate): RejectionReason? {
        val separation = rules.separation.toLong() * rules.separation
        val near =
            active.any { drop ->
                drop.world == candidate.world &&
                    squared(drop.x.toLong() - candidate.x, drop.z.toLong() - candidate.z) < separation
            }
        return if (near) RejectionReason.SEPARATION else null
    }

    /** The relief of the 3×3 square: the highest column minus the lowest may not exceed `flat`. */
    private fun relief(
        candidate: Candidate,
        column: Surface,
        flat: Boolean,
    ): RejectionReason? {
        if (!flat) return null
        val tops =
            NEIGHBOURS.map { (dx, dz) ->
                val neighbour = terrain.surface(candidate.world, candidate.x + dx, candidate.z + dz).guard().join()
                neighbour?.topY ?: column.topY
            }
        return if (tops.max() > tops.min() + rules.flat) RejectionReason.FLAT else null
    }

    /** The sky: the block below the sky height must be air (R-LOC-02, `require_sky`). */
    private fun sky(
        candidate: Candidate,
        column: Surface,
    ): RejectionReason? {
        val height = terrain.skyHeight(candidate.world)
        val open = column.topY + 1 >= height || isAir(candidate, height)
        return if (rules.requireSky && !open) RejectionReason.SKY else null
    }

    private fun isAir(
        candidate: Candidate,
        height: Int,
    ): Boolean = terrain.blockAt(candidate.world, candidate.x, height - 1, candidate.z).guard().join() == AIR

    private fun claim(candidate: Candidate): RejectionReason? {
        if (!rules.avoidClaims) return null
        val allowed = terrain.isClaimAllowed(candidate.world, candidate.x, candidate.z).guard().join()
        return if (allowed == true) null else RejectionReason.CLAIM
    }

    private companion object {
        const val AIR = "minecraft:air"
        val NEIGHBOURS = listOf(-1 to -1, 0 to -1, 1 to -1, -1 to 0, 1 to 0, -1 to 1, 0 to 1, 1 to 1)
    }
}

private fun squared(
    dx: Long,
    dz: Long,
): Long = dx * dx + dz * dz
