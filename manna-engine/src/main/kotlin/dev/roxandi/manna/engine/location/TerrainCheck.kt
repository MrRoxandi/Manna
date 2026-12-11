package dev.roxandi.manna.engine.location

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletableFuture.completedFuture

/**
 * The checks of R-LOC-02 for one candidate column, cheapest first: the world, the border and the spawn distance, then
 * the surface (which loads the chunk) and the checks of [ColumnCheck]. Each check runs only when every cheaper one has
 * passed; a query that fails rejects the candidate as [RejectionReason.CHUNK] instead of failing the search.
 *
 * @param avoid patterns that match no block under the crate, such as `water` or `#minecraft:leaves`
 * @param active the crates of active drops, for `separation`
 */
internal class TerrainCheck(
    terrain: TerrainView,
    private val rules: SamplerRequest,
    avoid: Set<String>,
    active: List<ActiveDrop>,
) {
    private val terrain: TerrainView = terrain
    private val column = ColumnCheck(terrain, rules, avoid, active)

    /** Checks [candidate]; [flat] tells whether the relief of the 3×3 square applies (`pool` skips it, R-LOC-04). */
    fun check(
        candidate: Candidate,
        flat: Boolean,
    ): CompletableFuture<CheckResult> = completedFuture(verify(candidate, flat))

    private fun verify(
        candidate: Candidate,
        flat: Boolean,
    ): CheckResult = cheap(candidate).let { rejected -> rejected ?: columnOf(candidate, flat) }

    /** R-LOC-02, the checks that need no chunk: the world, the border and the spawn distance. */
    private fun cheap(candidate: Candidate): CheckResult? =
        (world(candidate) ?: border(candidate) ?: spawn(candidate))?.let(CheckResult::Rejected)

    private fun world(candidate: Candidate): RejectionReason? =
        if (answers(terrain.isWorldAllowed(candidate.world)) == true) null else RejectionReason.WORLD

    private fun border(candidate: Candidate): RejectionReason? =
        if (answers(terrain.isInsideBorder(candidate.world, candidate.x, candidate.z)) == true) {
            null
        } else {
            RejectionReason.BORDER
        }

    private fun spawn(candidate: Candidate): RejectionReason? {
        val distance = answers(terrain.distanceFromSpawn(candidate.world, candidate.x, candidate.z))
        return if (distance == null || distance < rules.minFromSpawn) RejectionReason.SPAWN else null
    }

    /** The column: the surface query loads the chunk, then the rest of the checks chain from it. */
    private fun columnOf(
        candidate: Candidate,
        flat: Boolean,
    ): CheckResult {
        val surface =
            answers(terrain.surface(candidate.world, candidate.x, candidate.z))
                ?: return CheckResult.Rejected(RejectionReason.CHUNK)
        return column.reject(candidate, surface, flat)?.let(CheckResult::Rejected)
            ?: CheckResult.Passed(
                SampledLocation(candidate.world, candidate.x, surface.topY + 1, candidate.z, surface.biome),
            )
    }

    /** The answer of a query, or null when it has not answered or has failed. */
    private fun <T> answers(future: CompletableFuture<T>): T? = future.guard().join()
}
