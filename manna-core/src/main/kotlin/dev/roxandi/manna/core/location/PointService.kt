// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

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
import dev.roxandi.manna.engine.location.SamplerRequest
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
 * the log with the counters of its rejections (R-LOC-03). A `pregenerated` provider answers from a stock of points its
 * `source` found before (R-LOC-08).
 */
internal class PointService(
    terrain: TerrainView,
    clock: Clock,
    private val random: RandomSource,
    private val logger: Logger,
    private val occupied: () -> List<DropPoint>,
    private val points: () -> Collection<StoredPoint>,
    private val tags: TagMembers = SERVER_TAGS,
) : PointSource {
    private val sampler = LocationSampler(terrain, clock, random)
    private val stock = HashMap<String, ArrayDeque<DropPoint>>()
    private val filling = HashSet<String>()

    // R-LOC-08: one search at a time for each provider, until its stock holds `buffer` points.
    override fun replenish(types: Collection<DropType>) {
        types.filter { it.locations.provider == PREGENERATED }.forEach { type ->
            val definition = type.locations
            val source = definition.source ?: return@forEach
            val key = definition.id ?: type.id
            if ((stock[key]?.size ?: 0) >= definition.buffer || !filling.add(key)) return@forEach
            search(type, PREGENERATED, source, null, quiet = true).whenComplete { point, _ ->
                filling -= key
                point?.let { stock.getOrPut(key, ::ArrayDeque).add(it) }
            }
        }
    }

    /** The points waiting for the provider [key]: its id, or the drop type when it is written in place. */
    fun stocked(key: String): List<DropPoint> = stock[key].orEmpty().toList()

    // A point of the stock is checked again as it is taken; a stale one is dropped and the next one tried.
    private fun pregenerated(
        type: DropType,
        caller: String,
        definition: LocationDef,
        from: DropPoint?,
    ): CompletableFuture<DropPoint?> {
        val source = definition.source
        val next = source?.let { stock[definition.id ?: type.id]?.removeFirstOrNull() }
        return when {
            source == null -> {
                logger.warning("$caller: the provider ${definition.provider} of ${type.id} has no source")
                CompletableFuture.completedFuture(null)
            }

            next == null -> {
                search(type, caller, source, from)
            }

            else -> {
                search(type, caller, at(source, next), from, quiet = true).thenCompose { checked ->
                    checked?.let { CompletableFuture.completedFuture<DropPoint?>(it) }
                        ?: pregenerated(type, caller, definition, from)
                }
            }
        }
    }

    // The rules of the source on the single column of the point.
    private fun at(
        source: LocationDef,
        point: DropPoint,
    ): LocationDef {
        val x = point.x.toInt()
        val z = point.z.toInt()
        return source.copy(
            provider = "random_area",
            worlds = listOf(point.world),
            radius = 0,
            minX = x,
            maxX = x,
            minZ = z,
            maxZ = z,
            attempts = 1,
        )
    }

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
        quiet: Boolean = false,
    ): CompletableFuture<DropPoint?> =
        if (definition.provider == PREGENERATED) {
            pregenerated(type, caller, definition, from)
        } else {
            sample(type, caller, definition, from, quiet)
        }

    private fun sample(
        type: DropType,
        caller: String,
        definition: LocationDef,
        from: DropPoint?,
        quiet: Boolean,
    ): CompletableFuture<DropPoint?> {
        val request = runCatching { samplerRequestOf(definition) }.getOrNull()?.let(::named)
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
                    if (!quiet) {
                        logger.warning(
                            "${report.code} $caller: no point for ${type.id} by ${report.provider} after " +
                                "${report.attempts} candidates: ${report.reasons}",
                        )
                    }
                    null
                }
            }
        }
    }

    private fun named(request: SamplerRequest): SamplerRequest =
        request.copy(
            avoid = terrainIds(request.avoid, false, tags),
            biomes = request.biomes?.let { terrainIds(it, true, tags).toSet() },
            biomesExclude = terrainIds(request.biomesExclude, true, tags).toSet(),
        )

    private fun position(point: DropPoint) = Position(point.world, point.x.toInt(), point.y.toInt(), point.z.toInt())

    private companion object {
        const val PREGENERATED = "pregenerated"
    }
}
