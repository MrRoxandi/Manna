package dev.roxandi.manna.api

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
import java.time.Instant

/**
 * The entry point for addons and bridges.
 *
 * Manna registers the service in the Bukkit services manager when the plugin enables and removes it
 * when the plugin disables, so an addon gets it with
 * `server.servicesManager.load(MannaService::class.java)`.
 */
public interface MannaService {
    /** Carrier types by id (see [Carriers]). */
    public val carriers: Carriers

    /** Container types by id (see [Containers]). */
    public val containers: Containers

    /** Location providers by id (see [LocationProviders]). */
    public val locationProviders: LocationProviders

    /** Item providers by id (see [ItemProviders]). */
    public val itemProviders: ItemProviders

    /** Loot providers by id (see [LootProviders]). */
    public val lootProviders: LootProviders

    /** Mob providers by id (see [MobProviders]). */
    public val mobProviders: MobProviders

    /** The values of the placeholders of DSL section 15, for the bridges of placeholder plugins. */
    public val placeholders: PlaceholderValues

    /** Lets a bridge answer `papi()` or `placeholder()` in the conditions; a later query of a word wins. */
    public fun registerPlaceholderQuery(query: PlaceholderQuery)

    /** Replaces the economy used for paid flares and money rewards. */
    public fun registerEconomyProvider(provider: EconomyProvider)

    /** Registers the bridge used for schematic edits and recovery. */
    public fun registerSchematicProvider(provider: SchematicProvider)

    /** Lets a bridge of a protection plugin judge spawns and openings (R-LOC-02, R-BRG-04). */
    public fun registerProtectionProvider(provider: ProtectionProvider)

    /** Lets a bridge of a model plugin draw `carrier.visual.type: model` (R-CAR-04); a later one replaces the first. */
    public fun registerVisualProvider(provider: VisualProvider)

    /** Lets a bridge keep the temporary regions of `wg_region` (R-BRG-02); a later service replaces the first. */
    public fun registerRegionService(service: RegionService)

    /** Adds a web map for `map_marker` (R-BRG-06); every registered map gets the markers. */
    public fun registerMapMarkerProvider(provider: MapMarkerProvider)

    /** Lets a bridge of a seasons plugin answer `season()` and `temperature()`; a later one replaces the first. */
    public fun registerSeasonProvider(provider: SeasonProvider)

    /**
     * Announces the next known restart for `restart_soon(d)` (R-COND-04).
     *
     * @param at the restart moment, or null to forget the known restart.
     */
    public fun announceRestart(at: Instant?)
}
