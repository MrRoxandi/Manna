package dev.roxandi.manna.api.registry

import dev.roxandi.manna.api.provider.CarrierType
import dev.roxandi.manna.api.provider.ContainerType
import dev.roxandi.manna.api.provider.ItemProvider
import dev.roxandi.manna.api.provider.LocationProvider
import dev.roxandi.manna.api.provider.LootProvider
import dev.roxandi.manna.api.provider.MobProvider

/**
 * Carrier types by id: how a drop appears (R-CAR-02, R-CAR-03).
 *
 * The core registers the built-in `sky_fall` and `appear`; addons add their own.
 */
public class Carriers : Registry<CarrierType>("carrier")

/**
 * Container types by id: where the loot of a drop lives (`virtual`), or which bridge renders it
 * (`furniture`, DSL section 3.2).
 */
public class Containers : Registry<ContainerType>("container")

/**
 * Location providers by id: how the spawn point of a drop is chosen (R-LOC-01).
 *
 * The core registers the built-in providers from the `locations` category and each registered type
 * becomes a reference usable in `locations:`.
 */
public class LocationProviders : Registry<LocationProvider>("location provider")

/**
 * Item providers by id: they turn a config item id into an item and recognise such items again
 * (ARCHITECTURE section 10). The core registers the vanilla provider.
 */
public class ItemProviders : Registry<ItemProvider>("item provider")

/**
 * Loot providers by id: external loot tables that feed a roll, for example `table: roseloot:id`
 * (R-LOOT-05).
 */
public class LootProviders : Registry<LootProvider>("loot provider")

/** Mob providers by id: the mobs of `spawn_mob{mythic}` (R-BRG-05). */
public class MobProviders : Registry<MobProvider>("mob provider")
