package dev.roxandi.manna.core.bootstrap

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.placeholder.PlaceholderQuery
import dev.roxandi.manna.api.placeholder.PlaceholderValues
import dev.roxandi.manna.api.provider.EconomyProvider
import dev.roxandi.manna.api.provider.MapMarkerProvider
import dev.roxandi.manna.api.provider.ProtectionProvider
import dev.roxandi.manna.api.provider.RegionService
import dev.roxandi.manna.api.provider.SchematicProvider
import dev.roxandi.manna.api.provider.SeasonProvider
import dev.roxandi.manna.api.provider.VisualProvider
import dev.roxandi.manna.api.registry.Carriers
import dev.roxandi.manna.api.registry.Containers
import dev.roxandi.manna.api.registry.ItemProviders
import dev.roxandi.manna.api.registry.LocationProviders
import dev.roxandi.manna.api.registry.LootProviders
import dev.roxandi.manna.api.registry.MobProviders
import dev.roxandi.manna.core.protection.Protections
import org.bukkit.entity.Player
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** The service Manna publishes while it is enabled; its registries live as long as the plugin does. */
internal class MannaServices : MannaService {
    override val carriers = Carriers()

    override val containers = Containers()

    override val locationProviders = LocationProviders()

    override val itemProviders = ItemProviders()

    override val lootProviders = LootProviders()
    override val mobProviders = MobProviders()

    /** What the running core answers to the placeholders; none while Manna is stopped. */
    @Volatile
    internal var source: PlaceholderValues? = null

    override val placeholders = PlaceholderValues { key, player -> source?.resolve(key, player) }

    /** The protection bridges, read by the point choice, the containers and the conditions. */
    internal val protections = Protections()

    @Volatile
    internal var economy: EconomyProvider? = null
        private set

    override fun registerEconomyProvider(provider: EconomyProvider) {
        economy = provider
    }

    @Volatile
    internal var schematics: SchematicProvider? = null
        private set

    override fun registerSchematicProvider(provider: SchematicProvider) {
        schematics = provider
    }

    /** The model bridge, read by the carriers as they appear (R-CAR-04). */
    internal var visuals: VisualProvider? = null

    override fun registerVisualProvider(provider: VisualProvider) {
        visuals = provider
    }

    override fun registerProtectionProvider(provider: ProtectionProvider) = protections.register(provider)

    override fun registerRegionService(service: RegionService) = protections.register(service)

    /** The web map bridges. */
    internal val maps = CopyOnWriteArrayList<MapMarkerProvider>()

    override fun registerMapMarkerProvider(provider: MapMarkerProvider) {
        maps += provider
    }

    /** The seasons bridge, read by the conditions. */
    internal var seasons: SeasonProvider? = null

    override fun registerSeasonProvider(provider: SeasonProvider) {
        seasons = provider
    }

    private val queries = ConcurrentHashMap<String, PlaceholderQuery>()

    override fun registerPlaceholderQuery(query: PlaceholderQuery) {
        queries[query.word] = query
    }

    /** The query of [word] for the conditions, or null when no bridge answers it (R-BRG-01). */
    internal fun query(
        word: String,
        text: String,
        player: Player?,
    ): String? = queries[word]?.query(text, player)

    /** The announced restart, read by `restart_soon(d)` once the engine exists (R-COND-04). */
    internal var restartAt: Instant? = null
        private set

    override fun announceRestart(at: Instant?) {
        restartAt = at
    }
}
