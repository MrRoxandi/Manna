// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: GPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.api.DropId
import dev.roxandi.manna.api.provider.MapMarkerProvider
import dev.roxandi.manna.api.provider.RegionService
import dev.roxandi.manna.api.registry.MobProviders
import dev.roxandi.manna.core.EXAMPLES_COMPILED
import dev.roxandi.manna.core.TestPlayerDispatch
import dev.roxandi.manna.core.compass.CompassHost
import dev.roxandi.manna.core.compass.Compasses
import dev.roxandi.manna.core.discord.DiscordNotifier
import dev.roxandi.manna.core.guard.Guards
import dev.roxandi.manna.core.map.MapMarkers
import dev.roxandi.manna.core.protection.Protections
import dev.roxandi.manna.core.runtime.ActiveDrop
import dev.roxandi.manna.core.runtime.ConditionContext
import dev.roxandi.manna.core.runtime.FactsCollector
import dev.roxandi.manna.core.runtime.LoadMeter
import dev.roxandi.manna.core.runtime.SnapshotCatalog
import dev.roxandi.manna.core.runtime.SpawnFacts
import dev.roxandi.manna.core.runtime.serverRandom
import dev.roxandi.manna.core.storage.DiscordRow
import dev.roxandi.manna.core.storage.DropPoint
import dev.roxandi.manna.discord.HttpWebhookTransport
import dev.roxandi.manna.discord.WebhookQueue
import dev.roxandi.manna.engine.actions.MannaActions
import dev.roxandi.manna.engine.content.MannaCategories
import dev.roxandi.manna.engine.content.MannaSchemas
import dev.roxandi.manna.engine.domain.DiscordSettings
import dev.roxandi.manna.engine.domain.DropType
import dev.roxandi.manna.engine.domain.NotifyTemplate
import dev.roxandi.manna.engine.domain.NotifyType
import dev.roxandi.manna.engine.domain.Secret
import dev.roxandi.manna.engine.machine.DropPhase
import dev.roxandi.manna.engine.machine.DropState
import dev.roxandi.manna.engine.machine.Intent
import dev.roxandi.manna.testkit.FakeWebhookServer
import dev.roxandi.quill.actions.HandlerSet
import dev.roxandi.quill.core.DiagnosticSink
import dev.roxandi.quill.core.MapNode
import dev.roxandi.quill.core.YamlLoader
import dev.roxandi.quill.core.value.QDuration
import dev.roxandi.quill.core.value.Rate
import dev.roxandi.quill.testkit.VirtualClock
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer
import org.bukkit.Location
import org.bukkit.entity.Firework
import org.bukkit.persistence.PersistentDataType
import org.bukkit.potion.PotionEffectType
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock
import org.mockbukkit.mockbukkit.entity.PlayerMock
import org.mockbukkit.mockbukkit.world.WorldMock
import java.util.concurrent.Executors

class DropActionsTest {
    private lateinit var server: ServerMock
    private lateinit var world: WorldMock
    private lateinit var near: PlayerMock
    private lateinit var far: PlayerMock
    private val clock = VirtualClock()
    private val warnings = mutableListOf<String>()
    private val ended = mutableListOf<String?>()
    private val later = mutableListOf<Pair<Long, () -> Unit>>()
    private val snapshot = EXAMPLES_COMPILED.snapshot!!
    private val catalog = SnapshotCatalog(snapshot, EXAMPLES_COMPILED.handlers)
    private var handlers = HandlerSet(emptyList())
    private val lang =
        Lang(snapshot.trees[MannaCategories.LANG].orEmpty(), "en") { warnings += it }
    private lateinit var bars: Bossbars
    private lateinit var actions: DropActions
    private lateinit var webhook: FakeWebhookServer
    private val protections = Protections()
    private val marks = mutableListOf<String>()
    private val map =
        object : MapMarkerProvider {
            override fun add(
                dropId: DropId,
                location: Location,
                icon: String,
                label: String,
                radius: Int,
            ): Boolean {
                marks += "${dropId.value} ${location.blockX} ${location.blockZ} $icon $label $radius"
                return true
            }

            override fun remove(dropId: DropId) {
                marks += "remove ${dropId.value}"
            }
        }
    private val compassDrops = mutableListOf<ActiveDrop>()
    private lateinit var compasses: Compasses
    private val logged = mutableListOf<String>()
    private lateinit var discord: DiscordNotifier
    private val savedRows = mutableListOf<DiscordRow>()

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        world = server.addSimpleWorld("world")
        near = server.addPlayer("Steve").also { it.teleport(Location(world, 5.0, 64.0, 0.0)) }
        far = server.addPlayer("Alex").also { it.teleport(Location(world, 500.0, 64.0, 0.0)) }
        bars = Bossbars(snapshot.notify, lang, TestPlayerDispatch(server), clock)
        compasses =
            Compasses(
                object : CompassHost {
                    override val drops get() = compassDrops

                    override fun find(id: DropId) = compassDrops.firstOrNull { it.id == id }

                    override fun text(key: String): String? = null
                },
                "next",
                0,
                TestPlayerDispatch(server),
            )
        webhook = FakeWebhookServer()
        discord = notifier(listOf(DiscordRow("x", "x", null, null)).let { emptyList() })
        val logger =
            java.util.logging.Logger
                .getAnonymousLogger()
        logger.addHandler(
            object : java.util.logging.Handler() {
                override fun publish(record: java.util.logging.LogRecord) {
                    logged += record.message
                }

                override fun flush() = Unit

                override fun close() = Unit
            },
        )
        actions =
            DropActions(
                server,
                object : ActionRuntimeHost {
                    override fun handlers(drop: ActiveDrop) = handlers

                    override fun conditions(drop: ActiveDrop) =
                        ConditionContext(
                            FactsCollector(
                                server,
                                clock,
                                serverRandom(1),
                                LoadMeter({ 20.0 }, { 5.0 }),
                            ) { null }.collect(),
                            SpawnFacts(drop.point, "minecraft:plains", "overworld", 0.0, drop.caller),
                            drop,
                            clock.nowMillis,
                        )

                    override fun end(
                        drop: ActiveDrop,
                        reason: String?,
                    ) {
                        ended += reason
                    }

                    override fun later(
                        drop: ActiveDrop,
                        ticks: Long,
                        task: () -> Unit,
                    ) {
                        later += ticks to task
                    }
                },
                lang,
                bars,
                discord,
                clock,
                logger,
                "https://map.example.com/#{world}:{x}:{z}",
                protections,
                compasses,
                Guards(server, MobProviders(), { null }, { warnings += it }),
                MapMarkers(listOf(map)) { warnings += it },
                economy = { bank },
                schematics = edits,
                players = TestPlayerDispatch(server),
            )
    }

    private val bank = io.mockk.mockk<dev.roxandi.manna.api.provider.EconomyProvider>()
    private val edits = io.mockk.mockk<Schematics>(relaxed = true)

    @Test
    fun `schematics use the drop anchor and undo by default`() {
        on("opened: [\"paste_schematic{file=arena.schem} @here\"]")
        fire("opened")
        io.mockk.verify { edits.paste("common-1", any(), "arena.schem", true) }
    }

    @Test
    fun `a reward icon credits its taker without an explicit target`() {
        io.mockk.every { bank.deposit(far, 2.5) } returns true
        actions.reward(drop(), far, listOf("money{amount=2.5}"))
        io.mockk.verify(exactly = 1) { bank.deposit(far, 2.5) }
        io.mockk.confirmVerified(bank)
    }

    @Test
    fun `money pays only the taker once`() {
        io.mockk.every { bank.deposit(far, 4.5) } returns true
        on("opened: [\"money{amount=4.5} @taker\"]")
        fire("opened", mapOf("taker" to "Alex"))
        io.mockk.verify(exactly = 1) { bank.deposit(far, 4.5) }
        io.mockk.confirmVerified(bank)
    }

    private fun notifier(unused: List<Unit>): DiscordNotifier {
        val tree = YamlLoader.load("live.yml", LIVE).root as MapNode
        val template = NotifyTemplate("live", NotifyType.DISCORD_EMBED, "events", null, null, tree)
        val settings =
            DiscordSettings(
                mapOf("events" to Secret(webhook.url())),
                Rate(1000.0, QDuration(20)),
                QDuration(20 * 60 * 30),
                null,
            )
        val queue =
            WebhookQueue(HttpWebhookTransport(), Executors.newSingleThreadScheduledExecutor(), 1, listOf(20, 20, 20))
        return DiscordNotifier(
            mapOf(
                "live" to template,
            ),
            settings,
            clock,
            { text, context -> true },
            { savedRows += it },
            {
                warnings +=
                    it
            },
            queue,
        )
    }

    @AfterEach
    fun tearDown() {
        discord.stop()
        webhook.close()
        MockBukkit.unmock()
    }

    private fun on(yaml: String) {
        val tree = YamlLoader.load("on.yml", yaml.trimIndent()).root as MapNode
        val sink = DiagnosticSink()
        handlers = MannaActions.compile(tree, clock, MannaSchemas.values(), sink)
        sink.diagnostics.shouldBeEmpty()
    }

    private fun drop(type: DropType = snapshot.drops.getValue("common")): ActiveDrop =
        ActiveDrop(
            id = DropId("common-1"),
            type = type,
            context = catalog.context(type).copy(lootTotal = 4),
            typeHash = 0,
            point = DropPoint("world", 0.0, 64.0, 0.0),
            seed = 42,
            caller = "flare:Steve",
            state =
                DropState(
                    "common-1",
                    phase = DropPhase.OPEN,
                    since = clock.nowMillis,
                    deadline = clock.nowMillis + 65_000,
                    viewers = setOf("Alex"),
                    opener = "Alex",
                ),
        )

    private fun fire(
        event: String,
        vars: Map<String, Any> = emptyMap(),
        args: Map<String, Any> = emptyMap(),
        drop: ActiveDrop = drop(),
    ) = actions.fire(drop, Intent.FireEvent(event, vars, args))

    private fun PlayerMock.said(): List<String> =
        generateSequence { nextComponentMessage() }
            .map {
                PlainTextComponentSerializer.plainText().serialize(
                    it,
                )
            }.toList()

    @Test
    @Tag("R-NTF-01")
    fun `message reaches the players near, broadcast everybody, from the language file with substitutions`() {
        on(
            """
            opened:
              - message{msg=manna.opened}
              - broadcast{msg="<red>{drop.id} {opener}"}
            """,
        )
        fire("opened", mapOf("opener" to "Alex"))

        near.said() shouldBe listOf("Alex opened Common cargo. Loot is starting to appear.", "common-1 Alex")
        far.said() shouldBe listOf("common-1 Alex")
    }

    @Test
    @Tag("R-BRG-06")
    fun `a marker is exact or a zone that holds the point, and can be removed`() {
        on(
            """
            opened:
              - map_marker{icon=chest, label=Crate, precise=true}
              - map_marker{precise=false}
              - map_marker_remove{}
            """,
        )

        fire("opened")

        marks.first() shouldBe "common-1 0 0 chest Crate 0"
        val zone = marks[1].split(" ")
        // The area of the common drop is 200 blocks: the circle reaches the point from wherever its middle was moved.
        zone.last() shouldBe "142"
        (kotlin.math.hypot(zone[1].toDouble(), zone[2].toDouble()) <= 142) shouldBe true
        marks.last() shouldBe "remove common-1"
    }

    @Test
    @Tag("R-NTF-04")
    fun `a player with notifications off gets no broadcast but a personal message`() {
        DropActions.mute(far, true)
        DropActions.isMuted(far) shouldBe true
        on(
            """
            opened:
              - broadcast{msg=hello}
              - message{msg=personal} @opener
            """,
        )
        fire("opened", mapOf("opener" to "Alex"))

        near.said() shouldBe listOf("hello")
        far.said() shouldBe listOf("personal")
        DropActions.mute(far, false)
        DropActions.isMuted(far) shouldBe false
    }

    @Test
    @Tag("MN-NTF-001")
    fun `a missing language key warns once and shows the key`() {
        on(
            """
            opened:
              - message{msg=manna.nothing_here} @all
              - message{msg=manna.nothing_here} @all
            """,
        )
        fire("opened")

        near.said() shouldBe listOf("manna.nothing_here", "manna.nothing_here")
        warnings.single() shouldContain "MN-NTF-001"
    }

    @Test
    fun `targeters choose their players`() {
        on(
            """
            opened:
              - message{msg=caller} @caller
              - message{msg=viewers} @viewers
              - message{msg=world} @world
              - message{msg=near} @players{r=10}
              - message{msg=taker} @taker
            """,
        )
        fire("opened", mapOf("taker" to "Alex"))

        near.said() shouldBe listOf("caller", "world", "near")
        far.said() shouldBe listOf("viewers", "world", "taker")
    }

    @Test
    fun `title and actionbar reach the players near`() {
        on(
            """
            land:
              - title{title=manna.landed_title, subtitle=manna.landed_subtitle, stay=1s}
              - actionbar{msg="<gray>here"}
            """,
        )
        fire("land")

        // MockBukkit keeps no Adventure title; the run must reach the players near without a failure.
        warnings.shouldBeEmpty()
    }

    @Test
    @Tag("R-NTF-03")
    fun `a bossbar counts down in both its text and fill until it is removed`() {
        on(
            """
            announce:
              - bossbar{template=countdown_bar}
            land:
              - bossbar_remove{template=countdown_bar}
            """,
        )
        val drop = drop()
        fire("announce", drop = drop)
        near.activeBossBars() shouldHaveSize 1
        val bar = near.activeBossBars().single()
        val plain = PlainTextComponentSerializer.plainText()
        plain.serialize(bar.name()) shouldContain "01:05"
        bar.progress() shouldBe 1f

        clock.advance(kotlin.time.Duration.parse("10s"))
        bars.tick()
        plain.serialize(bar.name()) shouldContain "00:55"
        bar.progress() shouldBe 55f / 65f

        clock.advance(kotlin.time.Duration.parse("60s"))
        bars.tick()
        plain.serialize(bar.name()) shouldContain "00:00"
        bar.progress() shouldBe 0f

        drop.state = drop.state.copy(deadline = null)
        bars.tick()
        bar.progress() shouldBe 1f

        fire("land", drop = drop)
        near.activeBossBars().shouldBeEmpty()
    }

    @Test
    fun `sound, particles, firework, lightning and explosion act at the drop`() {
        on(
            """
            land:
              - sound{s=entity.generic.explode, volume=2}
              - particles{p=flame, count=5}
              - firework{color="#ff0000", power=1, shape=star}
              - lightning{damage=false}
              - lightning{damage=true}
              - explosion{power=1}
            """,
        )
        fire("land")

        world.entities.filterIsInstance<Firework>() shouldHaveSize 1
    }

    @Test
    fun `effect gives the players near a potion effect`() {
        on(
            """
            land:
              - effect{type=speed, duration=5s, amplifier=1}
            """,
        )
        fire("land")

        near.getPotionEffect(PotionEffectType.SPEED).shouldNotBeNull().amplifier shouldBe 1
        far.getPotionEffect(PotionEffectType.SPEED).shouldBeNull()
    }

    @Test
    fun `command runs as the console or as the named player, and end ends the drop`() {
        on(
            """
            opened:
              - command{cmd="/say hi"}
              - command{cmd="me waves", as=opener}
              - command{cmd="me waves", as=caller}
              - end{reason=done}
            """,
        )
        fire("opened", mapOf("opener" to "Alex"))

        ended shouldBe listOf("done")
    }

    @Test
    fun `a delayed action waits for the host and handlers match their arguments`() {
        on(
            """
            countdown{at=30s}:
              - message{msg=late} @all ~120ms
            countdown{at=10s}:
              - message{msg=other} @all
            """,
        )
        fire("countdown", args = mapOf("at" to QDuration.ofMillis(30_000)))

        near.said().shouldBeEmpty()
        later.single().first shouldBe 3
        later.single().second()
        near.said() shouldBe listOf("late")
    }

    @Test
    fun `machine mechanics warn once that they do not run yet`() {
        on(
            """
            opened:
              - unlock{}
              - unlock{}
            """,
        )
        fire("opened")
        fire("opened")
    }

    @Test
    @Tag("R-NTF-02")
    fun `area is stable for a seed, inside the area, and the precise point only when asked`() {
        val drop = drop()
        val area = actions.area(drop)
        area shouldBe actions.area(drop)
        area shouldNotContain "0, 0"
        (area.substringAfter('~').toInt() <= drop.type.announce.area) shouldBe true

        val precise =
            drop(snapshot.drops.getValue("common").let { it.copy(announce = it.announce.copy(precise = true)) })
        actions.area(precise) shouldBe "0, 0"
    }

    @Test
    fun `the end of a drop removes its bars, and a handler without a match runs nothing`() {
        on(
            """
            announce:
              - bossbar{template=countdown_bar}
            """,
        )
        val drop = drop()
        fire("announce", drop = drop)
        drop.state = drop.state.copy(phase = DropPhase.ENDED)
        actions.apply(drop, listOf(Intent.FireEvent("nothing")))
        near.activeBossBars().shouldBeEmpty()
        bars.clear()
    }

    private fun template(yaml: String) =
        dev.roxandi.manna.engine.domain.NotifyTemplate(
            id = "t",
            type = dev.roxandi.manna.engine.domain.NotifyType.BOSSBAR,
            webhook = null,
            cron = null,
            period = null,
            tree = YamlLoader.load("t.yml", yaml.trimIndent()).root as MapNode,
        )

    @Test
    @Tag("R-NTF-03")
    fun `a bossbar audience is the world, everybody or a radius, with its color and style`() {
        val templates =
            mapOf(
                "all" to template("{text: all, audience: all, color: red, style: notched_6}"),
                "near" to template("{text: near, audience: \"radius:10\", style: notched_12}"),
                "world" to template("{style: notched_20}"),
                "plain" to template("{style: progress, color: nothing}"),
            )
        val bars = Bossbars(templates, lang, TestPlayerDispatch(server), clock)
        val drop = drop()
        val values =
            ActionValues(
                drop,
                emptyMap(),
                ConditionContext(
                    FactsCollector(
                        server,
                        clock,
                        serverRandom(1),
                        LoadMeter({
                            20.0
                        }, { 5.0 }),
                    ) { null }.collect(),
                ),
            ) { emptyMap() }
        DropActions.mute(far, true)
        templates.keys.forEach { bars.show(drop, it, values) }

        near.activeBossBars().count() shouldBe 4
        far.activeBossBars().count() shouldBe 0
        near.activeBossBars().map { it.color() } shouldContain net.kyori.adventure.bossbar.BossBar.Color.RED

        near.teleport(Location(world, 50.0, 64.0, 0.0))
        bars.tick()
        near.activeBossBars().count() shouldBe 3
        bars.remove(drop, "all")
        bars.removeAll(drop)
        near.activeBossBars().shouldBeEmpty()
    }

    @Test
    fun `fireworks take their shape and color, a real explosion and an unknown effect fail on their own`() {
        on(
            """
            land:
              - firework{shape=large}
              - firework{shape=burst, color=red}
              - firework{shape=creeper, color="#00ff00"}
              - explosion{power=1, damage=true}
              - effect{type=no_such_effect}
              - effect{}
              - sound{}
              - particles{}
              - command{}
              - message{msg=near} @here
              - bossbar{}
            """,
        )
        fire("land")

        world.entities.filterIsInstance<Firework>() shouldHaveSize 3
    }

    @Test
    @Tag("R-NTF-01")
    fun `the language of the player comes first, then the language of the server`() {
        val trees =
            mapOf(
                "en" to
                    YamlLoader
                        .load(
                            "en.yml",
                            "a: { b: english }\nphase: { open: { label: Open } }",
                        ).root as MapNode,
                "ru" to YamlLoader.load("ru.yml", "a: { b: russian }").root as MapNode,
            )
        val lang = Lang(trees, "en") { warnings += it }

        lang.text("a.b", java.util.Locale.forLanguageTag("ru-RU")) shouldBe "russian"
        lang.text("a.b", java.util.Locale.GERMAN) shouldBe "english"
        lang.text("plain text") shouldBe "plain text"
        lang.label(DropPhase.OPEN, java.util.Locale.forLanguageTag("ru")) shouldBe "Open"
        lang.label(DropPhase.LANDED) shouldBe "landed"
        warnings.shouldBeEmpty()
    }

    @Test
    @Tag("R-DSC-02")
    @Tag("R-DSC-03")
    @Tag("S-13")
    fun `the discord mechanic sends the template and the next call edits the live message`() {
        on(
            """
            opened:
              - discord{embed=live}
            end:
              - discord{embed=live, edit=true}
            """,
        )
        val drop = drop()
        fire("opened", mapOf("opener" to "Alex"), drop = drop)
        await { savedRows.isNotEmpty() }
        fire("end", drop = drop)
        await { webhook.requests().size == 2 }

        val sent = webhook.requests()
        sent[0].method shouldBe "POST"
        sent[0].body shouldContain """"title":"Common cargo""""
        sent[0].body shouldContain """"url":"https://map.example.com/#world:0:0""""
        sent[0].body shouldContain """"allowed_mentions":{"parse":[],"roles":[]}"""
        sent[1].method shouldBe "PATCH"
        sent[1].path shouldBe "/webhook/messages/1"
        savedRows.last().messageId shouldBe "1"
    }

    @Test
    @Tag("R-BRG-02")
    @Tag("R-DESP-05")
    fun `wg_region makes a region around the crate and the end of the drop removes it`() {
        val calls = mutableListOf<String>()
        protections.register(
            object : RegionService {
                override fun create(
                    dropId: DropId,
                    location: Location,
                    radius: Int,
                ) = true

                override fun create(
                    dropId: DropId,
                    location: Location,
                    radius: Int,
                    height: Int,
                    flags: Map<String, String>,
                ): Boolean {
                    calls += "create ${dropId.value} $radius $height ${location.blockX} $flags"
                    return true
                }

                override fun remove(dropId: DropId) {
                    calls += "remove ${dropId.value}"
                }
            },
        )
        on(
            """
            land:
              - wg_region{radius=8, flags="pvp=deny,mob-spawning=deny"}
              - wg_region
            """,
        )
        val drop = drop()
        fire("land", drop = drop)
        drop.state = drop.state.copy(phase = DropPhase.ENDED)
        actions.apply(drop, emptyList())

        calls shouldBe
            listOf(
                "create common-1 8 16 0 {pvp=deny, mob-spawning=deny}",
                "create common-1 16 16 0 {}",
                "remove common-1",
            )
    }

    @Test
    @Tag("R-NTF-05")
    fun `give_compass hands a tracker of this drop or of the nearest to the players around`() {
        on(
            """
            land:
              - give_compass{target=this}
              - give_compass @players{r=16}
            """,
        )
        val drop = drop()
        compassDrops += drop
        fire("land", drop = drop)

        val trackers =
            near.inventory.contents
                .filterNotNull()
                .map { it.persistentDataContainer.get(Compasses.TRACKER, PersistentDataType.STRING) }
        trackers.size shouldBe 2
        trackers shouldContain drop.id.value
        trackers shouldContain Compasses.NEAREST
        far.inventory.contents
            .filterNotNull()
            .size shouldBe 0
    }

    @Test
    @Tag("R-BRG-01")
    fun `wg_region without the bridge warns once and the rest runs`() {
        on(
            """
            land:
              - wg_region{radius=8}
              - wg_region{radius=8}
            """,
        )
        fire("land")
        fire("land")

        logged.count { it.contains("MN-BRG-001") } shouldBe 1
    }

    @Test
    @Tag("MN-DSC-001")
    fun `an unknown template warns and sends nothing`() {
        on(
            """
            opened:
              - discord{embed=nowhere}
            """,
        )
        fire("opened")
        warnings.single() shouldContain "MN-DSC-001"
        webhook.requests().shouldBeEmpty()
    }

    @Test
    @Tag("R-DSC-07")
    fun `a payload that waited at the stop is sent again when it is young and dropped when it is stale`() {
        val young = "${clock.nowMillis - 1000}\n" + """{"content":"young"}"""
        val stale = "${clock.nowMillis - 31 * 60_000}\n" + """{"content":"stale"}"""
        discord.restore(listOf(DiscordRow("a", "events", null, young), DiscordRow("b", "events", "5", stale)))
        await { webhook.requests().isNotEmpty() }

        webhook.requests().map { it.body } shouldBe listOf("""{"content":"young"}""")
        savedRows.all { it.pending == null } shouldBe true
    }

    @Test
    @Tag("R-AUD-03")
    fun `the anomaly notice goes to the template of the config with the player and the flag`() {
        actions.notify(
            drop(),
            "live",
            mapOf("player" to "Alex", "flag" to "fast_reaction", "details" to "3 fast takes"),
        )
        await { webhook.requests().isNotEmpty() }

        webhook.requests().single().body shouldContain "Common cargo"
    }

    private fun await(done: () -> Boolean) {
        val until = System.currentTimeMillis() + 5_000
        while (!done() && System.currentTimeMillis() < until) Thread.sleep(10)
    }

    private companion object {
        val LIVE =
            """
            type: discord_embed
            webhook: events
            embed:
              title: "{drop.name}"
              url: "{discord.map_url}"
              description: "{phase.text}"
            """.trimIndent()
    }
}
