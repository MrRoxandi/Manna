// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.action

import dev.roxandi.manna.api.DropScheduler
import dev.roxandi.manna.api.provider.Schematic
import dev.roxandi.manna.api.provider.SchematicProvider
import dev.roxandi.manna.core.storage.DropStore
import dev.roxandi.manna.core.storage.MannaDatabase
import dev.roxandi.manna.core.storage.Migrations
import dev.roxandi.manna.core.storage.loadUndo
import dev.roxandi.manna.engine.domain.MannaConfig
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.bukkit.Location
import org.bukkit.Server
import org.bukkit.World
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.UUID
import java.util.logging.Logger

class SchematicsTest {
    @Test
    fun `paste waits for durable undo and recovery retries failed restores after restart`(
        @TempDir dir: Path,
    ) {
        val server = mockk<Server>()
        val world = mockk<World>()
        val uid = UUID(1, 2)
        every { world.uid } returns uid
        every { server.getWorld(uid) } returns world
        val scheduler = mockk<DropScheduler>(relaxed = true)
        every { scheduler.runAsync(any()) } answers {
            firstArg<Runnable>().run()
            mockk()
        }
        every { scheduler.runGlobal(any()) } answers {
            firstArg<Runnable>().run()
            mockk()
        }
        every { scheduler.runAt(any(), any()) } answers {
            secondArg<Runnable>().run()
            mockk()
        }
        val provider = mockk<SchematicProvider>()
        val source = mockk<Schematic>()
        val original = mockk<Schematic>()
        every { provider.load("test.schem") } returns source
        every { provider.decode(any()) } returns original
        every { source.snapshot(any()) } returns byteArrayOf(42)
        var pasted = false
        var restored = false
        val logger = Logger.getAnonymousLogger()

        fun open() =
            MannaDatabase.open(MannaConfig.defaults().storage, dir).also { Migrations(it.tables).run(it.database) }
        val db = open()
        val store = DropStore(db, logger)
        every { source.paste(any()) } answers {
            db
                .loadUndo("d")
                .single()
                .bytes
                .single()
                .toInt() shouldBe 42
            pasted = true
        }
        val edits = Schematics(server, scheduler, store, logger) { provider }
        edits.paste("d", Location(world, 1.0, 2.0, 3.0), "test.schem", true).join()
        pasted shouldBe true
        store.close(5000)
        val next = open()
        val reopened = DropStore(next, logger)
        val recovered = Schematics(server, scheduler, reopened, logger) { provider }
        every { original.paste(any()) } throws IllegalStateException("unavailable")
        recovered.recover(setOf("d")).join()
        next.loadUndo("d").size shouldBe 1
        recovered.recover(emptySet()).join()
        next.loadUndo("d").size shouldBe 1
        every { original.paste(any()) } answers { restored = true }
        recovered.cleanup("d").join()
        restored shouldBe true
        next.loadUndo("d").size shouldBe 0
        reopened.close(5000)
    }
}
