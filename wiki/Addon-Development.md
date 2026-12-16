# Addon development

Manna has a public API in the module `manna-api`. An addon is a normal Paper plugin that can add:

- **conditions**: functions for expressions, like `moon_is_blue()`;
- **mechanics, targeters and events** for `on:` blocks, like `confetti{amount=30} @all`;
- **carriers**: new ways for a crate to move, used as `carrier: { type: balloon }`;
- **providers** for items, loot, locations, mobs, economy, protection, maps, schematics, seasons and visuals.

## Dependency

```kotlin
repositories { mavenCentral() }
dependencies { compileOnly("io.github.mrroxandi.manna:manna-api:0.1.0") }
```

The API is checked for binary compatibility on every build.
JitPack also serves it: add `maven("https://jitpack.io")` and use the coordinates JitPack shows for the tag.

Declare Manna as a dependency in `paper-plugin.yml` so it loads first:

```yaml
dependencies:
  server:
    Manna:
      load: BEFORE
      required: true
      join-classpath: true
```

## The extension

Implement `MannaExtension` and add it to the `MannaVocabulary` service while your plugin loads, **before** Manna compiles
its content:

```kotlin
public open class ExampleAddon : JavaPlugin() {
    override fun onLoad() {
        val vocabulary = server.servicesManager.load(MannaVocabulary::class.java)
        checkNotNull(vocabulary) { "Manna is not installed" }.add(MoonExtension(server))
    }
}

public class MoonExtension(private val server: Server) : MannaExtension {
    // A carrier gives the height of the crate relative to the landing point, from the progress of the fall (0 to 1)
    // and the distance (`from_height`). This one rises from under the ground.
    override val carriers: Map<String, CarrierType> =
        mapOf("balloon" to CarrierType { progress, distance -> (progress - 1) * distance })

    override fun actions(registry: ActionRegistry) {
        registry.mechanic(MechanicDef("confetti", mapOf("amount" to ValueRegistry().integer)))
    }

    override fun expressions(scope: ExprScope) {
        scope.function("moon_is_blue", emptyList(), Boolean::class)
    }

    override fun value(name: String, args: List<Any>): Any? = if (name == "moon_is_blue") fullMoon() else null

    override fun run(mechanic: String, args: Map<String, Any>, targets: List<Any>): Boolean {
        if (mechanic != "confetti") return false
        // spawn particles at every target
        return true
    }
}
```

| Member | Called | Notes |
| --- | --- | --- |
| `actions` | while the content compiles | declare mechanics, targeters, events and their arguments |
| `expressions` | while the content compiles | declare functions and variables |
| `value` | when a condition is evaluated | on the thread that evaluates it, so read only what you are given |
| `run` | when the action runs | return `true` if you handled it |
| `carriers` | while the content compiles | by the id that `carrier.type` uses |

Words an addon adds are known after `/manna reload` when the addon joins a running server. They are checked when the
content loads like the built-in ones.

A complete working example with a test is in
[`examples/addon-example`](https://github.com/MrRoxandi/Manna/tree/main/examples/addon-example).

## The service

`MannaService`, from Bukkit's services manager, is for bridges: `registerEconomyProvider`, `registerSchematicProvider`,
`registerProtectionProvider`, `registerVisualProvider`, `registerRegionService`, `registerMapMarkerProvider`,
`registerSeasonProvider`, `registerPlaceholderQuery`, `announceRestart`, and the registries of containers, location,
item, loot and mob providers.

## Paper events

Register Bukkit listeners as usual. These events observe Manna's runtime and are independent of the YAML
`on:` actions. Listeners that are only interested in the result should use the post-event rather than inferring
success from an uncancelled attempt.

| Event | When it fires | Cancellation |
| --- | --- | --- |
| `MannaDropScheduleEvent` | A schedule is about to create its drop. | Skip this firing, not the schedule's next firing. |
| `MannaDropCreateEvent` | Any eligible creation, after Manna's checks and before activation or flare payment. | No drop is created, and no flare is charged or consumed. |
| `MannaDropCreatedEvent` | The runtime activates a new drop. | — |
| `MannaDropSpawnEvent` | A drop is about to show its carrier, possibly after its announcement. | The existing drop ends with `cancelled` without spawning its carrier. Flare payment or consumption may already have occurred. |
| `MannaDropPhaseEvent` | The state machine enters a phase. A skipped phase is not reported. | — |
| `MannaDropCountdownEvent` | A configured countdown mark fires. Includes the threshold and remaining milliseconds. | — |
| `MannaDropUnlockedEvent` | An existing lock is lifted. An already unlocked crate does not emit it. | — |
| `MannaDropOpenAttemptEvent` | A player tries to start opening an eligible crate. | Do not start opening. |
| `MannaDropOpeningEvent` | An opening starts, reaches a progress milestone, is interrupted, or completes. | — |
| `MannaLootRollEvent` | Landing produces the drop's loot plan. | — |
| `MannaLootRevealEvent` | One entry becomes available in the reveal plan. | — |
| `MannaLootTakeEvent` | An eligible player attempts to take one entry. | Keep that entry in the drop; no loot is transferred. |
| `MannaLootTakenEvent` | Delivery of a loot entry has been confirmed. Contains the recipient UUID and the loot snapshot. | — |
| `MannaLootDeniedEvent` | Manna rejects a take through the drop machine. | — |
| `MannaDropProximityEvent` | Sampled positions show a player entering or leaving the 32-block radius. Observed only while a listener is registered; cleanup does not synthesize leaves. | — |
| `MannaDropNearbyDeathEvent` | A player dies within 32 blocks of a drop. Observed only while a listener is registered. | — |
| `MannaDropAnomalyEvent` | Manna detects a player activity anomaly. Includes the flag and details. | — |
| `MannaFlareUsedEvent` | A flare is successfully consumed for a created drop. | — |
| `MannaDropEndEvent` | The drop logically ends with its final reason. | — |

These events run synchronously on Manna's coordinator: the main server thread on Paper and the global region
on Folia. Keep listeners short, and do not block the coordinator or wait for another scheduler. On Folia, schedule
player or world changes on the owning entity or region scheduler; holding a `Player` or `Location` from an event
does not give the listener ownership of that entity or chunk. Use the event's identity and snapshot fields when
you only need to read them. Java listeners can use `getDropKey()`, `getTypeKey()`, and `getReasonKey()` on the
existing event classes that expose those values as Kotlin inline types.

Restoring a drop after a restart or reload does not replay its past creation, carrier, roll, or reveal events.
A pending delivery can still confirm after the logical end, especially on Folia. Handle
`MannaLootTakenEvent` independently rather than depending on its order relative to `MannaDropEndEvent`.
The take event reports a single entry, not a fully emptied crate; Manna does not expose a persistent per-player
crate count or leaderboard through these events.
