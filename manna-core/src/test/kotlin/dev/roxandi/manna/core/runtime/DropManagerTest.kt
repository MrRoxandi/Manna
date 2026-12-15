// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.runtime

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.RecordingLogger
import dev.roxandi.manna.core.sqlite
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.StoredDrop
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.EndReason
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.longs.shouldBeLessThanOrEqual
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import io.kotest.matchers.types.shouldBeInstanceOf
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.logging.Level
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

class DropManagerTest {
    @TempDir
    lateinit var dir: Path

    private val snapshot = EXAMPLES_COMPILED.snapshot!!
    private val catalog = SnapshotCatalog(snapshot, EXAMPLES_COMPILED.handlers)
    private val clock = VirtualClock().apply { setZoned(ZonedDateTime.of(2026, 12, 11, 12, 0, 0, 0, ZoneOffset.UTC)) }
    private val wheel = DeadlineWheel<DropId>()
    private val logger = RecordingLogger()
    private val applied = mutableListOf<Intent>()
    private val point = DropPoint("world", 10.0, 64.0, 20.0)
    private lateinit var database: MannaDatabase
    private lateinit var store: DropStore

    @BeforeEach
    fun setUp() {
        database = sqlite(dir)
        store = DropStore(database, logger)
    }

    @AfterEach
    fun tearDown() {
        store.close(5_000)
    }

    private fun manager(
        maxActive: Int = 100,
        types: TypeCatalog = catalog,
    ) = DropManager(clock, wheel, store, types, { _, intents -> applied += intents }, maxActive, logger)

    private fun stored(): List<StoredDrop> {
        store.flush().get()
        return store.read { it.loadActive() }.get()
    }

    private fun created(result: CreateResult): ActiveDrop = result.shouldBeInstanceOf<CreateResult.Created>().drop

    @Test
    fun `declined payment never activates or persists a drop`() {
        val manager = manager()
        manager
            .create(snapshot.drops.getValue("common"), point, "flare:Alex") { false }
            .shouldBeInstanceOf<CreateResult.Refused>()
        manager.drops.size shouldBe 0
        applied.size shouldBe 0
        stored().size shouldBe 0
    }

    @Test
    fun `a new drop starts, waits in the wheel and is written at once`() {
        val drop = created(manager().create(snapshot.drops.getValue("common"), point, "test"))

        drop.state.phase shouldBe DropPhase.ANNOUNCED
        wheel.deadlineOf(drop.id)!! shouldBeLessThanOrEqual drop.state.deadline!!
        applied.isNotEmpty() shouldBe true
        drop.seed shouldNotBe 0L
        stored().single().state.id shouldBe drop.id.value
        store.read { it.auditOf(drop.id.value) }.get().isNotEmpty() shouldBe true
    }

    @Test
    fun `the deadline wakes the drop into its next phase`() {
        val manager = manager()
        val drop = created(manager.create(snapshot.drops.getValue("common"), point, "test"))
        clock.advance((drop.state.deadline!! - clock.nowMillis).milliseconds)

        manager.wake(drop.id)

        drop.state.phase shouldNotBe DropPhase.ANNOUNCED
        manager.wake(DropId("unknown"))
        manager.input(
            DropId("unknown"),
            dev.roxandi.manna.engine.machine.DropInput
                .Wake(0),
        ) shouldBe null
    }

    @Test
    @Tag("R-PERF-02")
    @Tag("MN-PERF-002")
    fun `limits max_active refuses new drops and warns once a minute`() {
        val manager = manager(maxActive = 2)
        val common = snapshot.drops.getValue("common")
        repeat(2) { created(manager.create(common, point, "test")) }

        val refused = manager.create(common, point, "test").shouldBeInstanceOf<CreateResult.Refused>()
        manager.create(common, point, "test")

        refused.reason shouldStartWith "MN-PERF-002"
        manager.size shouldBe 2
        logger.messages(Level.WARNING) shouldHaveSize 1
        clock.advance(1.minutes)
        manager.create(common, point, "test")
        logger.messages(Level.WARNING) shouldHaveSize 2
    }

    @Test
    fun `a type limit and a type cooldown refuse a drop of that type`() {
        val manager = manager()
        val legendary = snapshot.drops.getValue("legendary")
        val rare = snapshot.drops.getValue("rare")
        created(manager.create(legendary, point, "test"))
        manager.create(legendary, point, "test").shouldBeInstanceOf<CreateResult.Refused>().reason shouldContain
            "legendary"

        val first = created(manager.create(rare, point, "test"))
        manager.stop(first.id)
        manager.create(rare, point, "test").shouldBeInstanceOf<CreateResult.Refused>().reason shouldContain "cooldown"
        clock.advance(31.minutes)
        manager.create(rare, point, "test").shouldBeInstanceOf<CreateResult.Created>()
    }

    @Test
    fun `a stopped drop leaves the wheel and the counts and is stored as ended`() {
        val manager = manager()
        val drop = created(manager.create(snapshot.drops.getValue("common"), point, "test"))

        manager.stop(drop.id, "cancelled")?.state?.endReason shouldBe EndReason.CANCELLED

        manager.find(drop.id) shouldBe null
        wheel.size shouldBe 0
        stored().shouldBeEmpty()
        manager.counts().lastEndedAt["common"] shouldBe clock.nowMillis
        manager.counts().activeByType shouldBe emptyMap()
    }

    @Test
    fun `counts give the drops by type and by world`() {
        val manager = manager()
        created(manager.create(snapshot.drops.getValue("common"), point, "a"))
        created(manager.create(snapshot.drops.getValue("common"), point.copy(world = "nether"), "b"))

        val counts = manager.counts()

        counts.activeByType shouldBe mapOf("common" to 2)
        counts.activeByWorld shouldBe mapOf("world" to 1, "nether" to 1)
        manager.drops shouldHaveSize 2
        clock.advance(1.days)
        manager.counts().lootedToday shouldBe emptyMap()
    }

    @Test
    @Tag("R-PERS-05")
    fun `persist false is never written and ends with server_stop`() {
        val manager = manager()
        val common = snapshot.drops.getValue("common").copy(persist = false)
        val kept = created(manager.create(snapshot.drops.getValue("common"), point, "kept"))
        val dropped = created(manager.create(common, point, "dropped"))

        manager.stopAll()

        dropped.state.endReason shouldBe EndReason.SERVER_STOP
        stored().map { it.state.id } shouldBe listOf(kept.id.value)
    }

    @Test
    @Tag("R-PERS-02")
    fun `restore resumes the stored drops and ends the ones whose type is gone`() {
        val now = clock.nowMillis
        val point = DropPoint("world", 1.0, 2.0, 3.0)
        val waiting =
            DropState(
                id = "common-1",
                phase = DropPhase.OPEN,
                since = now - 1_000,
                createdAt = now - 5_000,
                deadline =
                    now + 60_000,
            )
        val orphan = DropState(id = "gone-1", phase = DropPhase.OPEN, since = now, createdAt = now, deadline = now + 1)
        clock.advance(10.minutes)
        val manager = manager()

        manager.restore(
            listOf(
                StoredDrop(waiting, "common", 0, point, 5, "test", now),
                StoredDrop(orphan, "gone", 0, point, 5, "test", now),
            ),
        )

        val restored = manager.find(DropId("common-1"))!!
        restored.state.deadline shouldBe now + 60_000 + 10.minutes.inWholeMilliseconds
        wheel.deadlineOf(restored.id) shouldBe clock.nowMillis
        manager.find(DropId("gone-1")) shouldBe null
        stored().map { it.state.id } shouldBe listOf("common-1")
        logger.messages(Level.WARNING).single() shouldContain "gone"
        logger.messages(Level.INFO).single() shouldContain "changed"
    }

    @Test
    @Tag("S-05")
    fun `one slot has one reservation and a stale confirmation changes nothing`() {
        val manager = manager()
        val drop = created(manager.create(snapshot.drops.getValue("common"), point, "a"))

        val first = drop.reserve(0).shouldNotBeNull()

        drop.reserve(0) shouldBe null
        drop.confirm(0, "stale") shouldBe false
        drop.reservedBy(0) shouldBe first
        drop.confirm(0, first) shouldBe true
        drop.reservedBy(0) shouldBe null
        drop.reserve(0).shouldNotBeNull()
    }

    @Test
    fun `an unknown drop ignores inputs and stops`() {
        val manager = manager()

        manager.input(
            DropId("gone"),
            dev.roxandi.manna.engine.machine.DropInput
                .Wake(clock.nowMillis),
        ) shouldBe null
        manager.stop(DropId("gone")) shouldBe null
    }

    @Test
    fun `the manager writes an active drop now and ignores a departed one`() {
        val manager = manager()
        val drop = created(manager.create(snapshot.drops.getValue("common"), point, "a"))

        manager.save(drop.id)
        manager.save(DropId("gone"))

        stored().map { it.state.id } shouldBe listOf(drop.id.value)
    }

    @Test
    fun `a manager refuses a change from a thread that does not own it`() {
        val guarded = DropManager(clock, wheel, store, catalog, { _, _ -> }, 100, logger, owner = { false })

        io.kotest.assertions.throwables.shouldThrow<IllegalStateException> {
            guarded.create(snapshot.drops.getValue("common"), point, "a")
        }
    }

    @Test
    fun `two drops of one type in one moment get distinct ids`() {
        val manager = manager()
        val common = snapshot.drops.getValue("common")

        val first = created(manager.create(common, point, "a"))
        val second = created(manager.create(common, point, "b"))

        first.id shouldNotBe second.id
        first.seed shouldNotBe second.seed
    }
}
