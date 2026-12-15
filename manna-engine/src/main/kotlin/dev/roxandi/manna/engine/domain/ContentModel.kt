// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.engine.domain

import dev.roxandi.quill.core.value.CronExpr
import dev.roxandi.quill.core.value.Distribution
import dev.roxandi.quill.core.value.QColor
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.QId
import dev.roxandi.quill.core.value.QRange
import dev.roxandi.quill.core.value.Rate
import dev.roxandi.quill.core.value.TimeWindow
import java.time.DayOfWeek
import java.time.Duration

/**
 * The compiled content of one successful compilation (R-CFG-10). Every object here is ready for the runtime: the
 * references between categories are resolved, the inline objects are compiled, and the trees Quill merged are kept
 * for diagnostics and golden tests. Nothing changes after compilation, so a drop that was born on this snapshot
 * keeps its type through a reload (R-DROP-09).
 */
public data class MannaSnapshot(
    public val config: MannaConfig,
    public val drops: Map<String, DropType>,
    public val loot: Map<String, LootTable>,
    public val reveals: Map<String, RevealPlan>,
    public val schedules: Map<String, ScheduleDef>,
    public val locations: Map<String, LocationDef>,
    public val notify: Map<String, NotifyTemplate>,
    public val flares: Map<String, FlareDef>,
    /** The trees Quill compiled, by category, before they were turned into domain objects. */
    public val trees: Map<String, Map<String, dev.roxandi.quill.core.MapNode>>,
    /** Loaded pack ids and versions in patch order. */
    public val packs: Map<String, String?> = emptyMap(),
)

/** A type of drop, `drops/ files` (DSL section 3), with its references resolved. */
public data class DropType(
    public val id: String,
    public val name: String,
    public val tier: String,
    public val color: QColor,
    public val iconUrl: String?,
    public val persist: Boolean,
    public val loot: LootTable,
    public val reveal: RevealPlan,
    public val locations: LocationDef,
    /** The conditions of the spawn context, as written; compiled in P0-06. */
    public val conditions: List<String>,
    public val limits: DropLimits,
    public val announce: Announce,
    public val carrier: DropCarrier,
    public val container: DropContainer,
    public val phases: DropPhases,
    public val despawn: List<DespawnRule>,
    public val leftover: Leftover,
    /** The `on:` block, unread until the machine compiles actions (P0-06). */
    public val on: dev.roxandi.quill.core.MapNode?,
)

/** `limits` of a drop (DSL section 3). */
public data class DropLimits(
    /** From the end of the previous drop of this type. */
    public val cooldown: QDuration,
    /** Active drops of this type; null means no limit. */
    public val maxActive: Int?,
)

/** `announce` of a drop (DSL section 3). */
public data class Announce(
    public val enabled: Boolean,
    public val precise: Boolean,
    /** In blocks. */
    public val area: Int,
    public val duration: QDuration,
)

/** `carrier` (DSL section 3.1). */
public data class DropCarrier(
    public val type: CarrierKind,
    public val fromHeight: Int,
    public val speed: Rate,
    public val updateEvery: QDuration,
    public val brakeDistance: Int,
    public val brakeFactor: Double,
    public val visual: CarrierVisual,
    public val parachute: CarrierParachute?,
    public val trail: CarrierTrail?,
    public val beam: CarrierBeam?,
    public val hologram: CarrierHologram?,
    /** The id of an addon carrier; [type] is then `sky_fall`, whose falling phase it shapes. */
    public val motion: String? = null,
)

/** `carrier.type`. */
public enum class CarrierKind { SKY_FALL, APPEAR }

/** `carrier.visual`. */
public data class CarrierVisual(
    public val type: VisualKind,
    public val block: QId?,
    public val item: QId?,
    public val model: String?,
    public val scale: Double,
    public val fallback: String?,
)

/** `carrier.visual.type`. */
public enum class VisualKind { BLOCK_DISPLAY, ITEM_DISPLAY, MODEL }

/** `carrier.parachute` when it is an object. */
public data class CarrierParachute(
    public val item: QId?,
    public val offsetY: Double,
    public val scale: Double,
)

/** `carrier.trail` when it is an object. */
public data class CarrierTrail(
    public val particle: QId?,
    public val every: QDuration,
    public val count: Int,
    public val viewDistance: Int,
)

/** `carrier.beam` when it is an object. */
public data class CarrierBeam(
    public val block: QId?,
    public val height: Int,
    public val glow: Boolean,
    public val whilePhases: List<String>,
)

/** `carrier.hologram` when it is an object. */
public data class CarrierHologram(
    public val text: String,
    public val offsetY: Double,
    public val whilePhases: List<String>,
)

/** `container` (DSL section 3.2). */
public data class DropContainer(
    public val type: ContainerKind,
    public val rows: Int,
    public val title: String,
    public val takeClicks: List<String>,
    public val takeLimit: TakeLimit,
    /** The furniture of `type: furniture`, such as `craftengine:ns:crate`. */
    public val furniture: String? = null,
)

/** `container.type`. */
public enum class ContainerKind { VIRTUAL, FURNITURE }

/** `container.take_limit`. */
public data class TakeLimit(
    public val perSecond: Int,
    /** Real time, because the interval is checked per click and may be shorter than a tick. */
    public val minInterval: Duration,
    /** Null means no per-player limit. */
    public val perPlayer: Int?,
    /** Real time, because a reaction can be shorter than a tick. */
    public val minReaction: Duration,
)

/** `phases` (DSL section 3.3). */
public data class DropPhases(
    public val announced: QDuration,
    public val landed: LandedPhase,
    public val opening: OpeningPhase,
    public val open: OpenPhase,
)

/** `phases.landed`. */
public data class LandedPhase(
    public val lock: QDuration,
    public val maxWait: QDuration,
    public val lockUntilGuardsDead: Boolean,
    public val despawnGuards: Boolean = true,
)

/** `phases.opening`. */
public data class OpeningPhase(
    public val mode: OpeningMode,
    public val time: QDuration,
    public val radius: Int,
    public val lookAngle: Double,
    public val require: List<String>,
    public val breakOn: List<String>,
    public val reset: Boolean,
    public val contest: String,
    public val clicks: Int,
    /** Real time; see [TakeLimit.minInterval]. */
    public val minInterval: Duration,
)

/** `phases.opening.mode`. */
public enum class OpeningMode { NONE, HOLD, CLICKS }

/** `phases.open`. */
public data class OpenPhase(
    public val timeout: QDuration,
)

/** One rule of `despawn` (DSL section 3.4); the first true one ends the drop. */
public data class DespawnRule(
    public val idle: QDuration?,
    public val idleRadius: Int,
    public val emptyFor: QDuration?,
    public val maxAge: QDuration?,
    public val whenCondition: String?,
    public val reason: String?,
    public val onChunkUnload: String?,
)

/** `leftover` (DSL section 3). */
public enum class Leftover { DISCARD, DROP_GROUND, CARRY_OVER }

/** A loot table, `loot/ files` (DSL section 4). */
public data class LootTable(
    /** Null for a table written at the place of its use. */
    public val id: String?,
    /** Both ends included; a single number is a range of one value. */
    public val rolls: IntRange,
    public val guaranteed: List<LootEntry>,
    public val pools: List<LootPool>,
)

/** One pool of a loot table. */
public data class LootPool(
    public val weight: Double,
    public val whenCondition: String?,
    public val entries: List<LootEntry>,
)

/** One entry of a table or a pool. */
public data class LootEntry(
    public val index: Int,
    public val source: LootSource,
    public val item: QId?,
    /** Base64 of `ItemStack.serializeAsBytes()`. */
    public val bytes: String?,
    /** A RoseLoot table, `roseloot:id`. */
    public val table: String?,
    /** The id of a nested Manna table. */
    public val loot: String?,
    /** The actions of a reward, as written until they are compiled (P0-06). */
    public val reward: List<String>,
    public val amount: IntRange,
    public val name: String?,
    public val lore: List<String>,
    public val enchant: Map<String, Int>,
    public val weight: Double,
    public val rarity: String,
    public val unique: Boolean,
    public val max: Int?,
    public val whenCondition: String?,
    public val icon: QId?,
)

/** The source of a loot entry; [NONE] and [AMBIGUOUS] are exactly what MN-LOOT-004 warns about. */
public enum class LootSource { ITEM, BYTES, TABLE, LOOT, REWARD, NONE, AMBIGUOUS }

/** A plan of revealing, `reveals/ files` (DSL section 5). */
public data class RevealPlan(
    /** Null for a plan written at the place of its use. */
    public val id: String?,
    public val mode: RevealMode,
    public val interval: Interval,
    /** Null means the same as `interval`. */
    public val firstDelay: Interval?,
    public val order: RevealOrder,
    public val rareLast: Boolean,
    public val slots: SlotOrder,
    public val placeholders: String,
    public val waves: List<RevealWave>,
    public val clock: RevealClock,
    public val nearRadius: Int,
    /** A formula of the context of the drop. */
    public val scale: String,
    public val announceRarities: List<String>,
    public val sounds: RevealSounds?,
    public val scatterSpread: Int?,
    public val personalShare: Double?,
)

/** `reveals.mode`. */
public enum class RevealMode { STEPWISE, INSTANT, SCATTER, PERSONAL }

/** `reveals.order`. */
public enum class RevealOrder { RANDOM, RARITY_ASC, RARITY_DESC, AS_ROLLED }

/** `reveals.slots`. */
public enum class SlotOrder { RANDOM, SEQUENTIAL, SPREAD }

/** `reveals.clock`. */
public enum class RevealClock { ALWAYS, WHILE_VIEWED, WHILE_NEAR }

/** A delay between two revealed items: fixed, a range or a distribution. */
public sealed interface Interval {
    /** The same delay every time. */
    public data class Fixed(
        public val value: QDuration,
    ) : Interval

    /** A delay picked between [from] and [to]. */
    public data class Between(
        public val from: QDuration,
        public val to: QDuration,
    ) : Interval

    /** A delay from a distribution. */
    public data class Random(
        public val distribution: Distribution,
    ) : Interval
}

/** One item of `reveals.waves`. */
public data class RevealWave(
    /** The number of items; null when the wave is [rest]. */
    public val count: Int?,
    /** Everything that is left. */
    public val rest: Boolean,
    /** A pause instead of a wave. */
    public val pause: QDuration?,
)

/** `reveals.sounds`. */
public data class RevealSounds(
    public val each: SoundCue?,
    public val rare: SoundCue?,
)

/** A sound to play, `{s, volume, pitch}`. */
public data class SoundCue(
    public val sound: QId,
    public val volume: Double,
    public val pitch: Double,
)

/** A schedule, `schedules/ files` (DSL section 6). */
public data class ScheduleDef(
    public val id: String,
    public val enabled: Boolean,
    /** Exactly one of [every] and [cron] is set (MN-SCH-001). */
    public val every: Interval?,
    public val cron: CronExpr?,
    public val windows: List<TimeWindow>,
    public val days: List<DayOfWeek>,
    public val pick: Map<String, PickWeight>,
    public val conditions: List<String>,
    public val limits: ScheduleLimits,
    /** `skip`, `retry(d, n)` or `wait_until_true(d)`, as written until P0-07. */
    public val onFail: String,
    public val catchUp: String,
    public val priority: Int,
)

/** A weight of `pick`: a constant or a formula of the schedule context. */
public sealed interface PickWeight {
    /** A constant weight. */
    public data class Fixed(
        public val value: Double,
    ) : PickWeight

    /** A formula such as `=online > 25 ? 10 : 0`. */
    public data class Formula(
        public val text: String,
    ) : PickWeight
}

/** `limits` of a schedule. */
public data class ScheduleLimits(
    public val activeTotal: Int?,
    public val activePerWorld: Int?,
    public val activePerType: Int?,
    public val cooldownPerType: QDuration?,
)

/** A provider of points, `locations/ files` (DSL section 7). */
public data class LocationDef(
    /** Null for a provider written at the place of its use. */
    public val id: String?,
    public val provider: String,
    public val worlds: List<String>,
    public val centerX: Int,
    public val centerZ: Int,
    public val radius: Int,
    public val minX: Int,
    public val minZ: Int,
    public val maxX: Int,
    public val maxZ: Int,
    public val pool: String?,
    public val pick: String,
    public val select: String,
    public val ring: QRange<Double>?,
    public val permission: String?,
    public val offset: QRange<Double>,
    public val region: String?,
    public val buffer: Int,
    /** A nested provider, or null. */
    public val source: LocationDef?,
    public val attempts: Int,
    public val minFromSpawn: Int,
    public val separation: Int,
    public val playersMin: Int,
    public val biomes: List<String>?,
    public val biomesExclude: List<String>,
    public val flat: Int,
    public val avoid: List<String>,
    /** Null means the default of the carrier: true for `sky_fall`. */
    public val requireSky: Boolean?,
    public val avoidClaims: Boolean,
)

/** A notification template, `notify/ files` (DSL section 8). */
public data class NotifyTemplate(
    public val id: String,
    public val type: NotifyType,
    /** The name of a webhook of `config.yml`. */
    public val webhook: String?,
    public val cron: CronExpr?,
    public val period: String?,
    /** The rest of the template, rendered by the notification code in P2-01. */
    public val tree: dev.roxandi.quill.core.MapNode,
)

/** `notify.type`. */
public enum class NotifyType { BOSSBAR, TITLE, DISCORD_EMBED, DISCORD_SUMMARY }

/** A flare, `flares/ files` (DSL section 17). */
public data class FlareDef(
    public val price: Double = 0.0,
    public val id: String,
    public val item: QId,
    public val name: String?,
    public val lore: List<String>,
    public val drop: DropType,
    public val locations: LocationDef,
    public val cooldown: QDuration,
    public val worlds: List<String>?,
    public val conditions: List<String>,
    public val announce: Announce,
    public val tree: dev.roxandi.quill.core.MapNode,
)
