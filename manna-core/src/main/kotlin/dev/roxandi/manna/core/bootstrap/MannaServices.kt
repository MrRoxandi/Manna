package dev.roxandi.manna.core.bootstrap

import dev.roxandi.manna.api.MannaService
import dev.roxandi.manna.api.registry.Carriers
import dev.roxandi.manna.api.registry.Containers
import dev.roxandi.manna.api.registry.ItemProviders
import dev.roxandi.manna.api.registry.LocationProviders
import dev.roxandi.manna.api.registry.LootProviders
import java.time.Instant

/** The service Manna publishes while it is enabled; its registries live as long as the plugin does. */
internal class MannaServices : MannaService {
    override val carriers = Carriers()

    override val containers = Containers()

    override val locationProviders = LocationProviders()

    override val itemProviders = ItemProviders()

    override val lootProviders = LootProviders()

    /** The announced restart, read by `restart_soon(d)` once the engine exists (R-COND-04). */
    internal var restartAt: Instant? = null
        private set

    override fun announceRestart(at: Instant?) {
        restartAt = at
    }
}
