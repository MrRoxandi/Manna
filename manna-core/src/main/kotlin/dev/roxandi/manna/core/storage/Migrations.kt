// Copyright (C) 2026 Roxandi
// SPDX-License-Identifier: LGPL-3.0-or-later

package dev.roxandi.manna.core.storage

import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.JdbcTransaction
import org.jetbrains.exposed.v1.jdbc.SchemaUtils
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction

/** A migration of the schema failed; the plugin reports `MN-STO-001` and disables itself. */
internal class MigrationException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/**
 * The numbered steps of the schema (ARCHITECTURE section 8): `schema_version` holds the last step applied and every
 * later step runs once, in order, each in its own transaction. A database newer than the plugin is refused.
 */
internal class Migrations(
    private val tables: MannaTables,
) {
    /** The steps; the index plus one is the version a step leads to. Append only, never edit a released step. */
    private val steps: List<JdbcTransaction.() -> Unit> =
        listOf(
            // 1: the tables of ARCHITECTURE section 8.
            { SchemaUtils.create(*tables.original.toTypedArray()) },
            { SchemaUtils.create(tables.undo) },
        )

    val latest: Int get() = steps.size

    /**
     * Brings [database] to [latest] and returns the version it had before. A driver throws whatever it likes; each
     * failure becomes one [MigrationException], `MN-STO-001`.
     */
    @Suppress("TooGenericExceptionCaught", "ThrowsCount")
    fun run(database: Database): Int {
        val before =
            try {
                transaction(database) {
                    SchemaUtils.create(tables.schemaVersion)
                    tables.schemaVersion
                        .selectAll()
                        .maxOfOrNull { it[tables.schemaVersion.version] } ?: 0
                }
            } catch (failure: Exception) {
                throw MigrationException("cannot read the schema version: ${failure.message}", failure)
            }
        if (before > latest) throw MigrationException("the database has schema $before, newer than $latest")
        for (target in before + 1..latest) {
            try {
                transaction(database) {
                    steps[target - 1](this)
                    tables.schemaVersion.deleteAll()
                    tables.schemaVersion.insert { it[version] = target }
                }
            } catch (failure: Exception) {
                throw MigrationException("migration to schema $target failed: ${failure.message}", failure)
            }
        }
        return before
    }
}
