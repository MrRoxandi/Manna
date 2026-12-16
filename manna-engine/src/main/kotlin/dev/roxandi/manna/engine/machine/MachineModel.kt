// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.engine.machine

import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.carrier.FallPath
import dev.roxandi.manna.engine.domain.CarrierKind
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.OpeningMode
import dev.roxandi.quill.actions.HandlerSet

/** The phases of R-DROP-01, in their fixed order. */
public enum class DropPhase(
    public val key: String,
) {
    SCHEDULED("scheduled"),
    ANNOUNCED("announced"),
    FALLING("falling"),
    LANDED("landed"),
    OPENING("opening"),
    REVEALING("revealing"),
    OPEN("open"),
    ENDED("ended"),
}

/** Why a drop ended (R-DROP-10); `despawn:<rule>` names the rule that fired. */
@JvmInline
public value class EndReason(
    public val key: String,
) {
    public companion object {
        public val LOOTED: EndReason = EndReason("looted")
        public val EXPIRED: EndReason = EndReason("expired")
        public val CONDITIONS_LOST: EndReason = EndReason("conditions_lost")
        public val CANCELLED: EndReason = EndReason("cancelled")
        public val SERVER_STOP: EndReason = EndReason("server_stop")
        public val ERROR: EndReason = EndReason("error")

        public fun despawn(rule: String): EndReason = EndReason("despawn:$rule")
    }
}

/** The immutable facts an event or a text template may read (DSL section 10, context "drop"). */
public data class DropFacts(
    public val typeId: String = "",
    public val name: String = "",
    public val tier: String = "common",
    public val caller: String = "",
    /** `announce.area`, the side of the square of an imprecise announcement (R-NTF-02). */
    public val area: Int = 300,
    public val announcePrecise: Boolean = false,
)

/** The configured duration and mode of one opening attempt, in milliseconds. */
public data class OpeningRules(
    public val mode: OpeningMode,
    /** The hold time of `hold`, or the baseline of `clicks`. */
    public val time: Long,
    public val radius: Int,
    public val lookAngle: Double,
    public val require: Set<String>,
    public val breakOn: Set<String>,
    public val reset: Boolean,
    public val contest: String,
    public val clicks: Int,
    public val minInterval: Long,
)

/**
 * The machine's view of a drop type, in milliseconds so that R-TIME-01 is real time. [of] derives it from compiled
 * content; a test may build it directly.
 */
public data class MachineRules(
    public val announceEnabled: Boolean,
    public val announced: Long,
    public val carrier: CarrierKind,
    public val fall: Long,
    public val lock: Long,
    public val maxWait: Long,
    public val opening: OpeningRules,
    public val openTimeout: Long,
    public val persist: Boolean,
    public val chunkUnloadDespawns: Boolean,
    /** R-BRG-05: the lock ends with [DropInput.GuardsDead], not with its time alone. */
    public val lockUntilGuardsDead: Boolean = false,
) {
    public companion object {
        /** The rules of a compiled type; the falling time follows `from_height / speed` and the brake (R-DROP-04). */
        public fun of(type: DropType): MachineRules {
            val phases = type.phases
            return MachineRules(
                announceEnabled = type.announce.enabled,
                announced = phases.announced.millis,
                carrier = type.carrier.type,
                fall = FallPath.of(type.carrier).millis,
                lock = phases.landed.lock.millis,
                maxWait = phases.landed.maxWait.millis,
                opening =
                    OpeningRules(
                        mode = phases.opening.mode,
                        time = phases.opening.time.millis,
                        radius = phases.opening.radius,
                        lookAngle = phases.opening.lookAngle,
                        require = phases.opening.require.toSet(),
                        breakOn = phases.opening.breakOn.toSet(),
                        reset = phases.opening.reset,
                        contest = phases.opening.contest,
                        clicks = phases.opening.clicks,
                        minInterval = phases.opening.minInterval.toMillis(),
                    ),
                openTimeout = phases.open.timeout.millis,
                persist = type.persist,
                chunkUnloadDespawns = type.despawn.any { it.onChunkUnload.equals("despawn", ignoreCase = true) },
                lockUntilGuardsDead = phases.landed.lockUntilGuardsDead,
            )
        }
    }
}

/** One item of the reveal plan: when it appears and where (R-REV-01, R-REV-04). */
public data class RevealStep(
    /** Milliseconds after the revealing phase starts. */
    public val at: Long,
    public val slot: Int,
    public val itemIndex: Int,
    public val itemName: String = "",
    public val amount: Int = 1,
    public val rarity: String = "common",
)

/** What one step of the machine knows besides the state and the input. */
public data class MachineContext(
    public val rules: MachineRules,
    /** How many entries the rolled loot has; P0-08 fills it in. */
    public val lootTotal: Int = 0,
    /** The reveal plan; an empty plan reveals everything at once. */
    public val revealSteps: List<RevealStep> = emptyList(),
    /** The `at` marks of `countdown{at=…}`, in milliseconds before the announcement ends. */
    public val countdownMarks: List<Long> = emptyList(),
    /** The radii of `player_enter{r=…}` and `player_leave{r=…}`. */
    public val playerRadii: Set<Int> = emptySet(),
    /** Rarities that also fire `reveal_rare` (R-REV-10). */
    public val announceRarities: Set<String> = setOf("rare", "epic", "legendary"),
    public val facts: DropFacts = DropFacts(),
) {
    public companion object {
        /** The context of a compiled type: its rules, the `on:` marks and the reveal plan of the caller. */
        public fun of(
            type: DropType,
            handlers: HandlerSet,
            lootTotal: Int = 0,
            revealSteps: List<RevealStep> = emptyList(),
        ): MachineContext =
            MachineContext(
                rules = MachineRules.of(type),
                lootTotal = lootTotal,
                revealSteps = revealSteps,
                countdownMarks = MannaActions.countdowns(handlers),
                playerRadii = MannaActions.playerRadii(handlers),
                announceRarities = type.reveal.announceRarities.toSet(),
                facts =
                    DropFacts(
                        typeId = type.id,
                        name = type.name,
                        tier = type.tier,
                        area = type.announce.area,
                        announcePrecise = type.announce.precise,
                    ),
            )
    }
}

/** One click of `opening.mode: clicks` (R-OPEN-05). */
public data class ClickState(
    public val at: Long,
    public val count: Int,
)

/** A revealed item that sits in a slot and can be taken (R-REV-01, R-PROT-06). */
public data class RevealedItem(
    public val step: RevealStep,
    public val revealedAt: Long,
    public val taken: Boolean = false,
)

/**
 * The immutable state of one drop (ARCHITECTURE section 5). Times are milliseconds of the
 * [dev.roxandi.quill.core.Clock]; the machine changes nothing outside the value it returns.
 */
public data class DropState(
    public val id: String,
    public val phase: DropPhase = DropPhase.SCHEDULED,
    /** When the current phase started. */
    public val since: Long = 0,
    /** When the drop was created, for `drop.age` and `max_age`. */
    public val createdAt: Long = 0,
    /** The next deadline of the current phase, or null when it waits for an input. */
    public val deadline: Long? = 0,
    public val unlocked: Boolean = false,
    public val countdownsFired: Set<Long> = emptySet(),
    public val failedConditions: Set<String> = emptySet(),
    public val nearby: Map<String, Double> = emptyMap(),
    public val playersInRadii: Map<Int, Set<String>> = emptyMap(),
    /** Hold progress per player, in milliseconds. A present key means the player is holding. */
    public val holds: Map<String, Long> = emptyMap(),
    /** The `open_progress` marks already fired per player. */
    public val progressMarks: Map<String, Set<Int>> = emptyMap(),
    public val clicks: Map<String, ClickState> = emptyMap(),
    public val viewers: Set<String> = emptySet(),
    public val revealed: Int = 0,
    public val revealedSlots: Map<Int, RevealedItem> = emptyMap(),
    /** The absolute moments of the reveal plan; the item at [nextStep] is the next to appear. */
    public val revealDue: List<Long> = emptyList(),
    public val nextStep: Int = 0,
    public val taken: Int = 0,
    public val takenBy: Map<String, Int> = emptyMap(),
    public val opener: String? = null,
    public val endReason: EndReason? = null,
) {
    public val isEnded: Boolean get() = phase == DropPhase.ENDED
}

/** An event time from an input. */
public sealed interface DropInput {
    /** The moment of the input, in milliseconds. */
    public val at: Long

    /** The deadline wheel fires for this drop. */
    public data class Wake(
        override val at: Long,
    ) : DropInput

    /** A snapshot of players near the drop, by name and distance in blocks. */
    public data class PlayersNear(
        public val players: Map<String, Double>,
        override val at: Long,
    ) : DropInput

    public data class HoldProgress(
        public val player: String,
        public val deltaTicks: Long,
        override val at: Long,
    ) : DropInput

    public data class HoldBroken(
        public val player: String,
        public val reason: String,
        override val at: Long,
    ) : DropInput

    /** No guard of the drop is left alive (R-BRG-05). */
    public data class GuardsDead(
        override val at: Long,
    ) : DropInput

    /** A click that opens the carrier; in `mode: none` it starts revealing (R-OPEN-01). */
    public data class ContainerOpened(
        public val player: String,
        override val at: Long,
    ) : DropInput

    public data class ContainerClosed(
        public val player: String,
        override val at: Long,
    ) : DropInput

    public data class TakeAttempt(
        public val player: String,
        public val slot: Int,
        public val clickType: String,
        override val at: Long,
        /** The limit that already refused the take (R-PROT-05): `rate`, `interval`, `reaction` or `per_player`. */
        public val refused: String? = null,
    ) : DropInput

    /** The result of one spawn condition; the machine only acts on it at the end of the announcement (R-DROP-03). */
    public data class ConditionsResult(
        public val id: String,
        public val value: Boolean,
        override val at: Long = 0,
    ) : DropInput

    public data class Command(
        public val stop: Boolean,
        public val reason: String?,
        override val at: Long,
    ) : DropInput

    public data class ChunkUnloaded(
        override val at: Long,
    ) : DropInput

    public data class ServerStopping(
        override val at: Long,
    ) : DropInput
}

/** What the runtime must do after a step (ARCHITECTURE section 4). */
public sealed interface Intent {
    public data object SpawnCarrier : Intent

    public data class MoveCarrier(
        public val progress: Double,
    ) : Intent

    public data object Land : Intent

    public data object ShowBeam : Intent

    public data class UpdateHologram(
        public val phase: DropPhase,
    ) : Intent

    public data class OpenContainerFor(
        public val player: String,
    ) : Intent

    public data class PutItem(
        public val slot: Int,
        public val lootIndex: Int,
    ) : Intent

    public data class SetPlaceholder(
        public val slot: Int,
    ) : Intent

    public data class AllowTake(
        public val player: String,
        public val slot: Int,
    ) : Intent

    public data class DenyTake(
        public val player: String,
        public val slot: Int,
        public val reason: String,
    ) : Intent

    public data class ShowHoldProgress(
        public val player: String,
        public val percent: Int,
    ) : Intent

    /** A committed transition may pass through multiple phases in a single step. */
    public data class PhaseChanged(
        public val phase: DropPhase,
    ) : Intent

    /** Runs the `on:` handlers of [event]; [args] select the handlers written with the same arguments. */
    public data class FireEvent(
        public val event: String,
        public val vars: Map<String, Any> = emptyMap(),
        public val args: Map<String, Any> = emptyMap(),
    ) : Intent

    public data class Notify(
        public val template: String,
        public val vars: Map<String, Any> = emptyMap(),
    ) : Intent

    public data class Persist(
        public val dirty: Boolean,
    ) : Intent

    public data object Cleanup : Intent

    public data class End(
        public val reason: EndReason,
    ) : Intent
}

/** One line of the intention journal (R-DROP-11). */
public data class JournalEntry(
    public val at: Long,
    public val kind: String,
    public val detail: String,
)

/** The pure result of one [DropMachine.step]. */
public data class StepResult(
    public val state: DropState,
    public val intents: List<Intent>,
    /** When the deadline wheel should call again, or null when the drop waits for an input. */
    public val nextWakeAt: Long?,
    public val journal: List<JournalEntry>,
)
