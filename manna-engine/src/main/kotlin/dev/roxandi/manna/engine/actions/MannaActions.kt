package dev.roxandi.manna.engine.actions

import dev.roxandi.quill.actions.ActionCompiler
import dev.roxandi.quill.actions.ActionRegistry
import dev.roxandi.quill.actions.EventDef
import dev.roxandi.quill.actions.Handler
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.actions.MechanicDef
import dev.roxandi.quill.actions.TargeterDef
import dev.roxandi.quill.core.Clock
import dev.roxandi.quill.core.Diagnostic
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.ValueRegistry
import dev.roxandi.quill.expr.DurationUnit
import dev.roxandi.quill.expr.ExprScope

/**
 * The vocabulary of `on:` blocks (docs/DSL.md sections 11, 13 and 14): the events of a drop, the mechanics their
 * actions call and the targeters that name the subjects.
 *
 * Quill owns the grammar; this object only names the words of Manna and compiles a drop's `on:` tree into a
 * [HandlerSet] (R-ACT-05). Registration is a setup step, so every function returns a fresh registry: nothing here is
 * mutable global state (architecture rule 12).
 */
@Suppress("TooManyFunctions")
public object MannaActions {
    /** The events of section 11, the mechanics of section 13 and the targeters of section 14, ready to compile. */
    public fun registry(values: ValueRegistry = ValueRegistry()): ActionRegistry =
        ActionRegistry().apply {
            lifecycleEvents(values)
            openingEvents(values)
            lootEvents()
            worldEvents(values)
            mechanics(values)
            targeters(values)
        }

    /** The variables an action condition and a `{substitution}` may read outside a specific event (section 10). */
    public fun scope(): ExprScope =
        ExprScope().apply {
            variable("phase", String::class)
            variable("phase_age", Long::class)
            variable("viewers", Int::class)
            variable("nearby", Int::class)
            variable("loot_total", Int::class)
            variable("loot_revealed", Int::class)
            variable("loot_left", Int::class)
            variable("opener", String::class)
            variable("caller", String::class)
            objectVariable(
                "drop",
                "id" to String::class,
                "type" to String::class,
                "tier" to String::class,
                "age" to Long::class,
            )
            objectVariable("announce", "precise" to Boolean::class)
        }

    /**
     * Compiles the `on:` tree of a drop into a [HandlerSet]. A missing tree is an empty set; an event that does not
     * compile is left out and its reason is reported to [diagnostics] (R-ACT-05).
     */
    public fun compile(
        on: MapNode?,
        clock: Clock,
        values: ValueRegistry,
        diagnostics: DiagnosticSink,
        durations: DurationUnit = DurationUnit.MILLIS,
        warn: (Diagnostic) -> Unit = {},
        configure: (ActionRegistry, ExprScope) -> Unit = { _, _ -> },
    ): HandlerSet {
        if (on == null) return HandlerSet(emptyList())
        val registry = registry(values)
        val scope = scope()
        configure(registry, scope)
        return ActionCompiler(registry, scope, values, clock, durations, warn).compile(on, diagnostics)
    }

    /**
     * The `at` marks of every `countdown{at=…}` handler, in milliseconds before the announced phase ends. The machine
     * wakes at each mark and fires the event once (R-DROP-02).
     */
    public fun countdowns(handlers: HandlerSet): List<Long> =
        handlers
            .of("countdown")
            .mapNotNull { (it.event.args["at"] as? QDuration)?.millis }
            .distinct()
            .sortedDescending()

    /** The radii of `player_enter{r=…}`, `player_leave{r=…}` and `player_death_near{r=…}` handlers. */
    public fun playerRadii(handlers: HandlerSet): Set<Int> =
        listOf("player_enter", "player_leave", "player_death_near")
            .flatMap { handlers.of(it) }
            .mapNotNull { it.event.args["r"] as? Int }
            .toSet()

    /**
     * The handlers that an event firing with [args] runs: those whose own arguments match the fired ones. A handler
     * without arguments always runs. This is how `countdown{at=30s}` does not run on the 60-second mark (R-ACT-05).
     */
    public fun handlersFor(
        handlers: HandlerSet,
        event: String,
        args: Map<String, Any>,
    ): List<Handler> =
        handlers.of(event).filter { handler ->
            handler.event.args.all { (name, value) -> args[name] == value }
        }

    private fun ActionRegistry.lifecycleEvents(values: ValueRegistry) {
        event(EventDef("schedule", provides = mapOf("caller" to String::class)))
        event(EventDef("announce", provides = mapOf("area" to Int::class)))
        event(
            EventDef(
                "countdown",
                args = mapOf("at" to values.duration),
                provides = mapOf("left" to Long::class),
            ),
        )
        event(EventDef("fall_start", provides = mapOf("fall_time" to Long::class)))
        event(EventDef("land", provides = mapOf("loot_total" to Int::class, "area" to Int::class)))
        event(EventDef("unlock"))
    }

    private fun ActionRegistry.openingEvents(values: ValueRegistry) {
        event(EventDef("open_start", provides = mapOf("player" to String::class)))
        event(
            EventDef(
                "open_progress",
                args = mapOf("pct" to values.integer),
                provides = mapOf("player" to String::class, "progress" to Int::class),
            ),
        )
        event(
            EventDef(
                "open_break",
                provides = mapOf("player" to String::class, "reason" to String::class),
            ),
        )
        event(EventDef("opened", provides = mapOf("opener" to String::class)))
    }

    private fun ActionRegistry.lootEvents() {
        event(
            EventDef(
                "reveal",
                provides = mapOf("item" to Any::class, "slot" to Int::class),
            ),
        )
        event(
            EventDef(
                "reveal_rare",
                provides = mapOf("item" to Any::class, "slot" to Int::class),
            ),
        )
        event(
            EventDef(
                "take",
                provides =
                    mapOf(
                        "taker" to String::class,
                        "item" to Any::class,
                        "reaction" to Long::class,
                    ),
            ),
        )
        event(EventDef("deny", provides = mapOf("player" to String::class, "reason" to String::class)))
        event(EventDef("looted", provides = mapOf("takers" to Any::class)))
    }

    private fun ActionRegistry.worldEvents(values: ValueRegistry) {
        event(EventDef("despawn", provides = mapOf("reason" to String::class)))
        event(EventDef("end", provides = mapOf("reason" to String::class)))
        event(
            EventDef(
                "player_enter",
                args = mapOf("r" to values.integer),
                provides = mapOf("player" to String::class),
            ),
        )
        event(
            EventDef(
                "player_leave",
                args = mapOf("r" to values.integer),
                provides = mapOf("player" to String::class),
            ),
        )
        event(
            EventDef(
                "player_death_near",
                args = mapOf("r" to values.integer),
                provides = mapOf("player" to String::class, "killer" to String::class),
            ),
        )
        event(
            EventDef(
                "anomaly",
                provides =
                    mapOf(
                        "player" to String::class,
                        "flag" to String::class,
                        "details" to String::class,
                    ),
            ),
        )
        event(EventDef("flare_used", provides = mapOf("player" to String::class)))
        event(EventDef("flare_denied", provides = mapOf("player" to String::class, "reason" to String::class)))
    }

    @Suppress("LongMethod")
    private fun ActionRegistry.mechanics(values: ValueRegistry) {
        mechanic(MechanicDef("message", mapOf("msg" to values.text)))
        mechanic(MechanicDef("broadcast", mapOf("msg" to values.text)))
        mechanic(
            MechanicDef(
                "title",
                mapOf(
                    "title" to values.text,
                    "subtitle" to values.text,
                    "fade_in" to values.duration,
                    "stay" to values.duration,
                    "fade_out" to values.duration,
                ),
            ),
        )
        mechanic(MechanicDef("actionbar", mapOf("msg" to values.text)))
        mechanic(MechanicDef("bossbar", mapOf("template" to values.text)))
        mechanic(MechanicDef("bossbar_remove", mapOf("template" to values.text)))
        mechanic(
            MechanicDef(
                "sound",
                mapOf("s" to values.text, "volume" to values.decimal, "pitch" to values.decimal),
            ),
        )
        mechanic(
            MechanicDef(
                "particles",
                mapOf(
                    "p" to values.text,
                    "count" to values.integer,
                    "spread" to values.decimal,
                    "speed" to values.decimal,
                ),
            ),
        )
        mechanic(
            MechanicDef(
                "firework",
                mapOf("color" to values.text, "power" to values.integer, "shape" to values.text),
            ),
        )
        mechanic(MechanicDef("lightning", mapOf("damage" to values.boolean)))
        mechanic(
            MechanicDef(
                "explosion",
                mapOf(
                    "power" to values.decimal,
                    "damage" to values.boolean,
                    "break" to values.boolean,
                    "fire" to values.boolean,
                ),
            ),
        )
        mechanic(
            MechanicDef(
                "effect",
                mapOf("type" to values.text, "duration" to values.duration, "amplifier" to values.integer),
            ),
        )
        mechanic(MechanicDef("command", mapOf("cmd" to values.text, "as" to values.text)))
        mechanic(MechanicDef("lock", mapOf("for" to values.duration)))
        mechanic(MechanicDef("unlock"))
        mechanic(MechanicDef("reveal_now", mapOf("count" to values.integer)))
        mechanic(
            MechanicDef(
                "add_loot",
                mapOf("loot" to values.text, "item" to values.text, "amount" to values.integer),
            ),
        )
        mechanic(MechanicDef("extend", mapOf("phase" to values.text, "by" to values.duration)))
        mechanic(MechanicDef("end", mapOf("reason" to values.text)))
        mechanic(MechanicDef("set", mapOf("var" to values.text, "value" to values.text)))
        mechanic(
            MechanicDef(
                "discord",
                mapOf("embed" to values.text, "edit" to values.boolean, "webhook" to values.text),
            ),
        )
        mechanic(MechanicDef("give_compass", mapOf("target" to values.text)))
        mechanic(
            MechanicDef(
                "spawn_mob",
                mapOf(
                    "type" to values.text,
                    "mythic" to values.text,
                    "count" to values.integer,
                    "radius" to values.integer,
                ),
            ),
        )
        mechanic(
            MechanicDef(
                "map_marker",
                mapOf("icon" to values.text, "label" to values.text, "precise" to values.boolean),
            ),
        )
        mechanic(MechanicDef("map_marker_remove", mapOf("icon" to values.text, "label" to values.text)))
        mechanic(
            MechanicDef(
                "wg_region",
                mapOf("radius" to values.integer, "height" to values.integer, "flags" to values.text),
            ),
        )
        mechanic(
            MechanicDef(
                "paste_schematic",
                mapOf("file" to values.text, "undo" to values.boolean, "offset" to values.text),
            ),
        )
        mechanic(MechanicDef("money", mapOf("amount" to values.decimal)))
    }

    private fun ActionRegistry.targeters(values: ValueRegistry) {
        targeter(TargeterDef("here"))
        targeter(TargeterDef("caller"))
        targeter(TargeterDef("opener"))
        targeter(TargeterDef("taker"))
        targeter(TargeterDef("player"))
        targeter(TargeterDef("viewers"))
        targeter(TargeterDef("players", mapOf("r" to values.integer)))
        targeter(TargeterDef("world"))
        targeter(TargeterDef("all"))
    }
}
