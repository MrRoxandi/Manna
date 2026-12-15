// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import dev.roxandi.manna.engine.domain.MannaConfig
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

@Tag("MN-STO-001")
class MigrationsTest {
    @TempDir
    lateinit var dir: Path

    private fun open(): MannaDatabase = MannaDatabase.open(MannaConfig.defaults().storage, dir)

    private fun version(db: MannaDatabase): Int =
        transaction(db.database) {
            db.tables.schemaVersion
                .selectAll()
                .single()[db.tables.schemaVersion.version]
        }

    @Test
    fun `an empty database gets every table and the latest version`() {
        open().use { db ->
            val migrations = Migrations(db.tables)

            migrations.run(db.database) shouldBe 0
            version(db) shouldBe migrations.latest
            transaction(db.database) { db.tables.all.forEach { it.selectAll().count() shouldBe 0 } }
        }
    }

    @Test
    fun `a second run changes nothing`() {
        open().use { db ->
            Migrations(db.tables).run(db.database)
            Migrations(db.tables).run(db.database) shouldBe 2
            version(db) shouldBe 2
        }
    }

    @Test
    fun `an old schema with version 0 and tables of its own is brought up and keeps them`() {
        open().use { db ->
            val legacy =
                object : Table("legacy_notes") {
                    val text = varchar("text", 32)
                }
            transaction(db.database) {
                SchemaUtils.create(db.tables.schemaVersion, legacy)
                db.tables.schemaVersion.insert { it[version] = 0 }
                legacy.insert { it[text] = "kept" }
            }

            Migrations(db.tables).run(db.database) shouldBe 0

            version(db) shouldBe 2
            transaction(db.database) { legacy.selectAll().single()[legacy.text] shouldBe "kept" }
        }
    }

    @Test
    fun `version one upgrades and snapshots survive restart in reverse order until individually restored`() {
        val first = SchematicUndo("drop", "world", 1, 2, -3, byteArrayOf(1, 2, 3))
        open().use { db ->
            transaction(db.database) {
                SchemaUtils.create(db.tables.schemaVersion, *db.tables.original.toTypedArray())
                db.tables.schemaVersion.insert { it[version] = 1 }
            }
            Migrations(db.tables).run(db.database) shouldBe 1
            db.saveUndo(first)
            db.saveUndo(SchematicUndo("drop", "world", 42, 2, -3, byteArrayOf(4)))
            db.saveUndo(SchematicUndo("other", "world", 1, 2, -3, byteArrayOf(5)))
        }
        open().use { db ->
            val edits = db.loadUndo("drop")
            edits.map { it.x } shouldBe listOf(42, 1)
            edits.last().bytes.toList() shouldBe first.bytes.toList()
            db.deleteUndo(edits.first().id)
            db.loadUndo("drop").single().x shouldBe 1
            db.undoDrops().toSet() shouldBe setOf("drop", "other")
        }
    }

    @Test
    fun `a database newer than the plugin is refused`() {
        open().use { db ->
            transaction(db.database) {
                SchemaUtils.create(db.tables.schemaVersion)
                db.tables.schemaVersion.insert { it[version] = 99 }
            }

            shouldThrow<MigrationException> { Migrations(db.tables).run(db.database) }.message shouldContain "99"
        }
    }

    @Test
    fun `a broken database is a migration failure`() {
        val db = open()
        db.close()

        shouldThrow<MigrationException> { Migrations(db.tables).run(db.database) }
    }

    @Test
    fun `the prefix separates the tables of two servers in one database`() {
        val a = MannaDatabase.open(MannaConfig.defaults().storage.copy(tablePrefix = "a_"), dir)
        val b = MannaTables("b_")
        a.use {
            Migrations(a.tables).run(a.database)
            Migrations(b).run(a.database) shouldBe 0
            a.tables.drops.tableName shouldBe "a_drops"
            b.drops.tableName shouldBe "b_drops"
        }
    }

    @Test
    fun `the migrations work on MariaDB and PostgreSQL when CI provides them`() {
        val urls = listOfNotNull(System.getenv("MANNA_TEST_MARIADB_URL"), System.getenv("MANNA_TEST_POSTGRES_URL"))
        assumeTrue(urls.isNotEmpty()) { "no MariaDB or PostgreSQL in this environment" }
        urls.forEach { url ->
            val database = Database.connect(url)
            val tables = MannaTables("t${System.identityHashCode(url)}_")
            val db = MannaDatabase(database, tables)
            Migrations(tables).run(database)
            val drop =
                StoredDrop(
                    dev.roxandi.manna.engine.machine
                        .DropState(id = "d"),
                    "t",
                    1,
                    DropPoint("w", 1.0, 2.0, 3.0),
                    4,
                    "c",
                    5,
                )
            db.saveDrops(listOf(drop))
            db.saveDrops(listOf(drop))
            db
                .loadActive()
                .single()
                .state.id shouldBe "d"
        }
    }
}
