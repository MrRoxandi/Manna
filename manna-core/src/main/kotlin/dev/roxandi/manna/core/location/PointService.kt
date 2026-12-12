package dev.roxandi.manna.core.location

import dev.roxandi.manna.core.runtime.PointSource
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.StoredPoint
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.LocationDef
import dev.roxandi.manna.engine.location.LocationSampler
import dev.roxandi.manna.engine.location.PoolPoint
import dev.roxandi.manna.engine.location.Position
import dev.roxandi.manna.engine.location.SamplerContext
import dev.roxandi.manna.engine.location.SamplerState
import dev.roxandi.manna.engine.location.SamplingOutcome
import dev.roxandi.manna.engine.location.TerrainView
import dev.roxandi.manna.engine.location.samplerRequestOf
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.RandomSource
import java.util.concurrent.CompletableFuture
import java.util.logging.Logger
import dev.roxandi.manna.engine.location.ActiveDrop as Occupied

/**
 * The point providers of DSL section 7 (R-LOC-01…07) on the sampler of the engine: a world of the provider is drawn,
 * the active drops keep their `separation`, and a pool reads the points of [points]. A failed search is `MN-LOC-001` in
 * the log with the counters of its rejections (R-LOC-03).
 */
internal class PointService(
    terrain: TerrainView,
    clock: Clock,
    private val random: RandomSource,
    private val logger: Logger,
    private val occupied: () -> List<DropPoint>,
    private val points: () -> Collection<StoredPoint>,
) : PointSource {
    private val sampler = LocationSampler(terrain, clock, random)

    override fun pick(
        type: DropType,
        caller: String,
    ): CompletableFuture<DropPoint?> = search(type, caller, type.locations, null)

    override fun pickFrom(
        type: DropType,
        caller: String,
        definition: LocationDef,
        from: DropPoint,
    ): CompletableFuture<DropPoint?> = search(type, caller, definition, from)

    private fun search(
        type: DropType,
        caller: String,
        definition: LocationDef,
        from: DropPoint?,
    ): CompletableFuture<DropPoint?> {
        val request = runCatching { samplerRequestOf(definition) }.getOrNull()
        val worlds = definition.worlds.ifEmpty { listOfNotNull(from?.world) }
        if (request == null || worlds.isEmpty()) {
            logger.warning("$caller: the provider ${definition.provider} of ${type.id} cannot choose a point")
            return CompletableFuture.completedFuture(null)
        }
        val world = worlds[random.nextInt(worlds.size)]
        val state = SamplerState(activeDrops = occupied().map { Occupied(it.world, it.x.toInt(), it.z.toInt()) })
        val pool =
            points()
                .filter { it.pool == (definition.pool ?: definition.id) }
                .map {
                    PoolPoint(
                        it.world,
                        it.x.toInt(),
                        it.y.toInt(),
                        it.z.toInt(),
                        it.weight.toInt().coerceAtLeast(1),
                    )
                }
        val context = SamplerContext(world, from?.let(::position))
        return sampler.sample(request, context, state, pool).thenApply { outcome: SamplingOutcome ->
            when (outcome) {
                is SamplingOutcome.Found -> {
                    val at = outcome.location
                    DropPoint(at.world, at.x.toDouble(), at.y.toDouble(), at.z.toDouble())
                }

                is SamplingOutcome.Failed -> {
                    val report = outcome.report
                    logger.warning(
                        "${report.code} $caller: no point for ${type.id} by ${report.provider} after " +
                            "${report.attempts} candidates: ${report.reasons}",
                    )
                    null
                }
            }
        }
    }

    private fun position(point: DropPoint) = Position(point.world, point.x.toInt(), point.y.toInt(), point.z.toInt())
}
