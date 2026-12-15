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

## Events

Manna fires Bukkit events you can listen to: `MannaDropScheduleEvent`, `MannaDropSpawnEvent`, `MannaDropPhaseEvent`,
`MannaLootRollEvent`, `MannaLootRevealEvent`, `MannaLootTakeEvent` and `MannaDropEndEvent`.
